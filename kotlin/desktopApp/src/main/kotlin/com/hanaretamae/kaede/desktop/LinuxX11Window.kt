package com.hanaretamae.kaede.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import java.awt.Dimension
import java.awt.Insets
import java.awt.geom.AffineTransform
import kotlin.math.hypot
import kotlin.math.roundToInt

internal data class X11WindowDimensions(
    val width: Int,
    val height: Int,
)

internal fun awtWindowSizeFromX11(
    dimensions: X11WindowDimensions,
    defaultTransform: AffineTransform,
    insets: Insets,
): Dimension {
    val scaleX = hypot(defaultTransform.scaleX, defaultTransform.shearY)
    val scaleY = hypot(defaultTransform.shearX, defaultTransform.scaleY)
    require(scaleX.isFinite() && scaleX > 0.0)
    require(scaleY.isFinite() && scaleY > 0.0)
    return Dimension(
        (dimensions.width / scaleX).roundToInt() + insets.left + insets.right,
        (dimensions.height / scaleY).roundToInt() + insets.top + insets.bottom,
    )
}

internal class LinuxX11Window private constructor(
    private val x11: X11Api,
    private val display: Pointer,
    private val window: NativeLong,
) : AutoCloseable {
    fun dimensions(): X11WindowDimensions? {
        val root = NativeLongByReference()
        val x = IntByReference()
        val y = IntByReference()
        val width = IntByReference()
        val height = IntByReference()
        val borderWidth = IntByReference()
        val depth = IntByReference()
        if (
            x11.XGetGeometry(
                display,
                window,
                root,
                x,
                y,
                width,
                height,
                borderWidth,
                depth,
            ) == 0
        ) {
            return null
        }
        if (width.value <= 0 || height.value <= 0) return null
        return X11WindowDimensions(width.value, height.value)
    }

    fun setTitleBarTheme(darkTheme: Boolean) {
        val property = x11.XInternAtom(display, "_GTK_THEME_VARIANT", 0)
        val utf8String = x11.XInternAtom(display, "UTF8_STRING", 0)
        val variant = (if (darkTheme) "dark" else "light").encodeToByteArray()
        x11.XChangeProperty(display, window, property, utf8String, 8, PROP_MODE_REPLACE, variant, variant.size)
        x11.XFlush(display)
    }

    override fun close() {
        x11.XCloseDisplay(display)
    }

    companion object {
        fun open(windowId: Long): LinuxX11Window? {
            if (!isLinuxDesktop() || windowId == 0L) {
                return null
            }
            val x11 = try {
                Native.load("X11", X11Api::class.java)
            } catch (_: LinkageError) {
                return null
            } catch (_: SecurityException) {
                return null
            }
            val display = try {
                x11.XOpenDisplay(null)
            } catch (_: LinkageError) {
                null
            } catch (_: SecurityException) {
                null
            } ?: return null
            return LinuxX11Window(x11, display, NativeLong(windowId))
        }
    }
}

private const val PROP_MODE_REPLACE = 0

private interface X11Api : Library {
    fun XOpenDisplay(displayName: String?): Pointer?

    fun XGetGeometry(
        display: Pointer,
        drawable: NativeLong,
        rootReturn: NativeLongByReference,
        xReturn: IntByReference,
        yReturn: IntByReference,
        widthReturn: IntByReference,
        heightReturn: IntByReference,
        borderWidthReturn: IntByReference,
        depthReturn: IntByReference,
    ): Int

    fun XInternAtom(display: Pointer, atomName: String, onlyIfExists: Int): NativeLong

    fun XChangeProperty(
        display: Pointer,
        window: NativeLong,
        property: NativeLong,
        type: NativeLong,
        format: Int,
        mode: Int,
        data: ByteArray,
        elementCount: Int,
    ): Int

    fun XFlush(display: Pointer): Int

    fun XCloseDisplay(display: Pointer): Int
}
