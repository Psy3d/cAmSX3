package com.armsx3.cabinet

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.armsx2.DiscIcons
import com.armsx2.GameInfo
import com.armsx2.GamePlatform
import com.armsx2.navigation.SettingsCategory
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.ui.common.PadInput
import com.armsx2.ui.emulation.EmulationMenuInputController
import com.armsx2.ui.emulation.EmulationMenuTab
import com.armsx2.ui.settings.SettingsControllerNav
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The screens behind the home, drawn to PNG. Not a test of behaviour; see CabinetShots. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w813dp-h457dp-land-378dpi")
abstract class ShotBase {
    private val out = File(System.getProperty("camsx3.shots")!!)
    private lateinit var game: GameInfo

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        MainActivityRuntime.prefs = context.getSharedPreferences("ARMSX2", Context.MODE_PRIVATE)
        Class.forName("com.armsx2.Pasx2Application").declaredFields.first { it.name == "appContext" }
            .apply { isAccessible = true }.set(null, context)
        Coil.setImageLoader(ImageLoader.Builder(context).dispatcher(Dispatchers.Main.immediate).build())
        val id = "TTT2U0000"
        val art = File(System.getProperty("camsx3.art").orEmpty(), "$id/ICON0.PNG")
        if (art.isFile) art.copyTo(DiscIcons.fileFor(id), overwrite = true)
        game = GameInfo(Uri.parse("file:///games/$id"), com.armsx3.ArcadeGames.names.getValue(id), id, platform = GamePlatform.PS3)
        PadInput.active.value = true
        SettingsControllerNav.activeLayer.value = null
        SettingsControllerNav.clearSelection()
    }

    /**
     * [script] plays the pad once the screen has settled. Runs a fixed stretch of the clock: waiting for
     * idle never ends on a screen with a spinner.
     */
    internal fun shot(name: String, script: suspend () -> Unit = {}, millis: Long = 3000, touch: ((android.view.View) -> Unit)? = null, content: @Composable () -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).addActivityIfNotPresent(android.content.ComponentName(context, ComponentActivity::class.java))
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        org.robolectric.RuntimeEnvironment.setQualifiers(when { name.endsWith("4x3") -> "w640dp-h480dp-land-320dpi"; name.startsWith("tallest") -> "w813dp-h4000dp-port-160dpi"; name.startsWith("tall") -> "w813dp-h1400dp-port-240dpi"; else -> "w813dp-h457dp-land-378dpi" })
        PadInput.active.value = true
        SettingsControllerNav.activeLayer.value = null
        SettingsControllerNav.clearSelection()
        com.armsx2.ui.settingshub.SettingsViewModel::class.java.getDeclaredField("lastCategory").apply { isAccessible = true }.set(null, null)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            com.armsx2.ui.theme.Armsx2Theme {
                Box(Modifier.fillMaxSize().background(Color(0xFF0A0A0B))) {
                    content()
                    LaunchedEffect(Unit) { delay(900); script() }
                }
            }
        }
        val frames = (millis / 16).toInt()
        repeat(frames) { frame ->
            if (frame == frames / 2) touch?.invoke(activity.window.decorView)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            // Real time for what loads off the main thread.
            Thread.sleep(3)
        }
        activity.window.decorView.captureRoboImage(File(out, "$name.png").path)
        cutText(name, activity.window.decorView)
        controller.pause().stop().destroy()
        // The old screen lets go of the pad before the next one takes it.
        repeat(4) { shadowOf(android.os.Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) }
    }

    /** Every text that does not show in full goes to cut.txt, one line each. */
    private fun cutText(name: String, view: android.view.View) {
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) cutText(name, view.getChildAt(i))
        val root = view as? androidx.compose.ui.node.RootForTest ?: return
        for (node in root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)) {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val t = layouts.firstOrNull() ?: continue
            val right = node.positionInRoot.x + t.size.width
            val why = when {
                (0 until t.lineCount).any { t.isLineEllipsized(it) } ||
                    t.getLineEnd(t.lineCount - 1) < t.layoutInput.text.length -> "cut"
                (0 until t.lineCount).any { t.getLineRight(it) - t.getLineLeft(it) > t.size.width + 2 } -> "wider than its box"
                right > view.width + 1 || node.positionInRoot.x < -1 -> "off-screen"
                else -> continue
            }
            File(out, "cut.txt").appendText("$name | $why | ${t.layoutInput.text.text.take(90)}\n")
        }
    }

    internal val enter: suspend () -> Unit = { SettingsControllerNav.confirm() }
    protected val enterDown: suspend () -> Unit = {
        SettingsControllerNav.confirm(); delay(300)
        repeat(3) { SettingsControllerNav.moveSpatial(0, 1); delay(120) }
    }
    protected fun pickedGame() = game
}

