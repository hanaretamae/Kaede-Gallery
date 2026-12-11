@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.ScrollState

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlin.math.abs
import com.hanaretamae.kaede.core.settings.GalleryTagDisplayPrefixesCodec
import com.hanaretamae.kaede.core.settings.isGalleryTagDisplayed

internal fun galleryCanSetWallpaper(location: String?, isVideo: Boolean): Boolean {
    if (isVideo || location == null) return false
    val normalized = location.lowercase().substringBefore('?').substringBefore('#')
    return listOf(".jpg", ".jpeg", ".png", ".webp", ".bmp", ".gif")
        .any(normalized::endsWith)
}

internal fun nextImageScale(current: Float, zoom: Float): Float =
    (current * zoom).coerceIn(1f, 5f)

internal fun galleryViewerZoomOffset(
    offset: Offset,
    focusFromCenter: Offset,
    oldScale: Float,
    newScale: Float,
    pan: Offset = Offset.Zero,
): Offset = if (newScale == 1f) {
    Offset.Zero
} else {
    focusFromCenter - (focusFromCenter - offset) * (newScale / oldScale) + pan
}

internal enum class GalleryViewerSwipeDirection {
    PREVIOUS,
    NEXT,
}

internal fun galleryViewerSwipeDirection(
    horizontalOffsetPx: Float,
    verticalOffsetPx: Float,
    touchSlopPx: Float,
    swipeThresholdPx: Float,
    imageZoomed: Boolean,
): GalleryViewerSwipeDirection? {
    if (
        imageZoomed ||
        abs(horizontalOffsetPx) < swipeThresholdPx ||
        abs(horizontalOffsetPx) <= touchSlopPx ||
        abs(horizontalOffsetPx) <= abs(verticalOffsetPx)
    ) {
        return null
    }

    return if (horizontalOffsetPx < 0) {
        GalleryViewerSwipeDirection.NEXT
    } else {
        GalleryViewerSwipeDirection.PREVIOUS
    }
}

/**
 * Compose reports scrolling right as a positive horizontal delta on every platform. Scrolling right
 * shows the next media, as a leftward touch swipe does: with natural scrolling, moving two fingers
 * to the left scrolls right, and tilting a mouse wheel right also scrolls right.
 */
internal fun galleryViewerTrackpadSwipeDirection(
    horizontalScrollPx: Float,
    thresholdPx: Float,
    imageZoomed: Boolean,
): GalleryViewerSwipeDirection? {
    if (imageZoomed || abs(horizontalScrollPx) < thresholdPx) return null
    return if (horizontalScrollPx > 0f) {
        GalleryViewerSwipeDirection.NEXT
    } else {
        GalleryViewerSwipeDirection.PREVIOUS
    }
}

internal fun isGalleryViewerWebUrl(value: String): Boolean {
    val separator = value.indexOf("://")
    if (separator <= 0) return false
    val scheme = value.substring(0, separator).lowercase()
    if (scheme != "http" && scheme != "https") return false
    val authority = value.substring(separator + 3).substringBeforeAny('/', '?', '#')
    if (authority.isEmpty() || '@' in authority) return false
    val host = authority.substringBefore(':').lowercase()
    val port = authority.substringAfter(':', "")
    val portNumber = port.toIntOrNull()
    if (':' in authority &&
        (port.isEmpty() || port.any { !it.isDigit() } || portNumber == null || portNumber !in 1..65535)
    ) {
        return false
    }
    if (host.isEmpty() || !host.split('.').all { label ->
            label.isNotEmpty() &&
                label.first().isLetterOrDigit() &&
                label.last().isLetterOrDigit() &&
                label.all { it.isLetterOrDigit() || it == '-' }
        }
    ) {
        return false
    }
    return value.none(Char::isWhitespace)
}

internal fun galleryViewerTitle(notePath: String, fallbackTitle: String): String {
    val basename = notePath.substringAfterLast('/')
    val filename = basename.substringBeforeLast('.', basename)
    val separator = filename.indexOf("-on-X-")
    return if (separator >= 0 && separator + 6 < filename.length) {
        filename.substring(separator + 6)
    } else {
        fallbackTitle
    }
}

internal fun galleryViewerAuthorProfileUrl(
    authorUrl: String?,
    postUrl: String?,
): String? {
    authorUrl?.takeIf(::isGalleryViewerWebUrl)?.let { return it }
    val url = postUrl?.takeIf(::isGalleryViewerWebUrl) ?: return null
    val schemeSeparator = url.indexOf("://")
    val host = url.substring(schemeSeparator + 3)
        .substringBeforeAny('/', '?', '#')
        .substringBefore(':')
        .lowercase()
    if (host !in setOf("x.com", "www.x.com", "twitter.com", "www.twitter.com")) return null
    val path = url.substring(schemeSeparator + 3)
        .substringAfter('/', "")
        .substringBeforeAny('?', '#')
    val segments = path.split('/')
    if (segments.size < 3 || segments[1] != "status") return null
    val username = segments[0]
    if (username.isEmpty() || username.any { !it.isLetterOrDigit() && it != '_' }) return null
    return "https://x.com/$username"
}

