package com.example.testdome.event

import android.annotation.SuppressLint
import android.media.metrics.Event
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * @author wanglei
 * @date 2026/11/26 14:48
 * @Description：
 */


data class Subscription(
    val subscriber: Any, //订阅对象，
    val action: (Any) -> Unit   //回调函数
)

object MiniEventBusV1 {
    //正向表，事件类型，所有订阅了该事件的回调列表
    private val subscriptionsByEventType =
        ConcurrentHashMap<Class<*>, CopyOnWriteArrayList<Subscription>>()

    // 反向表，订阅者，它订阅的所有事件类型
    private val typesBySubscriber =
        ConcurrentHashMap<Any, MutableList<Class<*>>>()

    //粘性事件，
    private val stickyEvents = ConcurrentHashMap<Class<*>, Any>()

    // 注册
    fun <T : Any> register(subscriber: Any, eventType: Class<T>, action: (T) -> Unit) {
        // 1.写入正向表
        val list = subscriptionsByEventType.getOrPut(eventType) { CopyOnWriteArrayList() }

        list.add(Subscription(subscriber) { event -> action(event as T) })

        val types = typesBySubscriber.getOrPut(subscriber) { CopyOnWriteArrayList() }

        if (!types.contains(eventType)) {
            types.add(eventType)
        }

    }

    fun post(event: Any) {
        val list = subscriptionsByEventType[event::class.java] ?: return
        for (subscription in list) {
//            EventDispatcher.dispatch(subscription.threadMode) {
//                subscription.action(event)
//            }

        }
    }

    fun unregister(subscriber: Any) {
        val types = typesBySubscriber.remove(subscriber) ?: return
        for (type in types) {
            subscriptionsByEventType[type]?.removeAll { it.subscriber === subscriber }
        }
    }


    // 发送粘性事件
    fun postSticky(event: Any) {
        stickyEvents[event::class.java] = event
        post(event)
    }
}


enum class ThreadMode {
    POSTING,  //再发送线程直接执行
    MAIN,     //切到主线程执行
    ASYNC     //切到子线程执行
}


// 新建调度适配器
object EventDispatcher {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newCachedThreadPool()

    fun dispatch(mode: ThreadMode, block: () -> Unit) {
        when (mode) {
            ThreadMode.POSTING -> block()
            ThreadMode.MAIN -> {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    block
                } else {
                    mainHandler.post(block)
                }
            }

            ThreadMode.ASYNC -> {
                executor.execute(block)
            }
        }
    }
}

