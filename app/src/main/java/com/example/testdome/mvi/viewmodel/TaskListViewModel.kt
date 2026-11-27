package com.example.testdome.mvi.viewmodel

import com.example.testdome.mvi.action.TaskListAction
import com.example.testdome.mvi.base.AppError
import com.example.testdome.mvi.base.MviViewModel
import com.example.testdome.mvi.base.onFailure
import com.example.testdome.mvi.base.onSuccess
import com.example.testdome.mvi.base.safeCall
import com.example.testdome.mvi.base.toMessage
import com.example.testdome.mvi.effect.TaskListEffect
import com.example.testdome.mvi.state.ListUiState
import kotlinx.coroutines.delay

/**
 * @author wanglei
 * @date 2026/11/10 16:36
 * @Description：基于 MviViewModel 的任务列表标准业务状态机示例
 */
class TaskListViewModel : MviViewModel<TaskListAction, ListUiState, TaskListEffect>(
    initialState = ListUiState()
) {

    companion object {
        private const val JOB_KEY_LOAD = "job_load_task_list"
    }

    init {
        dispatch(TaskListAction.InitialLoad)
    }

    override suspend fun handleAction(action: TaskListAction) {
        when (action) {
            TaskListAction.InitialLoad -> loadTasks(isRefresh = false)
            TaskListAction.RefreshRequested -> loadTasks(isRefresh = true)
            TaskListAction.LandingReturned -> {
                emitEffect(TaskListEffect.ShowMessage("已从详情页返回"))
            }
            is TaskListAction.TaskSelected -> {
                if (action.taskId.isBlank()) return
                emitEffect(TaskListEffect.NavigateToDetail(action.taskId))
            }
            is TaskListAction.TaskDeleted -> {
                reduce { copy(items = items.filterNot { it == action.taskId }) }
                emitEffect(TaskListEffect.ShowMessage("已删除任务: ${action.taskId}"))
            }
        }
    }

    /**
     * 使用 [launchTask] 指定 key = [JOB_KEY_LOAD] 且 cancelPrevious = false，
     * 天然具备防重入保护（正在刷新时重复下拉不会发起多次并发请求）。
     */
    private fun loadTasks(isRefresh: Boolean) {
        launchTask(key = JOB_KEY_LOAD, cancelPrevious = false) {
            reduce {
                if (isRefresh) {
                    copy(isRefreshing = true, inlineError = null)
                } else {
                    copy(isInitialLoading = true, inlineError = null)
                }
            }

            safeCall {
                delay(400)
                listOf("任务 #101：完成蓝牙模块联调", "任务 #102：完善 MVI 基础架构", "任务 #103：代码走查与验证")
            }.onSuccess { data ->
                reduce {
                    copy(
                        items = data,
                        isInitialLoading = false,
                        isRefreshing = false,
                        inlineError = null
                    )
                }
            }.onFailure { error ->
                val msg = error.toMessage()
                reduce {
                    copy(
                        isInitialLoading = false,
                        isRefreshing = false,
                        // 若已有旧列表数据，保留列表并通过 Effect 弹提示；若首屏无数据，展示内联错误态
                        inlineError = if (items.isEmpty()) msg else null
                    )
                }
                if (currentState.items.isNotEmpty()) {
                    emitEffect(TaskListEffect.ShowMessage(msg))
                }
            }
        }
    }

    override fun onUnhandledError(error: AppError) {
        reduce { copy(isInitialLoading = false, isRefreshing = false) }
        emitEffect(TaskListEffect.ShowMessage(error.toMessage()))
    }
}

