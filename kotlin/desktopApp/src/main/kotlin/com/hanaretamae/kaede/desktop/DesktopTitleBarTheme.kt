package com.hanaretamae.kaede.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.awt.ComposeWindow
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener

@Composable
internal fun DesktopTitleBarTheme(window: ComposeWindow, darkTheme: Boolean) {
    DisposableEffect(window, darkTheme) {
        fun applyTheme() {
            if (!window.isDisplayable) return
            val handle = window.windowHandle
            if (handle == 0L) return
            when {
                isWindowsDesktop() -> setWindowsTitleBarTheme(handle, darkTheme)
                isLinuxDesktop() -> LinuxX11Window.open(handle)?.use { it.setTitleBarTheme(darkTheme) }
            }
        }

        val listener = HierarchyListener { event ->
            if (event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong() != 0L) {
                applyTheme()
            }
        }
        window.addHierarchyListener(listener)
        applyTheme()
        onDispose { window.removeHierarchyListener(listener) }
    }
}

private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20

private fun setWindowsTitleBarTheme(windowHandle: Long, darkTheme: Boolean) {
    try {
        val dwm = Native.load("dwmapi", DwmApi::class.java)
        dwm.DwmSetWindowAttribute(
            Pointer(windowHandle),
            DWMWA_USE_IMMERSIVE_DARK_MODE,
            IntByReference(if (darkTheme) 1 else 0),
            Int.SIZE_BYTES,
        )
    } catch (_: LinkageError) {
        // Keep the default frame on systems without DWM.
    } catch (_: SecurityException) {
        // Native library access is optional.
    }
}

private interface DwmApi : StdCallLibrary {
    fun DwmSetWindowAttribute(window: Pointer, attribute: Int, value: IntByReference, size: Int): Int
}
