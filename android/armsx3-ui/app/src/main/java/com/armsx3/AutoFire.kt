package com.armsx3

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.edit
import com.armsx2.EmuState
import com.armsx2.runtime.MainActivityRuntime
import java.io.File

/**
 * cAmSX3 "Always fire" for the gun games (user, 2026-12-06). It's a per-game toggle on the
 * cabinet home (Select, or tap the hint). While it's on and the game is running (not paused), the
 * gun triggers are pulled on their own, about 10 times a second, so nobody has to hold a trigger
 * through a whole run.
 *
 * Which triggers:
 * - Razing Storm: only the 1P fire. Its second gun slot is the pedal, not a gun.
 * - Dark Escape, Deadstorm Pirates, Sailor Zombie: the 1P and 2P fire. One player holds both guns
 *   (left stick = 1P gun on LT, right stick = 2P gun on RT), so both fire.
 *
 * The pulses go on the button each fire action is bound to: the player's Arcade Controls choice,
 * or the shipped layout. Nothing changes in the core or the usio files.
 */
object AutoFire {
    private const val PREF = "camsx3.autoFire."
    private const val PHASE_MS = 50L

    /** Gun game title ID -> the Arcade Controls actions that fire. */
    private val SHOOTERS = mapOf(
        "DE4D00000" to listOf("p1fire", "p2fire"),
        "DPSE00000" to listOf("p1fire", "p2fire"),
        "SZAKB0000" to listOf("p1fire", "p2fire"),
        "RZST00000" to listOf("fire"),
    )

    // Bumped on every toggle so the cabinet redraws.
    val revision = mutableIntStateOf(0)

    private fun key(id: String?): String? = id?.let { i -> SHOOTERS.keys.firstOrNull { it.equals(i, ignoreCase = true) } }

    fun supports(id: String?): Boolean = key(id) != null

    fun enabled(id: String?): Boolean {
        val k = key(id) ?: return false
        return runCatching { MainActivityRuntime.prefs.getBoolean(PREF + k, false) }.getOrDefault(false)
    }

    fun toggle(id: String?): Boolean {
        val k = key(id) ?: return false
        val on = !enabled(k)
        MainActivityRuntime.prefs.edit { putBoolean(PREF + k, on) }
        revision.intValue++
        return true
    }

    // --- runtime ---

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var codes: IntArray = IntArray(0)
    private var down = false

    private val tick = object : Runnable {
        override fun run() {
            val active = MainActivityRuntime.eState.value == EmuState.RUNNING &&
                !com.armsx2.ui.WindowImpl.overlayVisible.value
            if (active) {
                down = !down
                press(down)
            } else if (down) {
                down = false
                press(false)
            }
            handler.postDelayed(this, PHASE_MS)
        }
    }

    private fun press(pressed: Boolean) {
        codes.forEach { runCatching { Rpcs3Bridge.setPadButton(0, it, 0, pressed) } }
    }

    /** Before a boot: start pulsing if [bootPath] is a gun game with Always fire on. */
    fun arm(context: Context, configDir: File, bootPath: String) {
        handler.post {
            stopTicking()
            val id = SHOOTERS.keys.firstOrNull { bootPath.contains(it, ignoreCase = true) } ?: return@post
            if (!enabled(id)) return@post
            val buttons = SHOOTERS.getValue(id).mapNotNull { ArcadeControls.boundButton(context, id, it) }
            codes = buttons.mapNotNull { keycodeFor(it) }.distinct().toIntArray()
            if (codes.isEmpty()) return@post
            ArcadePack.log(configDir, "Always fire: $id pulls ${buttons.joinToString { ArcadeControls.label(it) }}")
            handler.post(tick)
        }
    }

    /** After a game stops. */
    fun disarm() {
        handler.post { stopTicking() }
    }

    private fun stopTicking() {
        handler.removeCallbacks(tick)
        if (down) press(false)
        down = false
        codes = IntArray(0)
    }

    /** A usio.yml pad button name to the Android keycode the bridge takes (A = Cross, as in Rpcs3Bridge). */
    private fun keycodeFor(button: String): Int? = when (button) {
        "Cross" -> KeyEvent.KEYCODE_BUTTON_A
        "Circle" -> KeyEvent.KEYCODE_BUTTON_B
        "Square" -> KeyEvent.KEYCODE_BUTTON_X
        "Triangle" -> KeyEvent.KEYCODE_BUTTON_Y
        "L1" -> KeyEvent.KEYCODE_BUTTON_L1
        "R1" -> KeyEvent.KEYCODE_BUTTON_R1
        "L2" -> KeyEvent.KEYCODE_BUTTON_L2
        "R2" -> KeyEvent.KEYCODE_BUTTON_R2
        "L3" -> KeyEvent.KEYCODE_BUTTON_THUMBL
        "R3" -> KeyEvent.KEYCODE_BUTTON_THUMBR
        "Start" -> KeyEvent.KEYCODE_BUTTON_START
        "Select" -> KeyEvent.KEYCODE_BUTTON_SELECT
        "D-Pad Up" -> KeyEvent.KEYCODE_DPAD_UP
        "D-Pad Down" -> KeyEvent.KEYCODE_DPAD_DOWN
        "D-Pad Left" -> KeyEvent.KEYCODE_DPAD_LEFT
        "D-Pad Right" -> KeyEvent.KEYCODE_DPAD_RIGHT
        else -> null
    }
}
