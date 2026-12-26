package com.armsx2

import com.armsx2.ui.home.ScreensaverStyle
import org.junit.Assert.assertEquals
import org.junit.Test

/** The screensaver App settings picked is the one that comes on; Shuffle, last in the list, shows both. */
class ScreensaverStyleTest {
    private fun shown(style: String): Set<Boolean> =
        (0 until 200).map { ScreensaverStyle.drawsWaves(style, kotlin.random.Random(it)) }.toSet()

    @Test fun ledWall() = assertEquals(setOf(false), shown(ScreensaverStyle.LED_WALL))

    @Test fun redWaves() = assertEquals(setOf(true), shown(ScreensaverStyle.RED_WAVES))

    @Test fun shuffleShowsBoth() = assertEquals(setOf(false, true), shown(ScreensaverStyle.SHUFFLE))

    @Test fun shuffleIsLast() = assertEquals(ScreensaverStyle.SHUFFLE, ScreensaverStyle.ALL.last())
}