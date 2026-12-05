package com.armsx3

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.edit
import com.armsx2.runtime.MainActivityRuntime
import java.io.File

/**
 * cAmSX3 "Arcade Controls": the player's own button choices for the cAm games, laid over the
 * layouts cAmSX3 ships (`assets/arcade/config/usio*.yml`).
 *
 * The core already reads `config/usio_<TITLE_ID>.yml` instead of `usio.yml` when that file exists
 * (sys_usbd.cpp), so no core change is needed. The choices live in the app's prefs; before each
 * boot [apply] writes the game's file from the shipped layout plus those choices. With no choices
 * the shipped layout is used as is, so an arcade pack update still reaches every game the player
 * hasn't touched, and Reset always goes back to it.
 *
 * Android feeds the pad 1:1 into PS3 pad slot 1, so the yml names are PS3 names: Cross = A,
 * Circle = B, Square = X, Triangle = Y, L1/R1 = LB/RB, L2/R2 = LT/RT.
 */
object ArcadeControls {
    private const val ASSET_DIR = "arcade/config"
    private const val PREF_PREFIX = "camsx3.arcadeControls."

    /** "Mouse Button 8" is the unbound placeholder the shipped files use; it never fires on Android. */
    const val NONE = "Mouse Button 8"

    /** Pad buttons a function can go on: yml name to the label shown (Xbox-style, as the Odin 3 prints). */
    val BUTTONS: List<Pair<String, String>> = listOf(
        "Cross" to "A", "Circle" to "B", "Square" to "X", "Triangle" to "Y",
        "L1" to "LB", "R1" to "RB", "L2" to "LT", "R2" to "RT",
        "L3" to "L3", "R3" to "R3", "Start" to "Start", "Select" to "Back",
        "D-Pad Up" to "D-pad ↑", "D-Pad Down" to "D-pad ↓", "D-Pad Left" to "D-pad ←", "D-Pad Right" to "D-pad →",
        NONE to "None",
    )

    fun label(button: String): String = BUTTONS.firstOrNull { it.first == button }?.second ?: button

    /** One USIO function of one player (1-4), named as in the yml ("Tekken Button 1"). */
    data class Target(val player: Int, val function: String)

    /** A control as the player knows it ("Fire", "Button 3"); every target takes the same button. */
    data class Action(val key: String, val label: String, val targets: List<Target>)

    data class Game(val id: String, val name: String, val actions: List<Action>)

    // Bumped on every change so the settings screen redraws.
    val revision = mutableIntStateOf(0)

    private fun both(fn: String) = listOf(Target(1, fn), Target(2, fn))
    private fun gunCab(fn: String) = listOf(Target(1, fn), Target(3, fn))

    private fun cabinet(players: (String) -> List<Target>) = listOf(
        Action("coin", "Coin", players("Coin")),
        Action("test", "Test (operator menu)", players("Test")),
        Action("service", "Service", players("Service")),
    )

    private fun dirs(prefix: String) = listOf(
        Action("up", "$prefix up", both("Up")),
        Action("down", "$prefix down", both("Down")),
        Action("left", "$prefix left", both("Left")),
        Action("right", "$prefix right", both("Right")),
    )

    private val fighter: List<Action> =
        listOf(Action("start", "Start", both("Enter/Start"))) + dirs("Stick") +
            (1..5).map { Action("b$it", "Button $it", both("Tekken Button $it")) } + cabinet(::both)

    private val dbz: List<Action> =
        listOf(Action("start", "Start", both("Enter/Start"))) + dirs("Stick") +
            (1..5).map { Action("b$it", "Button $it", both("Tekken Button $it")) } +
            Action("card", "Card tap", both("Card Tapping")) + cabinet(::both)

    private val gundam: List<Action> = listOf(
        Action("start", "Start", both("Enter/Start")),
    ) + dirs("Lever") + listOf(
        Action("shoot", "Shoot", both("Tekken Button 1")),
        Action("melee", "Melee", both("Tekken Button 2")),
        Action("search", "Search", both("Tekken Button 3")),
        Action("costume", "Costume", both("Tekken Button 4")),
        Action("jump", "Jump / boost", both("Tekken Button 5")),
        Action("card", "Card tap", both("Card Tapping")),
    ) + cabinet(::both)

