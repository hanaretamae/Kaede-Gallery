package com.hanaretamae.kaede.desktop

import io.github.kdroidfilter.composemediaplayer.InitialPlayerState
import io.github.kdroidfilter.composemediaplayer.VideoPlayerState
import io.github.kdroidfilter.composemediaplayer.createVideoPlayerState
import io.github.kdroidfilter.composemediaplayer.util.allowComposeMediaPlayerLogging
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.util.concurrent.Executors

private val windowsVideoDisposals by lazy {
    Executors.newSingleThreadExecutor { task ->
        Thread(task, "Kaede video disposal").apply { isDaemon = true }
    }
}

internal fun awaitWindowsVideoDisposals() {
    if (isWindowsDesktop()) windowsVideoDisposals.submit {}.get()
}

/**
 * Video playback through the system media framework (GStreamer on Linux, Media Foundation on
 * Windows), rendered by Compose instead of a native child window. Player errors are reported
 * with [unavailableMessage] because backend messages may contain paths.
 */
internal class ComposeVideoPlayback(
    private val unavailableMessage: String,
) : DesktopVideoPlayback, AutoCloseable {
    val player: VideoPlayerState = run {
        allowComposeMediaPlayerLogging = false
        if (isLinuxDesktop()) GStreamerConsoleOutput.silence()
        // VideoPlayerSurface requires the state returned by the library's factory.
        createVideoPlayerState()
    }
    private val state = MutableStateFlow(DesktopVideoPlaybackState())
    override val playbackState: StateFlow<DesktopVideoPlaybackState> = state.asStateFlow()
    private var activePath: String? = null
    private var rejected = false
    private var lastUnmutedVolume = 1f

    init {
        player.onPlaybackEnded = {
            state.update { it.copy(playing = false, ended = true) }
        }
    }

    /**
     * Opens only an existing, readable local file given by an absolute path, so the player never
     * receives a URI it could resolve over the network.
     */
    suspend fun open(mediaPath: String) {
        if (mediaPath == activePath) return
        activePath = mediaPath
        rejected = false
        state.value = DesktopVideoPlaybackState()
        val localPath = withContext(Dispatchers.IO) { desktopLocalVideoPath(mediaPath) }
        if (localPath == null) {
            rejected = true
            state.value = DesktopVideoPlaybackState(errorMessage = unavailableMessage)
            return
        }
        player.openUri(localPath, InitialPlayerState.PLAY)
    }

    /** Copies the player's state; reads position and duration off the UI thread. */
    suspend fun refresh() {
        val failed = rejected || player.error != null
        val hasMedia = player.hasMedia
        val (position, duration) = if (hasMedia && !failed) {
            withContext(Dispatchers.IO) {
                player.currentTime.toFloat() to player.duration.toFloat()
            }
        } else {
            0f to 0f
        }
        state.update { current ->
            desktopVideoPlaybackState(
                current = current,
                hasMedia = hasMedia,
                playing = player.isPlaying,
                looping = player.loop,
                volume = player.volume,
                speed = player.playbackSpeed,
                positionSeconds = position,
                durationSeconds = duration,
                failed = failed,
                unavailableMessage = unavailableMessage,
            )
        }
    }

    override fun togglePlayback() {
        if (player.isPlaying) {
            player.pause()
            state.update { it.copy(playing = false) }
        } else {
            if (state.value.ended) player.seekTo(0f)
            player.play()
            state.update { it.copy(playing = true, ended = false) }
        }
    }

    override fun setLooping(enabled: Boolean) {
        player.loop = enabled
        state.update { it.copy(looping = enabled) }
    }

    override fun setMuted(enabled: Boolean) {
        if (enabled) {
            if (player.volume > 0f) lastUnmutedVolume = player.volume
            player.volume = 0f
        } else {
            player.volume = lastUnmutedVolume
        }
        state.update { it.copy(muted = enabled, volume = player.volume * 100f) }
    }

    override fun seekTo(seconds: Float) {
        val duration = state.value.durationSeconds
        val target = seconds.takeIf(Float::isFinite)?.coerceIn(0f, duration) ?: return
        if (duration <= 0f) return
        player.seekTo(target / duration * SLIDER_RANGE)
        state.update { it.copy(positionSeconds = target, ended = false) }
    }

    override fun setPlaybackSpeed(speed: Float) {
        player.playbackSpeed = speed
        state.update { it.copy(playbackSpeed = player.playbackSpeed) }
    }

    override fun close() {
        player.onPlaybackEnded = null
        if (isWindowsDesktop()) {
            // On the AWT thread this library version can free the native reader
            // before its cancelled frame-reading job has actually finished.
            windowsVideoDisposals.execute(player::dispose)
        } else {
            player.dispose()
        }
    }

    private companion object {
        // Player seek positions range from 0 to 1000.
        const val SLIDER_RANGE = 1000f
    }
}

internal fun desktopLocalVideoPath(location: String): String? = try {
    val path = desktopPathOf(location)
    if (path.isAbsolute && Files.isRegularFile(path) && Files.isReadable(path)) path.toString() else null
} catch (_: RuntimeException) {
    // InvalidPathException or SecurityException.
    null
}

internal fun desktopVideoPlaybackState(
    current: DesktopVideoPlaybackState,
    hasMedia: Boolean,
    playing: Boolean,
    looping: Boolean,
    volume: Float,
    speed: Float,
    positionSeconds: Float,
    durationSeconds: Float,
    failed: Boolean,
    unavailableMessage: String,
): DesktopVideoPlaybackState = if (failed) {
    current.copy(connected = false, playing = false, errorMessage = unavailableMessage)
} else {
    val ended = current.ended && !playing
    val duration = durationSeconds.takeIf(Float::isFinite)?.coerceAtLeast(0f) ?: 0f
    val position = positionSeconds.takeIf(Float::isFinite)?.coerceAtLeast(0f) ?: 0f
    current.copy(
        connected = hasMedia,
        playing = playing,
        ended = ended,
        looping = looping,
        muted = volume <= 0f,
        volume = volume * 100f,
        // The last position read before the end can fall short of the duration, which left the
        // seek bar short of its end on brief videos.
        positionSeconds = if (ended && duration > 0f) duration else position,
        durationSeconds = duration,
        playbackSpeed = speed,
        errorMessage = null,
    )
}

/**
 * The GStreamer player prints backend errors with `g_printerr`, and those messages can contain
 * media paths. Route them to a handler that drops them so no path reaches the console.
 */
private object GStreamerConsoleOutput {
    private interface PrintHandler : Callback {
        fun invoke(message: Pointer?)
    }

    private interface GlibPrintApi : Library {
        fun g_set_printerr_handler(handler: PrintHandler?): Pointer?
    }

    private val discard = object : PrintHandler {
        override fun invoke(message: Pointer?) = Unit
    }

    @Volatile
    private var installed = false

    @Synchronized
    fun silence() {
        if (installed) return
        // Silencing GLib is best effort; playback works without it.
        try {
            Native.load("glib-2.0", GlibPrintApi::class.java).g_set_printerr_handler(discard)
        } catch (_: Throwable) {
        }
        installed = true
    }
}
