package com.armsx3.cabinet

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.armsx2.GameInfo
import com.armsx3.PlayerName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The card name editor for DBZ and Gundam (Select on the cabinet). Start saves, Y puts PLAYER back,
 * B closes. Touch works too.
 */
@Composable
fun PlayerNameDialog(game: GameInfo, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = CamGames.id(game) ?: return
    var status by remember { mutableStateOf<PlayerName.Status?>(null) }
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    LaunchedEffect(game) {
        val s = withContext(Dispatchers.IO) { PlayerName.inspect(context.applicationContext, game) }
        status = s
        if (s is PlayerName.Status.Ready) text = s.name
        busy = false
    }
    // Once, when the name is first read (a save also updates status; refocusing then reopened the keyboard).
    val ready = status is PlayerName.Status.Ready
    LaunchedEffect(ready) {
        if (ready) runCatching { focus.requestFocus() }
    }

    /** [close]: Start / the Save hint close the box once saved (user, 2026-12-10), with a toast saying
     *  what was saved. Y (reset) keeps it open. A failure always stays open with its message. */
    fun save(name: String, close: Boolean = false) {
        if (busy || status !is PlayerName.Status.Ready) return
        // The keyboard covers the result line in landscape: close it so "Saved" shows.
        keyboard?.hide()
        focusManager.clearFocus()
        busy = true
        message = "Saving…"; error = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { PlayerName.write(context.applicationContext, game, name) }
            busy = false
            r.onSuccess {
                text = it
                status = (status as? PlayerName.Status.Ready)?.copy(name = it)
                message = "Saved. Next time the game starts, tap the card (LB) to log in as $it. The game files aren't changed."
                error = false
                com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
                if (close) {
                    android.widget.Toast.makeText(
                        context, "Card name saved: $it. Tap the card (LB) in game to log in.", android.widget.Toast.LENGTH_LONG,
                    ).show()
                    onClose()
                }
            }.onFailure {
                message = it.message ?: "Couldn't save."
                error = true
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .width(600.dp)
                .background(Color(0xFF121214), RoundedCornerShape(16.dp))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                .padding(horizontal = 24.dp, vertical = 18.dp)
                .onPreviewKeyEvent { e ->
                    if (e.nativeKeyEvent.action != KeyEvent.ACTION_DOWN || e.nativeKeyEvent.repeatCount != 0) {
                        return@onPreviewKeyEvent when (e.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_Y -> true
                            else -> false
                        }
                    }
                    when (e.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_BUTTON_B -> { onClose(); true }
                        KeyEvent.KEYCODE_BUTTON_START -> { save(text, close = true); true }
                        KeyEvent.KEYCODE_BUTTON_Y -> { save(PlayerName.DEFAULT); true }
                        else -> false
                    }
                },
        ) {
            Text("CARD NAME", color = CamRed, fontSize = 13.sp, fontFamily = CamDisplay, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                game.displayTitle(false), color = Color.White, fontSize = 18.sp, fontFamily = CamDisplay,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            when (val s = status) {
                null -> Text("Reading the game file…", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
                is PlayerName.Status.Unavailable ->
                    Text(s.why, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, lineHeight = 20.sp)
                is PlayerName.Status.Ready -> {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(PlayerName.maxChars(id) * 2) },
                        singleLine = true,
                        // readOnly, not enabled: re-enabling the field after a save refocused it and
                        // brought the keyboard back over the result line.
                        readOnly = busy,
                        label = { Text("Name on your card") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { save(text, close = true) }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CamRed,
                            cursorColor = CamRed,
                            focusedLabelColor = CamRed,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(PlayerName.rules(id), color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = if (error) CamRed else Color.White.copy(alpha = 0.85f), fontSize = 13.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (status is PlayerName.Status.Ready) {
                    DialogHint("Start", "Save") { save(text, close = true) }
                    DialogHint("Y", "Reset to ${PlayerName.DEFAULT}") { save(PlayerName.DEFAULT) }
                }
                DialogHint("B", "Close", onClose)
            }
        }
    }
}

@Composable
private fun DialogHint(key: String, label: String, onTap: () -> Unit) {
    Box(
        Modifier.background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(onClick = onTap),
    ) {
        Row {
            Text(key, color = CamRed, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        }
    }
}
