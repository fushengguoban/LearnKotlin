package com.example.testdome.page

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.testdome.smartMvi.collectStateWithLifecycle
import com.example.testdome.viewModel.TextViewModel
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * @author wanglei
 * @date 2026/11/30 15:36
 * @Description：
 */

@Composable
fun TextPage(viewModel: TextViewModel) {
    val text by viewModel.items.collectAsStateWithLifecycle()
    Column(modifier = Modifier.fillMaxSize()) {
        Text(text = text.joinToString())
        Button({ viewModel.addBanana() }) {
            Text("加1")
        }
    }
}