package com.example.testdome.mvi.base

import android.util.Log

/**
 * @author wanglei
 * @date 2026/11/10 15:28
 * @Description：MVI 核心三要素契约与轻量级调试追踪器
 */

/**
 * 页面状态（Model / State）：
 * - 必须是不可变数据（建议使用 data class + val 属性）；
 * - 完整描述当前时刻页面的 UI 呈现，是页面的唯一可信数据源（Single Source of Truth）。
 */
interface UiState

/**
 * 用户意图（Intent / Action）：
 * - 描述 UI 层向 ViewModel 发起的一切交互或生命周期意图（如初始化加载、点击、输入、下拉刷新等）；
 * - 建议使用 sealed interface 建模，配合 when 表达式实现编译期穷尽性检查。
 */
interface UiAction

/**
 * 一次性副作用（Side Effect）：
 * - 描述“发生一次即消费完毕”的瞬态事件（如页面路由跳转、弹出 Toast / Snackbar、震动反馈等）；
 * - 不写入持久化的 UiState，避免配置变更（屏幕旋转）或界面重组时重复触发。
 */
interface UiEffect

/**
 * 空副作用占位实现：
 * - 当某些简单页面仅需状态驱动、不需要任何一次性副作用时，可直接指定 E = NoEffect（或继承 SimpleMviViewModel），
 *   避免为了满足泛型约束而创建无意义的空接口。
 */
data object NoEffect : UiEffect

/**
 * MVI 链路日志追踪接口（可按需自定义注入或关闭，便于排查 Action -> State / Effect 全链路流转）
 */
interface MviLogger {
    fun onAction(viewModelName: String, action: UiAction)
    fun onStateReduced(viewModelName: String, oldState: UiState, newState: UiState)
    fun onEffectEmitted(viewModelName: String, effect: UiEffect)
    fun onError(viewModelName: String, error: AppError)
}

/**
 * 默认 Logcat 追踪实现（过滤标签：MVI_TRACE）
 */
object DefaultMviLogger : MviLogger {
    const val TAG = "MVI_TRACE"
    var enabled: Boolean = true

    override fun onAction(viewModelName: String, action: UiAction) {
        if (enabled) Log.d(TAG, "[$viewModelName] ▶ Action  : $action")
    }

    override fun onStateReduced(viewModelName: String, oldState: UiState, newState: UiState) {
        if (enabled && oldState != newState) {
            Log.d(TAG, "[$viewModelName] ◈ State   : $newState")
        }
    }

    override fun onEffectEmitted(viewModelName: String, effect: UiEffect) {
        if (enabled) Log.d(TAG, "[$viewModelName] ★ Effect  : $effect")
    }

    override fun onError(viewModelName: String, error: AppError) {
        if (enabled) Log.e(TAG, "[$viewModelName] ✖ Error   : $error (${error.toMessage()})")
    }
}
