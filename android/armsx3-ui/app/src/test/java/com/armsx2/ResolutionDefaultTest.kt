package com.armsx2

import org.junit.Assert.assertEquals
import org.junit.Test

class ResolutionDefaultTest {
    @Test
    fun threeQuartersOnTheNovaAndThe477vOnly() {
        assertEquals(0.75f, DeviceTier.resolutionDefaultFor("Retroid Pocket Nova", "kalama"))
        assertEquals(0.75f, DeviceTier.resolutionDefaultFor("RG 477V", null))
        assertEquals(0.75f, DeviceTier.resolutionDefaultFor("RG477V", "RG477V"))
        assertEquals(1.0f, DeviceTier.resolutionDefaultFor("Odin3", "sun"))
        assertEquals(1.0f, DeviceTier.resolutionDefaultFor("Retroid Pocket 5", "kona"))
        assertEquals(1.0f, DeviceTier.resolutionDefaultFor(null, null))
    }

    @Test
    fun gpuTurboOnTheNovaOnly() {
        assertEquals(true, DeviceTier.gpuTurboDefaultFor("Retroid Pocket Nova", "kalama"))
        assertEquals(false, DeviceTier.gpuTurboDefaultFor("RG 477V", "RG477V"))
        assertEquals(false, DeviceTier.gpuTurboDefaultFor("Odin3", "sun"))
        assertEquals(false, DeviceTier.gpuTurboDefaultFor(null, null))
    }
}
