package com.example.testdome

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.testdome.page.SecondPage
import com.example.testdome.ui.theme.TestDomeTheme

/**
 * B 页面宿主 Activity：用于演示跨页面跳转与真实生命周期变化
 */
class SecondActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TestDomeTheme {
                SecondPage(
                    onBack = { finish() }
                )
            }
        }
    }
}
