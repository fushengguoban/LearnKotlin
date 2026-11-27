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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.testdome.event.FlowEventBus
import kotlinx.coroutines.launch

/**
 * @author wanglei
 * @date 2026/11/27 10:24
 * @Description：B 页面（跨页面事件总线练习目标页）
 */
@Composable
fun SecondPage(
    onBack: () -> Unit = {}
) {
    var receivedText by remember { mutableStateOf("等待接收来自 A 页面的消息...") }
    val lifecycleOwner = LocalLifecycleOwner.current

    // TODO 练习 4：在这里监听来自 A 页面的普通事件 / 粘性事件，并更新 receivedText
    // 提示：接收完粘性事件后，思考一下如果不调用 removeSticky()，
    // 返回 A 页面再点击“直接跳转到 B 页面”会发生什么？
    LaunchedEffect(lifecycleOwner) {
        launch {
            FlowEventBus.observe<EventBusAData>().collect { event ->
                Log.e("aaaa", "普通事件：${event.type}")
                receivedText = event.context.toString()
            }
        }
        launch {
            FlowEventBus.observe<EventBusAData>(isSticky = true).collect { event ->
                Log.e("aaaa", "粘性事件：${event.type}")
                receivedText = event.context.toString()
            }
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
            text = "B 页面（SecondPage）",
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
            colors = CardDefaults.cardColors(containerColor = Color(0xFF453423))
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
                // TODO 练习 5：在这里发送事件给栈底的 A 页面
                 FlowEventBus.tryPost(EventBusBData("1","wsih"))
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("发送消息给 A 页面")
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = {
                // TODO 练习 6：在这里手动销毁粘性事件缓存，验证再次进入 B 页面是否还会收到旧消息
                 FlowEventBus.removeSticky<EventBusAData>()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("清除粘性事件缓存")
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("返回 A 页面")
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SecondPagePreview() {
    SecondPage()
}