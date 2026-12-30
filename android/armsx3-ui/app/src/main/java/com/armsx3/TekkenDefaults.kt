package com.armsx3

import java.io.File

/**
 * The four Tekkens run on the global settings, with nothing set for them by the app.
 *
 * Up to 0.0.4 cAmSX3 installed a settings file for each. Three of them held only the control panel
 * type the core uses anyway. Tag 2's also switched precompilation off, which keeps its saved SPU
 * code from being loaded at boot. What stays is its blank console ID: without a file every install
 * has a random one, and the other games that check a USB key are given a blank one too.
 *
 * Installs that already have those files are cleaned up here, once. A file that holds anything else,
 * so one the player changed, is left alone.
 */
internal object TekkenDefaults {
    private const val MARKER = ".tekken_defaults"
    private const val PANEL = "Input/Output:\n  USIO handler mode: Fighting Games"
    private const val BLANK_ID = "System:\n  Console PSID: 0x00000000000000000000000000000000"
    private const val OLD_TAG2 = "Core:\n  LLVM Precompilation: false\n$PANEL\n$BLANK_ID"

    /** Returns the games whose file was changed or removed. */
    fun cleanOnce(configDir: File): List<String> {
        val done = File(configDir, MARKER)
        if (done.exists()) return emptyList()
        val folder = File(configDir, "custom_configs")
        val changed = listOf("T6AR00000", "T6BR00000", "TTT2U0000").filter { id ->
            File(folder, "config_$id.yml").let { it.isFile && lines(it) == PANEL && it.delete() }
        }.toMutableList()
        val tag2 = File(folder, "config_TTT2A0000.yml")
        if (tag2.isFile && lines(tag2) == OLD_TAG2) {
            tag2.writeText("$BLANK_ID\n")
            changed += "TTT2A0000"
        }
        configDir.mkdirs()
        done.writeText("done")
        return changed
    }

    private fun lines(file: File) = file.readLines().map { it.trimEnd() }.filter { it.isNotEmpty() }.joinToString("\n")
}
