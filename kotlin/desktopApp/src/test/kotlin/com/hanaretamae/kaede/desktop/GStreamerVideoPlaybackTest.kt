package com.hanaretamae.kaede.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GStreamerVideoPlaybackTest {
    @Test
    fun onlyLinuxUsesGStreamer() {
        assertTrue(desktopVideoUsesGStreamer("Linux"))
        assertFalse(desktopVideoUsesGStreamer("Windows 11"))
        assertFalse(desktopVideoUsesGStreamer("Mac OS X"))
    }

    @Test
    fun mapsPlayerStateToSharedControls() {
        val state = desktopVideoPlaybackState(
            current = DesktopVideoPlaybackState(),
            hasMedia = true,
            playing = true,
            looping = true,
            volume = 0.5f,
            speed = 1.5f,
            positionSeconds = 12f,
            durationSeconds = 60f,
            failed = false,
            unavailableMessage = "Video unavailable",
        )
        assertTrue(state.connected)
        assertTrue(state.playing)
        assertTrue(state.looping)
        assertFalse(state.muted)
        assertEquals(50f, state.volume)
        assertEquals(1.5f, state.playbackSpeed)
        assertEquals(12f, state.positionSeconds)
        assertEquals(60f, state.durationSeconds)
        assertNull(state.errorMessage)
    }

    @Test
    fun zeroVolumeIsMutedAndInvalidTimesAreClamped() {
        val state = desktopVideoPlaybackState(
            current = DesktopVideoPlaybackState(),
            hasMedia = true,
            playing = false,
            looping = false,
            volume = 0f,
            speed = 1f,
            positionSeconds = Float.NaN,
            durationSeconds = -1f,
            failed = false,
            unavailableMessage = "Video unavailable",
        )
        assertTrue(state.muted)
        assertEquals(0f, state.positionSeconds)
        assertEquals(0f, state.durationSeconds)
    }

    @Test
    fun endedStateClearsOnlyWhenPlaybackResumes() {
        val ended = DesktopVideoPlaybackState(connected = true, ended = true)
        fun map(playing: Boolean) = desktopVideoPlaybackState(
            ended, true, playing, false, 1f, 1f, 10f, 10f, false, "Video unavailable",
        )
        assertTrue(map(playing = false).ended)
        assertFalse(map(playing = true).ended)
    }

    @Test
    fun endedPlaybackFillsTheSeekBarEvenIfTheLastPositionWasShort() {
        val ended = DesktopVideoPlaybackState(connected = true, ended = true)
        val state = desktopVideoPlaybackState(
            ended, true, false, false, 1f, 1f, 1.75f, 2f, false, "Video unavailable",
        )
        assertEquals(2f, state.positionSeconds)

        val playing = desktopVideoPlaybackState(
            DesktopVideoPlaybackState(connected = true), true, true, false, 1f, 1f, 1.75f, 2f,
            false, "Video unavailable",
        )
        assertEquals(1.75f, playing.positionSeconds)
    }

    @Test
    fun errorsUseTheGenericMessageInsteadOfBackendDetails() {
        val state = desktopVideoPlaybackState(
            current = DesktopVideoPlaybackState(connected = true, playing = true),
            hasMedia = true,
            playing = true,
            looping = false,
            volume = 1f,
            speed = 1f,
            positionSeconds = 0f,
            durationSeconds = 0f,
            failed = true,
            unavailableMessage = "Video unavailable",
        )
        assertFalse(state.connected)
        assertFalse(state.playing)
        assertEquals("Video unavailable", state.errorMessage)
    }
}

class GStreamerLocalVideoPathTest {
    @Test
    fun acceptsOnlyExistingReadableAbsoluteFiles() {
        val directory = java.nio.file.Files.createTempDirectory("kaede-gst-path-")
        try {
            val video = java.nio.file.Files.createFile(directory.resolve("fictional clip.webm"))
            assertEquals(video.toString(), gstreamerLocalVideoPath(video.toString()))
            assertNull(gstreamerLocalVideoPath(directory.toString()))
            assertNull(gstreamerLocalVideoPath(directory.resolve("missing.webm").toString()))
            assertNull(gstreamerLocalVideoPath("fictional clip.webm"))
            assertNull(gstreamerLocalVideoPath("https://example.invalid/fictional.webm"))
            assertNull(gstreamerLocalVideoPath("file:///fictional.webm"))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
