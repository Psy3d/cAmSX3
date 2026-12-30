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

/** Tekken 6 and Bloodline Rebellion must ask for coins, on new installs and on old ones. */
class TekkenFreePlayTest {
    @get:Rule val folder = TemporaryFolder()

    private class Rec(val at: Int, val size: Int, val freePlay: Int)
    private val tekken6 = listOf(Rec(0x40000, 0x10E0, 0x75), Rec(0x60000, 0x10E0, 0x75))
    private val rebellion = listOf(Rec(0x80000, 0x1160, 0x76), Rec(0xA0000, 0x1160, 0x76))
    private val shipped = File("src/main/assets/arcade/config/dev_hdd1/caches/usiobackup.bin").readBytes()

    private fun xor(m: ByteArray, r: Rec): Int {
        val b = ByteBuffer.wrap(m)
        return (0 until r.size step 4).fold(0) { v, i -> v xor b.getInt(r.at + i) }
    }

    private fun freePlay(records: List<Rec>, from: ByteArray = shipped) = from.copyOf().also { m ->
        records.forEach { r ->
            m[r.at + r.freePlay] = 1
            val b = ByteBuffer.wrap(m)
            b.putInt(r.at + 0x0C, b.getInt(r.at + 0x0C) xor xor(m, r))
        }
    }

    @Test
    fun theBundledFileAsksForCoins() {
        (tekken6 + rebellion).forEach { r ->
            assertEquals("free play", 0, shipped[r.at + r.freePlay].toInt())
            assertEquals("checksum", 0, xor(shipped, r))
        }
        assertFalse(TekkenFreePlay.turnOff(shipped.copyOf()))
    }

    @Test
    fun anOldFileBecomesTheBundledOne() = listOf(tekken6, rebellion, tekken6 + rebellion).forEach { on ->
        val m = freePlay(on)
        assertTrue(TekkenFreePlay.turnOff(m))
        assertArrayEquals(shipped, m)
    }

    @Test
    fun aDamagedOrForeignFileStays() {
        val damaged = freePlay(tekken6 + rebellion).also { m -> (tekken6 + rebellion).forEach { m[it.at + 0x200] = 0x55 } }
        listOf(damaged, ByteArray(0x100000), ByteArray(10)).forEach { m ->
            val before = m.copyOf()
            assertFalse(TekkenFreePlay.turnOff(m))
            assertArrayEquals(before, m)
        }
    }

    @Test
    fun freePlayPickedLaterStays() {
        val caches = folder.newFolder("caches")
        val old = freePlay(tekken6 + rebellion)
        val live = File(caches, "usiobackup.bin").apply { writeBytes(old) }
        val own = File(caches, "usiobackup/T6BR00000.bin").apply { parentFile!!.mkdirs(); writeBytes(old) }
        assertEquals(listOf("usiobackup.bin", "T6BR00000.bin"), TekkenFreePlay.turnOffOnce(caches))
        assertArrayEquals(shipped, live.readBytes())
        assertArrayEquals(shipped, own.readBytes())

        live.writeBytes(old)
        assertEquals(emptyList<String>(), TekkenFreePlay.turnOffOnce(caches))
        assertArrayEquals(old, live.readBytes())
    }
}
