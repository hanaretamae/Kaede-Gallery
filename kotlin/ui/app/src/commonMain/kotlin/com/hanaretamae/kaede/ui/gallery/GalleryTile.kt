@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.model.GalleryEntry
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.model.MediaSummary
import com.hanaretamae.kaede.core.model.NoteSummary

@Composable
internal fun GalleryNumberBadge(content: @Composable RowScope.() -> Unit) {
    Badge(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        content = content,
    )
}

@Composable
internal fun GalleryTile(
    modifier: Modifier = Modifier,
    entry: GalleryEntry,
    strings: GalleryStrings,
    position: Long,
    showPosition: Boolean,
    showCounts: Boolean,
    showMissingMediaIcon: Boolean,
    galleryThumbnail: @Composable (MediaId, Boolean, Boolean) -> Unit,
    isVisible: Boolean,
    highlighted: Boolean,
    highlightRevision: Int,
    onClick: () -> Unit,
) {
    val blinkSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val blinkAlpha = remember { Animatable(0f) }
    LaunchedEffect(highlighted, highlightRevision) {
        if (highlighted) {
            blinkAlpha.snapTo(0f)
            repeat(2) {
                blinkAlpha.animateTo(1f, blinkSpec)
                blinkAlpha.animateTo(0f, blinkSpec)
            }
        } else {
            blinkAlpha.snapTo(0f)
        }
    }
    val shape = MaterialTheme.shapes.large
    Card(
        modifier = modifier
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
            .border(
                width = 2.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = blinkAlpha.value),
                shape = shape,
            ),
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.primaryContainer,
                blinkAlpha.value,
            ),
        ),
        shape = shape,
    ) {
        val (mediaId, isVideo, mediaCount, memoCount, relatedCount, exists) = when (entry) {
            is NoteSummary -> GalleryTileData(
                mediaId = entry.representativeMediaId,
                isVideo = entry.representativeMediaIsVideo,
                mediaCount = entry.mediaCount,
                memoCount = entry.memoCount,
                relatedCount = entry.relatedCount,
                exists = entry.representativeMediaExists,
            )
            is MediaSummary -> GalleryTileData(
                mediaId = entry.id,
                isVideo = entry.isVideo,
                mediaCount = entry.mediaCount,
                memoCount = entry.memoCount,
                relatedCount = entry.relatedCount,
                exists = entry.exists,
            )
        }
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center,
        ) {
            if (mediaId != null && exists) {
                galleryThumbnail(mediaId, isVideo, isVisible)
            } else if (showMissingMediaIcon || mediaId == null) {
                Icon(
                    imageVector = if (isVideo) Icons.Filled.VideoLibrary else Icons.Filled.Image,
                    contentDescription = if (isVideo) strings.video else strings.image,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp),
                )
            }
            if (showPosition) {
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = position.toString(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (isVideo) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiary,
                ) {
                    Icon(
                        imageVector = Icons.Filled.VideoLibrary,
                        contentDescription = strings.video,
                        tint = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.padding(10.dp).size(24.dp),
                    )
                }
            }
            if (showCounts) {
                Row(
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (mediaCount > 1) {
                        GalleryCountBadge(Icons.Filled.Collections, mediaCount, strings.image)
                    }
                    if (memoCount > 0) {
                        GalleryCountBadge(
                            Icons.AutoMirrored.Filled.StickyNote2,
                            memoCount,
                            strings.notes,
                        )
                    }
                    if (relatedCount > 0) {
                        GalleryCountBadge(Icons.Filled.Link, relatedCount, strings.filters)
                    }
                }
            }
        }
    }
}

internal data class GalleryTileData(
    val mediaId: MediaId?,
    val isVideo: Boolean,
    val mediaCount: Long,
    val memoCount: Long,
    val relatedCount: Long,
    val exists: Boolean,
)

@Composable
internal fun GalleryCountBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: Long,
    description: String,
) {
    BadgedBox(badge = { GalleryNumberBadge { Text(count.toString()) } }) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(7.dp).size(18.dp),
            )
        }
    }
}

/** Keys tiles by index revision so a rebuilt index cannot reuse a tile remembered for another entry. */
internal fun GalleryEntry.stableKey(indexRevision: Long): String = when (this) {
    is NoteSummary -> "$indexRevision:note:${id.value}"
    is MediaSummary -> "$indexRevision:media:${id.value}"
}
