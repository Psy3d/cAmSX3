package com.armsx2

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MenuTrackShuffleTest {
    private val all = listOf("a", "b", "c", "d", "e")

    private fun play(count: Int, seed: Int): List<String> {
        val random = Random(seed)
        var left = emptyList<String>()
        var last: String? = null
        return List(count) {
            val (now, rest) = LibraryMusic.draw(all, left, last, random)
            left = rest
            last = now
            now
        }
    }

    @Test fun `every track plays once a round, and never twice in a row`() {
        for (seed in 0 until 200) {
            val heard = play(50, seed)
            heard.chunked(5).forEach { assertEquals(all.toSet(), it.toSet()) }
            heard.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
        }
    }

    @Test fun `the order differs`() {
        assertNotEquals(1, (0 until 50).map { play(5, it) }.toSet().size)
    }

    @Test fun `a saved round goes on, without tracks that no longer exist`() {
        assertEquals("c" to listOf("a"), LibraryMusic.draw(all, listOf("gone", "c", "a"), "b"))
        assertEquals("a" to listOf("a"), LibraryMusic.draw(listOf("a"), listOf("a"), "a").let { it.first to listOf(it.first) })
    }
}
