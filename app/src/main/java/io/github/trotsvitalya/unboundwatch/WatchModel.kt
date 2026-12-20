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
    )

    private val queue = ArrayDeque<Operation>()
    private var active: Operation? = null
    val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val db = Journal(app)
    val log = mutableStateListOf<String>()
    var history by mutableStateOf(emptyList<Point>())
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

    fun reload(records: List<Point> = emptyList()) {
        db.executor.execute {
            runCatching {
                    if (records.isNotEmpty()) db.insert(records)
                    val result = db.overview()
                    handler.post { history = result }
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
                "UnboundWatch 0.3.4 • Android ${Build.VERSION.SDK_INT} • ${link.profileLabel} • MTU ${link.mtu} • capacity ${link.capacity}"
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

    fun readFaces(): Boolean {
        if (!trusted() || state.busy) return false
        state = state.copy(faces = null, activeFace = null)
        return send(
            Protocol.command(166, 1),
            Protocol.command(41),
            Protocol.command(132),
            silent = true,
        )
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

    private val next = Runnable { guarded { pump() } }

    @Suppress("DEPRECATION")
    private fun pump() {
        val g = connection ?: return
        if (active != null) return
        handler.removeCallbacks(next)
        val wait = pacer.waitMs(SystemClock.elapsedRealtime())
        if (wait > 0) {
            state = state.copy(busy = true)
            handler.postDelayed(next, wait)
            return
        }
        val op = queue.removeFirstOrNull()
        if (op == null) {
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
                        val noResponse = ch.properties and Char.PROPERTY_WRITE_NO_RESPONSE != 0
                        val type =
                            if (
                                noResponse &&
                                    (!link.modern || ch.properties and Char.PROPERTY_WRITE == 0)
                            )
                                Char.WRITE_TYPE_NO_RESPONSE
                            else Char.WRITE_TYPE_DEFAULT
                        trace("TX 0x" + packet[4].u().toString(16) + " · " + packet.size + " B")
                        if (Build.VERSION.SDK_INT >= 33)
                            g.writeCharacteristic(ch, packet, type) == BluetoothStatusCodes.SUCCESS
                        else {
                            ch.writeType = type
                            ch.value = packet
                            g.writeCharacteristic(ch)
                        }
                    }
                }
                else -> g.readCharacteristic(ch)
            }
        if (accepted) handler.postDelayed(deadline, 15000) else finish(ch, -1)
    }

    private fun finish(ch: Char, status: Int, data: ByteArray? = null) {
        val op = active ?: return
        if (op.ch !== ch) return
        handler.removeCallbacks(deadline)
        active = null
        val id = ch.uuid.toString().substring(4, 8)
        trace("$id · GATT $status")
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
            166 ->
                Protocol.faces(data)?.let {
                    state = state.copy(faces = it)
                    trace("Watch face slots · ${it.joinToString(",")}")
                }
            132 ->
                if (data.size >= 2)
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
            50,
            188 ->
                Protocol.sleep(data, code == 188)?.let {
                    if (code == 188) reload(listOf(Point("nap", now, it.total)))
                    else
                        reload(
                            listOf(
                                Point("sleep", now, it.total),
                                Point("light", now, it.light),
                                Point("deep", now, it.deep),
                                Point("rem", now, it.rem),
                            )
                        )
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
        listOf(deadline, next, reconnect, stopPulse, stopOxygen).forEach {
            handler.removeCallbacks(it)
        }
        val old = connection
        connection = null
        level = null
        snapshot = null
        tx = null
        rx = null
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
