package com.example.testdome.ui.fuelgauge

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 自定义汽车油表仪表盘组件 (Jetpack Compose)
 *
 * 特性亮点：
 * 1. 响应式与全尺寸自适应：基于容器 `size.minDimension` 计算所有尺寸，适配手表、小屏手机、折叠屏及车载大屏；
 * 2. 指针阻尼动画：支持平滑拟真的机械指针弹跳与移动动画；
 * 3. 科技风双色弧轨：低油量红区告警与正常高亮渐变轨道；
 * 4. 汽车专用标识：集成油箱图标、加油口方向箭头 (▶) 以及动态续航里程提示；
 * 5. 高性能绘制：使用 rememberTextMeasurer 与 DrawScope 原生绘制，无额外过度绘制。
 *
 * @param fuelLevel 当前油量百分比 (0.0f ~ 1.0f)
 * @param modifier 修饰符，推荐使用带有尺寸限制或 aspectRatio 的修饰符
 * @param colors 仪表盘配色主题
 * @param lowFuelThreshold 低油量告警红线 (默认 0.15f，即 15%)
 * @param tankCapacityLiters 油箱总容积 (升)
 * @param estimatedRangeKm 满油预估总续航里程 (km)
 * @param showDigitalReadout 是否在表盘底部中央显示数字油量与续航
 */
@Composable
fun FuelGaugeView(
    fuelLevel: Float,
    modifier: Modifier = Modifier,
    colors: FuelGaugeColors = FuelGaugeColors(),
    lowFuelThreshold: Float = 0.15f,
    tankCapacityLiters: Float = 60f,
    estimatedRangeKm: Int = 650,
    showDigitalReadout: Boolean = true
) {
    // 限制输入范围并添加平滑阻尼补间动画
    val clampedTarget = fuelLevel.coerceIn(0f, 1f)
    val animatedFuelLevel by animateFloatAsState(
        targetValue = clampedTarget,
        animationSpec = tween(
            durationMillis = 850,
            easing = FastOutSlowInEasing
        ),
        label = "FuelNeedleAnimation"
    )

    val textMeasurer = rememberTextMeasurer()

    // 起始角与扫掠角度：
    // 起始角 150°，扫掠 240°：
    // 0% (E) = 150° (左下方)
    // 25% = 210° (左上方)
    // 50% = 270° (正上方 12 点钟方向)
    // 75% = 330° (右上方)
    // 100% (F) = 390°/30° (右下方)
    // 底部留出 120° 黄金区域用于显示数字信息与汽车油箱标识
    val startAngle = 150f
    val sweepAngle = 240f

    BoxWithConstraints(
        modifier = modifier.aspectRatio(1f)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dim = min(size.width, size.height)
            if (dim <= 0f) return@Canvas

            val center = Offset(size.width / 2f, size.height / 2f)

            // 比例尺度定义 (全屏/小屏自适应)
            val outerRadius = dim * 0.46f
            val dialRadius = dim * 0.42f
            val trackStrokeWidth = dim * 0.032f
            val trackRadius = dialRadius - trackStrokeWidth / 2f

            // 1. 绘制表盘背景与金属质感外环
            drawDialBackground(
                center = center,
                outerRadius = outerRadius,
                dialRadius = dialRadius,
                colors = colors
            )

            // 2. 绘制弧形刻度导轨 (背景暗轨与高亮激活轨)
            drawTrackArcs(
                center = center,
                radius = trackRadius,
                strokeWidth = trackStrokeWidth,
                startAngle = startAngle,
                sweepAngle = sweepAngle,
                fuelLevel = animatedFuelLevel,
                lowFuelThreshold = lowFuelThreshold,
                colors = colors
            )

            // 3. 绘制刻度线与标注文本 (E, 1/4, 1/2, 3/4, F)
            drawTicksAndLabels(
                center = center,
                radius = dialRadius - trackStrokeWidth - dim * 0.015f,
                dim = dim,
                startAngle = startAngle,
                sweepAngle = sweepAngle,
                lowFuelThreshold = lowFuelThreshold,
                colors = colors,
                textMeasurer = textMeasurer
            )

            // 4. 绘制油箱图标与油箱口指示
            drawFuelPumpIcon(
                center = center,
                dim = dim,
                isLowFuel = animatedFuelLevel <= lowFuelThreshold,
                colors = colors
            )

            // 5. 绘制底部数字油量读数与续航里程
            if (showDigitalReadout) {
                drawDigitalInfo(
                    center = center,
                    dim = dim,
                    fuelLevel = animatedFuelLevel,
                    tankCapacity = tankCapacityLiters,
                    estimatedRangeKm = estimatedRangeKm,
                    isLowFuel = animatedFuelLevel <= lowFuelThreshold,
                    colors = colors,
                    textMeasurer = textMeasurer
                )
            }

            // 6. 绘制动态指针与中心轮毂
            val needleAngle = startAngle + animatedFuelLevel * sweepAngle
            drawNeedle(
                center = center,
                dim = dim,
                dialRadius = dialRadius,
                angleDeg = needleAngle,
                colors = colors
            )
        }
    }
}

