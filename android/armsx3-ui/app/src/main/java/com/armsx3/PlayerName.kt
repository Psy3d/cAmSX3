package com.armsx3

import android.content.Context
import android.net.Uri
import com.armsx2.GameInfo
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.text.Normalizer
import java.util.zip.CRC32C
import org.json.JSONObject

/**
 * The built-in card's player name in Dragon Ball Zenkai Battle and Gundam EXVS Full Boost
 * (user, 2026-12-06). On a PC our CHANGE_PLAYER_NAME tool (set_player_name.py) rebuilds the
 * game file with Python. This does the same on the device, with no Python.
 *
 * The name sits inside our own card-server build of the game file (DBZ USRDIR/26.01/game.self,
 * Gundam USRDIR/GEF/patch_21_02/GAME.SELF). A different name length moves the data after it, so
 * `assets/arcade/player_names.json` holds, for every name length, the bytes of the changing region,
 * where the name goes, and the CRC-32C fixups. The recipes come from the PC tool's own builds
 * (gen_recipes.py, see docs/CAMSX3_DEV.md), and every one was checked byte for byte against it.
 *
 * Safety: the file must be one of those builds. That's checked by an MD5 over the file with the
 * changing region zeroed. Anything else (the plain game, another patch) is left alone. The first
 * change keeps the file as found next to it as `<name>.camsx3_backup`.
 */
object PlayerName {
    private const val ASSET = "arcade/player_names.json"
    const val DEFAULT = "PLAYER"
    private const val BACKUP_SUFFIX = ".camsx3_backup"

    private class Layout(val runs: List<ByteArray>, val names: IntArray, val crcs: List<IntArray>)
    private class Recipe(
        val id: String, val file: String, val size: Long, val maskedMd5: String, val fullwidth: Boolean,
        val runs: List<IntArray>, val layouts: Map<Int, Layout>,
    )

    @Volatile private var recipes: Map<String, Recipe>? = null

