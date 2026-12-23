package com.armsx2.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.armsx3.cabinet.CabShape as RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.armsx3.cabinet.CabSurface as Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.GameInfo
import com.armsx2.runtime.MainActivityRuntime
import com.armsx3.ArcadeControls

/**
 * cAmSX3 Settings > Arcade Controls: the player's own buttons for each cAm game, over the layouts
 * cAmSX3 ships. Separate from Controls (the PS3 pad setup) on purpose: the arcade games read the
 * pad through the USIO I/O board, so their buttons live in usio*.yml, not in the pad profile.
 * See [ArcadeControls] for how the choices reach the core.
 */
@Composable
fun ArcadeControlsTab(scopeGame: GameInfo?) {
    val context = LocalContext.current
    // Recompose on every change.
    @Suppress("UNUSED_VARIABLE") val revision = ArcadeControls.revision.intValue
    val games = ArcadeControls.games
    val start = remember {
        val id = scopeGame?.serial ?: MainActivityRuntime.currentGame.value?.serial
        games.indexOfFirst { it.id.equals(id, ignoreCase = true) }.coerceAtLeast(0)
    }
    var selected by remember { mutableStateOf(start) }
    val game = games[selected]

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HelpText(
            "Put any arcade control on the button you like. Anything you leave on Default keeps " +
                "cAmSX3's layout. Changes take effect the next time the game starts.",
        )
        SegmentedRow(
            label = "Game",
            options = games.map { it.name },
            selectedIndex = selected,
            onChange = { selected = it },
        )
        val options = ArcadeControls.BUTTONS
        game.actions.forEach { action ->
            val current = ArcadeControls.override(game.id, action.key)
            val shipped = ArcadeControls.shippedLabel(context, game.id, action)
            val index = if (current == null) 0 else options.indexOfFirst { it.first == current } + 1
            val shown = if (current == null) shipped else ArcadeControls.label(current)
            androidx.compose.runtime.key(game.id, action.key) {
                SegmentedRow(
                    // The label is the row's controller id, so the current button goes in the
                    // description: a label that changed with the value would drop the pad focus.
                    label = action.label,
                    description = if (current == null) "On $shown (cAmSX3 default)" else "On $shown (your choice)",
                    options = listOf("Default ($shipped)") + options.map { it.second },
                    selectedIndex = index,
                    notDefault = current != null,
                    onChange = { i ->
                        ArcadeControls.set(game.id, action.key, if (i == 0) null else options[i - 1].first)
                    },
                )
            }
        }
        if (ArcadeControls.hasOverrides(game.id)) {
            val reset = { ArcadeControls.reset(game.id) }
            Surface(
                onClick = reset,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .controllerFocusable("arcadeControls.reset.${game.id}", RoundedCornerShape(22.dp), onConfirm = reset),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
            ) {
                Text(
                    "Reset ${game.name} to cAmSX3's layout",
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 16.sp,
                    fontFamily = com.armsx3.cabinet.CamDisplay,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                )
            }
        }
    }
}
