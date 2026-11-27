package com.example.testdome.page

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/**
 * 整页 A2UI 驱动的「智慧公交电子站牌」界面
 *
 * 整页所有区块（顶部视频广告区、时间天气公告栏、6大便民服务入口、左侧停靠线路分组导航、
 * 右侧实时公交到站与站点进度卡片、底部版本号）均由 [BusStopA2uiConfig.PAGE_JSON] 声明式配置，
 * 客户端通过注册在 Catalog 中的原生 Compose 组件安全映射渲染。
 */
@Composable
fun BusStopA2uiPage(
    modifier: Modifier = Modifier,
    a2uiJson: String = BusStopA2uiConfig.PAGE_JSON
) {
    val context = LocalContext.current
    val surfaceModel = remember(a2uiJson) { BusA2uiParser.parse(a2uiJson) }
    val dataModel = remember(a2uiJson) {
        mutableStateMapOf<String, String>().apply { putAll(surfaceModel.dataModel) }
    }
    var showJsonViewer by remember { mutableStateOf(false) }

    val handleUserAction: (String, String?) -> Unit = { action, payload ->
        Log.d("A2UI_BUS_STOP", "UserAction -> action=$action, payload=$payload")
        when (action) {
            "select_route" -> {
                if (!payload.isNullOrBlank()) {
                    dataModel["selectedRoute"] = payload
                }
            }
            "toggle_json" -> {
                showJsonViewer = !showJsonViewer
            }
            else -> {
                Toast.makeText(context, "A2UI 触发动作: $action ${payload ?: ""}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color(0xFF142133)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 从 A2UI 根节点递归渲染整页
            RenderBusA2uiNode(
                nodeId = surfaceModel.rootId,
                surface = surfaceModel,
                dataModel = dataModel,
                onAction = handleUserAction
            )

            // 点击右下角 "A2UI JSON" 可随时查看驱动整页的协议报文
            if (showJsonViewer) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xE60B111C))
                        .clickable { showJsonViewer = false }
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF111A28))
                            .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "当前整页的 A2UI 配置协议 (点击关闭)",
                                color = Color(0xFF38BDF8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "✕",
                                color = Color.White,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = a2uiJson,
                            color = Color(0xFFCBD5E1),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 14.sp,
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 1. A2UI 协议解析模型与解析器
// =========================================================================

private data class BusA2uiSurface(
    val surfaceId: String,
    val rootId: String,
    val dataModel: Map<String, String>,
    val components: Map<String, JSONObject>
)

private object BusA2uiParser {
    fun parse(jsonText: String): BusA2uiSurface {
        val root = JSONObject(jsonText)
        val surfaceId = root.optString("surfaceId", "bus_stop_surface")
        val rootId = root.optString("root", "page_root")

        val dataMap = mutableMapOf<String, String>()
        root.optJSONObject("dataModel")?.let { dm ->
            val keys = dm.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                dataMap[k] = dm.optString(k, "")
            }
        }

        val compMap = mutableMapOf<String, JSONObject>()
        val arr = root.optJSONArray("components") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            compMap[obj.getString("id")] = obj
        }
        return BusA2uiSurface(surfaceId, rootId, dataMap, compMap)
    }
}

private fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

private fun JSONObject.childIds(): List<String> {
    val arr = optJSONArray("children") ?: return emptyList()
    return List(arr.length()) { arr.getString(it) }
}

// =========================================================================
// 2. A2UI 白名单组件目录 (Catalog) 渲染映射器
// =========================================================================

