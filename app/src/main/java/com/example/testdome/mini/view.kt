package com.example.testdome.mini

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SnapshotMutationPolicy
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import androidx.core.graphics.toColorInt

/**
 * @author wanglei
 * @date 2026/11/24 10:09
 * @Description：
 */
data class CanvasPage(
    val designWidth: Float = 1080f,
    val designHeight: Float = 1920f,
    val bgColor: String = "#0E1A2B",
    val widgets: List<WidgetNode> = emptyList()
)

data class WidgetFrame(
    val x: Float, val y: Float, val w: Float, val h: Float, val zIndex: Float = 0f
)

data class WidgetStyle(
    val bgColor: String? = null,
    val radius: Float = 0f,
    val borderWidth: Float = 0f,
    val borderColor: String? = null,
    val padding: Float = 0f,
    val opacity: Float = 1f
)

data class WidgetNode(
    val id: String,
    val type: String,
    val frame: WidgetFrame,
    val style: WidgetStyle,
    val props: JSONObject = JSONObject(),
    val bindSource: String? = null,
    val bindField: String? = null,
    val clickAction: String? = null,
    val children: List<WidgetNode> = emptyList()
)

// 统一控件渲染签名，以后每新增一种可拖拽控件，只需实现此接口并注册
fun interface LowCodeWidget {
    @Composable
    fun Render(
        node: WidgetNode, boundData: JSONObject?, scale: Float, modifier: Modifier
    )
}

object WidgetRegistry {
    private val widgets = mutableMapOf<String, LowCodeWidget>()

    fun register(type: String, renderer: LowCodeWidget) {
        widgets[type] = renderer
    }

    fun get(type: String): LowCodeWidget? = widgets[type]
}

/**
 * compose 最关键细节 modifier 的调用顺序严格决定了视觉表现
 * 必须遵循 层级（zIndex） -> 坐标偏移（offset） -> 尺寸（size） -> 透明度（alpha）
 *  -> 裁剪圆角（clip） -> 背景色（background）-> 边框（border） ->
 *  点击（click） -> 内边距（padding）
 */
private fun Modifier.applyLowCodeStyle(
    node: WidgetNode,
    pxToDpx: (Float) -> Dp,
    pxToDpy: (Float) -> Dp,
    scale: Float,
    onAction: (String) -> Unit
): Modifier {
    val f = node.frame
    val s = node.style
    val shape = RoundedCornerShape(pxToDpx(s.radius))

    var mod = this
        .zIndex(f.zIndex)
        .offset(x = pxToDpx(f.x), y = pxToDpy(f.y))
        .size(width = pxToDpx(f.w), height = pxToDpy(f.h))
        .alpha(s.opacity)
        .clip(shape)

    parseColorSafe(s.bgColor)?.let { bg ->
        mod = mod.background(bg, shape)
    }

    if (s.borderWidth > 0f) {
        parseColorSafe(s.borderColor)?.let { bc ->
            mod = mod.border(width = (s.borderWidth * scale).dp, color = bc, shape = shape)
        }
    }

    //动态点击动作
    if (!node.clickAction.isNullOrBlank()) {
        mod = mod.clickable { onAction(node.clickAction) }
    }
    if (s.padding > 0f) {
        mod = mod.padding(pxToDpx(s.padding))
    }
    return mod
}


@Composable
fun LowCodeCanvasRenderer(
    page: CanvasPage,
    dataStore: SnapshotStateMap<String, JSONObject>,
    onAction: (String) -> Unit
) {
    val density = LocalDensity.current
    val bg = parseColorSafe(page.bgColor) ?: Color(0xFF0E1A2B)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        val realWidthPx = with(density) { maxWidth.toPx() }
        val realHeightPx = with(density) { maxHeight.toPx() }

        val scaleX = realWidthPx / page.designWidth
        val scaleY = realHeightPx / page.designHeight
        val fontScale = minOf(scaleX, scaleY) / density.density

        val pxToDpX: (Float) -> Dp = { designPx -> with(density) { (designPx * scaleX).toDp() } }
        val pxToDpY: (Float) -> Dp = { designPx -> with(density) { (designPx * scaleY).toDp() } }

        page.widgets.forEach { widget ->
            key(widget.id) {
                val renderer = WidgetRegistry.get(widget.type)
                if (renderer != null) {
                    val boundData = widget.bindSource?.let { dataStore[it] }
                    val itemModifier = Modifier.applyLowCodeStyle(
                        node = widget,
                        pxToDpx = pxToDpX,
                        pxToDpy = pxToDpY,
                        scale = fontScale,
                        onAction = onAction
                    )
                    renderer.Render(widget, boundData, fontScale, itemModifier)
                }
            }
        }
    }
}

private fun parseColorSafe(hex: String?): Color? = hex?.takeIf { it.isNotBlank() }?.let {
    runCatching { Color(it.toColorInt()) }.getOrNull()
}