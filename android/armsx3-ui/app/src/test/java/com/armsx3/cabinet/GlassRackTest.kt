package com.armsx3.cabinet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the capsules of the LED wall stand, and what a finger on them means. */
class GlassRackTest {
    private val screens = listOf(GlassPlan.Wide to 813f, GlassPlan.Tall to 640f, GlassPlan.Wide to 1016f)

    private fun rack(plan: GlassPlan, w: Float, n: Int, at: Int, lean: Float = 0f) =
        glassRack(plan, w, lean, FloatArray(n) { if (it == at) 1f else 0f })

    @Test
    fun theSelectionIsAlwaysOnScreen() {
        for ((plan, w) in screens) for (n in listOf(1, 2, 8, 11, 12, 40, 300)) for (at in 0 until n) {
            val r = rack(plan, w, n, at)
            val k = at - r.first
            assertTrue("$n games, $at", k in 0 until r.count)
            val box = r.onScreen(k, plan, w, 0f)
            assertTrue("$n games, $at of them, $w wide: $box", box.left >= 0f && box.right <= w)
        }
    }

    /** With more games than the shader takes, the ones it leaves out must be off the screen. */
    @Test
    fun aLargeLibraryReachesBothEdges() {
        for ((plan, w) in screens) for (at in 0 until 40) {
            val r = rack(plan, w, 40, at)
            assertEquals(GLASS_MAX, r.count)
            if (r.first > 0) assertTrue("$at at $w: left gap", r.onScreen(0, plan, w, 0f).left <= 30f)
            if (r.first + r.count < 40) assertTrue("$at at $w: right gap", r.onScreen(r.count - 1, plan, w, 0f).right >= w - 30f)
        }
    }

    @Test
    fun aFingerFindsItsGame() {
        for ((plan, w) in screens) for (lean in listOf(0f, LEAN, -LEAN)) for (n in listOf(1, 11, 40)) {
            val r = rack(plan, w, n, n / 2, lean)
            for (k in 0 until r.count) {
                val b = r.onScreen(k, plan, w, 20f)
                val y = b.center.y
                assertEquals(r.first + k, r.hit(b.center.x + lean * (b.bottom - y), y, plan, w, 20f, lean))
            }
            assertEquals(-1, r.hit(w / 2, 20f, plan, w, 20f, lean))
        }
    }

    @Test
    fun noGames() = assertEquals(0, glassRack(GlassPlan.Wide, 813f, 0f, FloatArray(0)).count)
}
