package com.example.testdome.page

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.testdome.event.FlowEventBus
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "FlowPractice"

// 全局广播事件（用于体验 SharedFlow 1 对多广播）
data class PracticeLoginEvent(val userName: String)

/**
 * 三剑客（StateFlow / Channel / SharedFlow）综合体验 ViewModel
 */
class FlowPracticeViewModel : ViewModel() {

    // ==================== 1. StateFlow（电子屏：有初始值、自动去重） ====================
    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count.asStateFlow()

    private val _loginStatus = MutableStateFlow("未登录")
    val loginStatus: StateFlow<String> = _loginStatus.asStateFlow()

    // ==================== 2. Channel（快递柜：不丢消息、不去重、阅后即焚） ====================
    private val _toastChannel = Channel<String>(Channel.BUFFERED)
    val toastEvent: Flow<String> = _toastChannel.receiveAsFlow()

    /** StateFlow +1（值改变 -> 会触发收集与 UI 刷新） */
    fun addCount() {
        _count.update { it + 1 }
    }

    /** StateFlow 赋值相同的值（值未变 -> 自动去重，Logcat 不会打印） */
    fun setSameCount() {
        val current = _count.value
        Log.d(TAG, "[StateFlow] 准备再次赋相同的值：$current")
        _count.value = current
    }

    /** Channel 连续发送相同提示（不会去重，每次都会弹 Toast） */
    fun sendSameToast() {
        viewModelScope.launch {
            Log.d(TAG, "[Channel] 发送相同文案 Toast")
            _toastChannel.send("密码错误（点几次弹几次）")
        }
    }

    /** 综合演示：StateFlow 改状态 + Channel 弹提示 + SharedFlow 全局 1 对多广播 */
    fun login(password: String) {
        viewModelScope.launch {
            if (password.isBlank()) {
                _toastChannel.send("请输入密码！")
                return@launch
            }

            _loginStatus.value = "正在登录..."
            delay(800)
            _loginStatus.value = "登录成功：张三"

            // 1 对 1 一次性提示（快递柜）
            _toastChannel.send("欢迎回来，张三！")

            // 1 对多全局广播（大喇叭）
            Log.d(TAG, "[SharedFlow] 广播登录成功事件给所有监听组件")
            FlowEventBus.tryPost(PracticeLoginEvent(userName = "张三"))
        }
    }


    val initialValue = 0
    val stateFlow = MutableStateFlow(initialValue)

    fun start(){
        viewModelScope.launch {
            stateFlow
        }
    }
}

/**
 * 三剑客体验页面（直接运行即可点击各个按钮观察界面变化与 Logcat 日志）
 */
@Composable
fun FlowPracticePage(
    viewModel: FlowPracticeViewModel = remember { FlowPracticeViewModel() }
) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }

    // ① 收集 StateFlow：值一变，界面自动刷新
    val count by viewModel.count.collectAsState()
    val loginStatus by viewModel.loginStatus.collectAsState()

    // 观察 StateFlow 去重效果：只有 count 真正改变时才会打印日志
    LaunchedEffect(viewModel) {
        viewModel.count.collect { value ->
            Log.d(TAG, "[StateFlow] 收到新值：$value")
        }
    }

    // ② 收集 Channel：收到一条弹一次 Toast，弹完自动出队销毁
    LaunchedEffect(viewModel) {
        viewModel.toastEvent.collect { msg ->
            Log.d(TAG, "[Channel] 消费 Toast：$msg")
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "三剑客体验实验室",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF222222)
        )

        // -------------------- 区块 1：StateFlow --------------------
        SectionCard(title = "1. StateFlow（电子屏：状态 + 自动去重）", bgColor = Color(0xFF1F3A5F)) {
            Text(text = "当前计数：$count", color = Color.White, fontSize = 18.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.addCount() }) {
                    Text("计数 +1")
                }
                OutlinedButton(onClick = { viewModel.setSameCount() }) {
                    Text("重复赋相同值", color = Color.White)
                }
            }
            Text(
                text = "提示：点“重复赋相同值”看 Logcat(FlowPractice)，你会发现不会触发新收集！",
                color = Color(0xFFCCCCCC),
                fontSize = 12.sp
            )
        }

        // -------------------- 区块 2：Channel --------------------
        SectionCard(title = "2. Channel（快递柜：不去重 + 阅后即焚）", bgColor = Color(0xFF453423)) {
            Text(text = "登录状态：$loginStatus", color = Color.White, fontSize = 16.sp)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = { Text("随便输入点密码（留空可测校验 Toast）") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(6.dp))
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.login(password) }) {
                    Text("模拟登录")
                }
                OutlinedButton(onClick = { viewModel.sendSameToast() }) {
                    Text("连发相同 Toast", color = Color.White)
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        // -------------------- 区块 3：SharedFlow 1 对多广播 --------------------
        Text(
            text = "3. SharedFlow（大喇叭：下面两个独立组件会同时收到登录广播）",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF333333)
        )

        MockHomeBanner()
        MockProfileBadge()
    }
}

/** 模拟独立组件 A：首页顶部欢迎栏（不传任何参数，靠 SharedFlow 收广播） */
@Composable
private fun MockHomeBanner() {
    var user by remember { mutableStateOf("游客") }

    LaunchedEffect(Unit) {
        FlowEventBus.observe<PracticeLoginEvent>().collect { event ->
            Log.d(TAG, "[SharedFlow] 首页组件收到广播：${event.userName}")
            user = event.userName
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9))
    ) {
        Text(
            text = "独立组件 A（首页）：欢迎你，$user",
            modifier = Modifier.padding(14.dp),
            color = Color(0xFF1B5E20)
        )
    }
}

/** 模拟独立组件 B：个人中心徽章（不传任何参数，靠 SharedFlow 收广播） */
@Composable
private fun MockProfileBadge() {
    var status by remember { mutableStateOf("未同步登录态") }

    LaunchedEffect(Unit) {
        FlowEventBus.observe<PracticeLoginEvent>().collect { event ->
            Log.d(TAG, "[SharedFlow] 个人中心组件收到广播：${event.userName}")
            status = "已同步用户：${event.userName}"
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD))
    ) {
        Text(
            text = "独立组件 B（个人中心）：$status",
            modifier = Modifier.padding(14.dp),
            color = Color(0xFF0D47A1)
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    bgColor: Color,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Preview(showBackground = true)
@Composable
fun FlowPracticePagePreview() {
    FlowPracticePage()
}
