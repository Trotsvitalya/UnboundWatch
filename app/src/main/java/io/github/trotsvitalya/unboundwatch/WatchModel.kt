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
import androidx.compose.runtime.getValue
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
    val templates: List<Int> = emptyList(),
    val commands: Boolean = false,
    val subscribed: Boolean = false,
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

    private data class Operation(
        val ch: Char,
        val packet: ByteArray? = null,
        val subscribe: Boolean = false,
    )

    private val queue = ArrayDeque<Operation>()
    private var active: Operation? = null
    val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val db = Journal(app)
    val log = mutableStateListOf<String>()
    var history by mutableStateOf(emptyList<Point>())
    var forecast by mutableStateOf<Forecast?>(null)
    var service by mutableStateOf(false)
    var starting = false
    var visible = false
    var notice by mutableStateOf(0)
    var saved by mutableStateOf(savedDevice())
    var revision by mutableStateOf(0)
    var camera: (() -> Unit)? = null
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
        if (active != null) runCatching { scanner?.stopScan(active) }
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
        if (!paused && state.message == R.string.idle) reconnect.run()
    }

    fun leave() {
        visible = false
        if (!service && !starting) reset()
    }

    fun disconnect(forget: Boolean = false) {
        paused = true
        reset()
        if (service) app.stopService(Intent(app, SyncService::class.java))
        if (forget) {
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

    fun trace(text: String) {
        if (log.size >= 120) log.removeAt(0)
        log.add(SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date()) + " " + text)
    }

    fun diagnostics() =
        (listOf("UnboundWatch 0.3 • Android ${Build.VERSION.SDK_INT}") +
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

    fun trusted() = state.commands && state.selected?.address == prefs.getString("trusted", null)

    fun authorize() {
        if (!state.commands || state.selected == null) return
        prefs.edit().putString("trusted", state.selected?.address).apply()
        revision++
        guarded { subscribe() }
    }

    private fun subscribe() {
        if (!trusted()) return
        rx?.let { if (!state.subscribed) queue.add(Operation(it, subscribe = true)) }
        val hr = connection?.getService(uuid("180d"))?.getCharacteristic(uuid("2a37"))
        if (hr != null && hr.properties and 48 != 0) queue.add(Operation(hr, subscribe = true))
        if (enabled("syncClock")) send(*Protocol.clock().toTypedArray(), silent = true)
        pump()
    }

    fun send(vararg packets: ByteArray, silent: Boolean = false) {
        if (!trusted() || tx == null || queue.size > 30) {
            if (!silent) notice = R.string.not_ready
            return
        }
        packets.forEach { packet ->
            trace("TX 0x" + packet[4].u().toString(16) + " · " + packet.size + " B")
            for (i in packet.indices step 20) queue.add(
                Operation(tx!!, packet.copyOfRange(i, minOf(i + 20, packet.size)))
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
        val op = queue.removeFirstOrNull()
        if (op == null) {
            state = state.copy(busy = false)
            return
        }
        state = state.copy(busy = true)
        active = op
        val ch = op.ch
        val accepted =
            when {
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
                    val type =
                        if (ch.properties and Char.PROPERTY_WRITE != 0) Char.WRITE_TYPE_DEFAULT
                        else Char.WRITE_TYPE_NO_RESPONSE
                    if (Build.VERSION.SDK_INT >= 33)
                        g.writeCharacteristic(ch, op.packet, type) == BluetoothStatusCodes.SUCCESS
                    else {
                        ch.writeType = type
                        ch.value = op.packet
                        g.writeCharacteristic(ch)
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
        if (status != 0) {
            if (ch === level) return fail(R.string.read_error)
            if (op.packet != null) {
                queue.removeAll { it.packet != null }
                notice = R.string.command_failed
            } else if (ch === snapshot) notice = R.string.steps_error
            else if (ch === rx) notice = R.string.command_failed
        } else if (op.subscribe) {
            if (ch === rx) state = state.copy(subscribed = true)
        } else if (data != null) {
            val now = System.currentTimeMillis()
            when (ch) {
                level -> {
                    val p = Battery.decode(data) ?: return fail(R.string.read_error)
                    state = state.copy(message = R.string.updated, percent = p, readAt = now)
                    val d = state.selected!!
                    if (snapshot != null && saved?.address != d.address) {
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
                }
            }
        }
        handler.postDelayed(next, if (op.packet != null) 70 else 25)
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
        state = state.copy(services = details, commands = tx != null && snapshot != null)
        val battery = level ?: return fail(R.string.unsupported)
        queue.add(Operation(battery))
        snapshot?.let { queue.add(Operation(it)) }
        for (id in listOf("2a28", "2a26", "2a24", "2a29", "2a27")) {
            find(uuid("180a"), uuid(id), 2)?.let { queue.add(Operation(it)) }
        }
        if (trusted()) subscribe() else pump()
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
            37 ->
                state =
                    state.copy(features = data.map { it.u() }.filter { it in 1..127 }.distinct())
            166 -> state = state.copy(faces = Protocol.faces(data))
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
        }
    }

    private fun fail(reason: Int) {
        val services = state.services
        val wasConnected = synced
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
