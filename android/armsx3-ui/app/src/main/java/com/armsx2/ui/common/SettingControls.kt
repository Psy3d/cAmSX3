package com.armsx2.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.armsx2.ui.settings.controllerFocusable
import com.armsx3.cabinet.CabRow
import com.armsx3.cabinet.CabSwitch

@Composable
fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Match ToggleRow: menu SFX on every flip, and a "toggle:$title" nav id so the controller can
    // reach the row (the updater switches were touch-only before) and settings-search can jump to it.
    val emit: (Boolean) -> Unit = {
        com.armsx2.MenuSfx.play(if (it) com.armsx2.MenuSfx.Event.TOGGLE_ON else com.armsx2.MenuSfx.Event.TOGGLE_OFF)
        onCheckedChange(it)
    }
    val id = "toggle:$title"
    CabRow(
        label = title,
        id = id,
        description = description,
        onClick = { emit(!checked) },
        modifier = modifier.controllerFocusable(
            controllerId = id,
            info = title to description,
            onConfirm = { emit(!checked) },
            onLeft = { if (checked) emit(false) },
            onRight = { if (!checked) emit(true) },
        ),
        trailing = { CabSwitch(checked, emit) },
    )
}