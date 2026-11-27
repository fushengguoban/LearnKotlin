package com.example.testdome

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * @author wanglei
 * @date 2024/9/6 11:18
 * @Description：
 */


fun getWellnessTasks() = List(30) { i ->
    WellnessTask(i, "Task # $i")
}

@Composable
fun WellnessTaskList(
    modifier: Modifier = Modifier,
    list: List<WellnessTask>,
    onCloseTask: (WellnessTask) -> Unit
) {
    LazyColumn(modifier = modifier) {
        items(items = list, key = { task ->
            task.id
        }) { task ->
            WellnessTaskItem(taskName = task.label, onClose = {
                onCloseTask(task)
            })
        }
    }
}