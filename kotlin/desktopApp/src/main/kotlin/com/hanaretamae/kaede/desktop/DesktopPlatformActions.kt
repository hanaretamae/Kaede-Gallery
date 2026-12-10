@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.desktop



import com.hanaretamae.kaede.ui.gallery.GalleryPlatformStrings
import com.hanaretamae.kaede.core.settings.resolve

import java.awt.Desktop
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.InvalidPathException
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.swing.JOptionPane

internal fun launchDesktopMedia(location: String?, vaultPath: String?, reveal: Boolean): Boolean {
    val path = resolveVaultMediaPath(location, vaultPath)
    return when {
        path == null -> false
        reveal && isLinuxDesktop() -> showInLinuxFileManager(path)
        reveal && isWindowsDesktop() -> showInWindowsFileManager(path)
        isLinuxDesktop() -> launchLinuxOpener(path.toUri().toASCIIString())
        else -> Desktop.isDesktopSupported() &&
            try {
                val desktop = Desktop.getDesktop()
                if (!desktop.isSupported(Desktop.Action.OPEN)) {
                    false
                } else {
                    desktop.open(if (reveal) path.parent.toFile() else path.toFile())
                    true
                }
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: UnsupportedOperationException) {
                false
            }
    }
}

internal fun showDesktopMediaError(reveal: Boolean, strings: GalleryPlatformStrings) {
    JOptionPane.showMessageDialog(
        null,
        if (reveal) strings.mediaNotShownInFileManager else strings.mediaNotOpened,
        "Kaede Gallery",
        JOptionPane.ERROR_MESSAGE,
    )
}

internal fun loadDesktopLicenseText(assetPath: String): String? = try {
    Thread.currentThread().contextClassLoader
        .getResourceAsStream(assetPath)
        ?.bufferedReader()
        ?.use { it.readText() }
} catch (_: IOException) {
    null
}

internal fun launchObsidianNote(notePath: String, vaultPath: String?): Boolean {
    val note = resolveVaultNotePath(notePath, vaultPath)
    val uri = note?.let(::obsidianOpenUri)
    if (uri != null && isWindowsDesktop()) return launchWindowsProtocol(uri)
    if (uri != null && isLinuxDesktop()) return launchLinuxOpener(uri.toASCIIString())
    return uri != null &&
        Desktop.isDesktopSupported() &&
        Desktop.getDesktop().isSupported(Desktop.Action.BROWSE) &&
        try {
            Desktop.getDesktop().browse(uri)
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
}

/**
 * Opens [target] with the Linux desktop's handler through `xdg-open`, discarding its output.
 * AWT's Desktop launcher lets the opened application inherit this process's standard output,
 * so the application could print the note or media path into the app's console log.
 */
internal fun launchLinuxOpener(target: String): Boolean {
    val process = try {
        ProcessBuilder("xdg-open", target)
            .redirectInput(ProcessBuilder.Redirect.from(Path.of("/dev/null").toFile()))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    } catch (_: IOException) {
        return false
    } catch (_: SecurityException) {
        return false
    }
    return try {
        // A handler can keep xdg-open running until it exits; treat that as opened.
        if (process.waitFor(LINUX_OPENER_WAIT_SECONDS, TimeUnit.SECONDS)) process.exitValue() == 0 else true
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    }
}

// Hands the URI straight to the registered protocol handler instead of the browser.
internal fun launchWindowsProtocol(uri: URI): Boolean = try {
    ProcessBuilder("rundll32.exe", "url.dll,FileProtocolHandler", uri.toASCIIString())
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    true
} catch (_: IOException) {
    false
} catch (_: SecurityException) {
    false
}

internal fun setLinuxWallpaper(location: String?, vaultPath: String?): Boolean {
    if (!isGnomeDesktop()) return false
    val image = resolveVaultMediaPath(location, vaultPath) ?: return false
    if (image.fileName.toString().substringAfterLast('.', "").lowercase() !in
        setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")
    ) {
        return false
    }
    val uri = image.toUri().toASCIIString()
    return runGSettings("picture-uri", uri) && runGSettings("picture-uri-dark", uri)
}

internal fun runGSettings(key: String, value: String): Boolean {
    val process = try {
        ProcessBuilder(
            "gsettings",
            "set",
            "org.gnome.desktop.background",
            key,
            value,
        ).redirectInput(ProcessBuilder.Redirect.from(Path.of("/dev/null").toFile()))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    } catch (_: IOException) {
        return false
    } catch (_: SecurityException) {
        return false
    }
    return try {
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            false
        } else {
            process.exitValue() == 0
        }
    } catch (_: InterruptedException) {
        process.destroyForcibly()
        Thread.currentThread().interrupt()
        false
    }
}

