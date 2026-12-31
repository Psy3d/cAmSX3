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

/** The pad on the arcade hall. Run on its own: its state writes stop later pictures in the same run from redrawing. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w813dp-h457dp-land-378dpi")
class HallPad {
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
            GameInfo(Uri.fromFile(File(art, id)), name, id, platform = GamePlatform.PS3)
        }.sortedBy { it.title }
        kotlinx.coroutines.runBlocking { com.armsx3.Romset.read(games) }
        com.armsx3.PlayerName.refresh(context, games)
    }

    @Test
    fun pad() {
        CabinetState.arcade = games
        CabinetState.section.value = CabinetSection.Arcade
        CabinetState.arcadeIndex.intValue = 3
        HomeLook.setHall(true)
        CabinetState.move(0, 1); CabinetState.move(1, 0)
        org.junit.Assert.assertEquals(5, CabinetState.arcadeIndex.intValue)
        CabinetState.move(0, -1)
        org.junit.Assert.assertEquals(4, CabinetState.arcadeIndex.intValue)
        val before = HomeLook.clean
        var scans = 0
        CabinetState.refresh = { scans++ }
        CabinetState.stickClick()
        org.junit.Assert.assertEquals(!before, HomeLook.clean)
        CabinetState.stickClick()
        org.junit.Assert.assertEquals(before, HomeLook.clean)
        org.junit.Assert.assertEquals(0, scans)
        // Y: to the LED wall, where Up/Down change the section and the stick click rescans
        CabinetState.yButton()
        org.junit.Assert.assertFalse(HomeLook.hall)
        org.junit.Assert.assertEquals(before, HomeLook.clean)
        CabinetState.move(0, 1)
        org.junit.Assert.assertEquals(4, CabinetState.arcadeIndex.intValue)
        CabinetState.stickClick()
        org.junit.Assert.assertEquals(1, scans)
        org.junit.Assert.assertEquals(before, HomeLook.clean)
        // and back, on the same game
        CabinetState.yButton()
        org.junit.Assert.assertTrue(HomeLook.hall)
        org.junit.Assert.assertEquals(4, CabinetState.arcadeIndex.intValue)
        // No games anywhere: Y still rescans
        CabinetState.emptyAction = {}
        CabinetState.yButton()
        CabinetState.emptyAction = null
        org.junit.Assert.assertEquals(2, scans)
        org.junit.Assert.assertTrue(HomeLook.hall)
    }
}