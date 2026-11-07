@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.exp
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.settings.GalleryTagColorCodec
import com.hanaretamae.kaede.core.settings.GalleryTagColorRule
import com.hanaretamae.kaede.core.settings.GalleryTagDisplayPrefixesCodec
import com.hanaretamae.kaede.core.settings.GalleryNoteStructureSettings

private const val TRACKPAD_GESTURE_IDLE_MILLIS = 600L
private const val TRACKPAD_SWIPE_THRESHOLD = 48f
private const val PLAYBACK_OVERLAY_DETAILS_SHIFT = 0.5f
internal const val GALLERY_VIEWER_MIN_VIDEO_MEDIA_HEIGHT_DP = 240f

/**
 * The platform renderer owns media decoding and receives the resolved media
 * state; the common viewer never opens a path or launches an external URL.
 */
@Composable
@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3ExpressiveApi::class)
fun GalleryViewerScreen(
    stateHolder: GalleryViewerStateHolder,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    strings: GalleryViewerStrings = EnglishGalleryViewerStrings,
    onFullscreenChanged: ((Boolean) -> Unit)? = null,
    windowFullscreen: Boolean = false,
    onWindowFullscreenChanged: ((Boolean) -> Unit)? = null,
    onMediaOnlyChanged: ((Boolean) -> Unit)? = null,
    onOpenMedia: ((GalleryViewerMediaState) -> Unit)? = null,
    onRevealMedia: ((GalleryViewerMediaState) -> Unit)? = null,
    onSetWallpaperMedia: ((GalleryViewerMediaState) -> Unit)? = null,
    onOpenVaultNote: ((String) -> Unit)? = null,
    mediaContent: @Composable (GalleryViewerMediaState) -> Unit,
    onExternalLink: (String) -> Unit,
    onOpenNote: (NoteId) -> Unit = {},
    onTagClick: (String) -> Unit = {},
    onBackHandlerChanged: (((() -> Unit)?) -> Unit)? = null,
    tagColorRules: List<GalleryTagColorRule> = GalleryTagColorCodec.DEFAULT_RULES,
    hiddenTagPrefixes: List<String> = GalleryTagDisplayPrefixesCodec.DEFAULT_HIDDEN,
    noteStructure: GalleryNoteStructureSettings = GalleryNoteStructureSettings(),
    initialDetailsVisible: Boolean = false,
    onDetailsVisibleChanged: ((Boolean) -> Unit)? = null,
) {
    val state by stateHolder.state.collectAsState()
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val detailsScrollState = rememberScrollState()
    val density = LocalDensity.current
    val detailsExpansionDistancePx = with(density) { 220.dp.toPx() }
    val detailsPanelExpansionPx = remember(stateHolder) { mutableFloatStateOf(0f) }
    val viewerDetailsScrolled =
        detailsScrollState.canScrollBackward || detailsPanelExpansionPx.floatValue > 0f
    val viewerTopBarColor by animateColorAsState(
        targetValue = if (viewerDetailsScrolled) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            Color.Transparent
        },
        label = "viewerTopBarColor",
    )
    val viewerTopBarContentColor by animateColorAsState(
        targetValue = if (viewerDetailsScrolled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            Color.White
        },
        label = "viewerTopBarContentColor",
    )
    val motionScheme = remember { MotionScheme.expressive() }

    val focusRequester = remember(stateHolder) { FocusRequester() }
    val presentation = remember(stateHolder) {
        mutableStateOf(GalleryViewerPresentationState(detailsVisible = initialDetailsVisible))
    }
    LaunchedEffect(presentation.value.detailsVisible) {
        onDetailsVisibleChanged?.invoke(presentation.value.detailsVisible)
    }
    var playbackOverlayVisible by remember(stateHolder) { mutableStateOf(false) }
    val playbackOverlayShiftPx by animateFloatAsState(
        targetValue = if (
            playbackOverlayVisible &&
            presentation.value.detailsVisible &&
            !presentation.value.fullscreen
        ) {
            detailsExpansionDistancePx * PLAYBACK_OVERLAY_DETAILS_SHIFT
        } else {
            0f
        },
        label = "playbackOverlayDetailsShift",
    )
    var showMediaActions by remember(stateHolder) { mutableStateOf(false) }
    var viewerClosing by remember(stateHolder) { mutableStateOf(false) }
    val mediaScale = remember(stateHolder) { mutableFloatStateOf(1f) }
    val mediaOffset = remember(stateHolder) { mutableStateOf(Offset.Zero) }
    var mediaViewportSize by remember { mutableStateOf(IntSize.Zero) }
    val transformState = rememberTransformableState { centroid, zoom, pan, _ ->
        val oldScale = mediaScale.floatValue
        val newScale = nextImageScale(oldScale, zoom)
        val focus = centroid - Offset(mediaViewportSize.width / 2f, mediaViewportSize.height / 2f)
        mediaOffset.value = galleryViewerZoomOffset(
            mediaOffset.value, focus, oldScale, newScale, pan,
        )
        mediaScale.floatValue = newScale
    }
    LaunchedEffect(state.selectedMedia?.id) {
        mediaScale.floatValue = 1f
        mediaOffset.value = Offset.Zero
    }
    LaunchedEffect(stateHolder) {
        stateHolder.start()
        focusRequester.requestFocus()
    }
    DisposableEffect(stateHolder) {
        onDispose { onMediaOnlyChanged?.invoke(false) }
    }
    LaunchedEffect(
        presentation.value.detailsVisible,
        presentation.value.fullscreen,
        onMediaOnlyChanged,
    ) {
        onMediaOnlyChanged?.invoke(
            !presentation.value.detailsVisible && !presentation.value.fullscreen,
        )
    }
    DisposableEffect(stateHolder) {
        onDispose(stateHolder::dispose)
    }
    DisposableEffect(onFullscreenChanged) {
        onDispose { onFullscreenChanged?.invoke(false) }
    }
    DisposableEffect(onWindowFullscreenChanged) {
        onDispose { onWindowFullscreenChanged?.invoke(false) }
    }
    fun changeDetailsPanelExpansion(deltaPx: Float) {
        detailsPanelExpansionPx.floatValue =
            (detailsPanelExpansionPx.floatValue + deltaPx).coerceIn(0f, detailsExpansionDistancePx)
    }
    fun exitFullscreen() {
        if (!presentation.value.fullscreen) return
        showMediaActions = false
        presentation.value = presentation.value.exitFullscreen()
        onFullscreenChanged?.invoke(false)
        mediaScale.floatValue = 1f
        mediaOffset.value = Offset.Zero
    }
    fun enterFullscreen() {
        if (presentation.value.fullscreen) return
        showMediaActions = false
        presentation.value = presentation.value.enterFullscreen()
        mediaScale.floatValue = 1f
        mediaOffset.value = Offset.Zero
        onFullscreenChanged?.invoke(true)
    }
    fun showDetails() {
        showMediaActions = false
        val previous = presentation.value
        presentation.value = previous.copy(detailsVisible = true, fullscreen = false)
        if (previous.fullscreen) {
            onFullscreenChanged?.invoke(false)
        }
        mediaScale.floatValue = 1f
        mediaOffset.value = Offset.Zero
    }
    fun toggleFullscreen() {
        when {
            presentation.value.fullscreen -> exitFullscreen()
            onMediaOnlyChanged != null && !presentation.value.detailsVisible -> {
                showMediaActions = false
                presentation.value = presentation.value.toggleMedia()
                mediaScale.floatValue = 1f
                mediaOffset.value = Offset.Zero
            }
            else -> enterFullscreen()
        }
    }
    SideEffect {
        onBackHandlerChanged?.invoke(
            if (presentation.value.fullscreen) ::exitFullscreen else null,
        )
    }

    Surface(
        modifier = modifier.fillMaxSize().focusRequester(focusRequester)
            .focusable().onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            stateHolder.showPreviousMedia()
                            true
                        }
                        Key.DirectionRight -> {
                            stateHolder.showNextMedia()
                            true
                        }
                        Key.Escape -> {
                            if (presentation.value.fullscreen) {
                                exitFullscreen()
                                true
                            } else if (presentation.value.detailsVisible) {
                                presentation.value = presentation.value.toggleMedia()
                                mediaScale.floatValue = 1f
                                mediaOffset.value = Offset.Zero
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }
            },
        color = Color.Black,
        contentColor = Color.White,
    ) {
        fun toggleDetails() {
            showMediaActions = false
            val previous = presentation.value
            presentation.value = previous.toggleMedia()
            if (previous.fullscreen) {
                onFullscreenChanged?.invoke(false)
                onWindowFullscreenChanged?.invoke(false)
            }
            mediaScale.floatValue = 1f
            mediaOffset.value = Offset.Zero
        }

        val activeMedia = state.selectedMedia
        val mediaState = activeMedia?.let {
            GalleryViewerMediaState(
                media = it,
                location = state.mediaLocation,
                locationLoading = state.mediaLocationLoading,
                unavailableLabel = strings.mediaUnavailable,
                playbackStrings = strings.playback,
            )
        }
        val mediaActions = mediaState?.takeIf { it.location != null }?.let { currentMedia ->
            buildList {
                onOpenMedia?.let { open ->
                    add(Triple(strings.openMedia, Icons.AutoMirrored.Filled.OpenInNew) { open(currentMedia) })
                }
                onRevealMedia?.let { reveal ->
                    add(Triple(strings.revealMedia, Icons.Filled.FolderOpen) { reveal(currentMedia) })
                }
                onSetWallpaperMedia?.takeIf {
                    galleryCanSetWallpaper(currentMedia.location, currentMedia.media.isVideo)
                }?.let { setWallpaper ->
                    add(Triple(strings.setWallpaper, Icons.Filled.Wallpaper) { setWallpaper(currentMedia) })
                }
            }
        }.orEmpty()

        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = presentation.value.detailsVisible && !presentation.value.fullscreen,
                enter = expandVertically(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                ) + slideInVertically(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    initialOffsetY = { -it / 2 },
                ) + fadeIn(animationSpec = motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                ) + slideOutVertically(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    targetOffsetY = { -it / 2 },
                ) + fadeOut(animationSpec = motionScheme.defaultEffectsSpec()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(viewerTopBarColor)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 4.dp)
                        .testTag("viewer-details-toolbar"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompositionLocalProvider(
                        LocalContentColor provides viewerTopBarContentColor,
                    ) {
                        KaedeIconButton(
                            label = strings.close,
                            onClick = {
                                viewerClosing = true
                                onClose()
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.close)
                        }
                        Spacer(Modifier.width(4.dp))
                        val note = state.note
                        val noteTitle = note?.let { galleryViewerTitle(it.path, it.title) }
                        if (noteTitle != null) {
                            Text(
                                text = noteTitle,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (onWindowFullscreenChanged != null && state.selectedMedia != null) {
                            KaedeIconButton(
                                label = if (windowFullscreen) {
                                    strings.exitFullscreen
                                } else {
                                    strings.fullscreen
                                },
                                onClick = {
                                    if (windowFullscreen || presentation.value.fullscreen) {
                                        if (presentation.value.fullscreen) {
                                            exitFullscreen()
                                        } else {
                                            onWindowFullscreenChanged(false)
                                        }
                                    } else {
                                        enterFullscreen()
                                        onWindowFullscreenChanged(true)
                                    }
                                },
                            ) {
                                Icon(
                                    if (windowFullscreen) Icons.Filled.FullscreenExit
                                    else Icons.Filled.Fullscreen,
                                    if (windowFullscreen) strings.exitFullscreen
                                    else strings.fullscreen,
                                )
                            }
                        }
                        if (mediaActions.isNotEmpty()) {
                            KaedeIconButton(
                                label = strings.openMedia,
                                onClick = { showMediaActions = !showMediaActions },
                            ) {
                                Icon(Icons.Filled.MoreVert, strings.openMedia)
                            }
                        }
                        val currentNote = state.note
                        if (currentNote != null && onOpenVaultNote != null) {
                            KaedeIconButton(
                                label = strings.openNoteInObsidian,
                                onClick = { onOpenVaultNote(currentNote.path) },
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.OpenInNew,
                                    strings.openNoteInObsidian,
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showMediaActions && mediaActions.isNotEmpty() &&
                    presentation.value.detailsVisible && !presentation.value.fullscreen,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Surface(
                        modifier = Modifier.widthIn(min = 200.dp, max = 320.dp).padding(bottom = 8.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column {
                            mediaActions.forEachIndexed { index, (label, icon, action) ->
                                KaedeMenuItem(
                                    text = label,
                                    index = index,
                                    count = mediaActions.size,
                                    leadingIcon = icon,
                                    onClick = {
                                        showMediaActions = false
                                        action()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            val media = state.selectedMedia
            if (state.loading) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LoadingIndicator()
                    }
                }
            } else if (media == null && state.error == null) {
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val detailsPanelHeight = maxHeight * galleryViewerDetailsPanelFraction(
                        scrollOffsetPx = detailsPanelExpansionPx.floatValue.roundToInt(),
                        expandDistancePx = detailsExpansionDistancePx,
                    )
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth()
                                .pointerInput(
                                    presentation.value.detailsVisible,
                                    presentation.value.fullscreen,
                                ) {
                                    if (
                                        !presentation.value.detailsVisible ||
                                        presentation.value.fullscreen
                                    ) {
                                        return@pointerInput
                                    }
                                    val touchSlop = viewConfiguration.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial,
                                        )
                                        var previous = down.position
                                        var total = Offset.Zero
                                        var draggingVertically = false
                                        var pointerPressed = true
                                        while (pointerPressed) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull {
                                                it.id == down.id
                                            } ?: break
                                            if (event.changes.count { it.pressed } > 1) {
                                                pointerPressed = event.changes.any { it.pressed }
                                                continue
                                            }
                                            val delta = change.position - previous
                                            previous = change.position
                                            if (!draggingVertically) {
                                                total += delta
                                                if (
                                                    abs(total.y) > touchSlop &&
                                                    abs(total.y) > abs(total.x)
                                                ) {
                                                    draggingVertically = true
                                                }
                                            }
                                            if (draggingVertically) {
                                                changeDetailsPanelExpansion(-delta.y)
                                                change.consume()
                                            }
                                            pointerPressed = change.pressed
                                        }
                                    }
                                }
                                .clickable(onClick = ::toggleDetails),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(strings.noMedia, style = MaterialTheme.typography.titleMedium)
                        }
                        AnimatedVisibility(
                            visible = state.note != null &&
                                presentation.value.detailsVisible &&
                                !presentation.value.fullscreen,
                            enter = expandVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                            ) + fadeIn(animationSpec = motionScheme.defaultEffectsSpec()),
                            exit = shrinkVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                            ) + fadeOut(animationSpec = motionScheme.defaultEffectsSpec()),
                        ) {
                            state.note?.let { note ->
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                        .height(detailsPanelHeight)
                                        .zIndex(1f)
                                        .viewerDetailsPanelExpansion(
                                            enabled = presentation.value.detailsVisible &&
                                                !presentation.value.fullscreen,
                                            scrollState = detailsScrollState,
                                            panelExpansion = detailsPanelExpansionPx,
                                            expandDistancePx = detailsExpansionDistancePx,
                                        )
                                        .verticalScroll(
                                            detailsScrollState,
                                            enabled = detailsScrollState.maxValue > 0 ||
                                                detailsPanelExpansionPx.floatValue > 0f,
                                        )
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(16.dp),
                                ) {
                                    CompositionLocalProvider(
                                        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                                    ) {
                                        NoteDetails(
                                            note,
                                            strings,
                                            onExternalLink,
                                            onOpenNote,
                                            onCopyPageUrl = { url ->
                                                clipboardManager.setText(AnnotatedString(url))
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar(strings.copiedPageUrl)
                                                }
                                            },
                                            tagColorRules,
                                            hiddenTagPrefixes,
                                            noteStructure,
                                            onTagClick,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (media != null) {
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    var trackpadScrollX by remember(stateHolder) {
                        mutableFloatStateOf(0f)
                    }
                    var trackpadLastEventAt by remember(stateHolder) {
                        mutableLongStateOf(0L)
                    }
                    var trackpadGestureConsumed by remember(stateHolder) {
                        mutableStateOf(false)
                    }
                    val unboundedDetailsPanelHeight = (
                        maxHeight * galleryViewerDetailsPanelFraction(
                            scrollOffsetPx = detailsPanelExpansionPx.floatValue.roundToInt(),
                            expandDistancePx = detailsExpansionDistancePx,
                        ) - with(density) { playbackOverlayShiftPx.toDp() }
                        ).coerceAtLeast((maxHeight * 0.2f).coerceAtMost(120.dp))
                    val detailsPanelHeight = if (media.isVideo) {
                        unboundedDetailsPanelHeight.coerceAtMost(
                            (maxHeight - GALLERY_VIEWER_MIN_VIDEO_MEDIA_HEIGHT_DP.dp)
                                .coerceAtLeast(0.dp),
                        )
                    } else {
                        unboundedDetailsPanelHeight
                    }
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth()
                                .pointerInput(
                                    state.selectedMediaIndex,
                                    presentation.value.fullscreen,
                                    media.isVideo,
                                ) {
                                    if (media.isVideo) return@pointerInput
                                    val touchSlop = viewConfiguration.touchSlop
                                    val swipeThreshold = with(density) { 72.dp.toPx() }
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial,
                                        )
                                        var previous = down.position
                                        var total = Offset.Zero
                                        var horizontalDrag = false
                                        var pointerPressed = true
                                        while (pointerPressed) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull {
                                                it.id == down.id
                                            } ?: break
                                            if (event.changes.count { it.pressed } > 1) {
                                                total = Offset.Zero
                                                horizontalDrag = false
                                                previous = change.position
                                                pointerPressed = change.pressed
                                                continue
                                            }
                                            val delta = change.position - previous
                                            previous = change.position
                                            total += delta
                                            if (
                                                !horizontalDrag &&
                                                abs(total.x) > touchSlop &&
                                                abs(total.x) > abs(total.y) &&
                                                mediaScale.floatValue == 1f
                                            ) {
                                                horizontalDrag = true
                                            }
                                            if (horizontalDrag) change.consume()
                                            pointerPressed = change.pressed
                                        }
                                        when (
                                            galleryViewerSwipeDirection(
                                                horizontalOffsetPx = total.x,
                                                verticalOffsetPx = total.y,
                                                touchSlopPx = touchSlop,
                                                swipeThresholdPx = swipeThreshold,
                                                imageZoomed = mediaScale.floatValue != 1f,
                                            )
                                        ) {
                                            GalleryViewerSwipeDirection.NEXT ->
                                                stateHolder.showNextMedia()
                                            GalleryViewerSwipeDirection.PREVIOUS ->
                                                stateHolder.showPreviousMedia()
                                            null -> Unit
                                        }
                                    }
                                }
                                .pointerInput(
                                    presentation.value.detailsVisible,
                                    presentation.value.fullscreen,
                                    media.isVideo,
                                ) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            if (
                                                event.type == PointerEventType.Scroll
                                            ) {
                                                val change = event.changes.firstOrNull()
                                                    ?: continue
                                                if (event.keyboardModifiers.isCtrlPressed && !media.isVideo) {
                                                    val oldScale = mediaScale.floatValue
                                                    val newScale = nextImageScale(
                                                        oldScale, exp(-change.scrollDelta.y * 0.12f),
                                                    )
                                                    val focus = change.position - Offset(
                                                        size.width / 2f, size.height / 2f,
                                                    )
                                                    mediaOffset.value = galleryViewerZoomOffset(
                                                        mediaOffset.value, focus, oldScale, newScale,
                                                    )
                                                    mediaScale.floatValue = newScale
                                                    change.consume()
                                                    continue
                                                }
                                                if (mediaScale.floatValue != 1f) continue
                                                val now = System.currentTimeMillis()
                                                if (
                                                    now - trackpadLastEventAt >
                                                    TRACKPAD_GESTURE_IDLE_MILLIS
                                                ) {
                                                    trackpadScrollX = 0f
                                                    trackpadGestureConsumed = false
                                                }
                                                trackpadLastEventAt = now
                                                val scrollDelta =
                                                    if (event.keyboardModifiers.isShiftPressed &&
                                                        change.scrollDelta.x == 0f
                                                    ) {
                                                        Offset(change.scrollDelta.y, 0f)
                                                    } else {
                                                        change.scrollDelta
                                                    }
                                                if (event.changes.count { it.pressed } > 1) {
                                                    continue
                                                }
                                                if (
                                                    presentation.value.detailsVisible &&
                                                    !presentation.value.fullscreen &&
                                                    !media.isVideo &&
                                                    mediaScale.floatValue == 1f &&
                                                    abs(scrollDelta.y) > abs(scrollDelta.x)
                                                ) {
                                                    changeDetailsPanelExpansion(scrollDelta.y)
                                                }
                                                if (
                                                    abs(scrollDelta.x) > 0f &&
                                                    abs(scrollDelta.x) >= abs(scrollDelta.y) * 0.75f
                                                ) {
                                                    trackpadScrollX += scrollDelta.x * 24f * density.density
                                                    change.consume()
                                                }
                                                if (
                                                    !trackpadGestureConsumed &&
                                                    galleryViewerTrackpadSwipeDirection(
                                                        trackpadScrollX,
                                                        TRACKPAD_SWIPE_THRESHOLD,
                                                        imageZoomed = false,
                                                    ) != null
                                                ) {
                                                    trackpadGestureConsumed = true
                                                    when (
                                                        galleryViewerTrackpadSwipeDirection(
                                                            trackpadScrollX,
                                                            TRACKPAD_SWIPE_THRESHOLD,
                                                            imageZoomed = false,
                                                        )
                                                    ) {
                                                        GalleryViewerSwipeDirection.NEXT ->
                                                            stateHolder.showNextMedia()
                                                        GalleryViewerSwipeDirection.PREVIOUS ->
                                                            stateHolder.showPreviousMedia()
                                                        null -> Unit
                                                    }
                                                    trackpadScrollX = 0f
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize()
                                    .pointerInput(
                                        presentation.value.detailsVisible,
                                        presentation.value.fullscreen,
                                        media.isVideo,
                                    ) {
                                        val canForwardScroll = galleryViewerCanForwardMediaVerticalScroll(
                                            detailsVisible = presentation.value.detailsVisible,
                                            fullscreen = presentation.value.fullscreen,
                                            isVideo = media.isVideo,
                                            imageZoomed = mediaScale.floatValue != 1f,
                                        )
                                        if (canForwardScroll) {
                                            val touchSlop = viewConfiguration.touchSlop
                                            awaitEachGesture {
                                                val down = awaitFirstDown(
                                                    requireUnconsumed = false,
                                                    pass = PointerEventPass.Initial,
                                                )
                                                var previous = down.position
                                                var total = Offset.Zero
                                                var draggingVertically = false
                                                var pointerPressed = true
                                                while (pointerPressed) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    val change = event.changes.firstOrNull {
                                                        it.id == down.id
                                                    } ?: break
                                                    if (event.changes.count { it.pressed } > 1) {
                                                        break
                                                    }
                                                    val delta = change.position - previous
                                                    previous = change.position
                                                    if (!draggingVertically) {
                                                        total += delta
                                                        if (
                                                            abs(total.y) > touchSlop &&
                                                            abs(total.y) > abs(total.x)
                                                        ) {
                                                            draggingVertically = true
                                                        }
                                                    }
                                                    if (draggingVertically && mediaScale.floatValue == 1f) {
                                                        changeDetailsPanelExpansion(-delta.y)
                                                        change.consume()
                                                    }
                                                    pointerPressed = change.pressed
                                                }
                                            }
                                        }
                                    }
                                    .then(
                                        if (media.isVideo) {
                                            Modifier
                                        } else {
                                            Modifier.clickable(
                                                interactionSource = remember {
                                                    MutableInteractionSource()
                                                },
                                                indication = null,
                                                onClick = ::toggleDetails,
                                            )
                                        },
                                    )
                                    .transformable(state = transformState, enabled = !media.isVideo)
                                    .onSizeChanged { mediaViewportSize = it },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!viewerClosing) {
                                    Box(
                                        Modifier.fillMaxSize().graphicsLayer {
                                            scaleX = mediaScale.floatValue
                                            scaleY = mediaScale.floatValue
                                            translationX = mediaOffset.value.x
                                            translationY = mediaOffset.value.y
                                        },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        AnimatedContent(
                                            targetState = media,
                                            transitionSpec = {
                                                if (initialState.isVideo || targetState.isVideo) {
                                                    EnterTransition.None togetherWith ExitTransition.None
                                                } else {
                                                    val movingForward =
                                                        state.media.indexOfFirst {
                                                            it.id == targetState.id
                                                        } > state.media.indexOfFirst {
                                                            it.id == initialState.id
                                                        }
                                                    if (movingForward) {
                                                        (
                                                                    slideInHorizontally(tween(220)) { it / 6 } +
                                                                        fadeIn(tween(180))
                                                            ) togetherWith (
                                                                    slideOutHorizontally(tween(220)) { -it / 6 } +
                                                                        fadeOut(tween(140))
                                                            )
                                                    } else {
                                                        (
                                                                    slideInHorizontally(tween(220)) { -it / 6 } +
                                                                        fadeIn(tween(180))
                                                            ) togetherWith (
                                                                    slideOutHorizontally(tween(220)) { it / 6 } +
                                                                        fadeOut(tween(140))
                                                            )
                                                    }
                                                }
                                            },
                                            label = "viewerMediaTransition",
                                        ) { targetMedia ->
                                            val isSelected = targetMedia.id == state.selectedMedia?.id
                                            val targetLocation = if (isSelected) {
                                                state.mediaLocation
                                            } else {
                                                stateHolder.cachedMediaLocation(targetMedia.id)
                                            }
                                            val mediaFullscreen =
                                                presentation.value.fullscreen ||
                                                    !presentation.value.detailsVisible
                                            val shouldReturnToDetails =
                                                galleryViewerShouldReturnToDetails(
                                                    detailsVisible =
                                                        presentation.value.detailsVisible,
                                                )
                                            mediaContent(
                                                GalleryViewerMediaState(
                                                    media = targetMedia,
                                                    location = targetLocation,
                                                    locationLoading = isSelected &&
                                                        state.mediaLocationLoading,
                                                    unavailableLabel = strings.mediaUnavailable,
                                                    fullscreen = mediaFullscreen,
                                                    playbackStrings = strings.playback,
                                                    prefetchLocations = if (isSelected) {
                                                        state.neighborMediaLocations
                                                    } else {
                                                        emptyList()
                                                    },
                                                    prefetchMediaIds = if (isSelected) {
                                                        state.neighborMediaIds
                                                    } else {
                                                        emptyList()
                                                    },
                                                    onPlaybackOverlayVisibilityChanged = {
                                                        playbackOverlayVisible = it
                                                    },
                                                    onToggleFullscreen = when {
                                                        shouldReturnToDetails -> ::showDetails
                                                        onFullscreenChanged != null ||
                                                            onMediaOnlyChanged != null ->
                                                            ::toggleFullscreen
                                                        else -> null
                                                    },
                                                ),
                                            )
                                        }
                                    }
                                }
                                if (presentation.value.fullscreen && !media.isVideo) {
                                    KaedeTooltip(strings.exitFullscreen) {
                                        FilledTonalIconButton(
                                            shapes = IconButtonDefaults.shapes(),
                                            onClick = ::exitFullscreen,
                                            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
                                        ) {
                                            Icon(Icons.Filled.FullscreenExit, strings.exitFullscreen)
                                        }
                                    }
                                }
                                if (state.media.size > 1) {
                                    Surface(
                                        modifier = Modifier.align(Alignment.BottomEnd)
                                            .padding(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                            .copy(alpha = 0.86f),
                                        shape = MaterialTheme.shapes.large,
                                    ) {
                                        Text(
                                            "${state.selectedMediaIndex + 1} / ${state.media.size}",
                                            style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.padding(
                                                horizontal = 12.dp,
                                                vertical = 8.dp,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = state.note != null &&
                                presentation.value.detailsVisible &&
                                !presentation.value.fullscreen,
                            enter = expandVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                            ) + fadeIn(animationSpec = motionScheme.defaultEffectsSpec()),
                            exit = shrinkVertically(
                                animationSpec = motionScheme.defaultSpatialSpec(),
                            ) + fadeOut(animationSpec = motionScheme.defaultEffectsSpec()),
                        ) {
                            state.note?.let { note ->
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                        .height(detailsPanelHeight)
                                        .zIndex(1f)
                                        .viewerDetailsPanelExpansion(
                                            enabled = presentation.value.detailsVisible &&
                                                !presentation.value.fullscreen,
                                            scrollState = detailsScrollState,
                                            panelExpansion = detailsPanelExpansionPx,
                                            expandDistancePx = detailsExpansionDistancePx,
                                        )
                                        .verticalScroll(
                                            detailsScrollState,
                                            enabled = detailsScrollState.maxValue > 0 ||
                                                detailsPanelExpansionPx.floatValue > 0f,
                                        )
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .testTag("viewer-note-details")
                                        .padding(16.dp),
                                ) {
                                    CompositionLocalProvider(
                                        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                                    ) {
                                        NoteDetails(
                                            note,
                                            strings,
                                            onExternalLink,
                                            onOpenNote,
                                            onCopyPageUrl = { url ->
                                                clipboardManager.setText(AnnotatedString(url))
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar(strings.copiedPageUrl)
                                                }
                                            },
                                            tagColorRules,
                                            hiddenTagPrefixes,
                                            noteStructure,
                                            onTagClick,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            state.error?.let {
                Text(
                    strings.error(it),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp),
                )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
