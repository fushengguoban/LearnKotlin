package com.example.testdome.smartMvi

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * 全局通用一次性事件（路由跳转、返回、特殊自定义单次指令）
 * 注：普通 Toast 建议直接调用项目全局 Toast 工具类，无需绕道 UiEvent。
 */
sealed interface UiEvent {
    data class Navigate(val route: String, val param: Any? = null) : UiEvent
    data object Back : UiEvent
    data class Custom(val payload: Any) : UiEvent
}

/**
 * 面向单人独立开发与“轻重混合型项目”的极简 MVI / MVVM+ 基类：
 *
 * 1. 【一页一状态】：强制收敛为单一 StateFlow<S>，彻底告别满屏零散的 MutableStateFlow；
 * 2. 【延迟安全初始化】：_uiState 与 uiState 双重 lazy，确保子类构造参数初始化完成后才调用 createInitialState()；
 * 3. 【条件状态守卫】：提供 setStateIf，防止重业务页面多路异步流并发覆盖已完成的终态；
 * 4. 【命名协程管家】：提供 launchJob / cancelJob / cancelAllJobs，一行搞定按钮防连点、任务重启防抖、离开页面一键全停；
 * 5. 【自动状态轨迹】：状态变更与事件发送自动输出 Logcat 日志，排查复杂硬件/异步状态机一目了然。
 */
abstract class BaseMviViewModel<S> : ViewModel() {

    protected open val logTag: String = this::class.java.simpleName.ifEmpty { "SmartMviVM" }

    /** 子类实现：返回页面的初始状态（可安全访问子类构造函数注入的成员变量与私有方法） */
    protected abstract fun createInitialState(): S

    private val _uiState: MutableStateFlow<S> by lazy { MutableStateFlow(createInitialState()) }
    val uiState: StateFlow<S> by lazy { _uiState.asStateFlow() }

    /** 读取当前时刻的状态快照 */
    protected val state: S get() = _uiState.value

    // 单播一次性事件通道（每个页面仅在最顶层 Screen/Fragment 收集一次）
    private val _uiEvent = Channel<UiEvent>(Channel.BUFFERED)
    val uiEvent: Flow<UiEvent> = _uiEvent.receiveAsFlow()

    // 托管命名协程任务表
    private val activeJobs = ConcurrentHashMap<String, Job>()

    /**
     * 原子更新状态（底层基于 CAS 自旋锁保证线程安全），并在状态真正变化时打印日志
     */
    protected fun setState(reducer: S.() -> S) {
        _uiState.update { old ->
            old.reducer().also { new ->
                if (old != new) {
                    Log.d(logTag, "◈ State -> $new")
                }
            }
        }
    }

    /**
     * 条件状态守卫更新：
     * 只有当前状态满足 [condition] 时才执行 [reducer]，常用于重业务页防止旧动画/旧请求覆盖终态。
     */
    protected inline fun setStateIf(
        crossinline condition: (S) -> Boolean,
        crossinline reducer: S.() -> S
    ) {
        setState {
            if (condition(this)) reducer() else this
        }
    }

    /** 发送一次性事件 */
    protected fun sendEvent(event: UiEvent) {
        Log.d(logTag, "★ Event -> $event")
        if (_uiEvent.trySend(event).isFailure) {
            viewModelScope.launch { _uiEvent.send(event) }
        }
    }

    protected fun navigate(route: String, param: Any? = null) =
        sendEvent(UiEvent.Navigate(route, param))

    protected fun navigateBack() = sendEvent(UiEvent.Back)

    /**
     * 启动受管协程任务：
     * @param key 任务唯一名称
     * @param cancelPrevious
     *   - `false`（默认）：防重入互斥模式 —— 若同名任务仍在运行，直接忽略本次调用（适用于登录、提交、核验等按钮防连点）；
     *   - `true`：重启覆盖模式 —— 自动取消上一个未结束的同名任务并启动新任务（适用于串口重连、倒计时重置、搜索防抖）。
     * @param onError 异常回调（协程取消异常 CancellationException 会被自动安全放行，不会误触发 onError）
     */
    protected fun launchJob(
        key: String,
        cancelPrevious: Boolean = false,
        onError: ((Throwable) -> Unit)? = null,
        block: suspend CoroutineScope.() -> Unit
    ): Job {
        val existing = activeJobs[key]
        if (existing != null && existing.isActive) {
            if (cancelPrevious) {
                existing.cancel()
            } else {
                Log.d(logTag, "⏳ Job [$key] 正在运行中，已自动拦截重复调用")
                return existing
            }
        }

        return viewModelScope.launch(Dispatchers.Main.immediate) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce // 严禁吞掉协程取消异常
            } catch (t: Throwable) {
                Log.e(logTag, "✖ Job [$key] 发生异常: ${t.message}", t)
                onError?.invoke(t)
            }
        }.also { job ->
            activeJobs[key] = job
            job.invokeOnCompletion {
                activeJobs.remove(key, job)
            }
        }
    }

    /** 取消单个指定名称的后台协程 */
    protected fun cancelJob(key: String) {
        activeJobs.remove(key)?.cancel()
    }

    /** 一键取消当前 ViewModel 下所有受管协程（离开硬件页面 stopSession 时一行搞定） */
    protected fun cancelAllJobs() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
    }

    override fun onCleared() {
        super.onCleared()
        cancelAllJobs()
        _uiEvent.close()
    }
}

/**
 * Compose 生命周期安全收集 StateFlow（应用退到后台低于 STARTED 时自动暂停收集，省电防后台空转）
 */
@SuppressLint("StateFlowValueCalledInComposition")
@Composable
fun <S> StateFlow<S>.collectStateWithLifecycle(): State<S> {
    val owner = LocalLifecycleOwner.current
    return produceState(initialValue = this.value, key1 = this, key2 = owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            this@collectStateWithLifecycle.collect { value = it }
        }
    }
}

/**
 * Compose 生命周期安全消费一次性事件（仅在最顶层页面入口调用唯一一次）
 */
@Composable
fun CollectUiEvent(events: Flow<UiEvent>, onEvent: suspend (UiEvent) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latestOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(events, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            events.collect { latestOnEvent(it) }
        }
    }
}
