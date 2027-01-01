package com.rowshr.siddur.ui.reader

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

internal data class ReadingAnchor(val row: String, val fraction: Float = 0f) {
    fun offset(height: Int): Int = (fraction.coerceIn(0f, 1f) * height).roundToInt()
}

internal fun headingKey(blockId: String): String = "h:$blockId"
internal fun loadingKey(blockId: String): String = "l:$blockId"
internal fun paragraphKey(blockId: String, index: Int): String = "p:$blockId#$index"

internal class ReaderRows(keys: List<String>) {
    private val indices = keys.withIndex().associate { it.value to it.index }

    data class Target(val key: String, val index: Int, val fraction: Float)

    /** A restored paragraph may not exist yet; don't jump to its heading while it loads. */
    fun target(anchor: ReadingAnchor): Target? {
        indices[anchor.row]?.let { return Target(anchor.row, it, anchor.fraction) }
        val blockId = when {
            anchor.row.startsWith("p:") -> anchor.row.substringAfter(':').substringBeforeLast('#')
            anchor.row.startsWith("l:") || anchor.row.startsWith("f:") || anchor.row.startsWith("e:") ->
                anchor.row.substringAfter(':')
            else -> return null
        }
        if (loadingKey(blockId) in indices) return null
        val heading = headingKey(blockId)
        return indices[heading]?.let { Target(heading, it, 0f) }
    }
}

@Stable
internal class ReaderPosition {
    // The index-based default Saver would restore before asynchronously loaded text is present.
    val list = LazyListState()
    private var anchor: ReadingAnchor? = null
    private var jumpingTo by mutableStateOf<String?>(null)
    private var restoring by mutableStateOf(false)
    private var restoreInterrupted = false

    fun jump(blockId: String) {
        jumpingTo = headingKey(blockId)
    }

    @Composable
    fun Track(rows: List<String>, reflow: Any) {
        val index = remember(rows) { ReaderRows(rows) }
        LaunchedEffect(list) {
            var userWasScrolling = false
            snapshotFlow {
                if (restoring) null else list.isScrollInProgress to visibleAnchor()
            }.collect { sample ->
                if (sample == null) {
                    userWasScrolling = false
                } else {
                    val (moving, current) = sample
                    if ((moving || userWasScrolling) && current != null) anchor = current
                    userWasScrolling = moving
                }
            }
        }
        LaunchedEffect(list) {
            list.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) {
                    restoreInterrupted = true
                    if (jumpingTo != null) jumpingTo = null
                    visibleAnchor()?.let { anchor = it }
                }
            }
        }
        LaunchedEffect(index, reflow, jumpingTo) {
            if (jumpingTo == null) snapshotFlow { list.isScrollInProgress }.first { !it }
            val requested = jumpingTo
            val desired = requested?.let { ReadingAnchor(it) } ?: anchor ?: return@LaunchedEffect
            val target = index.target(desired) ?: return@LaunchedEffect
            restoring = true
            restoreInterrupted = false
            try {
                withFrameNanos { }
                if (restoreInterrupted) return@LaunchedEffect
                var visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == target.key }
                // Remeasure the intended row at its current index, then apply its within-row offset.
                // At the end of the service Compose clamps to the reachable position.
                if (visible == null || visible.index != target.index) {
                    list.scrollToItem(target.index)
                    visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == target.key }
                }
                if (visible?.index == target.index && !restoreInterrupted) {
                    val offset = ReadingAnchor(target.key, target.fraction).offset(visible.size)
                    if (list.firstVisibleItemIndex != target.index || list.firstVisibleItemScrollOffset != offset) {
                        list.scrollToItem(target.index, offset)
                    }
                }
                if (!restoreInterrupted && visible?.index == target.index && requested != null && jumpingTo == requested) {
                    anchor = ReadingAnchor(target.key)
                    jumpingTo = null
                }
            } finally {
                restoring = false
            }
        }
    }

    private fun visibleAnchor(): ReadingAnchor? {
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex } ?: return null
        val key = row.key as? String ?: return null
        val fraction = if (row.size == 0) 0f else list.firstVisibleItemScrollOffset.toFloat() / row.size
        return ReadingAnchor(key, fraction.coerceIn(0f, 1f))
    }

    companion object {
        val Saver = listSaver<ReaderPosition, Any>(
            save = { listOf(it.anchor?.row.orEmpty(), it.anchor?.fraction ?: 0f, it.jumpingTo.orEmpty()) },
            restore = { saved ->
                ReaderPosition().apply {
                    anchor = (saved[0] as String).takeIf { it.isNotEmpty() }?.let { ReadingAnchor(it, saved[1] as Float) }
                    jumpingTo = (saved[2] as String).takeIf { it.isNotEmpty() }
                }
            },
        )
    }
}

@Composable
internal fun rememberReaderPosition(): ReaderPosition = rememberSaveable(saver = ReaderPosition.Saver) { ReaderPosition() }
