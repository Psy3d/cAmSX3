package com.armsx2.ui.settingshub

import com.armsx2.config.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendedSettingsTest {
    @Test
    fun aNewInstallIsAlreadyOnIt() = assertEquals(0, Settings().offRecommended())

    @Test
    fun everyKeyIsARealSetting() {
        val json = Settings().toJson()
        assertEquals(emptyList<String>(), RECOMMENDED_KEYS.filterNot(json::has))
    }

    @Test
    fun speedGoesBackAndTheRestStays() {
        val mine = Settings().let {
            it.copy(upscaleFloat = 2f, customDriverId = "turnip", ps3 = it.ps3.copy(asyncTexStream = true, audioBufferMs = 90))
        }
        assertTrue(mine.offRecommended() == 2)
        val after = mine.withRecommended()
        assertEquals(0, after.offRecommended())
        assertEquals("turnip", after.customDriverId)
        assertEquals(90, after.ps3.audioBufferMs)
    }
}