package com.example.testdome.mvi.base

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

/**
 * @author wanglei
 * @date 2026/11/10 15:51
 * @Description：统一业务结果模型与错误域收敛体系
 */

/**
 * 统一错误域模型：将底层杂乱的异常收敛为可穷尽的业务错误类型
 */
sealed interface AppError {
    /** 网络连接异常（断网、超时、DNS 解析失败等） */
    data object Network : AppError

    /** 目标资源不存在（如 404 或本地数据已被删除） */
    data object NotFound : AppError

    /** 登录态失效或权限不足（如 401 / 403） */
    data class Unauthorized(val message: String? = null) : AppError

    /** 服务端业务错误（携带业务状态码与后端提示信息） */
    data class Server(val code: Int, val message: String? = null) : AppError

    /** 客户端本地参数或表单校验不通过 */
    data class Validation(val reason: String) : AppError

    /** 其他未预期异常 */
    data class Unknown(val cause: Throwable? = null) : AppError
}

/**
 * 将错误模型映射为面向用户的友好提示文案
 */
fun AppError.toMessage(): String = when (this) {
    AppError.Network -> "网络异常，请检查网络后重试"
    AppError.NotFound -> "内容不存在或已被删除"
    is AppError.Unauthorized -> message ?: "登录状态已失效，请重新登录"
    is AppError.Server -> message ?: "服务器开小差了 (错误码: $code)"
    is AppError.Validation -> reason
    is AppError.Unknown -> cause?.localizedMessage?.takeIf { it.isNotBlank() } ?: "出了点问题，请稍后重试"
}

/**
 * 将底层 Throwable 转换为受控的 [AppError]
 * 注意：遇到协程取消异常 [CancellationException] 必须原样重新抛出，不能吞掉，以保障结构化并发正常取消。
 */
fun Throwable.toAppError(): AppError = when (this) {
    is CancellationException -> throw this
    is UnknownHostException,
    is SocketTimeoutException,
    is ConnectException,
    is IOException -> AppError.Network
    is IllegalArgumentException -> AppError.Validation(message ?: "输入参数不合法")
    else -> AppError.Unknown(this)
}

/**
 * 统一数据层返回结果封装（替代裸抛异常）
 */
sealed interface AppResult<out T> {
    data class Success<out T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

/**
 * 安全执行挂起代码块并自动封装为 [AppResult]，自动放行协程取消异常 [CancellationException]
 */
suspend inline fun <T> safeCall(crossinline block: suspend () -> T): AppResult<T> {
    return try {
        AppResult.Success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }
}

inline fun <T> AppResult<T>.onSuccess(action: (T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) action(data)
    return this
}

inline fun <T> AppResult<T>.onFailure(action: (AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Failure) action(error)
    return this
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(data))
    is AppResult.Failure -> this
}

inline fun <T, R> AppResult<T>.fold(
    onSuccess: (T) -> R,
    onFailure: (AppError) -> R
): R = when (this) {
    is AppResult.Success -> onSuccess(data)
    is AppResult.Failure -> onFailure(error)
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.data