@Composable
private fun RenderBusA2uiNode(
    nodeId: String,
    surface: BusA2uiSurface,
    dataModel: Map<String, String>,
    onAction: (action: String, payload: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val node = surface.components[nodeId] ?: return
    val type = node.optString("component")

    when (type) {
        "PageColumn" -> {
            Column(modifier = modifier.fillMaxSize()) {
                node.childIds().forEach { childId ->
                    val childNode = surface.components[childId]
                    val weight = childNode?.optDouble("weight", 0.0)?.toFloat() ?: 0f
                    val childMod = if (weight > 0f) Modifier.weight(weight) else Modifier
                    RenderBusA2uiNode(childId, surface, dataModel, onAction, childMod)
                }
            }
        }

        "MediaBanner" -> {
            MediaBannerComponent(
                action = node.optString("action", "play_video"),
                onAction = onAction,
                modifier = modifier
            )
        }

        "InfoStatusBar" -> {
            InfoStatusBarComponent(
                time = dataModel[node.optString("timeBind")] ?: node.optString("time", "18:19"),
                date = dataModel[node.optString("dateBind")] ?: node.optString("date", ""),
                weather = dataModel[node.optString("weatherBind")] ?: node.optString("weather", ""),
                notice = dataModel[node.optString("noticeBind")] ?: node.optString("notice", ""),
                modifier = modifier
            )
        }

        "ServiceTileBar" -> {
            ServiceTileBarComponent(
                itemsArray = node.optJSONArray("items") ?: JSONArray(),
                onAction = onAction,
                modifier = modifier
            )
        }

        "BusMainSplit" -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E1A2B))
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val sidebarId = node.optString("sidebarId")
                val listId = node.optString("listId")
                RenderBusA2uiNode(
                    nodeId = sidebarId,
                    surface = surface,
                    dataModel = dataModel,
                    onAction = onAction,
                    modifier = Modifier.width(66.dp).fillMaxHeight()
                )
                RenderBusA2uiNode(
                    nodeId = listId,
                    surface = surface,
                    dataModel = dataModel,
                    onAction = onAction,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }

        "RouteSidebar" -> {
            RouteSidebarComponent(
                title = node.optString("title", "本站停靠线路"),
                groupsArray = node.optJSONArray("groups") ?: JSONArray(),
                selectedRoute = dataModel["selectedRoute"] ?: "107路",
                onAction = onAction,
                modifier = modifier
            )
        }

        "RouteCardList" -> {
            Column(
                modifier = modifier
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                node.childIds().forEach { cardId ->
                    RenderBusA2uiNode(cardId, surface, dataModel, onAction)
                }
            }
        }

        "BusRouteCard" -> {
            BusRouteCardComponent(
                node = node,
                isHighlighted = dataModel["selectedRoute"] == node.optString("routeName"),
                onAction = onAction
            )
        }

        "FooterBar" -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0B1422))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dataModel["version"] ?: node.optString("version", "V1.0.0"),
                    fontSize = 9.sp,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = "查看 A2UI JSON 协议",
                    fontSize = 9.sp,
                    color = Color(0xFF38BDF8),
                    modifier = Modifier.clickable { onAction("toggle_json", null) }
                )
            }
        }
    }
}

// =========================================================================
// 3. 各个注册在 A2UI Catalog 中的原生 Compose 组件实现
// =========================================================================

/** 顶部风景/宣传视频播放区 */
@Composable
private fun MediaBannerComponent(
    action: String,
    onAction: (String, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onAction(action, "宣传视频") },
        contentAlignment = Alignment.Center
    ) {
        // 使用 Canvas 绘制青山云海风景渐变背景（实际项目可替换为 VideoView / AsyncImage）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // 天空渐变
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF8FB8F8), Color(0xFFDCEBFF), Color(0xFF5D9CE6)),
                    startY = 0f,
                    endY = h * 0.55f
                ),
                size = Size(w, h)
            )

            // 远山
            val farMountain = Path().apply {
                moveTo(0f, h * 0.62f)
                quadraticBezierTo(w * 0.25f, h * 0.34f, w * 0.52f, h * 0.56f)
                quadraticBezierTo(w * 0.78f, h * 0.30f, w, h * 0.54f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = farMountain,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF2E6B5E), Color(0xFF1F4E5F)),
                    startY = h * 0.30f,
                    endY = h
                )
            )

            // 云雾带
            drawOval(
                color = Color.White.copy(alpha = 0.72f),
                topLeft = Offset(-w * 0.1f, h * 0.26f),
                size = Size(w * 1.2f, h * 0.24f)
            )

            // 近山与翠绿山谷
            val nearMountain = Path().apply {
                moveTo(0f, h * 0.76f)
                quadraticBezierTo(w * 0.18f, h * 0.50f, w * 0.45f, h * 0.78f)
                quadraticBezierTo(w * 0.72f, h * 0.58f, w, h * 0.74f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = nearMountain,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1B5E4A), Color(0xFF123B38)),
                    startY = h * 0.50f,
                    endY = h
                )
            )
        }

        // 中央半透明圆形播放按钮
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color(0x8824364B)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(18.dp)) {
                val tri = Path().apply {
                    moveTo(size.width * 0.25f, size.height * 0.12f)
                    lineTo(size.width * 0.90f, size.height * 0.50f)
                    lineTo(size.width * 0.25f, size.height * 0.88f)
                    close()
                }
                drawPath(tri, color = Color.White)
            }
        }
    }
}

