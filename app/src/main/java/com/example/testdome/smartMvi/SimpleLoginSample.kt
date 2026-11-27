package com.example.testdome.smartMvi

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.delay

/**
 * 【用法样板一：80% 简单页面】单文件极简实现（登录页示例）
 *
 * 特点：
 * - 不拆散文件夹，State + ViewModel + UI 清晰内聚；
 * - 直接调普通方法（onAccountChange / submitLogin），不写冗余的 Action 密封类；
 * - 利用 launchJob("login", cancelPrevious = false) 一行搞定登录按钮防连点。
 */
data class SimpleLoginState(
    val account: String = "",
    val password: String = "",
    val isSubmitting: Boolean = false,
    val errorHint: String? = null
) {
    /** 派生属性：由账号、密码和加载状态自动推导，无需单独存变量 */
    val canSubmit: Boolean
        get() = !isSubmitting && account.isNotBlank() && password.length >= 6
}

class SimpleLoginViewModel : BaseMviViewModel<SimpleLoginState>() {

    override fun createInitialState() = SimpleLoginState()

    fun onAccountChange(text: String) {
        setState { copy(account = text.trim(), errorHint = null) }
    }

    fun onPasswordChange(text: String) {
        setState { copy(password = text, errorHint = null) }
    }

    fun submitLogin(onToast: (String) -> Unit) {
        if (!state.canSubmit) return

        // cancelPrevious = false：如果上一次登录请求还没返回，用户狂点按钮会被自动拦截！
        launchJob(
            key = "login_submit",
            cancelPrevious = false,
            onError = { err ->
                setState { copy(isSubmitting = false, errorHint = err.message) }
            }
        ) {
            setState { copy(isSubmitting = true, errorHint = null) }
            delay(900) // 模拟调用接口

            if (state.account == "admin" && state.password == "123456") {
                setState { copy(isSubmitting = false) }
                onToast("登录成功")
                navigate(route = "home", param = state.account)
            } else {
                error("账号或密码错误（测试账号：admin / 123456）")
            }
        }
    }
}

@Composable
fun SimpleLoginRoute(
    onNavigateHome: (account: String) -> Unit = {}
) {
    val context = LocalContext.current
    val viewModel = remember(context) {
        ViewModelProvider(context as ComponentActivity)[SimpleLoginViewModel::class.java]
    }

    val uiState by viewModel.uiState.collectStateWithLifecycle()

    // 顶层唯一一次收集跳转事件
    CollectUiEvent(viewModel.uiEvent) { event ->
        if (event is UiEvent.Navigate && event.route == "home") {
            onNavigateHome(event.param as? String ?: "")
        }
    }

    SimpleLoginScreen(
        state = uiState,
        onAccountChange = viewModel::onAccountChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = {
            viewModel.submitLogin { msg ->
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    )
}

@Composable
fun SimpleLoginScreen(
    state: SimpleLoginState,
    onAccountChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("简单页面样板 · 登录", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))

            OutlinedTextField(
                value = state.account,
                onValueChange = onAccountChange,
                label = { Text("账号 (admin)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = { Text("密码 (123456)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (state.errorHint != null) {
                Spacer(Modifier.height(8.dp))
                Text(state.errorHint, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = onSubmit,
                enabled = state.canSubmit,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text("立即登录")
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SimpleLoginPreview() {
    MaterialTheme {
        SimpleLoginScreen(
            state = SimpleLoginState(account = "admin", password = "123456"),
            onAccountChange = {},
            onPasswordChange = {},
            onSubmit = {}
        )
    }
}
