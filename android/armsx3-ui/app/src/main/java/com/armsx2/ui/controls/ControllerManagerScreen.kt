package com.armsx2.ui.controls

import com.armsx2.ui.common.askBeforeReplacing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.armsx3.cabinet.CabShape as RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.armsx3.cabinet.CabOutlinedButton as OutlinedButton
import com.armsx3.cabinet.CabField as OutlinedTextField
import com.armsx3.cabinet.CabSurface as Surface
import androidx.compose.material3.Text
import com.armsx3.cabinet.CabTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.armsx2.input.ControllerMappings
import com.armsx2.i18n.str
import com.armsx2.ui.common.ArmsBackdrop
import com.armsx2.ui.common.ArmsTopBar
import com.armsx2.ui.common.GlassPanel
import com.armsx2.ui.common.RoundAction
import com.armsx2.ui.common.SectionTitle
import com.armsx2.ui.common.SettingSwitchRow
import com.armsx2.ui.settings.controllerFocusable

@Composable
fun ControllerManagerScreen(onBack: () -> Unit, viewModel: ControllerManagerViewModel = viewModel()) {
    val state = viewModel.state.value
    LaunchedEffect(Unit) { viewModel.refresh() }
    DisposableEffect(viewModel) { onDispose(viewModel::cancelCapture) }

    val sections = listOf(
        ControllerSection.Buttons to str("pad.section.buttonMapping"),
        ControllerSection.Motion to str("pad.section.motion"),
        ControllerSection.Profiles to str("pad.section.padProfiles"),
        ControllerSection.Hotkeys to str("tab.hotkeys"),
    )
    com.armsx3.cabinet.RackScreen(
        title = str("tab.controls"),
        items = sections.map { com.armsx3.cabinet.RackItem("controls.section.${it.first.name.lowercase()}", it.second) },
        selected = sections.indexOfFirst { it.first == state.section }.coerceAtLeast(0),
        onSelect = { viewModel.setSection(sections[it].first) },
        onBack = onBack,
        actions = listOf(com.armsx3.cabinet.StripButton("\u21BA", str("action.reset"), "settings.action.reset", viewModel::resetPlayer)),
        modifier = Modifier.onPreviewKeyEvent { event ->
            if (state.capturingAction != null && event.type == KeyEventType.KeyDown) {
                viewModel.captureKey(event.nativeKeyEvent.keyCode)
            } else false
        },
    ) {
        // Which player: every section but the hotkeys is one player's.
        if (state.section != ControllerSection.Hotkeys) {
            com.armsx2.ui.settings.SegmentedRow(
                label = "Player",
                options = (1..com.armsx2.input.PadRouter.MAX_PADS).map { "P$it" },
                selectedIndex = state.player,
                description = str("pad.editing.description"),
                controllerKey = "controls.player",
                onChange = { viewModel.setPlayer(it) },
            )
        }
        ControllerBindings(state, viewModel, Modifier.fillMaxWidth())
        if (state.section == ControllerSection.Buttons) ControllerOptions(state, viewModel)
    }
    // No capture dialog. A Compose AlertDialog is a separate focused WINDOW that swallowed all
    // controller key events before either this Activity's dispatchKeyEvent or the main Compose
    // tree could see them — so no button ever bound (the 2.6.0 "can't remap buttons" bug). The
    // bind prompt now shows inline on the row (highlight + "press a button" text, like hotkeys),
    // and the key is captured in MainActivityRuntime.dispatchKeyEvent via capturePadAction.
}

