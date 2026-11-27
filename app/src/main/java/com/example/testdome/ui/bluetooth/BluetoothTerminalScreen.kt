package com.example.testdome.ui.bluetooth

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import java.util.UUID

private val BgDark = Color(0xFF0E131B)
private val CardDark = Color(0xFF171F2C)
private val CardSubtle = Color(0xFF1E293B)
private val TerminalBg = Color(0xFF090D14)
private val AccentCyan = Color(0xFF00E5FF)
private val AccentGreen = Color(0xFF00E676)
private val AccentAmber = Color(0xFFFFB300)
private val AccentRed = Color(0xFFFF5252)
private val TextPrimary = Color(0xFFF1F5F9)
private val TextSecondary = Color(0xFF94A3B8)

private fun Context.findComponentActivity(): ComponentActivity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is ComponentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * 通用蓝牙设备选择、连接与通信日志主界面（有状态入口）
 */
@Composable
fun BluetoothTerminalScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findComponentActivity() }
    val viewModel = remember(activity) {
        requireNotNull(activity) { "BluetoothTerminalScreen 必须运行在 ComponentActivity 中" }
        ViewModelProvider(activity)[BluetoothViewModel::class.java]
    }
    val btManager = viewModel.btManager

    val scanMode by btManager.scanMode.collectAsState()
    val isScanning by btManager.isScanning.collectAsState()
    val discoveredDevices by btManager.discoveredDevices.collectAsState()
    val selectedDevice by btManager.selectedDevice.collectAsState()
    val activeProtocol by btManager.activeProtocol.collectAsState()
    val connectionState by btManager.connectionState.collectAsState()
    val connectedDevice by btManager.connectedDevice.collectAsState()
    val services by btManager.services.collectAsState()
    val selectedWriteChar by btManager.selectedWriteChar.collectAsState()
    val lastRxHex by btManager.lastRxHex.collectAsState()
    val rxPacketCount by btManager.rxPacketCount.collectAsState()
    val logs by btManager.logs.collectAsState()

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (btManager.isBluetoothEnabled()) {
            btManager.startScan()
        } else {
            Toast.makeText(context, "未开启系统蓝牙，无法搜索周围设备", Toast.LENGTH_SHORT).show()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (UniversalBluetoothManager.hasRequiredPermissions(context)) {
            if (!btManager.isBluetoothEnabled()) {
                enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } else if (!UniversalBluetoothManager.isLocationEnabledIfNeeded(context)) {
                Toast.makeText(context, "Android 11 及以下请开启定位开关以扫描蓝牙设备", Toast.LENGTH_LONG).show()
                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            } else {
                btManager.startScan()
            }
        } else {
            Toast.makeText(context, "缺少蓝牙扫描或连接权限，请在系统设置中授权", Toast.LENGTH_LONG).show()
        }
    }

    val triggerSafeScan: () -> Unit = {
        when {
            !btManager.isBluetoothSupported() -> {
                Toast.makeText(context, "当前设备不支持蓝牙硬件", Toast.LENGTH_SHORT).show()
            }
            !UniversalBluetoothManager.hasRequiredPermissions(context) -> {
                permissionLauncher.launch(UniversalBluetoothManager.permissionsToRequest())
            }
            !btManager.isBluetoothEnabled() -> {
                enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
            !UniversalBluetoothManager.isLocationEnabledIfNeeded(context) -> {
                Toast.makeText(context, "Android 11 及以下请先打开系统定位开关", Toast.LENGTH_LONG).show()
                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
            else -> {
                btManager.startScan()
            }
        }
    }

    // 进入界面时若已具备蓝牙权限且蓝牙已开启，自动开始首次扫描
    LaunchedEffect(Unit) {
        if (btManager.isBluetoothSupported() &&
            UniversalBluetoothManager.hasRequiredPermissions(context) &&
            btManager.isBluetoothEnabled() &&
            UniversalBluetoothManager.isLocationEnabledIfNeeded(context) &&
            discoveredDevices.isEmpty() &&
            connectionState == BleConnectionState.DISCONNECTED
        ) {
            btManager.startScan()
        }
    }

    BluetoothTerminalContent(
        modifier = modifier,
        scanMode = scanMode,
        isScanning = isScanning,
        discoveredDevices = discoveredDevices,
        selectedDevice = selectedDevice,
        activeProtocol = activeProtocol,
        connectionState = connectionState,
        connectedDevice = connectedDevice,
        services = services,
        selectedWriteChar = selectedWriteChar,
        lastRxHex = lastRxHex,
        rxPacketCount = rxPacketCount,
        logs = logs,
        onChangeScanMode = { mode ->
            btManager.setScanMode(mode)
        },
        onStartScan = triggerSafeScan,
        onStopScan = { btManager.stopScan() },
        onSelectDevice = { btManager.selectDevice(it) },
        onChangeProtocol = { btManager.setTransportProtocol(it) },
        onConnectSelected = {
            if (!UniversalBluetoothManager.hasRequiredPermissions(context)) {
                permissionLauncher.launch(UniversalBluetoothManager.permissionsToRequest())
            } else {
                btManager.connectSelectedDevice()
            }
        },
        onConnectDeviceDirect = { dev ->
            if (!UniversalBluetoothManager.hasRequiredPermissions(context)) {
                permissionLauncher.launch(UniversalBluetoothManager.permissionsToRequest())
            } else {
                btManager.connect(dev, dev.defaultProtocol)
            }
        },
        onDisconnect = { btManager.disconnect() },
        onSelectWriteChar = { btManager.selectWriteCharacteristic(it) },
        onSendData = { text, isHex, appendCrLf ->
            btManager.sendData(text, isHex, appendCrLf)
        },
        onReadChar = { btManager.readCharacteristic(it) },
        onToggleSubscribe = { btManager.toggleSubscription(it) },
        onClearLogs = { btManager.clearLogs() }
    )
}

/**
 * 通用蓝牙终端无状态 UI 主体
 */
@Composable
fun BluetoothTerminalContent(
    modifier: Modifier = Modifier,
    scanMode: BtScanMode,
    isScanning: Boolean,
    discoveredDevices: List<DiscoveredBluetoothDevice>,
    selectedDevice: DiscoveredBluetoothDevice?,
    activeProtocol: BtTransportProtocol,
    connectionState: BleConnectionState,
    connectedDevice: DiscoveredBluetoothDevice?,
    services: List<BleServiceInfo>,
    selectedWriteChar: BleCharacteristicInfo?,
    lastRxHex: String?,
    rxPacketCount: Int,
    logs: List<BleLogEntry>,
    onChangeScanMode: (BtScanMode) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelectDevice: (DiscoveredBluetoothDevice) -> Unit,
    onChangeProtocol: (BtTransportProtocol) -> Unit,
    onConnectSelected: () -> Unit,
    onConnectDeviceDirect: (DiscoveredBluetoothDevice) -> Unit,
    onDisconnect: () -> Unit,
    onSelectWriteChar: (BleCharacteristicInfo) -> Unit,
    onSendData: (String, Boolean, Boolean) -> Boolean,
    onReadChar: (BleCharacteristicInfo) -> Unit,
    onToggleSubscribe: (BleCharacteristicInfo) -> Unit,
    onClearLogs: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // 连接成功并进入 READY 后，自动切换到“2. 通信收发”页签
    var prevState by remember { mutableStateOf(connectionState) }
    LaunchedEffect(connectionState) {
        if (prevState != BleConnectionState.READY && connectionState == BleConnectionState.READY) {
            selectedTab = 1
        }
        prevState = connectionState
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = BgDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // 1. 顶部栏：当前选中设备状态与一键连接/断开控制
            SelectedDeviceBannerCard(
                isScanning = isScanning,
                selectedDevice = selectedDevice,
                connectedDevice = connectedDevice,
                activeProtocol = activeProtocol,
                connectionState = connectionState,
                rxPacketCount = rxPacketCount,
                onChangeProtocol = onChangeProtocol,
                onStartScan = onStartScan,
                onStopScan = onStopScan,
                onConnectSelected = onConnectSelected,
                onDisconnect = onDisconnect
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 2. 三步导航 TabRow
            val rxCount = remember(logs) { logs.count { it.type == BleLogType.RX } }
            val tabs = listOf(
                "1. 选择设备 (${discoveredDevices.size})",
                "2. 通信收发",
                "3. 返回日志 (${if (rxCount > 0) "RX:$rxCount" else logs.size})"
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = CardDark,
                contentColor = AccentCyan,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)),
                indicator = { positions ->
                    if (selectedTab < positions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(positions[selectedTab]),
                            color = AccentCyan
                        )
                    }
                }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                color = if (selectedTab == index) AccentCyan else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. 页面内容区
            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> DeviceSelectionPane(
                        scanMode = scanMode,
                        isScanning = isScanning,
                        discoveredDevices = discoveredDevices,
                        selectedAddress = selectedDevice?.address,
                        connectedAddress = connectedDevice?.address,
                        connectionState = connectionState,
                        onChangeScanMode = onChangeScanMode,
                        onStartScan = onStartScan,
                        onStopScan = onStopScan,
                        onSelectDevice = onSelectDevice,
                        onConnectDeviceDirect = onConnectDeviceDirect,
                        onDisconnect = onDisconnect
                    )

                    1 -> UniversalCommunicationPane(
                        connectionState = connectionState,
                        activeProtocol = activeProtocol,
                        connectedDevice = connectedDevice,
                        services = services,
                        selectedWriteChar = selectedWriteChar,
                        lastRxHex = lastRxHex,
                        logs = logs,
                        onSelectWriteChar = onSelectWriteChar,
                        onSendData = onSendData,
                        onReadChar = onReadChar,
                        onToggleSubscribe = onToggleSubscribe,
                        onGoSelectDevice = { selectedTab = 0 },
                        onGoFullLogs = { selectedTab = 2 }
                    )

                    2 -> FullLogConsolePane(
                        logs = logs,
                        onClearLogs = onClearLogs
                    )
                }
            }
        }
    }
}

