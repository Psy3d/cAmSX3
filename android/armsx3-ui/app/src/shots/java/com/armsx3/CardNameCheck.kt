package com.armsx3

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.armsx2.GameInfo
import com.armsx2.GamePlatform
import com.armsx2.runtime.MainActivityRuntime
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The card name patches against what the PC name tools build, on the player's own two romsets (read
 * only). Opt-in like CabinetShots: camsx3.art = the 2.0 game folder, CAMSX3_ART3 = the 3.0 one,
 * CAMSX3_NAMES = a folder with builds of the PC tools, <romset>/<ID>_<name>.self.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CardNameCheck {
    private lateinit var context: Context
    private val art2 = File(System.getProperty("camsx3.art").orEmpty())
    private val art3 = File(System.getenv("CAMSX3_ART3").orEmpty())
    private val builds = File(System.getenv("CAMSX3_NAMES").orEmpty())

    private val files = mapOf("DBZBR0000" to "USRDIR/26.01/game.self", "EXVSFB000" to "USRDIR/GEF/patch_21_02/GAME.SELF")
    private val names = mapOf(
        "DBZBR0000" to listOf("GOKU99", "ABCDEFGH", "\u30AB\u30AB\u30ED\u30C3\u30C8"),
        "EXVSFB000" to listOf("AMURO", "ABCDEFGHIJKLMNOP", "\u30AC\u30F3\u30C0\u30E0\u30AC\u30F3\u30C0\u30E0"),
    )

    @Before
    fun setUp() {
        assumeTrue(art2.isDirectory && art3.isDirectory && builds.isDirectory)
        context = ApplicationProvider.getApplicationContext()
        MainActivityRuntime.prefs = context.getSharedPreferences("ARMSX2", Context.MODE_PRIVATE)
    }

    private fun game(root: File, id: String) = GameInfo(Uri.fromFile(File(root, id)), id, id, platform = GamePlatform.PS3)

    private fun patch(id: String, romset: String) =
        File(context.filesDir, "card_names/" + if (romset == Romset.V2) "$id.yml" else "$id-$romset.yml")

    /** LOAD segments of a plain ELF or a decrypted SELF: file offset, size, address. */
    private fun segments(d: ByteArray): List<LongArray> {
        val b = java.nio.ByteBuffer.wrap(d)
        val self = d[0] == 'S'.code.toByte()
        val elf = if (self) b.getLong(0x30).toInt() else 0
        val ph = if (self) b.getLong(0x38).toInt() else b.getLong(0x20).toInt()
        val info = if (self) b.getLong(0x48).toInt() else 0
        return (0 until b.getShort(elf + 0x38)).mapNotNull { i ->
            val p = ph + i * 56
            if (b.getInt(p) != 1 || b.getLong(p + 40) == 0L) return@mapNotNull null
            val off = if (self) b.getLong(info + i * 32) else b.getLong(p + 8)
            longArrayOf(off, b.getLong(p + 32), b.getLong(p + 16))
        }
    }

    @Test
    fun namesMatchThePcTools() {
        for ((romset, root) in listOf(Romset.V2 to art2, Romset.V3 to art3)) for ((id, rel) in files) {
            val shipped = File(root, "$id/$rel").readBytes()
            val segs = segments(shipped)
            for (name in names.getValue(id)) {
                assertEquals(name, PlayerName.write(context, game(root, id), name).getOrThrow())
                val want = File(builds, "$romset/${id}_$name.self").readBytes()
                val got = shipped.copyOf()
                for (m in Regex("""\[ byte, 0x([0-9a-f]+), 0x([0-9a-f]+) ]""").findAll(patch(id, romset).readText())) {
                    val a = m.groupValues[1].toLong(16)
                    // 0x10: a longer name may use the few bytes after a segment's end.
                    val s = segs.first { a >= it[2] && a < it[2] + it[1] + 0x10 }
                    got[(s[0] + a - s[2]).toInt()] = m.groupValues[2].toInt(16).toByte()
                }
                // The file's header (segment sizes) is not patched.
                val first = segs.minOf { it[0] }.toInt()
                assertArrayEquals("$romset $id $name", want.copyOfRange(first, want.size), got.copyOfRange(first, got.size))
            }
            println("$romset $id: ${names.getValue(id)} match")
        }
    }

    /** A saved name follows the player from one romset to the other, and PLAYER removes both patches. */
    @Test
    fun nameFollowsTheRomset() {
        for (id in files.keys) {
            PlayerName.write(context, game(art2, id), "CAM").getOrThrow()
            assertTrue(patch(id, Romset.V2).isFile && !patch(id, Romset.V3).isFile)
            val swapped = listOf(game(art3, id))
            kotlinx.coroutines.runBlocking { Romset.read(swapped) }
            PlayerName.refresh(context, swapped)
            assertTrue(patch(id, Romset.V2).isFile && patch(id, Romset.V3).isFile)
            assertEquals("CAM", PlayerName.savedName(context, id))
            assertEquals(2, PlayerName.patches(context).second.count { it.second == id })
            PlayerName.write(context, game(art3, id), "PLAYER").getOrThrow()
            assertTrue(!patch(id, Romset.V2).isFile && !patch(id, Romset.V3).isFile)
        }
    }

    /** The first 3.0 Gundam program replaced by the fixed one, with an older file date: the name stays.
     *  CAMSX3_GUNDAM_OLD = the first program. */
    @Test
    fun nameFollowsTheFixedGundam() {
        val old = File(System.getenv("CAMSX3_GUNDAM_OLD").orEmpty())
        assumeTrue(old.isFile)
        val id = "EXVSFB000"
        val root = File(context.cacheDir, "gundam")
        val program = File(root, "$id/${files.getValue(id)}").apply { parentFile!!.mkdirs() }
        old.copyTo(program, overwrite = true)
        PlayerName.write(context, game(root, id), "CAM").getOrThrow()
        val first = PlayerName.patches(context).second.single { it.second == id }.first
        File(art3, "$id/${files.getValue(id)}").copyTo(program, overwrite = true)
        program.setLastModified(1_000_000_000_000)
        val games = listOf(game(root, id))
        kotlinx.coroutines.runBlocking { Romset.read(games) }
        assertEquals(Romset.V3, Romset.labels[games[0].uri.toString()])
        PlayerName.refresh(context, games)
        val second = PlayerName.patches(context).second.single { it.second == id }.first
        assertTrue(first != second)
        assertEquals("CAM", PlayerName.savedName(context, id))
        root.deleteRecursively()
    }
}
