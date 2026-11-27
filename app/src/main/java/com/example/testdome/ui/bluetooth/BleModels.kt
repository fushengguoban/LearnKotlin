package com.example.testdome.ui.bluetooth

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGattCharacteristic
import java.util.Locale
import java.util.UUID
import kotlin.math.pow

/**
 * 蓝牙扫描模式
 */
enum class BtScanMode(val label: String) {
    BLE("BLE 低功耗扫描"),
    CLASSIC("经典蓝牙扫描")
}

/**
 * 蓝牙连接传输协议模式
 */
enum class BtTransportProtocol(val label: String) {
    BLE_GATT("BLE GATT"),
    CLASSIC_SPP("经典蓝牙 SPP")
}

/**
 * 蓝牙连接状态枚举
 */
enum class BleConnectionState(val label: String) {
    DISCONNECTED("未连接"),
    CONNECTING("正在建立连接..."),
    CONNECTED("已连接，正在初始化..."),
    DISCOVERING_SERVICES("正在发现 GATT 服务..."),
    READY("已连接 · 通信就绪")
}

/**
 * 设备列表过滤筛选项
 */
enum class DeviceFilterTab(val label: String) {
    NAMED("有名称设备"),
    ALL("全部设备"),
    BONDED("已配对")
}

/**
 * 扫描或已配对的通用蓝牙设备信息
 */
data class DiscoveredBluetoothDevice(
    val name: String?,
    val address: String,
    val rssi: Int,
    val isBonded: Boolean,
    val deviceType: Int = BluetoothDevice.DEVICE_TYPE_UNKNOWN,
    val serviceUuids: List<String> = emptyList(),
    val rawAdvHex: String? = null,
    val bluetoothDevice: BluetoothDevice? = null
) {
    val hasName: Boolean
        get() = !name.isNullOrBlank()

    val displayName: String
        get() = name?.takeIf { it.isNotBlank() } ?: "未命名设备"

    val deviceTypeLabel: String
        get() = when (deviceType) {
            BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "经典蓝牙"
            BluetoothDevice.DEVICE_TYPE_DUAL -> "双模(BLE+经典)"
            else -> "蓝牙"
        }

    val defaultProtocol: BtTransportProtocol
        get() = if (deviceType == BluetoothDevice.DEVICE_TYPE_CLASSIC) {
            BtTransportProtocol.CLASSIC_SPP
        } else {
            BtTransportProtocol.BLE_GATT
        }
}

/**
 * GATT 特征信息模型
 */
data class BleCharacteristicInfo(
    val serviceUuid: UUID,
    val characteristicUuid: UUID,
    val displayName: String,
    val propertiesMask: Int,
    val propertiesLabels: List<String>,
    val canRead: Boolean,
    val canWrite: Boolean,
    val canWriteNoResponse: Boolean,
    val canNotify: Boolean,
    val canIndicate: Boolean,
    val isSubscribed: Boolean = false
)

/**
 * GATT 服务信息模型
 */
data class BleServiceInfo(
    val serviceUuid: UUID,
    val displayName: String,
    val isPrimary: Boolean,
    val characteristics: List<BleCharacteristicInfo>
)

/**
 * 日志分类枚举
 */
enum class BleLogType(val tag: String) {
    INFO("系统"),
    SCAN("扫描"),
    CONNECT("连接"),
    RX("返回数据"),
    TX("发送指令"),
    ERROR("异常")
}

/**
 * 蓝牙通信与状态日志条目
 */
data class BleLogEntry(
    val id: Long,
    val timestamp: String,
    val type: BleLogType,
    val title: String,
    val detail: String,
    val rawHex: String? = null
)

/**
 * 标准 GATT 协议辅助解码与字节转换工具
 */
object BleProtocolHelper {

    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    private val KNOWN_SERVICES = mapOf(
        "00001800" to "通用访问服务 (GAP)",
        "00001801" to "通用属性服务 (GATT)",
        "00001809" to "体温计服务 (Health Thermometer)",
        "0000180a" to "设备信息服务 (Device Info)",
        "0000180d" to "心率服务 (Heart Rate)",
        "0000180f" to "电池电量服务 (Battery)",
        "00001810" to "血压服务 (Blood Pressure)",
        "00001816" to "骑行速度与踏频 (CSC)",
        "0000181a" to "环境传感服务 (Environmental)",
        "0000ffe0" to "透传串口服务 (FFE0)",
        "0000fff0" to "自定义透传服务 (FFF0)",
        "6e400001" to "Nordic UART 串口服务"
    )

