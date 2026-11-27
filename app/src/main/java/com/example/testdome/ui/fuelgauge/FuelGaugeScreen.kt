package com.example.testdome.ui.fuelgauge

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 完整油表功能页面
 *
 * 实现了以下三个核心要点：
 * 1. 生命周期感知：
 *    - 使用 DisposableEffect 注册 LifecycleEventObserver；
 *    - 当 Activity 进入 ON_PAUSE/ON_STOP 后台时，立即暂停行车耗油模拟协程，节约能耗与 CPU；
 *    - 当返回前台 ON_RESUME 时，自动恢复状态；离开组合时彻底注销监听；
 * 2. 大屏/小屏适配：
 *    - 无论在高分辨率平板、车载中控屏还是低分辨率手机上，控件与表盘通过百分比/权重自适应；
 * 3. 横竖屏切换：
 *    - 竖屏 (Portrait)：垂直流式布局，顶部标题，中间油表，底部控制面板；
 *    - 横屏 (Landscape)：水平响应式双栏布局 (Row)，左侧油表占据高度保持正方形，右侧控制面板垂直滚动；
 *    - 使用 rememberFuelGaugeState (内部采用 rememberSaveable) 确保横竖屏切换时状态不丢失。
 */
@Composable
fun FuelGaugeScreen(
    modifier: Modifier = Modifier
) {
    // 1. 使用 rememberFuelGaugeState (基于 rememberSaveable)，在横竖屏重建时完整恢复状态
    val gaugeState = rememberFuelGaugeState(initialLevel = 0.72f)

    // 2. 生命周期监测：获取当前 LifecycleOwner
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentLifecycleEvent by remember { mutableStateOf(Lifecycle.Event.ON_CREATE) }
    var isAppInForeground by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            currentLifecycleEvent = event
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isAppInForeground = true
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    // 进入后台，暂停耗电模拟或网络传感器
                    isAppInForeground = false
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            // 离开页面时注销观察者，防止内存泄漏
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 3. 模拟行驶耗油协程：生命周期安全驱动 (仅在应用处于前台且开启模拟时运行)
    val currentIsSimulating by rememberUpdatedState(gaugeState.isSimulatingDriving)
    val currentInForeground by rememberUpdatedState(isAppInForeground)

    LaunchedEffect(currentIsSimulating, currentInForeground) {
        if (currentIsSimulating && currentInForeground) {
            while (true) {
                delay(500) // 每 300ms 模拟消耗一点燃油
                if (gaugeState.fuelLevel > 0f) {
                    gaugeState.consumeFuel(0.005f)
                } else {
                    gaugeState.isSimulatingDriving = false
                    break
                }
            }
        }
    }

    // 4. 读取屏幕方向，响应式布局适配
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color(0xFF0F1218)
    ) {
        if (isLandscape) {
            // 【横屏布局】：左右双栏
            LandscapeFuelLayout(
                gaugeState = gaugeState,
                lifecycleEvent = currentLifecycleEvent,
                isForeground = isAppInForeground
            )
        } else {
            // 【竖屏布局】：上下分层
            PortraitFuelLayout(
                gaugeState = gaugeState,
                lifecycleEvent = currentLifecycleEvent,
                isForeground = isAppInForeground
            )
        }
    }
}

/**
 * 竖屏模式布局 (Portrait)
 */
@Composable
private fun PortraitFuelLayout(
    gaugeState: FuelGaugeState,
    lifecycleEvent: Lifecycle.Event,
    isForeground: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 顶部标题与生命周期状态徽章
        HeaderSection(lifecycleEvent = lifecycleEvent, isForeground = isForeground)

        Spacer(modifier = Modifier.height(16.dp))

        // 油表主体 (竖屏限制最大宽度，在大屏或平板上居中不变形)
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            FuelGaugeView(
                fuelLevel = gaugeState.fuelLevel,
                tankCapacityLiters = gaugeState.tankCapacityLiters,
                lowFuelThreshold = gaugeState.lowFuelThreshold,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 行车与续航信息卡片
        FuelStatsCard(gaugeState = gaugeState)

        Spacer(modifier = Modifier.height(16.dp))

        // 控制面板 (油量滑块、快速档位、模拟开关)
        FuelControlPanel(gaugeState = gaugeState)
    }
}

/**
 * 横屏模式布局 (Landscape)
 * 适配车载中控大屏、横屏车载支架，左右分栏，避免垂直高度受限截断
 */
@Composable
private fun LandscapeFuelLayout(
    gaugeState: FuelGaugeState,
    lifecycleEvent: Lifecycle.Event,
    isForeground: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左栏：油表仪表盘占据全高，按正方形自适应
        Box(
            modifier = Modifier
                .weight(1.1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            FuelGaugeView(
                fuelLevel = gaugeState.fuelLevel,
                tankCapacityLiters = gaugeState.tankCapacityLiters,
                lowFuelThreshold = gaugeState.lowFuelThreshold,
                modifier = Modifier.fillMaxHeight(0.95f)
            )
        }

        // 右栏：信息卡片与控制面板 (支持上下滚动防溢出)
        Column(
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HeaderSection(lifecycleEvent = lifecycleEvent, isForeground = isForeground)
            FuelStatsCard(gaugeState = gaugeState)
            FuelControlPanel(gaugeState = gaugeState)
        }
    }
}

