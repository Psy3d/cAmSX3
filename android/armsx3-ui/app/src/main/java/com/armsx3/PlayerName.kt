package com.armsx3

import android.content.Context
import android.net.Uri
import com.armsx2.GameInfo
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.util.zip.CRC32C
import org.json.JSONObject

/**
 * The built-in card's player name in Dragon Ball Zenkai Battle and Gundam EXVS Full Boost
 * (user, 2026-12-06). On a PC our CHANGE_PLAYER_NAME tool (set_player_name.py) rebuilds the game
 * file. Here the game files are never written (user: the shipped set is final and must not be
 * modded): the name becomes a patch that the core applies in memory when the game loads.
 *
 * The name sits inside the card-server build of the game file (DBZ USRDIR/26.01/game.self, Gundam
 * USRDIR/GEF/patch_21_02/GAME.SELF). A different name length moves the data after it, so
 * `assets/arcade/player_names.json` holds, for every name length, the bytes of the changing region,
 * where the name goes and the CRC-32C fixups, plus the file's MD5, its LOAD segments and RPCS3's
 * PPU executable hash. tools/camsx3/gen_player_names.py makes it from the PC tool's own builds and
 * checks every recipe byte for byte against them.
 *
 * Saving rebuilds the file in memory, takes the bytes that differ from the shipped file, maps them
 * to addresses, and writes them as a `byte` patch ("Card name", keyed by the PPU hash) into
 * filesDir/card_names/<ID>.yml. Ps3PatchRepo.ensureBundledPatches puts those beside the canary
 * patches in patches/armsx3_patch.yml and switches them on. PLAYER (the shipped name) is no patch.
 */
object PlayerName {
    private const val ASSET = "arcade/player_names.json"
    const val DEFAULT = "PLAYER"
    const val PATCH_NAME = "Card name"
    private const val PREFS = "camsx3_card_names"
    private const val DIR = "card_names"

