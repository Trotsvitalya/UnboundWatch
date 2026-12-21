package io.github.trotsvitalya.unboundwatch

import android.Manifest.permission
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.*
import android.bluetooth.BluetoothGattCharacteristic as Char
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.time.*
import java.util.Date
import java.util.Locale
import java.util.UUID

class WatchApp : Application() {
    val watch by lazy { WatchModel(this) }
}

val Context.model
    get() = (applicationContext as WatchApp).watch

fun uuid(short: String): UUID = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")

val scanPermissions =
    if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(permission.BLUETOOTH_SCAN, permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(permission.ACCESS_FINE_LOCATION)
    }

data class Device(val name: String?, val address: String, val signal: Int)

data class WatchState(
    val message: Int = R.string.idle,
    val nearby: List<Device> = emptyList(),
    val selected: Device? = null,
    val services: List<String> = emptyList(),
    val percent: Int? = null,
    val readAt: Long? = null,
    val busy: Boolean = false,
    val info: Map<String, String> = emptyMap(),
    val features: List<Int>? = null,
    val faces: List<Int>? = null,
    val activeFace: Int? = null,
    val faceCatalogueVersions: Pair<Int, Int>? = null,
    val templates: List<Int> = emptyList(),
    val commands: Boolean = false,
    val subscribed: Boolean = false,
    val mtu: Int = 23,
    val authorized: Boolean = false,
    val messageLimit: Int? = null,
    val forwarding: Boolean = false,
    val steps: Int? = null,
    val activity: ActivitySample? = null,
)

// All state transitions run on the main looper. Callbacks from retired sessions are ignored.
@SuppressLint("MissingPermission")
class WatchModel(private val app: Application) {
    var state by mutableStateOf(WatchState())
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val adapter
        get() = app.getSystemService(BluetoothManager::class.java)?.adapter

    private var scan: ScanCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private var connection: BluetoothGatt? = null
    private var level: Char? = null
    private var snapshot: Char? = null
    private var tx: Char? = null
    private var rx: Char? = null
    private var faceData: Char? = null
    private val frames = FrameReader()
    private val pacer = WritePacer()
    private var lastRelay = -10000L
    val link: WatchLink
        get() = WatchLink(state.info["2a29"].orEmpty(), state.mtu, state.subscribed)

    private data class Operation(
        val ch: Char,
        val packet: ByteArray? = null,
        val subscribe: Boolean = false,
        val negotiate: Boolean = false,
        val relayed: Boolean = false,
        val automaticWeather: Boolean = false,
        val written: (() -> Unit)? = null,
        val faceTraffic: Boolean = false,
        val rawFace: ByteArray? = null,
    )

    private val queue = ArrayDeque<Operation>()
    private var active: Operation? = null
    private var faceUpload: FaceUpload? = null
    private var faceWriteAfter = 0L
    private var faceBytesWritten = 0
    private val faceReplies = ArrayDeque<Pair<Int, ByteArray>>()
    private val faceDeadline = Runnable {
        val upload = faceUpload ?: return@Runnable
        if (upload.phase == FaceUpload.Phase.END) fail(R.string.command_failed)
        else {
            trace("Face timeout · ${upload.phase.name} · ${upload.percent}%")
            stopFaceUpload(upload.timedOut())
        }
    }
    internal var facePhase by mutableStateOf<FaceUpload.Phase?>(null)
        private set

    internal var faceResult by mutableStateOf<FaceUpload.Result?>(null)
        private set

    internal var facePercent by mutableIntStateOf(0)
        private set

    internal var faceCatalogue by mutableStateOf<CatalogueSession?>(null)
    internal var faceTemplate by mutableStateOf<X20FaceTemplate?>(null)

    val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val db = Journal(app)
    val log = mutableStateListOf<String>()
    var history by mutableStateOf(emptyList<Point>())
    internal var sleepRevision by mutableIntStateOf(0)
        private set

    internal var importingSleep by mutableStateOf(false)
        private set

    internal var importedSleepCount by mutableStateOf<Int?>(null)
        private set

    internal val vitalMinutes = mutableStateMapOf<TimedVital, Int>()
    internal var pendingVitalSettings by mutableStateOf<TimedVital?>(null)
        private set

    internal var importingVital by mutableStateOf<TimedVital?>(null)
        private set

    var walkRevision by mutableIntStateOf(0)
        private set

    internal val weather = WeatherUpdates(this, handler)
    var notificationAccess by mutableStateOf(false)
        private set

    var service by mutableStateOf(false)
    var starting by mutableStateOf(false)
    var visible = false
    var notice by mutableIntStateOf(0)
    var saved by mutableStateOf(savedDevice())
    var revision by mutableIntStateOf(0)
    var camera: (() -> Unit)? = null
    var exitCamera: (() -> Unit)? = null
    private var restore = RestorePlan()
    private var rememberOnSuccess = false
    private var checkRelay = false
    private val currentKey
        get() = controlKey(state.selected?.address, link.profile, state.info["2a26"])

    fun remembered(): Boolean {
        revision
        return currentKey?.let { it == prefs.getString("controlKey", null) } == true
    }

    fun rememberControls(on: Boolean) {
        if (on && (!trusted() || currentKey == null)) return
        val editor = prefs.edit()
        if (on) editor.putString("controlKey", currentKey)
        else {
            editor.remove("controlKey").remove("resumeRelay")
            weather.disable()
        }
        editor.apply()
        revision++
    }

