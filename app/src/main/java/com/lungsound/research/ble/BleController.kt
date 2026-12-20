package com.lungsound.research.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.lungsound.research.ui.BleDeviceUi
import com.lungsound.research.ui.BleUiState
import java.util.Locale

/**
 * BLE controller for a Mintti Smartho-D2.
 *
 * Protocol constants and packet framing were recovered from the official Android SDK
 * (com.kl.minttisdk.ble.BleConstants / BleManager / the 158-byte audio handler):
 *
 *  service 00000001-0000-1000-8000-00805f9b34fb
 *  audio   00000003-0000-1000-8000-00805f9b34fb (notify)
 *  mode    00000008-0000-1000-8000-00805f9b34fb (write)
 *
 * 158-byte notification:
 *   [0..7] header (byte 2 is a packet serial), [8..37] speaker ADPCM,
 *   [38..157] microphone PCM16 little-endian (60 samples @ 8 kHz).
 *
 * Enabling the audio CCCD starts the stream; there is no separate start command in the vendor SDK.
 */
class BleController(
    private val context: Context,
    private val onState: (BleUiState) -> Unit,
    private val onAudioSamples: (FloatArray) -> Unit = {},
) {
    private val handler = Handler(Looper.getMainLooper())
    private val scanner by lazy {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
    }
    private var state = BleUiState(
        supported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE),
    )
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private val seen = LinkedHashMap<String, BleDeviceUi>()
    private val maxScanDevices = 50
    private var lastScanPublishAt = 0L
    private val maxScanDurationMs = 30_000L
    private val scanTimeout = Runnable {
        if (scanning) pauseScan()
    }
    private var notificationBytes = 0L
    private var notificationCount = 0L
    private var decodedSamples = 0L
    private var lastStatsAt = 0L
    private var audioCharacteristic: BluetoothGattCharacteristic? = null
    private var discoveryStarted = false
    private var audioNotifyEnabled = false
    private var lastPacketLength: Int? = null
    private var mtu: Int? = null

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = safeName(device)
            val address = device.address
            val previous = seen[address]
            val display = when {
                !name.isNullOrBlank() -> name
                previous != null -> previous.name
                else -> "未命名设备"
            }
            val isNew = !seen.containsKey(address)
            if (!isNew && seen.size >= maxScanDevices) return
            if (!isNew) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastScanPublishAt < 500L) return
                lastScanPublishAt = now
            } else {
                lastScanPublishAt = SystemClock.elapsedRealtime()
            }
            seen[address] = BleDeviceUi(display, address, result.rssi)
            publish(
                state.copy(
                    devices = seen.values.sortedByDescending { it.rssi }.take(maxScanDevices),
                    scanning = scanning,
                ),
            )
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            publish(
                state.copy(
                    scanning = false,
                    scanPaused = false,
                    status = "扫描失败（错误码 $errorCode）",
                    error = "BLE 扫描失败，错误码 $errorCode",
                ),
            )
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == 0) {
                this@BleController.gatt = gatt
                discoveryStarted = false
                audioCharacteristic = null
                audioNotifyEnabled = false
                mtu = null
                val name = safeName(gatt.device) ?: gatt.device.address
                publish(
                    state.copy(
                        connectedName = name,
                        status = "已连接 $name，正在协商 MTU 并发现服务…",
                        services = emptyList(),
                        mtu = null,
                        error = null,
                        audioPacketCount = 0,
                        decodedSamples = 0,
                    ),
                )
                // The official SDK does not request an MTU, but 158-byte notifications require
                // at least 161. Request a large MTU explicitly and fall back gracefully.
                val requested = try {
                    gatt.requestMtu(517)
                } catch (_: Exception) {
                    false
                }
                handler.postDelayed({
                    if (!discoveryStarted) startServiceDiscovery(gatt)
                }, if (requested) 900L else 100L)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                notificationBytes = 0
                notificationCount = 0
                decodedSamples = 0
                audioCharacteristic = null
                audioNotifyEnabled = false
                try {
                    gatt.close()
                } catch (_: Exception) {
                }
                if (this@BleController.gatt === gatt) this@BleController.gatt = null
                publish(
                    state.copy(
                        connectedName = null,
                        connectingAddress = null,
                        services = emptyList(),
                        mtu = null,
                        audioPacketCount = 0,
                        decodedSamples = 0,
                        lastPacketLength = null,
                        status = "已断开",
                    ),
                )
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            this@BleController.mtu = mtu
            publish(
                state.copy(
                    mtu = mtu,
                    status = if (status == BluetoothGatt.GATT_SUCCESS) {
                        "MTU 已协商为 $mtu，正在发现 GATT 服务…"
                    } else {
                        "MTU 协商失败（$status），继续发现服务…"
                    },
                ),
            )
            startServiceDiscovery(gatt)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                publish(state.copy(status = "GATT 服务发现失败：$status", error = "服务发现失败"))
                return
            }
            val services = gatt.services.orEmpty().map { service ->
                val chars = service.characteristics.orEmpty().map { characteristic ->
                    val props = mutableListOf<String>()
                    if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                        props += "notify"
                    }
                    if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) {
                        props += "indicate"
                    }
                    if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
                        props += "write"
                    }
                    if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) {
                        props += "read"
                    }
                    "${characteristic.uuid} [${props.joinToString(",").ifBlank { "—" }}]"
                }
                service.uuid.toString() to chars
            }
            audioCharacteristic = gatt.getService(D2AudioCodec.DATA_SERVICE_UUID)
                ?.getCharacteristic(D2AudioCodec.AUDIO_CHARACTERISTIC_UUID)
            val found = audioCharacteristic != null
            publish(
                state.copy(
                    services = services,
                    status = if (found) {
                        "服务发现完成，正在订阅 D2 音频特征…"
                    } else {
                        "服务发现完成，但没有找到 D2 音频特征（00000003…）"
                    },
                    error = if (found) null else "未找到兼容的 D2 音频服务；请确认连接的是 Smartho-D2。",
                ),
            )
            if (found) enableAudioNotifications(gatt, audioCharacteristic!!)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            @Suppress("DEPRECATION")
            handleNotification(characteristic, characteristic.value)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleNotification(characteristic, value)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (descriptor.characteristic.uuid == D2AudioCodec.AUDIO_CHARACTERISTIC_UUID) {
                audioNotifyEnabled = status == BluetoothGatt.GATT_SUCCESS
                publish(
                    state.copy(
                        status = if (audioNotifyEnabled) {
                            "D2 音频通知已开启，等待 8 kHz PCM 数据…"
                        } else {
                            "D2 音频通知开启失败（$status）"
                        },
                        error = if (audioNotifyEnabled) null else "无法订阅 D2 音频流",
                    ),
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startServiceDiscovery(gatt: BluetoothGatt) {
        if (discoveryStarted) return
        discoveryStarted = true
        if (!gatt.discoverServices()) {
            publish(state.copy(status = "discoverServices 调用失败", error = "无法发现 GATT 服务"))
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableAudioNotifications(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
        try {
            if (!gatt.setCharacteristicNotification(characteristic, true)) {
                publish(state.copy(status = "setCharacteristicNotification 失败", error = "无法启用音频通知"))
                return
            }
            val descriptor = characteristic.getDescriptor(D2AudioCodec.CCCD_UUID)
            if (descriptor == null) {
                publish(state.copy(status = "音频特征缺少 CCCD 描述符", error = "无法启用音频通知"))
                return
            }
            @Suppress("DEPRECATION")
            descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            if (!gatt.writeDescriptor(descriptor)) {
                publish(state.copy(status = "writeDescriptor 失败", error = "无法启用音频通知"))
            }
        } catch (t: Throwable) {
            publish(state.copy(status = "订阅音频异常：${t.message}", error = t.message))
        }
    }

    private fun handleNotification(characteristic: BluetoothGattCharacteristic, value: ByteArray?) {
        if (characteristic.uuid != D2AudioCodec.AUDIO_CHARACTERISTIC_UUID || value == null) return
        notificationCount++
        notificationBytes += value.size
        lastPacketLength = value.size
        val samples = D2AudioCodec.decodeMicrophonePacket(value)
        if (samples != null) {
            decodedSamples += samples.size
            onAudioSamples(samples)
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastStatsAt > 250) {
            lastStatsAt = now
            publish(
                state.copy(
                    status = String.format(
                        Locale.US,
                        "D2 音频包 %d · 已解码 %d 采样 · 最近包 %d bytes · MTU %s",
                        notificationCount,
                        decodedSamples,
                        value.size,
                        mtu?.toString() ?: "?",
                    ),
                    audioPacketCount = notificationCount,
                    decodedSamples = decodedSamples,
                    lastPacketLength = value.size,
                ),
            )
        }
    }

    /**
     * Microphone samples are raw PCM16 LE. The speaker channel is ADPCM and is not needed for
     * lung-sound analysis. Unknown formats are counted for diagnostics but not decoded.
     */
    @SuppressLint("MissingPermission")
    fun hasPermissions(): Boolean {
        val required = requiredPermissions()
        return required.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (!state.supported) {
            publish(state.copy(error = "此设备不支持 BLE", status = "BLE 不可用"))
            return
        }
        if (!hasPermissions()) {
            publish(state.copy(error = "缺少蓝牙扫描权限", status = "请先授予蓝牙权限"))
            return
        }
        val adapter = bluetoothAdapter()
        if (adapter == null || !adapter.isEnabled) {
            publish(state.copy(error = "蓝牙未开启", status = "请先在系统设置中开启蓝牙"))
            return
        }
        if (scanning) {
            scanning = false
            handler.removeCallbacks(scanTimeout)
            try {
                scanner?.stopScan(scanCallback)
            } catch (_: Exception) {
            }
        }
        seen.clear()
        lastScanPublishAt = 0L
        scanning = true
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        publish(
            state.copy(
                scanning = true,
                scanPaused = false,
                devices = emptyList(),
                error = null,
                status = "Scanning for BLE devices (up to 30 seconds)…",
            ),
        )
        try {
            scanner?.startScan(null, settings, scanCallback)
            scheduleScanTimeout()
        } catch (t: Throwable) {
            scanning = false
            publish(state.copy(scanning = false, scanPaused = false, error = "无法开始扫描：${t.message}"))
        }
    }

    private fun scheduleScanTimeout() {
        handler.removeCallbacks(scanTimeout)
        handler.postDelayed(scanTimeout, maxScanDurationMs)
    }

    @SuppressLint("MissingPermission")
    fun pauseScan() {
        if (!scanning) return
        scanning = false
        handler.removeCallbacks(scanTimeout)
        try {
            scanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        publish(
            state.copy(
                scanning = false,
                scanPaused = true,
                devices = seen.values.sortedByDescending { it.rssi }.take(maxScanDevices),
                status = "Scan paused · ${seen.size} device(s) found",
            ),
        )
    }

    @SuppressLint("MissingPermission")
    fun resumeScan() {
        if (scanning || !state.scanPaused) return
        if (!hasPermissions()) {
            publish(state.copy(error = "缺少蓝牙扫描权限", scanPaused = false))
            return
        }
        val adapter = bluetoothAdapter()
        if (adapter == null || !adapter.isEnabled) {
            publish(state.copy(error = "蓝牙未开启", scanPaused = false))
            return
        }
        scanning = true
        publish(
            state.copy(
                scanning = true,
                scanPaused = false,
                error = null,
                status = "Resuming BLE scan…",
            ),
        )
        try {
            scanner?.startScan(null, ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build(), scanCallback)
            scheduleScanTimeout()
        } catch (t: Throwable) {
            scanning = false
            publish(state.copy(scanning = false, scanPaused = false, error = "无法继续扫描：${t.message}"))
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!scanning && !state.scanPaused) return
        scanning = false
        handler.removeCallbacks(scanTimeout)
        try {
            scanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        publish(
            state.copy(
                scanning = false,
                scanPaused = false,
                devices = seen.values.sortedByDescending { it.rssi }.take(maxScanDevices),
                status = "扫描结束，找到 ${seen.size} 个设备",
            ),
        )
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        if (!hasPermissions()) {
            publish(state.copy(error = "缺少蓝牙连接权限"))
            return
        }
        val adapter = bluetoothAdapter() ?: run {
            publish(state.copy(error = "蓝牙不可用"))
            return
        }
        stopScan()
        disconnect()
        publish(
            state.copy(
                connectingAddress = address,
                connectedName = null,
                error = null,
                audioPacketCount = 0,
                decodedSamples = 0,
                status = "正在连接 $address…",
            ),
        )
        try {
            val device = adapter.getRemoteDevice(address)
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (t: Throwable) {
            publish(state.copy(connectingAddress = null, error = "连接失败：${t.message}"))
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        audioNotifyEnabled = false
        audioCharacteristic = null
        discoveryStarted = false
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        publish(
            state.copy(
                connectedName = null,
                connectingAddress = null,
                services = emptyList(),
                mtu = null,
                audioPacketCount = 0,
                decodedSamples = 0,
                lastPacketLength = null,
                status = "已断开",
            ),
        )
    }

    fun close() {
        handler.removeCallbacks(scanTimeout)
        stopScan()
        disconnect()
        handler.removeCallbacksAndMessages(null)
    }

    private fun publish(next: BleUiState) {
        val perm = hasPermissions()
        state = next.copy(permissionGranted = perm)
        handler.post { onState(state) }
    }

    @SuppressLint("MissingPermission")
    private fun safeName(device: BluetoothDevice): String? {
        return try {
            if (hasPermissions()) device.name else null
        } catch (_: Exception) {
            null
        }
    }

    private fun bluetoothAdapter(): BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter
}
