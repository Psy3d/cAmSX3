package com.armsx3

import android.content.Context
import android.view.KeyEvent.*
import androidx.test.core.app.ApplicationProvider
import com.armsx2.runtime.MainActivityRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Arcade Controls with romset 3.0 ([PadRemap]) and romset 2.0 (usio files). Needs no game files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class Romset3Check {
    private lateinit var context: Context
    private lateinit var config: File
    private val sent = mutableListOf<Pair<Int, Boolean>>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        MainActivityRuntime.prefs = context.getSharedPreferences("ARMSX2", Context.MODE_PRIVATE)
        MainActivityRuntime.prefs.edit().clear().commit()
        config = File(context.cacheDir, "config").apply { deleteRecursively(); mkdirs() }
    }

    @After
    fun tearDown() = PadRemap.disarm()

    private fun boot(id: String, romset: String) {
        ArcadeControls.apply(context, config, "/games/$id/", romset)
        PadRemap.arm(context, config, "/games/$id/", romset)
    }

    private fun press(code: Int, down: Boolean = true, port: Int = 0): List<Pair<Int, Boolean>>? {
        sent.clear()
        return if (PadRemap.send(port, code, 0, down) { c, _, p -> sent += c to p }) sent.toList() else null
    }

    @Test
    fun noChoiceChangesNothing() = ArcadeControls.games.filter { it.id != "RZST00000" }.forEach { g ->
        boot(g.id, Romset.V3)
        listOf(KEYCODE_BUTTON_THUMBL, KEYCODE_BUTTON_SELECT, KEYCODE_BUTTON_A, KEYCODE_BUTTON_L2, KEYCODE_DPAD_UP)
            .forEach { assertEquals(g.id, null, press(it)); assertEquals(g.id, null, press(it, port = 1)) }
    }

    /** L3 = coin and Back = TEST is what every shipped layout says, for both sets. */
    @Test
    fun coinAndTest() = ArcadeControls.games.forEach { g ->
        assertEquals(g.id, "L3", ArcadeControls.boundButton(context, g.id, "coin"))
        assertEquals(g.id, "Select", ArcadeControls.boundButton(context, g.id, "test"))
    }

    @Test
    fun choiceIsPassedOn() {
        ArcadeControls.set("T6BR00000", "b1", "R2") // Button 1 from X to RT
        boot("T6BR00000", Romset.V3)
        assertEquals(listOf(KEYCODE_BUTTON_X to true), press(KEYCODE_BUTTON_R2))
        assertEquals(emptyList<Any>(), press(KEYCODE_BUTTON_X))              // moved away: nothing
        assertEquals(listOf(KEYCODE_BUTTON_X to false), press(KEYCODE_BUTTON_R2, false))
        assertEquals(listOf(KEYCODE_BUTTON_X to true), press(KEYCODE_BUTTON_R2, port = 1)) // player 2 follows
        assertFalse(File(config, "usio_T6BR00000.yml").exists())             // or it would be changed twice
    }

    @Test
    fun swapAndSharedTarget() {
        ArcadeControls.set("DE4D00000", "p1fire", "R2")
        ArcadeControls.set("DE4D00000", "p2fire", "L2")
        boot("DE4D00000", Romset.V3)
        assertEquals(listOf(KEYCODE_BUTTON_L2 to true), press(KEYCODE_BUTTON_R2))
        assertEquals(listOf(KEYCODE_BUTTON_R2 to true), press(KEYCODE_BUTTON_L2))

        boot("RZST00000", Romset.V3) // fire is RT or RB, as in 2.0
        assertEquals(listOf(KEYCODE_BUTTON_R2 to true), press(KEYCODE_BUTTON_R1))
        press(KEYCODE_BUTTON_R2)
        assertEquals(emptyList<Any>(), press(KEYCODE_BUTTON_R1, false))      // RT still holds it
        assertEquals(listOf(KEYCODE_BUTTON_R2 to false), press(KEYCODE_BUTTON_R2, false))
    }

    @Test
    fun romset2KeepsItsFile() {
        ArcadeControls.set("T6BR00000", "b1", "R2")
        boot("T6BR00000", Romset.V2)
        assertEquals(null, press(KEYCODE_BUTTON_R2))
        assertTrue(File(config, "usio_T6BR00000.yml").readText().contains("Tekken Button 1: R2"))
    }

    /** A game in a ROM folder boots as its bare folder, with no slash after the ID (12-26: all of these did nothing). */
    @Test
    fun bareFolderIsTheGameToo() {
        ArcadeGames.names.keys.forEach { id ->
            listOf("/games/$id", "/games/$id/", "/games/$id/USRDIR/EBOOT.BIN", "/games/${id.lowercase()}")
                .forEach { assertEquals(it, id, ArcadeGames.idInPath(it)) }
        }
        listOf("", "/games/BLUS30160", "/games/DE4D00000_old", "/games/xDE4D00000")
            .forEach { assertEquals(it, null, ArcadeGames.idInPath(it)) }

        val live = File(config, "dev_hdd1/caches/usiobackup.bin").apply { parentFile!!.mkdirs() }
        ArcadePack.prepareBoardBackup(context, config, "/games/T6BR00000")
        live.writeText("tekken")
        ArcadePack.prepareBoardBackup(context, config, "/games/DE4D00000")
        val shipped = context.assets.open("arcade/backups/DE4D00000.bin").use { it.readBytes() }
        assertTrue(live.readBytes().contentEquals(shipped))                  // 3D VIEW off
        ArcadePack.prepareBoardBackup(context, config, "/games/T6BR00000")
        assertEquals("tekken", live.readText())                              // Tekken's settings are back
    }

    @Test
    fun emptyFolders() {
        val game = File(context.cacheDir, "EXVSFB000").apply { deleteRecursively() }
        ArcadePack.makeEmptyFolders("EXVSFB000", game)
        assertFalse(game.exists())
        File(game, "USRDIR/GEF/patch_21_02").mkdirs()
        ArcadePack.makeEmptyFolders("EXVSFB000", game)
        assertTrue(File(game, "USRDIR/GEF/patch_21_02/USB").isDirectory)
    }
}