    fun background(on: Boolean) {
        val intent = Intent(app, SyncService::class.java)
        if (!on) {
            set("background", false)
            starting = false
            app.stopService(intent)
            return
        }
        if (service || starting) return
        if (
            !visible ||
                saved == null ||
                scanPermissions.any {
                    app.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                }
        ) {
            notice = R.string.not_ready
            return
        }
        paused = false
        set("background", true)
        starting = true
        runCatching { app.startForegroundService(intent) }
            .onFailure {
                starting = false
                set("background", false)
                notice = R.string.io_error
            }
    }

    fun notificationListener(connected: Boolean) {
        notificationAccess = connected
        if (!connected) queue.removeAll { it.relayed }
    }

    fun reconnectSaved() {
        saved?.let(::connect)
    }

    fun cancelQueuedWeather() {
        if (queue.removeAll { it.automaticWeather }) weather.disconnected()
    }

    fun tryReconnect() {
        if (!paused) reconnect.run()
    }

    val bridge = PhoneBridge(app, this)
    private val reconnect = Runnable {
        if ((visible || service) && enabled("auto", true) && state.selected == null && scan == null)
            saved?.let { connect(it) }
    }
    private var paused = false
    private var synced = false
    private var lastPulse = 0L
    private var heartPage = -1
    private var sleepHistory: SleepHistorySync? = null
    private val sleepHistoryEnd = Runnable { finishSleepHistory() }
    private var desiredVitalMinutes: Int? = null
    private val vitalSettingsEnd = Runnable {
        pendingVitalSettings = null
        desiredVitalMinutes = null
        notice = R.string.vital_no_confirmation
    }
    private var timedVitalHistory: TimedVitalHistory? = null
    private val vitalHistoryEnd = Runnable {
        timedVitalHistory = null
        importingVital = null
        notice = R.string.vital_no_history_reply
    }
    private val stopPulse = Runnable {
        if (state.commands) send(Protocol.command(109, 255), silent = true)
    }
    private val stopOxygen = Runnable {
        if (state.commands) send(Protocol.command(107, 255), silent = true)
    }
    private val deadline = Runnable { fail(R.string.timeout) }
    private val scanEnd = Runnable { stopSearch() }

    private fun guarded(action: () -> Unit) {
        try {
            when {
                scanPermissions.any {
                    app.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                } ->
                    fail(
                        if (Build.VERSION.SDK_INT >= 31) R.string.permission else R.string.location
                    )
                adapter?.isEnabled != true -> fail(R.string.bluetooth_off)
                else -> action()
            }
        } catch (_: SecurityException) {
            fail(if (Build.VERSION.SDK_INT >= 31) R.string.permission else R.string.location)
        } catch (_: IllegalStateException) {
            fail(R.string.bluetooth_off)
        }
    }

    fun search() {
        reset()

        paused = true
        guarded {
            if (Build.VERSION.SDK_INT < 31) {
                val manager = app.getSystemService(LocationManager::class.java)
                if (
                    manager == null ||
                        !androidx.core.location.LocationManagerCompat.isLocationEnabled(manager)
                ) {
                    return@guarded fail(R.string.location)
                }
            }
            val radio = adapter?.bluetoothLeScanner ?: return@guarded fail(R.string.bluetooth_off)
            val callback =
                object : ScanCallback() {
                    override fun onScanResult(callbackType: Int, result: ScanResult) {
                        handler.post {
                            if (scan !== this) return@post
                            guarded {
                                val address = result.device.address
                                val prior = state.nearby.firstOrNull { it.address == address }
                                val name =
                                    result.scanRecord?.deviceName
                                        ?: prior?.name
                                        ?: result.device.name
                                val device = Device(name, address, result.rssi)
                                val list = state.nearby.filterNot { it.address == address } + device
                                state =
                                    state.copy(
                                        nearby =
                                            list.sortedWith(
                                                compareByDescending<Device> {
                                                        it.name?.contains("X20", true) == true
                                                    }
                                                    .thenBy { it.name == null }
                                                    .thenBy { it.address }
                                            )
                                    )
                            }
                        }
                    }

                    override fun onScanFailed(errorCode: Int) {
                        handler.post { if (scan === this) fail(R.string.scan_error) }
                    }
                }
            scanner = radio
            scan = callback
            state = WatchState(R.string.scanning)
            val settings =
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            radio.startScan(null, settings, callback)
            handler.postDelayed(scanEnd, 12000)
        }
    }

    private fun stopRadio() {
        handler.removeCallbacks(scanEnd)
        val active = scan
        scan = null
        if (active != null) {
            runCatching { scanner?.stopScan(active) }
        }
        scanner = null
    }

    fun stopSearch() {
        stopRadio()
        state =
            state.copy(message = if (state.nearby.isEmpty()) R.string.empty else R.string.choose)
    }

    private fun waitFor(message: Int) {
        state = state.copy(message = message, percent = null, readAt = null)
        handler.removeCallbacks(deadline)
        handler.postDelayed(deadline, 15000)
    }

    fun connect(device: Device) {
        reset()

        paused = false
        guarded {
            val remote =
                adapter?.getRemoteDevice(device.address)
                    ?: return@guarded fail(R.string.bluetooth_off)
            state = WatchState(selected = device)
            waitFor(R.string.connecting)
            connection = remote.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
            if (connection == null) fail(R.string.lost)
        }
    }

    init {
        // Never carry write permissions from 0.3.0 across an upgrade or a new connection.
        prefs.edit().remove("trusted").remove("relay").remove("syncClock").apply()
        reload()
    }

    fun enabled(key: String, default: Boolean = false): Boolean {
        revision
        return prefs.getBoolean(key, default)
    }

