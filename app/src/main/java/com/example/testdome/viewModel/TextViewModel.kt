package com.example.testdome.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * @author wanglei
 * @date 2026/11/30 15:32
 * @Description：
 */
class TextViewModel : ViewModel() {
    private val _items = MutableStateFlow(mutableListOf("苹果"))
    val items = _items.asStateFlow()

    fun addBanana() {
//        val list = _items.value
//        list.add("香蕉")
//        _items.value = list
        _items.update { (it + "香蕉").toMutableList() }


        viewModelScope.launch {
            runCatching { }
        }

        viewModelScope.launch {
            Log.e("aaaa", "当前线程名称：${Thread.currentThread().name}")
            val text = withContext(Dispatchers.IO) {
                //假设IO耗时
                delay(1000)
                "你好"
            }

            Log.e("aaaa", "Text的内容：$text")

        }
    }

    init {
        viewModelScope.launch {
//            flow {
//                emit(1)
//                emit(20)
//            }.map {
//                it * 10
//            }.collect {
//                println("这是:" + it)
//            }
//            flow {
//                for (i in 1..3) {
//                    delay(100)
//                    emit(i)
//                }
//            }.buffer().collect { i ->
//                delay(300)
//                Log.e("aaaa", "这是什么:$i")
//            }
            flow {
                launch { emit(1) }
                launch { emit(2) }
            }.collect {
                Log.e("aaaa", "这是什么:$it")
            }
        }
    }
}