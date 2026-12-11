@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.android

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Repeat
import androidx.media3.common.VideoSize
import android.view.TextureView
import androidx.compose.material3.IconButtonDefaults
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.hanaretamae.kaede.ui.gallery.KaedeTooltip
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackActions
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackStrings
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackSpeedChoices
import com.hanaretamae.kaede.ui.gallery.GalleryVideoUnavailable
import com.hanaretamae.kaede.ui.gallery.LocalGalleryPlatformStrings
import kotlinx.coroutines.delay

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AndroidVideoPlayer(
    uri: Uri,
    fullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    playbackStrings: GalleryPlaybackStrings,
    onPlaybackOverlayVisibilityChanged: ((Boolean) -> Unit)?,
    openMediaLabel: String,
    onOpenMedia: (() -> Unit)?,
) {
    val context = LocalContext.current
    val platformStrings = LocalGalleryPlatformStrings.current
    val currentOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    var looping by remember(uri) { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }
    var videoAspectRatio by remember(player) { mutableFloatStateOf(0f) }
    var problem by remember(player) { mutableStateOf(AndroidVideoProblem.NONE) }
    var firstFrameRendered by remember(player) { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                problem = AndroidVideoProblem.PLAYBACK_FAILED
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (tracks.hasUnsupportedVideo() && problem == AndroidVideoProblem.NONE) {
                    problem = AndroidVideoProblem.PICTURE_UNSUPPORTED
                }
            }

            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspectRatio =
                        videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        }
        player.addListener(listener)
        onDispose {
            onPlaybackOverlayVisibilityChanged?.invoke(false)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, looping) {
        player.repeatMode = if (looping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    LaunchedEffect(player, speed) { player.setPlaybackSpeed(speed) }

    var playbackPositionMs by remember(player) { mutableLongStateOf(0L) }
    var playbackDurationMs by remember(player) { mutableLongStateOf(0L) }
    var isPlaying by remember(player) { mutableStateOf(false) }
    var controlsVisible by remember(player) { mutableStateOf(true) }
    var scrubFraction by remember(player) { mutableStateOf<Float?>(null) }
    var showSpeedMenu by remember(player) { mutableStateOf(false) }
    var lastInteractionAtMs by remember(player) { mutableLongStateOf(0L) }

    fun revealControls() {
        controlsVisible = true
        lastInteractionAtMs = SystemClock.elapsedRealtime()
    }

    fun seekTo(positionMs: Long) {
        val durationMs = playbackDurationMs
        val target = positionMs.coerceAtLeast(0L).let {
            if (durationMs > 0L) it.coerceAtMost(durationMs) else it
        }
        // ExoPlayer stays in STATE_ENDED after a seek unless playback is requested again.
        val ended = player.playbackState == Player.STATE_ENDED
        player.seekTo(target)
        if (ended && target < durationMs) player.play()
        playbackPositionMs = target
    }

    LaunchedEffect(fullscreen) { revealControls() }
    LaunchedEffect(player) {
        while (true) {
            val durationMs = player.duration.takeIf { it > 0L } ?: 0L
            playbackDurationMs = durationMs
            playbackPositionMs = if (
                player.playbackState == Player.STATE_ENDED && durationMs > 0L
            ) {
                durationMs
            } else {
                player.currentPosition.coerceAtLeast(0L)
            }
            isPlaying = player.isPlaying
            if (
                problem == AndroidVideoProblem.NONE && !firstFrameRendered &&
                player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO) &&
                player.currentPosition >= FIRST_FRAME_TIMEOUT_MILLIS
            ) {
                problem = AndroidVideoProblem.PICTURE_UNSUPPORTED
            }
            delay(200)
        }
    }
    LaunchedEffect(controlsVisible, isPlaying, lastInteractionAtMs, scrubFraction, showSpeedMenu) {
        if (controlsVisible && isPlaying && scrubFraction == null && !showSpeedMenu) {
            delay(PLAYER_CONTROLS_TIMEOUT_MILLIS)
            if (SystemClock.elapsedRealtime() - lastInteractionAtMs >= PLAYER_CONTROLS_TIMEOUT_MILLIS) {
                controlsVisible = false
            }
        }
    }

    val durationMs = playbackDurationMs
    val sliderValue = scrubFraction ?: if (durationMs > 0L) {
        (playbackPositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    val positionMs = scrubFraction?.let { (it * durationMs).toLong() } ?: playbackPositionMs
    val sliderState = androidx.compose.material3.rememberSliderState(value = 0f)
    if (scrubFraction == null) sliderState.value = sliderValue
    Box(
        // The first tap reveals hidden controls; a tap while they show switches between the note
        // details and the media-only view.
        modifier = Modifier.fillMaxSize().pointerInput(player) {
            detectTapGestures {
                if (controlsVisible) {
                    currentOnToggleFullscreen?.invoke()
                } else {
                    controlsVisible = true
                }
                lastInteractionAtMs = SystemClock.elapsedRealtime()
            }
        },
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val fittedWidth = if (videoAspectRatio > 0f) {
                    minOf(maxWidth, maxHeight * videoAspectRatio)
                } else {
                    maxWidth
                }
                val fittedHeight = if (videoAspectRatio > 0f) {
                    minOf(maxHeight, maxWidth / videoAspectRatio)
                } else {
                    maxHeight
                }
                // TextureView avoids the black SurfaceView hole during viewer transitions.
                AndroidView(
                    factory = { viewContext ->
                        TextureView(viewContext).also(player::setVideoTextureView)
                    },
                    update = player::setVideoTextureView,
                    onRelease = player::clearVideoTextureView,
                    modifier = Modifier.size(width = fittedWidth, height = fittedHeight),
                )
                val problemMessage = when (problem) {
                    AndroidVideoProblem.NONE -> null
                    AndroidVideoProblem.PLAYBACK_FAILED -> platformStrings.videoPlaybackFailed
                    AndroidVideoProblem.PICTURE_UNSUPPORTED ->
                        platformStrings.videoPictureUnsupported
                }
                if (problemMessage != null) {
                    GalleryVideoUnavailable(problemMessage, openMediaLabel, onOpenMedia)
                }
            }
            AnimatedVisibility(
                visible = controlsVisible,
                // The controls' space opens and closes with the spatial spring, so the fitted video
                // resizes smoothly instead of jumping when the controls leave.
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 } +
                    fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 } +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AnimatedContent(
                        targetState = showSpeedMenu,
                        transitionSpec = {
                            (fadeIn() + slideInVertically { it / 5 }) togetherWith
                                (fadeOut() + slideOutVertically { -it / 5 })
                        },
                        label = "androidPlaybackSpeedChoices",
                    ) { choosingSpeed ->
                        if (choosingSpeed) {
                            GalleryPlaybackSpeedChoices(
                                selected = speed,
                                onSelect = {
                                    speed = it
                                    showSpeedMenu = false
                                    onPlaybackOverlayVisibilityChanged?.invoke(false)
                                    revealControls()
                                },
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Slider(
                                    state = sliderState,
                                    onValueChange = {
                                        if (durationMs > 0L) {
                                            sliderState.value = it
                                            scrubFraction = it
                                            seekTo((it * durationMs).toLong())
                                            revealControls()
                                        }
                                    },
                                    onValueChangeFinished = {
                                        scrubFraction?.let { seekTo((it * durationMs).toLong()) }
                                        scrubFraction = null
                                        revealControls()
                                    },
                                    enabled = durationMs > 0L,
                                    modifier = Modifier.fillMaxWidth().height(64.dp),
                                )
                                GalleryPlaybackActions(
                                    leading = {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            KaedeTooltip(
                                                if (isPlaying) playbackStrings.pauseVideo
                                                else playbackStrings.playVideo,
                                            ) {
                                                FilledIconButton(
                                                    shapes = IconButtonDefaults.shapes(),
                                                    onClick = {
                                                        when {
                                                            isPlaying -> player.pause()
                                                            player.playbackState == Player.STATE_ENDED -> {
                                                                player.seekTo(0L)
                                                                player.play()
                                                            }
                                                            else -> player.play()
                                                        }
                                                        isPlaying = !isPlaying
                                                        revealControls()
                                                    },
                                                ) {
                                                    Icon(
                                                        if (isPlaying) {
                                                            Icons.Filled.Pause
                                                        } else {
                                                            Icons.Filled.PlayArrow
                                                        },
                                                        if (isPlaying) playbackStrings.pauseVideo
                                                        else playbackStrings.playVideo,
                                                    )
                                                }
                                            }
                                            PlaybackPill(
                                                "${playbackTimeLabel(positionMs)} / ${playbackTimeLabel(durationMs)}",
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    },
                                    trailing = {
                                        PlaybackPill(
                                            label = "${speed.toPlaybackSpeedLabel()}x",
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            onClick = {
                                                showSpeedMenu = true
                                                onPlaybackOverlayVisibilityChanged?.invoke(true)
                                                revealControls()
                                            },
                                        )
                                        KaedeTooltip(
                                            if (looping) playbackStrings.turnLoopingOff
                                            else playbackStrings.loopVideo,
                                        ) {
                                            FilledTonalIconToggleButton(
                                                checked = looping,
                                                onCheckedChange = {
                                                    looping = it
                                                    revealControls()
                                                },
                                                shapes = IconButtonDefaults.toggleableShapes(),
                                                colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    checkedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                    checkedContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                                ),
                                            ) {
                                                Icon(
                                                    Icons.Filled.Repeat,
                                                    if (looping) playbackStrings.loopOn
                                                    else playbackStrings.loopOff,
                                                )
                                            }
                                        }
                                        KaedeTooltip(
                                            if (muted) playbackStrings.unmuteVideo
                                            else playbackStrings.muteVideo,
                                        ) {
                                            FilledTonalIconToggleButton(
                                                checked = !muted,
                                                onCheckedChange = {
                                                    muted = !it
                                                    revealControls()
                                                },
                                                shapes = IconButtonDefaults.toggleableShapes(),
                                                colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                ),
                                            ) {
                                                Icon(
                                                    if (muted) {
                                                        Icons.AutoMirrored.Filled.VolumeOff
                                                    } else {
                                                        Icons.AutoMirrored.Filled.VolumeUp
                                                    },
                                                    if (muted) playbackStrings.unmuteVideo
                                                    else playbackStrings.muteVideo,
                                                )
                                            }
                                        }
                                        onToggleFullscreen?.let { toggle ->
                                            KaedeTooltip(
                                                if (fullscreen) playbackStrings.exitFullScreen
                                                else playbackStrings.fullScreen,
                                            ) {
                                                FilledTonalIconButton(
                                                    shapes = IconButtonDefaults.shapes(),
                                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    ),
                                                    onClick = {
                                                        toggle()
                                                        revealControls()
                                                    },
                                                ) {
                                                    Icon(
                                                        if (fullscreen) {
                                                            Icons.Filled.FullscreenExit
                                                        } else {
                                                            Icons.Filled.Fullscreen
                                                        },
                                                        if (fullscreen) playbackStrings.exitFullScreen
                                                        else playbackStrings.fullScreen,
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaybackPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: (() -> Unit)? = null,
) {
    val content: @Composable () -> Unit = {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
        )
    }
    if (onClick == null) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            content = content,
        )
    } else {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            content = content,
        )
    }
}

internal val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
internal const val PLAYER_CONTROLS_TIMEOUT_MILLIS = 3_500L

/** Why the player cannot show a video, if it cannot. */
private enum class AndroidVideoProblem { NONE, PLAYBACK_FAILED, PICTURE_UNSUPPORTED }

/** Whether the media has a video track that no decoder on the device supports. */
private fun Tracks.hasUnsupportedVideo(): Boolean =
    containsType(C.TRACK_TYPE_VIDEO) &&
        !isTypeSupported(C.TRACK_TYPE_VIDEO, /* allowExceedsCapabilities = */ true)

/**
 * Some decoders accept a video format and then fail on every frame without reporting an error,
 * so the audio plays over a black picture. Playback past this position without a single frame
 * shown is treated as an unsupported picture.
 */
private const val FIRST_FRAME_TIMEOUT_MILLIS = 2_000L

internal fun Float.toPlaybackSpeedLabel(): String =
    if (this * 10f % 1f == 0f) "%.1f".format(this) else "%.2f".format(this)

internal fun playbackTimeLabel(positionMs: Long): String {
    val totalSeconds = (positionMs.coerceAtLeast(0L) / 1_000L).toInt()
    val seconds = totalSeconds % 60
    val minutes = totalSeconds / 60 % 60
    val hours = totalSeconds / 3_600
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
