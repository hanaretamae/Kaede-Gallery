package com.hanaretamae.kaede.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.window.WindowExceptionHandler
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
import com.hanaretamae.kaede.ui.gallery.GalleryViewerMediaState
import com.hanaretamae.kaede.ui.gallery.KaedeGalleryTheme
import com.hanaretamae.kaede.ui.gallery.EnglishGalleryPlaybackStrings
import io.github.kdroidfilter.composemediaplayer.VideoPlayerSurface
import java.awt.Frame
import java.awt.event.MouseEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.swing.SwingUtilities
import kotlin.math.roundToInt
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals

@OptIn(androidx.compose.runtime.tooling.ComposeToolingApi::class, ExperimentalComposeUiApi::class)
class DesktopVideoWindowIntegrationTest {
    @Test(timeout = 20_000)
    fun videoSurfaceAcceptsThePlaybackStateAfterLoading() {
        val fixture = System.getenv("KAEDE_TEST_UI_VIDEO")
        assumeTrue("Requires a fictional video and a display", fixture != null)
        val surfaceReady = CountDownLatch(1)
        val renderFailure = AtomicReference<Throwable?>()
        lateinit var playback: ComposeVideoPlayback
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            playback = ComposeVideoPlayback("Video unavailable")
            window = ComposeWindow().apply {
                exceptionHandler = WindowExceptionHandler { failure ->
                    renderFailure.set(failure)
                    surfaceReady.countDown()
                }
                setSize(640, 480)
                setContent {
                    LaunchedEffect(playback) { playback.open(requireNotNull(fixture)) }
                    if (playback.player.hasMedia) {
                        VideoPlayerSurface(playback.player, Modifier.fillMaxSize()) {}
                        if (playback.player.isPlaying) SideEffect(surfaceReady::countDown)
                    }
                }
                isVisible = true
            }
        }
        try {
            assertTrue(surfaceReady.await(10, TimeUnit.SECONDS), "Video surface did not compose")
            renderFailure.get()?.let { throw AssertionError("Video surface failed to compose", it) }
        } finally {
            SwingUtilities.invokeAndWait {
                window.dispose()
                playback.close()
            }
            awaitWindowsVideoDisposals()
        }
    }

    @Test(timeout = 30_000)
    fun maximizedPlayerAcceptsSpeedSelectionAndFurtherInput() {
        val fixture = System.getenv("KAEDE_TEST_UI_VIDEO")
        assumeTrue("Requires a fictional video and a display", fixture != null)
        val maximized = mutableStateOf(true)
        val repository = object : GalleryRepository {
            override suspend fun queryPage(query: GalleryQuery) =
                RepositoryResult.Success(GalleryPage(emptyList(), 0, 0))
            override suspend fun categories(query: GalleryQuery) =
                RepositoryResult.Success(emptyList<GalleryCategory>())
            override suspend fun noteDetail(noteId: NoteId, safContent: ByteArray?) =
                RepositoryResult.Success<GalleryNoteDetail?>(null)
            override suspend fun notePath(noteId: NoteId) = RepositoryResult.Success<String?>(null)
            override suspend fun mediaLocation(mediaId: MediaId) = RepositoryResult.Success(fixture)
            override suspend fun thumbnail(mediaId: MediaId, size: Int) =
                RepositoryResult.Success<ByteArray?>(null)
        }
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = ComposeWindow().apply {
                title = "Kaede fictional speed regression"
                setSize(800, 600)
                setContent {
                    KaedeGalleryTheme(AppearanceSettings()) {
                        DesktopMediaContent(
                            repository,
                            GalleryViewerMediaState(
                                media = MediaSummary(MediaId(1), NoteId(1), "fictional.md", true, true, 1, 0, 0),
                                location = fixture,
                                locationLoading = false,
                                fullscreen = maximized.value,
                                onToggleFullscreen = {
                                    maximized.value = !maximized.value
                                    window.placement = if (maximized.value) {
                                        androidx.compose.ui.window.WindowPlacement.Maximized
                                    } else {
                                        androidx.compose.ui.window.WindowPlacement.Floating
                                    }
                                },
                            ),
                        )
                    }
                }
                isVisible = true
                extendedState = Frame.MAXIMIZED_BOTH
            }
        }
        fun await(message: String, predicate: () -> Boolean) {
            val deadline = System.nanoTime() + 8_000_000_000L
            while (!predicate() && System.nanoTime() < deadline) Thread.sleep(20)
            assertTrue(predicate(), message)
        }
        fun click(x: Int, y: Int) {
            SwingUtilities.invokeAndWait {
                val target = requireNotNull(SwingUtilities.getDeepestComponentAt(window.contentPane, x, y))
                val point = SwingUtilities.convertPoint(window.contentPane, x, y, target)
                val time = System.currentTimeMillis()
                target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_PRESSED, time,
                    MouseEvent.BUTTON1_DOWN_MASK, point.x, point.y, 1, false, MouseEvent.BUTTON1))
                target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_RELEASED, time + 10,
                    0, point.x, point.y, 1, false, MouseEvent.BUTTON1))
            }
        }
        fun findNode(label: String): SemanticsNode? {
            fun match(node: SemanticsNode): SemanticsNode? {
                val text = node.config.getOrNull(SemanticsProperties.Text)
                val description = node.config.getOrNull(SemanticsProperties.ContentDescription)
                return if (text?.any { it.text == label } == true || description?.contains(label) == true) {
                    node
                } else node.children.firstNotNullOfOrNull(::match)
            }
            return window.semanticsOwners.firstNotNullOfOrNull { match(it.rootSemanticsNode) }
        }
        fun labelShown(label: String): Boolean {
            var shown = false
            SwingUtilities.invokeAndWait { shown = findNode(label) != null }
            return shown
        }
        fun clickLabel(label: String) {
            var node: SemanticsNode? = null
            await("Control is present: $label") {
                SwingUtilities.invokeAndWait { node = findNode(label) }
                node != null
            }
            var center = androidx.compose.ui.geometry.Offset.Zero
            SwingUtilities.invokeAndWait { center = requireNotNull(node).boundsInRoot.center }
            val transform = window.graphicsConfiguration.defaultTransform
            click((center.x / transform.scaleX).roundToInt(), (center.y / transform.scaleY).roundToInt())
        }
        try {
            SwingUtilities.invokeAndWait {
                assertEquals(androidx.compose.ui.window.WindowPlacement.Maximized, window.placement)
            }
            await("Video is playing") { labelShown("Pause video") }
            clickLabel("1.0x")
            Thread.sleep(3_500)
            clickLabel("0.5x")
            await("Menu stays interactive past the controls auto-hide delay") {
                labelShown("0.5x") && labelShown("Pause video")
            }
            clickLabel("Pause video")
            await("Playback pauses") { labelShown("Play video") }
            clickLabel("0.5x")
            clickLabel("2.0x")
            await("Speed selection reaches playback") { labelShown("2.0x") }
            clickLabel("Mute video")
            await("Mute remains operable after speed selection") { labelShown("Unmute video") }
            clickLabel(EnglishGalleryPlaybackStrings.exitFullScreen)
            await("Restore remains operable after speed selection") { !maximized.value }
            SwingUtilities.invokeAndWait {
                assertEquals(androidx.compose.ui.window.WindowPlacement.Floating, window.placement)
            }
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
            awaitWindowsVideoDisposals()
        }
    }
}
