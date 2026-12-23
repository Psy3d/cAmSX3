package com.armsx2.ui.bios

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import com.armsx3.cabinet.CabShape as RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.armsx3.cabinet.CabOutlinedButton as OutlinedButton
import com.armsx3.cabinet.CabSurface as Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import com.armsx2.i18n.I18n
import com.armsx2.i18n.str
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.ui.common.FileBrowserDialog
import com.armsx2.ui.common.ArmsBackdrop
import com.armsx2.ui.common.canBrowse
import com.armsx2.ui.settings.controllerFocusable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.armsx3.core.FirmwareRepository
import com.armsx3.core.FirmwareStatus
import com.armsx3.core.ProgressRepository
import com.armsx3.core.ARMSX3

/**
 * PS3 firmware, replacing ARMSX2's PS2 BIOS manager.
 *
 * The old screen listed .bin BIOS dumps, let you choose a per-game one, and
 * imported .mec/.nvm companions. None of that maps: PS3 firmware is a single
 * PS3UPDAT.PUP that gets INSTALLED into dev_flash rather than selected. There is
 * one system firmware, so there is nothing to choose between and nothing to
 * override per game -- hence one status card and one action.
 *
 * It also reported "No valid PS2 BIOS files found in that folder" and never
 * showed the firmware you had already installed, because it was reading a BIOS
 * directory that does not exist here instead of asking FirmwareRepository.
 *
 */
