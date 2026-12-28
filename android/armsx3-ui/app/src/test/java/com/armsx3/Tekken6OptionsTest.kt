package com.armsx3

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer

/** Tekken 6 must start on its own difficulty and rounds, on new installs and on old ones. */
class Tekken6OptionsTest {
    @get:Rule val folder = TemporaryFolder()

    private val records = listOf(0x40000, 0x60000)
    private val shipped = File("src/main/assets/arcade/config/dev_hdd1/caches/usiobackup.bin").readBytes()

    private fun xor(m: ByteArray, at: Int): Int {
        val b = ByteBuffer.wrap(m)
        return (0 until 0x10E0 step 4).fold(0) { v, i -> v xor b.getInt(at + i) }
    }

    private fun seal(m: ByteArray, at: Int) {
        val b = ByteBuffer.wrap(m)
        b.putInt(at + 0x0C, b.getInt(at + 0x0C) xor xor(m, at))
    }

    /** The file as 0.0.4 installed it: EASY, one round. */
    private fun old(difficulty: Int = 0, rounds: Int = 1) = shipped.copyOf().also { m ->
        records.forEach { at ->
            m[at + 0x11] = 0x6F
            m[at + 0x60] = difficulty.toByte()
            m[at + 0x62] = rounds.toByte()
            m[at + 0x63] = rounds.toByte()
            seal(m, at)
        }
    }

    @Test
    fun theBundledFileLeavesDifficultyAndRoundsAlone() = records.forEach { at ->
        assertEquals("options 11, 13, 14 unset", 0, shipped[at + 0x11].toInt() and 0x68)
        assertEquals("checksum", 0, xor(shipped, at))
        assertEquals("free play stays on", 1, shipped[at + 0x75].toInt())
    }

    @Test
    fun anOldFileBecomesTheBundledOne() {
        val m = old()
        assertTrue(Tekken6Options.repair(m))
        assertArrayEquals(shipped, m)
        assertFalse("nothing left to do", Tekken6Options.repair(m))
    }

    @Test
    fun aPlayersOwnChoiceStays() = listOf(old(difficulty = 3), old(rounds = 3)).forEach { m ->
        val before = m.copyOf()
        assertFalse(Tekken6Options.repair(m))
        assertArrayEquals(before, m)
    }

    @Test
    fun aDamagedOrForeignFileStays() {
        val damaged = old().also { m -> records.forEach { m[it + 0x200] = 0x55 } }
        listOf(damaged, ByteArray(0x100000), ByteArray(10)).forEach { m ->
            val before = m.copyOf()
            assertFalse(Tekken6Options.repair(m))
            assertArrayEquals(before, m)
        }
    }

    @Test
    fun everyCopyIsRepairedButOnlyOnce() {
        val caches = folder.newFolder("caches")
        val live = File(caches, "usiobackup.bin").apply { writeBytes(old()) }
        val own = File(caches, "usiobackup/T6AR00000.bin").apply { parentFile!!.mkdirs(); writeBytes(old()) }
        assertEquals(listOf("usiobackup.bin", "T6AR00000.bin"), Tekken6Options.repairOnce(caches))
        assertArrayEquals(shipped, live.readBytes())
        assertArrayEquals(shipped, own.readBytes())

        // EASY and one round picked by the player later on.
        live.writeBytes(old())
        assertEquals(emptyList<String>(), Tekken6Options.repairOnce(caches))
        assertArrayEquals(old(), live.readBytes())
    }
}
