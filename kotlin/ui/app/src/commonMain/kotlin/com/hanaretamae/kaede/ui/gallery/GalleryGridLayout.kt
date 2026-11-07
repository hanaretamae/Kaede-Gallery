@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.MutatePriority
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs
import kotlin.math.floor

internal const val GALLERY_GRID_MIN_CELL_WIDTH_DP = 200f
internal const val GALLERY_GRID_HORIZONTAL_PADDING_DP = 24f
internal const val GALLERY_GRID_SPACING_DP = 12f
internal const val GALLERY_GRID_MINIMUM_COLUMN_COUNT = 2
internal const val GALLERY_SCROLLBAR_HIDE_DELAY_MILLIS = 900L

internal fun galleryAdaptiveColumnCount(
    availableWidthDp: Float,
    minimumCellWidthDp: Float = GALLERY_GRID_MIN_CELL_WIDTH_DP,
): Int {
    if (
        !availableWidthDp.isFinite() ||
        availableWidthDp <= 0f ||
        !minimumCellWidthDp.isFinite() ||
        minimumCellWidthDp <= 0f
    ) {
        return GALLERY_GRID_MINIMUM_COLUMN_COUNT
    }
    val availableGridWidth = availableWidthDp - GALLERY_GRID_HORIZONTAL_PADDING_DP
    val count = floor(
        (availableGridWidth + GALLERY_GRID_SPACING_DP) /
            (minimumCellWidthDp + GALLERY_GRID_SPACING_DP),
    ).toInt()
    return count.coerceAtLeast(GALLERY_GRID_MINIMUM_COLUMN_COUNT)
}

internal fun Modifier.directVerticalDragScroll(
    gridState: LazyGridState,
    flingBehavior: FlingBehavior,
): Modifier = pointerInput(gridState, flingBehavior) {
    coroutineScope {
        var flingJob: Job? = null
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial,
            )
            flingJob?.cancel()
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)
            var previousPosition = down.position
            var dragging = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                val totalDelta = change.position - down.position
                val verticalDragStarted =
                    abs(totalDelta.y) > viewConfiguration.touchSlop &&
                        abs(totalDelta.y) > abs(totalDelta.x)
                if (change.pressed && !dragging && verticalDragStarted) {
                    dragging = true
                }
                if (change.pressed && dragging) {
                    val deltaY = change.position.y - previousPosition.y
                    change.consume()
                    gridState.dispatchRawDelta(-deltaY)
                }
                previousPosition = change.position
                if (!change.pressed) {
                    val velocity = -velocityTracker.calculateVelocity().y
                    if (dragging && velocity.isFinite() && velocity != 0f) {
                        flingJob = launch {
                            gridState.scroll(MutatePriority.Default) {
                                with(flingBehavior) { performFling(velocity) }
                            }
                        }
                    }
                    break
                }
            }
        }
    }
}
internal fun galleryScrollbarFraction(currentPosition: Long, lastPosition: Long): Float =
    galleryScrollbarFraction(currentPosition, lastPosition, 0f, 1)

internal fun galleryScrollbarFraction(
    currentPosition: Long,
    lastPosition: Long,
    scrollOffsetFraction: Float,
    itemsPerRow: Int,
): Float =
    ((currentPosition.toDouble() +
        scrollOffsetFraction.coerceIn(0f, 1f).toDouble() * itemsPerRow.coerceAtLeast(1)) /
        lastPosition.coerceAtLeast(1L).toDouble())
        .toFloat()
        .coerceIn(0f, 1f)

internal fun galleryScrollbarPosition(
    fraction: Float,
    totalItems: Long,
    visibleItems: Int,
    itemsPerRow: Int = 1,
    visibleRows: Int = visibleItems,
): Long {
    val columnCount = itemsPerRow.coerceAtLeast(1)
    val totalRows = if (totalItems == 0L) {
        0L
    } else {
        (totalItems - 1) / columnCount + 1
    }
    val lastRow = (totalRows - visibleRows.coerceAtLeast(0)).coerceAtLeast(0L)
    val maximumPosition = (totalItems - 1).coerceAtLeast(0L)
    val lastPosition = if (lastRow > maximumPosition / columnCount) {
        maximumPosition
    } else {
        lastRow * columnCount
    }
    return (
        fraction.coerceIn(0f, 1f).toDouble() * lastPosition.toDouble()
        ).toLong()
}
internal fun galleryVisibleRange(
    pageOffset: Long,
    entryCount: Int,
    totalCount: Long,
    visibleItemIndex: Int,
    pageSize: Int,
): LongRange? {
    if (pageOffset < 0 || entryCount <= 0 || totalCount < 0 || pageSize <= 0) return null
    val itemIndex = visibleItemIndex.coerceIn(0, entryCount - 1)
    val absoluteIndex = pageOffset + itemIndex
    val pageStart = absoluteIndex / pageSize * pageSize
    val first = pageStart + 1
    val last = minOf(pageStart + pageSize, totalCount)
    return if (first <= last) first..last else null
}
