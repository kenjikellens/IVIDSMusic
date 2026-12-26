package com.kenjigames.ividsmusic.ui.player

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kenjigames.ividsmusic.ui.i18n.LocalStrings
import com.kenjigames.ividsmusic.ui.theme.IvidsColorTokens
import com.kenjigames.ividsmusic.ui.theme.tvFocusable
import kotlinx.coroutines.isActive
import kotlin.math.abs

/** Preview the order locally until a successful drop commits a single queue move. */
internal class QueueDragState(val list: LazyListState) {
    var from by mutableIntStateOf(-1)
        private set
    var target by mutableIntStateOf(-1)
        private set
    private var center by mutableFloatStateOf(0f)

    fun start(index: Int) {
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        center = row.offset + row.size / 2f
        from = index
        target = index
    }

    fun move(delta: Float) {
        if (from < 0) return
        val layout = list.layoutInfo
        center = (center + delta).coerceIn(layout.viewportStartOffset.toFloat(), layout.viewportEndOffset.toFloat())
        val nearest = layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - center) }
        if (nearest != null) target = nearest.index
    }

    fun translation(key: String): Float {
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return 0f
        return center - (row.offset + row.size / 2f)
    }

    fun edgeSpeed(edge: Float): Float {
        val layout = list.layoutInfo
        val top = center - layout.viewportStartOffset
        val bottom = layout.viewportEndOffset - center
        return when {
            top < edge && list.canScrollBackward -> top / edge - 1f
            bottom < edge && list.canScrollForward -> 1f - bottom / edge
            else -> 0f
        }
    }

    fun finish(onMove: ((Int, Int) -> Unit)?) {
        val start = from
        val end = target
        from = -1
        target = -1
        if (start >= 0 && start != end) onMove?.invoke(start, end)
    }
}

@Composable
internal fun QueueEdgeScroll(state: QueueDragState) {
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val speed = with(LocalDensity.current) { 560.dp.toPx() }
    LaunchedEffect(state) {
        var previous = withFrameNanos { it }
        while (isActive && state.from >= 0) {
            val now = withFrameNanos { it }
            val elapsed = ((now - previous) / 1_000_000_000f).coerceAtMost(0.05f)
            previous = now
            val distance = state.edgeSpeed(edge) * speed * elapsed
            if (distance != 0f) {
                state.list.scrollBy(distance)
                state.move(0f)
            }
        }
    }
}

@Composable
internal fun QueueDragHandle(
    index: Int,
    lastIndex: Int,
    state: QueueDragState,
    onMove: (Int, Int) -> Unit
) {
    val strings = LocalStrings.current
    fun moveTo(target: Int): Boolean {
        if (target !in 0..lastIndex || state.from >= 0) return false
        onMove(index, target)
        return true
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics {
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction(strings["move_up"]) { moveTo(index - 1) })
                    if (index < lastIndex) add(CustomAccessibilityAction(strings["move_down"]) { moveTo(index + 1) })
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.DirectionUp -> moveTo(index - 1)
                    Key.DirectionDown -> moveTo(index + 1)
                    else -> false
                }
            }
            .tvFocusable(shape = CircleShape)
            .focusable()
            .pointerInput(state, index) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var completed = false
                    try {
                        completed = drag(down.id) { change ->
                            if (state.from < 0) state.start(index)
                            state.move(change.position.y - change.previousPosition.y)
                            change.consume()
                        }
                    } finally {
                        state.finish(if (completed) onMove else null)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = strings["move_track"],
            tint = if (state.from == index) IvidsColorTokens.PrimaryCyan else IvidsColorTokens.SlateMuted,
            modifier = Modifier.size(24.dp)
        )
    }
}
