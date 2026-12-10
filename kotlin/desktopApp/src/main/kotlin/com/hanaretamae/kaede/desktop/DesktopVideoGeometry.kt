package com.hanaretamae.kaede.desktop

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * How a video is meant to be displayed: its stored size, its pixel aspect ratio, and the
 * clockwise rotation from its display matrix. The Linux GStreamer player draws stored frames
 * without either correction, so phone recordings appear sideways and anamorphic video squeezed.
 */
internal data class DesktopVideoGeometry(
    val width: Int,
    val height: Int,
    val sampleAspectRatio: Float,
    val clockwiseRotation: Int,
) {
    /** Whether the picture turns by a quarter, swapping its displayed width and height. */
    val quarterTurn: Boolean get() = clockwiseRotation % 180 != 0

    /** Width over height of the picture as stored, after the pixel aspect ratio. */
    val storedDisplayRatio: Float get() = width * sampleAspectRatio / height

    /** Width over height of the picture as it should appear on screen. */
    val displayRatio: Float get() = if (quarterTurn) 1f / storedDisplayRatio else storedDisplayRatio
}

/** Parses `ffprobe -of default=noprint_wrappers=1` output for the first video stream. */
internal fun parseDesktopVideoGeometry(output: String): DesktopVideoGeometry? {
    val values = output.lineSequence()
        .mapNotNull { line -> line.trim().split('=', limit = 2).takeIf { it.size == 2 } }
        .associate { (key, value) -> key to value }
    val width = values["width"]?.toIntOrNull()?.takeIf { it in 1..MAX_DIMENSION } ?: return null
    val height = values["height"]?.toIntOrNull()?.takeIf { it in 1..MAX_DIMENSION } ?: return null
    // ffprobe reports 0:1 or N/A when the stream does not say; treat that as square pixels.
    val sampleAspectRatio = values["sample_aspect_ratio"]
        ?.split(':')
        ?.takeIf { it.size == 2 }
        ?.let { (numerator, denominator) ->
            val n = numerator.toFloatOrNull()
            val d = denominator.toFloatOrNull()
            if (n != null && d != null && n > 0f && d > 0f) n / d else null
        }
        ?.takeIf { it in MIN_SAMPLE_ASPECT..MAX_SAMPLE_ASPECT }
        ?: 1f
    // The display matrix rotation is counterclockwise; snap it to a quarter turn.
    val counterclockwise = values["rotation"]?.toFloatOrNull()?.takeIf(Float::isFinite) ?: 0f
    val quarters = Math.round(counterclockwise / 90f)
    val clockwiseRotation = Math.floorMod(-quarters * 90, 360)
    return DesktopVideoGeometry(width, height, sampleAspectRatio, clockwiseRotation)
}

internal object DesktopVideoGeometryProbe {
    private const val TIMEOUT_SECONDS = 5L
    private const val MAX_OUTPUT_BYTES = 4 * 1024

    fun command(mediaPath: String): List<String> = listOf(
        desktopToolCommand("ffprobe"),
        "-v",
        "error",
        "-protocol_whitelist",
        "file",
        "-select_streams",
        "v:0",
        "-show_entries",
        "stream=width,height,sample_aspect_ratio:stream_side_data=rotation",
        "-of",
        "default=noprint_wrappers=1",
        mediaPath,
    )

    /** Reads the geometry of a local video file; returns null if ffprobe cannot tell. */
    fun probe(localPath: String): DesktopVideoGeometry? {
        val process = try {
            ProcessBuilder(command(localPath))
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
        process.outputStream.close()
        val output = AtomicReference<ByteArray?>()
        val capture = Thread({
            output.set(
                try {
                    process.inputStream.use { it.readNBytes(MAX_OUTPUT_BYTES) }
                } catch (_: IOException) {
                    null
                },
            )
        }, "kaede-video-geometry-output").apply {
            isDaemon = true
            start()
        }
        return try {
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                null
            } else {
                capture.join(1_000)
                output.get()
                    ?.takeIf { process.exitValue() == 0 }
                    ?.let { parseDesktopVideoGeometry(it.decodeToString()) }
            }
        } catch (_: InterruptedException) {
            process.destroyForcibly()
            Thread.currentThread().interrupt()
            null
        }
    }
}

private const val MAX_DIMENSION = 16_384
private const val MIN_SAMPLE_ASPECT = 0.1f
private const val MAX_SAMPLE_ASPECT = 10f