/** 时间 + 天气 + 文明公告信息栏 */
@Composable
private fun InfoStatusBarComponent(
    time: String,
    date: String,
    weather: String,
    notice: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF283A52))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左侧：时钟与日期
        Column(
            modifier = Modifier.weight(0.95f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = time,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = date,
                fontSize = 9.sp,
                color = Color(0xFFCBD5E1),
                maxLines = 1
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(28.dp)
                .background(Color(0xFF475C78))
        )

        // 中间：天气图标与文字
        Column(
            modifier = Modifier.weight(0.85f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RainCloudIcon(modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = weather,
                fontSize = 9.sp,
                color = Color(0xFFE2E8F0),
                maxLines = 1
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(28.dp)
                .background(Color(0xFF475C78))
        )

        // 右侧：政策/文明公告
        Text(
            text = notice,
            fontSize = 9.sp,
            lineHeight = 13.sp,
            color = Color(0xFFE2E8F0),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1.7f)
                .padding(start = 8.dp)
        )
    }
}

/** 6 大便民出行服务金刚区 */
@Composable
private fun ServiceTileBarComponent(
    itemsArray: JSONArray,
    onAction: (String, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF1A2A40))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (i in 0 until itemsArray.length()) {
            val item = itemsArray.getJSONObject(i)
            val label = item.optString("label")
            val iconType = item.optString("icon")
            val startColor = parseHexColor(item.optString("startColor"), Color(0xFF4FA8FF))
            val endColor = parseHexColor(item.optString("endColor"), Color(0xFF2979FF))
            val action = item.optString("action", "open_service")

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.verticalGradient(listOf(startColor, endColor)))
                    .clickable { onAction(action, label) }
                    .padding(vertical = 6.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                ServiceTileIcon(iconType = iconType, modifier = Modifier.size(26.dp))
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

/** 左侧「本站停靠线路」分组列表 */
@Composable
private fun RouteSidebarComponent(
    title: String,
    groupsArray: JSONArray,
    selectedRoute: String,
    onAction: (String, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF122338))
            .verticalScroll(rememberScrollState())
            .padding(3.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 顶部标题头
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF0099B8))
                .padding(vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Text(text = "︾", fontSize = 8.sp, color = Color.White)
        }

        // 各停靠线路分组块
        for (g in 0 until groupsArray.length()) {
            val group = groupsArray.getJSONObject(g)
            val routes = group.optJSONArray("routes") ?: JSONArray()
            val isActiveGroup = group.optBoolean("activeGroup", false)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (isActiveGroup) Color(0xFF00B4D8) else Color(0xFF1A435C))
                    .padding(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                for (r in 0 until routes.length()) {
                    val routeName = routes.getString(r)
                    val isSelected = routeName == selectedRoute
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                when {
                                    isSelected -> Color.White
                                    isActiveGroup -> Color(0xFFDDF7FF)
                                    else -> Color(0xFF7FA3B8)
                                }
                            )
                            .clickable { onAction("select_route", routeName) }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = routeName,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (isSelected) Color(0xFF0D47A1) else Color(0xFF1E293B)
                        )
                    }
                }
            }
        }
    }
}

