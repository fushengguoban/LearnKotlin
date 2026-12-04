package com.example.testdome.page

import java.util.Locale

/**
 * 酒测模块串口通信协议编解码与拆包器
 *
 * 协议指令清单：
 * 1. 吹气压力等级设置（0x09）：
 *    - A -> D：0C 0A 07 09 XX CC CC（XX 取值 1~15，值越大越难吹动）
 *    - D -> A：0C 0D 07 09 XX CC CC 或 0C 0D 06 21 CC CC（设置成功）
 * 2. 吹气时间设置（0xA0）：
 *    - A -> D：0C 0A 07 A0 XX CC CC（XX 取值 2~15，连续吹气 2~15 秒后启动测试）
 *    - D -> A：0C 0D 07 A0 XX CC CC
 * 3. 开始酒精测量（0x02）：
 *    - A -> D：0C 0A 06 02 CC CC
 * 4. 测试结果上报（0x07）：
 *    - D -> A：0C 0D 08 07 XX XX CC CC（高 8 位在前，低 8 位在后，raw / 100.0 = mg/L，范围 0.00~2.00 mg/L）
 *    - 例 00 18 -> 0x0018 = 24 -> 0.24 mg/L
 *    - 旧国标：mg/L * 220 (mg/100mL) -> 52.8 mg/100mL
 *    - 24 新国标：mg/L * 230 (mg/100mL) -> 55.2 mg/100mL
 */
object AlcoholPressureProtocol {

    const val MIN_PRESSURE_LEVEL = 1
    const val MAX_PRESSURE_LEVEL = 15

    const val MIN_BLOW_TIME_SEC = 2
    const val MAX_BLOW_TIME_SEC = 15

    private const val HEADER_1: Byte = 0x0C
    private const val HEADER_APP_TO_DEV: Byte = 0x0A
    private const val HEADER_DEV_TO_APP: Byte = 0x0D
    private const val TAIL_BYTE: Byte = 0xCC.toByte()

    const val CMD_START_MEASURE: Byte = 0x02
    const val CMD_MEASURE_RESULT: Byte = 0x07
    const val CMD_SET_PRESSURE: Byte = 0x09
    const val CMD_COMMON_SET_SUCCESS: Byte = 0x21
    const val CMD_SET_BLOW_TIME: Byte = 0xA0.toByte()

    /** 生成设置吹气压力等级指令：0C 0A 07 09 XX CC CC */
    fun buildSetPressureCommand(level: Int): ByteArray {
        val clamped = level.coerceIn(MIN_PRESSURE_LEVEL, MAX_PRESSURE_LEVEL)
        return byteArrayOf(
            HEADER_1,
            HEADER_APP_TO_DEV,
            0x07,
            CMD_SET_PRESSURE,
            clamped.toByte(),
            TAIL_BYTE,
            TAIL_BYTE
        )
    }

    /** 生成设置吹气时间指令：0C 0A 07 A0 XX CC CC（2~15 秒） */
    fun buildSetBlowTimeCommand(seconds: Int): ByteArray {
        val clamped = seconds.coerceIn(MIN_BLOW_TIME_SEC, MAX_BLOW_TIME_SEC)
        return byteArrayOf(
            HEADER_1,
            HEADER_APP_TO_DEV,
            0x07,
            CMD_SET_BLOW_TIME,
            clamped.toByte(),
            TAIL_BYTE,
            TAIL_BYTE
        )
    }

    /** 生成开始酒精检测指令：0C 0A 06 02 CC CC */
    fun buildStartMeasureCommand(): ByteArray {
        return byteArrayOf(
            HEADER_1,
            HEADER_APP_TO_DEV,
            0x06,
            CMD_START_MEASURE,
            TAIL_BYTE,
            TAIL_BYTE
        )
    }

    /** 构造模拟测试结果帧（仅限手动模拟调试按钮使用）：0C 0D 08 07 XX XX CC CC */
    fun buildMockResultFrame(rawValue: Int): ByteArray {
        val clamped = rawValue.coerceIn(0, 200)
        val high = ((clamped shr 8) and 0xFF).toByte()
        val low = (clamped and 0xFF).toByte()
        return byteArrayOf(
            HEADER_1,
            HEADER_DEV_TO_APP,
            0x08,
            CMD_MEASURE_RESULT,
            high,
            low,
            TAIL_BYTE,
            TAIL_BYTE
        )
    }

    /** 构造模拟压力设置成功回包：0C 0D 07 09 XX CC CC */
    fun buildMockPressureAckFrame(level: Int): ByteArray {
        return byteArrayOf(
            HEADER_1,
            HEADER_DEV_TO_APP,
            0x07,
            CMD_SET_PRESSURE,
            level.coerceIn(MIN_PRESSURE_LEVEL, MAX_PRESSURE_LEVEL).toByte(),
            TAIL_BYTE,
            TAIL_BYTE
        )
    }

    /** 构造模拟吹气时间设置成功回包：0C 0D 07 A0 XX CC CC */
    fun buildMockBlowTimeAckFrame(seconds: Int): ByteArray {
        return byteArrayOf(
            HEADER_1,
            HEADER_DEV_TO_APP,
            0x07,
            CMD_SET_BLOW_TIME,
            seconds.coerceIn(MIN_BLOW_TIME_SEC, MAX_BLOW_TIME_SEC).toByte(),
            TAIL_BYTE,
            TAIL_BYTE
        )
    }

