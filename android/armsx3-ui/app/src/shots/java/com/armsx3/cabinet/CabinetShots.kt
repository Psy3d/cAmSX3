package com.armsx3.cabinet

import android.content.Context
import android.net.Uri
import androidx.activity.compose.setContent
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
            GameInfo(Uri.fromFile(File(art, id)), name, id, platform = GamePlatform.PS3)
        }.sortedBy { it.title }
        kotlinx.coroutines.runBlocking { com.armsx3.Romset.read(games) }
        com.armsx3.PlayerName.refresh(context, games)
    }

    /** The card name on the home screen: PLAYER until one is set, then the saved one, in both games. */
    @Test
    fun cardNames() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        org.junit.Assume.assumeTrue(com.armsx3.PlayerName.labels.isNotEmpty())
        for ((id, name) in listOf("DBZBR0000" to "GOKU", "EXVSFB000" to "AMURO RAY")) {
            val g = games.first { it.serial == id }
            val label = { com.armsx3.PlayerName.labels[g.uri.toString()] }
            org.junit.Assert.assertEquals("PLAYER", label())
            com.armsx3.PlayerName.write(context, g, name).getOrThrow()
            org.junit.Assert.assertEquals(name, label())
            com.armsx3.PlayerName.refresh(context, games)
            org.junit.Assert.assertEquals(name, label())
            shot("home-card-$id") { Home(id) }
        }
    }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun cardNameCompact() = shot("home-4x3-card") { Home("EXVSFB000") }

    /** Every game of both sets is told apart (CAMSX3_ART3 = the 3.0 set's game folder). */
    @Test
    fun romsets() {
        val art3 = System.getenv("CAMSX3_ART3")?.let(::File)
        org.junit.Assume.assumeTrue(art3?.isDirectory == true)
        val two = File(System.getProperty("camsx3.art").orEmpty())
        for (id in com.armsx3.ArcadeGames.names.keys) {
            org.junit.Assert.assertEquals(id, com.armsx3.Romset.V2, com.armsx3.Romset.of(id, File(two, id)))
            org.junit.Assert.assertEquals(id, com.armsx3.Romset.V3, com.armsx3.Romset.of(id, File(art3, id)))
        }
        games = games.map { it.copy(uri = Uri.fromFile(File(art3, it.serial!!))) }
        kotlinx.coroutines.runBlocking { com.armsx3.Romset.read(games) }
        shot("home-romset3") { Home("T6BR00000") }
    }

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage(File(out, "$name.png").path) { Box(Modifier.fillMaxSize()) { content() } }

    @Composable
    private fun Home(id: String, section: CabinetSection = CabinetSection.Arcade) = CabinetScreen(
        section = section,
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

    /** Each section leans its own way. The arcade set stands in for PS3 games. */
    @Test fun leanRecent() = shot("lean-1-recent") { Home("T6BR00000", CabinetSection.Recent) }

    @Test fun leanArcade() = shot("lean-2-arcade") { Home("T6BR00000", CabinetSection.Arcade) }

    @Test fun leanPs3() = shot("lean-3-ps3") { Home("T6BR00000", CabinetSection.Ps3) }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun leanPs3Compact() = shot("lean-4x3-ps3") { Home("TTT2U0000", CabinetSection.Ps3) }

    /** Real touches on the running home screen: finger left = next games, right = back, a tap still selects. */
    @Test
    fun swipe() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app.packageManager)
            .addActivityIfNotPresent(android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java))
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        fun settle(ms: Long) = looper.idleFor(java.time.Duration.ofMillis(ms))
        CabinetState.arcade = games
        CabinetState.section.value = CabinetSection.Arcade
        CabinetState.arcadeIndex.intValue = 3
        val activity = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        activity.setContent {
            CabinetScreen(CabinetSection.Arcade, CabinetSection.entries, games, CabinetState.arcadeIndex.intValue, false, true) {}
        }
        settle(1500)
        val view = activity.window.decorView
        val dp = activity.resources.displayMetrics.density
        var down = 0L
        fun touch(action: Int, x: Float, y: Float) {
            val e = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, x, y, 0)
            view.dispatchTouchEvent(e)
            e.recycle()
        }
        // Slow, with a rest at the end, so no flick is added.
        fun drag(x: Float, y: Float, by: Float) {
            down = android.os.SystemClock.uptimeMillis()
            touch(android.view.MotionEvent.ACTION_DOWN, x, y)
            for (i in 1..20) { settle(16); touch(android.view.MotionEvent.ACTION_MOVE, x + by * i / 20, y) }
            repeat(12) { settle(16); touch(android.view.MotionEvent.ACTION_MOVE, x + by, y) }
            touch(android.view.MotionEvent.ACTION_UP, x + by, y)
            settle(1000)
        }
        val rack = view.height * 0.77f
        val at = { CabinetState.arcadeIndex.intValue }
        val moves = StringBuilder("start ${at()}")
        drag(500 * dp, rack, -180 * dp); val left = at(); moves.append(", rack left $left")
        drag(200 * dp, rack, 180 * dp); val back = at(); moves.append(", rack right $back")
        drag(500 * dp, view.height * 0.4f, -180 * dp); val title = at(); moves.append(", title left $title")
        drag(100 * dp, rack, 650 * dp); val first = at(); moves.append(", far right $first")
        down = android.os.SystemClock.uptimeMillis()
        touch(android.view.MotionEvent.ACTION_DOWN, 760 * dp, rack); settle(40)
        touch(android.view.MotionEvent.ACTION_UP, 760 * dp, rack); settle(1000)
        moves.append(", tap on the last ${at()}")
        println(moves)
        org.junit.Assert.assertTrue("$moves", left in 6..7)
        org.junit.Assert.assertTrue("$moves", back in 2..4)
        org.junit.Assert.assertTrue("$moves", title > back)
        org.junit.Assert.assertEquals("$moves", 0, first)
        org.junit.Assert.assertEquals("$moves", games.size - 1, at())
    }

    /** The name the game's own files give it. */
    @Test
    fun gundamJapanese() {
        games = games.map { if (it.serial == "EXVSFB000") it.copy(title = "\u6A5F\u52D5\u6226\u58EB\u30AC\u30F3\u30C0\u30E0 EXTREME VS. FULL BOOST") else it }
        shot("home-gundam-jp") { Home("EXVSFB000") }
    }

    /** A fresh install: Auto Fire is off in every gun game until the player turns it on (Az). */
    @Test
    fun autoFireStartsOff() {
        for (id in listOf("DE4D00000", "DPSE00000", "SZAKB0000", "RZST00000")) {
            org.junit.Assert.assertTrue(id, com.armsx3.AutoFire.supports(id))
            org.junit.Assert.assertFalse(id, com.armsx3.AutoFire.enabled(id))
        }
    }

    @Test
    fun remapped() {
        com.armsx3.ArcadeControls.set("RZST00000", "pedal", "Cross")
        com.armsx3.AutoFire.set("RZST00000", true)
        shot("home-razing-remapped") { Home("RZST00000") }
    }

    @Composable
    private fun About() = com.armsx2.ui.theme.Armsx2Theme { com.armsx2.ui.about.AboutScreen({}, {}) }

    /** About fits one screen: the Odin 3's size, and the default one, which is a little shorter. */
    @Test
    @Config(qualifiers = "w832dp-h468dp-land-369dpi")
    fun about() = shot("about") { About() }

    @Test fun aboutShorter() = shot("about-813x457") { About() }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun aboutCompact() = shot("about-4x3") { About() }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun compact() = shot("home-4x3-deadstorm") { Home("DPSE00000") }

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun compactGundam() = shot("home-4x3-gundam") { Home("EXVSFB000") }

    /** The boot splash: the wall lighting up, the wordmark arriving, the finished picture. */
    private fun splash(name: String, front: Float, mark: Float, bar: Float, sweep: Float, santa: Boolean) = shot(name) {
        SplashPicture({ 1f }, { front }, { mark }, { bar }, { sweep }, { if (mark == 1f) 1f else 0f }, santa)
    }

    @Test fun splash1() = splash("splash-1", 0.45f, 0.25f, 0f, -0.5f, false)

    @Test fun splash2() = splash("splash-2", 1.2f, 1f, 0.6f, -0.5f, false)

    @Test fun splash3() = splash("splash-3", 1.2f, 1f, 1f, 0.6f, false)

    @Test fun splashSanta() = splash("splash-santa", 1.2f, 1f, 1f, 0.35f, true)

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun splashCompact() = splash("splash-4x3", 1.2f, 1f, 1f, 0.35f, true)

    /** The screensaver: the wordmark, a game, the sweep between two games, and no games at all. */
    private fun saver(name: String, from: String?, to: String?, front: Float, t: Float) = shot(name) {
        val context = androidx.compose.ui.platform.LocalContext.current
        fun panel(id: String?) = Panel(
            when (id) {
                null -> android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888)
                "mark" -> wordmark(context)
                else -> android.graphics.BitmapFactory.decodeFile(DiscIcons.fileFor(id).path)
            },
        )
        SaverPicture(panel(from), panel(to), { front }, { t })
    }

    @Test fun saverMark() = saver("saver-1-mark", null, "mark", 1.2f, 4f)

    @Test fun saverGame() = saver("saver-2-t6br", null, "T6BR00000", 1.2f, 20f)

    @Test fun saverSweep() = saver("saver-3-sweep", "T6BR00000", "DPSE00000", 0.52f, 31f)

    @Test fun saverGundam() = saver("saver-4-gundam", null, "EXVSFB000", 1.2f, 66f)

    @Test fun saverWaves() = shot("saver-6-waves") { WavesPicture { 20f } }

    @Test fun saverEmpty() = saver("saver-5-nogames", null, null, 1.2f, 12f)

    @Test
    @Config(qualifiers = "w640dp-h480dp-land-320dpi")
    fun saverCompact() = saver("saver-4x3", null, "TTT2U0000", 1.2f, 40f)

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