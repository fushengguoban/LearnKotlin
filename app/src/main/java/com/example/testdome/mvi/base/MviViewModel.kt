package com.example.testdome.mvi.base

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlin.coroutines.cancellation.CancellationException

/**
 * @author wanglei
 * @date 2026/11/5 11:01
 * @Description：高可扩展、生产级轻量 MVI 状态机基类
 *
 * 核心设计原则（不为了架构而架构）：
 * 1. 单一可信数据源：页面只观察 [state]，所有状态变更必须经过 [reduce] 原子更新；
 * 2. 状态与副作用严格分离：持久 UI 状态走 [StateFlow]，一次性导航/弹窗事件走 [Channel]（带缓冲、不丢失、不重复消费）；
 * 3. 内置任务并发策略：通过 [launchTask] 支持任务防重入（如防连点/重复下拉刷新）与旧任务自动取消（如搜索词切换）；
 * 4. 统一异常兜底与全链路可观测：内置 [MviLogger] 与 [onUnhandledError]，杜绝未捕获协程异常导致闪退。
 */
abstract class MviViewModel<A : UiAction, S : UiState, E : UiEffect>(
    initialState: S,
    private val logger: MviLogger = DefaultMviLogger
) : ViewModel() {

    private val viewModelName: String = this::class.java.simpleName.ifEmpty { "MviViewModel" }

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<S> = _state.asStateFlow()

    // 使用 Channel(BUFFERED)：界面处于后台无订阅者时自动缓存事件不丢失，回到前台单次消费不重放
    private val _effects = Channel<E>(Channel.BUFFERED)
    val effects: Flow<E> = _effects.receiveAsFlow()

    // 开放给子类直接读取当前最新状态快照（如防重判断、获取当前筛选条件等）
    protected val currentState: S
        get() = _state.value

    // 按 key 托管的活跃协程任务表，用于实现防重入（Mutex）或取消上一次同类型请求（CancelPrevious）
    private val activeJobs = ConcurrentHashMap<String, Job>()

    /**
     * UI 层分发用户意图（Action）的唯一入口
     */
    fun dispatch(action: A) {
        logger.onAction(viewModelName, action)
        viewModelScope.launch {
            try {
                handleAction(action)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val appError = t.toAppError()
                logger.onError(viewModelName, appError)
                onUnhandledError(appError)
            }
        }
    }

    /**
     * 子类实现：接收并处理具体的 [UiAction]
     */
    protected abstract suspend fun handleAction(action: A)

    /**
     * 唯一允许修改 [UiState] 的入口（基于 CAS 原子更新，线程安全）
     *
     * 用法示例：
     * ```kotlin
     * reduce { copy(isInitialLoading = false, items = newList) }
     * ```
     */
    protected fun reduce(reducer: S.() -> S) {
        _state.update { oldState ->
            val newState = oldState.reducer()
            logger.onStateReduced(viewModelName, oldState, newState)
            newState
        }
    }

    /**
     * 发送一次性副作用 [UiEffect]（如路由跳转、Toast 提示、Snackbar）
     * 优先走非挂起快速通道 trySend，仅在缓冲区满时挂起等待。
     */
    protected fun emitEffect(effect: E) {
        logger.onEffectEmitted(viewModelName, effect)
        val result = _effects.trySend(effect)
        if (result.isFailure) {
            viewModelScope.launch {
                _effects.send(effect)
            }
        }
    }

    /**
     * 启动受管协程任务，内置并发控制与异常收敛：
     *
     * @param key 任务唯一标识（可选）：
     *   - 当 `key != null && !cancelPrevious`：若同名任务仍在运行，直接忽略本次调用（适用于下拉刷新、表单提交防连点）；
     *   - 当 `key != null && cancelPrevious`：自动取消上一个同名任务并启动新任务（适用于搜索输入、Tab 切换请求）；
     *   - 当 `key == null`：普通并发执行，互不干扰。
     * @param cancelPrevious 是否取消正在运行的同 key 旧任务
     * @param dispatcher 协程调度器，默认主线程即时调度
     * @param onError 自定义错误回调；若不传则默认转发至 [onUnhandledError]
     */
    protected fun launchTask(
        key: String? = null,
        cancelPrevious: Boolean = false,
        dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        onError: ((AppError) -> Unit)? = null,
        block: suspend CoroutineScope.() -> Unit
    ): Job? {
        if (key != null) {
            val existingJob = activeJobs[key]
            if (existingJob != null && existingJob.isActive) {
                if (cancelPrevious) {
                    existingJob.cancel()
                } else {
                    // 防重入：同名任务正在执行中，直接跳过重复触发
                    return existingJob
                }
            }
        }

        val job = viewModelScope.launch(dispatcher) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val appError = t.toAppError()
                logger.onError(viewModelName, appError)
                if (onError != null) {
                    onError(appError)
                } else {
                    onUnhandledError(appError)
                }
            }
        }

        if (key != null) {
            activeJobs[key] = job
            job.invokeOnCompletion {
                activeJobs.remove(key, job)
            }
        }
        return job
    }

    /**
     * 手动取消指定 key 的后台任务
     */
    protected fun cancelTask(key: String) {
        activeJobs.remove(key)?.cancel()
    }

    /**
     * 全局未捕获业务异常兜底钩子，子类可按需重写（如统一弹错误 Toast 或上报埋点）
     */
    protected open fun onUnhandledError(error: AppError) {}

    override fun onCleared() {
        super.onCleared()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        _effects.close()
    }
}

/**
 * 无需一次性副作用（UiEffect）时的简化基类，省去第 3 个泛型参数
 */
abstract class SimpleMviViewModel<A : UiAction, S : UiState>(
    initialState: S,
    logger: MviLogger = DefaultMviLogger
) : MviViewModel<A, S, NoEffect>(initialState, logger)
