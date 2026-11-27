package com.example.testdome.ui.fuelgauge

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 汽车油表颜色配置主题
 */
@Immutable
data class FuelGaugeColors(
    /** 表盘暗色底盘颜色 */
    val dialBackground: Color = Color(0xFF14171E),
    /** 外环边框高光颜色 */
    val outerRingColor: Color = Color(0xFF282F3E),
    /** 刻度槽底轨颜色 */
    val trackBackgroundColor: Color = Color(0xFF222834),
    /** 正常油量渐变前景色 */
    val normalTrackColors: List<Color> = listOf(
        Color(0xFF00E5FF), // 科技青蓝
        Color(0xFF00E676)  // 饱满翠绿
    ),
    /** 低油量告警区颜色 */
    val warningColor: Color = Color(0xFFFF3D00),
    /** 普通刻度线颜色 */
    val tickColor: Color = Color(0xFF90A4AE),
    /** 强调刻度线颜色 (E/F) */
    val majorTickColor: Color = Color(0xFFECEFF1),
    /** 刻度文字颜色 */
    val textColor: Color = Color(0xFFCFD8DC),
    /** 指针针体颜色 */
    val needleColor: Color = Color(0xFFFF1744),
    /** 指针中心轴心金属外圈 */
    val hubRingColor: Color = Color(0xFF37474F),
    /** 指针中心轴心内层颜色 */
    val hubCenterColor: Color = Color(0xFF212121),
    /** 指针中心高亮点 */
    val hubDotColor: Color = Color(0xFFFF5252),
    /** 油箱图标颜色 */
    val fuelIconColor: Color = Color(0xFFB0BEC5),
    /** 低油量告警激活颜色 */
    val warningActiveColor: Color = Color(0xFFFF1744)
)