class SettingsShots : ShotBase() {
    private fun settings(name: String, category: SettingsCategory, perGame: Boolean = false, script: suspend () -> Unit = {}) =
        shot(name, script) { com.armsx2.ui.settingshub.SettingsScreen(category, if (perGame) pickedGame() else null, {}) }

    private fun setGeneral() = settings("set-general", SettingsCategory.General)
    private fun setPerformance() = settings("set-performance", SettingsCategory.Performance, script = enterDown)
    private fun setGraphics() = settings("set-graphics", SettingsCategory.Graphics, script = enter)
    private fun setAudio() = settings("set-audio", SettingsCategory.Audio, script = enterDown)
    private fun setArcadeControls() = settings("set-arcadecontrols", SettingsCategory.ArcadeControls, script = enter)
    private fun setControls() = settings("set-controls", SettingsCategory.Controls)
    private fun gameArcade() = settings("game-arcade", SettingsCategory.Arcade, true, enterDown)

    private fun setGraphics43() = settings("set-graphics-4x3", SettingsCategory.Graphics, script = enter)


    @Test fun draw() { setGeneral(); setPerformance(); setGraphics(); setAudio(); setArcadeControls(); setControls(); gameArcade(); setGraphics43() }
}

class PauseShots : ShotBase() {
    private fun pause(name: String, tab: EmulationMenuTab, ps3: Boolean = false, script: suspend () -> Unit = {}) {
        MainActivityRuntime.currentGame.value =
            if (ps3) GameInfo(Uri.parse("file:///games/x"), "MotorStorm\u2122", "BCUS98137", platform = GamePlatform.PS3) else pickedGame()
        shot(name, script) {
            Box(Modifier.fillMaxSize().background(Color(0xFF3B5870)))
            EmulationMenuInputController.open(tab)
            com.armsx2.ui.emulation.EmulationMenuScreen()
        }
    }

    private fun pauseSession() = pause("pause-session", EmulationMenuTab.Session) { EmulationMenuInputController.move(1, 0) }
    private fun pauseSessionRack() = pause("pause-session-rack", EmulationMenuTab.Session)
    private fun pauseGraphics() = pause("pause-graphics", EmulationMenuTab.Graphics) { EmulationMenuInputController.move(1, 0) }
    private fun pauseControls() = pause("pause-controls", EmulationMenuTab.Controls)
    private fun pauseOptions() = pause("pause-options", EmulationMenuTab.Options) { EmulationMenuInputController.move(1, 0) }

    private fun pauseSession43() = pause("pause-session-4x3", EmulationMenuTab.Session) { EmulationMenuInputController.move(1, 0) }


    @Test fun draw() { pauseSession(); pauseSessionRack(); pauseGraphics(); pauseControls(); pauseOptions(); pauseSession43() }

    @Test fun ps3() = EmulationMenuTab.visible.forEach { tab ->
        pause("pause-ps3-${tab.name.lowercase()}", tab, true) { EmulationMenuInputController.move(1, 0); delay(150); EmulationMenuInputController.move(1, 0) }
    }
}

class ScreenShots : ShotBase() {
    private fun controllers() = shot("scr-controllers") { com.armsx2.ui.controls.ControllerManagerScreen({}) }
    private fun firmware() = shot("scr-firmware") { com.armsx2.ui.bios.BiosManagerScreen({}) }
    private fun about() = shot("scr-about") { com.armsx2.ui.about.AboutScreen({}, {}) }
    private fun packages() = shot("scr-packages") { com.armsx2.ui.packages.PackageInstallerScreen({}) }
    private fun language() = shot("scr-language") { com.armsx2.ui.language.LanguageScreen({}) }
    private fun onboarding() = shot("scr-onboarding") { com.armsx2.ui.onboarding.OnboardingScreen() }
    private fun licenses() = shot("scr-licenses") { com.armsx2.ui.about.LicensesScreen({}) }

    @Test fun draw() { controllers(); firmware(); about(); packages(); language(); onboarding(); licenses() }
}

/** Whole pages, longer than any screen, to see what is under the fold. */
class TallShotsA : ShotBase() {
    @Test fun draw() = tall(SettingsCategory.General, SettingsCategory.Performance, SettingsCategory.Graphics, SettingsCategory.Audio)
}

class TallShotsB : ShotBase() {
    @Test fun draw() = tall(SettingsCategory.Controls, SettingsCategory.Hotkeys, SettingsCategory.Skins, SettingsCategory.Network, SettingsCategory.OnScreen, SettingsCategory.Advanced, SettingsCategory.Patches)
}

private fun ShotBase.tall(vararg categories: SettingsCategory) = categories.forEach { c ->
    shot("tall-${c.name.lowercase()}", enter) { com.armsx2.ui.settingshub.SettingsScreen(c, null, {}) }
}

