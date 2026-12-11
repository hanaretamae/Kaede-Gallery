package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.model.GalleryCategory
import com.hanaretamae.kaede.core.model.GalleryNoteDetail
import com.hanaretamae.kaede.core.model.GalleryPage
import com.hanaretamae.kaede.core.model.GalleryQuery
import com.hanaretamae.kaede.core.model.MediaId
import com.hanaretamae.kaede.core.model.MediaSummary
import com.hanaretamae.kaede.core.model.NoteId
import com.hanaretamae.kaede.core.repository.GalleryRepository
import com.hanaretamae.kaede.core.repository.RepositoryResult
import com.hanaretamae.kaede.core.settings.AppearanceSettings
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.abs

class GalleryViewerGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private fun showViewer(
        withLongBody: Boolean = false,
        isVideo: Boolean = false,
        tags: List<String> = emptyList(),
        onTagClick: (String) -> Unit = {},
        onHolderCreated: (GalleryViewerStateHolder) -> Unit = {},
        onMediaStateChanged: (GalleryViewerMediaState) -> Unit = {},
        onMediaOnlyChanged: ((Boolean) -> Unit)? = null,
        onPlaybackOverlayVisibilityChanged: (((Boolean) -> Unit) -> Unit) = {},
        onFullscreenChanged: ((Boolean) -> Unit)? = null,
        onWindowFullscreenChanged: ((Boolean) -> Unit)? = null,
        initialWindowFullscreen: Boolean = false,
        onOpenMedia: ((GalleryViewerMediaState) -> Unit)? = null,
        withDraggableControl: Boolean = false,
    ) {
        val media = (1L..2L).map {
            MediaSummary(MediaId(it), NoteId(1), "fictional.md", isVideo, true, 2, 0, 0)
        }
        val note = GalleryNoteDetail(
            NoteId(1), "fictional.md", "Fictional note", null, null, null,
            null, null, null, tags,
            if (withLongBody) "Fictional paragraph. ".repeat(300) else "",
            emptyList(), emptyList(), media,
        )
        val repository = object : GalleryRepository {
            override suspend fun queryPage(query: GalleryQuery) =
                RepositoryResult.Success(GalleryPage(emptyList(), 0, 0))
            override suspend fun categories(query: GalleryQuery) =
                RepositoryResult.Success(emptyList<GalleryCategory>())
            override suspend fun noteDetail(noteId: NoteId, safContent: ByteArray?) =
                RepositoryResult.Success(note)
            override suspend fun notePath(noteId: NoteId) = RepositoryResult.Success("fictional.md")
            override suspend fun mediaLocation(mediaId: MediaId) = RepositoryResult.Success("fictional.png")
            override suspend fun thumbnail(mediaId: MediaId, size: Int) = RepositoryResult.Success(null)
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val holder = remember {
                GalleryViewerStateHolder(repository, scope, media.first()).also(onHolderCreated)
            }
            val windowFullscreen = remember { mutableStateOf(initialWindowFullscreen) }
            KaedeGalleryTheme(AppearanceSettings()) {
                GalleryViewerScreen(
                    stateHolder = holder, onClose = {}, onExternalLink = {},
                    onTagClick = onTagClick,
                    onFullscreenChanged = onFullscreenChanged,
                    windowFullscreen = windowFullscreen.value,
                    onWindowFullscreenChanged = { fullscreen ->
                        windowFullscreen.value = fullscreen
                        onWindowFullscreenChanged?.invoke(fullscreen)
                    },
                    onMediaOnlyChanged = onMediaOnlyChanged,
                    onOpenMedia = onOpenMedia,
                    mediaContent = { mediaState ->
                        onMediaStateChanged(mediaState)
                        mediaState.onPlaybackOverlayVisibilityChanged
                            ?.let(onPlaybackOverlayVisibilityChanged)
                        Box(
                            Modifier.fillMaxSize().testTag("media-area"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(120.dp).background(Color.Red).testTag("image"),
                            )
                            if (withDraggableControl) {
                                // Stands in for a seek slider, which consumes its own drags.
                                Box(
                                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                        .height(48.dp).testTag("draggable-control")
                                        .draggable(rememberDraggableState {}, Orientation.Horizontal),
                                )
                            }
                        }
                    },
                )
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("media-area", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun showDetails() {
        compose.onNodeWithTag("media-area", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-details-toolbar")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun clickingDetailTagInvokesGalleryFilterAction() {
        var selectedTag: String? = null
        showViewer(tags = listOf("fictional/art"), onTagClick = { selectedTag = it })
        showDetails()

        compose.onNodeWithTag("viewer-tag:fictional/art").performClick()

        compose.runOnIdle {
            assertEquals("fictional/art", selectedTag)
        }
    }

    @Test
    fun horizontalTrackpadScrollNavigatesWithoutRequiringDozensOfWheelTicks() {
        showViewer()
        compose.onNodeWithTag("media-area", useUnmergedTree = true).performMouseInput {
            enter(center)
            scroll(3f, ScrollWheel.Horizontal)
        }
        compose.onNodeWithText("2 / 2").assertExists()
    }

    @Test
    fun scrollingLeftReturnsToThePreviousMedia() {
        showViewer()
        val media = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        media.performMouseInput {
            enter(center)
            scroll(3f, ScrollWheel.Horizontal)
        }
        compose.onNodeWithText("2 / 2").assertExists()
        // A new gesture starts after the idle gap.
        compose.mainClock.advanceTimeBy(1_000)
        Thread.sleep(700)
        media.performMouseInput { scroll(-3f, ScrollWheel.Horizontal) }
        compose.onNodeWithText("1 / 2").assertExists()
    }

    @Test
    fun horizontalTrackpadScrollNavigatesBetweenVideosInANote() {
        showViewer(isVideo = true)
        compose.onNodeWithTag("media-area", useUnmergedTree = true).performMouseInput {
            enter(center)
            scroll(3f, ScrollWheel.Horizontal)
        }
        compose.onNodeWithText("2 / 2").assertExists()
    }

    @Test
    fun swipingAVideoNavigatesToTheNextMediaInTheNote() {
        showViewer(isVideo = true)
        compose.onNodeWithTag("media-area", useUnmergedTree = true).performTouchInput {
            swipeLeft(startX = centerX + width / 3f, endX = centerX - width / 3f)
        }
        compose.onNodeWithText("2 / 2").assertExists()
        compose.onNodeWithTag("media-area", useUnmergedTree = true).performTouchInput {
            swipeRight(startX = centerX - width / 3f, endX = centerX + width / 3f)
        }
        compose.onNodeWithText("1 / 2").assertExists()
    }

    @Test
    fun videoPositionInTheNoteStaysClearOfTheBottomControls() {
        showViewer(isVideo = true)
        val media = compose.onNodeWithTag("media-area", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val position = compose.onNodeWithTag("viewer-media-position", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(position.bottom < media.center.y, "A video's position must sit at the top.")
    }

    @Test
    fun imagePositionInTheNoteStaysAtTheBottom() {
        showViewer()
        val media = compose.onNodeWithTag("media-area", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val position = compose.onNodeWithTag("viewer-media-position", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(position.top > media.center.y)
    }

    @Test
    fun draggingAVideoControlDoesNotSwitchMedia() {
        showViewer(isVideo = true, withDraggableControl = true)
        compose.onNodeWithTag("draggable-control", useUnmergedTree = true).performTouchInput {
            swipeLeft(startX = centerX + width / 3f, endX = centerX - width / 3f)
        }
        compose.onNodeWithText("1 / 2").assertExists()
    }

    @Test
    fun horizontalTrackpadGestureKeepsAccumulatingAcrossBriefPauses() {
        showViewer()
        compose.onNodeWithTag("media-area", useUnmergedTree = true).performMouseInput {
            enter(center)
            scroll(1f, ScrollWheel.Horizontal)
            advanceEventTime(350)
            scroll(1f, ScrollWheel.Horizontal)
        }
        compose.onNodeWithText("2 / 2").assertExists()
    }

    @Test
    fun windowFullscreenToolbarRemainsSeparateWhenViewerReturnsToDetails() {
        val fullscreenChanges = mutableListOf<Boolean>()
        showViewer(onWindowFullscreenChanged = fullscreenChanges::add)
        showDetails()

        compose.onNodeWithContentDescription(EnglishGalleryViewerStrings.fullscreen).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-details-toolbar")
                .fetchSemanticsNodes().isEmpty()
        }

        compose.runOnIdle {
            assertEquals(listOf(true), fullscreenChanges)
        }

        compose.onNodeWithTag("media-area", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-details-toolbar")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle {
            assertEquals(listOf(true), fullscreenChanges)
        }
    }

    @Test
    fun videoMediaOnlyStartsWithExitFullscreenAction() {
        var latestMediaState: GalleryViewerMediaState? = null
        val mediaOnlyChanges = mutableListOf<Boolean>()
        val fullscreenChanges = mutableListOf<Boolean>()
        showViewer(
            isVideo = true,
            onMediaStateChanged = { latestMediaState = it },
            onMediaOnlyChanged = mediaOnlyChanges::add,
            onFullscreenChanged = fullscreenChanges::add,
        )
        compose.waitUntil(5_000) { latestMediaState != null }

        compose.runOnIdle {
            val initial = requireNotNull(latestMediaState)
            assertTrue(initial.fullscreen)
            requireNotNull(initial.onToggleFullscreen).invoke()
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-details-toolbar")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle {
            assertEquals(false, requireNotNull(latestMediaState).fullscreen)
            assertEquals(listOf(true, false), mediaOnlyChanges)
            assertEquals(emptyList(), fullscreenChanges)
        }
    }

    @Test
    fun desktopVideoFullscreenControlTogglesViewerFullscreenWithoutChangingHostWindow() {
        val viewerFullscreenChanges = mutableListOf<Boolean>()
        val windowFullscreenChanges = mutableListOf<Boolean>()
        var latestMediaState: GalleryViewerMediaState? = null
        showViewer(
            isVideo = true,
            onMediaStateChanged = { latestMediaState = it },
            onFullscreenChanged = viewerFullscreenChanges::add,
            onWindowFullscreenChanged = windowFullscreenChanges::add,
        )
        compose.waitUntil(5_000) { latestMediaState != null }

        compose.runOnIdle {
            assertTrue(requireNotNull(latestMediaState).fullscreen)
            requireNotNull(latestMediaState).onToggleFullscreen?.invoke()
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-details-toolbar")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle {
            assertEquals(emptyList(), viewerFullscreenChanges)
            assertEquals(emptyList(), windowFullscreenChanges)
            requireNotNull(latestMediaState).onToggleFullscreen?.invoke()
        }
        compose.waitUntil(5_000) { requireNotNull(latestMediaState).fullscreen }
        compose.runOnIdle {
            assertEquals(listOf(true), viewerFullscreenChanges)
            assertEquals(emptyList(), windowFullscreenChanges)
        }
    }

    @Test
    fun playbackSpeedChoicesDoNotResizeTheMediaArea() {
        lateinit var setPlaybackOverlayVisible: (Boolean) -> Unit
        showViewer(
            onPlaybackOverlayVisibilityChanged = { callback ->
                setPlaybackOverlayVisible = callback
            },
        )
        showDetails()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-note-details")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val panel = compose.onNodeWithTag("viewer-note-details")
        val mediaArea = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        val initialMediaHeight = mediaArea
            .fetchSemanticsNode().boundsInRoot.height
        val initialPanelTop = panel.fetchSemanticsNode().boundsInRoot.top

        compose.runOnIdle { setPlaybackOverlayVisible(true) }
        compose.waitUntil(5_000) {
            mediaArea.fetchSemanticsNode().boundsInRoot.height > initialMediaHeight + 1f
        }
        val openMediaHeight = mediaArea.fetchSemanticsNode().boundsInRoot.height
        val openPanelTop = panel.fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            openMediaHeight >= initialMediaHeight,
            "Playback choices must not shrink the media viewport.",
        )
        assertTrue(openPanelTop > initialPanelTop)

        compose.runOnIdle { setPlaybackOverlayVisible(false) }
        compose.waitUntil(5_000) {
            mediaArea.fetchSemanticsNode().boundsInRoot.height <= initialMediaHeight + 1f
        }
        val restoredMediaHeight = mediaArea.fetchSemanticsNode().boundsInRoot.height
        assertTrue(abs(restoredMediaHeight - initialMediaHeight) < 1f)
    }

    @Test
    fun scrollingNoteDetailsAlsoResizesTheMediaArea() {
        showViewer(withLongBody = true)
        showDetails()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-note-details")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val details = compose.onNodeWithTag("viewer-note-details")
        val initialTop = details.fetchSemanticsNode().boundsInRoot.top
        details.performMouseInput {
            enter(center)
            scroll(3f, ScrollWheel.Vertical)
        }
        compose.waitUntil(5_000) {
            details.fetchSemanticsNode().boundsInRoot.top < initialTop
        }
    }

    @Test
    fun videoDetailsKeepMediaVisibleAndReverseScrollCollapsesThePanel() {
        var latestMediaState: GalleryViewerMediaState? = null
        showViewer(
            withLongBody = true,
            isVideo = true,
            onMediaStateChanged = { latestMediaState = it },
        )
        compose.waitUntil(5_000) { latestMediaState != null }
        compose.runOnIdle {
            requireNotNull(latestMediaState).onToggleFullscreen?.invoke()
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-note-details")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val details = compose.onNodeWithTag("viewer-note-details")
        val mediaArea = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        val initialTop = details.fetchSemanticsNode().boundsInRoot.top
        val minimumVideoHeight = with(compose.density) {
            GALLERY_VIEWER_MIN_VIDEO_MEDIA_HEIGHT_DP.dp.toPx()
        }

        details.performMouseInput {
            enter(center)
            scroll(500f, ScrollWheel.Vertical)
        }
        compose.waitUntil(5_000) {
            details.fetchSemanticsNode().boundsInRoot.top < initialTop
        }
        val expandedTop = details.fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            mediaArea.fetchSemanticsNode().boundsInRoot.height >= minimumVideoHeight,
            "Expanding video details must preserve the minimum player area.",
        )

        details.performMouseInput {
            scroll(-2_000f, ScrollWheel.Vertical)
        }
        compose.waitUntil(5_000) {
            details.fetchSemanticsNode().boundsInRoot.top > expandedTop
        }
        assertTrue(
            abs(details.fetchSemanticsNode().boundsInRoot.top - initialTop) < 1f,
            "A reverse scroll must return the details panel after scrolling its content to the top.",
        )
    }

    @Test
    fun touchScrollingNoteDetailsUsesTheMediaExpansionGesture() {
        showViewer(withLongBody = true)
        showDetails()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-note-details")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val details = compose.onNodeWithTag("viewer-note-details")
        val initialTop = details.fetchSemanticsNode().boundsInRoot.top
        val toolbarColorBefore = compose.onNodeWithTag("viewer-details-toolbar")
            .captureToImage().toPixelMap()[1, 1]

        details.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, 90f), 100)
            moveTo(center - Offset(0f, 180f), 100)
            up()
        }
        compose.waitForIdle()
        val expandedTop = details.fetchSemanticsNode().boundsInRoot.top
        assertTrue(expandedTop < initialTop, "Details panel did not expand: $initialTop -> $expandedTop")
        val toolbarColorAfter = compose.onNodeWithTag("viewer-details-toolbar")
            .captureToImage().toPixelMap()[1, 1]
        assertNotEquals(toolbarColorBefore, toolbarColorAfter)
    }

    @Test
    fun detailsDragFinishesPanelExpansionBeforeScrollingContent() {
        showViewer(withLongBody = true)
        showDetails()
        val details = compose.onNodeWithTag("viewer-note-details")
        val initialTop = details.fetchSemanticsNode().boundsInRoot.top
        details.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, 440f), 300)
            up()
        }
        compose.waitForIdle()
        val expandedTop = details.fetchSemanticsNode().boundsInRoot.top
        assertTrue(expandedTop < initialTop - 50f)

        details.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, 180f), 200)
            up()
        }
        compose.waitForIdle()
        assertTrue(
            abs(details.fetchSemanticsNode().boundsInRoot.top - expandedTop) < 1f,
            "Scrolling note content must not repeatedly resize the expanded panel.",
        )
    }

    @Test
    fun scrollingDetailsWithoutOverflowDoesNotShrinkTheImageArea() {
        showViewer()
        showDetails()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-note-details")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val details = compose.onNodeWithTag("viewer-note-details")
        val mediaArea = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        val initialDetailsTop = details.fetchSemanticsNode().boundsInRoot.top
        val initialMediaHeight = mediaArea.fetchSemanticsNode().boundsInRoot.height

        details.performMouseInput {
            enter(center)
            scroll(8f, ScrollWheel.Vertical)
        }
        compose.waitForIdle()

        assertTrue(
            abs(details.fetchSemanticsNode().boundsInRoot.top - initialDetailsTop) < 1f,
            "Details without overflowing content must not change panel size.",
        )
        assertTrue(
            abs(mediaArea.fetchSemanticsNode().boundsInRoot.height - initialMediaHeight) < 1f,
            "Scrolling an empty details panel must not shrink the image area.",
        )
    }

    @Test
    fun viewerToolbarAndMediaViewportEnterWithoutLayoutJump() {
        showViewer()
        val toolbar = compose.onNodeWithTag("viewer-details-toolbar")
        val mediaArea = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        // The viewer opens with media only.
        compose.onAllNodesWithTag("viewer-details-toolbar").assertCountEquals(0)
        mediaArea.performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-details-toolbar")
                .fetchSemanticsNodes().isNotEmpty()
        }
        mediaArea.performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-details-toolbar")
                .fetchSemanticsNodes().isEmpty()
        }
        compose.mainClock.autoAdvance = false
        mediaArea.performClick()
        compose.mainClock.advanceTimeByFrame()
        val initialToolbarHeight = toolbar.fetchSemanticsNode().boundsInRoot.height
        val initialMediaTop = mediaArea.fetchSemanticsNode().boundsInRoot.top

        compose.mainClock.advanceTimeBy(80)
        val intermediateToolbarHeight = toolbar.fetchSemanticsNode().boundsInRoot.height
        val intermediateMediaTop = mediaArea.fetchSemanticsNode().boundsInRoot.top

        compose.mainClock.advanceTimeBy(1_000)
        val finalToolbarHeight = toolbar.fetchSemanticsNode().boundsInRoot.height
        val finalMediaTop = mediaArea.fetchSemanticsNode().boundsInRoot.top

        assertTrue(initialToolbarHeight < intermediateToolbarHeight)
        assertTrue(intermediateToolbarHeight < finalToolbarHeight)
        assertTrue(initialMediaTop < intermediateMediaTop)
        assertTrue(intermediateMediaTop < finalMediaTop)
    }

    @Test
    fun switchingImagesKeepsBothFramesComposedDuringTheTransition() {
        var holder: GalleryViewerStateHolder? = null
        showViewer(onHolderCreated = { holder = it })
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { requireNotNull(holder).showNextMedia() }

        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        val transitioningImages = compose.onAllNodesWithTag("image", useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue(
            transitioningImages.size >= 2,
            "Both media frames should be composed during the animated switch.",
        )

        // The switch uses the motion scheme's spatial spring, which settles within a second.
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertTrue(
            compose.onAllNodesWithTag("image", useUnmergedTree = true)
                .fetchSemanticsNodes().size == 1,
            "The outgoing media frame should be removed when the transition ends.",
        )
    }

    @Test
    fun twoFingerPinchIsNotConsumedByDetailPanelDragging() {
        showViewer()
        val initial = compose.onNodeWithTag("image", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.width
        compose.onNodeWithTag("media-area", useUnmergedTree = true).performTouchInput {
            val middle = center
            down(0, middle - Offset(40f, 0f))
            down(1, middle + Offset(40f, 0f))
            repeat(8) {
                moveTo(0, middle - Offset(50f + it * 8f, 0f))
                moveTo(1, middle + Offset(50f + it * 8f, 0f))
            }
            up(0)
            up(1)
        }
        val zoomed = compose.onNodeWithTag("image", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.width
        assertTrue(zoomed > initial * 1.5f, "Pinch should enlarge the image: $initial -> $zoomed")
    }

    @Test
    fun controlScrollZoomKeepsTheImagePointUnderTheCursor() {
        showViewer()
        val image = compose.onNodeWithTag("image", useUnmergedTree = true)
        val before = image.fetchSemanticsNode().boundsInRoot
        val area = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        val areaBounds = area.fetchSemanticsNode().boundsInRoot
        val focus = Offset(before.right - 20f, before.center.y)
        compose.onRoot().performKeyInput { keyDown(Key.CtrlLeft) }
        area.performMouseInput {
            enter(focus - areaBounds.topLeft)
            scroll(-3f)
        }
        compose.onRoot().performKeyInput { keyUp(Key.CtrlLeft) }
        val after = image.fetchSemanticsNode().boundsInRoot
        assertTrue(after.width > before.width * 1.3f)
        val originalPoint = (focus.x - before.left) / before.width
        val zoomedPoint = (focus.x - after.left) / after.width
        assertTrue(abs(originalPoint - zoomedPoint) < 0.03f, "$before -> $after at $focus")
    }

    @Test
    fun controlScrollZoomGlidesToItsTargetInsteadOfJumping() {
        showViewer()
        val image = compose.onNodeWithTag("image", useUnmergedTree = true)
        val area = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        val before = image.fetchSemanticsNode().boundsInRoot.width
        compose.mainClock.autoAdvance = false
        compose.onRoot().performKeyInput { keyDown(Key.CtrlLeft) }
        area.performMouseInput {
            enter(center)
            scroll(-3f)
        }
        compose.onRoot().performKeyInput { keyUp(Key.CtrlLeft) }

        val widths = (1..60).map {
            compose.mainClock.advanceTimeBy(16)
            image.fetchSemanticsNode().boundsInRoot.width
        }
        val after = widths.last()

        assertTrue(after > before * 1.3f, "The zoom must reach its target: $before -> $after")
        assertTrue(
            widths.any { it > before + 1f && it < after - 1f },
            "The zoom must pass through intermediate sizes: $before, $widths",
        )
    }

    private fun mediaTopAfterOpeningMediaActions(isVideo: Boolean): Pair<Float, Float> {
        var opened = 0
        var mediaState: GalleryViewerMediaState? = null
        showViewer(
            isVideo = isVideo,
            onOpenMedia = { opened++ },
            onMediaStateChanged = { mediaState = it },
        )
        if (isVideo) {
            // Video starts media-only; its fullscreen toggle returns to the details.
            compose.waitUntil(5_000) { mediaState != null }
            compose.runOnIdle { requireNotNull(requireNotNull(mediaState).onToggleFullscreen).invoke() }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("viewer-details-toolbar").fetchSemanticsNodes().isNotEmpty()
            }
        } else {
            showDetails()
        }
        val mediaArea = compose.onNodeWithTag("media-area", useUnmergedTree = true)
        compose.waitForIdle()
        val before = mediaArea.fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithContentDescription("Open media").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Open media") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val after = mediaArea.fetchSemanticsNode().boundsInRoot.top
        compose.onNode(hasText("Open media") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(1, opened) }
        return before to after
    }

    @Test
    fun imageMediaActionsOpenAsAPopupWithoutMovingTheMedia() {
        val (before, after) = mediaTopAfterOpeningMediaActions(isVideo = false)
        assertTrue(abs(after - before) < 1f, "A popup menu must not push the media down.")
    }

    @Test
    fun videoMediaActionsAlsoOpenAsAPopupWithoutMovingTheVideo() {
        val (before, after) = mediaTopAfterOpeningMediaActions(isVideo = true)
        assertTrue(abs(after - before) < 1f, "A popup menu must not push the video down.")
    }
}
