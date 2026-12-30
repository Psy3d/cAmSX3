package com.armsx3

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The I/O board's memory file, and the records the Tekkens keep in it: a four-letter name at 0x00,
 * the size at 0x08, and at 0x0C a word that makes all the record's words XOR to zero.
 */
internal object BoardMemory {
    const val FILE_SIZE = 0x100000
    private const val SIZE = 0x08
    private const val CHECKSUM = 0x0C

    /**
     * Runs [change] on the live file and on every game's own copy in [caches], unless [marker] says
     * that was done before. [change] returns whether it changed the bytes. Returns the files changed.
     */
    fun changeOnce(caches: File, marker: String, change: (ByteArray) -> Boolean): List<String> {
        val done = File(caches, marker)
        if (done.exists()) return emptyList()
        val files = listOf(File(caches, "usiobackup.bin")) +
            File(caches, "usiobackup").listFiles { f -> f.extension == "bin" }.orEmpty().sortedBy { it.name }
        val changed = files.filter { it.isFile && it.length() == FILE_SIZE.toLong() }
            .filter { changeFile(it, change) }.map { it.name }
        caches.mkdirs()
        done.writeText("done")
        return changed
    }

    private fun changeFile(file: File, change: (ByteArray) -> Boolean): Boolean {
        val bytes = file.readBytes()
        if (!change(bytes)) return false
        // Beside it first: a full disk or a killed app must not leave half a file.
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(bytes)
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return true
    }

    /** Whether [m] holds an undamaged record called [magic], [size] bytes long, at [at]. */
    fun isIntact(m: ByteArray, at: Int, magic: String, size: Int): Boolean =
        magic.indices.all { m[at + it] == magic[it].code.toByte() } && word(m, at + SIZE) == size && xor(m, at, size) == 0

    /** Makes the checksum right again after a change. */
    fun seal(m: ByteArray, at: Int, size: Int) {
        val sum = word(m, at + CHECKSUM) xor xor(m, at, size)
        for (i in 0..3) m[at + CHECKSUM + i] = (sum ushr (24 - 8 * i)).toByte()
    }

    private fun word(m: ByteArray, at: Int): Int =
        (0..3).fold(0) { v, i -> (v shl 8) or (m[at + i].toInt() and 0xFF) }

    private fun xor(m: ByteArray, at: Int, size: Int): Int =
        (0 until size step 4).fold(0) { v, i -> v xor word(m, at + i) }
}
