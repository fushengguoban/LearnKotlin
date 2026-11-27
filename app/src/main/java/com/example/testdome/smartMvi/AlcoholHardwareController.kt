package com.example.testdome.smartMvi

import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 【用法样板二 · 苦力层】独立硬件与业务计算控制器（纯 Kotlin 类，完全不碰任何 UI State！）
 *
 * 架构职责拆分：
 * - 在重业务页面中，把串口协议解析、声光硬件驱动、阈值公式计算全部下沉到这个 Controller 中；
 * - 对外只向 ViewModel 暴露干净的 [sensorEvents] 数据流和语义化操作方法，让 ViewModel 保持薄而清晰。
 */
sealed interface AlcoholHardwareEvent {
    /** 传感器嗅探到酒精/气体靠近 */
    data object GasDetected : AlcoholHardwareEvent

    /** 用户开始持续吹气 */
    data object BlowingStarted : AlcoholHardwareEvent

    /** 用户吹气中断或传感器异常 */
    data class BlowFault(val reason: String) : AlcoholHardwareEvent

    /** 传感器完成采样，产出最终酒精浓度值 (mg/100ml) */
    data class Measured(val mgPer100ml: BigDecimal) : AlcoholHardwareEvent
}

class AlcoholHardwareController {

    companion object {
        private const val TAG = "AlcoholHardware"
        private val PASS_THRESHOLD = BigDecimal("20.00")
        private val DRUNK_THRESHOLD = BigDecimal("80.00")
    }

    private val _sensorEvents = MutableSharedFlow<AlcoholHardwareEvent>(extraBufferCapacity = 16)
    val sensorEvents: Flow<AlcoholHardwareEvent> = _sensorEvents.asSharedFlow()

    /** 读取设备默认倒计时配置（模拟从 MMKV 读取） */
    fun loadDefaultCountdownSeconds(): Int = 15

    /** 纯业务算法：根据酒精浓度判定等级 */
    fun evaluateResult(rawValue: BigDecimal): Pair<String, AlcoholResultLevel> {
        val formatted = rawValue.setScale(2, RoundingMode.HALF_UP).toPlainString()
        val level = when {
            rawValue < PASS_THRESHOLD -> AlcoholResultLevel.PASS
            rawValue < DRUNK_THRESHOLD -> AlcoholResultLevel.DRINK_WARNING
            else -> AlcoholResultLevel.DRUNK_DANGER
        }
        return formatted to level
    }

    /** 模拟驱动硬件语音与灯光提示 */
    fun playVoiceAndLight(prompt: String) {
        Log.i(TAG, "🔊 硬件语音/灯光驱动 -> $prompt")
    }

    /** 模拟调用管理码核验接口 */
    suspend fun verifyAdminCodeRemote(code: String): Boolean {
        delay(600)
        return code == "8888"
    }

    /** 释放底层串口/语音资源 */
    fun releaseHardware() {
        Log.i(TAG, "🔌 已关闭酒精传感器串口并释放声光资源")
    }

    // ---- 以下为供无硬件环境测试/演示用的模拟信号触发器（真实项目中由串口读取线程 emit） ----

    fun simulateGasDetected() {
        _sensorEvents.tryEmit(AlcoholHardwareEvent.GasDetected)
    }

    suspend fun simulateFullBlowProcess(targetMg: Double) {
        _sensorEvents.emit(AlcoholHardwareEvent.GasDetected)
        delay(300)
        _sensorEvents.emit(AlcoholHardwareEvent.BlowingStarted)
        delay(1600)
        _sensorEvents.emit(AlcoholHardwareEvent.Measured(BigDecimal.valueOf(targetMg)))
    }

    fun simulateBlowInterrupted() {
        _sensorEvents.tryEmit(AlcoholHardwareEvent.BlowFault("吹气力度不足中断，请重新吹气"))
    }
}
