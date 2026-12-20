package io.github.trotsvitalya.unboundwatch

import android.Manifest.permission
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel

val scanPermissions = if (Build.VERSION.SDK_INT >= 31) {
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
    val supportsSteps: Boolean = false,
    val readingSteps: Boolean = false,
    val steps: Int? = null,
    val stepError: Boolean = false
)

// All state transitions run on the main looper. Callbacks from retired sessions are ignored.
@SuppressLint("MissingPermission")
class WatchModel(private val app: Application) : AndroidViewModel(app) {
    var state by mutableStateOf(WatchState())
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val adapter get() = app.getSystemService(BluetoothManager::class.java)?.adapter
    private var scan: ScanCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private var connection: BluetoothGatt? = null
    private var level: BluetoothGattCharacteristic? = null
    private var snapshot: BluetoothGattCharacteristic? = null
    private val deadline = Runnable { fail(R.string.timeout) }
    private val scanEnd = Runnable { stopSearch() }

    private fun guarded(action: () -> Unit) {
        try {
            when {
                scanPermissions.any { app.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED } ->
                    fail(if (Build.VERSION.SDK_INT >= 31) R.string.permission else R.string.location)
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
        guarded {
            if (Build.VERSION.SDK_INT < 31) {
                val manager = app.getSystemService(LocationManager::class.java)
                if (manager == null || !androidx.core.location.LocationManagerCompat.isLocationEnabled(manager)) {
                    return@guarded fail(R.string.location)
                }
            }
            val radio = adapter?.bluetoothLeScanner ?: return@guarded fail(R.string.bluetooth_off)
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    handler.post {
                        if (scan !== this) return@post
                        guarded {
                            val address = result.device.address
                            val prior = state.nearby.firstOrNull { it.address == address }
                            val name = result.scanRecord?.deviceName ?: prior?.name ?: result.device.name
                            val device = Device(name, address, result.rssi)
                            val list = state.nearby.filterNot { it.address == address } + device
                            state = state.copy(nearby = list.sortedWith(
                                compareByDescending<Device> { it.name?.contains("X20", true) == true }
                                    .thenBy { it.name == null }.thenBy { it.address }
                            ))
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
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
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
        state = state.copy(message = if (state.nearby.isEmpty()) R.string.empty else R.string.choose)
    }

    private fun waitFor(message: Int) {
        state = state.copy(message = message, percent = null, readAt = null)
        handler.removeCallbacks(deadline)
        handler.postDelayed(deadline, 15000)
    }

    fun connect(device: Device) {
        reset()
        guarded {
            val remote = adapter?.getRemoteDevice(device.address) ?: return@guarded fail(R.string.bluetooth_off)
            state = WatchState(selected = device)
            waitFor(R.string.connecting)
            connection = remote.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
            if (connection == null) fail(R.string.lost)
        }
    }

    fun refresh() = guarded {
        if (state.readingSteps || state.message == R.string.reading) return@guarded
        val characteristic = level ?: return@guarded fail(R.string.unsupported)
        state = state.copy(steps = null, stepError = false)
        waitFor(R.string.reading)
        if (connection?.readCharacteristic(characteristic) != true) fail(R.string.read_error)
    }

    fun readSteps() = guarded {
        val characteristic = snapshot ?: return@guarded
        if (state.readingSteps || state.percent == null) return@guarded
        state = state.copy(readingSteps = true, steps = null, stepError = false)
        if (connection?.readCharacteristic(characteristic) == true) {
            handler.postDelayed(deadline, 15000)
        } else {
            state = state.copy(readingSteps = false, stepError = true)
        }
    }

    private fun dispatch(gatt: BluetoothGatt, action: () -> Unit) {
        handler.post { if (connection === gatt) guarded(action) }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            dispatch(gatt) {
                when {
                    status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED ->
                        fail(R.string.lost)
                    newState == BluetoothProfile.STATE_CONNECTED && state.message == R.string.connecting -> {
                        waitFor(R.string.discovering)
                        if (!gatt.discoverServices()) fail(R.string.read_error)
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            dispatch(gatt) {
                if (state.message != R.string.discovering) return@dispatch
                if (status != BluetoothGatt.GATT_SUCCESS) return@dispatch fail(R.string.read_error)
                state = state.copy(services = gatt.services.map { it.uuid.toString() }.sorted())
                fun readable(service: java.util.UUID, id: java.util.UUID) =
                    gatt.services.filter { it.uuid == service }
                        .mapNotNull { it.getCharacteristic(id) }
                        .firstOrNull { it.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0 }
                level = readable(Battery.service, Battery.level)
                snapshot = readable(StepCount.service, StepCount.snapshot)
                state = state.copy(supportsSteps = snapshot != null)
                refresh()
            }
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int
        ) {
            if (Build.VERSION.SDK_INT < 33) {
                received(gatt, characteristic, characteristic.value?.copyOf() ?: byteArrayOf(), status)
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int
        ) = received(gatt, characteristic, value, status)
    }

    private fun received(
        gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int
    ) {
        dispatch(gatt) {
            if (state.readingSteps && characteristic === snapshot) {
                handler.removeCallbacks(deadline)
                val count = if (status == BluetoothGatt.GATT_SUCCESS) StepCount.decode(value) else null
                state = state.copy(steps = count, readingSteps = false, stepError = count == null)
                return@dispatch
            }
            if (state.message != R.string.reading || characteristic !== level) return@dispatch
            handler.removeCallbacks(deadline)
            val percent = Battery.decode(value)
            if (status != BluetoothGatt.GATT_SUCCESS || percent == null) {
                fail(R.string.read_error)
            } else {
                state = state.copy(message = R.string.updated, percent = percent, readAt = System.currentTimeMillis())
            }
        }
    }

    private fun fail(reason: Int) {
        val services = state.services
        reset()
        state = WatchState(reason, services = services)
    }

    fun reset() {
        stopRadio()
        handler.removeCallbacks(deadline)
        val old = connection
        connection = null
        level = null
        snapshot = null
        runCatching { old?.disconnect() }
        runCatching { old?.close() }
        state = WatchState()
    }

    override fun onCleared() = reset()
}
