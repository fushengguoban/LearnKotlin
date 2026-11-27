package com.example.testdome.mvi.action

import com.example.testdome.mvi.base.UiAction

/**
 * @author wanglei
 * @date 2026/11/5 10:44
 * @Description：任务列表页面的用户意图（Action）定义
 */
sealed interface TaskListAction : UiAction {
    /** 首次进入页面加载数据 */
    data object InitialLoad : TaskListAction

    /** 用户触发下拉刷新 */
    data object RefreshRequested : TaskListAction

    /** 从详情页返回列表页 */
    data object LandingReturned : TaskListAction

    /** 用户点击某条任务项 */
    data class TaskSelected(val taskId: String) : TaskListAction

    /** 用户删除某条任务项 */
    data class TaskDeleted(val taskId: String) : TaskListAction
}
