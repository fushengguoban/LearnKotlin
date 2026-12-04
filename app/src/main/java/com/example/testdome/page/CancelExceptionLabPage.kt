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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CANCEL_TAG = "CancelLab"

/**
 * 高级工程师标配：协程安全的 runCatching，绝不吞掉 CancellationException！
 */
inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: CancellationException) {
    throw ce // ⭐ 必须原样抛出取消信号！
} catch (e: Throwable) {
    Result.failure(e)
}

@Composable
fun CancelExceptionLabPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 实验 1 状态：轮询吞异常 vs 放行异常
    var loopStatus by remember { mutableStateOf("未启动") }
    var loopJob by remember { mutableStateOf<Job?>(null) }

    // 实验 2 状态：runCatching vs suspendRunCatching
    var orderStatus by remember { mutableStateOf("未启动") }
    var orderJob by remember { mutableStateOf<Job?>(null) }

    // 实验 3 状态：async 写法 A vs 写法 B 耗时对比
    var asyncStatus by remember { mutableStateOf("点击下方按钮对比毫秒耗时") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "CancellationException & async 实验室",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF222222)
        )
        Text(
            text = "打开 Logcat 过滤 CancelLab，点击按钮亲眼观察现象！",
            fontSize = 13.sp,
            color = Color(0xFF666666)
        )

        // ==================== 实验 1：while 轮询吞掉 vs 放行 ====================
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "实验 1：轮询中吞掉 CancellationException 的恐怖后果",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFB71C1C),
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = "状态：$loopStatus", fontSize = 13.sp, color = Color(0xFF333333))
                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // ❌ 反面：吞掉 CancellationException
                    Button(onClick = {
                        loopJob?.cancel()
                        loopJob = scope.launch {
                            var tick = 0
                            var crazyCount = 0
                            loopStatus = "❌ 反面轮询运行中（每2秒1次）..."
                            while (crazyCount < 20) { // 加 20 次安全刹车，防手机真卡死
                                try {
                                    delay(2000)
                                    tick++
                                    Log.d(CANCEL_TAG, "正常轮询第 $tick 次")
                                    loopStatus = "❌ 反面轮询正常跑了 $tick 次，现在点【取消】试试！"
                                } catch (e: Exception) {
                                    // 💥 惨案：把 CancellationException 吞掉了！
                                    crazyCount++
                                    Log.e(CANCEL_TAG, "💥 吞掉了取消异常！0ms 死循环暴走第 $crazyCount 次: $e")
                                }
                            }
                            loopStatus = "💥 取消后 0ms 瞬间狂转 20 次！（已人工刹车，看 Logcat 时间戳！）"
                        }
                    }) {
                        Text("启动❌吞异常")
                    }

                    // ✅ 正面：放行 CancellationException
                    Button(onClick = {
                        loopJob?.cancel()
                        loopJob = scope.launch {
                            var tick = 0
                            loopStatus = "✅ 正面轮询运行中（每2秒1次）..."
                            while (true) {
                                try {
                                    delay(2000)
                                    tick++
                                    Log.d(CANCEL_TAG, "正面轮询第 $tick 次")
                                    loopStatus = "✅ 正面轮询跑了 $tick 次，点【取消】看效果"
                                } catch (ce: CancellationException) {
                                    Log.w(CANCEL_TAG, "✅ 收到取消信号，原样抛出，立刻干净停工！")
                                    loopStatus = "✅ 已干净停止，0 次多余循环！"
                                    throw ce
                                } catch (e: Exception) {
                                    Log.e(CANCEL_TAG, "真正的业务异常：$e")
                                }
                            }
                        }
                    }) {
                        Text("启动✅放行")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        Log.w(CANCEL_TAG, "👉 用户点击了【取消协程】！")
                        loopJob?.cancel()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("取消实验 1 协程（模拟关闭页面）")
                }
            }
        }

        // ==================== 实验 2：runCatching vs suspendRunCatching ====================
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "实验 2：runCatching 吞取消导致“关页面后还乱弹报错 Toast”",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE65100),
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = "状态：$orderStatus", fontSize = 13.sp, color = Color(0xFF333333))
                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // ❌ 反面：标准库 runCatching
                    Button(onClick = {
                        orderJob?.cancel()
                        orderJob = scope.launch {
                            orderStatus = "❌ 模拟 3 秒接口请求中... 请在 3 秒内点下方【取消】！"
                            val result = runCatching {
                                delay(3000)
                                "订单成功"
                            }
                            // 💥 取消后，这里依然会被执行！
                            if (result.isFailure) {
                                val msg = "💥 乱弹 Toast：网络异常！（其实是取消被吞了）"
                                Log.e(CANCEL_TAG, msg)
                                orderStatus = msg
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            } else {
                                orderStatus = "请求成功：${result.getOrNull()}"
                            }
                        }
                    }) {
                        Text("❌ runCatching")
                    }

                    // ✅ 正面：suspendRunCatching
                    Button(onClick = {
                        orderJob?.cancel()
                        orderJob = scope.launch {
                            orderStatus = "✅ 模拟 3 秒接口请求中... 请在 3 秒内点下方【取消】！"
                            val result = suspendRunCatching {
                                delay(3000)
                                "订单成功"
                            }
                            // 如果被取消，下面一行都不会执行！
                            if (result.isFailure) {
                                Toast.makeText(context, "真正的网络异常", Toast.LENGTH_SHORT).show()
                            } else {
                                orderStatus = "请求成功：${result.getOrNull()}"
                            }
                        }
                    }) {
                        Text("✅ suspendRunCatching")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        Log.w(CANCEL_TAG, "👉 用户点击了【取消实验 2】！")
                        orderJob?.cancel()
                        if (orderStatus.startsWith("✅")) {
                            orderStatus = "✅ 已安静取消，绝不会乱弹 Toast！"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("3 秒内点我取消（模拟中途关闭页面）")
                }
            }
        }

        // ==================== 实验 3：async 写法 A vs 写法 B ====================
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "实验 3：async 串行(写法A) vs 并发(写法B) 实测耗时",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0D47A1),
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = asyncStatus, fontSize = 13.sp, color = Color(0xFF333333))
                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            asyncStatus = "写法 A 执行中..."
                            val start = System.currentTimeMillis()
                            coroutineScope {
                                val a = async { delay(1000); "A" }.await()
                                val b = async { delay(1000); "B" }.await()
                                val cost = System.currentTimeMillis() - start
                                asyncStatus = "写法 A（串行）：结果=$a$b，总耗时 = ${cost} ms"
                                Log.d(CANCEL_TAG, asyncStatus)
                            }
                        }
                    }) {
                        Text("测写法 A")
                    }

                    Button(onClick = {
                        scope.launch {
                            asyncStatus = "写法 B 执行中..."
                            val start = System.currentTimeMillis()
                            coroutineScope {
                                val deferredA = async { delay(1000); "A" }
                                val deferredB = async { delay(1000); "B" }
                                val a = deferredA.await()
                                val b = deferredB.await()
                                val cost = System.currentTimeMillis() - start
                                asyncStatus = "写法 B（并发）：结果=$a$b，总耗时 = ${cost} ms"
                                Log.d(CANCEL_TAG, asyncStatus)
                            }
                        }
                    }) {
                        Text("测写法 B")
                    }
                }
            }
        }
    }
}

//inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
//    Result.success(block())
//} catch (ce: CancellationException) {
//    throw ce // ⭐ 唯一不能吞的异常！
//} catch (e: Throwable) {
//    Result.failure(e)
//}