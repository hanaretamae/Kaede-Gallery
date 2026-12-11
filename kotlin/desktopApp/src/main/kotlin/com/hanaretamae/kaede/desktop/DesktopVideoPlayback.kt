package com.hanaretamae.kaede.desktop

import kotlinx.coroutines.flow.StateFlow

/** Playback controls shared by the desktop video backends. */
internal interface DesktopVideoPlayback {
    val playbackState: StateFlow<DesktopVideoPlaybackState>

    fun togglePlayback()

    fun setLooping(enabled: Boolean)

    fun setMuted(enabled: Boolean)

    fun seekTo(seconds: Float)

    fun setPlaybackSpeed(speed: Float)
}

internal data class DesktopVideoPlaybackState(
    val connected: Boolean = false,
    val playing: Boolean = false,
    val ended: Boolean = false,
    val looping: Boolean = false,
    val muted: Boolean = false,
    val volume: Float = 100f,
    val positionSeconds: Float = 0f,
    val durationSeconds: Float = 0f,
    val playbackSpeed: Float = 1f,
    val errorMessage: String? = null,
)

internal fun formatDesktopVideoDuration(seconds: Float): String {
    val totalSeconds = seconds.takeIf(Float::isFinite)?.coerceAtLeast(0f)?.toInt() ?: 0
    val hours = totalSeconds / 3_600
    val minutes = totalSeconds / 60 % 60
    val remainder = totalSeconds % 60
    val minuteText = minutes.toString().padStart(2, '0')
    val secondText = remainder.toString().padStart(2, '0')
    return if (hours > 0) {
        "${hours.toString().padStart(2, '0')}:$minuteText:$secondText"
    } else {
        "$minuteText:$secondText"
    }
}
