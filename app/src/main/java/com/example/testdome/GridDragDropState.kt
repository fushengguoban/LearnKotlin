//package com.example.testdome
//
//
//import androidx.compose.animation.core.Animatable
//import androidx.compose.animation.core.Spring
//import androidx.compose.animation.core.VectorConverter
//import androidx.compose.animation.core.VisibilityThreshold
//import androidx.compose.animation.core.spring
//import androidx.compose.foundation.gestures.scrollBy
//import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
//import androidx.compose.foundation.lazy.grid.LazyGridState
//import androidx.compose.runtime.Composable
//import androidx.compose.runtime.LaunchedEffect
//import androidx.compose.runtime.getValue
//import androidx.compose.runtime.mutableStateOf
//import androidx.compose.runtime.remember
//import androidx.compose.runtime.rememberCoroutineScope
//import androidx.compose.runtime.setValue
//import androidx.compose.ui.geometry.Offset
//import androidx.compose.ui.geometry.Size
//import androidx.compose.ui.unit.toOffset
//import androidx.compose.ui.unit.toSize
//import kotlinx.coroutines.CoroutineScope
//import kotlinx.coroutines.channels.Channel
//import kotlinx.coroutines.launch
//
//
///**
// * @author wanglei
// * @date 2024/7/10 15:34
// * @Description：
// */
//@Composable
//fun rememberGridDragDropState(
//    gridState: LazyGridState,
//    onMove: (Int, Int) -> Unit,
//): GridDragDropState {
//    val scope = rememberCoroutineScope()
//    val state = remember {
//        GridDragDropState(
//            state = gridState,
//            onMove = onMove,
//            scope = scope
//        )
//    }
//    LaunchedEffect(key1 = state) {
//        while (true) {
//            val diff = state.scrollChannel.receive()
//            gridState.scrollBy(diff)
//        }
//    }
//    return state
//}
//
//
//class GridDragDropState internal constructor(
//    private val state: LazyGridState,
//    private val scope: CoroutineScope,
//    private val onMove: (Int, Int) -> Unit,
//) {
//    internal val scrollChannel = Channel<Float>()
//    private var draggingItemDraggedDelta by mutableStateOf(Offset.Zero)
//    private var draggingItemInitialOffset by mutableStateOf(Offset.Zero)
//
//    var draggingItemIndex by mutableStateOf<Int?>(null)
//        private set
//
//    internal val draggingItemOffset: Offset
//        get() = draggingItemLayoutInfo?.let { item ->
//            draggingItemInitialOffset + draggingItemDraggedDelta - item.offset.toOffset()
//        } ?: Offset.Zero
//
//    private val draggingItemLayoutInfo: LazyGridItemInfo?
//        get() = state.layoutInfo.visibleItemsInfo.firstOrNull {
//            it.index == draggingItemIndex
//        }
//    internal var previousIndexOfDraggedItem by mutableStateOf<Int?>(null)
//        private set
//
//    internal var previousItemOffset = Animatable(Offset.Zero, Offset.VectorConverter)
//
//
//    internal fun onDragStart(offset: Offset) {
//        state.layoutInfo.visibleItemsInfo.firstOrNull { item ->
//            offset.y.toInt() in item.offset  (item.offset + item.size)
//        }?.also {
//            draggingItemIndex = it.index
//            draggingItemInitialOffset = it.offset.toOffset()
//        }
//    }
//
//    internal fun onDragInterrupted() {
//        if (draggingItemIndex != null) {
//            previousIndexOfDraggedItem = draggingItemIndex
//            val startOffset = draggingItemOffset
//            scope.launch {
//                previousItemOffset.snapTo(startOffset)
//                previousItemOffset.animateTo(
//                    Offset.Zero,
//                    spring(
//                        stiffness = Spring.StiffnessMediumLow,
//                        visibilityThreshold = Offset.VisibilityThreshold
//                    )
//                )
//                previousIndexOfDraggedItem = null
//            }
//        }
//        draggingItemDraggedDelta = Offset.Zero
//        draggingItemIndex = null
//        draggingItemInitialOffset = Offset.Zero
//    }
//
//    internal fun onDrag(offset: Offset) {
//        draggingItemDraggedDelta += offset
//        val draggingItem = draggingItemLayoutInfo ?: return
//        val startOffset = draggingItem.offset.toOffset() + draggingItemOffset
//        val endOffset = draggingItem.size
//
//    }
//}