    private class Layout(val runs: List<ByteArray>, val names: IntArray, val crcs: List<IntArray>)
    private class Recipe(
        val id: String, val file: String, val size: Long, val md5: String, val ppuHash: String,
        val fullwidth: Boolean, val runs: List<IntArray>, val layouts: Map<Int, Layout>,
        /** LOAD segments: file offset, size, address. */
        val segs: List<LongArray>,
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
                val segsJ = g.getJSONArray("segs")
                val segs = (0 until segsJ.length()).map { i ->
                    val s = segsJ.getJSONArray(i); longArrayOf(s.getLong(0), s.getLong(1), s.getLong(2))
                }
                Recipe(id, g.getString("file"), g.getLong("size"), g.getString("md5"), g.getString("ppuHash"),
                    g.getBoolean("fullwidth"), runs, layouts, segs)
            }.also { recipes = it }
        }
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** DBZ and Gundam: the two games with the built-in card. */
    fun supports(id: String?): Boolean = id != null && id.uppercase() in TITLES

    /** The title the patch is filed under (the patch list shows it). */
    private val TITLES = mapOf(
        "DBZBR0000" to "Dragon Ball Zenkai Battle",
        "EXVSFB000" to "Gundam Extreme VS. Full Boost",
    )

    /** Longest name, for the text field. */
    fun maxChars(id: String): Int = if (id.equals("DBZBR0000", true)) 8 else 16

    fun rules(id: String): String =
        if (id.equals("DBZBR0000", true)) "Up to 8 characters: letters, digits, symbols, kana or kanji. No emoji."
        else "Up to 16 letters, digits or symbols, or 8 Japanese characters. No emoji."

    sealed class Status {
        data class Ready(val name: String, val file: File) : Status()
        data class Unavailable(val why: String) : Status()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The name the player chose (PLAYER until they choose one). */
    fun savedName(context: Context, id: String): String =
        prefs(context).getString(id.uppercase(), null) ?: DEFAULT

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

    /** The card name, or why it can't be set. Reads the whole file (~16 MB): call off the main thread. */
    fun inspect(context: Context, game: GameInfo): Status {
        val id = com.armsx3.cabinet.CamGames.id(game)?.uppercase() ?: return Status.Unavailable("Not a card game.")
        val r = load(context)[id] ?: return Status.Unavailable("Not a card game.")
        val f = target(game, r) ?: return Status.Unavailable(
            "This game folder has no ${r.file}, the game file that holds the card. The folder looks incomplete.")
        val data = runCatching { original(context, r, f) }.getOrElse { return Status.Unavailable(it.message ?: "Can't read ${f.name}.") }
        if (currentName(r, data) == null) return Status.Unavailable("Can't find the name in ${f.name}.")
        return Status.Ready(savedName(context, id), f)
    }

    private fun md5(data: ByteArray) =
        MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }

    /** [f]'s bytes if it is the shipped file, else null. */
    private fun shipped(r: Recipe, f: File): ByteArray? {
        if (!f.isFile || f.length() != r.size) return null
        val data = f.readBytes()
        return if (md5(data) == r.md5) data else null
    }

    /**
     * The shipped game file, checked by MD5: the patch is keyed to exactly that file.
     *
     * The first card-name build (085926faf, 2026-12-06) wrote the name into the game file itself and
     * kept the original beside it as `<file>.camsx3_backup`. On a device that ran it, the game file is
     * still that old write, so the check failed ("it has been changed") and the card name couldn't be
     * set. When that backup is the shipped file, it goes back in place: the folder is then exactly the
     * shipped set again, and the name comes from the patch as it should.
     */
    private fun original(context: Context, r: Recipe, f: File): ByteArray {
        shipped(r, f)?.let { return it }
        val backup = File(f.path + ".camsx3_backup")
        val orig = shipped(r, backup)
        if (orig != null) {
            restore(f, backup)
            context.getExternalFilesDir(null)?.let { ArcadePack.log(File(it, "config"),
                "Card name: ${f.path} was an old cAmSX3 name write; the shipped file is back from ${backup.name}") }
            return orig
        }
        error("${f.name} isn't the game file this game ships with (it has been changed). " +
            "Copy ${r.file} again from your game set.")
    }

    /** Puts [backup] in place of [f]. If anything fails, [f] is left as it was. */
    private fun restore(f: File, backup: File) {
        val old = File(f.path + ".camsx3_old")
        old.delete()
        if (!f.renameTo(old)) error("Can't replace ${f.name} (no write access to the game folder).")
        if (!backup.renameTo(f)) {
            old.renameTo(f)
            error("Can't put ${backup.name} back as ${f.name}.")
        }
        old.delete()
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

    // --- the patch ---

    /** Where file offset [o] is in memory, or null. Memory runs to the next 64 KiB past a segment
     *  (ppu_module::get_ptr), so DBZ's longest names, which grow the text segment by 4, still fit. */
    private fun address(r: Recipe, o: Long): Long? {
        for (s in r.segs) if (o >= s[0] && o < s[0] + s[1]) return s[2] + o - s[0]
        for (s in r.segs) {
            val end = (s[2] + s[1] + 0xffff) and 0xffff.inv().toLong()
            if (o >= s[0] + s[1] && o < s[0] + s[1] + 0x10 && s[2] + o - s[0] < end) return s[2] + o - s[0]
        }
        return null
    }

    private fun patchFile(context: Context, id: String) = File(File(context.filesDir, DIR), "$id.yml")

    /**
     * The name as a patch, for armsx3_patch.yml: every saved name's YAML, or "" when every card says
     * PLAYER. Also the hashes to switch on.
     */
    fun patches(context: Context): Pair<String, List<Triple<String, String, String>>> {
        val yaml = StringBuilder()
        val enable = mutableListOf<Triple<String, String, String>>()
        val r = runCatching { load(context) }.getOrNull() ?: return "" to emptyList()
        for (id in TITLES.keys) {
            val f = patchFile(context, id)
            if (!f.isFile || savedName(context, id) == DEFAULT) continue
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            yaml.append('\n').append(text)
            r[id]?.let { enable += Triple(it.ppuHash, id, PATCH_NAME) }
        }
        return yaml.toString() to enable
    }

    /** Changes each time a name is saved, so the patch file is rewritten only when it has to be. */
    fun signature(context: Context): String =
        TITLES.keys.joinToString("|") { id ->
            val f = patchFile(context, id)
            "$id=${savedName(context, id)}:${if (f.isFile) f.length() else -1}"
        }

    /**
     * Sets [newName] as [game]'s card name. Off the main thread. The game file is only read.
     * Returns the name as it will show, or the error.
     */
    fun write(context: Context, game: GameInfo, newName: String): Result<String> = runCatching {
        val id = com.armsx3.cabinet.CamGames.id(game)?.uppercase() ?: error("Not a card game.")
        val r = load(context)[id] ?: error("Not a card game.")
        val f = target(game, r) ?: error("This game folder has no ${r.file}.")
        val data = original(context, r, f)
        val nb = encode(r, newName).getOrThrow()
        val lay = r.layouts.getValue(nb.size)

        // The file as the PC tool would build it (in memory only).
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
        check(currentName(r, out) == nb.decodeToString()) { "Build check failed; nothing was changed." }

        // Bytes that differ from the shipped file, at their addresses. Below the first segment is
        // the SELF/ELF header (segment sizes): the core keeps the shipped sizes, which is fine.
        val first = r.segs.minOf { it[0] }
        val lines = StringBuilder()
        var count = 0
        for (run in r.runs) for (o in run[0] until run[1]) {
            if (out[o] == data[o]) continue
            val a = address(r, o.toLong())
            if (a == null) {
                check(o < first) { "Byte at 0x%x has no address; nothing was changed.".format(o) }
                continue
            }
            lines.append("      - [ byte, 0x%08x, 0x%02x ]\n".format(a, out[o].toInt() and 0xff))
            count++
        }

        val shown = display(r, nb.decodeToString())
        val pf = patchFile(context, id)
        if (count == 0) {
            pf.delete()
        } else {
            pf.parentFile?.mkdirs()
            val yaml = buildString {
                append("# cAmSX3 card name for $id ($count bytes). Made by the app; the game file is not changed.\n")
                append("${r.ppuHash}:\n")
                append("  $PATCH_NAME:\n")
                append("    Games:\n")
                append("      \"${TITLES.getValue(id)}\":\n")
                append("        $id: [ All ]\n")
                append("    Author: \"cAmSX3\"\n")
                append("    Notes: \"The name on the built-in card. Set it with Select on the cabinet.\"\n")
                append("    Patch Version: 1.0\n")
                append("    Patch:\n")
                append(lines)
            }
            val tmp = File(pf.path + ".tmp")
            tmp.writeText(yaml)
            if (!tmp.renameTo(pf)) { pf.delete(); check(tmp.renameTo(pf)) { "Couldn't save the name." } }
        }
        prefs(context).edit().putString(id, if (count == 0) DEFAULT else shown).commit()
        // Into patches/ now if the core is up; boot does it anyway.
        runCatching { com.armsx2.Ps3PatchRepo.ensureBundledPatches(context) }
        if (count == 0) DEFAULT else shown
    }
}