    private val KNOWN_CHARACTERISTICS = mapOf(
        "00002a00" to "设备名称 (Device Name)",
        "00002a01" to "设备外观 (Appearance)",
        "00002a05" to "服务变更指示 (Service Changed)",
        "00002a19" to "电池电量 (Battery Level)",
        "00002a1c" to "体温测量值 (Temperature)",
        "00002a24" to "型号名称 (Model Number)",
        "00002a25" to "序列号 (Serial Number)",
        "00002a26" to "固件版本 (Firmware Rev)",
        "00002a27" to "硬件版本 (Hardware Rev)",
        "00002a28" to "软件版本 (Software Rev)",
        "00002a29" to "制造商名称 (Manufacturer)",
        "00002a35" to "血压测量结果 (BP Measurement)",
        "00002a36" to "实时压力数据 (Cuff Pressure)",
        "00002a37" to "心率测量值 (Heart Rate)",
        "00002a49" to "血压设备特性 (BP Feature)",
        "0000ffe1" to "串口收发特征 (FFE1)",
        "0000fff1" to "自定义通知特征 (FFF1)",
        "0000fff2" to "自定义写入特征 (FFF2)",
        "6e400002" to "UART RX 写入通道",
        "6e400003" to "UART TX 通知通道"
    )

    fun resolveServiceName(uuid: UUID): String {
        val prefix = uuid.toString().substring(0, 8).lowercase(Locale.US)
        return KNOWN_SERVICES[prefix] ?: "自定义服务 (${prefix.uppercase(Locale.US)})"
    }

    fun resolveCharacteristicName(uuid: UUID): String {
        val prefix = uuid.toString().substring(0, 8).lowercase(Locale.US)
        return KNOWN_CHARACTERISTICS[prefix] ?: "特征 (${prefix.uppercase(Locale.US)})"
    }

    fun shortUuid(uuid: UUID): String {
        val full = uuid.toString().uppercase(Locale.US)
        return if (full.endsWith("-0000-1000-8000-00805F9B34FB") && full.startsWith("0000")) {
            "0x${full.substring(4, 8)}"
        } else {
            full
        }
    }