@Composable
fun BiosManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version by FirmwareRepository.version
    val status by FirmwareRepository.status
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var showBrowser by remember { mutableStateOf(false) }

    // Re-read fw.json on entry. Firmware may have been installed by the setup
    // wizard in this same session, and the repository is otherwise only loaded
    // once at startup -- which is why this screen used to look empty right after
    // a successful install.
    LaunchedEffect(Unit) { runCatching { FirmwareRepository.load() } }

    // Install takes a URI, not a File.
    //
    // The core is handed a file descriptor either way, and openAssetFileDescriptor resolves a
    // content:// URI exactly as happily as a file://. Routing both paths through one function is
    // what lets the SAF picker below share it -- the in-app browser cannot reach a MicroSD on
    // Android 11 and later, because storageRoots() enumerates /storage by POSIX and a removable
    // volume is not listable that way. Reported on an Odin 3 Max: the picker showed internal
    // storage only. The package installer already had this second route; firmware never did.
    val installFirmware: (android.net.Uri) -> Unit = { uri ->
        busy = true
        message = null
        MainActivityRuntime.invoke {
            // The installer's own reason, caught as it fails: the progress entry is dropped the
            // moment it finishes, so it cannot be read back afterwards. Without it every failure
            // showed "not a repack", including a data folder that refused the write (#146).
            var reason: String? = null
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val id = ProgressRepository.create(context, "Installing firmware") { update ->
                        if (update.isFailed()) reason = update.message
                        com.armsx2.FirmwareCompile.onUpdate(update)
                    }
                    context.contentResolver
                        .openAssetFileDescriptor(uri, "r")
                        .use { afd ->
                            val fd = afd?.parcelFileDescriptor?.fd
                                ?: return@runCatching false
                            ARMSX3.instance.installFw(fd, id)
                        }
                }.getOrDefault(false)
            }
            busy = false
            if (!ok) {
                message = reason?.takeIf { it.isNotBlank() }
                    ?.let { I18n.get("bios.firmware.failedReason").format(it) }
                    ?: I18n.get("bios.firmware.failed")
            }
        }
    }

    // */* rather than a PUP MIME type: Android has no type for a PS3 firmware update, and every
    // provider reports something different for it -- octet-stream, nothing at all, or the type of
    // whatever extension it guesses. A filtered picker would grey the file out on some devices.
    val safPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(installFirmware) }

    com.armsx2.ui.xmb.LocalXmbCollector.current?.let { c ->
        val ok = str("action.ok")
        val cancel = str("action.cancel")
        val installWord = str("packages.updates.install")
        val installAsk = str("xmb.packages.installAsk")
        val roots = remember { com.armsx2.ui.xmb.XmbFiles.roots(context) }
        val folderIcon = com.armsx2.ui.xmb.XmbIcon("explore_category_game", "item_tex_plain_folder", "\uD83D\uDCC2")
        val driveIcon = com.armsx2.ui.xmb.XmbIcon("explore_category_photo", "item_tex_usb_connection", "\uD83D\uDCBE")
        LaunchedEffect(message) {
            val m = message ?: return@LaunchedEffect
            com.armsx2.ui.xmb.XmbDialogs.target()?.tell(m, ok)
            message = null
        }
        androidx.compose.foundation.layout.Column {
            com.armsx2.ui.xmb.XmbCollected(
                c,
                com.armsx2.ui.xmb.XmbNode.Action(
                    "fw.status",
                    if (status == FirmwareStatus.None) str("bios.firmware.notInstalled") else version?.takeIf { it.isNotBlank() } ?: str("setup.status.installed"),
                    c.icon,
                    if (busy) str("setup.firmware.installing") else str("setup.step.bios.description"),
                ) {},
            )
            if (!busy && canBrowse()) {
                com.armsx2.ui.xmb.XmbCollectedSection(c, "fw.storage", str("xmb.update.storage")) {
                    val inner = com.armsx2.ui.xmb.LocalXmbCollector.current ?: return@XmbCollectedSection
                    roots.forEach { (label, dir) ->
                        com.armsx2.ui.xmb.XmbCollected(
                            inner,
                            com.armsx2.ui.xmb.XmbFiles.folder(
                                "fw.root.${dir.absolutePath}", label, dir, driveIcon, folderIcon, setOf("pup"), { c.icon },
                            ) { f ->
                                com.armsx2.ui.xmb.XmbDialogs.target()?.ask(installAsk.format(f.name), installWord, cancel, focusNo = true) {
                                    installFirmware(android.net.Uri.fromFile(f))
                                }
                            },
                        )
                    }
                }
            }
            if (!busy) {
                com.armsx2.ui.xmb.XmbCollected(
                    c,
                    com.armsx2.ui.xmb.XmbNode.Action("fw.external", str("packages.select.external"), driveIcon) { safPicker.launch(arrayOf("*/*")) },
                )
            }
        }
        return
    }

    if (showBrowser) {
        FileBrowserDialog(
            title = str("setup.bios.selectTitle"),
            extensions = setOf("pup"),
            onPick = { file ->
                showBrowser = false
                installFirmware(android.net.Uri.fromFile(file))
            },
            onDismiss = { showBrowser = false },
        )
    }

    val installed = status != FirmwareStatus.None
    val browse = {
        // In-app browser when storage is visible; otherwise say why rather than opening an empty list.
        if (canBrowse()) showBrowser = true else message = I18n.get("bios.firmware.needsStorage")
    }
    val external = { safPicker.launch(arrayOf("*/*")) }
    ArmsBackdrop {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            com.armsx2.ui.common.ArmsTopBar(
                title = str("setup.step.bios.title"),
                leading = { com.armsx2.ui.common.RoundAction("\u2190", str("action.back"), onBack, controllerId = "firmware.back") },
            )
            Column(Modifier.padding(start = 30.dp, end = 22.dp, top = 22.dp, bottom = 20.dp)) {
                Text(
                    if (installed) str("setup.status.installed") else str("bios.firmware.notInstalled"),
                    color = if (installed) Color.White.copy(alpha = 0.6f) else com.armsx3.cabinet.CamRed,
                    fontSize = 16.sp,
                    fontFamily = com.armsx3.cabinet.CamDisplay,
                )
                // Version comes from the installed dev_flash, so this reflects the firmware actually
                // in use rather than the last file picked.
                Text(
                    version?.takeIf { installed && it.isNotBlank() } ?: "\u2013.\u2013\u2013",
                    color = Color.White,
                    fontSize = 74.sp,
                    lineHeight = 78.sp,
                    style = com.armsx3.cabinet.Leaning,
                    maxLines = 1,
                )
                Text(
                    str("setup.step.bios.description"),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.widthIn(max = 560.dp),
                )
                message?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }
            Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 20.dp)) {
                if (busy) {
                    com.armsx3.cabinet.CabRow(
                        label = str("setup.firmware.installing"),
                        trailing = { CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) },
                    )
                } else {
                    com.armsx3.cabinet.CabRow(
                        label = if (installed) str("bios.firmware.reinstall") else str("setup.bios.selectTitle"),
                        id = "firmware.install",
                        onClick = browse,
                        modifier = Modifier.controllerFocusable("firmware.install", onConfirm = browse),
                        trailing = { com.armsx3.cabinet.RowValue("\u203A") },
                    )
                    // Reaches storage the in-app browser cannot open by path: USB-OTG, and MicroSD on
                    // devices that only expose it through SAF. Always offered, not just when canBrowse()
                    // fails -- a device can have all-files access AND still hide its card from a POSIX
                    // walk of /storage, which is exactly the case that was reported.
                    com.armsx3.cabinet.CabRow(
                        label = str("packages.select.external"),
                        id = "firmware.install.external",
                        onClick = external,
                        modifier = Modifier.controllerFocusable("firmware.install.external", onConfirm = external),
                        trailing = { com.armsx3.cabinet.RowValue("\u203A") },
                    )
                }
            }
        }
    }
}