/** 右侧单条公交线路实时到站卡片（含红/绿/灰车次标、首末班票价、竖排站点名与小公交图标） */
@Composable
private fun BusRouteCardComponent(
    node: JSONObject,
    isHighlighted: Boolean,
    onAction: (String, String?) -> Unit
) {
    val routeName = node.optString("routeName")
    val badgeColor = parseHexColor(node.optString("badgeColor"), Color(0xFFE5242A))
    val scheduleText = node.optString("scheduleText")
    val statusText = node.optString("statusText")
    val statusHighlight = node.optString("statusHighlight", "")
    val isSuspended = node.optBoolean("suspended", false)
    val currentStationIndex = node.optInt("currentStationIndex", 6)

    val busIndices = remember(node) {
        val arr = node.optJSONArray("busIndices") ?: JSONArray()
        List(arr.length()) { arr.getInt(it) }.toSet()
    }
    val stations = remember(node) {
        val arr = node.optJSONArray("stations") ?: JSONArray()
        List(arr.length()) { arr.getString(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF2B3F5C))
            .border(
                width = if (isHighlighted) 1.5.dp else 1.dp,
                color = if (isHighlighted) Color(0xFF38BDF8) else Color(0xFF3C5375),
                shape = RoundedCornerShape(8.dp)
            )
            .alpha(if (isSuspended) 0.62f else 1f)
            .clickable { onAction("select_route", routeName) }
            .padding(8.dp)
    ) {
        // 1. 顶部蓝色信息条（左：红/绿/灰车次胶囊 | 中：首末班与票价 | 右：到站状态）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF2E79E8), Color(0xFF3FA0FF))
                    )
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 车次号色块
            Box(
                modifier = Modifier
                    .width(70.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = routeName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            }

            // 首末班与票价
            Text(
                text = scheduleText,
                fontSize = 9.sp,
                color = Color(0xFFE0F2FE),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )

            // 右侧到站状态
            Row(
                modifier = Modifier.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSuspended) Color(0xFFCBD5E1) else Color.White
                )
                if (statusHighlight.isNotEmpty()) {
                    Text(
                        text = statusHighlight,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFFFB74D)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 2. 站点进度轴与竖排中文站名
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            stations.forEachIndexed { idx, stationName ->
                val isCurrent = idx == currentStationIndex
                val hasBus = busIndices.contains(idx)

                Column(
                    modifier = Modifier.width(19.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 公交小车图标占位行
                    Box(
                        modifier = Modifier.height(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasBus) {
                            MiniYellowBusIcon(modifier = Modifier.size(13.dp))
                        }
                    }

                    // 站点圆点与虚线连接轨
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cy = size.height / 2f
                            drawLine(
                                color = Color(0xFF389BFF),
                                start = Offset(0f, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = 2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))
                            )
                            drawCircle(
                                color = if (isCurrent) Color(0xFFFFC107) else Color(0xFF60A5FA),
                                radius = if (isCurrent) 3.5.dp.toPx() else 2.2.dp.toPx(),
                                center = Offset(size.width / 2f, cy)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(3.dp))

                    // 竖排中文站点名
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        stationName.forEach { ch ->
                            Text(
                                text = ch.toString(),
                                fontSize = 8.sp,
                                lineHeight = 9.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) Color(0xFFFFCA28) else Color(0xFF9FB4CC)
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 4. 纯矢量 Canvas 图标（零外部图标库依赖，清晰锐利）
// =========================================================================

@Composable
private fun RainCloudIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // 云朵
        drawCircle(Color.White, radius = w * 0.22f, center = Offset(w * 0.35f, h * 0.42f))
        drawCircle(Color.White, radius = w * 0.28f, center = Offset(w * 0.56f, h * 0.36f))
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.20f, h * 0.40f),
            size = Size(w * 0.62f, h * 0.24f),
            cornerRadius = CornerRadius(w * 0.12f)
        )
        // 雨滴
        val dropColor = Color(0xFF60A5FA)
        listOf(0.32f, 0.50f, 0.68f).forEach { xRatio ->
            drawLine(
                color = dropColor,
                start = Offset(w * xRatio, h * 0.72f),
                end = Offset(w * (xRatio - 0.06f), h * 0.92f),
                strokeWidth = 2f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun MiniYellowBusIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = Color(0xFFFFC107),
            topLeft = Offset(w * 0.08f, h * 0.15f),
            size = Size(w * 0.84f, h * 0.62f),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
        drawRect(
            color = Color(0xFF1E293B),
            topLeft = Offset(w * 0.18f, h * 0.26f),
            size = Size(w * 0.64f, h * 0.22f)
        )
        drawCircle(Color.White, radius = w * 0.09f, center = Offset(w * 0.28f, h * 0.82f))
        drawCircle(Color.White, radius = w * 0.09f, center = Offset(w * 0.72f, h * 0.82f))
    }
}

@Composable
private fun ServiceTileIcon(iconType: String, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)

        when (iconType) {
            "transfer" -> { // 换乘查询（清单图标）
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.2f, h * 0.14f),
                    size = Size(w * 0.6f, h * 0.74f),
                    cornerRadius = CornerRadius(4f),
                    style = stroke
                )
                drawLine(Color.White, Offset(w * 0.34f, h * 0.38f), Offset(w * 0.66f, h * 0.38f), 2.dp.toPx())
                drawLine(Color.White, Offset(w * 0.34f, h * 0.56f), Offset(w * 0.66f, h * 0.56f), 2.dp.toPx())
                drawLine(Color.White, Offset(w * 0.34f, h * 0.72f), Offset(w * 0.54f, h * 0.72f), 2.dp.toPx())
            }
            "bus" -> { // 长途汽车
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.20f, h * 0.14f),
                    size = Size(w * 0.60f, h * 0.64f),
                    cornerRadius = CornerRadius(5f),
                    style = stroke
                )
                drawLine(Color.White, Offset(w * 0.20f, h * 0.48f), Offset(w * 0.80f, h * 0.48f), 2.dp.toPx())
                drawCircle(Color.White, w * 0.07f, Offset(w * 0.34f, h * 0.64f))
                drawCircle(Color.White, w * 0.07f, Offset(w * 0.66f, h * 0.64f))
            }
            "bike" -> { // 公共自行车
                drawCircle(Color.White, w * 0.16f, Offset(w * 0.26f, h * 0.68f), style = stroke)
                drawCircle(Color.White, w * 0.16f, Offset(w * 0.74f, h * 0.68f), style = stroke)
                drawLine(Color.White, Offset(w * 0.26f, h * 0.68f), Offset(w * 0.48f, h * 0.40f), 2.dp.toPx())
                drawLine(Color.White, Offset(w * 0.48f, h * 0.40f), Offset(w * 0.74f, h * 0.68f), 2.dp.toPx())
                drawLine(Color.White, Offset(w * 0.42f, h * 0.34f), Offset(w * 0.62f, h * 0.34f), 2.dp.toPx())
            }
            "metro" -> { // 地铁查询
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.24f, h * 0.12f),
                    size = Size(w * 0.52f, h * 0.66f),
                    cornerRadius = CornerRadius(8f),
                    style = stroke
                )
                drawLine(Color.White, Offset(w * 0.24f, h * 0.46f), Offset(w * 0.76f, h * 0.46f), 2.dp.toPx())
                drawLine(Color.White, Offset(w * 0.30f, h * 0.88f), Offset(w * 0.42f, h * 0.78f), 2.dp.toPx())
                drawLine(Color.White, Offset(w * 0.70f, h * 0.88f), Offset(w * 0.58f, h * 0.78f), 2.dp.toPx())
            }
            "flight" -> { // 火车航班（飞机图标）
                val plane = Path().apply {
                    moveTo(w * 0.78f, h * 0.20f)
                    lineTo(w * 0.20f, h * 0.48f)
                    lineTo(w * 0.45f, h * 0.56f)
                    lineTo(w * 0.54f, h * 0.82f)
                    close()
                }
                drawPath(plane, color = Color.White)
            }
            else -> { // 公共厕所（男女简笔画）
                drawCircle(Color.White, w * 0.09f, Offset(w * 0.34f, h * 0.26f))
                drawRoundRect(Color.White, Offset(w * 0.26f, h * 0.40f), Size(w * 0.16f, h * 0.42f), CornerRadius(3f))
                drawCircle(Color.White, w * 0.09f, Offset(w * 0.66f, h * 0.26f))
                val dress = Path().apply {
                    moveTo(w * 0.66f, h * 0.40f)
                    lineTo(w * 0.54f, h * 0.78f)
                    lineTo(w * 0.78f, h * 0.78f)
                    close()
                }
                drawPath(dress, color = Color.White)
            }
        }
    }
}

