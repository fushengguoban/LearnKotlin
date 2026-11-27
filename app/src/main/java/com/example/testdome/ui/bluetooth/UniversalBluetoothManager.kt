package com.example.testdome.ui.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.testdome.ui.bluetooth.BleProtocolHelper.toHexString
import com.example.testdome.ui.bluetooth.BleProtocolHelper.toPrintableText
import com.example.testdome.ui.bluetooth.BleProtocolHelper.toUnsignedDecString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * 通用蓝牙设备管理器（支持全量扫描选择设备 + BLE GATT 通信 + 经典蓝牙 SPP 串口通信）
 *
 * 核心能力：
 * 1. 不锁定任何特定设备名，支持发现周围全部 BLE 设备、经典蓝牙设备及系统已配对设备；
 * 2. 支持用户先在列表中点击选择任意目标蓝牙设备，查看广播详情后再发起连接；
 * 3. BLE GATT 模式：自动枚举所有服务/特征，串行化自动订阅全部 Notify/Indicate 特征，支持读写任意特征；
 * 4. 经典蓝牙 SPP 模式：基于标准串口 UUID (00001101-...) 建立 RFCOMM Socket 双向字节流通信；
 * 5. 所有蓝牙返回数据统一以结构化格式打印至 Logcat (TAG: BT_TERMINAL) 与界面实时日志流。
 */
@SuppressLint("MissingPermission")
class UniversalBluetoothManager(context: Context) {