    private val taiko: List<Action> = listOf(
        Action("donL", "Don (left)", both("Taiko Hit Center Left")),
        Action("donR", "Don (right)", both("Taiko Hit Center Right")),
        Action("kaL", "Ka (left)", both("Taiko Hit Side Left")),
        Action("kaR", "Ka (right)", both("Taiko Hit Side Right")),
        Action("start", "Start", both("Enter/Start")),
    ) + dirs("Menu") + cabinet(::both)

    // Gun games read the guns as USIO players 3 (1P) and 4 (2P); see usio.yml.
    private fun gun(extra: List<Action> = emptyList()): List<Action> = listOf(
        Action("p1fire", "1P fire", listOf(Target(3, "Left"))),
        Action("p1start", "1P start", listOf(Target(3, "Tekken Button 2"))),
        Action("p1alt", "1P 2nd trigger", listOf(Target(3, "Right"))),
        Action("p2fire", "2P fire", listOf(Target(4, "Left"))),
        Action("p2start", "2P start", listOf(Target(4, "Tekken Button 2"))),
    ) + extra + listOf(
        Action("opEnter", "Operator menu: select", listOf(Target(3, "Enter/Start"))),
        Action("opUp", "Operator menu: up", listOf(Target(3, "Up"))),
        Action("opDown", "Operator menu: down", listOf(Target(3, "Down"))),
    ) + cabinet(::gunCab)

    private val razing: List<Action> = listOf(
        Action("fire", "Fire", listOf(Target(3, "Tekken Button 2"))),
        Action("pedal", "Pedal", listOf(Target(4, "Right"))),
        Action("p1start", "1P start", listOf(Target(3, "Left"))),
        Action("opEnter", "Operator menu: select", listOf(Target(3, "Enter/Start"))),
        Action("opUp", "Operator menu: up", listOf(Target(3, "Up"))),
        Action("opDown", "Operator menu: down", listOf(Target(3, "Down"))),
    ) + cabinet(::gunCab)

    val games: List<Game> = listOf(
        Game("T6AR00000", "Tekken 6", fighter),
        Game("T6BR00000", "Tekken 6 BR", fighter),
        Game("TTT2A0000", "Tekken Tag 2", fighter),
        Game("TTT2U0000", "Tekken Tag 2 Unlimited", fighter),
        Game("DBZBR0000", "DBZ Zenkai Battle", dbz),
        Game("EXVSFB000", "Gundam EXVS Full Boost", gundam),
        Game("TAIKOGRN0", "Taiko no Tatsujin", taiko),
        Game("DE4D00000", "Dark Escape 4D", gun(listOf(Action("mode3d", "2D / 3D", listOf(Target(3, "Tekken Button 1")))))),
        Game("DPSE00000", "Deadstorm Pirates SE", gun()),
        Game("SZAKB0000", "Sailor Zombie", gun()),
        Game("RZST00000", "Razing Storm", razing),
    )

    fun game(id: String?): Game? = games.firstOrNull { it.id.equals(id, ignoreCase = true) }

    // --- the player's choices (prefs) ---

    private fun prefKey(gameId: String, actionKey: String) = "$PREF_PREFIX$gameId.$actionKey"

    fun override(gameId: String, actionKey: String): String? =
        MainActivityRuntime.prefs.getString(prefKey(gameId, actionKey), null)

    fun hasOverrides(gameId: String): Boolean =
        game(gameId)?.actions?.any { override(gameId, it.key) != null } == true

    fun set(gameId: String, actionKey: String, button: String?) {
        MainActivityRuntime.prefs.edit {
            if (button == null) remove(prefKey(gameId, actionKey)) else putString(prefKey(gameId, actionKey), button)
        }
        revision.intValue++
    }

    fun reset(gameId: String) {
        val g = game(gameId) ?: return
        MainActivityRuntime.prefs.edit { g.actions.forEach { remove(prefKey(gameId, it.key)) } }
        revision.intValue++
    }

    // --- the shipped layout ---

    private val shipped = HashMap<String, List<Pair<String, LinkedHashMap<String, String>>>>()

