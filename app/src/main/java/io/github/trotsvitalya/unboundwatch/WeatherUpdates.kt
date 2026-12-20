package io.github.trotsvitalya.unboundwatch

import android.os.Handler
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*

internal val forecastModels = listOf("best_match", "ecmwf_ifs025", "gfs_seamless")
internal val weatherIntervals = listOf(30, 60, 180)

internal data class WeatherRequest(val city: String, val model: Int)

internal fun weatherDue(now: Long, fetched: Long?, interval: Int) =
    fetched == null || now - fetched >= interval * 60_000L

internal class WeatherUpdates(private val watch: WatchModel, private val handler: Handler) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var request: WeatherRequest? = null
    private var generation = 0
    private var job: Job? = null
    private var fetched: Long? = null
    private var retryAt = 0L
    private var sent = false
    private var pending = false
    var forecast by mutableStateOf<Forecast?>(null)
        private set

    var loading by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    var sentAt by mutableStateOf<Long?>(null)
        private set

    private val timer =
        object : Runnable {
            override fun run() {
                if (!watch.visible && !watch.service) return
                tick()
                handler.postDelayed(this, 60_000)
            }
        }

    fun schedule() {
        handler.removeCallbacks(timer)
        handler.post(timer)
    }

    fun configure(
        city: String,
        model: Int,
        minutes: Int,
        automatic: Boolean,
        refresh: Boolean = false,
    ) {
        val next = WeatherRequest(city.trim(), model)
        if (next.city.isBlank() || model !in forecastModels.indices || minutes !in weatherIntervals)
            return
        if (
            automatic &&
                !watch.enabled("autoWeather") &&
                (!watch.remembered() || !watch.link.canWeather)
        ) {
            watch.notice = R.string.weather_auto_ready
            return
        }
        val changed = next != storedRequest()
        if (automatic && changed) watch.cancelQueuedWeather()
        watch.prefs
            .edit()
            .putString("city", next.city)
            .putInt("provider", model)
            .putInt("weatherMinutes", minutes)
            .putBoolean("autoWeather", automatic)
            .apply()
        watch.revision++
        if (!automatic) watch.cancelQueuedWeather()
        if (changed || forecast == null || refresh) fetch(next, manual = refresh) else tick()
    }

    fun disable() {
        if (!watch.enabled("autoWeather")) return
        watch.set("autoWeather", false)
        watch.cancelQueuedWeather()
    }

    private fun storedRequest(): WeatherRequest? {
        val city = watch.prefs.getString("city", "").orEmpty()
        val model = watch.prefs.getInt("provider", 0)
        return if (city.isNotBlank() && model in forecastModels.indices) WeatherRequest(city, model)
        else null
    }

    fun tick() {
        if ((!watch.visible && !watch.service) || !watch.enabled("autoWeather")) return
        val next = storedRequest() ?: return
        val now = SystemClock.elapsedRealtime()
        val interval = watch.prefs.getInt("weatherMinutes", 60)
        if (request != next || weatherDue(now, fetched, interval)) {
            if (!loading && now >= retryAt) fetch(next, manual = false)
            return
        }
        if (!sent && !pending && !watch.state.busy && watch.remembered() && watch.link.canWeather) {
            send(manual = false)
        }
    }

    private fun fetch(next: WeatherRequest, manual: Boolean) {
        if (request != next) {
            forecast = null
            fetched = null
            sentAt = null
        }
        val ticket = ++generation
        request = next
        loading = true
        failed = false
        job?.cancel()
        job =
            scope.launch {
                val result =
                    try {
                        withContext(Dispatchers.IO) {
                            loadForecast(next.city, forecastModels[next.model])
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                if (ticket != generation) return@launch
                loading = false
                failed = result == null
                if (result == null) {
                    retryAt = SystemClock.elapsedRealtime() + 300_000
                    if (manual) watch.notice = R.string.io_error
                } else {
                    forecast = result
                    fetched = SystemClock.elapsedRealtime()
                    retryAt = 0
                    sent = false
                    tick()
                }
            }
    }

    fun send(manual: Boolean) {
        val f = forecast ?: return
        if (pending) return
        val packets = WatchLink.weather(f.place, f.sky, f.temp, f.daily)
        if (packets.isEmpty()) {
            sent = true
            if (manual) watch.notice = R.string.transfer_blocked
            return
        }
        pending = true
        val accepted =
            watch.send(
                *packets.toTypedArray(),
                silent = !manual,
                automaticWeather = !manual,
                written = {
                    pending = false
                    if (f === forecast) {
                        sent = true
                        sentAt = System.currentTimeMillis()
                    }
                },
            )
        if (!accepted) pending = false
    }

    fun disconnected() {
        pending = false
    }
}