/** The on-screen controller over a game's own picture: at rest, and with thumbs on it. */
class PadShots : ShotBase() {
    // Remote play's copy of the pad: the same widgets, with a sink in place of the core.
    private fun pad(name: String, touches: List<Pair<Float, Float>> = emptyList()) = shot(name, touch = { root ->
        if (touches.isNotEmpty()) {
            val at = android.os.SystemClock.uptimeMillis()
            touches.indices.forEach { last ->
                val props = Array(last + 1) { i -> android.view.MotionEvent.PointerProperties().apply { id = i; toolType = android.view.MotionEvent.TOOL_TYPE_FINGER } }
                val coords = Array(last + 1) { i -> android.view.MotionEvent.PointerCoords().apply { x = touches[i].first * root.width; y = touches[i].second * root.height; pressure = 1f; size = 1f } }
                val action = if (last == 0) android.view.MotionEvent.ACTION_DOWN
                else android.view.MotionEvent.ACTION_POINTER_DOWN or (last shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                root.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at, action, last + 1, props, coords, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0))
            }
        }
    }) {
        val art = File(System.getProperty("camsx3.art").orEmpty(), "T6BR00000/ICON0.PNG")
        val picture = androidx.compose.runtime.remember { android.graphics.BitmapFactory.decodeFile(art.path) }
        if (picture != null) androidx.compose.foundation.Image(
            androidx.compose.ui.graphics.painter.BitmapPainter(picture.asImageBitmap()), null,
            Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        com.armsx2.ui.touch.RemotePlayTouchControls()
    }

    @Test fun draw() {
        com.armsx2.ui.touch.setRemotePlayPadSink { _, _, _ -> }
        pad("pad-rest")
        // The cAmSX3 buttons leave the sticks out until they are turned on; other skins do not.
        with(com.armsx2.ui.touch.TouchControls) {
            val own = com.armsx2.ControllerSkinStore.DEFAULT_SKIN_ID
            org.junit.Assert.assertTrue(sticksHidden(own))
            org.junit.Assert.assertFalse(sticksHidden("builtin:armsx1"))
            org.junit.Assert.assertFalse(sticksHidden(null))
            val left = withDirections(withoutSticks(activeLayout.value, true), DIRECTIONS_STICK).buttons.filter { it.enabled }.map { it.id }
            org.junit.Assert.assertTrue(com.armsx2.ui.touch.TouchButtonId.L_STICK in left)
            org.junit.Assert.assertFalse(com.armsx2.ui.touch.TouchButtonId.R_STICK in left)
            setSticks(true)
            org.junit.Assert.assertFalse(sticksHidden(own))
            pad("pad-sticks-on")
            setSticks(false)
            org.junit.Assert.assertTrue(sticksHidden(own))
        }
        com.armsx2.ui.touch.TouchControls.touchHaptics.value = false // the core's
        val layout = com.armsx2.ui.touch.TouchControls.activeLayout.value.buttons
        fun at(id: com.armsx2.ui.touch.TouchButtonId) = layout.first { it.id == id }.let { it.xFrac to it.yFrac }
        val dpad = at(com.armsx2.ui.touch.TouchButtonId.DPAD)
        pad("pad-held", listOf(at(com.armsx2.ui.touch.TouchButtonId.CROSS), dpad.first + 0.05f to dpad.second, at(com.armsx2.ui.touch.TouchButtonId.R1)))
        com.armsx2.LibraryMusic.enabled.value = true
        shot("tallest-app", enter) { com.armsx2.ui.settingshub.SettingsScreen(SettingsCategory.General, null, {}) }
        com.armsx2.LibraryMusic.enabled.value = false
        shot("scr-skins", enter) { com.armsx2.ui.settingshub.SettingsScreen(SettingsCategory.Skins, null, {}) }
    }
}

class PopupShots : ShotBase() {
    @Test fun draw() {
        shot("pop-confirm") {
            com.armsx2.ui.settingshub.SettingsScreen(SettingsCategory.Audio, null, {})
            com.armsx2.ui.common.ConfirmOverlay("Reset", "Audio \u00B7 Global", {}, {}, "Reset", destructive = true)
        }
        shot("pop-search", { com.armsx2.ui.settingshub.SettingsSearch.visible.value = true; delay(200); com.armsx2.ui.settingshub.SettingsSearch.setQuery("res") }) {
            com.armsx2.ui.settingshub.SettingsScreen(SettingsCategory.Audio, null, {})
        }
        com.armsx2.ui.settingshub.SettingsSearch.close()
        shot("scr-core") { com.armsx2.ui.settings.CoreSettingsScreen({}, com.armsx2.config.SettingsScope.Global, null) }
        shot("scr-saves") { com.armsx2.ui.saves.SaveManagerScreen({}) }
        shot("scr-trophies") { com.armsx2.ui.trophies.TrophiesScreen({}) }
    }
}
