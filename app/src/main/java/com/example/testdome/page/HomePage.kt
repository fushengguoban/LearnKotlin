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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.testdome.event.FlowEventBus

/**
 * @author wanglei
 * @date 2026/10/12 13:31
 * @Description：A 页面（跨页面事件总线练习入口）
 */

data class EventBusAData(val type: String, val context: Any)

data class EventBusBData(val type: String, val context: Any)

@Composable
fun HomePage(
    onNavigateToSecond: () -> Unit = {}
) {
    var receivedText by remember { mutableStateOf("等待接收来自 B 页面的消息...") }
    val lifecycleOwner = LocalLifecycleOwner.current

    // TODO 练习 1：在这里监听来自 B 页面发回的事件，并更新 receivedText
    // 提示：可以分别对比 Lifecycle.State.STARTED 和 Lifecycle.State.CREATED 时，
    // A 页面在后台（栈底）能否收到 B 页面发出的普通事件！
    LaunchedEffect(lifecycleOwner) {
//        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
//            FlowEventBus.observe<EventBusBData>().collect { event ->
//                Log.e("aaaa", "接收数据${event.type}")
//                receivedText = event.context as String
//            }
//        }

        FlowEventBus.observe<EventBusBData>().collect { event ->
            Log.e("aaaa", "接收数据${event.type}")
            receivedText = event.context as String
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "A 页面（HomePage）",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF222222)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1F3A5F))
        ) {
            Text(
                text = receivedText,
                color = Color.White,
                modifier = Modifier.padding(16.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                // TODO 练习 2：先发送【普通事件】，再跳转到 B 页面，观察 B 页面能不能收到？
                FlowEventBus.tryPost(EventBusAData(type = "1", context = "我是从A来的数据"))
                onNavigateToSecond()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("发【普通事件】并跳转到 B 页面")
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = {
                // TODO 练习 3：先发送【粘性事件】，再跳转到 B 页面，观察 B 页面能不能收到？
                FlowEventBus.tryPostSticky(
                    EventBusAData(
                        type = "2",
                        context = "我是从A来的数据--粘性"
                    )
                )
                onNavigateToSecond()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("发【粘性事件】并跳转到 B 页面")
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onNavigateToSecond,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("直接跳转到 B 页面（不发事件）")
        }
    }
}

@Preview(showBackground = true)
@Composable
fun HomePagePreview() {
    HomePage()
}


@Composable
fun CustomFlowLayout(
    modifier: Modifier = Modifier,
    horizontalGap: Dp = 8.dp,
    verticalGap: Dp = 8.dp,
    content: @Composable () -> Unit
) {
    val measurePolicy = MeasurePolicy { measurables, constraints ->
        val horizontalGapPx = horizontalGap.roundToPx()
        val verticalGapPx = verticalGap.roundToPx()
        layout(constraints.minWidth, constraints.minHeight) {
        }
    }
}