    fun parseProperties(properties: Int): List<String> {
        val list = mutableListOf<String>()
        if ((properties and BluetoothGattCharacteristic.PROPERTY_READ) != 0) list.add("READ")
        if ((properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) list.add("WRITE")
        if ((properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            list.add("WRITE_NO_RSP")
        }
        if ((properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) list.add("NOTIFY")
        if ((properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) list.add("INDICATE")
        return list
    }

    /**
     * 格式化为以空格分隔的大写 HEX 字符串，如 "1E 78 00 50 00"
     */
    fun ByteArray.toHexString(maxBytes: Int = Int.MAX_VALUE): String {
        if (isEmpty()) return "(空数据)"
        val slice = if (size > maxBytes) copyOfRange(0, maxBytes) else this
        val hex = slice.joinToString(" ") { byte ->
            String.format(Locale.US, "%02X", byte.toInt() and 0xFF)
        }
        return if (size > maxBytes) "$hex ..." else hex
    }

    /**
     * 格式化为无符号十进制数组字符串，如 "[30, 120, 0, 80]"
     */
    fun ByteArray.toUnsignedDecString(): String {
        if (isEmpty()) return "[]"
        return joinToString(prefix = "[", postfix = "]", separator = ", ") { byte ->
            (byte.toInt() and 0xFF).toString()
        }
    }

    /**
     * 提取可打印 UTF-8/ASCII 文本，不可见控制字符以 '.' 替代
     */
    fun ByteArray.toPrintableText(): String {
        if (isEmpty()) return ""
        val utf8Attempt: String? = runCatching {
            val str = toString(Charsets.UTF_8).trim { it == '\u0000' }
            if (str.isNotBlank() && str.none { it == '\uFFFD' || (it.code < 0x20 && it != '\n' && it != '\r' && it != '\t') }) {
                str.replace("\r\n", "⏎").replace("\n", "⏎").replace("\r", "⏎")
            } else {
                null
            }
        }.getOrNull()
        if (utf8Attempt != null) return utf8Attempt

        val hasPrintable = any { (it.toInt() and 0xFF) in 0x20..0x7E }
        if (!hasPrintable) return "(二进制数据帧)"
        return buildString(size) {
            for (b in this@toPrintableText) {
                val code = b.toInt() and 0xFF
                if (code in 0x20..0x7E) {
                    append(code.toChar())
                } else {
                    append('.')
                }
            }
        }
    }

    /**
     * 将用户输入的十六进制字符串解析为 ByteArray（自动兼容空格、冒号、横杠、0x前缀）
     */
    fun parseHexInput(input: String): ByteArray? {
        val cleaned = input
            .replace("0x", "", ignoreCase = true)
            .replace(Regex("[\\s:\\-,]"), "")
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        if (!cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null

        return ByteArray(cleaned.length / 2) { index ->
            cleaned.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    /**
     * 尝试识别标准蓝牙 SIG 特征载荷（如心率 0x2A37、血压 0x2A35/0x2A36、电量 0x2A19、设备信息字符串等）
     */
    fun tryDecodeStandardGattPayload(characteristicUuid: UUID, data: ByteArray): String? {
        if (data.isEmpty()) return null
        val prefix = characteristicUuid.toString().substring(0, 8).lowercase(Locale.US)
        return when (prefix) {
            "00002a19" -> "电池电量: ${data[0].toInt() and 0xFF}%"
            "00002a37" -> {
                val flags = data[0].toInt() and 0xFF
                val isUint16 = (flags and 0x01) != 0
                val hr = if (isUint16 && data.size >= 3) {
                    (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
                } else if (data.size >= 2) {
                    data[1].toInt() and 0xFF
                } else null
                hr?.let { "心率: $it bpm" }
            }
            "00002a35", "00002a36" -> decodeBloodPressureSummary(data, prefix == "00002a36")
            "00002a00", "00002a24", "00002a25", "00002a26", "00002a27", "00002a28", "00002a29" -> {
                val text = data.toString(Charsets.UTF_8).trim { it <= ' ' || it == '\u0000' }
                if (text.isNotEmpty()) "文本内容: $text" else null
            }
            else -> null
        }
    }

    private fun decodeBloodPressureSummary(data: ByteArray, isIntermediate: Boolean): String? {
        if (data.size < 7) return null
        val flags = data[0].toInt() and 0xFF
        val unit = if ((flags and 0x01) != 0) "kPa" else "mmHg"
        val hasTimestamp = (flags and 0x02) != 0
        val hasPulse = (flags and 0x04) != 0

        val sys = decodeSFloat(data[1], data[2])
        val dia = decodeSFloat(data[3], data[4])
        val map = decodeSFloat(data[5], data[6])

        var offset = 7
        if (hasTimestamp && data.size >= offset + 7) offset += 7
        val pulse = if (hasPulse && data.size >= offset + 2) {
            decodeSFloat(data[offset], data[offset + 1])
        } else null

        return if (isIntermediate) {
            "实时压力: ${formatFloat(sys, unit)} $unit" +
                (pulse?.takeIf { !it.isNaN() }?.let { " | 脉率: ${it.toInt()} bpm" } ?: "")
        } else {
            "收缩压: ${formatFloat(sys, unit)} $unit, 舒张压: ${formatFloat(dia, unit)} $unit, 平均压: ${formatFloat(map, unit)} $unit" +
                (pulse?.takeIf { !it.isNaN() }?.let { ", 脉率: ${it.toInt()} bpm" } ?: "")
        }
    }

    private fun decodeSFloat(b0: Byte, b1: Byte): Float {
        val raw = (b0.toInt() and 0xFF) or ((b1.toInt() and 0xFF) shl 8)
        if (raw == 0x07FF || raw == 0x0800 || raw == 0x07FE || raw == 0x0802 || raw == 0x0801) {
            return Float.NaN
        }
        var mantissa = raw and 0x0FFF
        if (mantissa >= 0x0800) mantissa -= 0x1000
        var exponent = (raw ushr 12) and 0x0F
        if (exponent >= 0x08) exponent -= 0x10
        return (mantissa * 10.0.pow(exponent.toDouble())).toFloat()
    }

    private fun formatFloat(v: Float, unit: String): String {
        if (v.isNaN()) return "--"
        return if (unit == "kPa") String.format(Locale.US, "%.1f", v) else v.toInt().toString()
    }
}