    fun set(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        revision++
    }

    private fun savedDevice(): Device? {
        val address = prefs.getString("address", null) ?: return null
        return Device(prefs.getString("name", null), address, 0)
    }

    fun resume() {
        visible = true

        if (!paused && enabled("background")) background(true)
        if (state.message == R.string.idle) tryReconnect()
        weather.schedule()
    }

    fun leave() {
        visible = false
        if (!service && !starting) reset()
    }

    fun disconnect(forget: Boolean = false) {
        paused = true
        reset()
        if (service || starting || enabled("background")) background(false)
        if (forget) {
            rememberControls(false)
            prefs.edit().remove("address").remove("name").remove("trusted").apply()
            saved = null
        }
    }

    fun reload(
        records: List<Point> = emptyList(),
        sleepTransitions: Map<LocalDate, ByteArray> = emptyMap(),
    ) {
        db.executor.execute {
            runCatching {
                    if (records.isNotEmpty()) db.insert(records, sleepTransitions)
                    val result = db.overview()
                    handler.post {
                        history = result
                        if (sleepTransitions.isNotEmpty()) sleepRevision++
                    }
                }
                .onFailure { handler.post { notice = R.string.io_error } }
        }
    }

    internal fun changeWalks(change: Journal.() -> Unit) {
        db.executor.execute {
            runCatching { db.change() }
                .onSuccess {
                    handler.post {
                        walkRevision++
                        sleepRevision++
                        reload()
                    }
                }
                .onFailure { handler.post { notice = R.string.io_error } }
        }
    }

