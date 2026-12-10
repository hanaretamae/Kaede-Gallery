@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.desktop

import com.hanaretamae.kaede.ui.gallery.LocalGalleryPlatformStrings
import com.hanaretamae.kaede.ui.gallery.GalleryPlatformStrings
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.rememberUpdatedState
import io.github.kdroidfilter.composemediaplayer.linux.LinuxVideoPlayerSurface
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.application

import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.rust.ThumbnailLoadPriority
import com.hanaretamae.kaede.ui.gallery.GalleryViewerMediaState
import com.hanaretamae.kaede.ui.gallery.KaedeTooltip
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackActions
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackHiddenActions
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackStrings
import com.hanaretamae.kaede.ui.gallery.EnglishGalleryPlaybackStrings
import com.hanaretamae.kaede.ui.gallery.GalleryPlaybackSpeedChoices
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

@Composable
internal fun DesktopMediaContent(
    repository: GalleryRepository,
    mediaState: GalleryViewerMediaState,
) {
    if (mediaState.media.isVideo && mediaState.locationLoading) {
        LoadingIndicator()
        return
    }
    if (mediaState.media.isVideo && mediaState.location == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(mediaState.unavailableLabel, color = Color.White)
        }
        return
    }
    val platformStrings = LocalGalleryPlatformStrings.current
    if (mediaState.media.isVideo) {
        if (desktopVideoUsesGStreamer()) {
            GStreamerVideoContent(mediaState, platformStrings.videoUnavailable)
        } else {
            MpvVideoContent(mediaState, platformStrings)
        }
        return
    }
    if (mediaState.locationLoading) {
        LoadingIndicator()
        return
    }
    val viewerImage = remember(repository, mediaState.media.id) {
        mutableStateOf(
            DesktopImageState(bitmap = DesktopImageMemoryCache.preview(mediaState.media.id)),
        )
    }
    val imageState by viewerImage
    // Size the full image will be shown at; the grid preview is drawn at this size so the
    // viewer does not jump from the thumbnail's size to the full image's size.
    var finalImageSize by remember(repository, mediaState.media.id) {
        mutableStateOf<IntSize?>(null)
    }
    var finalImageSizeResolved by remember(repository, mediaState.media.id) {
        mutableStateOf(false)
    }
    LaunchedEffect(repository, mediaState.media.id) {
        delay(VIEWER_PREVIEW_SIZE_WAIT_MILLIS)
        finalImageSizeResolved = true
    }
    LaunchedEffect(repository, mediaState.media.id, mediaState.location) {
        if (mediaState.location == null) {
            viewerImage.value = viewerImage.value.copy(error = mediaState.unavailableLabel)
            finalImageSizeResolved = true
            return@LaunchedEffect
        }
        val cachedImage = DesktopImageMemoryCache.get(
            mediaState.media.id,
            DESKTOP_VIEWER_IMAGE_SIZE,
        )
        if (cachedImage != null) {
            viewerImage.value = DesktopImageState(bitmap = cachedImage)
            finalImageSize = IntSize(cachedImage.width, cachedImage.height)
            finalImageSizeResolved = true
            return@LaunchedEffect
        }
        if (viewerImage.value.bitmap != null) {
            finalImageSize = withContext(Dispatchers.IO) {
                readDesktopViewerImageSize(mediaState.location, DESKTOP_VIEWER_IMAGE_SIZE)
            }
            finalImageSizeResolved = true
        }
        val preview = viewerImage.value.bitmap
        val loaded = DesktopImageMemoryCache.load(
            mediaState.media.id,
            DESKTOP_VIEWER_IMAGE_SIZE,
            ThumbnailLoadPriority.INTERACTIVE,
        ) {
            withContext(Dispatchers.IO) {
                val bitmap = decodeDesktopViewerImage(
                    mediaState.location,
                    DESKTOP_VIEWER_IMAGE_SIZE,
                )
                DesktopImageState(
                    bitmap = bitmap,
                    error = if (bitmap == null) mediaState.unavailableLabel else null,
                )
            }
        }
        val loadedBitmap = loaded.bitmap
        viewerImage.value = if (loadedBitmap != null) {
            finalImageSize = IntSize(loadedBitmap.width, loadedBitmap.height)
            finalImageSizeResolved = true
            loaded
        } else {
            loaded.copy(bitmap = preview)
        }
    }
    LaunchedEffect(repository, mediaState.media.id, mediaState.prefetchMediaIds) {
        delay(100)
        coroutineScope {
            mediaState.prefetchMediaIds
                .asSequence()
                .filter { it != mediaState.media.id }
                .map { mediaId ->
                    async {
                        DesktopImageMemoryCache.load(
                            mediaId,
                            DESKTOP_VIEWER_IMAGE_SIZE,
                            ThumbnailLoadPriority.PREFETCH,
                        ) {
                            withContext(Dispatchers.IO) {
                                when (val result = repository.mediaLocation(mediaId)) {
                                    is RepositoryResult.Failure ->
                                        DesktopImageState(error = platformStrings.repositoryError(result.error))
                                    is RepositoryResult.Success -> {
                                        val bitmap = decodeDesktopViewerImage(
                                            result.value,
                                            DESKTOP_VIEWER_IMAGE_SIZE,
                                        )
                                        DesktopImageState(
                                            bitmap = bitmap,
                                            error = if (bitmap == null) {
                                                platformStrings.imageUnavailable
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                .toList()
                .awaitAll()
        }
    }

    val bitmap = imageState.bitmap
    val displaySize = finalImageSize
    when {
        bitmap != null && displaySize != null &&
            (bitmap.width != displaySize.width || bitmap.height != displaySize.height) -> Image(
            painter = remember(bitmap, displaySize) { SizedBitmapPainter(bitmap, displaySize) },
            contentDescription = null,
            contentScale = ContentScale.Inside,
            modifier = Modifier.fillMaxSize(),
        )
        bitmap != null && displaySize != null -> Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Inside,
            modifier = Modifier.fillMaxSize(),
        )
        // Hold the preview briefly until the header gives the final size.
        bitmap != null && !finalImageSizeResolved -> Box(Modifier.fillMaxSize())
        // The header was unreadable; most viewer images fill the viewport, so fit the preview.
        bitmap != null -> Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        imageState.error != null -> Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(mediaState.unavailableLabel, color = Color.White)
        }
        else -> LoadingIndicator()
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

/** Linux plays video through GStreamer; other desktop platforms keep the bundled mpv. */
internal fun desktopVideoUsesGStreamer(osName: String = System.getProperty("os.name")): Boolean =
    osName.lowercase().contains("linux")

@Composable
private fun GStreamerVideoContent(
    mediaState: GalleryViewerMediaState,
    unavailableMessage: String,
) {
    val location = mediaState.location ?: return
    val playback = remember(mediaState.media.id) { GStreamerVideoPlayback(unavailableMessage) }
    DisposableEffect(playback) {
        onDispose { playback.close() }
    }
    LaunchedEffect(playback, location) {
        playback.open(location)
        while (true) {
            playback.refresh()
            delay(GSTREAMER_STATE_REFRESH_MILLIS)
        }
    }
    val geometry by produceState<DesktopVideoGeometry?>(null, location) {
        value = withContext(Dispatchers.IO) {
            gstreamerLocalVideoPath(location)?.let(DesktopVideoGeometryProbe::probe)
        }
    }
    val windowFocused by rememberUpdatedState(LocalWindowInfo.current.isWindowFocused)
    // Compose draws the GStreamer surface, so clicks on the video reach the app: the first
    // reveals hidden controls, and one while they show switches between the note details and
    // media-only view. No reveal buttons stay over the picture.
    val controlsVisible = remember(mediaState.fullscreen) { mutableStateOf(true) }
    val controlsHidden = mediaState.fullscreen && !controlsVisible.value
    val currentMediaState by rememberUpdatedState(mediaState)
    Column(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth()
                .testTag(if (controlsHidden) VIDEO_REVEAL_CONTROLS_TAG else VIDEO_SURFACE_TAG)
                .pointerInput(Unit) {
                    detectTapGestures {
                        if (currentMediaState.fullscreen && !controlsVisible.value) {
                            controlsVisible.value = true
                        } else {
                            currentMediaState.onToggleFullscreen?.invoke()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // The player sizes its output from the first surface size it sees, and before the
            // video is open it assumes 16:9, which then sticks. Wait until it knows the video.
            if (playback.player.hasMedia) {
                GStreamerVideoSurface(playback, geometry, maxWidth, maxHeight)
            }
            val errorMessage = playback.playbackState.collectAsState().value.errorMessage
            if (errorMessage != null) Text(errorMessage, color = Color.White)
        }
        DesktopVideoChrome(
            mediaState,
            playback,
            inAppControls = true,
            controlsVisibleState = controlsVisible,
        ) { windowFocused }
    }
}

/**
 * Draws the GStreamer frames at the video's display ratio, turned by its rotation. Without a
 * probed [geometry], the player's own ratio from the decoded frames is used.
 */
@Composable
private fun GStreamerVideoSurface(
    playback: GStreamerVideoPlayback,
    geometry: DesktopVideoGeometry?,
    maxWidth: Dp,
    maxHeight: Dp,
) {
    if (geometry == null) {
        LinuxVideoPlayerSurface(playback.player, Modifier.fillMaxSize())
        return
    }
    val (width, height) = desktopFitSize(geometry.displayRatio, maxWidth, maxHeight)
    Box(Modifier.size(width, height), contentAlignment = Alignment.Center) {
        // A quarter turn lays the stored picture out with swapped sides before rotating it.
        val surfaceModifier = if (geometry.quarterTurn) {
            Modifier.requiredSize(height, width)
        } else {
            Modifier.fillMaxSize()
        }
        LinuxVideoPlayerSurface(
            playback.player,
            surfaceModifier.graphicsLayer { rotationZ = geometry.clockwiseRotation.toFloat() },
            contentScale = ContentScale.FillBounds,
        )
    }
}

/** The largest size with [ratio] (width over height) that fits within the given bounds. */
internal fun desktopFitSize(ratio: Float, maxWidth: Dp, maxHeight: Dp): Pair<Dp, Dp> =
    if (maxWidth / maxHeight > ratio) {
        maxHeight * ratio to maxHeight
    } else {
        maxWidth to maxWidth / ratio
    }

@Composable
private fun MpvVideoContent(
    mediaState: GalleryViewerMediaState,
    platformStrings: GalleryPlatformStrings,
) {
    val videoPanel = remember { AtomicReference<MpvVideoPanel?>() }
    var activeVideoPanel by remember { mutableStateOf<MpvVideoPanel?>(null) }
    DisposableEffect(videoPanel, mediaState.media.id) {
        onDispose {
            videoPanel.getAndSet(null)?.close()
            activeVideoPanel = null
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        SwingPanel(
            factory = {
                MpvVideoPanel(platformStrings).also {
                    videoPanel.set(it)
                    activeVideoPanel = it
                }
            },
            update = { panel -> panel.play(mediaState.location) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        val panel = activeVideoPanel
        if (panel != null) {
            DesktopVideoChrome(mediaState, panel, MpvVideoCommand.supportsInAppControls()) {
                javax.swing.SwingUtilities.getWindowAncestor(panel)?.isActive == true
            }
        }
    }
}

@Composable
private fun ColumnScope.DesktopVideoChrome(
    mediaState: GalleryViewerMediaState,
    playback: DesktopVideoPlayback,
    inAppControls: Boolean,
    // Supplied when a click on the video itself reveals hidden controls. Without it, hidden
    // controls leave reveal and restore buttons, because the native mpv window takes the clicks.
    controlsVisibleState: MutableState<Boolean>? = null,
    windowActive: () -> Boolean,
) {
    DisposableEffect(playback, mediaState.fullscreen) {
        val dispatcher = java.awt.KeyEventDispatcher { event ->
            if (
                mediaState.fullscreen &&
                event.id == java.awt.event.KeyEvent.KEY_PRESSED &&
                event.keyCode == java.awt.event.KeyEvent.VK_ESCAPE &&
                windowActive()
            ) {
                mediaState.onToggleFullscreen?.invoke()
                true
            } else {
                false
            }
        }
        val keyboard = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
        keyboard.addKeyEventDispatcher(dispatcher)
        onDispose { keyboard.removeKeyEventDispatcher(dispatcher) }
    }
    val playbackState by playback.playbackState.collectAsState()
    if (inAppControls) {
        val ownControlsVisible = remember(mediaState.fullscreen) { mutableStateOf(true) }
        var controlsVisible by (controlsVisibleState ?: ownControlsVisible)
        var controlsInteracting by remember { mutableStateOf(false) }
        LaunchedEffect(
            mediaState.fullscreen, playbackState.playing,
            controlsVisible, controlsInteracting,
        ) {
            if (
                mediaState.fullscreen && playbackState.playing &&
                controlsVisible && !controlsInteracting
            ) {
                delay(3_000)
                controlsVisible = false
            }
        }
        // The controls' space opens and closes with the motion scheme's spatial spring, so the
        // video resizes smoothly instead of jumping when the controls leave.
        val motionScheme = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = controlsVisible || !mediaState.fullscreen,
            enter = expandVertically(motionScheme.defaultSpatialSpec()) +
                slideInVertically(motionScheme.defaultSpatialSpec()) { it / 2 } +
                fadeIn(motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(motionScheme.defaultSpatialSpec()) +
                slideOutVertically(motionScheme.defaultSpatialSpec()) { it / 2 } +
                fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            DesktopVideoControls(
                state = playbackState,
                playbackStrings = mediaState.playbackStrings,
                fullscreen = mediaState.fullscreen,
                onToggleFullscreen = mediaState.onToggleFullscreen,
                onPlayPause = playback::togglePlayback,
                onSeek = playback::seekTo,
                onSpeed = playback::setPlaybackSpeed,
                onLoop = playback::setLooping,
                onMute = playback::setMuted,
                onInteractionChanged = { controlsInteracting = it },
                onPlaybackOverlayVisibilityChanged =
                    mediaState.onPlaybackOverlayVisibilityChanged,
            )
        }
        if (controlsVisibleState == null && mediaState.fullscreen && !controlsVisible) {
            GalleryPlaybackHiddenActions(
                fullscreen = true,
                onShowControls = { controlsVisible = true },
                onToggleFullscreen = mediaState.onToggleFullscreen,
                strings = mediaState.playbackStrings,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
    } else {
        mediaState.onToggleFullscreen?.let { toggle ->
            DesktopFullscreenButton(
                fullscreen = mediaState.fullscreen,
                onClick = toggle,
                modifier = Modifier.align(Alignment.End).padding(16.dp),
                fullScreenLabel = mediaState.playbackStrings.fullScreen,
                exitFullScreenLabel = mediaState.playbackStrings.exitFullScreen,
            )
        }
    }
}

private const val GSTREAMER_STATE_REFRESH_MILLIS = 250L
internal const val VIDEO_REVEAL_CONTROLS_TAG = "video-reveal-controls"
internal const val VIDEO_SURFACE_TAG = "video-surface"
@Composable
internal fun DesktopVideoControls(
    state: DesktopVideoPlaybackState,
    playbackStrings: GalleryPlaybackStrings = EnglishGalleryPlaybackStrings,
    onPlayPause: () -> Unit,
    onSeek: (Float) -> Unit,
    onSpeed: (Float) -> Unit,
    onLoop: (Boolean) -> Unit,
    onMute: (Boolean) -> Unit,
    fullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    onInteractionChanged: (Boolean) -> Unit = {},
    onPlaybackOverlayVisibilityChanged: ((Boolean) -> Unit)? = null,
) {
    var seekPreview by remember { mutableStateOf<Float?>(null) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    val controlsFocus = remember { FocusRequester() }
    val duration = state.durationSeconds
    val position = seekPreview ?: state.positionSeconds
    val sliderState = rememberSliderState(value = 0f)
    if (seekPreview == null) {
        sliderState.value = if (duration > 0f) (position / duration).coerceIn(0f, 1f) else 0f
    }
    LaunchedEffect(speedMenuExpanded, seekPreview != null) {
        onInteractionChanged(speedMenuExpanded || seekPreview != null)
    }
    LaunchedEffect(speedMenuExpanded) {
        if (!speedMenuExpanded) controlsFocus.requestFocus()
    }
    DisposableEffect(Unit) {
        onDispose {
            onInteractionChanged(false)
            onPlaybackOverlayVisibilityChanged?.invoke(false)
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().focusRequester(controlsFocus).focusable()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AnimatedVisibility(
            visible = !speedMenuExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Slider(
                state = sliderState,
                onValueChange = { fraction ->
                    sliderState.value = fraction
                    val seconds = fraction * duration
                    seekPreview = seconds
                    onSeek(seconds)
                },
                onValueChangeFinished = {
                    seekPreview?.let(onSeek)
                    seekPreview = null
                },
                enabled = duration > 0f && state.connected,
                modifier = Modifier.fillMaxWidth().height(64.dp),
            )
        }
        GalleryPlaybackActions(leading = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            KaedeTooltip(
                if (state.playing) playbackStrings.pauseVideo else playbackStrings.playVideo,
            ) {
                FilledIconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = onPlayPause,
                    enabled = state.connected,
                ) {
                    Icon(
                        imageVector = if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.playing) {
                            playbackStrings.pauseVideo
                        } else {
                            playbackStrings.playVideo
                        },
                    )
                }
            }
            DesktopPlaybackPill(
                "${formatDesktopVideoDuration(position)} / ${formatDesktopVideoDuration(duration)}",
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
            }
        }, trailing = {
            DesktopPlaybackPill(
                "${state.playbackSpeed}x",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = {
                    val expanded = !speedMenuExpanded
                    speedMenuExpanded = expanded
                    onPlaybackOverlayVisibilityChanged?.invoke(expanded)
                    Unit
                }.takeIf { state.connected },
                contentDescription = playbackStrings.playbackSpeed,
            )
            KaedeTooltip(
                if (state.looping) playbackStrings.turnLoopingOff
                else playbackStrings.loopVideo,
            ) {
                FilledTonalIconToggleButton(
                    checked = state.looping,
                    onCheckedChange = onLoop,
                    shapes = IconButtonDefaults.toggleableShapes(),
                    enabled = state.connected,
                    colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                ) {
                    Icon(
                        Icons.Filled.Repeat,
                        contentDescription = if (state.looping) {
                            playbackStrings.turnLoopingOff
                        } else {
                            playbackStrings.loopVideo
                        },
                    )
                }
            }
            KaedeTooltip(
                if (state.muted) playbackStrings.unmuteVideo else playbackStrings.muteVideo,
            ) {
                FilledTonalIconToggleButton(
                    checked = !state.muted,
                    onCheckedChange = { onMute(!it) },
                    shapes = IconButtonDefaults.toggleableShapes(),
                    enabled = state.connected,
                    colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    Icon(
                        imageVector = if (state.muted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = if (state.muted) {
                            playbackStrings.unmuteVideo
                        } else {
                            playbackStrings.muteVideo
                        },
                    )
                }
            }
            onToggleFullscreen?.let { toggle ->
                DesktopFullscreenButton(
                    fullscreen = fullscreen,
                    onClick = toggle,
                    fullScreenLabel = playbackStrings.fullScreen,
                    exitFullScreenLabel = playbackStrings.exitFullScreen,
                )
            }
        })
        AnimatedVisibility(
            visible = speedMenuExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            GalleryPlaybackSpeedChoices(
                selected = state.playbackSpeed,
                onSelect = {
                    onSpeed(it)
                    speedMenuExpanded = false
                    onPlaybackOverlayVisibilityChanged?.invoke(false)
                },
            )
        }
        state.errorMessage?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun DesktopGalleryThumbnail(
    repository: GalleryRepository,
    mediaId: MediaId,
    isVideo: Boolean,
    isVisible: Boolean,
) {
    val platformStrings = LocalGalleryPlatformStrings.current
    val thumbnailState = remember(repository, mediaId, isVideo) {
        mutableStateOf(
            DesktopImageState(bitmap = DesktopImageMemoryCache.get(mediaId, DESKTOP_GALLERY_THUMBNAIL_SIZE)),
        )
    }
    val imageState by thumbnailState
    LaunchedEffect(repository, mediaId, isVideo, isVisible) {
        if (!isVisible) return@LaunchedEffect
        if (thumbnailState.value.bitmap != null) return@LaunchedEffect
        thumbnailState.value = DesktopImageMemoryCache.load(
            mediaId,
            DESKTOP_GALLERY_THUMBNAIL_SIZE,
            ThumbnailLoadPriority.VISIBLE,
        ) {
            withContext(Dispatchers.IO) {
                val bytes = if (isVideo) {
                    when (val result = repository.mediaLocation(mediaId)) {
                        is RepositoryResult.Failure -> null
                        is RepositoryResult.Success ->
                            result.value?.let(DesktopVideoThumbnail::extract)
                    }
                } else {
                    when (
                        val result = repository.thumbnail(
                            mediaId,
                            DESKTOP_GALLERY_THUMBNAIL_SIZE,
                        )
                    ) {
                        is RepositoryResult.Failure -> null
                        is RepositoryResult.Success -> result.value
                    }
                }
                val bitmap = bytes?.let(::decodeDesktopImage)
                DesktopImageState(
                    bitmap = bitmap,
                    error = if (bitmap == null && isVideo) {
                        platformStrings.videoThumbnailUnavailable
                    } else {
                        null
                    },
                )
            }
        }
    }
    when {
        imageState.bitmap != null -> Image(
            bitmap = requireNotNull(imageState.bitmap),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        imageState.error != null -> Text(
            requireNotNull(imageState.error),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
@Composable
internal fun DesktopFullscreenButton(
    fullscreen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fullScreenLabel: String = "Maximize application window",
    exitFullScreenLabel: String = "Restore application window",
) {
    val label = if (fullscreen) exitFullScreenLabel else fullScreenLabel
    KaedeTooltip(label) {
        FilledTonalIconButton(
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            onClick = onClick,
            modifier = modifier,
        ) {
            Icon(
                if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                contentDescription = label,
            )
        }
    }
}

@Composable
internal fun DesktopPlaybackPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
) {
    val semanticsModifier = contentDescription?.let {
        Modifier.semantics { this.contentDescription = it }
    } ?: Modifier
    val content: @Composable () -> Unit = {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
    if (onClick == null) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            modifier = semanticsModifier,
            content = content,
        )
    } else {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            modifier = semanticsModifier,
            content = content,
        )
    }
}

private const val VIEWER_PREVIEW_SIZE_WAIT_MILLIS = 150L

/** Draws [bitmap] as if it had [displaySize] pixels, so content scaling matches the full image. */
private class SizedBitmapPainter(
    private val bitmap: ImageBitmap,
    displaySize: IntSize,
) : Painter() {
    override val intrinsicSize = Size(displaySize.width.toFloat(), displaySize.height.toFloat())

    override fun DrawScope.onDraw() {
        drawImage(
            image = bitmap,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}
