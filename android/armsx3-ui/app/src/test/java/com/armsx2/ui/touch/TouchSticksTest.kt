package com.armsx2.ui.touch

import org.junit.Assert.assertEquals
import org.junit.Test

/** Leaving the analog sticks out changes nothing else. When that happens is checked in PadShots. */
class TouchSticksTest {
    @Test
    fun onlyTheSticksGo() = listOf(TouchLayout.default(), TouchLayout.defaultPortrait()).forEach { layout ->
        val sticks = setOf(TouchButtonId.L_STICK, TouchButtonId.R_STICK)
        val expected = layout.buttons.map { if (it.id in sticks) it.copy(enabled = false) else it }
        assertEquals(expected, layout.withoutSticks().buttons)
        assertEquals(2, layout.buttons.zip(expected).count { (was, now) -> was != now })
    }
}