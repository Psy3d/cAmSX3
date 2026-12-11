package com.armsx3.cabinet

import android.content.Context
import androidx.core.content.edit
import com.armsx2.runtime.MainActivityRuntime

/**
 * cAmSX3 0.0.3: ARMSX3 1.8.2 took over our arcade code under its own pref names. This moves the
 * player's choices from cAmSX3 0.0.1/0.0.2 across once, so nothing is lost on the update:
 *  - Always fire:       `camsx3.autoFire.<ID>`          -> `arcade.autoFire.<ID>`
 *  - Arcade Controls:   `camsx3.arcadeControls.<...>`   -> `arcade.controls.<...>`
 *  - Card names:        prefs file `camsx3_card_names`  -> `arcade_card_names`
 * A value already under the new name wins. Needs MainActivityRuntime.prefs to be loaded.
 */
object ArcadePrefsMigration {
    private const val DONE = "camsx3.migrated.arcadePrefs182"

    private val RENAMES = listOf(
        "camsx3.autoFire." to "arcade.autoFire.",
        "camsx3.arcadeControls." to "arcade.controls.",
    )

    fun run(context: Context) {
        val prefs = MainActivityRuntime.prefs
        if (prefs.getBoolean(DONE, false)) return
        runCatching {
            val all = prefs.all
            prefs.edit {
                all.forEach { (key, value) ->
                    val (old, new) = RENAMES.firstOrNull { key.startsWith(it.first) } ?: return@forEach
                    val target = new + key.removePrefix(old)
                    if (!all.containsKey(target)) {
                        when (value) {
                            is Boolean -> putBoolean(target, value)
                            is String -> putString(target, value)
                            is Int -> putInt(target, value)
                            is Long -> putLong(target, value)
                            is Float -> putFloat(target, value)
                        }
                    }
                    remove(key)
                }
            }

            val oldNames = context.getSharedPreferences("camsx3_card_names", Context.MODE_PRIVATE)
            val newNames = context.getSharedPreferences("arcade_card_names", Context.MODE_PRIVATE)
            val names = oldNames.all
            if (names.isNotEmpty()) {
                newNames.edit {
                    names.forEach { (id, name) ->
                        if (name is String && !newNames.contains(id)) putString(id, name)
                    }
                }
                oldNames.edit { clear() }
            }
        }
        prefs.edit { putBoolean(DONE, true) }
    }
}
