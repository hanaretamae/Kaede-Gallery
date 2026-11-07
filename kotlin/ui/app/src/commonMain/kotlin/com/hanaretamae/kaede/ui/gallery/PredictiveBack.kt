@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Follows a platform back-gesture progress in `-1..1` (negative for a right-edge swipe) and,
 * when the gesture is cancelled or committed (progress returns to zero), animates back to rest
 * instead of snapping.
 */
@Composable
internal fun rememberPredictiveBackProgress(progress: Float): State<Float> {
    val animated = remember { Animatable(0f) }
    val motion = MaterialTheme.motionScheme
    LaunchedEffect(progress) {
        if (progress == 0f) {
            animated.animateTo(0f, motion.fastSpatialSpec())
        } else {
            animated.snapTo(progress.coerceIn(-1f, 1f))
        }
    }
    return animated.asState()
}

/**
 * Material predictive-back preview for a full-screen surface: the surface scales down to 90%
 * and shifts toward the side opposite the swipe edge, limited to `width / 20 - 8dp`. The
 * progress is read during the draw phase so gesture frames do not recompose the content.
 */
internal fun Modifier.predictiveBackTransform(progress: () -> Float): Modifier = graphicsLayer {
    val value = progress().coerceIn(-1f, 1f)
    val amount = abs(value)
    val scale = 1f - PREDICTIVE_BACK_SCALE_REDUCTION * amount
    scaleX = scale
    scaleY = scale
    val maxShift = (size.width / 20f - 8.dp.toPx()).coerceAtLeast(0f)
    translationX = maxShift * value
}

private const val PREDICTIVE_BACK_SCALE_REDUCTION = 0.1f
