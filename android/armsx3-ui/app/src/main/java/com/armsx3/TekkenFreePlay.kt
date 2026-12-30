package com.armsx3

import java.io.File

/**
 * Takes Tekken 6 and Tekken 6 Bloodline Rebellion out of free play, so that they ask for coins.
 *
 * The I/O board memory that cAmSX3 installs (`usiobackup.bin`) had free play switched on for both.
 * The bundled file is corrected, but it is only written on the first install, so the copies that are
 * already on a device are corrected here, once. Free play picked in the TEST menu afterwards stays.
 *
 * Each game keeps two copies of its record, laid out as [Tekken6Options] describes. The value of
 * option n is the byte at 0x55 + n. Free play is option 32 in Tekken 6 and 33 in Bloodline
 * Rebellion. The option's "was changed" bit stays set: that is how Tekken 6 itself stores free play
 * switched off in the TEST menu (seen on an RG 477V, 2026-12-31).
 */
internal object TekkenFreePlay {
    private class Record(val at: Int, val magic: String, val size: Int, val freePlay: Int)

    private val RECORDS = listOf(
        Record(0x40000, "UK66", 0x10E0, 0x75),
        Record(0x60000, "UK66", 0x10E0, 0x75),
        Record(0x80000, "U6B2", 0x1160, 0x76),
        Record(0xA0000, "U6B2", 0x1160, 0x76),
    )
    private const val MARKER = ".tekken_free_play_off"

    /** Corrects the live file and every game's own copy in [caches], once. Returns the files changed. */
    fun turnOffOnce(caches: File): List<String> = BoardMemory.changeOnce(caches, MARKER, ::turnOff)

    /** Switches free play off in every intact record in [memory]. True when something was changed. */
    fun turnOff(memory: ByteArray): Boolean =
        memory.size == BoardMemory.FILE_SIZE && RECORDS.map { r ->
            val on = BoardMemory.isIntact(memory, r.at, r.magic, r.size) && memory[r.at + r.freePlay].toInt() == 1
            if (on) {
                memory[r.at + r.freePlay] = 0
                BoardMemory.seal(memory, r.at, r.size)
            }
            on
        }.any { it }
}
