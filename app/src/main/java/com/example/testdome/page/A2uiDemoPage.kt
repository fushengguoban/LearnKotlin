package com.example.testdome.page

import androidx.a2ui.compose.ui.A2uiMessageProcessor
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.a2ui.model.protocol.A2uiComponentPayload
import androidx.a2ui.model.protocol.A2uiCreateSurfaceMessage
import androidx.a2ui.model.protocol.A2uiUpdateComponentsMessage
import androidx.a2ui.model.protocol.A2uiUpdateDataModelMessage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.a2ui.A2uiSurface
import androidx.compose.material3.a2ui.catalog.MaterialA2uiBasicCatalogV1Defaults
import androidx.compose.material3.a2ui.catalog.materialA2uiBasicCatalogV1
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 真正基于 Google 官方 AndroidX A2UI 框架（`androidx.a2ui:1.0.0-alpha02`）的体验页：
 *
 * 使用到的官方核心框架 API：
 * 1. `materialA2uiBasicCatalogV1(...)` —— Material 3 官方内置组件目录 (Basic Catalog)
 * 2. `A2uiMessageProcessor(catalogs)` —— 官方 A2UI 协议消息处理引擎
 * 3. `A2uiCreateSurfaceMessage` / `A2uiUpdateDataModelMessage` / `A2uiUpdateComponentsMessage` —— 官方协议消息
 * 4. `A2uiSurface(surfaceModel)` —— 官方 Jetpack Compose 渲染画布组件
 */
@Composable
fun A2uiDemoPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var sceneIndex by remember { mutableIntStateOf(0) }

    // 1. 创建官方 Material 3 Basic Catalog（内置 Card / Column / Row / Text / TextField / Button 等组件映射）
    val catalog = remember(context) {
        materialA2uiBasicCatalogV1(
            image = MaterialA2uiBasicCatalogV1Defaults.image { _, _, _, _, _ -> },
            video = MaterialA2uiBasicCatalogV1Defaults.video { _, _, _ -> },
            audioPlayer = MaterialA2uiBasicCatalogV1Defaults.audioPlayer { _, _, _, _ -> },
            functions = A2uiBasicCatalogV1.Functions(context),
        )
    }

    // 2. 创建官方 A2UI 消息处理器（实际项目中建议托管在 ViewModel 中）
    val processor = remember(catalog) {
        A2uiMessageProcessor(catalogs = listOf(catalog))
    }

    // 3. 在后台协程中启动官方消息循环
    LaunchedEffect(processor) {
        launch(Dispatchers.Default) {
            processor.collectMessages()
        }
    }

    // 4. 切换不同场景时，向官方 processor 投喂真实的 A2UI 协议消息
    LaunchedEffect(processor, sceneIndex) {
        val surfaceId = "official_a2ui_surface"
        processor.processMessage(A2uiCreateSurfaceMessage(surfaceId, catalog.id))

        when (sceneIndex) {
            0 -> {
                // 场景一：AI 动态预约表单（演示官方 DataModel 双向绑定 + TextField + Card + Column）
                processor.processMessage(
                    A2uiUpdateDataModelMessage(surfaceId, path = "/guestName", value = "王磊")
                )
                processor.processMessage(
                    A2uiUpdateDataModelMessage(surfaceId, path = "/timeSlot", value = "今天 18:30")
                )
                processor.processMessage(
                    A2uiUpdateComponentsMessage(
                        surfaceId = surfaceId,
                        components = listOf(
                            A2uiComponentPayload(
                                id = "root",
                                type = "Card",
                                properties = mapOf("child" to "form_col"),
                            ),
                            A2uiComponentPayload(
                                id = "form_col",
                                type = "Column",
                                properties = mapOf(
                                    "children" to listOf("title", "name_input", "time_input", "submit_btn")
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "title",
                                type = "Text",
                                properties = mapOf(
                                    "text" to "官方 A2UI · AI 智能预约表单",
                                    "variant" to "h3",
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "name_input",
                                type = "TextField",
                                properties = mapOf(
                                    "label" to "预约人姓名",
                                    "value" to mapOf("path" to "/guestName"),
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "time_input",
                                type = "TextField",
                                properties = mapOf(
                                    "label" to "到店时间",
                                    "value" to mapOf("path" to "/timeSlot"),
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "submit_btn",
                                type = "Button",
                                properties = mapOf(
                                    "child" to "submit_label",
                                    "action" to mapOf(
                                        "functionCall" to mapOf(
                                            "call" to "openUrl",
                                            "args" to mapOf("url" to "https://a2ui.org"),
                                        )
                                    ),
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "submit_label",
                                type = "Text",
                                properties = mapOf("text" to "确认提交（打开 A2UI 官网）"),
                            ),
                        ),
                    )
                )
            }

            else -> {
                // 场景二：AI 设备监测摘要卡片
                processor.processMessage(
                    A2uiUpdateDataModelMessage(surfaceId, path = "/device", value = "YE699 蓝牙监测仪")
                )
                processor.processMessage(
                    A2uiUpdateDataModelMessage(surfaceId, path = "/reading", value = "收缩压 118 / 舒张压 76 mmHg")
                )
                processor.processMessage(
                    A2uiUpdateComponentsMessage(
                        surfaceId = surfaceId,
                        components = listOf(
                            A2uiComponentPayload(
                                id = "root",
                                type = "Card",
                                properties = mapOf("child" to "device_col"),
                            ),
                            A2uiComponentPayload(
                                id = "device_col",
                                type = "Column",
                                properties = mapOf(
                                    "children" to listOf("dev_title", "dev_reading", "dev_hint")
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "dev_title",
                                type = "Text",
                                properties = mapOf(
                                    "text" to mapOf("path" to "/device"),
                                    "variant" to "h3",
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "dev_reading",
                                type = "Text",
                                properties = mapOf(
                                    "text" to mapOf("path" to "/reading"),
                                    "variant" to "h4",
                                ),
                            ),
                            A2uiComponentPayload(
                                id = "dev_hint",
                                type = "Text",
                                properties = mapOf(
                                    "text" to "由官方 androidx.compose.material3.a2ui.A2uiSurface 实时驱动渲染"
                                ),
                            ),
                        ),
                    )
                )
            }
        }
    }

    val surfaces by processor.activeSurfaces.collectAsState()
    val surfaceModel = surfaces.firstOrNull()

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(16.dp)
        ) {
            Text(
                text = "Google 官方 AndroidX A2UI 演示",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "使用 androidx.a2ui:1.0.0-alpha02 + Material3 A2uiSurface 渲染",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (sceneIndex == 0) {
                    Button(onClick = { sceneIndex = 0 }, modifier = Modifier.weight(1f)) {
                        Text("场景 1：预约表单")
                    }
                    OutlinedButton(onClick = { sceneIndex = 1 }, modifier = Modifier.weight(1f)) {
                        Text("场景 2：设备监测")
                    }
                } else {
                    OutlinedButton(onClick = { sceneIndex = 0 }, modifier = Modifier.weight(1f)) {
                        Text("场景 1：预约表单")
                    }
                    Button(onClick = { sceneIndex = 1 }, modifier = Modifier.weight(1f)) {
                        Text("场景 2：设备监测")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 5. 官方 A2uiSurface 渲染入口
            if (surfaceModel != null) {
                A2uiSurface(
                    surfaceModel = surfaceModel,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 760)
@Composable
private fun A2uiDemoPagePreview() {
    MaterialTheme {
        A2uiDemoPage()
    }
}