@Composable
private fun ControllerOptions(state: ControllerManagerUiState, viewModel: ControllerManagerViewModel) {
    Column {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            SectionTitle(str("tab.controls"))
            com.armsx3.cabinet.CabRow(
                str("pad.preview.title"), id = "controls.preview",
                modifier = Modifier.controllerFocusable("controls.preview", onConfirm = ControllerPreview::open),
                onClick = ControllerPreview::open,
            )
            SettingSwitchRow(
                str("pad.rumble.label"), str("pad.rumble.description"), state.rumble, viewModel::setRumble,
            )
            // No multitap row: the PS3 has seven ports and no accessory to enable.
            SettingSwitchRow(
                str("pad.dpadAsLeftStick.label"), str("pad.dpadAsLeftStick.description"), state.dpadAsStick, viewModel::setDpadAsStick,
            )
            // Here as well as in the Pad tab: docking happens mid-game, and this is the screen open then.
            SettingSwitchRow(
                str("pad.allToPlayer1.label"), str("pad.allToPlayer1.description"), state.allToPlayer1, viewModel::setAllToPlayer1,
            )
            // Which player each connected controller is. Several can share one.
            if (!state.allToPlayer1 && state.pads.isNotEmpty()) {
                SectionTitle(str("pad.section.controllers"), str("pad.assign.help"))
                state.pads.forEach { pad ->
                    val pinned = state.pins[pad.descriptor]
                    Text(pad.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        val auto = { viewModel.setPin(pad.descriptor, null) }
                        ChoiceRow(str("pad.assign.auto"), pinned == null, auto, Modifier.controllerFocusable("controls.pad.${pad.descriptor}.auto", RoundedCornerShape(14.dp), onConfirm = auto))
                        for (p in 0 until com.armsx2.input.PadRouter.MAX_PADS) {
                            val pick = { viewModel.setPin(pad.descriptor, p) }
                            ChoiceRow("P${p + 1}", pinned == p, pick, Modifier.controllerFocusable("controls.pad.${pad.descriptor}.p${p + 1}", RoundedCornerShape(14.dp), onConfirm = pick))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ControllerBindings(state: ControllerManagerUiState, viewModel: ControllerManagerViewModel, modifier: Modifier) {
    Column(modifier) {
        SectionTitle(
            when (state.section) {
                ControllerSection.Buttons -> str("pad.section.buttonMapping")
                ControllerSection.Motion -> str("pad.section.motion")
                ControllerSection.Profiles -> str("pad.section.padProfiles")
                ControllerSection.Hotkeys -> str("hotkeys.header")
            },
            when (state.section) {
                ControllerSection.Buttons -> str("pad.instruction.tapThenPress")
                ControllerSection.Motion -> str("pad.motion.help")
                ControllerSection.Profiles -> str("pad.padProfiles.controlsInfo")
                ControllerSection.Hotkeys -> str("hotkeys.help")
            },
        )
        if (state.section == ControllerSection.Profiles) {
            ProfilePanel(state, viewModel)
        } else if (state.section != ControllerSection.Hotkeys) {
            run {
                val shown = if (state.section == ControllerSection.Motion) ControllerMappings.motionActions
                else ControllerMappings.buttonActions
                BindingGrid(shown) { action ->
                    BindingRow(
                        controllerId = "controls.button.${action.id}",
                        label = action.label,
                        binding = ControllerMappings.labelForKey(ControllerMappings.physicalFor(action, state.player)),
                        capturing = state.capturingAction == action,
                        onBind = { if (state.capturingAction == action) viewModel.cancelCapture() else viewModel.beginCapture(action) },
                        onClear = { viewModel.clear(action) },
                    )
                }
            }
        } else {
            run {
                BindingGrid(ControllerMappings.hotkeysInDisplayOrder.filter { it.supported }) { hotkey ->
                    BindingRow(
                        controllerId = "controls.hotkey.${hotkey.name}",
                        label = hotkey.label,
                        binding = ControllerMappings.hotkeyLabel(hotkey),
                        capturing = ControllerMappings.captureHotkey.value == hotkey,
                        onBind = { viewModel.beginHotkeyCapture(hotkey) },
                        onClear = { viewModel.clearHotkey(hotkey) },
                    )
                }
            }
        }
    }
}

/**
 * Saved mapping profiles: one tap loads a profile into the player picked on the left, mid-game.
 * Saving happens here too, so a map made for one game is a tap away in the next.
 */
@Composable
private fun ProfilePanel(state: ControllerManagerUiState, viewModel: ControllerManagerViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.profiles.isEmpty()) {
            Text(
                str("pad.padProfiles.none"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.profiles.forEach { name ->
            val load = { viewModel.loadProfile(name) }
            ChoiceRow(
                name,
                state.loadedProfile == (state.player to name),
                load,
                Modifier.fillMaxWidth().controllerFocusable("controls.profile.$name", RoundedCornerShape(14.dp), onConfirm = load),
            )
        }
        Text(
            str("pad.padProfiles.saveNewLabel"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val newName = remember { mutableStateOf("") }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Inline, never a dialog: a Dialog is its own window and would swallow the pad keys.
            OutlinedTextField(
                value = newName.value,
                onValueChange = { newName.value = it },
                singleLine = true,
                placeholder = { Text(str("pad.padProfiles.namePlaceholder")) },
                modifier = Modifier.weight(1f),
            )
            val save = {
                val name = newName.value
                askBeforeReplacing(name, ControllerMappings.hasProfile(name)) {
                    if (viewModel.saveProfile(name)) newName.value = ""
                }
            }
            OutlinedButton(
                onClick = save,
                enabled = newName.value.isNotBlank(),
                modifier = Modifier.controllerFocusable("controls.profile.save", onConfirm = save),
            ) { Text(str("pad.padProfiles.saveAs")) }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    com.armsx3.cabinet.CabChoice(label, selected, onClick, modifier)
/** Bindings two by two: a pad has a lot of buttons, and each needs only a name and a key. */
@Composable
private fun <T> BindingGrid(items: List<T>, row: @Composable (T) -> Unit) = BoxWithConstraints {
    val columns = if (maxWidth > 600.dp) 2 else 1
    Column {
        items.chunked(columns).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.forEach { item -> Column(Modifier.weight(1f)) { row(item) } }
                if (line.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BindingRow(controllerId: String, label: String, binding: String, capturing: Boolean, onBind: () -> Unit, onClear: () -> Unit) {
    val id = "$controllerId.bind"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            com.armsx3.cabinet.CabRow(
                label = label,
                id = id,
                onClick = onBind,
                modifier = Modifier.controllerFocusable(id, onConfirm = onBind, onSecondary = onClear),
                trailing = {
                    if (capturing) com.armsx3.cabinet.CabChoice(str("hotkeys.capturePrompt"), true, onBind)
                    else com.armsx3.cabinet.RowValue(binding.ifBlank { str("hotkeys.notSet") })
                },
            )
        }
        if (binding.isNotBlank()) {
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = onClear, modifier = Modifier.controllerFocusable("$controllerId.clear", onConfirm = onClear)) { Text(str("pad.action.clear")) }
        }
    }
}