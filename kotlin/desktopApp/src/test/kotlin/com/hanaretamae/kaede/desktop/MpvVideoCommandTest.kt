package com.hanaretamae.kaede.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MpvVideoCommandTest {
    @Test
    fun embeddedPlaybackIsLimitedToSupportedDesktopPlatforms() {
        assertFalse(MpvVideoCommand.supportsEmbeddedPlayback("Linux"))
        assertTrue(MpvVideoCommand.supportsEmbeddedPlayback("Windows 11"))
        assertFalse(MpvVideoCommand.supportsEmbeddedPlayback("Mac OS X"))
    }

    @Test
    fun inAppPlaybackControlsAreEnabledOnSupportedDesktopPlatforms() {
        assertFalse(MpvVideoCommand.supportsInAppControls("Linux"))
        assertTrue(MpvVideoCommand.supportsInAppControls("Windows 11"))
        assertFalse(MpvVideoCommand.supportsInAppControls("Mac OS X"))
    }

    @Test
    fun launchesOnlyTheSelectedLocalMediaWithoutUserConfigOrScripts() {
        val mediaPath = "-example vault/video clip.mp4"

        assertEquals(
            listOf(
                "mpv",
                "--no-config",
                "--no-load-scripts",
                "--osc=no",
                "--osd-level=1",
                "--input-default-bindings=no",
                "--no-ytdl",
                "--autoload-files=no",
                "--sub-auto=no",
                "--audio-file-auto=no",
                "--loop-file=no",
                "--keep-open=yes",
                "--force-window=yes",
                "--wid=42",
                "--",
                mediaPath,
            ),
            MpvVideoCommand.arguments(42, mediaPath, "Windows 11"),
        )
    }

    @Test
    fun windowsUsesNativeEmbeddedVideoOutput() {
        assertFalse("--vo=x11" in MpvVideoCommand.arguments(42, "video.mp4", "Windows"))
    }

    @Test
    fun windowsDisablesNativeControlsWhenUsingPrivateNamedPipe() {
        val endpoint = windowsMpvPipePath()
        val arguments = MpvVideoCommand.arguments(42, "fictional.mp4", "Windows 11", endpoint)

        assertTrue(endpoint.startsWith("\\\\.\\pipe\\kaede-mpv-"))
        assertNotEquals(endpoint, windowsMpvPipePath())
        assertTrue("--input-ipc-server=$endpoint" in arguments)
        assertTrue("--osc=no" in arguments)
        assertTrue("--osd-level=1" in arguments)
        assertTrue("--input-default-bindings=no" in arguments)
    }

    @Test
    fun playbackDurationUsesClockFormatting() {
        assertEquals("01:05", formatDesktopVideoDuration(65f))
        assertEquals("01:02:03", formatDesktopVideoDuration(3_723f))
        assertEquals("00:00", formatDesktopVideoDuration(Float.NaN))
    }

    @Test
    fun ipcCommandsPreserveBooleanArgumentsForPauseAndResume() {
        assertEquals(
            """{"command":["set_property","pause",false]}""",
            encodeMpvCommand(listOf("set_property", "pause", false)),
        )
    }
}
