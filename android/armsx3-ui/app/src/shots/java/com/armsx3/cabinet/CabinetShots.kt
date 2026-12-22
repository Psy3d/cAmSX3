package com.armsx3.cabinet

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.armsx2.DiscIcons
import com.armsx2.GameInfo
import com.armsx2.GamePlatform
import com.armsx2.runtime.MainActivityRuntime
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Not a test of behaviour: draws the cabinet to PNG (see the camsx3.shots block in build.gradle.kts). */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w813dp-h457dp-land-378dpi")
class CabinetShots {
    private val out = File(System.getProperty("camsx3.shots")!!)
    private lateinit var games: List<GameInfo>

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        MainActivityRuntime.prefs = context.getSharedPreferences("ARMSX2", Context.MODE_PRIVATE)
        Class.forName("com.armsx2.Pasx2Application").declaredFields.first { it.name == "appContext" }
            .apply { isAccessible = true }.set(null, context)
        Coil.setImageLoader(ImageLoader.Builder(context).dispatcher(Dispatchers.Main.immediate).build())
        val art = File(System.getProperty("camsx3.art").orEmpty())
        games = com.armsx3.ArcadeGames.names.map { (id, name) ->
            File(art, "$id/ICON0.PNG").takeIf { it.isFile }?.copyTo(DiscIcons.fileFor(id), overwrite = true)
            GameInfo(Uri.parse("file:///games/$id"), name, id, platform = GamePlatform.PS3)
        }.sortedBy { it.title }
    }

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage(File(out, "$name.png").path) { Box(Modifier.fillMaxSize()) { content() } }

    @Composable
    private fun Home(id: String) = CabinetScreen(
        section = CabinetSection.Arcade,
        sections = CabinetSection.entries,
        games = games,
        index = games.indexOfFirst { it.serial == id },
        scanning = false,
        initialized = true,
        onOpenGameSettings = {},
    )

    @Test fun deadstorm() = shot("home-deadstorm") { Home("DPSE00000") }

    @Test fun tekken() = shot("home-tekken") { Home("TTT2U0000") }

    @Test fun gundam() = shot("home-gundam") { Home("EXVSFB000") }

    @Test
    fun remapped() {
        com.armsx3.ArcadeControls.set("RZST00000", "pedal", "Cross")
        com.armsx3.AutoFire.set("RZST00000", true)
        shot("home-razing-remapped") { Home("RZST00000") }
    }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun compact() = shot("home-4x3-deadstorm") { Home("DPSE00000") }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun compactGundam() = shot("home-4x3-gundam") { Home("EXVSFB000") }

    @Test
    fun menu() {
        com.armsx2.ui.common.PadInput.active.value = true
        // As the pad would leave it; the rows register only once they are composed.
        val nav = com.armsx2.ui.settings.SettingsControllerNav
        @Suppress("UNCHECKED_CAST")
        (nav.javaClass.getDeclaredField("selectedId").apply { isAccessible = true }.get(nav)
            as androidx.compose.runtime.MutableState<String?>).value = "drawer.action.appSettings"
        shot("menu") {
            Home("DPSE00000")
            com.armsx2.ui.theme.Armsx2Theme {
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.54f)))
                com.armsx2.navigation.MenuPanel(com.armsx2.navigation.AppRoute.Home, {}, {}, {})
            }
        }
    }
}