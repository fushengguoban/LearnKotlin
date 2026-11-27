package com.example.testdome.smartMvi

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider

/**
 * 重业务页完整交互演示界面（配套 [AlcoholViewModel]）
 *
 * 包含底部“硬件信号模拟台”，无需接真实串口即可测试：
 * - 15 秒自动倒计时与嗅探暂停；
 * - 吹气进度条动画与吹气中断恢复；
 * - 正常合格自动跳转 vs 醉酒超标弹出管理员核验窗（测试密码：8888）。
 */
@Composable
fun AlcoholCheckRoute() {
    val context = LocalContext.current
    val viewModel = remember(context) {
        ViewModelProvider(context as ComponentActivity)[AlcoholViewModel::class.java]
    }

    // 页面进入开启硬件会话，离开自动释放全部协程与硬件
    DisposableEffect(viewModel) {
        viewModel.startSession()
        onDispose { viewModel.stopSession() }
    }

    val uiState by viewModel.uiState.collectStateWithLifecycle()

    // 顶层唯一一处消费导航事件
    CollectUiEvent(viewModel.uiEvent) { event ->
        if (event is UiEvent.Navigate) {
            val tip = when (event.route) {
                AlcoholViewModel.ROUTE_SIGN_SUCCESS -> "签到成功（酒精值: ${event.param}），准备跳下一页"
                AlcoholViewModel.ROUTE_HOME -> "触发返回首页路由"
                else -> "跳转: ${event.route}"
            }
            Toast.makeText(context, tip, Toast.LENGTH_SHORT).show()
        }
    }

    AlcoholCheckScreen(
        state = uiState,
        onBackClick = viewModel::backHome,
        onSubmitAdminCode = viewModel::submitAdminCode,
        onMockPass = viewModel::mockNormalPassBlow,
        onMockDrunk = viewModel::mockDrunkFailBlow,
        onMockInterrupt = viewModel::mockInterruptBlow,
        onReset = viewModel::resetSession
    )
}

@Composable
fun AlcoholCheckScreen(
    state: AlcoholUiState,
    onBackClick: () -> Unit,
    onSubmitAdminCode: (String) -> Unit,
    onMockPass: () -> Unit,
    onMockDrunk: () -> Unit,
    onMockInterrupt: () -> Unit,
    onReset: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0E141F)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. 顶部栏（展示步骤文本 + 自动派生的倒计时状态）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onBackClick) {
                    Text("返回首页", color = Color.White)
                }
                Text(
                    text = state.workflowStepText,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (state.isCountdownPaused) "⏸ ${state.countdownSeconds}s" else "⏱ ${state.countdownSeconds}s",
                    color = if (state.isCountdownPaused) Color(0xFFFFB300) else Color(0xFF00E5FF),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // 2. 中间核心阶段展示卡片（when 穷尽匹配 AlcoholStage）
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (val stage = state.stage) {
                        is AlcoholStage.WaitingForBlow -> {
                            Text(
                                text = if (stage.gasDetected) "已感应到吹气气流" else "等待酒精吹气检测",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (stage.gasDetected) Color(0xFF00E5FF) else Color.White
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(text = stage.tip, fontSize = 14.sp, color = Color(0xFF94A3B8))
                        }

                        is AlcoholStage.Blowing -> {
                            Text(
                                text = "正在采样分析中... ${(stage.progress * 100).toInt()}%",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF00E5FF)
                            )
                            Spacer(Modifier.height(16.dp))
                            LinearProgressIndicator(
                                progress = { stage.progress },
                                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                                color = Color(0xFF00E5FF)
                            )
                        }

                        is AlcoholStage.Passed -> {
                            Text("检测合格 ✓", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E676))
                            Spacer(Modifier.height(8.dp))
                            Text("${stage.displayValue} mg/100ml", fontSize = 28.sp, color = Color.White)
                            Spacer(Modifier.height(6.dp))
                            Text("1.5 秒后自动跳转签到成功页...", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        }

                        is AlcoholStage.FailedNeedAdmin -> {
                            var adminCode by remember { mutableStateOf("") }
                            Text("⚠ 饮酒超标拦截", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF5252))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${stage.displayValue} mg/100ml (${stage.level})",
                                fontSize = 20.sp,
                                color = Color(0xFFFFB300)
                            )
                            Spacer(Modifier.height(14.dp))
                            OutlinedTextField(
                                value = adminCode,
                                onValueChange = { adminCode = it },
                                label = { Text("输入管理员放行码 (8888)", color = Color(0xFF94A3B8)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (stage.verifyError != null) {
                                Spacer(Modifier.height(6.dp))
                                Text(stage.verifyError, color = Color(0xFFFF5252), fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { onSubmitAdminCode(adminCode) },
                                enabled = !stage.isVerifying,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252))
                            ) {
                                Text(if (stage.isVerifying) "正在核验..." else "提交管理员核验")
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // 派生步骤条（由 state.stepBarIndex 自动控制，无需手动同步）
                    StepIndicatorBar(activeIndex = state.stepBarIndex)
                }
            }

            // 3. 底部硬件模拟控制台（方便你在手机或模拟器上直接点按体验状态机流转）
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF131B28))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("硬件串口信号模拟台（测试状态机用）", fontSize = 12.sp, color = Color(0xFF94A3B8))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onMockPass, modifier = Modifier.weight(1f)) {
                            Text("模拟合格", fontSize = 12.sp)
                        }
                        Button(
                            onClick = onMockDrunk,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252))
                        ) {
                            Text("模拟超标", fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onMockInterrupt, modifier = Modifier.weight(1f)) {
                            Text("模拟吹气中断", fontSize = 12.sp, color = Color.White)
                        }
                        OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                            Text("重置流程", fontSize = 12.sp, color = Color(0xFF00E5FF))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepIndicatorBar(activeIndex: Int) {
    val steps = listOf("1. 等待吹气", "2. 吹气采样", "3. 检测结果")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        steps.forEachIndexed { idx, label ->
            val reached = idx <= activeIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (reached) Color(0xFF004D61) else Color(0xFF233044))
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = if (idx == activeIndex) FontWeight.Bold else FontWeight.Normal,
                    color = if (reached) Color(0xFF00E5FF) else Color(0xFF64748B)
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 780)
@Composable
private fun AlcoholCheckScreenPreview() {
    MaterialTheme {
        AlcoholCheckScreen(
            state = AlcoholUiState(
                stage = AlcoholStage.FailedNeedAdmin("96.50", AlcoholResultLevel.DRUNK_DANGER)
            ),
            onBackClick = {},
            onSubmitAdminCode = {},
            onMockPass = {},
            onMockDrunk = {},
            onMockInterrupt = {},
            onReset = {}
        )
    }
}
