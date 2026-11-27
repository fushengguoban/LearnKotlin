package com.example.testdome.event

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * @author wanglei
 * @date 2026/11/27 9:40
 * @Description：
 */
object FlowEventBus {
    //普通事件流表（replay = 0 非粘性，发完即毁，绝不倒灌）
    private val normalFlows = ConcurrentHashMap<Class<*>, MutableSharedFlow<Any>>()

    //粘性事件流表(replay = 1 保留最新1条，后注册的也能收到)
    private val stickyFlows = ConcurrentHashMap<Class<*>, MutableSharedFlow<Any>>()

    private fun getFlow(eventType: Class<*>, isSticky: Boolean): MutableSharedFlow<Any> {
        val map = if (isSticky) stickyFlows else normalFlows
        return map.getOrPut(eventType) {
            MutableSharedFlow(
                replay = if (isSticky) 1 else 0,
                extraBufferCapacity = 64,
                onBufferOverflow = BufferOverflow.DROP_OLDEST
            )
        }
    }

    /**
     * 发送普通事件
     */
    suspend fun post(event: Any) {
        getFlow(event::class.java, isSticky = false).emit(event)
    }


    //发送普通事件 （非协程环境调用，如普通点击事件回调 ）
    fun tryPost(event: Any): Boolean {
        return getFlow(event::class.java, isSticky = false).tryEmit(event)
    }


    // 发送粘性事件
    suspend fun postSticky(event: Any) {
        getFlow(event::class.java, isSticky = true).emit(event)
    }


    fun tryPostSticky(event: Any): Boolean {
        return getFlow(event::class.java, isSticky = true).tryEmit(event)
    }

    //获取指定事件类型的只读 Flow
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> observe(eventType: Class<T>, isSticky: Boolean = false): Flow<T> {
        return getFlow(eventType, isSticky).asSharedFlow() as Flow<T>
    }

    inline fun <reified T : Any> observe(isSticky: Boolean = false): Flow<T> {
        return observe(T::class.java, isSticky)
    }


    //销毁粘性事件缓存
    // 销毁完粘性事件后，清空该类型的库存，防止后续页面在收到次消息
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T : Any> removeSticky(eventType: Class<T>) {
        stickyFlows[eventType]?.resetReplayCache()
    }

    inline fun <reified T : Any> removeSticky() {
        removeSticky(T::class.java)
    }
}

// 生命周期安全扩展
inline fun <reified T : Any> LifecycleOwner.observeEvent(
    isSticky: Boolean = false,
    minActiveState: Lifecycle.State = Lifecycle.State.STARTED,
    crossinline onEvent: suspend (T) -> Unit
) {
    lifecycleScope.launch {
        repeatOnLifecycle(minActiveState) {
            FlowEventBus.observe<T>(isSticky).collect { event ->
                onEvent(event)
            }
        }
    }
}