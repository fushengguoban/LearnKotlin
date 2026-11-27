package com.example.testdome.mvi.state

import com.example.testdome.mvi.base.UiState

/**
 * @author wanglei
 * @date 2026/11/5 10:58
 * @Description：任务列表页面的不可变状态（UiState）
 */
data class ListUiState(
    val items: List<String> = emptyList(),
    val isInitialLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val inlineError: String? = null
) : UiState {

    /** 派生状态属性：是否展示空数据占位图 */
    val isEmptyState: Boolean
        get() = !isInitialLoading && items.isEmpty() && inlineError == null
}
