package com.example.testdome.ui.fuelgauge

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * 燃油状态数据与控制状态
 *
 * @param initialLevel 初始油量百分比 (0.0f ~ 1.0f)
 * @param tankCapacityLiters 油箱总容积 (升)，默认 60L
 * @param fuelConsumptionPer100Km 百公里综合油耗 (L/100km)，默认 7.5L
 * @param lowFuelThreshold 低油量告警阈值 (默认 0.15f，即 15%)
 */
@Stable
class FuelGaugeState(
    initialLevel: Float = 0.65f,
    val tankCapacityLiters: Float = 60f,
    val fuelConsumptionPer100Km: Float = 7.5f,
    val lowFuelThreshold: Float = 0.15f
) {
    /**
     * 当前油量比例 (0.0f 表示空箱 E，1.0f 表示满箱 F)
     */
    var fuelLevel by mutableFloatStateOf(initialLevel.coerceIn(0f, 1f))

    /**
     * 是否正在模拟行车耗油
     */
    var isSimulatingDriving by mutableStateOf(false)

    /**
     * 剩余油量 (升)
     */
    val remainingLiters: Float
        get() = fuelLevel * tankCapacityLiters

    /**
     * 估算剩余续航里程 (公里)
     */
    val remainingRangeKm: Int
        get() = if (fuelConsumptionPer100Km > 0f) {
            ((remainingLiters / fuelConsumptionPer100Km) * 100).roundToInt()
        } else {
            0
        }

    /**
     * 是否处于低油量警示状态
     */
    val isLowFuel: Boolean
        get() = fuelLevel <= lowFuelThreshold

    /**
     * 更新油量值
     */
    fun updateLevel(newLevel: Float) {
        fuelLevel = newLevel.coerceIn(0f, 1f)
    }

    /**
     * 一键加满
     */
    fun fillTank() {
        fuelLevel = 1.0f
    }

    /**
     * 消耗燃油 (用于模拟行驶)
     */
    fun consumeFuel(delta: Float) {
        val next = (fuelLevel - delta).coerceIn(0f, 1f)
        fuelLevel = next
        if (next <= 0f) {
            isSimulatingDriving = false
        }
    }

    companion object {
        /**
         * 状态持久化 Saver，保证在横竖屏旋转或配置变更时状态不丢失
         */
        val Saver: Saver<FuelGaugeState, Float> = Saver(
            save = { it.fuelLevel },
            restore = { savedLevel -> FuelGaugeState(initialLevel = savedLevel) }
        )
    }
}

/**
 * 记住燃油表状态，支持在横竖屏切换等配置变更后恢复状态
 */
@Composable
fun rememberFuelGaugeState(
    initialLevel: Float = 0.65f,
    tankCapacityLiters: Float = 60f,
    fuelConsumptionPer100Km: Float = 7.5f,
    lowFuelThreshold: Float = 0.15f
): FuelGaugeState {
    return rememberSaveable(
        saver = FuelGaugeState.Saver
    ) {
        FuelGaugeState(
            initialLevel = initialLevel,
            tankCapacityLiters = tankCapacityLiters,
            fuelConsumptionPer100Km = fuelConsumptionPer100Km,
            lowFuelThreshold = lowFuelThreshold
        )
    }
}
