package com.hanaretamae.kaede.ui.gallery

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** Whether the destination transition is currently driven by a predictive back gesture. */
@Stable
internal class PredictiveBackPreview {
    var active by mutableStateOf(false)
        internal set

    /** `1` for a left-edge swipe and `-1` for a right-edge swipe. */
    var edgeSign by mutableFloatStateOf(1f)
        internal set
}

internal class PredictiveBackTransition<T>(
    val transition: Transition<T>,
    val preview: PredictiveBackPreview,
)

/**
 * Drives navigation between destinations with a seekable transition.
 *
 * While a back gesture is in progress ([progress] is non-zero, negative for a right-edge swipe)
 * and [backTarget] is not null, the transition seeks toward [backTarget] so the destination
 * behind is drawn while the current one follows the gesture. When Back commits, the caller
 * changes [current] to [backTarget] and the transition finishes from the gesture position; when
 * the gesture is cancelled (progress returns to zero without a destination change), it animates
 * back to [current]. Other destination changes use the normal transition.
 */
@Composable
internal fun <T> rememberPredictiveBackTransition(
    current: T,
    backTarget: T?,
    progress: Float,
    label: String,
): PredictiveBackTransition<T> {
    val state = remember { SeekableTransitionState(current) }
    val preview = remember { PredictiveBackPreview() }
    val transition = rememberTransition(state, label)
    val latestCurrent = rememberUpdatedState(current)
    val latestBackTarget = rememberUpdatedState(backTarget)
    val latestProgress = rememberUpdatedState(progress)
    LaunchedEffect(state) {
        snapshotFlow { Triple(latestCurrent.value, latestBackTarget.value, latestProgress.value) }
            .collectLatest { (destination, back, gesture) ->
                val previewing = gesture != 0f && back != null && back != destination &&
                    state.currentState == destination
                when {
                    previewing -> {
                        if (!preview.active || state.targetState != back) {
                            preview.edgeSign = sign(gesture)
                            preview.active = true
                        }
                        state.seekTo(
                            PredictiveBackPreviewFraction * abs(gesture).coerceIn(0f, 1f),
                            back,
                        )
                    }
                    state.currentState == destination && state.targetState == destination -> {
                        preview.active = false
                    }
                    state.currentState == destination -> {
                        // Cancelled: seek back to the start, then drop the destination behind.
                        // Animating to the current state instead would reverse the transition
                        // and restack its contents.
                        coroutineScope {
                            animate(
                                initialValue = state.fraction,
                                targetValue = 0f,
                                animationSpec = PredictiveBackCancelSpec,
                            ) { value, _ -> launch { state.seekTo(value.coerceIn(0f, 1f)) } }
                        }
                        state.snapTo(destination)
                        preview.active = false
                    }
                    else -> {
                        // A committed back gesture finishes its transition from the gesture
                        // position; any other change starts a normal one.
                        val committed = preview.active && state.targetState == destination
                        if (!committed) preview.active = false
                        state.animateTo(
                            destination,
                            if (committed) PredictiveBackCommitSpec else null,
                        )
                        preview.active = false
                    }
                }
            }
    }
    return remember(transition, preview) { PredictiveBackTransition(transition, preview) }
}

/**
 * The content transform used while [preview] is active: the destination behind is drawn
 * underneath and the current one stays on top, both animated by [predictiveBackPage].
 */
internal fun <T> AnimatedContentTransitionScope<T>.predictiveBackContentTransform(): ContentTransform =
    (EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished using null).apply {
        targetContentZIndex = -1f
    }

/**
 * Applies the Material 3 Expressive full-screen predictive-back motion to a destination.
 *
 * The destination that Back leaves scales down to 90%, shifts away from the swipe edge by at
 * most `width / 20 - 8dp`, and rounds its corners while the gesture is in progress; after Back
 * commits it fades out during the first fifth of the commit motion. The destination behind
 * starts offset toward the swipe edge under a scrim and settles into place as the scrim fades
 * once Back commits. Content that is not part of a predictive back gesture is not affected.
 */
@Composable
internal fun AnimatedVisibilityScope.predictiveBackPage(preview: PredictiveBackPreview): Modifier {
    // 0 at rest; 1 when the leaving destination has exited or before the one behind enters.
    val offset by transition.animateFloat(
        transitionSpec = {
            if (preview.active) {
                tween(PredictiveBackDurationMillis, easing = LinearEasing)
            } else {
                snap()
            }
        },
        label = "predictive-back-page",
    ) { state -> if (state == EnterExitState.Visible) 0f else 1f }
    val scrimAlpha = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        PredictiveBackScrimAlphaDark
    } else {
        PredictiveBackScrimAlphaLight
    }
    return Modifier
        .graphicsLayer {
            if (!preview.active) return@graphicsLayer
            if (transition.targetState == EnterExitState.PostExit) {
                val gesture = (offset / PredictiveBackPreviewFraction).coerceIn(0f, 1f)
                val scale = 1f - PredictiveBackScaleReduction * gesture
                scaleX = scale
                scaleY = scale
                val maxShift = (size.width / 20f - 8.dp.toPx()).coerceAtLeast(0f)
                translationX = maxShift * gesture * preview.edgeSign
                shape = RoundedCornerShape(PredictiveBackCornerRadius * gesture)
                clip = true
                alpha = (1f - PredictiveBackExitFadeSpeed * commitProgress(offset))
                    .coerceAtLeast(0f)
            } else {
                translationX = -PredictiveBackEnterParallax.toPx() * preview.edgeSign * offset
            }
        }
        .drawWithContent {
            drawContent()
            if (preview.active && transition.targetState != EnterExitState.PostExit) {
                val alpha = scrimAlpha * (1f - commitProgress(1f - offset))
                if (alpha > 0f) drawRect(Color.Black, alpha = alpha)
            }
        }
}

/** Progress of the commit motion at transition [fraction]; `0` while the gesture is live. */
private fun commitProgress(fraction: Float): Float =
    ((fraction - PredictiveBackPreviewFraction) / (1f - PredictiveBackPreviewFraction))
        .coerceIn(0f, 1f)

/** Total duration of a gesture-driven back transition; the preview covers its first part. */
internal const val PredictiveBackDurationMillis = 400
private const val PredictiveBackPreviewFraction = 0.5f
private const val PredictiveBackScaleReduction = 0.1f
private const val PredictiveBackExitFadeSpeed = 5f
private const val PredictiveBackScrimAlphaLight = 0.2f
private const val PredictiveBackScrimAlphaDark = 0.8f
private val PredictiveBackCornerRadius = 28.dp
private val PredictiveBackEnterParallax = 96.dp

/** Finishes a committed back gesture from its position with emphasized easing. */
private val PredictiveBackCommitSpec: FiniteAnimationSpec<Float> = tween(
    durationMillis = 450,
    easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f),
)

/** Returns a cancelled gesture to rest without overshooting. */
private val PredictiveBackCancelSpec: FiniteAnimationSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 1_400f,
)
