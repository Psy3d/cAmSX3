package com.armsx3

import android.content.Context
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * cAmSX3: installs the Namco System 357/369 arcade settings into the core's config folder
 * (`<data root>/config/`, which is also RPCS3's $(EmulatorDir) on Android):
 *
 *  - `vfs.yml`                          the 8 USB keys (dongles), mounted from `usb_keys/<ID>/`
 *  - `usio.yml`                         arcade I/O board buttons (players 3/4 = light guns)
 *  - `usio_RZST00000.yml`               Razing Storm's own I/O layout
 *  - `custom_configs/config_<ID>.yml`   per-game USIO mode / Console PSID / precompilation / network
 *  - `dev_hdd1/caches/` .bin files      I/O board operator settings + Dark Escape's board record
 *
 * Config files are refreshed whenever the pack version changes (the previous file is kept once
 * as `<name>.bak-before-arcade`). The `.bin` files hold settings the games write back (coin
 * options, gun calibration, ...), so they are only written when missing or on the first install.
 *
 * No USB key data ships with the app. `usb_keys/<ID>/` is filled from the user's own game folders
 * (`<ID>/DONGLE/`) when one is found, and the user can also copy a key folder there by hand
 * (TTT2 Unlimited needs TTT2's key `TTT2A0000`, Gundam borrows one of the others).
 *
 * Every app start is recorded in `arcade_log.txt` in the same folder (the core writes the USB
 * key / USIO side of the story there too).
 */
object ArcadePack {
    private const val TAG = "cAmSX3-Arcade"
    private const val ASSET_ROOT = "arcade/config"
    private const val VERSION = "2026-12-04.3"
    private const val KEY_DIR = "usb_keys"
    private const val MARKER = ".arcade_pack_version"
    private const val LOG_FILE = "arcade_log.txt"
    private const val SPARSE_BLOCK = 64 * 1024

    /** Games that read a USB key, in vfs.yml slot order (/dev_usb000 .. /dev_usb007). */
    val KEY_GAMES = listOf(
        "DE4D00000", "T6AR00000", "T6BR00000", "RZST00000",
        "SZAKB0000", "DBZBR0000", "TTT2A0000", "TAIKOGRN0",
    )

    fun install(context: Context, configDir: File) {
        configDir.mkdirs()
        try {
            val marker = File(configDir, MARKER)
            val installed = marker.takeIf(File::isFile)?.readText()?.trim()

            if (installed != VERSION) {
                val firstInstall = installed == null
                copyTree(context, ASSET_ROOT, configDir, firstInstall)
                marker.writeText(VERSION)
                Log.i(TAG, "Arcade pack $VERSION installed into ${configDir.absolutePath} (first=$firstInstall)")
                log(configDir, "Arcade pack $VERSION installed into ${configDir.absolutePath} (previous: ${installed ?: "none"})")
            } else {
                log(configDir, "App start - arcade pack $VERSION already installed in ${configDir.absolutePath}")
            }

            listOf("vfs.yml", "usio.yml", "usio_RZST00000.yml", "usio_TAIKOGRN0.yml", "custom_configs", "dev_hdd1/caches/usiobackup.bin")
                .forEach { name ->
                    log(configDir, "  $name: ${if (File(configDir, name).exists()) "present" else "MISSING"}")
                }

            ensureGameFolders(configDir)
            // A first copy of a big key image (Dark Escape's is 1.6 GB, nearly all zeros) takes a
            // while, so it runs beside app start rather than holding it up.
            Thread({ runCatching { collectUsbKeys(configDir) } }, "camsx3-usb-keys").apply {
                isDaemon = true
                start()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Arcade pack install failed", t)
            log(configDir, "Arcade pack install FAILED: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /** All 11 cAm games (title IDs = folder names). */
    private val CAM_IDS = listOf(
        "DE4D00000", "DPSE00000", "RZST00000", "SZAKB0000", "T6AR00000", "T6BR00000",
        "TTT2A0000", "TTT2U0000", "DBZBR0000", "EXVSFB000", "TAIKOGRN0",
    )

    /**
     * Give each game its own I/O board backup memory.
     *
     * `dev_hdd1/caches/usiobackup.bin` is the board's battery-backed memory, where the service-menu
     * settings live (coin options, Dark Escape's 3D switch, ...). All games share that one file,
     * and its header names the game that wrote it, so starting a different game re-formats it and
     * the previous game's settings are lost (and a game can report a board error).
     *
     * Before every boot: park the live file as `usiobackup/<last game>.bin`, then put this game's
     * own copy in place. A game with no copy yet gets its bundled default when there is one
     * (`assets/arcade/backups/<ID>.bin`: Dark Escape ships with 3D turned off), otherwise the live
     * file is left as it is and the game sets itself up as before.
     */
    fun prepareBoardBackup(context: Context, configDir: File, bootPath: String) {
        val id = CAM_IDS.firstOrNull { bootPath.contains(it, ignoreCase = true) } ?: return
        runCatching {
            val caches = File(configDir, "dev_hdd1/caches").apply { mkdirs() }
            val live = File(caches, "usiobackup.bin")
            val store = File(caches, "usiobackup").apply { mkdirs() }
            val lastFile = File(store, "last_game.txt")
            val last = lastFile.takeIf(File::isFile)?.readText()?.trim()?.takeIf { it in CAM_IDS }
            if (last == id) return
            if (last != null && live.isFile) live.copyTo(File(store, "$last.bin"), overwrite = true)
            val own = File(store, "$id.bin")
            val source = when {
                own.isFile -> "its own copy".also { own.copyTo(live, overwrite = true) }
                else -> runCatching {
                    context.assets.open("arcade/backups/$id.bin").use { input ->
                        live.outputStream().use { input.copyTo(it) }
                    }
                    "the bundled default"
                }.getOrNull() ?: "the shared file (no copy yet)"
            }
            lastFile.writeText(id)
            log(configDir, "Board backup: $id uses $source (previous game: ${last ?: "unknown"})")
        }.onFailure { log(configDir, "Board backup swap FAILED for $id: ${it.message}") }
    }

    /** Appends one line to `arcade_log.txt`. */
    fun log(configDir: File, message: String) {
        runCatching {
            val file = File(configDir, LOG_FILE)
            if (file.length() > 512 * 1024) file.delete()
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            file.appendText("$stamp [app] $message\n")
        }
    }

    private fun copyTree(context: Context, assetPath: String, destination: File, firstInstall: Boolean) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isNotEmpty()) {
            destination.mkdirs()
            children.forEach { child ->
                copyTree(context, "$assetPath/$child", File(destination, child), firstInstall)
            }
            return
        }

        var bytes = context.assets.open(assetPath).use { it.readBytes() }
        if (destination.name == "vfs.yml" && destination.isFile) {
            // Keep the user's own folder choices (dev_hdd0 etc.); only the USB keys are ours.
            bytes = mergeUsbSection(destination.readText(), String(bytes, Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
        }
        val isGameWrittenData = destination.extension.equals("bin", ignoreCase = true)

        if (destination.isFile) {
            if (isGameWrittenData && !firstInstall) return
            if (destination.readBytes().contentEquals(bytes)) return
            val backup = File(destination.parentFile, destination.name + ".bak-before-arcade")
            if (!backup.exists()) destination.copyTo(backup)
        }

        destination.parentFile?.mkdirs()
        destination.writeBytes(bytes)
    }

    // Replaces the "/dev_usb***/:" block of `current` with the one from `pack`.
    // (Not a KDoc comment: the "*/" inside that key would end it.)
    private fun mergeUsbSection(current: String, pack: String): String {
        fun usbBlock(lines: List<String>): IntRange? {
            val start = lines.indexOfFirst { it.startsWith("/dev_usb***/:") }
            if (start < 0) return null
            var end = start + 1
            while (end < lines.size && (lines[end].startsWith(" ") || lines[end].isBlank())) end++
            return start until end
        }

        val packLines = pack.lines()
        val packBlock = usbBlock(packLines) ?: return current
        val ours = packLines.slice(packBlock)

        val lines = current.lines()
        val block = usbBlock(lines)
        val merged = if (block == null) {
            lines.dropLastWhile { it.isBlank() } + ours
        } else {
            lines.subList(0, block.first) + ours + lines.subList(block.last + 1, lines.size)
        }
        return merged.joinToString("\n").trimEnd() + "\n"
    }

    /**
     * Fills `usb_keys/<ID>/` from the user's own game folder `<ID>/DONGLE/` when the key folder is
     * still empty, so a game never depends on another game being started first (TTT2 Unlimited uses
     * TTT2's key, Gundam borrows one). Key images are mostly zeros, so they are copied as sparse
     * files. A key folder that already has files is left alone (games write to their keys).
     */
    private fun collectUsbKeys(configDir: File) {
        val keyRoot = File(configDir, KEY_DIR)
        val gameRoot = File(configDir, "dev_hdd0/game")
        val ready = mutableListOf<String>()
        val missing = mutableListOf<String>()

        KEY_GAMES.forEach { id ->
            val target = File(keyRoot, id)
            target.mkdirs()
            if (!hasFiles(target)) {
                val source = File(gameRoot, "$id/DONGLE")
                if (hasFiles(source)) {
                    runCatching { copySparseTree(source, target) }
                        .onSuccess { log(configDir, "  usb_keys/$id: copied from ${source.absolutePath}") }
                        .onFailure { log(configDir, "  usb_keys/$id: copy from ${source.absolutePath} FAILED: ${it.message}") }
                }
            }
            if (hasFiles(target)) ready += id else missing += id
        }

        log(
            configDir,
            "  usb_keys: ${ready.size}/${KEY_GAMES.size} key folders have data in ${keyRoot.absolutePath}" +
                (if (missing.isNotEmpty()) " (empty: ${missing.joinToString()}; a booted game's own DONGLE folder is used instead)" else ""),
        )
    }

    private fun hasFiles(dir: File): Boolean =
        dir.isDirectory && dir.walkTopDown().any { it.isFile }

    private fun copySparseTree(source: File, target: File) {
        source.walkTopDown().forEach { file ->
            val relative = file.relativeTo(source)
            val out = File(target, relative.path)
            if (file.isDirectory) {
                out.mkdirs()
            } else {
                copySparse(file, out)
            }
        }
    }

    /** Copies [source] to [target], skipping all-zero blocks so they stay holes on disk. */
    private fun copySparse(source: File, target: File) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.delete()
        val buffer = ByteArray(SPARSE_BLOCK)
        source.inputStream().buffered(SPARSE_BLOCK).use { input ->
            RandomAccessFile(temp, "rw").use { out ->
                out.setLength(source.length())
                var offset = 0L
                while (true) {
                    var read = 0
                    while (read < buffer.size) {
                        val n = input.read(buffer, read, buffer.size - read)
                        if (n < 0) break
                        read += n
                    }
                    if (read == 0) break
                    if (buffer.anyNonZero(read)) {
                        out.seek(offset)
                        out.write(buffer, 0, read)
                    }
                    offset += read
                    if (read < buffer.size) break
                }
            }
        }
        target.delete()
        check(temp.renameTo(target)) { "could not write ${target.absolutePath}" }
    }

    private fun ByteArray.anyNonZero(length: Int): Boolean {
        for (i in 0 until length) if (this[i] != 0.toByte()) return true
        return false
    }

    /**
     * An empty `DONGLE` folder still counts as a plugged-in key, but file managers and USB copy
     * tools often skip empty folders. Recreate them for installed games, plus Gundam's USB
     * memory folder, and log what is installed.
     */
    private fun ensureGameFolders(configDir: File) {
        val gameRoot = File(configDir, "dev_hdd0/game")
        val installedGames = gameRoot.listFiles()?.filter { it.isDirectory }?.map { it.name }?.sorted().orEmpty()
        log(configDir, "  games in ${gameRoot.absolutePath}: ${installedGames.joinToString().ifEmpty { "(none)" }}")

        KEY_GAMES.forEach { id ->
            val game = File(gameRoot, id)
            if (game.isDirectory) {
                val dongle = File(game, "DONGLE")
                val existed = dongle.isDirectory
                dongle.mkdirs()
                val state = when {
                    existed -> "present"
                    dongle.isDirectory -> "was missing - created"
                    else -> "MISSING (could not create)"
                }
                val eboot = if (File(game, "USRDIR/EBOOT.BIN").isFile) "present" else "MISSING"
                log(configDir, "  $id: DONGLE $state, USRDIR/EBOOT.BIN $eboot")
            }
        }

        val gundam = File(gameRoot, "EXVSFB000")
        if (gundam.isDirectory) File(gundam, "USRDIR/GEF/patch_21_02/USB").mkdirs()
    }
}
