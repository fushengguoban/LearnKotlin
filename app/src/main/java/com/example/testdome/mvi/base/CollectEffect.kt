package com.example.testdome.mvi.base

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * @author wanglei
 * @date 2026/11/10 15:46
 * @Description：Compose 端生命周期安全的 State 与 Effect 收集工具
 */

/**
 * 在 Compose 中安全消费一次性 [UiEffect]：
 * 1. 仅在生命周期处于 [Lifecycle.State.STARTED] 及以上时收集；当页面退到后台时，Effect 安全滞留在 Channel 缓冲区，回到前台再消费；
 * 2. 使用 [rememberUpdatedState] 保持最新回调引用，不会因父组件重组而重启收集协程。
 */
@Composable
fun <E : UiEffect> CollectEffect(
    effects: Flow<E>,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
    minActiveState: Lifecycle.State = Lifecycle.State.STARTED,
    onEffect: suspend (E) -> Unit
) {
    val latestOnEffect by rememberUpdatedState(onEffect)

    LaunchedEffect(effects, lifecycleOwner, minActiveState) {
        lifecycleOwner.repeatOnLifecycle(minActiveState) {
            effects.collect { effect ->
                latestOnEffect(effect)
            }
        }
    }
}

/**
 * 生命周期感知的 [StateFlow] 收集扩展函数：
 * - 当应用退至后台（低于 [minActiveState]）时自动停止收集，节约资源；
 * - 回到前台时自动恢复并同步最新 [UiState]。
 */
@Composable
fun <S : UiState> StateFlow<S>.collectStateWithLifecycle(
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
    minActiveState: Lifecycle.State = Lifecycle.State.STARTED,
    context: CoroutineContext = EmptyCoroutineContext
): State<S> {
    return produceState(
        initialValue = this.value,
        key1 = this,
        key2 = lifecycleOwner,
        key3 = minActiveState
    ) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(minActiveState) {
            if (context == EmptyCoroutineContext) {
                this@collectStateWithLifecycle.collect { this@produceState.value = it }
            } else {
                kotlinx.coroutines.withContext(context) {
                    this@collectStateWithLifecycle.collect { this@produceState.value = it }
                }
            }
        }
    }
}
