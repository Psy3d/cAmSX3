package com.armsx3

import java.io.File

/**
 * Puts Tekken 6 back on its own difficulty and round count.
 *
 * Up to 0.0.4 the I/O board memory that cAmSX3 installs (`usiobackup.bin`) had Tekken 6 set to EASY
 * and one round. That file is only written on the first install and the game keeps it from then on,
 * so correcting the bundled one does not reach a phone that already has it.
 *
 * Tekken 6 keeps two copies of its record, in the 64 KB pages 4 and 6. In a record:
 *  - 0x00 "UK66", 0x08 the size (0x10E0), 0x0C a word that makes all words XOR to zero
 *  - 0x10 one bit per option (option n = bit n % 8 of byte n / 8): was it changed from the default?
 *  - 0x60 difficulty (option 11), 0x62 / 0x63 rounds in a 1P / VS game (options 13 and 14)
 *
 * A record is changed only when it still holds exactly those three values, and only once: whoever
 * picks EASY and one round in the TEST menu afterwards keeps it. Free play is [TekkenFreePlay]'s.
 */
internal object Tekken6Options {
    private const val RECORD_SIZE = 0x10E0
    private const val DIFFICULTY = 0x60
    private const val ROUNDS_1P = 0x62
    private const val ROUNDS_VS = 0x63

    /** Options 11, 13 and 14 in the second byte of the option bits. */
    private const val FLAGS = 0x11
    private const val FLAG_BITS = 0x68

    private val RECORDS = listOf(0x40000, 0x60000)
    private const val MARKER = ".tekken6_options_repaired"

    /** Repairs the live file and every game's own copy in [caches], once. Returns the files changed. */
    fun repairOnce(caches: File): List<String> = BoardMemory.changeOnce(caches, MARKER, ::repair)

    /** Repairs both records in [memory] where needed. True when something was changed. */
    fun repair(memory: ByteArray): Boolean =
        memory.size == BoardMemory.FILE_SIZE && RECORDS.map { repairRecord(memory, it) }.any { it }

    private fun repairRecord(m: ByteArray, at: Int): Boolean {
        if (!BoardMemory.isIntact(m, at, "UK66", RECORD_SIZE)) return false
        if (m[at + FLAGS].toInt() and FLAG_BITS != FLAG_BITS) return false
        if (m[at + DIFFICULTY].toInt() != 0 || m[at + ROUNDS_1P].toInt() != 1 || m[at + ROUNDS_VS].toInt() != 1) return false

        m[at + FLAGS] = (m[at + FLAGS].toInt() and FLAG_BITS.inv()).toByte()
        m[at + ROUNDS_1P] = 0
        m[at + ROUNDS_VS] = 0
        BoardMemory.seal(m, at, RECORD_SIZE)
        return true
    }
}
