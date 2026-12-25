package com.armsx2

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Takes a file the player picked into the app's own storage without risking the one it replaces. */
object SafeImport {
    /**
     * Copy [open]'s stream over [dest]. It is written beside [dest] first and moved into place only
     * once all of it is there, so a copy that fails or turns out empty leaves [dest] as it was.
     * [beforeReplace] runs just before the move.
     */
    fun copy(dest: File, beforeReplace: () -> Unit = {}, open: () -> InputStream?): Boolean {
        val part = File(dest.parentFile, dest.name + ".part")
        return try {
            val copied = open()?.use { ins -> part.outputStream().use { ins.copyTo(it) } } ?: 0L
            if (copied > 0L) {
                beforeReplace()
                // Not renameTo: on Windows, where the unit tests also run, it does not replace a file.
                Files.move(part.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        } finally {
            part.delete()
        }
    }
}