/**
 * 绘制表盘背景底色与边缘饰圈
 */
private fun DrawScope.drawDialBackground(
    center: Offset,
    outerRadius: Float,
    dialRadius: Float,
    colors: FuelGaugeColors
) {
    // 外层金属反光边框
    drawCircle(
        color = colors.outerRingColor,
        radius = outerRadius,
        center = center,
        style = Stroke(width = dialRadius * 0.04f)
    )

    // 内部渐变表盘底色
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                colors.dialBackground.copy(alpha = 0.95f),
                Color(0xFF0A0C10)
            ),
            center = center,
            radius = dialRadius
        ),
        radius = dialRadius,
        center = center
    )
}

/**
 * 绘制弧形轨道（暗色背景槽 + 激活油量弧线 + 低油量红区）
 */
private fun DrawScope.drawTrackArcs(
    center: Offset,
    radius: Float,
    strokeWidth: Float,
    startAngle: Float,
    sweepAngle: Float,
    fuelLevel: Float,
    lowFuelThreshold: Float,
    colors: FuelGaugeColors
) {
    val topLeft = Offset(center.x - radius, center.y - radius)
    val arcSize = Size(radius * 2, radius * 2)

    // 底层暗色完整轨道
    drawArc(
        color = colors.trackBackgroundColor,
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    )

    // 低油量警示静态弧线底衬 (0% ~ threshold)
    val warningSweep = sweepAngle * lowFuelThreshold
    drawArc(
        color = colors.warningColor.copy(alpha = 0.25f),
        startAngle = startAngle,
        sweepAngle = warningSweep,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    )

    // 当前油量有效填充弧度
    val activeSweep = (sweepAngle * fuelLevel).coerceAtLeast(0.1f)

    if (fuelLevel <= lowFuelThreshold) {
        // 当前处于低油量区间：全红警示弧
        drawArc(
            color = colors.warningColor,
            startAngle = startAngle,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    } else {
        // 低油量段保持红黄警示色
        drawArc(
            color = colors.warningColor,
            startAngle = startAngle,
            sweepAngle = warningSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        // 超过红线部分采用科技蓝绿渐变高亮
        val normalStartAngle = startAngle + warningSweep
        val normalSweep = activeSweep - warningSweep
        if (normalSweep > 0f) {
            drawArc(
                brush = Brush.sweepGradient(
                    colors = colors.normalTrackColors,
                    center = center
                ),
                startAngle = normalStartAngle,
                sweepAngle = normalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * 绘制主次刻度线与 E, 1/4, 1/2, 3/4, F 标签
 */
private fun DrawScope.drawTicksAndLabels(
    center: Offset,
    radius: Float,
    dim: Float,
    startAngle: Float,
    sweepAngle: Float,
    lowFuelThreshold: Float,
    colors: FuelGaugeColors,
    textMeasurer: TextMeasurer
) {
    // 划分 20 个刻度区间，共 21 根刻度线
    val totalSteps = 20
    val majorTickLength = dim * 0.042f
    val minorTickLength = dim * 0.022f
    val majorStrokeWidth = dim * 0.009f
    val minorStrokeWidth = dim * 0.005f

    val labelDistance = radius - majorTickLength - dim * 0.032f
    val labelFontSize = (dim * 0.030f).sp

    for (i in 0..totalSteps) {
        val fraction = i.toFloat() / totalSteps
        val angleDeg = startAngle + fraction * sweepAngle
        val angleRad = Math.toRadians(angleDeg.toDouble())

        val isMajor = (i % 5 == 0) // 0(E), 5(1/4), 10(1/2), 15(3/4), 20(F)
        val isWarningZone = fraction <= lowFuelThreshold

        val tickLength = if (isMajor) majorTickLength else minorTickLength
        val strokeWidth = if (isMajor) majorStrokeWidth else minorStrokeWidth

        val tickColor = when {
            isWarningZone -> colors.warningColor
            isMajor -> colors.majorTickColor
            else -> colors.tickColor
        }

        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()

        val startX = center.x + radius * cosA
        val startY = center.y + radius * sinA

        val endX = center.x + (radius - tickLength) * cosA
        val endY = center.y + (radius - tickLength) * sinA

        drawLine(
            color = tickColor,
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        // 绘制主刻度文字
        if (isMajor) {
            val labelText = when (i) {
                0 -> "E"
                5 -> "1/4"
                10 -> "1/2"
                15 -> "3/4"
                20 -> "F"
                else -> ""
            }

            val textColor = when (i) {
                0 -> colors.warningColor
                20 -> colors.normalTrackColors.lastOrNull() ?: colors.textColor
                else -> colors.textColor
            }

            val textLayoutResult = textMeasurer.measure(
                text = AnnotatedString(labelText),
                style = TextStyle(
                    color = textColor,
                    fontSize = labelFontSize,
                    fontWeight = if (i == 0 || i == 20) FontWeight.ExtraBold else FontWeight.Medium,
                    fontFamily = FontFamily.SansSerif
                )
            )

            val textX = center.x + labelDistance * cosA - (textLayoutResult.size.width / 2f)
            val textY = center.y + labelDistance * sinA - (textLayoutResult.size.height / 2f)

            drawText(
                textLayoutResult = textLayoutResult,
                topLeft = Offset(textX, textY)
            )
        }
    }
}

/**
 * 绘制油箱小图标与油箱口方向指示箭头 (⛽ ▶)
 */
private fun DrawScope.drawFuelPumpIcon(
    center: Offset,
    dim: Float,
    isLowFuel: Boolean,
    colors: FuelGaugeColors
) {
    // 放置在圆心上方
    val iconCenter = Offset(center.x, center.y - dim * 0.15f)
    val iconColor = if (isLowFuel) colors.warningActiveColor else colors.fuelIconColor
    val pumpWidth = dim * 0.046f
    val pumpHeight = dim * 0.062f

    // 1. 绘制加油机主体 (圆角矩形)
    val bodyLeft = iconCenter.x - pumpWidth / 2f
    val bodyTop = iconCenter.y - pumpHeight / 2f

    drawRect(
        color = iconColor,
        topLeft = Offset(bodyLeft, bodyTop),
        size = Size(pumpWidth * 0.65f, pumpHeight),
        style = Stroke(width = dim * 0.006f)
    )

    // 2. 加油机顶部指示窗
    drawRect(
        color = iconColor,
        topLeft = Offset(bodyLeft + pumpWidth * 0.12f, bodyTop + pumpHeight * 0.15f),
        size = Size(pumpWidth * 0.42f, pumpHeight * 0.28f),
        style = Stroke(width = dim * 0.004f)
    )

    // 3. 加油管与加油枪
    val hosePath = Path().apply {
        moveTo(bodyLeft + pumpWidth * 0.65f, bodyTop + pumpHeight * 0.35f)
        lineTo(bodyLeft + pumpWidth * 0.95f, bodyTop + pumpHeight * 0.35f)
        lineTo(bodyLeft + pumpWidth * 0.95f, bodyTop + pumpHeight * 0.75f)
        lineTo(bodyLeft + pumpWidth * 0.85f, bodyTop + pumpHeight * 0.85f)
    }
    drawPath(
        path = hosePath,
        color = iconColor,
        style = Stroke(width = dim * 0.005f, cap = StrokeCap.Round)
    )

    // 4. 油箱盖方向指示三角形 (右侧 ▶)
    val arrowPath = Path().apply {
        val arrowLeft = bodyLeft + pumpWidth * 1.15f
        val arrowTop = bodyTop + pumpHeight * 0.45f
        val arrowSize = dim * 0.016f
        moveTo(arrowLeft, arrowTop)
        lineTo(arrowLeft + arrowSize, arrowTop + arrowSize / 2f)
        lineTo(arrowLeft, arrowTop + arrowSize)
        close()
    }
    drawPath(
        path = arrowPath,
        color = iconColor
    )
}

/**
 * 绘制表盘中央/底部的数字油量与预估续航读数
 */
private fun DrawScope.drawDigitalInfo(
    center: Offset,
    dim: Float,
    fuelLevel: Float,
    tankCapacity: Float,
    estimatedRangeKm: Int,
    isLowFuel: Boolean,
    colors: FuelGaugeColors,
    textMeasurer: TextMeasurer
) {
    val percentValue = (fuelLevel * 100).roundToInt()
    val remainingLiters = String.format("%.1f", fuelLevel * tankCapacity)
    val currentRange = (fuelLevel * estimatedRangeKm).roundToInt()

    // 主数字：百分比 (如 68%)，居中偏下但保持在表盘内部
    val percentFontSize = (dim * 0.058f).sp
    val percentColor = if (isLowFuel) colors.warningColor else Color.White

    val percentResult = textMeasurer.measure(
        text = AnnotatedString("$percentValue%"),
        style = TextStyle(
            color = percentColor,
            fontSize = percentFontSize,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.SansSerif
        )
    )

    val percentY = center.y + dim * 0.09f
    drawText(
        textLayoutResult = percentResult,
        topLeft = Offset(
            center.x - percentResult.size.width / 2f,
            percentY
        )
    )

    // 副标题：剩余升数与续航 (如 "40.8L · 续航 442km")
    val subText = if (isLowFuel) {
        "⚠ 油量过低，请加油"
    } else {
        "${remainingLiters}L · 续航${currentRange}km"
    }

    val subFontSize = (dim * 0.023f).sp
    val subColor = if (isLowFuel) colors.warningColor else colors.textColor.copy(alpha = 0.85f)

    val subResult = textMeasurer.measure(
        text = AnnotatedString(subText),
        style = TextStyle(
            color = subColor,
            fontSize = subFontSize,
            fontWeight = if (isLowFuel) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.SansSerif
        )
    )

    val subY = percentY + percentResult.size.height + dim * 0.004f
    drawText(
        textLayoutResult = subResult,
        topLeft = Offset(
            center.x - subResult.size.width / 2f,
            subY
        )
    )
}

/**
 * 绘制动感立体指针与金属轴心轮毂
 */
private fun DrawScope.drawNeedle(
    center: Offset,
    dim: Float,
    dialRadius: Float,
    angleDeg: Float,
    colors: FuelGaugeColors
) {
    val needleLength = dialRadius * 0.76f
    val needleBaseWidth = dim * 0.024f
    val needleTailLength = dim * 0.075f
    val hubRadius = dim * 0.046f

    // 旋转到对应角度后绘制水平指针，简化三角几何计算
    rotate(degrees = angleDeg, pivot = center) {
        // 指针主体 Path (尖端向右 X+)
        val needlePath = Path().apply {
            // 针尖
            moveTo(center.x + needleLength, center.y)
            // 上基座侧翼
            lineTo(center.x, center.y - needleBaseWidth / 2f)
            // 尾部配重锤
            lineTo(center.x - needleTailLength, center.y - needleBaseWidth * 0.35f)
            lineTo(center.x - needleTailLength, center.y + needleBaseWidth * 0.35f)
            // 下基座侧翼
            lineTo(center.x, center.y + needleBaseWidth / 2f)
            close()
        }

        // 绘制指针高光立体感 (上亮下暗)
        drawPath(
            path = needlePath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFF5252),
                    colors.needleColor,
                    Color(0xFFB71C1C)
                ),
                startY = center.y - needleBaseWidth,
                endY = center.y + needleBaseWidth
            )
        )

        // 针尖高光细线
        drawLine(
            color = Color(0xFFFFD54F),
            start = Offset(center.x + needleLength * 0.45f, center.y),
            end = Offset(center.x + needleLength, center.y),
            strokeWidth = dim * 0.005f,
            cap = StrokeCap.Round
        )
    }

    // 绘制中心轴心 Hub (同心金属圆环，盖住指针根部旋转轴)
    // 1. 底层阴影与外圈
    drawCircle(
        color = colors.hubRingColor,
        radius = hubRadius,
        center = center
    )

    // 2. 内层暗色金属核心
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF424242),
                colors.hubCenterColor
            ),
            center = center,
            radius = hubRadius * 0.75f
        ),
        radius = hubRadius * 0.75f,
        center = center
    )

    // 3. 中心发光红色原点
    drawCircle(
        color = colors.hubDotColor,
        radius = hubRadius * 0.28f,
        center = center
    )
}
