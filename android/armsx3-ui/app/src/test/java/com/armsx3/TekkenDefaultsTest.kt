package com.armsx3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Nothing is set for the four Tekkens, on new installs and on old ones. */
class TekkenDefaultsTest {
    @get:Rule val folder = TemporaryFolder()

    private val panel = "Input/Output:\n  USIO handler mode: Fighting Games\n"
    private val blankId = "System:\n  Console PSID: 0x00000000000000000000000000000000\n"
    private val shipped = File("src/main/assets/arcade/config/custom_configs")

    private fun config(id: String) = File(folder.root, "custom_configs/config_$id.yml").apply { parentFile!!.mkdirs() }

    @Test
    fun theAppShipsNothingButTag2sConsoleId() {
        listOf("T6AR00000", "T6BR00000", "TTT2U0000").forEach { assertFalse(it, File(shipped, "config_$it.yml").exists()) }
        assertEquals(blankId, File(shipped, "config_TTT2A0000.yml").readText().replace("\r\n", "\n"))
    }

    @Test
    fun oldFilesGoOnce() {
        config("T6AR00000").writeText(panel)
        config("T6BR00000").writeText(panel.replace("\n", "\r\n"))
        config("TTT2A0000").writeText("Core:\n  LLVM Precompilation: false\n$panel$blankId")
        config("RZST00000").writeText("Input/Output:\n  USIO handler mode: Shooter Games\n")
        assertEquals(listOf("T6AR00000", "T6BR00000", "TTT2A0000"), TekkenDefaults.cleanOnce(folder.root))
        assertFalse(config("T6AR00000").exists())
        assertFalse(config("T6BR00000").exists())
        assertEquals(blankId, config("TTT2A0000").readText())
        assertEquals("Input/Output:\n  USIO handler mode: Shooter Games\n", config("RZST00000").readText())
        assertEquals(emptyList<String>(), TekkenDefaults.cleanOnce(folder.root))
    }

    @Test
    fun aPlayersOwnFileStays() {
        val own = "Video:\n  Resolution Scale: 50\n$panel"
        config("T6BR00000").writeText(own)
        assertEquals(emptyList<String>(), TekkenDefaults.cleanOnce(folder.root))
        assertEquals(own, config("T6BR00000").readText())
    }
}
