package com.hanaretamae.kaede.desktop

import androidx.compose.ui.unit.dp
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class DesktopVideoGeometryTest {
    @Test
    fun squarePixelsKeepTheStoredRatio() {
        val geometry = requireNotNull(
            parseDesktopVideoGeometry("width=360\nheight=640\nsample_aspect_ratio=1:1\n"),
        )
        assertEquals(0, geometry.clockwiseRotation)
        assertFalse(geometry.quarterTurn)
        assertEquals(360f / 640f, geometry.displayRatio, 0.0001f)
    }

    @Test
    fun anamorphicPixelsWidenThePicture() {
        val geometry = requireNotNull(
            parseDesktopVideoGeometry("width=480\nheight=360\nsample_aspect_ratio=4:3\n"),
        )
        assertEquals(16f / 9f, geometry.displayRatio, 0.0001f)
    }

    @Test
    fun counterclockwiseRotationTurnsThePictureClockwiseBackAndSwapsItsSides() {
        val geometry = requireNotNull(
            parseDesktopVideoGeometry(
                "width=640\nheight=360\nsample_aspect_ratio=1:1\nrotation=90\n",
            ),
        )
        assertEquals(270, geometry.clockwiseRotation)
        assertTrue(geometry.quarterTurn)
        assertEquals(360f / 640f, geometry.displayRatio, 0.0001f)

        val upsideDown = requireNotNull(
            parseDesktopVideoGeometry("width=640\nheight=360\nrotation=-180\n"),
        )
        assertEquals(180, upsideDown.clockwiseRotation)
        assertFalse(upsideDown.quarterTurn)
    }

    @Test
    fun unknownOrInvalidValuesFallBackSafely() {
        val unknownAspect = requireNotNull(
            parseDesktopVideoGeometry("width=640\nheight=360\nsample_aspect_ratio=0:1\nrotation=N/A\n"),
        )
        assertEquals(1f, unknownAspect.sampleAspectRatio)
        assertEquals(0, unknownAspect.clockwiseRotation)
        assertNull(parseDesktopVideoGeometry("width=0\nheight=360\n"))
        assertNull(parseDesktopVideoGeometry("height=360\n"))
        assertNull(parseDesktopVideoGeometry(""))
    }

    @Test
    fun fitSizeKeepsTheRatioWithinTheBounds() {
        assertEquals(450.dp to 800.dp, desktopFitSize(9f / 16f, 1000.dp, 800.dp))
        assertEquals(1000.dp to 562.5.dp, desktopFitSize(16f / 9f, 1000.dp, 800.dp))
    }

    @OptIn(ExperimentalPathApi::class)
    @Test
    fun probeReadsTheRotationOfAFictionalVideo() {
        val directory = Files.createTempDirectory("kaede-geometry")
        try {
            val plain = directory.resolve("fictional.mp4")
            val video = directory.resolve("fictional-rotated.mp4")
            fun ffmpeg(vararg arguments: String): Boolean = try {
                val process = ProcessBuilder(listOf("ffmpeg", "-nostdin", "-loglevel", "error") + arguments)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
                process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0
            } catch (_: java.io.IOException) {
                false
            }
            // Copying the stream keeps the display matrix; re-encoding would apply it instead.
            val created = ffmpeg(
                "-f", "lavfi", "-i", "color=c=red:size=64x36:rate=10", "-t", "0.5", plain.toString(),
            ) && ffmpeg("-display_rotation", "90", "-i", plain.toString(), "-c", "copy", video.toString())
            assumeTrue("ffmpeg is needed to create the fictional video", created)

            val geometry = DesktopVideoGeometryProbe.probe(video.toString())
            assumeTrue("ffprobe is needed to read the fictional video", geometry != null)
            assertEquals(64, geometry!!.width)
            assertEquals(36, geometry.height)
            assertTrue(geometry.quarterTurn)
            assertEquals(36f / 64f, geometry.displayRatio, 0.0001f)
        } finally {
            directory.deleteRecursively()
        }
    }
}
