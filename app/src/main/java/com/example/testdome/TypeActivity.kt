package com.example.testdome

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.testdome.page.HomePage
import com.example.testdome.ui.theme.TestDomeTheme

/**
 * @author wanglei
 * @date 2024/9/6 10:10
 * @Description：
 *
 * Compose 需要知道要跟踪的状态，以便在收到更新时安排重组
 * Compose 采用特殊的状态跟踪系统 可以读取特定状态的任何可组合函数安排重组，这让compose 能欧实现精细控制，并且仅
 * 重组需要更改的可组合函数，而不是重组整个界面，
 *
 * 使用 compose 的 state 和 MutableState 类型让Compose 能够观察到状态。
 *
 * remember 可组合内嵌函数， remember 会将对象存储在组合中，而如果在重组期间未再次调用remember 的来源位置，则会
 * 忘记对象
 *
 * 可组合函数使用范围，应有较小的使用范围，并可重复使用，因此需要单独拎出来，
 *
 * 不保存任何状态的可组合函数称为无状态可组合函数，如需创建无状态可组合函数，一种简单的方法是使用状态提升。
 * Compose 中的状态提升是一种将状态移至可组合函数的调用方以使可组合函数无状态的模式。
 * compose中的常规状态提升模式是将状态变量替换为两个参数：
 * value T  要显示的当前值
 * onValueChange:(T) ->Unit 请求更改值的事件，包含一个新值 T
 * 状态下降，事件上升的这种模式称为单向数据流（UDF） 而状态提升就是我们在Compose 中实现此架构的方式。
 * https://developer.android.com/develop/ui/compose/architecture?hl=zh-cn#udf-compose 架构文档
 *
 * 以这种方式提升的状态具有一些重要的属性
 * 单一可信来源：通过移动状态，而不是复制状态，我们可确保只有一个可信来源，
 * 可共享：可与多个可组合函数共享提升的状态
 * 可拦截：无状态可组合函数的调用方可以在更改状态之前决定忽略或修改事件。
 * 分离：无状态可组合函数的状态可以存储在任何位置，如viewModel中
 * 无状态：指不具有任何状态的可组合函数，这意味着不会存储，定义或修改新状态
 * 有状态：一种具有随时间变化的状态的可组合函数。
 *
 * 提升状态时，有三条规则可帮助您弄清楚状态应去向何处：
 * 1.状态应至少提升到使用该状态（读取）的所有可组合函数的最低共同父项
 * 2.状态应至少提升到它可以发生变化（写入）的最高级别
 * 3.如果两种状态发生变化以响应相同的事件 ，它们应提升到同一级别。
 *
 * rememberSaveable 它采用保存的实例状态机制，可确保在重新创建 activity 或进程之后，状态会继续保存
 *
 *
 */
class TypeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TestDomeTheme {
                // A surface container using the 'background' color from the theme
                Surface(
                    modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background
                ) {
//                    WellnessScreen()
                    HomePage()
                }

            }
        }
    }
}

@SuppressLint("UnrememberedMutableState")
@Composable
fun WaterCounter(modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(16.dp)) {
        var count by rememberSaveable { mutableStateOf(0) }
        if (count > 0) {
            var showTask by remember { mutableStateOf(true) }
//            if (showTask) {
//                WellnessTaskItem(
//                    taskName = "Have you taken your 15 minute walk today?",
//                )
//            }
            Text(
                text = "You've had ${count} glasses.", modifier = modifier.padding(16.dp)
            )
        }

        Button(
            onClick = { count++ },
            modifier = Modifier.padding(top = 8.dp),
            enabled = count < 10
        ) {
            Text(text = "Add one")

        }
    }
}


@Composable
fun StatelessCounter(count: Int, onIncrement: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(16.dp)) {
        if (count > 0) {
            Text("You've had $count glasses.")
        }
        Button(onClick = onIncrement, Modifier.padding(top = 8.dp), enabled = count < 10) {
            Text(text = "Add one")
        }
    }
}

@Composable
fun StatefulCounter(modifier: Modifier = Modifier) {
    var count by rememberSaveable { mutableStateOf(0) }
    StatelessCounter(count = count, onIncrement = { count++ }, modifier)
}


@Composable
fun WellnessScreen(modifier: Modifier = Modifier) {
//    WaterCounter(modifier)
    Column(modifier) {
        StatefulCounter()
        val list = remember {
            getWellnessTasks().toMutableStateList()
        }
        WellnessTaskList(list = list,onCloseTask ={task->
            list.remove(task)
        })
    }
}

@Composable
fun WellnessTaskItem(
    taskName: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = taskName, modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp)
        )
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, contentDescription = null)
        }
    }
}

@Composable
fun WellnessTaskItem(taskName: String,onClose: () -> Unit, modifier: Modifier = Modifier) {
    var checkedState by rememberSaveable { mutableStateOf(false) }
    WellnessTaskItem(
        taskName = taskName,
        checked = checkedState,
        onCheckedChange = { newValue -> checkedState = newValue },
        onClose = onClose )
}