    private fun load(context: Context): Map<String, Recipe> = recipes ?: synchronized(this) {
        recipes ?: run {
            val root = JSONObject(context.assets.open(ASSET).use { it.readBytes().decodeToString() })
            val games = root.getJSONObject("games")
            games.keys().asSequence().associateWith { id ->
                val g = games.getJSONObject(id)
                val runsJ = g.getJSONArray("runs")
                val runs = (0 until runsJ.length()).map { i ->
                    val r = runsJ.getJSONArray(i); intArrayOf(r.getInt(0), r.getInt(1))
                }
                val laysJ = g.getJSONObject("layouts")
                val layouts = laysJ.keys().asSequence().associate { k ->
                    val l = laysJ.getJSONObject(k)
                    val rd = l.getJSONArray("runs")
                    val nm = l.getJSONArray("names")
                    val cr = l.getJSONArray("crc32c")
                    k.toInt() to Layout(
                        runs = (0 until rd.length()).map { hex(rd.getString(it)) },
                        names = IntArray(nm.length()) { nm.getInt(it) },
                        crcs = (0 until cr.length()).map { i ->
                            val c = cr.getJSONArray(i); IntArray(c.length()) { c.getInt(it) }
                        },
                    )
                }
                Recipe(id, g.getString("file"), g.getLong("size"), g.getString("maskedMd5"),
                    g.getBoolean("fullwidth"), runs, layouts)
            }.also { recipes = it }
        }
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** DBZ and Gundam: the two games with the built-in card. */
    fun supports(id: String?): Boolean = id != null && id.uppercase() in setOf("DBZBR0000", "EXVSFB000")

    /** Longest name, for the text field. */
    fun maxChars(id: String): Int = if (id.equals("DBZBR0000", true)) 8 else 16

    fun rules(id: String): String =
        if (id.equals("DBZBR0000", true)) "Up to 8 characters: letters, digits, symbols, kana or kanji. No emoji."
        else "Up to 16 letters, digits or symbols, or 8 Japanese characters. No emoji."

    sealed class Status {
        data class Ready(val name: String, val file: File) : Status()
        data class Unavailable(val why: String) : Status()
    }

    // --- where the game file is ---

    private fun gameDirs(game: GameInfo): List<File> = buildList {
        val uri: Uri = game.uri
        when (uri.scheme) {
            "file", null -> uri.path?.let { add(File(it)) }
            "content" -> com.armsx2.storage.ContentUri.sharedStoragePath(uri)?.let { add(File(it)) }
        }
        val id = com.armsx3.cabinet.CamGames.id(game)
        if (id != null) runCatching { com.armsx2.Ps3Sfo.installDir(id) }.getOrNull()?.let { add(it) }
    }.distinctBy { it.absolutePath }

    private fun target(game: GameInfo, r: Recipe): File? =
        gameDirs(game).map { File(it, r.file) }.firstOrNull { it.isFile }

    // --- read ---

    /** What [game]'s card name is now, or why it can't be changed. Reads the whole file (~16 MB): call off the main thread. */
    fun inspect(context: Context, game: GameInfo): Status {
        val id = com.armsx3.cabinet.CamGames.id(game)?.uppercase() ?: return Status.Unavailable("Not a card game.")
        val r = load(context)[id] ?: return Status.Unavailable("Not a card game.")
        val f = target(game, r) ?: return Status.Unavailable(
            "The card build of this game isn't in its folder (${r.file}). Copy the game folder from the PC set that has CHANGE_PLAYER_NAME.")
        if (f.length() != r.size) return Status.Unavailable("${f.name} isn't the card build this changes.")
        val data = runCatching { f.readBytes() }.getOrElse { return Status.Unavailable("Can't read ${f.name}: ${it.message}") }
        if (maskedMd5(r, data) != r.maskedMd5) return Status.Unavailable("${f.name} isn't the card build this changes.")
        val name = currentName(r, data) ?: return Status.Unavailable("Can't find the name in ${f.name}.")
        return Status.Ready(display(r, name), f)
    }

    private fun maskedMd5(r: Recipe, data: ByteArray): String {
        val md = MessageDigest.getInstance("MD5")
        var pos = 0
        for (run in r.runs) {
            md.update(data, pos, run[0] - pos)
            md.update(ByteArray(run[1] - run[0]))
            pos = run[1]
        }
        md.update(data, pos, data.size - pos)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Finds the layout whose fixed bytes match, and reads the name from it. */
    private fun currentName(r: Recipe, data: ByteArray): String? {
        for ((len, lay) in r.layouts) {
            val skip = HashSet<Int>()
            for (o in lay.names) for (p in o until o + len) skip += p
            for (c in lay.crcs) for (p in c[0] until c[0] + 4) skip += p
            val ok = r.runs.indices.all { i ->
                val s = r.runs[i][0]
                val t = lay.runs[i]
                t.indices.all { j -> (s + j) in skip || data[s + j] == t[j] }
            }
            if (ok) {
                val copies = lay.names.map { data.copyOfRange(it, it + len) }
                if (copies.any { !it.contentEquals(copies[0]) }) continue
                return copies[0].decodeToString()
            }
        }
        return null
    }

    // --- names ---

    /** DBZ shows full-width letters; editing uses the plain ones (Ｇ -> G). */
    private fun display(r: Recipe, stored: String): String =
        if (!r.fullwidth) stored
        else stored.map { c ->
            when (c.code) {
                0x3000 -> ' '
                in 0xFF01..0xFF5E -> (c.code - 0xFEE0).toChar()
                else -> c
            }
        }.joinToString("")

    private fun badChar(c: Char): Boolean {
        val t = Character.getType(c).toByte()
        return c.isSurrogate() || c.code < 0x20 || c.code == 0x7f ||
            t == Character.CONTROL || t == Character.FORMAT || t == Character.PRIVATE_USE ||
            t == Character.UNASSIGNED || t == Character.SURROGATE
    }

    /** The bytes that go into the game, or an error for the player. Same rules as set_player_name.py. */
    private fun encode(r: Recipe, input: String): Result<ByteArray> {
        val s = Normalizer.normalize(input.trim(), Normalizer.Form.NFC)
        if (s.isEmpty()) return Result.failure(IllegalArgumentException("Type a name."))
        s.firstOrNull(::badChar)?.let { return Result.failure(IllegalArgumentException("\"$it\" can't be used in a name.")) }
        val out = if (r.fullwidth) {
            // DBZ needs full-width forms: plain letters make it say "player name not set".
            val fw = s.map { c ->
                when {
                    c == ' ' -> '　'
                    c.code in 0x21..0x7e -> (c.code + 0xFEE0).toChar()
                    else -> c
                }
            }.joinToString("")
            if (fw.length > 8) return Result.failure(IllegalArgumentException("Too long: up to 8 characters."))
            if (fw.any { it.code < 0x800 }) return Result.failure(IllegalArgumentException("Use letters, digits, symbols, kana or kanji (no accents)."))
            fw
        } else {
            val width = s.sumOf { c -> if (c.code < 0x80 || c.code in 0xFF61..0xFF9F) 1 else 2 }
            if (width > 16) return Result.failure(IllegalArgumentException("Too long: 16 letters, or 8 Japanese characters."))
            s
        }
        val b = out.encodeToByteArray()
        if (b.size !in r.layouts) return Result.failure(IllegalArgumentException("That name doesn't fit."))
        return Result.success(b)
    }

    // --- write ---

    /** Puts [newName] into [game]'s card build. Off the main thread. Returns the name as stored, or the error. */
    fun write(context: Context, game: GameInfo, newName: String): Result<String> = runCatching {
        val id = com.armsx3.cabinet.CamGames.id(game)?.uppercase() ?: error("Not a card game.")
        val r = load(context)[id] ?: error("Not a card game.")
        val f = target(game, r) ?: error("The card build of this game isn't in its folder.")
        val data = f.readBytes()
        check(data.size.toLong() == r.size && maskedMd5(r, data) == r.maskedMd5) { "${f.name} isn't the card build this changes." }
        val nb = encode(r, newName).getOrThrow()
        val lay = r.layouts.getValue(nb.size)

        val out = data.copyOf()
        r.runs.forEachIndexed { i, run -> lay.runs[i].copyInto(out, run[0]) }
        for (o in lay.names) nb.copyInto(out, o)
        for (c in lay.crcs) {
            // [crc offset, data start, stored length, frame length]: frames are stored without their zero tail.
            val crc = CRC32C()
            crc.update(out, c[1], c[2])
            crc.update(ByteArray(c[3] - c[2]))
            val v = crc.value
            out[c[0]] = (v ushr 24).toByte(); out[c[0] + 1] = (v ushr 16).toByte()
            out[c[0] + 2] = (v ushr 8).toByte(); out[c[0] + 3] = v.toByte()
        }
        check(maskedMd5(r, out) == r.maskedMd5 && currentName(r, out) == nb.decodeToString()) { "Build check failed; nothing was changed." }

        // The file as found is kept once, then the new one goes in through a temp file + rename.
        val backup = File(f.path + BACKUP_SUFFIX)
        if (!backup.exists()) f.copyTo(backup)
        val tmp = File(f.path + ".camsx3_tmp")
        RandomAccessFile(tmp, "rw").use { raf -> raf.setLength(0); raf.write(out); raf.fd.sync() }
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "Couldn't replace ${f.name}; the original is in ${backup.name}." }
        }
        val back = f.readBytes()
        if (!back.contentEquals(out)) {
            backup.copyTo(f, overwrite = true)
            error("Write check failed; the previous file was put back.")
        }
        display(r, nb.decodeToString())
    }
}
