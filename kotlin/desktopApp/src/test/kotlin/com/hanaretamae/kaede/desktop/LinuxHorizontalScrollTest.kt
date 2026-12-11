package com.hanaretamae.kaede.desktop

import java.awt.Component
import java.awt.GraphicsEnvironment
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class LinuxHorizontalScrollTest {
    private val component = object : Component() {}

    @BeforeTest
    fun requireLinuxDisplay() {
        assumeTrue("AWT extra mouse buttons require a Linux display", isLinuxDesktop() && !GraphicsEnvironment.isHeadless())
    }

    private fun buttonEvent(id: Int, button: Int) =
        MouseEvent(component, id, 0L, 0, 10, 20, 110, 120, 1, false, button)

    @Test
    fun horizontalScrollButtonPressesBecomeShiftWheelEvents() {
        val left = linuxHorizontalScrollReplacement(buttonEvent(MouseEvent.MOUSE_PRESSED, 4))
        val right = linuxHorizontalScrollReplacement(buttonEvent(MouseEvent.MOUSE_PRESSED, 5))

        // Scrolling right (X11 button 7) is a positive rotation, which Compose reads as scrolling right.
        for ((event, rotation) in listOf(left to -1, right to 1)) {
            event as MouseWheelEvent
            assertEquals(MouseEvent.MOUSE_WHEEL, event.id)
            assertTrue(event.isShiftDown, "Compose reads Shift+wheel as horizontal scrolling.")
            assertEquals(rotation, event.wheelRotation)
            assertEquals(10, event.x)
            assertEquals(20, event.y)
            assertSame(component, event.component)
        }
    }

    @Test
    fun otherHorizontalScrollButtonEventsAreDroppedSoTheyCannotClick() {
        for (id in listOf(MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED)) {
            assertNull(linuxHorizontalScrollReplacement(buttonEvent(id, 4)))
            assertNull(linuxHorizontalScrollReplacement(buttonEvent(id, 5)))
        }
    }

    @Test
    fun ordinaryButtonsAndWheelEventsPassThrough() {
        val primary = buttonEvent(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1)
        val wheel = MouseWheelEvent(
            component, MouseEvent.MOUSE_WHEEL, 0L, 0, 0, 0, 0, false,
            MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, 1,
        )
        assertSame(primary, linuxHorizontalScrollReplacement(primary))
        assertSame(wheel, linuxHorizontalScrollReplacement(wheel))
    }
}
