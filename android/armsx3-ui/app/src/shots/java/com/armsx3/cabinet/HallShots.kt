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

/** Not a test of behaviour: draws the arcade hall to PNG (see the camsx3.shots block in build.gradle.kts). */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w813dp-h457dp-land-378dpi")
class HallShots {
    private val out = File(System.getProperty("camsx3.shots")!!)
    private lateinit var games: List<GameInfo>

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        MainActivityRuntime.prefs = context.getSharedPreferences("ARMSX2", Context.MODE_PRIVATE)
        Class.forName("com.armsx2.Pasx2Application").declaredFields.first { it.name == "appContext" }
            .apply { isAccessible = true }.set(null, context)
        Coil.setImageLoader(ImageLoader.Builder(context).dispatcher(Dispatchers.Main.immediate).build())
        hallWork = Dispatchers.Main.immediate
        val art = File(System.getProperty("camsx3.art").orEmpty())
        games = com.armsx3.ArcadeGames.names.map { (id, name) ->
            File(art, "$id/ICON0.PNG").takeIf { it.isFile }?.copyTo(DiscIcons.fileFor(id), overwrite = true)
            GameInfo(Uri.fromFile(File(art, id)), name, id, platform = GamePlatform.PS3)
        }.sortedBy { it.title }
        kotlinx.coroutines.runBlocking { com.armsx3.Romset.read(games) }
        com.armsx3.PlayerName.refresh(context, games)
    }

    private fun shot(name: String, clean: Boolean = false, section: CabinetSection = CabinetSection.Arcade, id: String, list: List<GameInfo> = games) =
        captureRoboImage(File(out, "$name.png").path) {
            Box(Modifier.fillMaxSize()) {
                CabinetScreen(section, CabinetSection.entries, list, list.indexOfFirst { it.serial == id }, false, true, hall = true, clean = clean) {}
            }
        }

    @Test fun all() = games.forEach { shot("hall-${it.serial}", id = it.serial!!) }

    /** Another set of pictures: CAMSX3_HALL = its folder. Draws the games it has. */
    @Test
    fun otherSet() {
        val dir = System.getenv("CAMSX3_HALL")?.let(::File)
        org.junit.Assume.assumeTrue(dir?.isDirectory == true)
        hallArt = Uri.fromFile(dir).toString()
        try {
            games.filter { File(dir, "${it.serial}.webp").isFile }.forEach { shot("other-${it.serial}", id = it.serial!!) }
        } finally {
            hallArt = "file:///android_asset/hall"
        }
    }

    /** The LED wall's hint bar, on the game with the most hints. */
    @Test fun wall() = wallShot("wall")

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun wallCompact() = wallShot("wall43")

    private fun wallShot(name: String) = captureRoboImage(File(out, "$name.png").path) {
        Box(Modifier.fillMaxSize()) {
            CabinetScreen(CabinetSection.Arcade, CabinetSection.entries, games, games.indexOfFirst { it.serial == "SZAKB0000" }, false, true) {}
        }
    }

    @Test fun clean() = games.forEach { shot("hallc-${it.serial}", clean = true, id = it.serial!!) }

    /** PS3 games: the kiosk, with the selected game's icon on its TV (a cAm icon stands in here) or the idle picture. */
    private val ps3Games by lazy {
        File(System.getProperty("camsx3.art").orEmpty(), "TTT2A0000/ICON0.PNG").copyTo(DiscIcons.fileFor("BLES00001"), overwrite = true)
        listOf("BLES00001" to "Some PS3 game", "BLES00002" to "A PS3 game without an icon").map { (id, name) -> GameInfo(Uri.fromFile(File(id)), name, id, platform = GamePlatform.PS3) }
    }

    @Test fun ps3() = shot("hall-ps3", section = CabinetSection.Ps3, id = "BLES00001", list = ps3Games)

    @Test fun ps3NoIcon() = shot("hall-ps3-noicon", section = CabinetSection.Ps3, id = "BLES00002", list = ps3Games)

    @Test fun ps3Clean() = shot("hallc-ps3", clean = true, section = CabinetSection.Ps3, id = "BLES00001", list = ps3Games)

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun ps3Compact() = shot("hall43-ps3", section = CabinetSection.Ps3, id = "BLES00001", list = ps3Games)
    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun compact() = games.forEach { shot("hall43-${it.serial}", id = it.serial!!) }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun compactClean() = games.forEach { shot("hallc43-${it.serial}", clean = true, id = it.serial!!) }
}