    /** 将字节数组格式化为大写空格分隔 HEX 字符串 */
    fun ByteArray.toHexText(): String =
        joinToString(" ") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }

    /** 解析完整单帧数据 */
    fun parseFrame(frame: ByteArray): ParsedAlcoholPacket {
        val hex = frame.toHexText()
        if (frame.size < 6) return ParsedAlcoholPacket.Unknown(hex)
        if (frame[0] != HEADER_1 || (frame[1] != HEADER_DEV_TO_APP && frame[1] != HEADER_APP_TO_DEV)) {
            return ParsedAlcoholPacket.Unknown(hex)
        }
        val cmd = frame[3]
        return when (cmd) {
            // 测试结果：0C 0D 08 07 XX XX CC CC
            CMD_MEASURE_RESULT -> {
                if (frame.size >= 8) {
                    val high = frame[4].toInt() and 0xFF
                    val low = frame[5].toInt() and 0xFF
                    val raw = (high shl 8) or low
                    val mgPerL = raw / 100.0
                    val oldStd = mgPerL * 220.0
                    val newStd = mgPerL * 230.0
                    ParsedAlcoholPacket.MeasureResult(
                        rawValue = raw,
                        mgPerL = mgPerL,
                        oldStandardMgPer100mL = oldStd,
                        newStandardMgPer100mL = newStd,
                        rawHex = hex
                    )
                } else {
                    ParsedAlcoholPacket.Unknown(hex)
                }
            }

            // 吹气压力设置应答：0C 0D 07 09 XX CC CC / 0C 0D 06 09 CC CC
            CMD_SET_PRESSURE -> {
                val payloadByte = if (frame.size >= 7) frame[4].toInt() and 0xFF else null
                val isSuccess = payloadByte == null || payloadByte in 0..MAX_PRESSURE_LEVEL
                ParsedAlcoholPacket.PressureAck(
                    success = isSuccess,
                    echoedValue = payloadByte,
                    rawHex = hex
                )
            }

            // 通用设置成功应答：0C 0D 06 21 CC CC
            CMD_COMMON_SET_SUCCESS -> {
                ParsedAlcoholPacket.CommonSetSuccessAck(rawHex = hex)
            }

            // 吹气时间设置应答：0C 0D 07 A0 XX CC CC
            CMD_SET_BLOW_TIME -> {
                if (frame.size >= 7) {
                    val echoedSec = frame[4].toInt() and 0xFF
                    val isSuccess = echoedSec in MIN_BLOW_TIME_SEC..MAX_BLOW_TIME_SEC
                    ParsedAlcoholPacket.BlowTimeAck(
                        success = isSuccess,
                        seconds = echoedSec,
                        rawHex = hex
                    )
                } else {
                    ParsedAlcoholPacket.Unknown(hex)
                }
            }

            // 开始测量指令应答：0C 0D 06 02 CC CC
            CMD_START_MEASURE -> {
                ParsedAlcoholPacket.StartMeasureAck(rawHex = hex)
            }

            else -> ParsedAlcoholPacket.Unknown(hex)
        }
    }
}

sealed interface ParsedAlcoholPacket {
    val rawHex: String

    data class MeasureResult(
        val rawValue: Int,
        val mgPerL: Double,
        val oldStandardMgPer100mL: Double,
        val newStandardMgPer100mL: Double,
        override val rawHex: String
    ) : ParsedAlcoholPacket {
        val levelLabel: String
            get() = when {
                newStandardMgPer100mL < 20.0 -> "正常（未饮酒）"
                newStandardMgPer100mL < 80.0 -> "饮酒驾驶（酒驾）"
                else -> "醉酒驾驶（醉驾）"
            }

        val severity: Int
            get() = when {
                newStandardMgPer100mL < 20.0 -> 0
                newStandardMgPer100mL < 80.0 -> 1
                else -> 2
            }
    }

    data class PressureAck(
        val success: Boolean,
        val echoedValue: Int?,
        override val rawHex: String
    ) : ParsedAlcoholPacket

    data class BlowTimeAck(
        val success: Boolean,
        val seconds: Int,
        override val rawHex: String
    ) : ParsedAlcoholPacket

    data class CommonSetSuccessAck(
        override val rawHex: String
    ) : ParsedAlcoholPacket

    data class StartMeasureAck(
        override val rawHex: String
    ) : ParsedAlcoholPacket

    data class Unknown(
        override val rawHex: String
    ) : ParsedAlcoholPacket
}

/**
 * 流式拆包器：兼容串口分包与粘包（识别帧头 0C 0D/0A、帧长与帧尾 CC CC）
 */
class AlcoholFrameAssembler {
    private val buffer = ArrayList<Byte>(64)

    @Synchronized
    fun append(chunk: ByteArray): List<ByteArray> {
        chunk.forEach { buffer.add(it) }
        val frames = mutableListOf<ByteArray>()

        while (buffer.size >= 6) {
            val headIdx = buffer.indexOf(0x0C.toByte())
            if (headIdx < 0) {
                buffer.clear()
                break
            }
            if (headIdx > 0) {
                repeat(headIdx) { buffer.removeAt(0) }
            }
            if (buffer.size < 6) break

            val second = buffer[1]
            if (second != 0x0D.toByte() && second != 0x0A.toByte()) {
                buffer.removeAt(0)
                continue
            }

            val expectedLen = buffer[2].toInt() and 0xFF
            if (expectedLen !in 6..32) {
                buffer.removeAt(0)
                continue
            }
            if (buffer.size < expectedLen) {
                break
            }

            val tail1 = buffer[expectedLen - 2]
            val tail2 = buffer[expectedLen - 1]
            if (tail1 == 0xCC.toByte() && tail2 == 0xCC.toByte()) {
                val frame = ByteArray(expectedLen) { buffer[it] }
                frames.add(frame)
                repeat(expectedLen) { buffer.removeAt(0) }
            } else {
                buffer.removeAt(0)
            }
        }

        if (buffer.size > 256) {
            buffer.clear()
        }
        return frames
    }

    @Synchronized
    fun clear() {
        buffer.clear()
    }
}
