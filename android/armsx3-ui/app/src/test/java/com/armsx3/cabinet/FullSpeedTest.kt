package com.armsx3.cabinet

import org.junit.Assert.assertEquals
import org.junit.Test

class FullSpeedTest {
    private fun FullSpeed.play(seconds: Int, vararg fps: Float) = repeat(seconds * 2) { add(fps[it % fps.size]) }

    @Test fun `a 30 fps game counts as full speed after ten seconds, and is remembered`() {
        var saved = false
        val s = FullSpeed(false) { saved = true }
        s.play(5, 30f, 28f, 32f)
        assertEquals(60f, s.fps)
        s.play(6, 30f, 28f, 32f)
        assertEquals(30f, s.fps)
        assertEquals(true, saved)
        assertEquals(30f, FullSpeed(true).fps)
    }

    @Test fun `a slow 60 fps game stays a 60 fps game`() {
        val s = FullSpeed(false)
        s.play(120, 34f, 29f, 41f, 26f, 47f, 31f)
        assertEquals(60f, s.fps)
    }

    @Test fun `60 fps menus, then 30 fps play for the first time`() {
        var saved = false
        val s = FullSpeed(false) { saved = true }
        s.play(20, 60f)
        s.play(15, 30f)
        assertEquals(60f, s.fps)
        s.play(6, 30f)
        assertEquals(30f, s.fps)
        assertEquals(false, saved)
        s.play(40, 30f)
        assertEquals(true, saved)
    }

    @Test fun `60 fps menus and 30 fps play`() {
        val s = FullSpeed(true)
        s.play(20, 60f)
        assertEquals(60f, s.fps)
        s.play(11, 30f)
        assertEquals(30f, s.fps)
    }
}