// =========================================================================
// 5. 驱动整页的 A2UI 声明式 JSON 配置（可随时从服务端或 AI Agent 下发替换）
// =========================================================================

object BusStopA2uiConfig {
    val PAGE_JSON = """
    {
      "surfaceId": "smart_bus_stop_v1",
      "root": "page_root",
      "dataModel": {
        "clock": "18:19",
        "date": "2022年9月16日 星期五",
        "weather": "小雨转小到中雨",
        "notice": "健康县城清洁行动，促进健康县建设，开创幸福美好的新生活，提高老百姓生活和精神层面的质量",
        "selectedRoute": "107路",
        "version": "V1.0.0"
      },
      "components": [
        {
          "id": "page_root",
          "component": "PageColumn",
          "children": ["top_media", "info_bar", "service_tiles", "main_split", "footer"]
        },
        {
          "id": "top_media",
          "component": "MediaBanner",
          "weight": 0.30,
          "action": "play_promo_video"
        },
        {
          "id": "info_bar",
          "component": "InfoStatusBar",
          "timeBind": "clock",
          "dateBind": "date",
          "weatherBind": "weather",
          "noticeBind": "notice"
        },
        {
          "id": "service_tiles",
          "component": "ServiceTileBar",
          "items": [
            { "label": "换乘查询", "icon": "transfer", "startColor": "#72C2FF", "endColor": "#4588F5", "action": "nav_transfer" },
            { "label": "长途汽车", "icon": "bus",      "startColor": "#63A4FF", "endColor": "#2C67F2", "action": "nav_coach" },
            { "label": "公共自行车", "icon": "bike",   "startColor": "#4CE0C2", "endColor": "#0FA99B", "action": "nav_bike" },
            { "label": "地铁查询", "icon": "metro",    "startColor": "#53BFD4", "endColor": "#1A82A8", "action": "nav_metro" },
            { "label": "火车航班", "icon": "flight",   "startColor": "#B78BFA", "endColor": "#7C5CE6", "action": "nav_flight" },
            { "label": "公共厕所", "icon": "wc",       "startColor": "#F2B880", "endColor": "#C98556", "action": "nav_wc" }
          ]
        },
        {
          "id": "main_split",
          "component": "BusMainSplit",
          "weight": 0.70,
          "sidebarId": "route_sidebar",
          "listId": "route_cards"
        },
        {
          "id": "route_sidebar",
          "component": "RouteSidebar",
          "title": "本站停靠线路",
          "groups": [
            { "activeGroup": true,  "routes": ["106路", "107路", "109路"] },
            { "activeGroup": false, "routes": ["353路", "370路", "390路"] },
            { "activeGroup": false, "routes": ["353路", "370路", "390路"] },
            { "activeGroup": false, "routes": ["559路", "573路", "590路"] }
          ]
        },
        {
          "id": "route_cards",
          "component": "RouteCardList",
          "children": ["card_106", "card_107", "card_109"]
        },
        {
          "id": "card_106",
          "component": "BusRouteCard",
          "routeName": "106路",
          "badgeColor": "#E5242A",
          "scheduleText": "首末班：07:05~21:50  |  票价：2元",
          "statusText": "即将到站",
          "statusHighlight": "",
          "suspended": false,
          "currentStationIndex": 6,
          "busIndices": [1, 6],
          "stations": ["起始站","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","最长名字站","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","终点站"]
        },
        {
          "id": "card_107",
          "component": "BusRouteCard",
          "routeName": "107路",
          "badgeColor": "#17C653",
          "scheduleText": "首末班：07:05~21:50  |  票价：2元",
          "statusText": "距离本站：",
          "statusHighlight": "10站",
          "suspended": false,
          "currentStationIndex": 6,
          "busIndices": [1, 6],
          "stations": ["起始站","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","最长名字站","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","终点站"]
        },
        {
          "id": "card_109",
          "component": "BusRouteCard",
          "routeName": "109路",
          "badgeColor": "#7B8794",
          "scheduleText": "首末班：07:05~21:50  |  票价：2元",
          "statusText": "暂停运营",
          "statusHighlight": "",
          "suspended": true,
          "currentStationIndex": 6,
          "busIndices": [1, 6],
          "stations": ["起始站","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","最长名字站","站点名称","站点名称","站点名称","站点名称","站点名称","站点名称","终点站"]
        },
        {
          "id": "footer",
          "component": "FooterBar",
          "version": "V1.0.0"
        }
      ]
    }
    """.trimIndent()
}

@Preview(name = "智慧公交电子站牌 A2UI 整页预览", showBackground = true, widthDp = 420, heightDp = 820)
@Composable
private fun BusStopA2uiPagePreview() {
    MaterialTheme {
        BusStopA2uiPage()
    }
}
