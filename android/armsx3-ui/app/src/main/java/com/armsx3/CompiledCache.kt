package com.armsx3

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * cAmSX3: where the core keeps its private compiled code, and a backup of all compiled game code.
 *
 * The core's private folder (SPU objects in `spuobj/`, Mesa's shader cache) used to be
 * Context.cacheDir, which Android empties by itself when storage runs low, so games rebuilt their SPU
 * code mid-play (RP Nova, 2026-12-07: TTT2U first boot 0 hits / 1086 misses, dips into the 30s).
 * It is now `filesDir/pcache`, which only an uninstall or "Clear storage" removes.
 *
 * An uninstall still wipes it, and the PPU / SPU / shader caches in the data folder with it, so
 * [export] / [restore] put all of it in one zip the player keeps outside the app.
 */
object CompiledCache {
    private const val MARKER = "camsx3-compiled-cache.txt"
    private const val SPU = "spuobj/"
    private const val DATA = "cache/"

    fun privateDir(context: Context): File = File(context.filesDir, "pcache")

    fun spuObjDir(context: Context): File = File(privateDir(context), "spuobj")

    /** The data folder's compiled caches: PPU modules, SPU .dat files, shader caches. */
    private fun dataCacheDir(context: Context): File = com.armsx2.cache.recompilerCacheRoot(context)

    /** Once, before the core starts: move what the old cacheDir held, a rename on the same
     *  partition, so nothing has to recompile. Later calls find nothing left to move. */
    fun migrate(context: Context) {
        runCatching {
            val dst = privateDir(context).apply { mkdirs() }
            context.cacheDir.listFiles()
                ?.filter { it.name == "spuobj" || it.name.startsWith("mesa_shader_cache") }
                ?.forEach { src ->
                    val target = File(dst, src.name)
                    if (target.exists() || !src.renameTo(target)) src.deleteRecursively()
                }
        }
    }

    data class Result(val ok: Boolean, val files: Int = 0, val bytes: Long = 0, val error: String = "")

    fun export(context: Context, out: OutputStream): Result = runCatching {
        var files = 0
        var bytes = 0L
        ZipOutputStream(out.buffered(1 shl 16)).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(MARKER))
            zip.write("cAmSX3 compiled game code (SPU objects + PPU/SPU/shader caches)\n".toByteArray())
            zip.closeEntry()
            fun add(root: File, prefix: String) {
                if (!root.isDirectory) return
                root.walkTopDown().filter { it.isFile }.forEach { f ->
                    zip.putNextEntry(ZipEntry(prefix + f.relativeTo(root).invariantSeparatorsPath))
                    f.inputStream().use { it.copyTo(zip, 1 shl 16) }
                    zip.closeEntry()
                    files++
                    bytes += f.length()
                }
            }
            add(spuObjDir(context), SPU)
            add(dataCacheDir(context), DATA)
        }
        Result(files > 0, files, bytes, if (files == 0) "nothing compiled yet" else "")
    }.getOrElse { Result(false, error = it.message ?: "failed") }

    fun restore(context: Context, input: InputStream): Result = runCatching {
        val spuRoot = spuObjDir(context).canonicalFile
        val dataRoot = dataCacheDir(context).canonicalFile
        var files = 0
        var bytes = 0L
        var marked = false
        ZipInputStream(input.buffered(1 shl 16)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                if (name == MARKER) { marked = true; continue }
                if (e.isDirectory) continue
                val (root, rel) = when {
                    name.startsWith(SPU) -> spuRoot to name.removePrefix(SPU)
                    name.startsWith(DATA) -> dataRoot to name.removePrefix(DATA)
                    else -> continue
                }
                val target = File(root, rel).canonicalFile
                // Never outside the two folders (a "../" entry).
                if (!target.path.startsWith(root.path + File.separator)) continue
                target.parentFile?.mkdirs()
                target.outputStream().use { bytes += zip.copyTo(it, 1 shl 16) }
                files++
            }
        }
        if (!marked) Result(false, error = "not a cAmSX3 compiled code backup")
        else Result(true, files, bytes)
    }.getOrElse { Result(false, error = it.message ?: "failed") }

    fun suggestedName(): String =
        "cAmSX3-compiled-code-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".zip"
}
