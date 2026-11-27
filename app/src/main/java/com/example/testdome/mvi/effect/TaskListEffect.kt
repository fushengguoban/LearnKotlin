package com.example.testdome.mvi.effect

import com.example.testdome.mvi.base.UiEffect

/**
 * @author wanglei
 * @date 2026/11/10 16:35
 * @Description：任务列表页面的一次性副作用（UiEffect）
 */
sealed interface TaskListEffect : UiEffect {
    /** 路由跳转到任务详情页 */
    data class NavigateToDetail(val taskId: String) : TaskListEffect

    /** 弹出一次性提示消息（Toast / Snackbar） */
    data class ShowMessage(val message: String) : TaskListEffect
}

