package com.hanaretamae.kaede.ui.gallery

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
                        // Cancelled: seek back to the start over the elapsed preview time, then
                        // drop the destination behind. Animating to the current state instead
                        // would reverse the transition and restack its contents.
                        coroutineScope {
                            animate(
                                initialValue = state.fraction,
                                targetValue = 0f,
                                animationSpec = tween(
                                    (state.fraction * PredictiveBackDurationMillis).toInt(),
                                    easing = LinearEasing,
                                ),
                            ) { value, _ -> launch { state.seekTo(value) } }
                        }
                        state.snapTo(destination)
                        preview.active = false
                    }
                    else -> {
                        // A committed back gesture continues its transition; any other change
                        // starts a normal one.
                        if (state.targetState != destination) preview.active = false
                        state.animateTo(destination)
                        preview.active = false
                    }
                }
            }
    }
    return remember(transition, preview) { PredictiveBackTransition(transition, preview) }
}

/**
 * The content transform used while [preview] is active: the destination behind is shown as is
 * and the current destination stays on top, animated by [predictiveBackExit].
 */
internal fun <T> AnimatedContentTransitionScope<T>.predictiveBackContentTransform(): ContentTransform =
    (EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished using null).apply {
        targetContentZIndex = -1f
    }

/**
 * Applies Material's full-screen predictive-back preview to the destination that Back leaves:
 * during the gesture it scales down to 90% and shifts away from the swipe edge by at most
 * `width / 20 - 8dp`; after Back commits it fades out. Content that is not leaving through a
 * predictive back gesture is not affected.
 */
@Composable
internal fun AnimatedVisibilityScope.predictiveBackExit(preview: PredictiveBackPreview): Modifier {
    val exitFraction by transition.animateFloat(
        transitionSpec = {
            if (preview.active) {
                tween(PredictiveBackDurationMillis, easing = LinearEasing)
            } else {
                snap()
            }
        },
        label = "predictive-back-exit",
    ) { state -> if (state == EnterExitState.PostExit && preview.active) 1f else 0f }
    return Modifier.graphicsLayer {
        if (!preview.active) return@graphicsLayer
        val fraction = exitFraction
        val gesture = (fraction / PredictiveBackPreviewFraction).coerceIn(0f, 1f)
        val scale = 1f - PredictiveBackScaleReduction * gesture
        scaleX = scale
        scaleY = scale
        val maxShift = (size.width / 20f - 8.dp.toPx()).coerceAtLeast(0f)
        translationX = maxShift * gesture * preview.edgeSign
        alpha = if (fraction <= PredictiveBackPreviewFraction) {
            1f
        } else {
            1f - (fraction - PredictiveBackPreviewFraction) / (1f - PredictiveBackPreviewFraction)
        }
    }
}

/** Total duration of a gesture-driven back transition; the preview covers its first part. */
internal const val PredictiveBackDurationMillis = 400
private const val PredictiveBackPreviewFraction = 0.5f
private const val PredictiveBackScaleReduction = 0.1f
