package com.example.testdome.page

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.testdome.smartMvi.collectStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

private const val LAB_TAG = "StateInLab"

/**
 * 模拟底层数据源（比如蓝牙传感器 / 后端 HTTP 接口）
 */
object FakeLabRepository {

    private var badHttpRequestCount = 0
    private var goodHttpRequestCount = 0

    /**
     * 模拟【持续推送型冷流】：比如蓝牙传感器每秒上报一次温度
     * 只有被 collect 时才会开始工作；被取消时会打印 onCompletion 日志
     */
    fun observeSensor(name: String): Flow<Int> = flow {
        var tick = 0
        while (true) {
            tick++
            val temp = 20 + (tick % 10)
            Log.d(LAB_TAG, "📡 [$name] 传感器工作中... 第 $tick 次上报，温度=${temp}℃")
            emit(temp)
            delay(1000)
        }
    }.onStart {
        Log.w(LAB_TAG, "▶️ [$name] 传感器【启动】了！")
    }.onCompletion {
        Log.e(LAB_TAG, "🛑 [$name] 传感器【已自动停止省电】！")
    }

    /**
     * 模拟【一次性 HTTP 接口冷流】：进页面拉一次订单详情
     */
    fun fetchOrderDetailOnce(name: String, isGoodCase: Boolean): Flow<String> = flow {
        val count = if (isGoodCase) ++goodHttpRequestCount else ++badHttpRequestCount
        Log.w(LAB_TAG, "🌐 [$name] 发起 HTTP 网络请求（累计第 $count 次调用！）")
        delay(500)
        emit("订单 #10086（接口共被调用了 $count 次）")
    }
}

/**
 * 把 4 个正反面案例全部放进同一个 ViewModel 里，方便直接对比！
 */
class StateInLabViewModel : ViewModel() {

    // =========================================================================
    // 案例 1（✅ 正面案例）：持续传感器 + WhileSubscribed(5_000) + UI 用 collectStateWithLifecycle
    // 效果：按 Home 键退后台 5 秒后，Logcat 会自动打印“传感器已停止省电”！切回 App 自动重启！
    // =========================================================================
    val goodSensorState: StateFlow<Int> = FakeLabRepository
        .observeSensor("正面-5秒感应灯")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0
        )

    // =========================================================================
    // 案例 2（❌ 反面案例 A）：持续传感器 + Eagerly（长明灯）
    // 效果：按 Home 键退后台 10 秒，Logcat 依然每秒狂刷，永远不停，白白耗电！
    // =========================================================================
    val badEagerSensorState: StateFlow<Int> = FakeLabRepository
        .observeSensor("反面A-长明灯Eagerly")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = 0
        )

    // =========================================================================
    // 案例 3（❌ 反面案例 B）：ViewModel 写了 WhileSubscribed(5_000)，
    // 但故意在 UI 里用普通的 collectAsState()（不带 WithLifecycle）！
    // 效果：退后台 10 秒依然不停！证明必须“WhileSubscribed + collectStateWithLifecycle”成对配合！
    // =========================================================================
    val badUiCollectSensorState: StateFlow<Int> = FakeLabRepository
        .observeSensor("反面B-UI忘了WithLifecycle")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0
        )

    // =========================================================================
    // 案例 4（❌ 反面案例 C vs ✅ 正面案例）：一次性 HTTP 接口千万别用 WhileSubscribed(5_000)！
    // 效果：按 Home 键退后台超过 5 秒再回来，反面案例会莫名其妙【第 2 次】调接口！
    //       而用 SharingStarted.Lazily 的正面案例永远只调【1 次】！
    // =========================================================================
    val badOrderDetail: StateFlow<String> = FakeLabRepository
        .fetchOrderDetailOnce("反面C-接口错用WhileSubscribed", isGoodCase = false)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = "加载中..."
        )

    val goodOrderDetail: StateFlow<String> = FakeLabRepository
        .fetchOrderDetailOnce("正面-接口正确用Lazily", isGoodCase = true)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Lazily,
            initialValue = "加载中..."
        )
}

@Composable
fun StateInLabPage(viewModel: StateInLabViewModel) {
    // ✅ 案例 1：配套 collectStateWithLifecycle() -> 退后台 5 秒自动停！
    val goodTemp by viewModel.goodSensorState.collectStateWithLifecycle()

    // ❌ 案例 2：Eagerly 长明灯 -> 退后台永远不停！
    val badEagerTemp by viewModel.badEagerSensorState.collectStateWithLifecycle()

    // ❌ 案例 3：UI 偷懒用了普通 collectAsState() -> 退后台不退订，所以 5 秒后也不会停！
    val badUiTemp by viewModel.badUiCollectSensorState.collectAsState()

    // ❌ 案例 4 反面 vs ✅ 正面：一次性接口对比
    val badOrder by viewModel.badOrderDetail.collectStateWithLifecycle()
    val goodOrder by viewModel.goodOrderDetail.collectStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "stateIn 正反面对比实验室",
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF222222)
        )

        Text(
            text = "操作方法：打开 Logcat 过滤 StateInLab → 按 Home 键退后台等 7 秒 → 再切回 App 观察日志和界面！",
            fontSize = 13.sp,
            color = Color(0xFF555555)
        )

        LabCard(
            title = "✅ 正面案例 1：WhileSubscribed(5000) + Lifecycle",
            content = "当前温度：${goodTemp}℃\n现象：退后台 5 秒后自动停止省电；切回 App 瞬间先显示旧温度，再自动重启上报！",
            bgColor = Color(0xFFE8F5E9),
            titleColor = Color(0xFF1B5E20)
        )

        LabCard(
            title = "❌ 反面案例 A：用了 Eagerly（长明灯）",
            content = "当前温度：${badEagerTemp}℃\n现象：退后台 10 秒依然每秒狂刷日志，永远不停，白白耗电！",
            bgColor = Color(0xFFFFEBEE),
            titleColor = Color(0xFFB71C1C)
        )

        LabCard(
            title = "❌ 反面案例 B：UI 偷懒用了普通 collectAsState()",
            content = "当前温度：${badUiTemp}℃\n现象：虽然 ViewModel 写了 WhileSubscribed(5000)，但 UI 退后台不退订，依然白白耗电！",
            bgColor = Color(0xFFFFF3E0),
            titleColor = Color(0xFFE65100)
        )

        LabCard(
            title = "❌ 反面案例 C：一次性接口错用 WhileSubscribed(5000)",
            content = "$badOrder\n现象：退后台超过 5 秒再切回来，调用次数变成 2 次、3 次（重复请求服务器事故！）",
            bgColor = Color(0xFFFFEBEE),
            titleColor = Color(0xFFB71C1C)
        )

        LabCard(
            title = "✅ 正面案例 2：一次性接口正确用 Lazily",
            content = "$goodOrder\n现象：退后台再久切回来，调用次数永远保持 1 次，直接复用内存缓存！",
            bgColor = Color(0xFFE3F2FD),
            titleColor = Color(0xFF0D47A1)
        )
    }
}

@Composable
private fun LabCard(
    title: String,
    content: String,
    bgColor: Color,
    titleColor: Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(text = title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = titleColor)
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = content, fontSize = 13.sp, color = Color(0xFF333333))
        }
    }
}