/**
 * 顶部状态卡片：清晰展示【当前已选择的设备】、协议模式与连接状态
 */
@Composable
private fun SelectedDeviceBannerCard(
    isScanning: Boolean,
    selectedDevice: DiscoveredBluetoothDevice?,
    connectedDevice: DiscoveredBluetoothDevice?,
    activeProtocol: BtTransportProtocol,
    connectionState: BleConnectionState,
    rxPacketCount: Int,
    onChangeProtocol: (BtTransportProtocol) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectSelected: () -> Unit,
    onDisconnect: () -> Unit
) {
    val activeTarget = if (connectionState != BleConnectionState.DISCONNECTED) {
        connectedDevice ?: selectedDevice
    } else {
        selectedDevice
    }

    val statusColor = when (connectionState) {
        BleConnectionState.READY -> AccentGreen
        BleConnectionState.CONNECTING,
        BleConnectionState.CONNECTED,
        BleConnectionState.DISCOVERING_SERVICES -> AccentAmber
        BleConnectionState.DISCONNECTED -> if (activeTarget != null) AccentCyan else TextSecondary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "通用蓝牙设备连接与数据终端",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Logcat 过滤标签: ${UniversalBluetoothManager.LOG_TAG}",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardSubtle)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "已收包 $rxPacketCount",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (rxPacketCount > 0) AccentGreen else TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 当前选中设备信息框
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF111824))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (activeTarget != null) {
                                "已选设备: ${activeTarget.displayName}"
                            } else {
                                "未选择蓝牙设备"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (activeTarget != null) TextPrimary else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (activeTarget != null) {
                            "${activeTarget.address} · ${connectionState.label}"
                        } else {
                            "请先点击扫描，并在下方列表中选择一台蓝牙设备"
                        },
                        fontSize = 11.sp,
                        color = statusColor
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                when {
                    connectionState != BleConnectionState.DISCONNECTED -> {
                        OutlinedButton(
                            onClick = onDisconnect,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentRed),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("断开连接", fontSize = 12.sp)
                        }
                    }

                    activeTarget != null -> {
                        Button(
                            onClick = onConnectSelected,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentGreen,
                                contentColor = Color(0xFF051B10)
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("连接此设备", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    isScanning -> {
                        OutlinedButton(
                            onClick = onStopScan,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentAmber),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("停止扫描", fontSize = 12.sp)
                        }
                    }

                    else -> {
                        Button(
                            onClick = onStartScan,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = Color(0xFF061018)
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("开始扫描", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 当已选中某台设备且未连接时，允许选择以 BLE GATT 或 经典蓝牙 SPP 方式连接
            if (activeTarget != null && connectionState == BleConnectionState.DISCONNECTED) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "连接协议模式:",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BtTransportProtocol.values().forEach { proto ->
                            ModeChip(
                                label = proto.label,
                                selected = activeProtocol == proto,
                                onClick = { onChangeProtocol(proto) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tab 0: 通用蓝牙设备扫描、搜索筛选与点击选择面板
 */
@Composable
private fun DeviceSelectionPane(
    scanMode: BtScanMode,
    isScanning: Boolean,
    discoveredDevices: List<DiscoveredBluetoothDevice>,
    selectedAddress: String?,
    connectedAddress: String?,
    connectionState: BleConnectionState,
    onChangeScanMode: (BtScanMode) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelectDevice: (DiscoveredBluetoothDevice) -> Unit,
    onConnectDeviceDirect: (DiscoveredBluetoothDevice) -> Unit,
    onDisconnect: () -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterTab by rememberSaveable { mutableStateOf(DeviceFilterTab.NAMED) }

    val namedCount = remember(discoveredDevices) { discoveredDevices.count { it.hasName } }
    val bondedCount = remember(discoveredDevices) { discoveredDevices.count { it.isBonded } }

    val filteredDevices = remember(discoveredDevices, searchQuery, filterTab) {
        discoveredDevices.filter { dev ->
            val tabMatch = when (filterTab) {
                DeviceFilterTab.ALL -> true
                DeviceFilterTab.NAMED -> dev.hasName
                DeviceFilterTab.BONDED -> dev.isBonded
            }
            val query = searchQuery.trim()
            val queryMatch = if (query.isEmpty()) {
                true
            } else {
                (dev.name?.contains(query, ignoreCase = true) == true) ||
                    dev.address.contains(query, ignoreCase = true) ||
                    dev.serviceUuids.any { it.contains(query, ignoreCase = true) }
            }
            tabMatch && queryMatch
        }
    }

    val deviceListState = rememberLazyListState()
    // 防止 LazyColumn 因 key 锚定把新插入到列表顶部的有名称设备（如 YE699）推到可视区域上方
    LaunchedEffect(filteredDevices.firstOrNull()?.address) {
        if (filteredDevices.isNotEmpty() && deviceListState.firstVisibleItemIndex <= 2) {
            deviceListState.scrollToItem(0)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. 扫描控制与搜索筛选卡片
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                // 扫描引擎切换 + 扫描按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BtScanMode.values().forEach { mode ->
                            ModeChip(
                                label = mode.label,
                                selected = scanMode == mode,
                                onClick = { onChangeScanMode(mode) }
                            )
                        }
                    }

                    if (isScanning) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onStopScan() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = AccentAmber
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("扫描中 · 点击停止", fontSize = 11.sp, color = AccentAmber)
                        }
                    } else {
                        Text(
                            text = "重新扫描",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onStartScan() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 搜索关键字过滤框（非强制，留空即展示全部）
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "搜索",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "清除",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    placeholder = {
                        Text(
                            text = "按蓝牙名称 / MAC 地址筛选（留空显示全部）",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = Color(0xFF334155)
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                // 快捷过滤标签（默认展示所有带名称的蓝牙设备，避免周围大量匿名信标干扰，也可一键查看全部）
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModeChip(
                        label = "有名称 ($namedCount)",
                        selected = filterTab == DeviceFilterTab.NAMED,
                        onClick = { filterTab = DeviceFilterTab.NAMED }
                    )
                    ModeChip(
                        label = "全部 (${discoveredDevices.size})",
                        selected = filterTab == DeviceFilterTab.ALL,
                        onClick = { filterTab = DeviceFilterTab.ALL }
                    )
                    ModeChip(
                        label = "已配对 ($bondedCount)",
                        selected = filterTab == DeviceFilterTab.BONDED,
                        onClick = { filterTab = DeviceFilterTab.BONDED }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 2. 设备选择列表
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark)
        ) {
            if (filteredDevices.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (isScanning) {
                            "正在搜索周围蓝牙设备，请稍候..."
                        } else if (discoveredDevices.isEmpty()) {
                            "列表为空，请点击开始扫描周围蓝牙设备"
                        } else if (filterTab == DeviceFilterTab.NAMED && searchQuery.isBlank()) {
                            "暂未发现有名称的蓝牙设备（已扫到 ${discoveredDevices.size} 台匿名广播，可点击上方「全部」查看）"
                        } else {
                            "没有匹配当前筛选条件的蓝牙设备"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "提示：若目标设备为传统蓝牙串口模块，可在上方切换至「经典蓝牙扫描」",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    if (!isScanning && discoveredDevices.isEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onStartScan,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = Color(0xFF061018)
                            )
                        ) {
                            Text("立即扫描蓝牙设备", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = deviceListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredDevices, key = { it.address }) { dev ->
                        val isSelected = selectedAddress == dev.address
                        val isConnected = connectedAddress == dev.address &&
                            connectionState != BleConnectionState.DISCONNECTED
                        SelectableDeviceRow(
                            device = dev,
                            isSelected = isSelected,
                            isConnected = isConnected,
                            connectionState = connectionState,
                            onSelect = { onSelectDevice(dev) },
                            onConnect = { onConnectDeviceDirect(dev) },
                            onDisconnect = onDisconnect
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableDeviceRow(
    device: DiscoveredBluetoothDevice,
    isSelected: Boolean,
    isConnected: Boolean,
    connectionState: BleConnectionState,
    onSelect: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val borderColor = when {
        isConnected -> AccentGreen
        isSelected -> AccentCyan
        else -> Color(0xFF283548)
    }
    val containerBg = when {
        isConnected -> Color(0xFF0E2920)
        isSelected -> Color(0xFF132838)
        else -> CardSubtle
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(containerBg)
            .border(width = if (isSelected || isConnected) 1.5.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(10.dp))
            .clickable { onSelect() }
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = device.displayName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (device.hasName) TextPrimary else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    SmallBadge(text = device.deviceTypeLabel, bg = Color(0xFF1E3A5F), fg = AccentCyan)
                    if (device.isBonded) {
                        Spacer(modifier = Modifier.width(4.dp))
                        SmallBadge(text = "已配对", bg = Color(0xFF143D2B), fg = AccentGreen)
                    }
                    if (isSelected && !isConnected) {
                        Spacer(modifier = Modifier.width(4.dp))
                        SmallBadge(text = "已选中", bg = Color(0xFF0A4152), fg = AccentCyan)
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "MAC: ${device.address}  ·  信号: ${if (device.rssi == 0) "已绑定缓存" else "${device.rssi} dBm"}",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace
                )

                if (device.serviceUuids.isNotEmpty()) {
                    Text(
                        text = "广播服务: ${device.serviceUuids.joinToString()}",
                        fontSize = 11.sp,
                        color = AccentCyan
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isConnected) {
                OutlinedButton(
                    onClick = onDisconnect,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentRed),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (connectionState == BleConnectionState.READY) "断开" else "取消",
                        fontSize = 12.sp
                    )
                }
            } else {
                Button(
                    onClick = onConnect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) AccentGreen else AccentCyan,
                        contentColor = Color(0xFF061018)
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("连接", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 当用户点击选中该设备时，展开显示原始广播帧预览，便于确认设备身份
        if (isSelected && !device.rawAdvHex.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "广播原始字节预览: ${device.rawAdvHex}",
                fontSize = 10.sp,
                color = TextSecondary,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun SmallBadge(text: String, bg: Color, fg: Color) {
    Text(
        text = text,
        fontSize = 10.sp,
        color = fg,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    )
}

/**
 * Tab 1: 通用蓝牙双向数据收发与 GATT 服务特征管理面板
 */
@Composable
private fun UniversalCommunicationPane(
    connectionState: BleConnectionState,
    activeProtocol: BtTransportProtocol,
    connectedDevice: DiscoveredBluetoothDevice?,
    services: List<BleServiceInfo>,
    selectedWriteChar: BleCharacteristicInfo?,
    lastRxHex: String?,
    logs: List<BleLogEntry>,
    onSelectWriteChar: (BleCharacteristicInfo) -> Unit,
    onSendData: (String, Boolean, Boolean) -> Boolean,
    onReadChar: (BleCharacteristicInfo) -> Unit,
    onToggleSubscribe: (BleCharacteristicInfo) -> Unit,
    onGoSelectDevice: () -> Unit,
    onGoFullLogs: () -> Unit
) {
    val context = LocalContext.current
    var isHexMode by rememberSaveable { mutableStateOf(true) }
    var appendCrLf by rememberSaveable { mutableStateOf(true) }
    var inputText by rememberSaveable { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. 数据发送控制区
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "蓝牙发送指令 (${activeProtocol.label})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ModeChip(
                            label = "HEX 十六进制",
                            selected = isHexMode,
                            onClick = { isHexMode = true }
                        )
                        ModeChip(
                            label = "UTF-8 文本",
                            selected = !isHexMode,
                            onClick = { isHexMode = false }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                val channelInfo = when {
                    connectionState != BleConnectionState.READY ->
                        "当前未连接就绪设备，请先在「1. 选择设备」页选择并连接蓝牙设备"
                    activeProtocol == BtTransportProtocol.CLASSIC_SPP ->
                        "当前通道: RFCOMM 经典蓝牙串口流 (${connectedDevice?.displayName ?: ""})"
                    selectedWriteChar != null ->
                        "当前写入特征: ${BleProtocolHelper.shortUuid(selectedWriteChar.characteristicUuid)} (${selectedWriteChar.displayName})"
                    else ->
                        "提示: 当前 BLE 设备无写入特征（主动上报型设备产生数据后会自动推送至日志）"
                }

                Text(
                    text = channelInfo,
                    fontSize = 11.sp,
                    color = if (connectionState == BleConnectionState.READY) AccentCyan else TextSecondary
                )

                if (!isHexMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { appendCrLf = !appendCrLf }
                    ) {
                        Checkbox(
                            checked = appendCrLf,
                            onCheckedChange = { appendCrLf = it },
                            colors = CheckboxDefaults.colors(checkedColor = AccentCyan)
                        )
                        Text(
                            text = "末尾自动追加回车换行 (\\r\\n，适用于 AT 指令等串口协议)",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = if (isHexMode) "例如: AA 55 01 02" else "输入字符串或 AT 指令",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = Color(0xFF334155)
                        )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val canSendNow = connectionState == BleConnectionState.READY &&
                        (activeProtocol == BtTransportProtocol.CLASSIC_SPP || selectedWriteChar != null)
                    Button(
                        onClick = {
                            val ok = onSendData(inputText, isHexMode, appendCrLf)
                            if (!ok) {
                                Toast.makeText(context, "发送失败，请查看返回日志详情", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = canSendNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = Color(0xFF061018)
                        )
                    ) {
                        Text("发送", fontWeight = FontWeight.Bold)
                    }
                }

                if (lastRxHex != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TerminalBg)
                            .clickable { onGoFullLogs() }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "最新返回 HEX: $lastRxHex",
                            fontSize = 11.sp,
                            color = AccentGreen,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("查看日志 >", fontSize = 11.sp, color = AccentCyan)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 2. 下半区：未连接时引导选择设备；SPP 模式下直接展示实时收发终端流；BLE 模式下展示所有 GATT 服务特征
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (activeProtocol == BtTransportProtocol.CLASSIC_SPP && connectionState == BleConnectionState.READY) {
                    TerminalBg
                } else {
                    CardDark
                }
            )
        ) {
            when {
                connectionState == BleConnectionState.DISCONNECTED -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("当前未连接蓝牙设备", fontSize = 14.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "请先前往「1. 选择设备」扫描并选择您要连接的蓝牙设备",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onGoSelectDevice,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan)
                        ) {
                            Text("去选择蓝牙设备")
                        }
                    }
                }

                activeProtocol == BtTransportProtocol.CLASSIC_SPP -> {
                    Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                        Text(
                            text = "SPP 串口实时返回信息流",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentGreen
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        MiniLogStream(logs = logs.filter { it.type == BleLogType.RX || it.type == BleLogType.TX })
                    }
                }

                services.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "正在发现设备的 GATT 服务与特征列表...",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(services, key = { it.serviceUuid.toString() }) { svc ->
                            GattServiceCard(
                                service = svc,
                                selectedWriteUuid = selectedWriteChar?.characteristicUuid,
                                onSelectWriteChar = onSelectWriteChar,
                                onReadChar = onReadChar,
                                onToggleSubscribe = onToggleSubscribe
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GattServiceCard(
    service: BleServiceInfo,
    selectedWriteUuid: UUID?,
    onSelectWriteChar: (BleCharacteristicInfo) -> Unit,
    onReadChar: (BleCharacteristicInfo) -> Unit,
    onToggleSubscribe: (BleCharacteristicInfo) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardSubtle)
            .padding(10.dp)
    ) {
        Text(
            text = "${BleProtocolHelper.shortUuid(service.serviceUuid)} · ${service.displayName}",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = AccentCyan
        )
        Text(
            text = service.serviceUuid.toString(),
            fontSize = 10.sp,
            color = TextSecondary,
            fontFamily = FontFamily.Monospace
        )

        Spacer(modifier = Modifier.height(6.dp))

        service.characteristics.forEach { ch ->
            val isSelectedWrite = selectedWriteUuid == ch.characteristicUuid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF131B26))
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${BleProtocolHelper.shortUuid(ch.characteristicUuid)} · ${ch.displayName}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (ch.isSubscribed) {
                        SmallBadge(text = "监听中", bg = Color(0xFF0A2E1D), fg = AccentGreen)
                    }
                }

                Text(
                    text = "属性: ${ch.propertiesLabels.joinToString(" | ").ifEmpty { "NONE" }}",
                    fontSize = 10.sp,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ch.canRead) {
                        ActionChipButton("读取 Read", AccentCyan) { onReadChar(ch) }
                    }
                    if (ch.canNotify || ch.canIndicate) {
                        ActionChipButton(
                            label = if (ch.isSubscribed) "关闭监听" else "开启监听",
                            color = if (ch.isSubscribed) AccentAmber else AccentGreen
                        ) {
                            onToggleSubscribe(ch)
                        }
                    }
                    if (ch.canWrite || ch.canWriteNoResponse) {
                        ActionChipButton(
                            label = if (isSelectedWrite) "✓ 当前发送通道" else "设为发送通道",
                            color = if (isSelectedWrite) AccentGreen else TextSecondary
                        ) {
                            onSelectWriteChar(ch)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChipButton(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text = label, fontSize = 11.sp, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) AccentCyan else CardSubtle)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color(0xFF061018) else TextSecondary
        )
    }
}

/**
 * Tab 2: 蓝牙返回信息与状态全量日志控制台
 */
@Composable
private fun FullLogConsolePane(
    logs: List<BleLogEntry>,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var onlyRx by rememberSaveable { mutableStateOf(false) }

    val displayed = remember(logs, onlyRx) {
        if (onlyRx) logs.filter { it.type == BleLogType.RX } else logs
    }

    val listState = rememberLazyListState()
    LaunchedEffect(displayed.size) {
        if (displayed.isNotEmpty()) {
            listState.animateScrollToItem(displayed.lastIndex)
        }
    }

    Card(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = TerminalBg)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModeChip(
                        label = "全部 (${logs.size})",
                        selected = !onlyRx,
                        onClick = { onlyRx = false }
                    )
                    ModeChip(
                        label = "仅看返回数据 RX (${logs.count { it.type == BleLogType.RX }})",
                        selected = onlyRx,
                        onClick = { onlyRx = true }
                    )
                }

                Row {
                    TextButton(
                        onClick = {
                            val text = displayed.joinToString("\n\n") { entry ->
                                "[${entry.timestamp}] [${entry.type.tag}] ${entry.title}\n${entry.detail}"
                            }
                            clipboardManager.setText(AnnotatedString(text))
                            Toast.makeText(context, "已复制 ${displayed.size} 条日志", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("复制", fontSize = 12.sp, color = AccentCyan)
                    }
                    TextButton(
                        onClick = onClearLogs,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("清空", fontSize = 12.sp, color = AccentRed)
                    }
                }
            }

            Text(
                text = "Logcat 实时打印标签：TAG = ${UniversalBluetoothManager.LOG_TAG}",
                fontSize = 10.sp,
                color = TextSecondary,
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(6.dp))

            if (displayed.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (onlyRx) "暂未收到蓝牙设备返回的数据包" else "暂无日志",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            } else {
                SelectionContainer(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(displayed, key = { it.id }) { entry ->
                            LogEntryItem(entry = entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniLogStream(logs: List<BleLogEntry>) {
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }
    if (logs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("等待设备返回数据...", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        SelectionContainer(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(logs, key = { it.id }) { entry ->
                    LogEntryItem(entry = entry)
                }
            }
        }
    }
}

@Composable
private fun LogEntryItem(entry: BleLogEntry) {
    val tagColor = when (entry.type) {
        BleLogType.RX -> AccentGreen
        BleLogType.TX -> AccentCyan
        BleLogType.CONNECT -> AccentAmber
        BleLogType.SCAN -> Color(0xFF60A5FA)
        BleLogType.ERROR -> AccentRed
        BleLogType.INFO -> TextSecondary
    }
    val rowBg = if (entry.type == BleLogType.RX) Color(0xFF0B2219) else Color(0xFF111823)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(rowBg)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.timestamp,
                fontSize = 10.sp,
                color = TextSecondary,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "[${entry.type.tag}]",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = tagColor,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = entry.title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = entry.detail,
            fontSize = 11.sp,
            color = if (entry.type == BleLogType.RX) Color(0xFFD1FAE5) else TextSecondary,
            fontFamily = FontFamily.Monospace,
            lineHeight = 15.sp
        )
    }
}

@Preview(name = "通用蓝牙设备选择终端预览", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
private fun BluetoothTerminalScreenPreview() {
    val sampleDev = DiscoveredBluetoothDevice(
        name = "Yuwell BP-Monitor",
        address = "C8:47:8C:12:69:9A",
        rssi = -51,
        isBonded = true,
        deviceType = 2,
        serviceUuids = listOf("0x1810", "0x180F"),
        rawAdvHex = "02 01 06 05 03 10 18 0F 18"
    )
    MaterialTheme {
        BluetoothTerminalContent(
            scanMode = BtScanMode.BLE,
            isScanning = true,
            discoveredDevices = listOf(
                sampleDev,
                DiscoveredBluetoothDevice(
                    name = "BLE-UART-Sensor",
                    address = "A4:C1:38:99:01:22",
                    rssi = -64,
                    isBonded = false,
                    deviceType = 2,
                    serviceUuids = listOf("0xFFE0")
                ),
                DiscoveredBluetoothDevice(
                    name = null,
                    address = "72:19:4F:AA:10:03",
                    rssi = -82,
                    isBonded = false,
                    deviceType = 2
                )
            ),
            selectedDevice = sampleDev,
            activeProtocol = BtTransportProtocol.BLE_GATT,
            connectionState = BleConnectionState.DISCONNECTED,
            connectedDevice = null,
            services = emptyList(),
            selectedWriteChar = null,
            lastRxHex = null,
            rxPacketCount = 0,
            logs = emptyList(),
            onChangeScanMode = {},
            onStartScan = {},
            onStopScan = {},
            onSelectDevice = {},
            onChangeProtocol = {},
            onConnectSelected = {},
            onConnectDeviceDirect = {},
            onDisconnect = {},
            onSelectWriteChar = {},
            onSendData = { _, _, _ -> true },
            onReadChar = {},
            onToggleSubscribe = {},
            onClearLogs = {}
        )
    }
}