/**
 * 顶部标题与生命周期状态提示
 */
@Composable
private fun HeaderSection(
    lifecycleEvent: Lifecycle.Event,
    isForeground: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = "智能座舱 · 燃油监测仪表",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 生命周期状态小圆点
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isForeground) Color(0xFF00E676) else Color(0xFFFF9100))
            )
            Text(
                text = "生命周期: $lifecycleEvent (${if (isForeground) "前台活跃中" else "后台休眠节能"})",
                fontSize = 12.sp,
                color = Color(0xFFB0BEC5)
            )
        }
    }
}

/**
 * 仪表数据统计卡片
 */
@Composable
private fun FuelStatsCard(
    gaugeState: FuelGaugeState
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1F2C))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatItem(
                label = "当前油量",
                value = "${(gaugeState.fuelLevel * 100).roundToInt()}%",
                unit = if (gaugeState.isLowFuel) "⚠ 偏低" else "正常",
                highlightColor = if (gaugeState.isLowFuel) Color(0xFFFF3D00) else Color(0xFF00E5FF)
            )

            StatItem(
                label = "剩余容积",
                value = String.format("%.1f", gaugeState.remainingLiters),
                unit = "L / ${gaugeState.tankCapacityLiters.toInt()}L"
            )

            StatItem(
                label = "预估续航",
                value = "${gaugeState.remainingRangeKm}",
                unit = "km",
                highlightColor = if (gaugeState.isLowFuel) Color(0xFFFF3D00) else Color(0xFF00E676)
            )
        }
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    unit: String,
    highlightColor: Color = Color.White
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, fontSize = 12.sp, color = Color(0xFF90A4AE))
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = highlightColor
        )
        Text(text = unit, fontSize = 11.sp, color = Color(0xFF78909C))
    }
}

/**
 * 控制交互面板
 */
@Composable
private fun FuelControlPanel(
    gaugeState: FuelGaugeState
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF161B26))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 滑块调节油量
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "手动调节油量",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                    Text(
                        text = "${(gaugeState.fuelLevel * 100).roundToInt()}%",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (gaugeState.isLowFuel) Color(0xFFFF3D00) else Color(0xFF00E5FF)
                    )
                }

                Slider(
                    value = gaugeState.fuelLevel,
                    onValueChange = { gaugeState.updateLevel(it) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = if (gaugeState.isLowFuel) Color(0xFFFF3D00) else Color(0xFF00E5FF),
                        activeTrackColor = if (gaugeState.isLowFuel) Color(0xFFFF3D00) else Color(0xFF00E5FF),
                        inactiveTrackColor = Color(0xFF2C3446)
                    )
                )
            }

            // 2. 快捷按钮档位
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { gaugeState.updateLevel(0.08f) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFFFF3D00)
                    )
                ) {
                    Text("低油预警 (8%)", fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = { gaugeState.updateLevel(0.50f) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    )
                ) {
                    Text("半箱 (50%)", fontSize = 11.sp)
                }

                Button(
                    onClick = { gaugeState.fillTank() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00C853)
                    )
                ) {
                    Text("加满 (100%)", fontSize = 11.sp)
                }
            }

            // 3. 模拟行驶耗油开关 (测试后台生命周期自动暂停)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "模拟车辆行驶耗油",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                    Text(
                        text = "切至后台/锁屏时自动暂停协程以节能",
                        fontSize = 11.sp,
                        color = Color(0xFF78909C)
                    )
                }

                Switch(
                    checked = gaugeState.isSimulatingDriving,
                    onCheckedChange = { gaugeState.isSimulatingDriving = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF00E5FF)
                    )
                )
            }
        }
    }
}

// ========================== 预览支持 ==========================

/**
 * 竖屏模式预览 (手机 Portrait)
 */
@Preview(name = "竖屏手机预览", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
fun FuelGaugeScreenPortraitPreview() {
    MaterialTheme {
        FuelGaugeScreen()
    }
}

/**
 * 横屏模式预览 (车载车机/横屏 Landscape)
 */
@Preview(name = "横屏车机预览", widthDp = 800, heightDp = 390, showBackground = true)
@Composable
fun FuelGaugeScreenLandscapePreview() {
    MaterialTheme {
        FuelGaugeScreen()
    }
}

/**
 * 单独 View 纯净预览 (小尺寸)
 */
@Preview(name = "单独仪表盘小屏预览", widthDp = 220, heightDp = 220, showBackground = true)
@Composable
fun FuelGaugeViewSmallPreview() {
    MaterialTheme {
        FuelGaugeView(fuelLevel = 0.65f)
    }
}
