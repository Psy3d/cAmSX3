package com.armsx2.ui.settingshub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.armsx2.config.ConfigStore
import com.armsx2.i18n.str
import com.armsx2.navigation.SettingsCategory
import com.armsx2.ui.settings.controllerFocusable

/** What the in-game menu's Renderer page can change: the Renderer tab's settings, and GPU Turbo,
 *  which that page shows and the full settings keep under Performance. */
internal val IN_GAME_RENDERER_KEYS: List<String> = categoryOverrideKeys(SettingsCategory.Graphics) + "ps3GpuTurbo"

/** How many of [keys] the game [serial] holds itself instead of following global. */
internal fun ownCount(serial: String?, keys: List<String>): Int {
    val overrides = serial?.takeIf { it.isNotBlank() }?.let(ConfigStore::loadOverrides) ?: return 0
    return keys.distinct().count(overrides::has)
}

/**
 * cAmSX3: puts one game's Renderer settings back on the global ones, as a labelled row (Az: a button
 * that says what it does, not an icon, and first on the page).
 *
 * It asks for a second press. It is the first control on the page, so the pad lands on it, and one A
 * too many would otherwise throw the game's settings away. [count] is read again after a reset and
 * whenever [key] changes.
 */
@Composable
internal fun RendererToGlobalRow(key: Any?, count: () -> Int, onReset: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    var resets by remember { mutableIntStateOf(0) }
    val own = remember(key, resets) { count() }
    LaunchedEffect(armed) {
        if (armed) {
            kotlinx.coroutines.delay(4000)
            armed = false
        }
    }
    val label = str(if (armed && own > 0) "renderer.toGlobal.again" else "renderer.toGlobal")
    val description = if (own == 0) str("renderer.toGlobal.none") else "${str("renderer.toGlobal.count")}: $own"
    val press: () -> Unit = {
        when {
            own == 0 -> Unit
            !armed -> armed = true
            else -> {
                armed = false
                onReset()
                resets++
            }
        }
    }
    com.armsx2.ui.xmb.LocalXmbCollector.current?.let { c ->
        com.armsx2.ui.xmb.XmbCollected(c, com.armsx2.ui.xmb.XmbNode.Action("renderer.toGlobal", label, c.icon) { press() })
        return
    }
    com.armsx3.cabinet.CabRow(
        label = label,
        id = "renderer.toGlobal",
        description = description,
        onClick = press,
        modifier = Modifier.controllerFocusable("renderer.toGlobal", onConfirm = press),
        trailing = { com.armsx3.cabinet.RowValue("\u203A") },
    )
}
