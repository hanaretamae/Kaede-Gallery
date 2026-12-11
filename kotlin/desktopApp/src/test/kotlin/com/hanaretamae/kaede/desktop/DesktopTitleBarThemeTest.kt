package com.hanaretamae.kaede.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.awt.ComposeWindow
import com.hanaretamae.kaede.core.settings.ThemePreference
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.GraphicsEnvironment
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopTitleBarThemeTest {
    @Test(timeout = 20_000)
    fun windowsWindowAppliesSavedDarkModeAndUpdatesItsCaption() {
        assumeTrue(isWindowsDesktop() && !GraphicsEnvironment.isHeadless())
        val dwm = Native.load("dwmapi", DwmThemeReader::class.java)
        verifyTitleBarChanges { handle ->
            val value = IntByReference()
            val result = dwm.DwmGetWindowAttribute(Pointer(handle), 20, value, Int.SIZE_BYTES)
            assumeTrue("DWM immersive dark mode is available", result == 0)
            value.value != 0
        }
    }

    @Test(timeout = 20_000)
    fun linuxWindowPublishesTheSavedAndUpdatedGtkThemeVariant() {
        val xprop = System.getenv("KAEDE_TEST_XPROP")
        assumeTrue(isLinuxDesktop() && !GraphicsEnvironment.isHeadless() && xprop != null)
        verifyTitleBarChanges { handle ->
            val process = ProcessBuilder(
                requireNotNull(xprop),
                "-id", "0x${handle.toString(16)}", "_GTK_THEME_VARIANT",
            ).redirectErrorStream(true).start()
            assertTrue(process.waitFor(3, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
            when (process.inputStream.bufferedReader().use { it.readText() }.substringAfter('=').trim()) {
                "\"dark\"" -> true
                "\"light\"" -> false
                else -> null
            }
        }
    }

    private fun verifyTitleBarChanges(readDarkTheme: (Long) -> Boolean?) {
        val theme = mutableStateOf(ThemePreference.DARK)
        val hostDarkTheme = mutableStateOf(true)
        lateinit var window: ComposeWindow
        var handle = 0L
        SwingUtilities.invokeAndWait {
            window = ComposeWindow().apply {
                setSize(500, 200)
                setContent {
                    DesktopTitleBarTheme(window, desktopDarkTheme(theme.value, hostDarkTheme.value))
                }
            }
            window.isVisible = true
            handle = window.windowHandle
        }
        try {
            fun awaitDarkTheme(expected: Boolean) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
                var actual = readDarkTheme(handle)
                while (actual != expected && System.nanoTime() < deadline) {
                    Thread.sleep(20)
                    actual = readDarkTheme(handle)
                }
                assertEquals(expected, actual)
            }
            awaitDarkTheme(true)
            theme.value = ThemePreference.LIGHT
            awaitDarkTheme(false)
            theme.value = ThemePreference.SYSTEM
            awaitDarkTheme(true)
            hostDarkTheme.value = false
            awaitDarkTheme(false)
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    private interface DwmThemeReader : StdCallLibrary {
        fun DwmGetWindowAttribute(window: Pointer, attribute: Int, value: IntByReference, size: Int): Int
    }
}