    /** The game's own shipped file when it has one, otherwise the shared usio.yml. */
    private fun shippedAsset(context: Context, gameId: String): String {
        val own = "usio_$gameId.yml"
        val names = context.assets.list(ASSET_DIR).orEmpty()
        return if (own in names) own else "usio.yml"
    }

    private fun parse(text: String): List<Pair<String, LinkedHashMap<String, String>>> {
        val out = mutableListOf<Pair<String, LinkedHashMap<String, String>>>()
        text.lines().forEach { line ->
            if (line.isBlank()) return@forEach
            if (!line.startsWith(" ")) {
                out += line.trim().removeSuffix(":") to LinkedHashMap()
            } else {
                val i = line.indexOf(": ")
                if (i > 0 && out.isNotEmpty()) out.last().second[line.substring(0, i).trim()] = line.substring(i + 2).trim()
            }
        }
        return out
    }

    private fun shippedLayout(context: Context, gameId: String): List<Pair<String, LinkedHashMap<String, String>>> =
        shipped.getOrPut(gameId) {
            val text = context.assets.open("$ASSET_DIR/${shippedAsset(context, gameId)}").use { String(it.readBytes()) }
            parse(text)
        }

    /** What an action is on in the shipped layout, e.g. "LT / X / A". */
    fun shippedLabel(context: Context, gameId: String, action: Action): String {
        val t = action.targets.first()
        val player = shippedLayout(context, gameId).firstOrNull { it.first == "Player ${t.player}" }?.second ?: return "?"
        val bound = listOfNotNull(player[t.function], player["${t.function} 2"], player["${t.function} 3"])
            .filter { it != NONE }
            .ifEmpty { listOf(player[t.function] ?: NONE) }
        return bound.joinToString(" / ") { label(it) }
    }

    /** The pad button (yml name) an action is on now: the player's choice, else the shipped one. Null when unbound. */
    fun boundButton(context: Context, gameId: String, actionKey: String): String? {
        val action = game(gameId)?.actions?.firstOrNull { it.key == actionKey } ?: return null
        override(gameId, actionKey)?.let { return it.takeIf { b -> b != NONE } }
        val t = action.targets.first()
        val player = runCatching { shippedLayout(context, gameId) }.getOrNull()
            ?.firstOrNull { it.first == "Player ${t.player}" }?.second ?: return null
        return player[t.function]?.takeIf { it != NONE }
    }

    /**
     * Before a boot (and after each change): write `usio_<ID>.yml` for the game in [bootPath].
     * Without choices a game that ships its own file gets that file back, and any other game's
     * file is removed so the core falls back to the shipped usio.yml.
     */
    fun apply(context: Context, configDir: File, bootPath: String) {
        val g = games.firstOrNull { bootPath.contains(it.id, ignoreCase = true) } ?: return
        runCatching {
            val file = File(configDir, "usio_${g.id}.yml")
            val asset = shippedAsset(context, g.id)
            if (!hasOverrides(g.id)) {
                if (asset == "usio.yml") {
                    if (file.isFile) file.delete()
                } else {
                    context.assets.open("$ASSET_DIR/$asset").use { input -> file.outputStream().use { input.copyTo(it) } }
                }
                return
            }
            val layout = shippedLayout(context, g.id).map { (name, keys) -> name to LinkedHashMap(keys) }
            val changed = mutableListOf<String>()
            g.actions.forEach { action ->
                val button = override(g.id, action.key) ?: return@forEach
                changed += "${action.label}=${label(button)}"
                action.targets.forEach { t ->
                    val player = layout.firstOrNull { it.first == "Player ${t.player}" }?.second ?: return@forEach
                    player[t.function] = button
                    player["${t.function} 2"] = NONE
                    player["${t.function} 3"] = NONE
                }
            }
            file.writeText(buildString {
                layout.forEach { (name, keys) ->
                    append(name).append(":\n")
                    keys.forEach { (k, v) -> append("  ").append(k).append(": ").append(v).append('\n') }
                }
            })
            ArcadePack.log(configDir, "Arcade Controls: ${g.id} uses the player's buttons (${changed.joinToString()})")
        }.onFailure { ArcadePack.log(configDir, "Arcade Controls: writing usio_${g.id}.yml FAILED: ${it.message}") }
    }
}
