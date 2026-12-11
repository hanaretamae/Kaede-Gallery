@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay

/** Loads that finish within this time show no loading indicator at all. */
const val GALLERY_MEDIA_LOADING_INDICATOR_DELAY_MILLIS = 300L

/**
 * A viewer media loading indicator. It stays hidden for short loads, so switching between
 * media that decode quickly does not flash it, then grows and fades in.
 */
@Composable
fun GalleryMediaLoadingIndicator(modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(GALLERY_MEDIA_LOADING_INDICATOR_DELAY_MILLIS)
        visible = true
    }
    val motionScheme = MaterialTheme.motionScheme
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(motionScheme.defaultEffectsSpec()) +
                scaleIn(motionScheme.defaultSpatialSpec(), initialScale = 0.6f),
        ) {
            LoadingIndicator(Modifier.testTag(GALLERY_MEDIA_LOADING_INDICATOR_TAG))
        }
    }
}

const val GALLERY_MEDIA_LOADING_INDICATOR_TAG = "gallery-media-loading-indicator"

/** What a viewer media slot shows while its media loads. */
enum class GalleryMediaPhase { Blank, Loading, Shown, Unavailable }

/**
 * Cross-fades a viewer media slot between its [GalleryMediaPhase]s, so a loaded image fades in
 * over the loading indicator instead of replacing it at once. Changes within a phase, such as a
 * preview giving way to the full image, are not animated.
 */
@Composable
fun GalleryMediaPhaseCrossfade(
    phase: GalleryMediaPhase,
    modifier: Modifier = Modifier,
    content: @Composable (GalleryMediaPhase) -> Unit,
) {
    Crossfade(
        targetState = phase,
        modifier = modifier,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "galleryMediaPhase",
        content = content,
    )
}
