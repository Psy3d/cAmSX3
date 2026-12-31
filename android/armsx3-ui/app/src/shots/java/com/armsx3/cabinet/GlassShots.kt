package com.armsx3.cabinet

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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

/** Not a test of behaviour: draws the glass LED wall to PNG (see the camsx3.shots block in build.gradle.kts). Two classes, so they run side by side. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class GlassShots {
    private val out = File(System.getProperty("camsx3.shots")!!)
    protected lateinit var games: List<GameInfo>

    @Before
    fun setUp() {
        glassStill = true
        val context = ApplicationProvider.getApplicationContext<Context>()
        MainActivityRuntime.prefs = context.getSharedPreferences("ARMSX2", Context.MODE_PRIVATE)
        Class.forName("com.armsx2.Pasx2Application").declaredFields.first { it.name == "appContext" }
            .apply { isAccessible = true }.set(null, context)
        Coil.setImageLoader(ImageLoader.Builder(context).dispatcher(Dispatchers.Main.immediate).build())
        val art = File(System.getProperty("camsx3.art").orEmpty())
        games = com.armsx3.ArcadeGames.names.map { (id, name) ->
            File(art, "$id/ICON0.PNG").takeIf { it.isFile }?.copyTo(DiscIcons.fileFor(id), overwrite = true)
            GameInfo(Uri.fromFile(File(art, id)), name, id, platform = GamePlatform.PS3)
        }.sortedBy { it.title }
        kotlinx.coroutines.runBlocking { com.armsx3.Romset.read(games) }
        com.armsx3.PlayerName.refresh(context, games)
    }

    protected fun shot(name: String, id: String, section: CabinetSection = CabinetSection.Arcade, list: List<GameInfo> = games) =
        captureRoboImage(File(out, "$name.png").path) {
            Box(Modifier.fillMaxSize()) {
                CabinetScreen(section, CabinetSection.entries, list, list.indexOfFirst { it.serial == id }, false, true) {}
            }
        }

}

@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w813dp-h457dp-land-240dpi")
class GlassShotsWide : GlassShots() {
    @Test fun arcade() = shot("glass-1-arcade", "T6BR00000")

    @Test fun recent() = shot("glass-2-recent", "EXVSFB000", CabinetSection.Recent, games.take(7))

    /** 40 games, none with an icon: more than the shader takes, and the plates with their names. */
    @Test fun library() = shot("glass-3-library", "BLES00020", CabinetSection.Ps3, List(40) { GameInfo(Uri.fromFile(File("g$it")), "PS3 game number $it", "BLES%05d".format(it), platform = GamePlatform.PS3) })
}

@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w640dp-h480dp-land-240dpi")
class GlassShotsCompact : GlassShots() {
    @Test
    fun arcadeCompact() = shot("glass43-1-arcade", "SZAKB0000")

    @Test
    fun cardCompact() = shot("glass43-2-card", "EXVSFB000")

    @Test
    fun ps3Compact() = shot("glass43-3-ps3", "TTT2U0000", CabinetSection.Ps3)
}