internal fun obsidianOpenUri(note: Path): URI? {
    val encodedPath = URLEncoder.encode(note.toString(), StandardCharsets.UTF_8)
    return try {
        URI("obsidian://open?path=$encodedPath")
    } catch (_: URISyntaxException) {
        null
    }
}

internal fun isLinuxDesktop(): Boolean =
    System.getProperty("os.name").lowercase(java.util.Locale.ROOT).contains("linux")

internal fun isWindowsDesktop(): Boolean =
    System.getProperty("os.name").lowercase(java.util.Locale.ROOT).contains("windows")

internal fun isGnomeDesktop(): Boolean =
    isLinuxDesktop() &&
        (System.getenv("XDG_CURRENT_DESKTOP") ?: "")
            .uppercase(java.util.Locale.ROOT).contains("GNOME")

internal fun showInWindowsFileManager(media: Path): Boolean {
    return try {
        selectInWindowsExplorer(media)
    } catch (_: LinkageError) {
        false
    } catch (_: SecurityException) {
        false
    }
}

internal fun showInLinuxFileManager(media: Path): Boolean {
    val process = try {
        ProcessBuilder(linuxFileManagerShowItemsCommand(media))
            .redirectInput(ProcessBuilder.Redirect.from(Path.of("/dev/null").toFile()))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    } catch (_: IOException) {
        return false
    } catch (_: SecurityException) {
        return false
    }
    return try {
        if (!process.waitFor(FILE_MANAGER_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            false
        } else {
            process.exitValue() == 0
        }
    } catch (_: InterruptedException) {
        process.destroyForcibly()
        Thread.currentThread().interrupt()
        false
    }
}

internal fun linuxFileManagerShowItemsCommand(media: Path): List<String> {
    val uri = media.toUri().toASCIIString()
    val quotedUri = uri.replace("\\", "\\\\").replace("'", "\\'")
    return listOf(
        "gdbus",
        "call",
        "--session",
        "--dest=org.freedesktop.FileManager1",
        "--object-path=/org/freedesktop/FileManager1",
        "--method=org.freedesktop.FileManager1.ShowItems",
        "['$quotedUri']",
        "",
    )
}

internal fun resolveVaultMediaPath(location: String?, vaultPath: String?): Path? {
    if (location == null || vaultPath == null) return null
    return try {
        val root = desktopPathOf(vaultPath).toRealPath()
        val media = desktopPathOf(location).toRealPath()
        media.takeIf {
            it.startsWith(root) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS)
        }
    } catch (_: IOException) {
        null
    } catch (_: InvalidPathException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

internal fun resolveVaultNotePath(notePath: String?, vaultPath: String?): Path? {
    if (notePath.isNullOrBlank() || vaultPath.isNullOrBlank()) return null
    return try {
        val root = desktopPathOf(vaultPath).toRealPath()
        val relative = Path.of(notePath)
        if (relative.isAbsolute) return null
        val candidate = root.resolve(relative).normalize()
        if (!candidate.startsWith(root)) return null
        val note = candidate.toRealPath()
        note.takeIf {
            it.startsWith(root) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS)
        }
    } catch (_: IOException) {
        null
    } catch (_: InvalidPathException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

internal const val FILE_MANAGER_TIMEOUT_SECONDS = 10L
internal const val LINUX_OPENER_WAIT_SECONDS = 5L
