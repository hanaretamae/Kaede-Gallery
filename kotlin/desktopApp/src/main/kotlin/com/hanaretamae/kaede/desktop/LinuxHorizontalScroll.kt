package com.hanaretamae.kaede.desktop

import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent

/**
 * X11 delivers horizontal scrolling (two-finger trackpad swipes and tilt wheels) as core
 * pointer buttons 6 and 7. AWT reports them as mouse buttons 4 and 5 instead of wheel events,
 * so Compose never sees horizontal scrolling on Linux. This queue replaces each press with a
 * Shift+wheel event, which Compose reads as horizontal scrolling, and drops the rest of the
 * button's events so they cannot act as clicks.
 */
internal fun installLinuxHorizontalScroll() {
    Toolkit.getDefaultToolkit().systemEventQueue.push(LinuxHorizontalScrollEventQueue())
}

private class LinuxHorizontalScrollEventQueue : EventQueue() {
    override fun dispatchEvent(event: AWTEvent) {
        when (val replacement = linuxHorizontalScrollReplacement(event)) {
            null -> Unit
            else -> super.dispatchEvent(replacement)
        }
    }
}

/**
 * AWT button 4 is X11 button 6 (scroll left); AWT button 5 is X11 button 7 (scroll right).
 * Scrolling right shows the next media, as a leftward touch swipe does: with natural scrolling,
 * moving two fingers to the left scrolls right. The viewer treats a negative horizontal delta
 * as "next", so scrolling right becomes a negative rotation.
 */
internal fun linuxHorizontalWheelRotation(awtButton: Int): Int? = when (awtButton) {
    4 -> 1
    5 -> -1
    else -> null
}

/**
 * Returns the event to dispatch in place of [event]: a horizontal wheel event for a horizontal
 * scroll button press, `null` to drop that button's other events, or [event] itself.
 */
internal fun linuxHorizontalScrollReplacement(event: AWTEvent): AWTEvent? {
    if (event !is MouseEvent || event is MouseWheelEvent) return event
    val rotation = linuxHorizontalWheelRotation(event.button) ?: return event
    if (event.id != MouseEvent.MOUSE_PRESSED) return null
    return MouseWheelEvent(
        event.component,
        MouseEvent.MOUSE_WHEEL,
        event.`when`,
        (event.modifiersEx or InputEvent.SHIFT_DOWN_MASK) and
            (InputEvent.BUTTON1_DOWN_MASK or InputEvent.BUTTON2_DOWN_MASK or
                InputEvent.BUTTON3_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK or
                InputEvent.CTRL_DOWN_MASK or InputEvent.ALT_DOWN_MASK or
                InputEvent.META_DOWN_MASK or InputEvent.ALT_GRAPH_DOWN_MASK),
        event.x,
        event.y,
        event.xOnScreen,
        event.yOnScreen,
        0,
        false,
        MouseWheelEvent.WHEEL_UNIT_SCROLL,
        1,
        rotation,
    )
}