internal fun galleryViewerAuthor(
    notePath: String,
    author: String?,
    profileUrl: String?,
): String? {
    author?.takeIf(String::isNotBlank)?.let { return it }
    if (profileUrl != null) {
        val profilePath = profileUrl.substringAfter("://")
            .substringAfter('/', "")
            .substringBeforeAny('?', '#')
        val username = profilePath.substringBefore('/').takeIf(String::isNotEmpty)
        if (username != null) return "@$username"
    }
    val basename = notePath.substringAfterLast('/')
    val filename = basename.substringBeforeLast('.', basename)
    val separator = filename.indexOf("-on-X-")
    return filename.takeIf { separator > 0 }?.substring(0, separator)
}

internal fun String.substringBeforeAny(vararg delimiters: Char): String {
    val end = delimiters.map { indexOf(it) }.filter { it >= 0 }.minOrNull() ?: length
    return substring(0, end)
}

internal fun galleryViewerVisibleTags(
    tags: List<String>,
    hiddenPrefixes: List<String>,
): List<String> = tags.filter { tag ->
    isGalleryTagDisplayed(
        tag,
        includedPrefixes = GalleryTagDisplayPrefixesCodec.DEFAULT_INCLUDED,
        hiddenPrefixes = hiddenPrefixes,
    )
}.sortedWith(compareBy<String> { it.lowercase() }.thenBy { it })

internal fun galleryViewerCanForwardMediaVerticalScroll(
    detailsVisible: Boolean,
    fullscreen: Boolean,
    isVideo: Boolean,
    imageZoomed: Boolean,
): Boolean = detailsVisible && !fullscreen && !isVideo && !imageZoomed

@Composable
internal fun Modifier.viewerDetailsPanelExpansion(
    enabled: Boolean,
    scrollState: ScrollState,
    panelExpansion: MutableFloatState,
    expandDistancePx: Float,
): Modifier {
    val connection = remember(enabled, scrollState, panelExpansion, expandDistancePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabled || abs(available.y) <= abs(available.x)) return Offset.Zero
                val expanding = available.y < 0f
                if (expanding && scrollState.maxValue == 0 && panelExpansion.floatValue == 0f) {
                    return Offset.Zero
                }
                if (!expanding && scrollState.canScrollBackward) return Offset.Zero
                val previous = panelExpansion.floatValue
                val next = galleryViewerPanelExpansion(
                    currentExpansionPx = previous,
                    availableScrollPx = -available.y,
                    maxExpansionPx = expandDistancePx,
                )
                panelExpansion.floatValue = next
                return Offset(0f, previous - next)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (
                    !enabled ||
                    abs(available.y) <= abs(available.x) ||
                    available.y <= 0f ||
                    scrollState.canScrollBackward
                ) {
                    return Offset.Zero
                }
                val previous = panelExpansion.floatValue
                val next = galleryViewerPanelExpansion(
                    currentExpansionPx = previous,
                    availableScrollPx = -available.y,
                    maxExpansionPx = expandDistancePx,
                )
                panelExpansion.floatValue = next
                return Offset(0f, previous - next)
            }
        }
    }
    return nestedScroll(connection)
}

internal fun galleryViewerDetailsPanelFraction(
    scrollOffsetPx: Int,
    expandDistancePx: Float = 220f,
): Float {
    val baseFraction = 0.4f
    val maximumFraction = 0.9f
    val expansion = (scrollOffsetPx / expandDistancePx).coerceIn(0f, 1f)
    return baseFraction + (maximumFraction - baseFraction) * expansion
}

internal fun galleryViewerPanelExpansion(
    currentExpansionPx: Float,
    availableScrollPx: Float,
    maxExpansionPx: Float,
): Float = (currentExpansionPx + availableScrollPx).coerceIn(0f, maxExpansionPx)

internal data class GalleryViewerPresentationState(
    val detailsVisible: Boolean = false,
    val fullscreen: Boolean = false,
) {
    fun toggleMedia(): GalleryViewerPresentationState =
        if (fullscreen || !detailsVisible) {
            copy(detailsVisible = true, fullscreen = false)
        } else {
            copy(detailsVisible = false)
        }

    fun enterFullscreen(): GalleryViewerPresentationState =
        copy(detailsVisible = false, fullscreen = true)

    fun exitFullscreen(): GalleryViewerPresentationState =
        copy(detailsVisible = true, fullscreen = false)
}

internal fun galleryViewerShouldReturnToDetails(
    detailsVisible: Boolean,
): Boolean = !detailsVisible
