package io.github.trotsvitalya.unboundwatch

import android.content.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.net.URL
import java.net.URLEncoder
import java.time.*
import javax.net.ssl.HttpsURLConnection
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONObject

fun web(url: String, post: String? = null): String {
    val c = URL(url).openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false
        c.connectTimeout = 10000
        c.readTimeout = 12000
        if (post != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(post.toByteArray()) }
        }
        if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { r ->
            buildString {
                val buf = CharArray(4096)
                while (true) {
                    val n = r.read(buf)
                    if (n < 0) break
                    if (length + n > 524288) throw java.io.IOException("Oversized response")
                    append(buf, 0, n)
                }
            }
        }
    } finally {
        c.disconnect()
    }
}

fun WatchModel.network(action: () -> Unit) {
    Thread {
            val ok = runCatching(action).isSuccess
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                notice = if (ok) R.string.done else R.string.io_error
            }
        }
        .start()
}

@Composable
fun FirmwareCheck(w: WatchModel) {
    val device = w.state.selected ?: return
    val current = w.state.info.values.firstOrNull { it.startsWith("MOY-") }.orEmpty()
    var version by remember(current) { mutableStateOf(current) }
    var result by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Fold(tr(R.string.check_version)) {
        Hint(tr(R.string.share_notice))
        OutlinedTextField(
            version,
            { version = it.trim().take(40) },
            label = { Text(tr(R.string.version)) },
            placeholder = { Text("MOY-J602-2.0.0") },
        )
        Action(R.string.check, !loading && version.matches(Regex("MOY-[A-Za-z0-9]+-[0-9.]+"))) {
            val query = version
            scope.launch {
                loading = true
                result =
                    runCatching {
                            val data =
                                withContext(Dispatchers.IO) {
                                    JSONObject(
                                        web(
                                            "https://api.moyoung.com/v2/upgrade/factory?version=$query&mac=${device.address}&app_version=1.0.2"
                                        )
                                    )
                                }
                            when (data.getInt("code")) {
                                300012 -> context.getString(R.string.no_update)
                                0 -> data.getString("version").take(50)
                                else -> "MoYoung · " + data.getInt("code")
                            }
                        }
                        .getOrElse { context.getString(R.string.io_error) }
                loading = false
            }
        }
        if (loading) LinearProgressIndicator()
        if (result.isNotEmpty()) Text(result)
    }
}

data class Forecast(
    val place: String,
    val temp: Int,
    val sky: Int,
    val daily: List<Triple<Int, Int, Int>>,
    val date: LocalDate,
)

private fun weatherCode(code: Int) =
    when (code) {
        0 -> 5
        1,
        2 -> 0
        3 -> 2
        45,
        48 -> 1
        in 71..77,
        85,
        86 -> 4
        else -> 3
    }

private fun forecast(name: String, model: String): Forecast {
    val query = URLEncoder.encode(name, "UTF-8")
    val place =
        JSONObject(web("https://geocoding-api.open-meteo.com/v1/search?name=$query&count=1"))
            .getJSONArray("results")
            .getJSONObject(0)
    val lat = place.getDouble("latitude")
    val lon = place.getDouble("longitude")
    val data =
        JSONObject(
            web(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&models=$model&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_min,temperature_2m_max&timezone=auto&forecast_days=7"
            )
        )
    val now = data.getJSONObject("current")
    val daily = data.getJSONObject("daily")
    return Forecast(
        place.getString("name"),
        now.getDouble("temperature_2m").roundToInt(),
        weatherCode(now.getInt("weather_code")),
        List(7) { i ->
            Triple(
                weatherCode(daily.getJSONArray("weather_code").getInt(i)),
                daily.getJSONArray("temperature_2m_min").getDouble(i).roundToInt(),
                daily.getJSONArray("temperature_2m_max").getDouble(i).roundToInt(),
            )
        },
        LocalDate.parse(daily.getJSONArray("time").getString(0)),
    )
}

@Composable
fun Weather(w: WatchModel) {
    var city by remember { mutableStateOf(w.prefs.getString("city", "").orEmpty()) }
    var index by remember { mutableIntStateOf(w.prefs.getInt("provider", 0)) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val info = w.forecast
    Tile {
        Title(tr(R.string.weather))
        info?.let { f ->
            Title(f.place + " · " + f.temp + "°C")
            f.daily.forEachIndexed { i, (_, low, high) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Hint(f.date.plusDays(i.toLong()).toString())
                    Text("$low° / $high°")
                }
            }
            if (w.trusted())
                Action(R.string.send) {
                    val today =
                        Protocol.frame(
                            67,
                            bytes(0, f.sky, f.temp) +
                                "    ".toByteArray(Charsets.UTF_16BE) +
                                f.place.take(4).toByteArray(Charsets.UTF_16BE),
                        )
                    val next =
                        Protocol.frame(
                            66,
                            f.daily
                                .flatMap { listOf(it.first, it.second, it.third) }
                                .map { it.toByte() }
                                .toByteArray(),
                        )
                    w.send(today, next)
                }
        }
        OutlinedTextField(city, { city = it.take(64) }, label = { Text(tr(R.string.choose_area)) })
        Hint(tr(R.string.provider) + " · Open-Meteo")
        Choices(listOf("Auto", "ECMWF", "NOAA GFS"), index) { index = it }
        Hint(tr(R.string.weather_hint))
        Action(R.string.download, !busy && city.isNotBlank()) {
            val name = city.trim()
            val provider = listOf("best_match", "ecmwf_ifs025", "gfs_seamless")[index]
            w.prefs.edit().putString("city", name).putInt("provider", index).apply()
            scope.launch {
                busy = true
                try {
                    w.forecast = withContext(Dispatchers.IO) { forecast(name, provider) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    w.notice = R.string.io_error
                } finally {
                    busy = false
                }
            }
        }
        if (busy) LinearProgressIndicator()
    }
}