    fun trace(text: String) {
        if (log.size >= 120) log.removeAt(0)
        log.add(SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date()) + " " + text)
    }

    fun diagnostics() =
        (listOf(
                "UnboundWatch 0.3.18 • Android ${Build.VERSION.SDK_INT} • ${link.profileLabel} • MTU ${link.mtu} • capacity ${link.capacity}"
            ) +
                state.info.filterKeys { it in listOf("2a26", "2a28") }.values +
                state.services +
                log)
            .joinToString("\n")

    fun refresh() = guarded {
        if (state.busy || active != null) return@guarded
        val battery = level ?: return@guarded fail(R.string.unsupported)
        state = state.copy(busy = true, message = R.string.reading, steps = null, activity = null)
        queue.add(Operation(battery))
        snapshot?.let { queue.add(Operation(it)) }
        pump()
    }

    fun trusted() = state.authorized && state.commands && link.canWrite

    fun readFaceCatalogueVersions(): Boolean {
        if (!link.modern || !trusted() || state.busy || state.faceCatalogueVersions != null)
            return false
        return send(Protocol.command(0xba, 2), silent = true)
    }

    fun reportedWatchFirmware(): String? {
        val reported =
            state.info.values.map(String::trim).filter { it.startsWith("MOY-", ignoreCase = true) }
        return reported.firstOrNull { catalogueFirmware(it) == x20SampleFirmware }
            ?: reported.firstOrNull()
    }

    internal fun faceInstallBlock(file: FaceFile): FaceInstallBlock? =
        when {
            state.percent == null -> FaceInstallBlock.DISCONNECTED
            !trusted() -> FaceInstallBlock.CONTROLS
            reportedWatchFirmware()?.let(::catalogueFirmware) != x20SampleFirmware ->
                FaceInstallBlock.FIRMWARE
            !link.modern || faceData == null -> FaceInstallBlock.LINK
            file is X20PhotoPackage &&
                faceChecksumOrder(reportedWatchFirmware(), state.info.values, link.profile) !=
                    FaceChecksumOrder.BIG_ENDIAN -> FaceInstallBlock.PHOTO_PROFILE
            else -> null
        }

    internal fun installFace(file: FaceFile, catalogueFaceId: Int? = null) {
        if (faceInstallBlock(file) != null || state.busy || active != null || queue.isNotEmpty()) {
            notice = R.string.not_ready
            return
        }
        val checksumOrder =
            faceChecksumOrder(reportedWatchFirmware(), state.info.values, link.profile)
        val upload = FaceUpload(file, checksumOrder, catalogueFaceId)
        faceUpload = upload
        faceResult = null
        facePhase = upload.phase
        facePercent = 0
        faceWriteAfter = 0L
        faceBytesWritten = 0
        state = state.copy(busy = true)
        trace("Face upload preflight · ${file.size} B · CRC ${checksumOrder.name}")
        advanceFace(upload.start())
        guarded { pump() }
    }

    fun cancelFaceUpload() {
        if (faceUpload?.canCancel == true) stopFaceUpload(FaceUpload.Result.CANCELLED)
    }

    private fun stopFaceUpload(result: FaceUpload.Result) {
        val upload = faceUpload ?: return
        queue.removeAll { it.faceTraffic }
        faceReplies.clear()
        advanceFace(upload.end(result))
        // A write already accepted by Android must finish before the abort frame.
        guarded { pump() }
    }

    private fun advanceFace(step: FaceUpload.Step) {
        val upload = faceUpload ?: return
        if (facePhase != upload.phase) trace("Face stage · ${upload.phase.name}")
        facePhase = upload.phase
        facePercent = upload.percent
        handler.removeCallbacks(faceDeadline)
        handler.postDelayed(faceDeadline, 30_000)
        when (step) {
            is FaceUpload.Step.Command -> {
                step.detail?.let { trace("Face checksum verified · $it") }
                val control = tx ?: return fail(R.string.command_failed)
                val written =
                    step.followUpMs?.let { delay ->
                        {
                            handler.postDelayed(
                                {
                                    if (faceUpload === upload) {
                                        upload
                                            .afterControlWrite(step.frame[4].u())
                                            ?.let(::advanceFace)
                                        guarded { pump() }
                                    }
                                },
                                delay,
                            )
                            Unit
                        }
                    }
                queue.add(Operation(control, step.frame, faceTraffic = true, written = written))
            }
            is FaceUpload.Step.Block -> {
                val channel = faceData ?: return fail(R.string.command_failed)
                val capacity = link.capacity
                if (!link.canWrite || capacity <= 20) return fail(R.string.command_failed)
                if (step.index < 2 || step.index % 4 == 0 || step.repeat > 0) {
                    trace("Face block ${step.index} · ${step.data.size} B · repeat ${step.repeat}")
                }
                var start = 0
                while (start < step.data.size) {
                    val end = minOf(step.data.size, start + capacity)
                    queue.add(
                        Operation(
                            channel,
                            faceTraffic = true,
                            rawFace = step.data.copyOfRange(start, end),
                        )
                    )
                    start = end
                }
            }
            is FaceUpload.Step.End -> {
                step.detail?.let { trace("Face transfer result · $it") }
                val control = tx
                val commands = listOfNotNull(step.stop, step.restoreLayout)
                if (control != null && commands.isNotEmpty()) {
                    commands.forEachIndexed { index, command ->
                        queue.add(
                            Operation(
                                control,
                                command,
                                faceTraffic = true,
                                written =
                                    if (index == commands.lastIndex) ({ finishFace(step.result) })
                                    else null,
                            )
                        )
                    }
                } else finishFace(step.result)
            }
        }
    }

    private fun finishFace(result: FaceUpload.Result) {
        handler.removeCallbacks(faceDeadline)
        faceUpload = null
        facePhase = null
        faceResult = result
        faceReplies.clear()
        trace("Face upload · ${result.name} · $faceBytesWritten B written")
        faceBytesWritten = 0
        faceWriteAfter = 0L
        if (result == FaceUpload.Result.INSTALLED) {
            state = state.copy(faces = null, activeFace = null)
            val gatt = connection
            handler.postDelayed({ if (connection === gatt && !state.busy) readFaces() }, 1000)
        }
    }

    fun readFaces(): Boolean {
        if (!trusted() || state.busy) return false
        state = state.copy(faces = null, activeFace = null)
        val commands =
            mutableListOf(Protocol.command(166, 1), Protocol.command(41), Protocol.command(132))
        if (link.modern) commands.add(Protocol.command(0xb4, 0x10))
        return send(*commands.toTypedArray(), silent = true)
    }

    fun selectFace(slot: Int): Boolean {
        if (!trusted() || state.busy || state.activeFace == slot) return false
        val select = selectFaceCommand(slot, state.faces) ?: return false
        return send(select, Protocol.command(41), silent = true)
    }

    fun authorize(remember: Boolean, automatic: Boolean = false) {
        val ch = rx ?: return
        if (
            !state.commands ||
                state.selected == null ||
                state.busy ||
                state.authorized ||
                state.percent == null
        )
            return
        if (!link.known) {
            notice = R.string.transfer_blocked
            return
        }
        rememberOnSuccess = remember
        checkRelay = automatic
        state = state.copy(authorized = true)
        if (link.modern) queue.add(Operation(ch, negotiate = true))
        queue.add(Operation(ch, subscribe = true))
        val hr = connection?.getService(uuid("180d"))?.getCharacteristic(uuid("2a37"))
        if (hr != null && hr.properties and 48 != 0) queue.add(Operation(hr, subscribe = true))
        guarded { pump() }
    }

    fun setForwarding(on: Boolean) {
        state =
            state.copy(forwarding = on && trusted() && link.canRelay && state.messageLimit != null)
        if (!state.forwarding) {
            queue.removeAll { it.relayed }
            set("resumeRelay", false)
        }
    }

    fun forward(text: String, type: Int = 128, song: Boolean = false): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (
            !state.forwarding ||
                !trusted() ||
                state.busy ||
                now - lastRelay < 3000 ||
                pacer.waitMs(now) > 0
        )
            return false
        val packet = link.textFrame(text, type, state.messageLimit, song) ?: return false
        val accepted = send(packet, silent = true, relayed = true)
        if (accepted) lastRelay = now
        return accepted
    }

    fun testText() {
        val packet = link.textFrame("X20", 128, state.messageLimit)
        if (packet == null) notice = R.string.transfer_blocked else send(packet)
    }

    fun send(
        vararg packets: ByteArray,
        silent: Boolean = false,
        relayed: Boolean = false,
        automaticWeather: Boolean = false,
        written: (() -> Unit)? = null,
    ): Boolean {
        val ch = tx
        if (
            !trusted() ||
                faceUpload != null ||
                ch == null ||
                packets.isEmpty() ||
                queue.size + packets.size > 8 ||
                (!silent && state.busy)
        ) {
            if (!silent) notice = R.string.not_ready
            return false
        }
        // Validate the entire batch before scheduling any writes.
        if (packets.any { link.encode(it) == null }) {
            trace("BLOCK • capacity ${link.capacity}")
            if (!silent) notice = R.string.transfer_blocked
            return false
        }
        packets.forEachIndexed { index, packet ->
            queue.add(
                Operation(
                    ch,
                    packet.copyOf(),
                    relayed = relayed,
                    automaticWeather = automaticWeather,
                    written = written.takeIf { index == packets.lastIndex },
                )
            )
            if (packet[4].u() == 109) {
                handler.removeCallbacks(stopPulse)
                if (packet.getOrNull(5)?.u() == 0) handler.postDelayed(stopPulse, 60000)
            }
            if (packet[4].u() == 107) {
                handler.removeCallbacks(stopOxygen)
                if (packet.getOrNull(5)?.u() == 0) handler.postDelayed(stopOxygen, 60000)
            }
        }
        if (!silent) notice = R.string.queued
        guarded { pump() }
        return trusted()
    }

    fun heartHistory() {
        heartPage = 0
        send(Protocol.command(54, 0))
    }

    internal fun importPastSleep() {
        if (sleepHistory != null) return
        val request = SleepHistorySync(sleepDate(LocalDateTime.now()))
        sleepHistory = request
        importingSleep = true
        importedSleepCount = null
        if (
            !send(
                *request.requests(),
                written = {
                    if (sleepHistory === request) handler.postDelayed(sleepHistoryEnd, 6000)
                },
            )
        ) {
            sleepHistory = null
            importingSleep = false
        }
    }

    private fun finishSleepHistory() {
        val request = sleepHistory ?: return
        sleepHistory = null
        importingSleep = false
        handler.removeCallbacks(sleepHistoryEnd)
        val nights = request.readings()
        val zone = ZoneId.systemDefault()
        val readings = nights.flatMap { (date, night) -> sleepReadings(date, zone, night.timeline) }
        importedSleepCount = nights.size
        if (readings.isNotEmpty()) reload(readings, nights.mapValues { it.value.transitions })
    }

    private fun sleepReadings(date: LocalDate, zone: ZoneId, timeline: SleepTimeline): List<Point> {
        val summary = timeline.summary
        val end = LocalTime.ofSecondOfDay((timeline.end % 1440) * 60L)
        val at = date.atTime(end).atZone(zone).toInstant().toEpochMilli()
        return listOf(
            Point("sleep", at, summary.total),
            Point("light", at, summary.light),
            Point("deep", at, summary.deep),
            Point("rem", at, summary.rem),
        )
    }

    internal fun readVitalSchedule(vital: TimedVital, minutes: Int? = null) {
        if (pendingVitalSettings != null || (minutes != null && vital !in vitalMinutes)) return
        val commands =
            listOfNotNull(minutes?.let(vital::setInterval), Protocol.command(vital.settingsCode))
        pendingVitalSettings = vital
        desiredVitalMinutes = minutes
        if (
            send(
                *commands.toTypedArray(),
                written = {
                    if (pendingVitalSettings == vital) handler.postDelayed(vitalSettingsEnd, 6000)
                },
            )
        )
            return
        pendingVitalSettings = null
        desiredVitalMinutes = null
    }

    private fun receiveVitalSettings(code: Int, data: ByteArray) {
        val vital = pendingVitalSettings ?: return
        if (vital.settingsCode != code) return
        val minutes = vital.interval(data) ?: return
        val confirmed = desiredVitalMinutes == null || desiredVitalMinutes == minutes
        vitalMinutes[vital] = minutes
        pendingVitalSettings = null
        desiredVitalMinutes = null
        handler.removeCallbacks(vitalSettingsEnd)
        if (!confirmed) notice = R.string.vital_no_confirmation
    }

    internal fun importTimedVital(vital: TimedVital) {
        if (timedVitalHistory != null) return
        val zone = ZoneId.systemDefault()
        val request = TimedVitalHistory(vital, LocalDate.now(zone), zone)
        timedVitalHistory = request
        importingVital = vital
        if (
            !send(
                request.request(),
                written = {
                    if (
                        timedVitalHistory === request && request.dayOffset == 0 && request.page == 0
                    )
                        handler.postDelayed(vitalHistoryEnd, 6000)
                },
            )
        ) {
            timedVitalHistory = null
            importingVital = null
        }
    }

    private fun receiveTimedVital(code: Int, data: ByteArray, now: Long) {
        val request = timedVitalHistory ?: return
        if (request.vital.historyCode != code) return
        val reply = request.vital.readPage(data) ?: return
        val readings = request.receive(reply, now) ?: return
        handler.removeCallbacks(vitalHistoryEnd)
        if (readings.isNotEmpty()) reload(readings)
        if (request.dayOffset <= 1 && send(request.request(), silent = true)) {
            handler.postDelayed(vitalHistoryEnd, 6000)
        } else {
            timedVitalHistory = null
            importingVital = null
        }
    }

    private val next = Runnable { guarded { pump() } }

    @Suppress("DEPRECATION")
    private fun pump() {
        val g = connection ?: return
        if (active != null) return
        handler.removeCallbacks(next)
        val now = SystemClock.elapsedRealtime()
        val wait = maxOf(pacer.waitMs(now), faceWriteAfter - now)
        if (wait > 0) {
            state = state.copy(busy = true)
            handler.postDelayed(next, wait)
            return
        }
        while (queue.isEmpty() && faceReplies.isNotEmpty()) {
            val (code, data) = faceReplies.removeFirst()
            faceUpload?.receive(code, data)?.let(::advanceFace)
        }
        val op = queue.removeFirstOrNull()
        if (op == null) {
            if (faceUpload != null) return
            state = state.copy(busy = false)
            // Initial reads are complete. Never retry a failed negotiation in this session.
            if (
                restore.shouldAuthorize(currentKey, prefs.getString("controlKey", null)) &&
                    state.commands &&
                    state.percent != null &&
                    !state.authorized
            ) {
                authorize(remember = false, automatic = true)
            } else if (checkRelay) {
                checkRelay = false
                if (
                    restore.requestLimit(
                        trusted() && link.canRelay && remembered(),
                        enabled("resumeRelay"),
                    )
                ) {
                    send(Protocol.command(187, 11), silent = true)
                    return
                }
            }
            weather.tick()
            return
        }
        state = state.copy(busy = true)
        active = op
        val ch = op.ch
        val accepted =
            when {
                op.rawFace != null ->
                    trusted() && op.rawFace.size <= link.capacity && writePacket(g, ch, op.rawFace)
                op.negotiate -> g.requestMtu(512)
                op.subscribe -> {
                    val d = ch.getDescriptor(uuid("2902"))
                    if (d == null || !g.setCharacteristicNotification(ch, true)) false
                    else {
                        val value =
                            if (ch.properties and Char.PROPERTY_NOTIFY != 0)
                                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                        if (Build.VERSION.SDK_INT >= 33)
                            g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
                        else {
                            d.value = value
                            g.writeDescriptor(d)
                        }
                    }
                }
                op.packet != null -> {
                    val packet = link.encode(op.packet)
                    if (!trusted() || packet == null || (op.relayed && !state.forwarding)) {
                        false
                    } else {
                        trace("TX 0x" + packet[4].u().toString(16) + " · " + packet.size + " B")
                        writePacket(g, ch, packet)
                    }
                }
                else -> g.readCharacteristic(ch)
            }
        if (accepted) handler.postDelayed(deadline, 15000) else finish(ch, -1)
    }

    @Suppress("DEPRECATION")
    private fun writePacket(g: BluetoothGatt, ch: Char, bytes: ByteArray): Boolean {
        val noResponse = ch.properties and Char.PROPERTY_WRITE_NO_RESPONSE != 0
        val type =
            if (noResponse && (!link.modern || ch.properties and Char.PROPERTY_WRITE == 0))
                Char.WRITE_TYPE_NO_RESPONSE
            else Char.WRITE_TYPE_DEFAULT
        if (Build.VERSION.SDK_INT >= 33)
            return g.writeCharacteristic(ch, bytes, type) == BluetoothStatusCodes.SUCCESS
        ch.writeType = type
        ch.value = bytes
        return g.writeCharacteristic(ch)
    }

    private fun finish(ch: Char, status: Int, data: ByteArray? = null) {
        val op = active ?: return
        if (op.ch !== ch) return
        handler.removeCallbacks(deadline)
        active = null
        val id = ch.uuid.toString().substring(4, 8)
        if (op.rawFace == null || status != 0) trace("$id · GATT $status")
        if (op.faceTraffic) {
            if (status != 0) return fail(R.string.command_failed)
            op.rawFace?.let {
                faceBytesWritten += it.size
                // Match the stock sender's callback spacing. Incoming notifications
                // can also wake the queue, so enforce this in pump as well.
                faceWriteAfter = SystemClock.elapsedRealtime() + 20
            }
            if (faceUpload != null) {
                handler.removeCallbacks(faceDeadline)
                handler.postDelayed(faceDeadline, 30_000)
            }
            op.written?.invoke()
            handler.postDelayed(next, if (op.rawFace != null) 20 else 25)
            return
        }
        if (op.negotiate && (status != 0 || link.capacity <= 20)) {
            queue.clear()
            state = state.copy(authorized = false, busy = false)
            notice = R.string.transfer_blocked
            return
        }
        if (status != 0) {
            if (ch === level) return fail(R.string.read_error)
            if (op.packet != null) {
                if (op.automaticWeather) weather.disable()
                trace("Write failed • controls cleared")
                fail(R.string.command_failed)
                return
            } else if (ch === snapshot) notice = R.string.steps_error
            else if (ch === rx) {
                queue.clear()
                state = state.copy(authorized = false)
                notice = R.string.command_failed
            }
        } else if (op.subscribe) {
            if (ch === rx) {
                state = state.copy(subscribed = true)

                if (rememberOnSuccess) {
                    rememberControls(true)
                }
                rememberOnSuccess = false
            }
        } else if (data != null) {
            val now = System.currentTimeMillis()
            when (ch) {
                level -> {
                    val p = Battery.decode(data) ?: return fail(R.string.read_error)
                    state = state.copy(message = R.string.updated, percent = p, readAt = now)
                    val d = state.selected!!
                    if (snapshot != null && saved?.address != d.address) {
                        rememberControls(false)
                        prefs
                            .edit()
                            .putString("address", d.address)
                            .putString("name", d.name)
                            .remove("trusted")
                            .apply()
                        saved = d
                        revision++
                    }
                    synced = true
                    if (snapshot != null) {
                        reload(listOf(Point("battery", now, p)))
                        bridge.battery(p)
                    }
                }
                snapshot -> {
                    val a = Protocol.activity(data)
                    state = state.copy(steps = a?.steps, activity = a)
                    if (a != null) {
                        reload(
                            listOf(
                                Point("steps", now, a.steps),
                                Point("m", now, a.metres),
                                Point("kcal", now, a.kcal),
                            )
                        )
                        bridge.steps(a.steps)
                    } else notice = R.string.steps_error
                }
                else -> {
                    val text = String(data).filter { !it.isISOControl() }.take(48)
                    if (text.isNotBlank()) state = state.copy(info = state.info + (id to text))
                    if (id == "2a29") trace("Profile ${link.profileLabel}")
                }
            }
        }
        if (op.packet != null) pacer.complete(op.packet[4].u(), SystemClock.elapsedRealtime())
        if (status == 0) op.written?.invoke()
        handler.postDelayed(next, 25)
    }

    private fun discover(g: BluetoothGatt) {
        handler.removeCallbacks(deadline)
        fun find(service: UUID, id: UUID, mask: Int) =
            g.getService(service)?.getCharacteristic(id)?.takeIf { it.properties and mask != 0 }
        level = find(Battery.service, Battery.level, 2)
        snapshot = find(StepCount.service, StepCount.snapshot, 2)
        tx = find(StepCount.service, uuid("fee2"), 12)
        rx = find(StepCount.service, uuid("fee3"), 48)
        faceData = find(StepCount.service, uuid("fee6"), 12)
        val details =
            g.services.map { s ->
                s.uuid.toString() +
                    "\n" +
                    s.characteristics.joinToString("\n") { c ->
                        val flags =
                            listOf(2 to "R", 4 to "WNR", 8 to "W", 16 to "N", 32 to "I").filter {
                                c.properties and it.first != 0
                            }
                        "  " +
                            c.uuid.toString().removeSuffix("-0000-1000-8000-00805f9b34fb") +
                            " " +
                            flags.joinToString(" ") { it.second }
                    }
            }
        state =
            state.copy(services = details, commands = tx != null && rx != null && snapshot != null)
        val battery = level ?: return fail(R.string.unsupported)
        queue.add(Operation(battery))
        snapshot?.let { queue.add(Operation(it)) }
        for (id in listOf("2a28", "2a26", "2a24", "2a29", "2a27")) {
            find(uuid("180a"), uuid(id), 2)?.let { queue.add(Operation(it)) }
        }
        pump()
    }

    private fun dispatch(gatt: BluetoothGatt, action: () -> Unit) {
        handler.post { if (connection === gatt) guarded(action) }
    }

    private val callback =
        object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                dispatch(gatt) {
                    trace("GATT $status → $newState")
                    when {
                        status != BluetoothGatt.GATT_SUCCESS ||
                            newState == BluetoothProfile.STATE_DISCONNECTED -> fail(R.string.lost)
                        newState == BluetoothProfile.STATE_CONNECTED &&
                            state.message == R.string.connecting -> {
                            waitFor(R.string.discovering)
                            if (!gatt.discoverServices()) fail(R.string.read_error)
                        }
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) =
                dispatch(gatt) {
                    if (state.message == R.string.discovering) {
                        if (status == 0) discover(gatt) else fail(R.string.read_error)
                    }
                }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) =
                dispatch(gatt) {
                    val op = active
                    if (op?.negotiate == true) {
                        if (status == 0 && mtu in 23..517) state = state.copy(mtu = mtu)
                        trace("MTU $mtu • GATT $status")
                        finish(op.ch, status)
                    } else if (
                        state.authorized && link.modern && (status != 0 || mtu != state.mtu)
                    ) {
                        fail(R.string.command_failed)
                    }
                }

            override fun onDescriptorWrite(
                gatt: BluetoothGatt,
                d: BluetoothGattDescriptor,
                status: Int,
            ) = dispatch(gatt) { finish(d.characteristic, status) }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, ch: Char, status: Int) =
                dispatch(gatt) { finish(ch, status) }

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun onCharacteristicRead(gatt: BluetoothGatt, ch: Char, status: Int) {
                if (Build.VERSION.SDK_INT < 33)
                    onCharacteristicRead(gatt, ch, ch.value?.copyOf() ?: byteArrayOf(), status)
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                ch: Char,
                value: ByteArray,
                status: Int,
            ) = dispatch(gatt) { finish(ch, status, value) }

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, ch: Char) {
                if (Build.VERSION.SDK_INT < 33)
                    onCharacteristicChanged(gatt, ch, ch.value?.copyOf() ?: byteArrayOf())
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, ch: Char, value: ByteArray) =
                dispatch(gatt) {
                    if (trusted()) {
                        if (ch === rx) frames.feed(value, ::incoming)
                        else if (ch.uuid == uuid("2a37")) Protocol.pulse(value)?.let { pulse(it) }
                    }
                }
        }

    private fun pulse(value: Int) {
        val now = System.currentTimeMillis()
        if (value in 1..255 && now - lastPulse >= 5000) {
            lastPulse = now
            reload(listOf(Point("pulse", now, value)))
        }
    }

    private fun incoming(code: Int, data: ByteArray) {
        val upload = faceUpload
        if (upload != null && code in listOf(0x29, 0x39, 0x6e, 0x74, 0x84, 0xb4, 0xba)) {
            if (upload.phase == FaceUpload.Phase.END) return
            when {
                code == 0xba && data.size >= 7 && data[0].u() == 0 -> {
                    val variant =
                        data.copyOfRange(1, 4).toString(Charsets.US_ASCII).filter {
                            it in 'A'..'Z' || it in '0'..'9'
                        }
                    trace("Face device · type $variant · platform ${data[4].u()}")
                }
                code == 0xba && data.size == 3 && data[0].u() == 1 ->
                    trace("Face block size · ${data[1].u() or (data[2].u() shl 8)} B")
                code == 0x84 ->
                    trace(
                        "Face templates · ${data.drop(2).take(16).joinToString(",") { it.u().toString() }}"
                    )
                code == 0xb4 && data.firstOrNull()?.u() == 0x10 -> {
                    val support = JieliFaceSupport.read(data)
                    if (support != null) {
                        trace(
                            "JieLi face templates · ${support.templates.joinToString(",")} · max ${support.maxBytes} B"
                        )
                        state = state.copy(templates = support.templates)
                    } else trace("JieLi face template reply · ${data.size} B")
                }
                code == 0xb4 && data.size >= 2 && data[0].u() == 2 ->
                    trace("Face install result · ${data[1].u()}")
                code == 0x29 -> activeFace(data)?.let { trace("Face upload active slot · $it") }
                code == 0x39 -> trace("Photo layout reply · ${data.size} B")
            }
            if (faceReplies.size >= 8) {
                trace("Face reply queue exceeded · ${upload.phase.name}")
                stopFaceUpload(upload.interrupted())
            } else {
                faceReplies.add(code to data.copyOf())
                handler.post(next)
            }
            return
        }
        trace("RX 0x" + code.toString(16) + " · " + data.size + " B")
        val now = System.currentTimeMillis()
        val first = data.firstOrNull()?.u()
        when (code) {
            187 -> {
                val limit = WatchLink.messageLimit(data) ?: return
                state = state.copy(messageLimit = limit)
                trace("Message limit $limit B")
                if (
                    restore.consumeLimit(
                        trusted() && link.canRelay && remembered(),
                        enabled("resumeRelay"),
                    )
                ) {
                    setForwarding(true)
                }
            }
            37 ->
                state =
                    state.copy(features = data.map { it.u() }.filter { it in 1..127 }.distinct())
            41 -> activeFace(data)?.let { state = state.copy(activeFace = it) }
            186 ->
                if (data.size == 3 && first == 2) {
                    state = state.copy(faceCatalogueVersions = data[1].u() to data[2].u())
                }
            166 ->
                Protocol.faces(data)?.let {
                    state = state.copy(faces = it)
                    trace("Watch face slots · ${it.joinToString(",")}")
                }
            180 -> JieliFaceSupport.read(data)?.let { state = state.copy(templates = it.templates) }
            132 ->
                if (data.size > 2)
                    state = state.copy(templates = data.drop(2).map { it.u() }.distinct())
            109 ->
                if (first != null && first in 1..254) {
                    handler.removeCallbacks(stopPulse)
                    pulse(first)
                }
            107 ->
                if (first != null && first in 1..100) {
                    handler.removeCallbacks(stopOxygen)
                    reload(listOf(Point("oxygen", now, first)))
                }
            0x2f,
            0x8e -> receiveVitalSettings(code, data)
            50 ->
                Protocol.sleepTimeline(data)?.let { timeline ->
                    val zone = ZoneId.systemDefault()
                    val date = sleepDate(Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime())
                    reload(sleepReadings(date, zone, timeline), mapOf(date to data))
                }
            0x33 -> sleepHistory?.receive(code, data)
            0x3c,
            0xb6 -> {
                if (code == 0xb6) sleepHistory?.receive(code, data)
                receiveTimedVital(code, data, now)
            }
            188 ->
                Protocol.sleep(data, nap = true)?.let {
                    reload(listOf(Point("nap", now, it.total)))
                }
            178 ->
                reload(
                    Protocol.workouts(data)
                        .filter { it.first in 1..now }
                        .map { Point("training", it.first, it.second) }
                )
            54 ->
                if (first != null && first in 0..19 && first == heartPage && data.size == 73) {
                    val start =
                        LocalDate.now()
                            .atStartOfDay(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                    val records =
                        (1..72).map {
                            Point("pulse", start + (first * 72 + it - 1) * 60000L, data[it].u())
                        }
                    reload(records.filter { it.at <= now && it.value in 1..254 })
                    heartPage = if (first == 19) -1 else first + 1
                    if (heartPage >= 0) send(Protocol.command(54, heartPage), silent = true)
                }
            98 -> if (enabled("phone")) bridge.ring(first == null || first == 0)
            103 -> if (enabled("music") && first != null) bridge.music(first)
            102 -> if (visible) camera?.invoke()
            83 -> if (cameraExit(data)) exitCamera?.invoke()
        }
    }

    private fun fail(reason: Int) {
        val services = state.services
        val wasConnected = synced
        if (active?.automaticWeather == true || queue.any { it.automaticWeather }) weather.disable()
        if (active?.packet != null || reason == R.string.command_failed) set("resumeRelay", false)
        if (state.authorized)
            trace("Session ended • ${link.profileLabel} • MTU ${link.mtu} • controls cleared")
        val retry = state.selected?.address != null && state.selected?.address == saved?.address
        reset()
        state = WatchState(reason, services = services)
        if (wasConnected && enabled("alertLost")) bridge.alert(301, R.string.lost)
        if (retry && !paused && (visible || service)) handler.postDelayed(reconnect, 30000)
    }

    fun reset() {
        stopRadio()
        finishSleepHistory()
        importingVital = null
        timedVitalHistory = null
        pendingVitalSettings = null
        vitalMinutes.clear()
        desiredVitalMinutes = null
        faceUpload?.let {
            trace("Face link closed · ${it.phase.name} · ${it.percent}%")
            finishFace(it.interrupted())
        }
        listOf(
                deadline,
                next,
                reconnect,
                stopPulse,
                stopOxygen,
                faceDeadline,
                vitalSettingsEnd,
                vitalHistoryEnd,
            )
            .forEach { handler.removeCallbacks(it) }
        val old = connection
        connection = null
        level = null
        snapshot = null
        tx = null
        rx = null
        faceData = null
        frames.clear()
        weather.disconnected()
        restore = RestorePlan()
        rememberOnSuccess = false
        checkRelay = false
        camera = null
        exitCamera = null
        pacer.clear()
        lastRelay = -10000L
        active = null
        synced = false
        queue.clear()
        heartPage = -1
        bridge.ring(false)
        runCatching { old?.disconnect() }
        runCatching { old?.close() }
        state = WatchState()
    }
}
