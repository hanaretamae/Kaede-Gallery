package com.hanaretamae.kaede.desktop

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * How a video is meant to be displayed: its stored size, its pixel aspect ratio, and the
 * clockwise rotation from its display matrix. The desktop players draw stored frames without
 * either correction, so phone recordings appear sideways and anamorphic video squeezed.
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
    val sampleAspectRatio = values["sample_aspect_ratio"]?.let(::parseSampleAspectRatio) ?: 1f
    return desktopVideoGeometry(width, height, sampleAspectRatio, values["rotation"])
}

/**
 * Parses the input description `ffmpeg -i` prints for the first video stream. Windows releases
 * bundle ffmpeg without ffprobe. Only the stream line and its display-matrix line are read, so
 * text in the file's metadata is never taken for them.
 */
internal fun parseFfmpegVideoGeometry(output: String): DesktopVideoGeometry? {
    val lines = output.lineSequence().map(String::trim).toList()
    val streamIndex = lines.indexOfFirst { it.startsWith("Stream #") && ": Video: " in it }
    if (streamIndex < 0) return null
    val stream = lines[streamIndex]
    val size = FFMPEG_FRAME_SIZE.find(stream) ?: return null
    val width = size.groupValues[1].toIntOrNull()?.takeIf { it in 1..MAX_DIMENSION } ?: return null
    val height = size.groupValues[2].toIntOrNull()?.takeIf { it in 1..MAX_DIMENSION } ?: return null
    // A container may override the codec's ratio; ffmpeg prints the effective one last.
    val sampleAspectRatio = FFMPEG_SAMPLE_ASPECT.findAll(stream).lastOrNull()
        ?.let { parseSampleAspectRatio("${it.groupValues[1]}:${it.groupValues[2]}") }
        ?: 1f
    val rotation = lines.drop(streamIndex + 1)
        .takeWhile { !it.startsWith("Stream #") }
        .firstOrNull { it.startsWith("Display Matrix:", ignoreCase = true) || it.startsWith("displaymatrix:") }
        ?.let { FFMPEG_ROTATION.find(it)?.groupValues?.get(1) }
    return desktopVideoGeometry(width, height, sampleAspectRatio, rotation)
}

// ffprobe reports 0:1 or N/A when the stream does not say; treat that as square pixels.
private fun parseSampleAspectRatio(value: String): Float? = value.split(':')
    .takeIf { it.size == 2 }
    ?.let { (numerator, denominator) ->
        val n = numerator.toFloatOrNull()
        val d = denominator.toFloatOrNull()
        if (n != null && d != null && n > 0f && d > 0f) n / d else null
    }
    ?.takeIf { it in MIN_SAMPLE_ASPECT..MAX_SAMPLE_ASPECT }

private fun desktopVideoGeometry(
    width: Int,
    height: Int,
    sampleAspectRatio: Float,
    rotation: String?,
): DesktopVideoGeometry {
    // The display matrix rotation is counterclockwise; snap it to a quarter turn.
    val counterclockwise = rotation?.toFloatOrNull()?.takeIf(Float::isFinite) ?: 0f
    val quarters = Math.round(counterclockwise / 90f)
    val clockwiseRotation = Math.floorMod(-quarters * 90, 360)
    return DesktopVideoGeometry(width, height, sampleAspectRatio, clockwiseRotation)
}

internal object DesktopVideoGeometryProbe {
    private const val TIMEOUT_SECONDS = 5L
    private const val MAX_OUTPUT_BYTES = 4 * 1024
    // ffmpeg prints the container's metadata before the streams, so it gets more room.
    private const val MAX_FFMPEG_OUTPUT_BYTES = 64 * 1024

    /** ffprobe where the release bundles it (Linux), otherwise ffmpeg's input description. */
    fun usesFfprobe(osName: String = System.getProperty("os.name")): Boolean =
        !osName.lowercase().contains("windows")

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

    /** Describes the input without writing anything; ffmpeg then exits with an error status. */
    fun ffmpegCommand(mediaPath: String): List<String> = listOf(
        desktopToolCommand("ffmpeg"),
        "-hide_banner",
        "-nostdin",
        "-protocol_whitelist",
        "file",
        "-i",
        mediaPath,
    )

    /** Reads the geometry of a local video file; returns null if the tool cannot tell. */
    fun probe(
        localPath: String,
        osName: String = System.getProperty("os.name"),
    ): DesktopVideoGeometry? = if (usesFfprobe(osName)) {
        run(command(localPath), fromErrorStream = false, MAX_OUTPUT_BYTES)
            ?.takeIf { (_, status) -> status == 0 }
            ?.let { (output, _) -> parseDesktopVideoGeometry(output) }
    } else {
        run(ffmpegCommand(localPath), fromErrorStream = true, MAX_FFMPEG_OUTPUT_BYTES)
            ?.let { (output, _) -> parseFfmpegVideoGeometry(output) }
    }

    /** Runs [command] and returns up to [limit] bytes of one output stream and the exit status. */
    private fun run(command: List<String>, fromErrorStream: Boolean, limit: Int): Pair<String, Int>? {
        val builder = ProcessBuilder(command)
        if (fromErrorStream) {
            builder.redirectOutput(ProcessBuilder.Redirect.DISCARD)
        } else {
            builder.redirectError(ProcessBuilder.Redirect.DISCARD)
        }
        val process = try {
            builder.start()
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
                    val stream = if (fromErrorStream) process.errorStream else process.inputStream
                    stream.use {
                        val captured = it.readNBytes(limit)
                        // Keep draining so a long description cannot block the tool.
                        it.transferTo(java.io.OutputStream.nullOutputStream())
                        captured
                    }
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
                output.get()?.let { it.decodeToString() to process.exitValue() }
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
private val FFMPEG_FRAME_SIZE = Regex("""(?:^|, )(\d{1,5})x(\d{1,5})(?=[ ,]|$)""")
private val FFMPEG_SAMPLE_ASPECT = Regex("""SAR (\d{1,6}):(\d{1,6}) DAR""")
private val FFMPEG_ROTATION = Regex("""rotation of (-?\d{1,4}(?:\.\d+)?) degrees""")