    companion object {
        const val LOG_TAG = "BT_TERMINAL"
        private const val BLE_SCAN_TIMEOUT_MS = 20_000L
        private const val GATT_OP_TIMEOUT_MS = 3_500L
        private const val MAX_UI_LOGS = 500

        /**
         * 获取当前系统版本所需的蓝牙权限：
         * - Android 12+ (API 31+) 配合 Manifest 中的 neverForLocation 仅需 BLUETOOTH_SCAN 与 BLUETOOTH_CONNECT；
         * - Android 11 及以下需定位权限以进行 BLE 扫描。
         */
        fun permissionsToRequest(): Array<String> {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                )
            } else {
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            }
        }

        fun hasRequiredPermissions(context: Context): Boolean {
            return permissionsToRequest().all { perm ->
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            }
        }

        /**
         * Android 11 及以下系统进行 BLE 扫描必须打开系统定位开关；Android 12+ 已声明 neverForLocation 无需强制开启 GPS
         */
        fun isLocationEnabledIfNeeded(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return true
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return true
            return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    // BLE GATT 连接对象与状态
    private var bluetoothGatt: BluetoothGatt? = null
    private var isBleScannerActive = false
    private val subscribedCharKeys = HashSet<String>()

    // 经典蓝牙 SPP 连接对象与读取协程
    private var sppSocket: BluetoothSocket? = null
    private var sppReaderJob: Job? = null

    // 串行化 GATT 操作队列
    private sealed class GattOp {
        data class Subscribe(
            val serviceUuid: UUID,
            val characteristicUuid: UUID,
            val enable: Boolean
        ) : GattOp()

        data class Read(
            val serviceUuid: UUID,
            val characteristicUuid: UUID
        ) : GattOp()

        data class Write(
            val serviceUuid: UUID,
            val characteristicUuid: UUID,
            val payload: ByteArray,
            val preferNoResponse: Boolean
        ) : GattOp()
    }

    private val gattQueue = ArrayDeque<GattOp>()
    private var isGattOpInFlight = false
    private val gattOpTimeoutRunnable = Runnable {
        if (isGattOpInFlight) {
            appendLog(
                BleLogType.ERROR,
                "GATT 操作超时",
                "上一条 GATT 请求超过 ${GATT_OP_TIMEOUT_MS}ms 未响应，自动继续执行后续队列"
            )
            isGattOpInFlight = false
            processNextGattOp()
        }
    }

    private val stopBleScanRunnable = Runnable {
        if (isBleScannerActive) {
            stopScan(reason = "已完成 ${BLE_SCAN_TIMEOUT_MS / 1000} 秒自动扫描")
        }
    }

    // ==================== 对外暴露的响应式状态 ====================

    private val _scanMode = MutableStateFlow(BtScanMode.BLE)
    val scanMode: StateFlow<BtScanMode> = _scanMode.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredBluetoothDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> = _discoveredDevices.asStateFlow()

    // 用户当前选中的目标蓝牙设备
    private val _selectedDevice = MutableStateFlow<DiscoveredBluetoothDevice?>(null)
    val selectedDevice: StateFlow<DiscoveredBluetoothDevice?> = _selectedDevice.asStateFlow()

    // 当前选用的通信协议（BLE GATT 或 经典蓝牙 SPP）
    private val _activeProtocol = MutableStateFlow(BtTransportProtocol.BLE_GATT)
    val activeProtocol: StateFlow<BtTransportProtocol> = _activeProtocol.asStateFlow()

    private val _connectionState = MutableStateFlow(BleConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _connectedDevice = MutableStateFlow<DiscoveredBluetoothDevice?>(null)
    val connectedDevice: StateFlow<DiscoveredBluetoothDevice?> = _connectedDevice.asStateFlow()

    private val _services = MutableStateFlow<List<BleServiceInfo>>(emptyList())
    val services: StateFlow<List<BleServiceInfo>> = _services.asStateFlow()

    private val _selectedWriteChar = MutableStateFlow<BleCharacteristicInfo?>(null)
    val selectedWriteChar: StateFlow<BleCharacteristicInfo?> = _selectedWriteChar.asStateFlow()

    private val _lastRxHex = MutableStateFlow<String?>(null)
    val lastRxHex: StateFlow<String?> = _lastRxHex.asStateFlow()

    private val _rxPacketCount = MutableStateFlow(0)
    val rxPacketCount: StateFlow<Int> = _rxPacketCount.asStateFlow()

    private val _logs = MutableStateFlow<List<BleLogEntry>>(emptyList())
    val logs: StateFlow<List<BleLogEntry>> = _logs.asStateFlow()

    private val logIdGenerator = AtomicLong(1L)
    private val timeFormatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    // 监听经典蓝牙扫描发现 & 配对状态变更广播
    private var isReceiverRegistered = false
    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    val extraName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)
                    if (device != null && !device.address.isNullOrBlank()) {
                        val name = extraName?.takeIf { it.isNotBlank() }
                            ?: runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                        upsertDiscoveredDevice(
                            DiscoveredBluetoothDevice(
                                name = name,
                                address = device.address,
                                rssi = if (rssi == Short.MIN_VALUE.toInt()) 0 else rssi,
                                isBonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
                                deviceType = runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN),
                                bluetoothDevice = device
                            )
                        )
                    }
                }

                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    if (_scanMode.value == BtScanMode.CLASSIC && _isScanning.value) {
                        _isScanning.value = false
                        appendLog(
                            BleLogType.SCAN,
                            "经典蓝牙扫描完成",
                            "共发现 ${_discoveredDevices.value.size} 台蓝牙设备"
                        )
                    }
                }

                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val addr = device?.address ?: return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                    if (_connectedDevice.value?.address == addr || _selectedDevice.value?.address == addr) {
                        val stateDesc = when (bondState) {
                            BluetoothDevice.BOND_BONDING -> "正在配对中..."
                            BluetoothDevice.BOND_BONDED -> "配对已完成"
                            BluetoothDevice.BOND_NONE -> "未配对 / 已解除配对"
                            else -> "状态 $bondState"
                        }
                        appendLog(BleLogType.CONNECT, "设备配对状态变化", "$addr -> $stateDesc")
                    }
                }
            }
        }
    }

    init {
        registerBluetoothReceiver()
        appendLog(
            BleLogType.INFO,
            "通用蓝牙调试终端已就绪",
            "第一步：扫描并点击选择目标蓝牙设备；第二步：连接设备并收发数据 | Logcat TAG: $LOG_TAG"
        )
    }

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    // ==================== 1. 选择设备与扫描模式控制 ====================

    fun setScanMode(mode: BtScanMode) {
        if (_scanMode.value == mode) return
        if (_isScanning.value) {
            stopScan(reason = "切换扫描模式为 ${mode.label}")
        }
        _scanMode.value = mode
    }

    fun selectDevice(device: DiscoveredBluetoothDevice) {
        _selectedDevice.value = device
        _activeProtocol.value = device.defaultProtocol
        appendLog(
            BleLogType.INFO,
            "已选中蓝牙设备: ${device.displayName}",
            "MAC: ${device.address} | 类型: ${device.deviceTypeLabel} | 默认协议: ${device.defaultProtocol.label}"
        )
    }

    fun setTransportProtocol(protocol: BtTransportProtocol) {
        _activeProtocol.value = protocol
    }

    /**
     * 启动通用蓝牙扫描（不锁定任何名称，先加载已配对设备，再扫描周围广播设备）
     */
    fun startScan(clearExisting: Boolean = true) {
        if (!hasRequiredPermissions(appContext)) {
            appendLog(BleLogType.ERROR, "缺少蓝牙权限", "请先授予蓝牙扫描与连接权限")
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null) {
            appendLog(BleLogType.ERROR, "不支持蓝牙", "当前设备未检测到蓝牙硬件")
            return
        }
        if (!adapter.isEnabled) {
            appendLog(BleLogType.ERROR, "蓝牙未开启", "请先打开手机系统蓝牙开关")
            return
        }

        stopScan(reason = "重新开始扫描", silent = true)

        if (clearExisting) {
            _discoveredDevices.value = emptyList()
        }

        // 1. 先载入系统已配对的蓝牙设备，方便直接选择已绑定的设备
        loadBondedDevices(adapter)

        // 2. 根据所选扫描模式启动 BLE 或 经典蓝牙发现
        when (_scanMode.value) {
            BtScanMode.BLE -> startBleScanInternal(adapter)
            BtScanMode.CLASSIC -> startClassicDiscoveryInternal(adapter)
        }
    }

    private fun loadBondedDevices(adapter: BluetoothAdapter) {
        runCatching {
            adapter.bondedDevices?.forEach { bonded ->
                val addr = bonded.address ?: return@forEach
                upsertDiscoveredDevice(
                    DiscoveredBluetoothDevice(
                        name = bonded.name?.takeIf { it.isNotBlank() },
                        address = addr,
                        rssi = 0,
                        isBonded = true,
                        deviceType = runCatching { bonded.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN),
                        bluetoothDevice = bonded
                    )
                )
            }
        }
        runCatching {
            bluetoothManager?.getConnectedDevices(BluetoothProfile.GATT)?.forEach { connected ->
                val addr = connected.address ?: return@forEach
                upsertDiscoveredDevice(
                    DiscoveredBluetoothDevice(
                        name = connected.name?.takeIf { it.isNotBlank() },
                        address = addr,
                        rssi = 0,
                        isBonded = runCatching { connected.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
                        deviceType = runCatching { connected.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_LE),
                        bluetoothDevice = connected
                    )
                )
            }
        }
    }

    private fun startBleScanInternal(adapter: BluetoothAdapter) {
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            appendLog(BleLogType.ERROR, "无法启动 BLE 扫描", "BluetoothLeScanner 当前不可用")
            return
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            scanner.startScan(null, settings, bleScanCallback)
            isBleScannerActive = true
            _isScanning.value = true
            mainHandler.removeCallbacks(stopBleScanRunnable)
            mainHandler.postDelayed(stopBleScanRunnable, BLE_SCAN_TIMEOUT_MS)
            appendLog(
                BleLogType.SCAN,
                "开始通用 BLE 低功耗蓝牙扫描",
                "正在扫描周围所有蓝牙设备，请在列表中点击选择要连接的设备..."
            )
        } catch (e: Exception) {
            appendLog(BleLogType.ERROR, "启动 BLE 扫描失败", e.message ?: e.toString())
        }
    }

    private fun startClassicDiscoveryInternal(adapter: BluetoothAdapter) {
        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            val started = adapter.startDiscovery()
            if (started) {
                _isScanning.value = true
                appendLog(
                    BleLogType.SCAN,
                    "开始经典蓝牙 (BR/EDR) 全量扫描",
                    "正在搜索周围可被发现的经典蓝牙与双模设备（约持续 12 秒）..."
                )
            } else {
                appendLog(
                    BleLogType.ERROR,
                    "经典蓝牙扫描启动失败",
                    "startDiscovery() 返回 false，请确认系统定位开关与权限已开启"
                )
            }
        } catch (e: Exception) {
            appendLog(BleLogType.ERROR, "启动经典蓝牙扫描异常", e.message ?: e.toString())
        }
    }

    fun stopScan(reason: String = "手动停止扫描", silent: Boolean = false) {
        mainHandler.removeCallbacks(stopBleScanRunnable)
        val wasScanning = _isScanning.value || isBleScannerActive
        if (isBleScannerActive) {
            isBleScannerActive = false
            runCatching {
                if (hasRequiredPermissions(appContext) && bluetoothAdapter?.isEnabled == true) {
                    bluetoothAdapter?.bluetoothLeScanner?.stopScan(bleScanCallback)
                }
            }
        }
        runCatching {
            if (hasRequiredPermissions(appContext) && bluetoothAdapter?.isDiscovering == true) {
                bluetoothAdapter?.cancelDiscovery()
            }
        }
        _isScanning.value = false
        if (wasScanning && !silent) {
            appendLog(
                BleLogType.SCAN,
                "已停止扫描",
                "$reason（当前列表共 ${_discoveredDevices.value.size} 台设备，有名称设备 ${_discoveredDevices.value.count { it.hasName }} 台）"
            )
        }
    }

    private val bleScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleBleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { handleBleScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            isBleScannerActive = false
            _isScanning.value = false
            appendLog(BleLogType.ERROR, "BLE 扫描失败", "ScanCallback 错误码: $errorCode")
        }
    }

    private fun handleBleScanResult(result: ScanResult) {
        val device = result.device ?: return
        val address = device.address ?: return

        val resolvedName = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
            ?: runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }

        val advertisedServices = result.scanRecord?.serviceUuids
            ?.map { BleProtocolHelper.shortUuid(it.uuid) }
            ?.distinct()
            .orEmpty()

        val rawAdv = result.scanRecord?.bytes?.takeIf { it.isNotEmpty() }?.toHexString(maxBytes = 24)
        val devType = runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_LE)

        val item = DiscoveredBluetoothDevice(
            name = resolvedName,
            address = address,
            rssi = result.rssi,
            isBonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
            deviceType = if (devType == BluetoothDevice.DEVICE_TYPE_UNKNOWN) BluetoothDevice.DEVICE_TYPE_LE else devType,
            serviceUuids = advertisedServices,
            rawAdvHex = rawAdv,
            bluetoothDevice = device
        )
        upsertDiscoveredDevice(item)
    }

    /**
     * 更新设备列表并保持稳定排序：
     * - 有名称设备 / 已配对设备始终排在未命名设备之前，避免周围大量匿名信标淹没真实设备；
     * - 已存在设备原地更新信号值与名称，不频繁跳动行位置，方便手指点击选择。
     */
    private fun upsertDiscoveredDevice(incoming: DiscoveredBluetoothDevice) {
        mainHandler.post {
            val current = _discoveredDevices.value.toMutableList()
            val idx = current.indexOfFirst { it.address == incoming.address }
            if (idx >= 0) {
                val old = current[idx]
                val mergedName = incoming.name ?: old.name
                val upgradedToNamed = !old.hasName && !mergedName.isNullOrBlank()
                val updated = incoming.copy(
                    name = mergedName,
                    rssi = if (incoming.rssi == 0 && old.rssi != 0) old.rssi else incoming.rssi,
                    serviceUuids = incoming.serviceUuids.ifEmpty { old.serviceUuids },
                    rawAdvHex = incoming.rawAdvHex ?: old.rawAdvHex,
                    bluetoothDevice = incoming.bluetoothDevice ?: old.bluetoothDevice
                )
                current[idx] = updated
                if (_selectedDevice.value?.address == updated.address) {
                    _selectedDevice.value = updated
                }
                if (upgradedToNamed) {
                    sortDevicesPriority(current)
                }
            } else {
                current.add(incoming)
                sortDevicesPriority(current)
                if (incoming.hasName) {
                    val svcStr = if (incoming.serviceUuids.isNotEmpty()) {
                        " | 服务: ${incoming.serviceUuids.joinToString()}"
                    } else ""
                    appendLog(
                        BleLogType.SCAN,
                        "发现设备: ${incoming.displayName}",
                        "MAC: ${incoming.address} | 类型: ${incoming.deviceTypeLabel} | 信号: ${if (incoming.rssi == 0) "已配对" else "${incoming.rssi} dBm"}$svcStr"
                    )
                }
            }
            _discoveredDevices.value = current
        }
    }

    private fun sortDevicesPriority(list: MutableList<DiscoveredBluetoothDevice>) {
        list.sortWith(
            compareByDescending<DiscoveredBluetoothDevice> { it.hasName }
                .thenByDescending { it.isBonded }
                .thenByDescending { if (it.rssi == 0) -65 else it.rssi }
        )
    }

    // ==================== 2. 连接控制（支持 BLE GATT 与 经典蓝牙 SPP） ====================

    fun connectSelectedDevice() {
        val target = _selectedDevice.value
        if (target == null) {
            appendLog(BleLogType.ERROR, "尚未选择蓝牙设备", "请先在设备列表中点击选择一台要连接的蓝牙设备")
            return
        }
        connect(target, _activeProtocol.value)
    }

    fun connect(
        target: DiscoveredBluetoothDevice,
        protocol: BtTransportProtocol = target.defaultProtocol
    ) {
        if (!hasRequiredPermissions(appContext)) {
            appendLog(BleLogType.ERROR, "连接失败", "缺少蓝牙连接权限 (BLUETOOTH_CONNECT)")
            return
        }
        _selectedDevice.value = target
        _activeProtocol.value = protocol

        // 连接前停止扫描，防止蓝牙底层射频冲突导致 133 错误或 Socket 超时
        if (_isScanning.value) {
            stopScan(reason = "开始连接设备 ${target.displayName}", silent = true)
        }

        closeAllConnections()

        val btDevice = target.bluetoothDevice
            ?: runCatching { bluetoothAdapter?.getRemoteDevice(target.address) }.getOrNull()
        if (btDevice == null) {
            appendLog(BleLogType.ERROR, "连接失败", "无效的蓝牙地址: ${target.address}")
            return
        }

        _connectedDevice.value = target
        _connectionState.value = BleConnectionState.CONNECTING

        when (protocol) {
            BtTransportProtocol.BLE_GATT -> connectBleGatt(target, btDevice)
            BtTransportProtocol.CLASSIC_SPP -> connectClassicSpp(target, btDevice)
        }
    }

    private fun connectBleGatt(target: DiscoveredBluetoothDevice, btDevice: BluetoothDevice) {
        appendLog(
            BleLogType.CONNECT,
            "发起 BLE GATT 连接: ${target.displayName}",
            "MAC: ${target.address} | 模式: TRANSPORT_LE"
        )
        try {
            bluetoothGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                btDevice.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            } else {
                btDevice.connectGatt(appContext, false, gattCallback)
            }
        } catch (e: Exception) {
            _connectionState.value = BleConnectionState.DISCONNECTED
            appendLog(BleLogType.ERROR, "BLE GATT 连接异常", e.message ?: e.toString())
        }
    }

    private fun connectClassicSpp(target: DiscoveredBluetoothDevice, btDevice: BluetoothDevice) {
        appendLog(
            BleLogType.CONNECT,
            "发起经典蓝牙 SPP 连接: ${target.displayName}",
            "MAC: ${target.address} | UUID: ${BleProtocolHelper.SPP_UUID}"
        )
        sppReaderJob = ioScope.launch {
            var activeSocket: BluetoothSocket? = null
            try {
                val connectedSocket: BluetoothSocket = try {
                    btDevice.createRfcommSocketToServiceRecord(BleProtocolHelper.SPP_UUID).also {
                        activeSocket = it
                        it.connect()
                    }
                } catch (secureErr: IOException) {
                    // 回退尝试非加密 RFCOMM Socket（兼容部分老式串口透传模块）
                    runCatching { activeSocket?.close() }
                    btDevice.createInsecureRfcommSocketToServiceRecord(BleProtocolHelper.SPP_UUID).also {
                        activeSocket = it
                        it.connect()
                    }
                }

                sppSocket = connectedSocket
                mainHandler.post {
                    _connectionState.value = BleConnectionState.READY
                    appendLog(
                        BleLogType.CONNECT,
                        "经典蓝牙 SPP 已连接: ${target.displayName}",
                        "RFCOMM 串口通道已就绪，正在持续监听设备返回数据流..."
                    )
                }

                val input = connectedSocket.inputStream
                val buffer = ByteArray(1024)
                while (isActive && connectedSocket.isConnected) {
                    val readLen = input.read(buffer)
                    if (readLen <= 0) break
                    val packet = buffer.copyOfRange(0, readLen)
                    handleIncomingBytes(
                        sourceLabel = "SPP 串口接收流",
                        serviceDesc = "RFCOMM SPP (${BleProtocolHelper.SPP_UUID})",
                        channelDesc = "InputStream",
                        characteristicUuid = null,
                        bytes = packet
                    )
                }
            } catch (e: Exception) {
                if (isActive) {
                    mainHandler.post {
                        appendLog(
                            BleLogType.ERROR,
                            "SPP 连接或读取断开: ${target.displayName}",
                            "${e.javaClass.simpleName}: ${e.message ?: "连接已关闭"}（若该设备为低功耗蓝牙设备，请切换为 BLE GATT 协议连接）"
                        )
                    }
                }
            } finally {
                runCatching { activeSocket?.close() }
                mainHandler.post {
                    if (sppSocket != null && sppSocket === activeSocket) {
                        sppSocket = null
                        _connectionState.value = BleConnectionState.DISCONNECTED
                    } else if (_connectionState.value == BleConnectionState.CONNECTING) {
                        _connectionState.value = BleConnectionState.DISCONNECTED
                    }
                }
            }
        }
    }

    fun disconnect() {
        val devName = _connectedDevice.value?.displayName ?: "当前设备"
        clearGattQueue()

        sppReaderJob?.cancel()
        sppReaderJob = null
        sppSocket?.let { sock ->
            appendLog(BleLogType.CONNECT, "断开 SPP 蓝牙连接", "正在关闭与 $devName 的串口连接")
            runCatching { sock.close() }
            sppSocket = null
        }

        val gatt = bluetoothGatt
        if (gatt != null) {
            appendLog(BleLogType.CONNECT, "主动断开 BLE 连接", "正在断开与 $devName 的 GATT 连接...")
            runCatching { gatt.disconnect() }
            mainHandler.postDelayed({
                if (_connectionState.value != BleConnectionState.DISCONNECTED && bluetoothGatt === gatt) {
                    closeAllConnections()
                    _connectionState.value = BleConnectionState.DISCONNECTED
                    appendLog(BleLogType.CONNECT, "连接已释放", "已关闭 GATT 句柄")
                }
            }, 800L)
        } else {
            _connectionState.value = BleConnectionState.DISCONNECTED
        }
    }

    private fun closeAllConnections() {
        clearGattQueue()
        subscribedCharKeys.clear()
        _services.value = emptyList()
        _selectedWriteChar.value = null

        sppReaderJob?.cancel()
        sppReaderJob = null
        sppSocket?.let { runCatching { it.close() } }
        sppSocket = null

        bluetoothGatt?.let { gatt ->
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
        bluetoothGatt = null
    }

    // ==================== 3. BLE GATT 回调处理 ====================

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val devAddr = gatt.device?.address ?: ""
            val devName = _connectedDevice.value?.displayName ?: gatt.device?.name ?: devAddr

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        mainHandler.post {
                            _connectionState.value = BleConnectionState.DISCOVERING_SERVICES
                            appendLog(
                                BleLogType.CONNECT,
                                "蓝牙已连接: $devName",
                                "GATT 链路建立成功，正在发现所有 GATT 服务与特征..."
                            )
                            mainHandler.postDelayed({
                                if (bluetoothGatt === gatt) {
                                    val ok = gatt.discoverServices()
                                    if (!ok) {
                                        appendLog(BleLogType.ERROR, "发现服务调用失败", "discoverServices() 返回 false")
                                    }
                                }
                            }, 200L)
                        }
                    } else {
                        mainHandler.post {
                            closeAllConnections()
                            _connectionState.value = BleConnectionState.DISCONNECTED
                            appendLog(
                                BleLogType.ERROR,
                                "连接异常断开",
                                "status=$status (${describeGattStatus(status)})"
                            )
                        }
                    }
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    mainHandler.post {
                        if (bluetoothGatt === gatt) {
                            closeAllConnections()
                        } else {
                            runCatching { gatt.close() }
                        }
                        _connectionState.value = BleConnectionState.DISCONNECTED
                        val type = if (status == BluetoothGatt.GATT_SUCCESS || status == 19) {
                            BleLogType.CONNECT
                        } else {
                            BleLogType.ERROR
                        }
                        appendLog(
                            type,
                            "蓝牙连接已断开: $devName",
                            "status=$status (${describeGattStatus(status)})"
                        )
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            mainHandler.post {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    appendLog(
                        BleLogType.ERROR,
                        "服务发现失败",
                        "status=$status (${describeGattStatus(status)})"
                    )
                    return@post
                }

                val mappedServices = mapGattServices(gatt.services.orEmpty())
                _services.value = mappedServices
                _connectionState.value = BleConnectionState.READY

                val treeText = buildString {
                    append("共发现 ${mappedServices.size} 个服务：")
                    mappedServices.forEach { svc ->
                        append("\n• ${BleProtocolHelper.shortUuid(svc.serviceUuid)} ${svc.displayName}")
                        svc.characteristics.forEach { ch ->
                            append("\n   └─ ${BleProtocolHelper.shortUuid(ch.characteristicUuid)} ${ch.displayName} [${ch.propertiesLabels.joinToString("/")}]")
                        }
                    }
                }
                appendLog(BleLogType.CONNECT, "GATT 服务枚举完成", treeText)

                // 自动绑定默认写入特征（优先非 0x1800 / 0x1801 的业务特征）
                val writableList = mappedServices
                    .sortedBy { svc ->
                        val p = svc.serviceUuid.toString().substring(0, 8).lowercase(Locale.US)
                        if (p == "00001800" || p == "00001801") 1 else 0
                    }
                    .flatMap { it.characteristics }
                    .filter { it.canWrite || it.canWriteNoResponse }

                if (_selectedWriteChar.value == null && writableList.isNotEmpty()) {
                    _selectedWriteChar.value = writableList.first()
                    appendLog(
                        BleLogType.INFO,
                        "已自动选择写入特征",
                        "${BleProtocolHelper.shortUuid(writableList.first().characteristicUuid)} (${writableList.first().displayName})"
                    )
                }

                // 若连接前设备未广播名称，尝试主动读取一次 GAP 0x2A00 设备名称特征
                if (_connectedDevice.value?.hasName == false) {
                    mappedServices.flatMap { it.characteristics }
                        .firstOrNull {
                            it.characteristicUuid.toString().startsWith("00002a00", ignoreCase = true) && it.canRead
                        }?.let { gapNameChar ->
                            enqueueGattOp(GattOp.Read(gapNameChar.serviceUuid, gapNameChar.characteristicUuid))
                        }
                }

                // 自动把所有支持 NOTIFY 或 INDICATE 的特征加入串行订阅队列（跳过 0x2A05）
                var subCount = 0
                mappedServices.forEach { svc ->
                    svc.characteristics.forEach { ch ->
                        val prefix = ch.characteristicUuid.toString().substring(0, 8).lowercase(Locale.US)
                        if ((ch.canNotify || ch.canIndicate) && prefix != "00002a05") {
                            enqueueGattOp(GattOp.Subscribe(svc.serviceUuid, ch.characteristicUuid, true))
                            subCount++
                        }
                    }
                }
                if (subCount > 0) {
                    appendLog(
                        BleLogType.INFO,
                        "自动订阅通知特征",
                        "已自动订阅 $subCount 个 Notify/Indicate 特征，设备返回信息将实时打印"
                    )
                }
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            mainHandler.post {
                val chUuid = descriptor.characteristic?.uuid
                if (status == BluetoothGatt.GATT_SUCCESS && chUuid != null) {
                    appendLog(
                        BleLogType.CONNECT,
                        "监听已就绪: ${BleProtocolHelper.shortUuid(chUuid)}",
                        "CCCD (0x2902) 配置成功 (${BleProtocolHelper.resolveCharacteristicName(chUuid)})"
                    )
                    refreshServicesSubscriptionState()
                } else {
                    appendLog(
                        BleLogType.ERROR,
                        "监听配置失败",
                        "特征 ${chUuid?.let { BleProtocolHelper.shortUuid(it) }} 返回 status=$status (${describeGattStatus(status)})"
                    )
                }
                completeCurrentGattOp()
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleGattCharacteristicIncoming("Notify/Indicate 推送", characteristic, value.clone())
        }

        @Suppress("DEPRECATION")
        @Deprecated("Android 12 and below compatibility")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                val bytes = characteristic.value?.clone() ?: ByteArray(0)
                handleGattCharacteristicIncoming("Notify/Indicate 推送", characteristic, bytes)
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            onCharacteristicReadInternal(characteristic, value.clone(), status)
        }

        @Suppress("DEPRECATION")
        @Deprecated("Android 12 and below compatibility")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                val bytes = characteristic.value?.clone() ?: ByteArray(0)
                onCharacteristicReadInternal(characteristic, bytes, status)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            mainHandler.post {
                val shortId = BleProtocolHelper.shortUuid(characteristic.uuid)
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    appendLog(BleLogType.TX, "写入成功确认 ($shortId)", "蓝牙设备已确认接收指令 (GATT_SUCCESS)")
                } else {
                    appendLog(
                        BleLogType.ERROR,
                        "写入失败 ($shortId)",
                        "status=$status (${describeGattStatus(status)})"
                    )
                }
                completeCurrentGattOp()
            }
        }
    }

    private fun onCharacteristicReadInternal(
        characteristic: BluetoothGattCharacteristic,
        bytes: ByteArray,
        status: Int
    ) {
        mainHandler.post {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                // 如果读取到 0x2A00 GAP 设备名，同步补充显示名
                if (characteristic.uuid.toString().startsWith("00002a00", ignoreCase = true)) {
                    val gapName = bytes.toString(Charsets.UTF_8).trim { it <= ' ' || it == '\u0000' }
                    if (gapName.isNotBlank()) {
                        _connectedDevice.value = _connectedDevice.value?.copy(name = gapName)
                        _selectedDevice.value = _selectedDevice.value?.let {
                            if (it.address == _connectedDevice.value?.address) it.copy(name = gapName) else it
                        }
                    }
                }
                handleGattCharacteristicIncoming("Read 主动读取返回", characteristic, bytes)
            } else {
                appendLog(
                    BleLogType.ERROR,
                    "读取特征失败 (${BleProtocolHelper.shortUuid(characteristic.uuid)})",
                    "status=$status (${describeGattStatus(status)})"
                )
            }
            completeCurrentGattOp()
        }
    }

    private fun handleGattCharacteristicIncoming(
        sourceLabel: String,
        characteristic: BluetoothGattCharacteristic,
        bytes: ByteArray
    ) {
        val svcUuid = characteristic.service?.uuid
        val chUuid = characteristic.uuid
        val svcDesc = svcUuid?.let { "${BleProtocolHelper.shortUuid(it)} (${BleProtocolHelper.resolveServiceName(it)})" }
            ?: "Unknown Service"
        val chDesc = "${BleProtocolHelper.shortUuid(chUuid)} · ${BleProtocolHelper.resolveCharacteristicName(chUuid)}"
        handleIncomingBytes(
            sourceLabel = sourceLabel,
            serviceDesc = svcDesc,
            channelDesc = chDesc,
            characteristicUuid = chUuid,
            bytes = bytes
        )
    }

    /**
     * 统一格式化打印蓝牙返回信息（Logcat + 界面实时日志流）
     */
    private fun handleIncomingBytes(
        sourceLabel: String,
        serviceDesc: String,
        channelDesc: String,
        characteristicUuid: UUID?,
        bytes: ByteArray
    ) {
        val devTitle = _connectedDevice.value?.let { "${it.displayName} (${it.address})" } ?: "蓝牙设备"
        val hexStr = bytes.toHexString()
        val decStr = bytes.toUnsignedDecString()
        val textStr = bytes.toPrintableText()
        val decoded = characteristicUuid?.let { BleProtocolHelper.tryDecodeStandardGattPayload(it, bytes) }

        val logcatBox = buildString {
            appendLine("╔══════════════════ 蓝牙返回数据 ($sourceLabel) ══════════════════")
            appendLine("║ 来源设备    : $devTitle")
            appendLine("║ 所属服务    : $serviceDesc")
            appendLine("║ 通信通道    : $channelDesc")
            appendLine("║ 字节长度    : ${bytes.size} bytes")
            appendLine("║ HEX 十六进制: $hexStr")
            appendLine("║ DEC 十进制  : $decStr")
            appendLine("║ UTF-8 文本  : $textStr")
            if (decoded != null) {
                appendLine("║ 标准协议解析: $decoded")
            }
            append("╚══════════════════════════════════════════════════════════════════════")
        }
        Log.i(LOG_TAG, logcatBox)

        mainHandler.post {
            _rxPacketCount.value += 1
            _lastRxHex.value = hexStr

            val uiDetail = buildString {
                append("来源: $sourceLabel | 长度: ${bytes.size} bytes")
                append("\nHEX : $hexStr")
                append("\nDEC : $decStr")
                append("\nTEXT: $textStr")
                if (decoded != null) {
                    append("\n解析: $decoded")
                }
            }
            appendLog(
                type = BleLogType.RX,
                title = "蓝牙返回 [$channelDesc]",
                detail = uiDetail,
                rawHex = hexStr,
                alsoPrintToLogcat = false
            )
        }
    }

    // ==================== 4. 数据发送与特征操作 ====================

    fun selectWriteCharacteristic(info: BleCharacteristicInfo) {
        _selectedWriteChar.value = info
        appendLog(
            BleLogType.INFO,
            "已切换发送特征",
            "${BleProtocolHelper.shortUuid(info.characteristicUuid)} (${info.displayName})"
        )
    }

    fun sendData(input: String, isHexMode: Boolean, appendCrLfInTextMode: Boolean = false): Boolean {
        if (_connectionState.value != BleConnectionState.READY) {
            appendLog(BleLogType.ERROR, "发送失败", "当前设备尚未建立就绪连接")
            return false
        }

        val payload: ByteArray = if (isHexMode) {
            val parsed = BleProtocolHelper.parseHexInput(input)
            if (parsed == null) {
                appendLog(
                    BleLogType.ERROR,
                    "HEX 格式错误",
                    "请输入偶数位十六进制字节（如：AA 55 01 02），当前输入：\"$input\""
                )
                return false
            }
            parsed
        } else {
            if (input.isEmpty()) {
                appendLog(BleLogType.ERROR, "发送内容为空", "请输入要发送的指令内容")
                return false
            }
            val finalStr = if (appendCrLfInTextMode) "$input\r\n" else input
            finalStr.toByteArray(Charsets.UTF_8)
        }

        return when (_activeProtocol.value) {
            BtTransportProtocol.BLE_GATT -> {
                val targetChar = _selectedWriteChar.value
                if (targetChar == null || bluetoothGatt == null) {
                    appendLog(BleLogType.ERROR, "发送失败", "当前未选择可写(WRITE)的 GATT 特征通道")
                    return false
                }
                enqueueGattOp(
                    GattOp.Write(
                        serviceUuid = targetChar.serviceUuid,
                        characteristicUuid = targetChar.characteristicUuid,
                        payload = payload,
                        preferNoResponse = !targetChar.canWrite && targetChar.canWriteNoResponse
                    )
                )
                true
            }

            BtTransportProtocol.CLASSIC_SPP -> {
                val sock = sppSocket
                if (sock == null || !sock.isConnected) {
                    appendLog(BleLogType.ERROR, "发送失败", "SPP 串口连接未就绪")
                    return false
                }
                val hexStr = payload.toHexString()
                ioScope.launch {
                    try {
                        sock.outputStream.write(payload)
                        sock.outputStream.flush()
                        appendLog(
                            type = BleLogType.TX,
                            title = "SPP 串口已发送",
                            detail = "长度: ${payload.size} bytes | HEX: $hexStr | TEXT: ${payload.toPrintableText()}",
                            rawHex = hexStr
                        )
                    } catch (e: Exception) {
                        appendLog(BleLogType.ERROR, "SPP 发送异常", e.message ?: e.toString())
                    }
                }
                true
            }
        }
    }

    fun readCharacteristic(info: BleCharacteristicInfo) {
        if (!info.canRead) return
        enqueueGattOp(GattOp.Read(info.serviceUuid, info.characteristicUuid))
    }

    fun toggleSubscription(info: BleCharacteristicInfo) {
        if (!info.canNotify && !info.canIndicate) return
        val key = charKey(info.serviceUuid, info.characteristicUuid)
        val enable = !subscribedCharKeys.contains(key)
        enqueueGattOp(GattOp.Subscribe(info.serviceUuid, info.characteristicUuid, enable))
    }

    // ==================== 5. 串行化 GATT 操作队列 ====================

    private fun enqueueGattOp(op: GattOp) {
        mainHandler.post {
            gattQueue.addLast(op)
            processNextGattOp()
        }
    }

    private fun clearGattQueue() {
        mainHandler.removeCallbacks(gattOpTimeoutRunnable)
        gattQueue.clear()
        isGattOpInFlight = false
    }

    private fun completeCurrentGattOp() {
        mainHandler.removeCallbacks(gattOpTimeoutRunnable)
        isGattOpInFlight = false
        processNextGattOp()
    }

    private fun processNextGattOp() {
        if (isGattOpInFlight) return
        val gatt = bluetoothGatt ?: run {
            gattQueue.clear()
            return
        }
        val next = gattQueue.pollFirst() ?: return
        isGattOpInFlight = true
        mainHandler.postDelayed(gattOpTimeoutRunnable, GATT_OP_TIMEOUT_MS)

        val ok = when (next) {
            is GattOp.Subscribe -> executeSubscribeOp(gatt, next)
            is GattOp.Read -> executeReadOp(gatt, next)
            is GattOp.Write -> executeWriteOp(gatt, next)
        }
        if (!ok) {
            completeCurrentGattOp()
        }
    }

    private fun executeSubscribeOp(gatt: BluetoothGatt, op: GattOp.Subscribe): Boolean {
        val ch = gatt.getService(op.serviceUuid)?.getCharacteristic(op.characteristicUuid) ?: return false
        val localOk = gatt.setCharacteristicNotification(ch, op.enable)
        val key = charKey(op.serviceUuid, op.characteristicUuid)
        if (op.enable) subscribedCharKeys.add(key) else subscribedCharKeys.remove(key)
        refreshServicesSubscriptionState()

        if (!localOk) return false

        val cccd = ch.getDescriptor(BleProtocolHelper.CCCD_UUID) ?: run {
            appendLog(
                BleLogType.CONNECT,
                "已${if (op.enable) "开启" else "关闭"}本地通知 (${BleProtocolHelper.shortUuid(op.characteristicUuid)})",
                "该特征不含 0x2902 描述符，直接通过本地通知监听生效"
            )
            return false
        }

        val props = ch.properties
        val cccdVal = when {
            !op.enable -> BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0 ->
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            else ->
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(cccd, cccdVal) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    cccd.value = cccdVal
                    gatt.writeDescriptor(cccd)
                }
            }
        } catch (e: Exception) {
            appendLog(BleLogType.ERROR, "写入 CCCD 异常", e.message ?: e.toString())
            false
        }
    }

    private fun executeReadOp(gatt: BluetoothGatt, op: GattOp.Read): Boolean {
        val ch = gatt.getService(op.serviceUuid)?.getCharacteristic(op.characteristicUuid) ?: return false
        appendLog(
            BleLogType.INFO,
            "读取特征 (${BleProtocolHelper.shortUuid(op.characteristicUuid)})",
            "正在请求读取 ${BleProtocolHelper.resolveCharacteristicName(op.characteristicUuid)}..."
        )
        return runCatching { gatt.readCharacteristic(ch) }.getOrDefault(false)
    }

    private fun executeWriteOp(gatt: BluetoothGatt, op: GattOp.Write): Boolean {
        val ch = gatt.getService(op.serviceUuid)?.getCharacteristic(op.characteristicUuid) ?: return false
        val writeType = if (op.preferNoResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        val hexStr = op.payload.toHexString()
        val shortId = BleProtocolHelper.shortUuid(op.characteristicUuid)
        appendLog(
            type = BleLogType.TX,
            title = "GATT 发送 -> [$shortId]",
            detail = "长度: ${op.payload.size} bytes | HEX: $hexStr | TEXT: ${op.payload.toPrintableText()}",
            rawHex = hexStr
        )

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(ch, op.payload, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    ch.writeType = writeType
                    ch.value = op.payload
                    gatt.writeCharacteristic(ch)
                }
            }
        } catch (e: Exception) {
            appendLog(BleLogType.ERROR, "发送指令异常", e.message ?: e.toString())
            false
        }
    }

    // ==================== 6. 辅助方法与资源清理 ====================

    private fun mapGattServices(services: List<BluetoothGattService>): List<BleServiceInfo> {
        return services.map { svc ->
            val chars = svc.characteristics.orEmpty().map { ch ->
                val p = ch.properties
                BleCharacteristicInfo(
                    serviceUuid = svc.uuid,
                    characteristicUuid = ch.uuid,
                    displayName = BleProtocolHelper.resolveCharacteristicName(ch.uuid),
                    propertiesMask = p,
                    propertiesLabels = BleProtocolHelper.parseProperties(p),
                    canRead = (p and BluetoothGattCharacteristic.PROPERTY_READ) != 0,
                    canWrite = (p and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0,
                    canWriteNoResponse = (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0,
                    canNotify = (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0,
                    canIndicate = (p and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0,
                    isSubscribed = subscribedCharKeys.contains(charKey(svc.uuid, ch.uuid))
                )
            }
            BleServiceInfo(
                serviceUuid = svc.uuid,
                displayName = BleProtocolHelper.resolveServiceName(svc.uuid),
                isPrimary = svc.type == BluetoothGattService.SERVICE_TYPE_PRIMARY,
                characteristics = chars
            )
        }
    }

    private fun refreshServicesSubscriptionState() {
        val gatt = bluetoothGatt ?: return
        _services.value = mapGattServices(gatt.services.orEmpty())
    }

    private fun charKey(s: UUID, c: UUID): String = "$s|$c"

    private fun describeGattStatus(status: Int): String = when (status) {
        BluetoothGatt.GATT_SUCCESS -> "成功 (GATT_SUCCESS)"
        8 -> "连接超时 (GATT_CONN_TIMEOUT)"
        19 -> "蓝牙设备端主动断开连接 (PEER_USER_TERMINATED)"
        22 -> "本地终止连接 (CONN_TERMINATE_LOCAL_HOST)"
        62 -> "建链失败，请确认设备处于可连接状态 (CONN_FAIL_ESTABLISH)"
        133 -> "GATT 底层连接错误 133，建议重新扫描或切换协议重试"
        else -> "状态码 $status"
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    private fun appendLog(
        type: BleLogType,
        title: String,
        detail: String,
        rawHex: String? = null,
        alsoPrintToLogcat: Boolean = true
    ) {
        val timeStr = synchronized(timeFormatter) {
            timeFormatter.format(Date())
        }
        if (alsoPrintToLogcat) {
            val line = "[${type.tag}] $title | $detail"
            when (type) {
                BleLogType.ERROR -> Log.e(LOG_TAG, line)
                BleLogType.RX, BleLogType.TX -> Log.i(LOG_TAG, line)
                else -> Log.d(LOG_TAG, line)
            }
        }
        val entry = BleLogEntry(
            id = logIdGenerator.getAndIncrement(),
            timestamp = timeStr,
            type = type,
            title = title,
            detail = detail,
            rawHex = rawHex
        )
        mainHandler.post {
            val cur = _logs.value
            _logs.value = if (cur.size >= MAX_UI_LOGS) {
                cur.drop(cur.size - MAX_UI_LOGS + 1) + entry
            } else {
                cur + entry
            }
        }
    }

    private fun registerBluetoothReceiver() {
        if (isReceiverRegistered) return
        runCatching {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(
                appContext,
                bluetoothReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            isReceiverRegistered = true
        }
    }

    fun release() {
        stopScan(reason = "页面释放", silent = true)
        closeAllConnections()
        ioScope.cancel()
        if (isReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(bluetoothReceiver) }
            isReceiverRegistered = false
        }
    }
}
