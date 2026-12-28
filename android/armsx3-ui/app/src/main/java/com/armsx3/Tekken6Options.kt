package com.armsx3

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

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
 * picks EASY and one round in the TEST menu afterwards keeps it. Free play and the rest stay.
 */
internal object Tekken6Options {
    private const val FILE_SIZE = 0x100000
    private const val RECORD_SIZE = 0x10E0
    private const val CHECKSUM = 0x0C
    private const val DIFFICULTY = 0x60
    private const val ROUNDS_1P = 0x62
    private const val ROUNDS_VS = 0x63

    /** Options 11, 13 and 14 in the second byte of the option bits. */
    private const val FLAGS = 0x11
    private const val FLAG_BITS = 0x68

    private val RECORDS = listOf(0x40000, 0x60000)
    private val MAGIC = "UK66".toByteArray(Charsets.US_ASCII)
    private const val MARKER = ".tekken6_options_repaired"

    /** Repairs the live file and every game's own copy in [caches], once. Returns the files changed. */
    fun repairOnce(caches: File): List<String> {
        val marker = File(caches, MARKER)
        if (marker.exists()) return emptyList()
        val files = listOf(File(caches, "usiobackup.bin")) +
            File(caches, "usiobackup").listFiles { f -> f.extension == "bin" }.orEmpty().sortedBy { it.name }
        val changed = files.filter { it.isFile && it.length() == FILE_SIZE.toLong() }.filter(::repairFile).map { it.name }
        caches.mkdirs()
        marker.writeText("done")
        return changed
    }

    private fun repairFile(file: File): Boolean {
        val bytes = file.readBytes()
        if (!repair(bytes)) return false
        // Beside it first: a full disk or a killed app must not leave half a file.
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(bytes)
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return true
    }

    /** Repairs both records in [memory] where needed. True when something was changed. */
    fun repair(memory: ByteArray): Boolean =
        memory.size == FILE_SIZE && RECORDS.map { repairRecord(memory, it) }.any { it }

    private fun repairRecord(m: ByteArray, at: Int): Boolean {
        if (MAGIC.indices.any { m[at + it] != MAGIC[it] } || word(m, at + 8) != RECORD_SIZE) return false
        if (xor(m, at) != 0) return false
        if (m[at + FLAGS].toInt() and FLAG_BITS != FLAG_BITS) return false
        if (m[at + DIFFICULTY].toInt() != 0 || m[at + ROUNDS_1P].toInt() != 1 || m[at + ROUNDS_VS].toInt() != 1) return false

        m[at + FLAGS] = (m[at + FLAGS].toInt() and FLAG_BITS.inv()).toByte()
        m[at + ROUNDS_1P] = 0
        m[at + ROUNDS_VS] = 0
        val sum = word(m, at + CHECKSUM) xor xor(m, at)
        for (i in 0..3) m[at + CHECKSUM + i] = (sum ushr (24 - 8 * i)).toByte()
        return true
    }

    private fun word(m: ByteArray, at: Int): Int =
        (0..3).fold(0) { v, i -> (v shl 8) or (m[at + i].toInt() and 0xFF) }

    private fun xor(m: ByteArray, at: Int): Int =
        (0 until RECORD_SIZE step 4).fold(0) { v, i -> v xor word(m, at + i) }
}
