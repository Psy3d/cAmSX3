package com.armsx3.cabinet

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.armsx2.GameInfo
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.ui.common.GameCoverArt
import com.armsx2.ui.home.HomeInputController
import com.armsx2.ui.home.HomeViewModel

/**
 * cAmSX3 home: the "cabinet". The cAm arcade games get their own section, and any other PS3
 * game lives in a second section that only appears once one is found, so the two never mix.
 *
 * Library scanning, launching and per-game settings are ARMSX3's own (HomeViewModel); this file
 * is presentation and pad navigation only.
 */

/** cAmSX3 red, from the icon. */
val CamRed = Color(0xFFED1C24) // Namco red
private val Ink = Color(0xFF0A0A0B)

/** Top to bottom; Up/Down walk this order. Recent and PS3 only show when they have games. */
enum class CabinetSection(val label: String) {
    Recent("Recently Played"), Arcade("Namco System 3xx"), Ps3("PlayStation 3"),
}

/** How many games Recently Played keeps on the cabinet. */
private const val RECENT_LIMIT = 10

/** PlayStation blue, lifted for a near-black background: the system label of PS3 games. */
val Ps3Blue = Color(0xFF3D9BFF)

/** The Namco cAm set: title ID -> (control type, key controls). */
/** Russo One (SIL OFL, docs/licenses/RussoOne-OFL.txt): the cabinet's display face. One weight only. */
val CamDisplay = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.armsx2.R.font.russo_one))

object CamGames {
    data class Info(val kind: String, val controls: String)

    private const val FIGHT = "D-pad move · X Y A B = 1 2 3 4 · RB = 5"
    private const val GUN = "Left stick aim · LT fire · LB start · 2P on right stick / RT"

    val all: Map<String, Info> = mapOf(
        "T6AR00000" to Info("Arcade Fighter", FIGHT),
        "T6BR00000" to Info("Arcade Fighter", FIGHT),
        "TTT2A0000" to Info("Arcade Fighter", FIGHT),
        "TTT2U0000" to Info("Arcade Fighter", FIGHT),
        "DBZBR0000" to Info("Arcade Fighter", "D-pad · X Y A B RB = 1–5 · LB = card"),
        "EXVSFB000" to Info("Arcade Versus", "D-pad lever · X shoot · Y melee · RB jump · A search"),
        "TAIKOGRN0" to Info("Arcade Rhythm", "X / A = Don · LB / RB = Ka"),
        "RZST00000" to Info("Arcade Gun · pedal", "Left stick aim · RT fire · LT pedal"),
        "DPSE00000" to Info("Arcade Gun · wheel", "$GUN · spin stick = wheel"),
        "DE4D00000" to Info("Arcade Gun", "$GUN · Y = 2D / 3D"),
        "SZAKB0000" to Info("Arcade Gun", GUN),
    )

    fun isCam(game: GameInfo): Boolean = info(game) != null

    /**
     * By serial, else by folder name. A scan right after games are added can list a game before
     * its PARAM.SFO serial is read, and it showed under PlayStation 3 until the next app start.
     * The cAm folders are named after their title IDs (DE4D00000 and so on), so the folder name
     * classifies them as soon as they appear.
     */
    fun info(game: GameInfo): Info? = id(game)?.let(all::get)

    /** The cAm title ID (serial, else folder name), or null for anything else. */
    fun id(game: GameInfo): String? =
        game.serial?.uppercase()?.takeIf(all::containsKey)
            ?: game.uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.uppercase()?.takeIf(all::containsKey)
}

/** Pad state for the cabinet, driven from MainActivityRuntime through HomeInputController. */
object CabinetState {
    val section = mutableStateOf(CabinetSection.Arcade)
    val recentIndex = mutableIntStateOf(0)
    val arcadeIndex = mutableIntStateOf(0)
    val ps3Index = mutableIntStateOf(0)

    internal var recent: List<GameInfo> = emptyList()
    internal var arcade: List<GameInfo> = emptyList()
    internal var ps3: List<GameInfo> = emptyList()
    /** Opens on Recently Played once per app start, when there is something in it. */
    internal var openedOnRecent = false
    internal var launch: (GameInfo) -> Unit = {}
    internal var openOptions: (GameInfo) -> Unit = {}
    internal var openMenu: () -> Unit = {}
    internal var refresh: () -> Unit = {}

    /**
     * A full rescan of the game folders. The scan result replaces the whole list, so games removed
     * from disk drop out, and with no PS3 games left the PlayStation 3 section goes away.
     */
    fun rescan(): Boolean {
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
        refresh()
        return true
    }

    fun gamesOf(s: CabinetSection): List<GameInfo> = when (s) {
        CabinetSection.Recent -> recent
        CabinetSection.Arcade -> arcade
        CabinetSection.Ps3 -> ps3
    }
    fun indexOf(s: CabinetSection) = when (s) {
        CabinetSection.Recent -> recentIndex
        CabinetSection.Arcade -> arcadeIndex
        CabinetSection.Ps3 -> ps3Index
    }
    /** The sections that have games. Arcade always shows, even empty, to carry the empty message. */
    fun available(): List<CabinetSection> =
        CabinetSection.entries.filter { it == CabinetSection.Arcade || gamesOf(it).isNotEmpty() }

    fun games(): List<GameInfo> = gamesOf(section.value)
    private fun indexState() = indexOf(section.value)
    fun selected(): GameInfo? = games().getOrNull(indexState().intValue)

    fun select(i: Int) {
        val n = games().size
        if (n == 0) return
        indexState().intValue = i.coerceIn(0, n - 1)
    }

    fun move(dx: Int, dy: Int): Boolean {
        if (dy != 0) return switchSection(dy)
        val before = indexState().intValue
        select(before + dx)
        if (indexState().intValue != before) com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.NAV)
        return true
    }

    /** Up/Down (and the shoulders) step through Recently Played, Arcade and PS3, skipping empty ones. */
    fun switchSection(dir: Int): Boolean {
        val list = available()
        val at = list.indexOf(section.value).coerceAtLeast(0)
        val target = list[(at + dir.coerceIn(-1, 1)).coerceIn(0, list.size - 1)]
        if (section.value != target) {
            section.value = target
            com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.NAV)
        }
        return true
    }

    /** Starting a game puts it first in Recently Played, so the cursor there goes back to the front. */
    fun play(g: GameInfo) {
        recentIndex.intValue = 0
        launch(g)
    }

    /** A on the "No games found" screen: add a game folder. Null while games are listed. */
    internal var emptyAction: (() -> Unit)? = null

    fun confirm(): Boolean {
        val g = selected() ?: return emptyAction?.let { com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT); it(); true } ?: false
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
        play(g)
        return true
    }

    fun options(): Boolean {
        val g = selected() ?: return false
        openOptions(g)
        return true
    }

    /** Select (Back) on a gun game: flip its "Always fire". False when the selection isn't a gun game. */
    fun toggleAutoFire(): Boolean {
        val id = selected()?.let(CamGames::id) ?: return false
        if (!com.armsx3.AutoFire.toggle(id)) return false
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
        return true
    }

    /** The card game whose name editor is open (com.armsx3.PlayerName), or null. */
    val nameEditor = mutableStateOf<GameInfo?>(null)

    /** Select (Back) on DBZ / Gundam: open the card name editor. False for other games. */
    fun editPlayerName(): Boolean {
        val g = selected() ?: return false
        if (!com.armsx3.PlayerName.supports(CamGames.id(g))) return false
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
        nameEditor.value = g
        return true
    }

    fun back(): Boolean {
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.BACK)
        openMenu()
        return true
    }
}

@Composable
fun CabinetHome(
    onOpenMenu: () -> Unit,
    onOpenGameSettings: (GameInfo) -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state = viewModel.state.value
    val directories = MainActivityRuntime.romsDirs.value
    val nativeReady = MainActivityRuntime.nativeReady.value

    LaunchedEffect(directories, nativeReady) { viewModel.load(directories, nativeReady) }
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { HwProbe.run() } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        viewModel.checkForChanges()
    }

    // 0.0.4: only games that are on disk right now. The library cache keeps a game whose folder is
    // gone (it reads a missing folder as an SD card not mounted yet), so a launch with the games
    // deleted or moved still showed them, and A booted nothing. Checked off the main thread each
    // time the list changes; null until the first answer, which reads as "still looking".
    val context = androidx.compose.ui.platform.LocalContext.current
    val onDisk = remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(state.allGames) {
        val games = state.allGames
        val present = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            games.filter { isOnDisk(context, it) }.map { it.uri.toString() }.toSet()
        }
        onDisk.value = present
        // Something listed is gone: rescan so the library itself catches up.
        if (present.size < games.size && !state.scanning) viewModel.refresh()
    }
    val present = onDisk.value
    val checking = present == null && state.allGames.isNotEmpty()

    // The cabinet ignores ARMSX3's library search/sort/filters: always every game, by title.
    val all = state.allGames
        .filterNot { it.extension.equals("pkg", ignoreCase = true) }
        .filter { present != null && it.uri.toString() in present }
    val arcade = all.filter(CamGames::isCam).sortedBy { it.displayTitle(false).lowercase() }
    val ps3 = all.filterNot(CamGames::isCam).sortedBy { it.displayTitle(false).lowercase() }
    // Most recent first, only games still in the library (the repository already drops the rest).
    val recent = state.recentGames
        .filterNot { it.extension.equals("pkg", ignoreCase = true) }
        .filter { present != null && it.uri.toString() in present }
        .take(RECENT_LIMIT)

    CabinetState.recent = recent
    CabinetState.arcade = arcade
    CabinetState.ps3 = ps3
    CabinetState.launch = viewModel::launch
    CabinetState.openOptions = onOpenGameSettings
    CabinetState.openMenu = onOpenMenu
    CabinetState.refresh = viewModel::refresh
    if (!CabinetState.openedOnRecent && recent.isNotEmpty()) {
        CabinetState.openedOnRecent = true
        CabinetState.section.value = CabinetSection.Recent
    }
    // Only once the library has an answer, so a scan in progress doesn't flip the section.
    if (CabinetState.section.value !in CabinetState.available() && (state.initialized || all.isNotEmpty())) {
        CabinetState.section.value = CabinetSection.Arcade
    }
    CabinetState.select(CabinetState.indexOf(CabinetState.section.value).intValue)

    DisposableEffect(viewModel) {
        HomeInputController.bind(viewModel, onOpenMenu) { onOpenGameSettings(it) }
        HomeInputController.cabinet = true
        onDispose {
            HomeInputController.cabinet = false
            HomeInputController.unbind(viewModel)
        }
    }

    val section = CabinetState.section.value
    val games = CabinetState.gamesOf(section)
    val index = CabinetState.indexOf(section).intValue
    val selected = games.getOrNull(index)
    val sections = CabinetState.available()

    // No games anywhere (not just none in this section): the whole screen says so and offers
    // the way out, instead of an empty strip, a hint bar promising "Play" and a stale list.
    val looking = checking || (state.scanning && all.isEmpty()) || (!state.initialized && all.isEmpty())
    if (all.isEmpty()) {
        NoGamesScreen(
            looking = looking,
            folders = directories,
            error = state.error,
            onRescan = { CabinetState.rescan() },
            onMenu = onOpenMenu,
        )
        return
    }
    CabinetState.emptyAction = null

    Box(Modifier.fillMaxSize().background(Ink)) {
        // Backdrop: the selected game's own art, blurred and darkened.
        AnimatedContent(
            targetState = selected,
            transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(350)) },
            label = "cabinet-backdrop",
        ) { g ->
            if (g != null) {
                AsyncImage(
                    model = g.discIconFile ?: g.coverModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(36.dp).graphicsLayer { alpha = 0.55f },
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Ink.copy(alpha = 0.55f),
                    0.55f to Ink.copy(alpha = 0.35f),
                    1f to Ink.copy(alpha = 0.92f),
                ),
            ),
        )

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val h = maxHeight
            // 4:3-ish screens (Retroid Pocket Nova, 640x480 dp) get a compact layout: a two-row
            // header, tighter facts and smaller tiles. 16:9 (Odin 3) keeps the original layout.
            val compact = maxWidth / maxHeight < 1.6f
            Column(Modifier.fillMaxSize()) {
                if (compact) TopBarCompact(section, sections) else TopBar(section, sections)

                // Hero: big art on the left, what the game is on the right.
                Row(
                    Modifier.fillMaxWidth().height(h * (if (compact) 0.44f else 0.47f)).padding(horizontal = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected != null) {
                        Box(
                            Modifier.weight(1.15f).fillMaxHeight().padding(vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier
                                    .aspectRatio(320f / 176f, matchHeightConstraintsFirst = true)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)), RoundedCornerShape(14.dp))
                                    .tap { CabinetState.play(selected) },
                            ) { GameArt(selected) }
                        }
                        Spacer(Modifier.width(if (compact) 20.dp else 28.dp))
                        GameFacts(selected, Modifier.weight(1f), compact)
                    } else {
                        EmptyCabinet(scanning = state.scanning || !state.initialized)
                    }
                }

                Spacer(Modifier.weight(1f))
                Marquees(
                    games = games,
                    selectedIndex = index,
                    tileHeight = h * (if (compact) 0.19f else 0.24f),
                    onTap = { i ->
                        if (i == index) games.getOrNull(i)?.let(CabinetState::play) else CabinetState.select(i)
                    },
                    onLongPress = { i -> games.getOrNull(i)?.let(onOpenGameSettings) },
                )
                Spacer(Modifier.height(10.dp))
                HintBar(
                    position = if (games.isEmpty()) "" else "${index + 1} / ${games.size}",
                    multiSection = sections.size > 1,
                    scanning = state.scanning,
                    autoFireId = selected?.let(CamGames::id)?.takeIf(com.armsx3.AutoFire::supports),
                    cardName = selected?.let(CamGames::id)?.let(com.armsx3.PlayerName::supports) == true,
                )
            }
        }
        CabinetState.nameEditor.value?.let { g ->
            PlayerNameDialog(g) { CabinetState.nameEditor.value = null }
        }
    }
}

/**
 * Logo + version on the left, the section tabs centred on the screen between LB / RB bumper
 * glyphs (the shoulders switch sections), battery on the right. The tab group sits midway
 * between the logo and the battery, with equal gaps on both sides.
 */
@Composable
private fun TopBar(section: CabinetSection, sections: List<CabinetSection>) {
    Row(
        Modifier.fillMaxWidth().height(58.dp).padding(start = 28.dp, end = 28.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Shifted down so the wordmark (not wordmark + version) sits on the row's centre line,
        // level with the tabs and the battery; the version hangs underneath.
        Logo(Modifier.offset(y = 6.dp))

        // Section switcher; Recently Played and PS3 only appear once they have games.
        // Equal space on both sides of the LB … RB group, so it sits midway between the logo and
        // the battery (centring on the screen left it looking pushed towards the logo).
        Spacer(Modifier.weight(1f))
        SectionTabs(section, sections, fontSize = 15, gap = 22)

        Spacer(Modifier.weight(1f))
        BatteryLabel()
    }
}

/**
 * The 4:3 header: the logo and battery share the first row, and the section tabs get a centred
 * row of their own. On one row they don't fit a 640 dp wide screen.
 */
@Composable
private fun TopBarCompact(section: CabinetSection, sections: List<CabinetSection>) {
    Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo()
            Spacer(Modifier.weight(1f))
            BatteryLabel()
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
            SectionTabs(section, sections, fontSize = 14, gap = 18)
        }
    }
}

@Composable
private fun Logo(modifier: Modifier = Modifier) {
    Column(modifier) {
        Row {
            Text("cAm", color = CamRed, fontSize = 28.sp, lineHeight = 30.sp, fontFamily = CamDisplay)
            Text("SX3", color = Color.White, fontSize = 28.sp, lineHeight = 30.sp, fontFamily = CamDisplay)
        }
        Text(
            "v${com.armsx2.BuildConfig.VERSION_NAME}",
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

/** LB, the section names, RB. LB/RB only when there is more than one section. */
@Composable
private fun SectionTabs(section: CabinetSection, sections: List<CabinetSection>, fontSize: Int, gap: Int) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (sections.size > 1) {
                Bumper("LB") { CabinetState.switchSection(-1) }
                Spacer(Modifier.width(12.dp))
            }
            sections.forEachIndexed { i, s ->
                val on = s == section
                // Namco System 3xx in Namco red, PlayStation 3 in PS blue (user); Recently Played white.
                val tint = when (s) {
                    CabinetSection.Arcade -> CamRed
                    CabinetSection.Ps3 -> Ps3Blue
                    else -> Color.White
                }
                if (i > 0) Spacer(Modifier.width(gap.dp))
                Text(
                    s.label,
                    color = if (on) tint else tint.copy(alpha = 0.5f),
                    fontSize = fontSize.sp,
                    maxLines = 1,
                    softWrap = false,
                    fontFamily = CamDisplay,
                    modifier = Modifier
                        // The red underline is drawn, not laid out, so every tab keeps the same
                        // height and the text sits on the row's centre line.
                        .drawBehind {
                            if (on) {
                                val w = 26.dp.toPx()
                                drawRect(
                                    if (s == CabinetSection.Ps3) Ps3Blue else CamRed,
                                    topLeft = androidx.compose.ui.geometry.Offset((size.width - w) / 2f, size.height + 5.dp.toPx()),
                                    size = androidx.compose.ui.geometry.Size(w, 2.dp.toPx()),
                                )
                            }
                        }
                        .tap {
                            if (CabinetState.section.value != s) {
                                CabinetState.section.value = s
                                com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.NAV)
                            }
                        },
                )
            }
            if (sections.size > 1) {
                Spacer(Modifier.width(12.dp))
                Bumper("RB") { CabinetState.switchSection(1) }
            }
        }
}

/**
 * A shoulder-button glyph shaped like a real bumper: flat bottom, the top sweeping up towards the
 * outer edge, a chamfered outer corner and a thin lip along the bottom. White only. RB is LB
 * mirrored.
 */
@Composable
private fun Bumper(name: String, onTap: () -> Unit) {
    val mirror = name.startsWith("R")
    Box(
        Modifier.width(46.dp).height(28.dp).tap(onTap = onTap)
            .drawBehind {
                val w = size.width
                val h = size.height
                fun x(f: Float) = if (mirror) w * (1f - f) else w * f
                val outline = androidx.compose.ui.graphics.Path().apply {
                    moveTo(x(0.05f), h * 0.93f)
                    lineTo(x(0.08f), h * 0.42f)
                    quadraticTo(x(0.30f), h * 0.04f, x(0.76f), h * 0.04f)
                    lineTo(x(0.83f), h * 0.04f)
                    lineTo(x(0.97f), h * 0.30f)
                    lineTo(x(0.88f), h * 0.93f)
                    close()
                }
                val round = androidx.compose.ui.graphics.PathEffect.cornerPathEffect(3.dp.toPx())
                drawPath(outline, Color.White.copy(alpha = 0.08f))
                // The lip: a lighter band along the bottom, clipped to the outline.
                clipPath(outline) {
                    drawRect(
                        Color.White.copy(alpha = 0.12f),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, h * 0.76f),
                        size = androidx.compose.ui.geometry.Size(w, h * 0.24f),
                    )
                }
                drawPath(
                    outline,
                    Color.White.copy(alpha = 0.75f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 1.5.dp.toPx(),
                        join = androidx.compose.ui.graphics.StrokeJoin.Round,
                        pathEffect = round,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 11.sp,
            fontFamily = CamDisplay,
            modifier = Modifier.offset(x = if (mirror) 1.dp else (-1).dp, y = 1.dp),
        )
    }
}

@Composable
private fun BatteryLabel() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pct = remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        while (true) {
            pct.intValue = runCatching {
                val bm = context.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager
                bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            }.getOrDefault(-1)
            kotlinx.coroutines.delay(60_000)
        }
    }
    if (pct.intValue >= 0) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Battery", color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp, fontFamily = CamDisplay, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(6.dp))
            Text("${pct.intValue}%", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontFamily = CamDisplay, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun GameArt(game: GameInfo) {
    // The game's own ICON0.PNG first (arcade folders all have one), ARMSX3's cover chain after.
    val icon = game.discIconFile
    if (icon != null) {
        AsyncImage(
            model = icon,
            contentDescription = game.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        GameCoverArt(game, Modifier.fillMaxSize())
    }
}

@Composable
private fun GameFacts(game: GameInfo, modifier: Modifier, compact: Boolean = false) {
    val info = CamGames.info(game)
    Column(modifier) {
        Text(
            (info?.kind ?: "PlayStation 3").uppercase(),
            // Namco red for the cAm set, PlayStation blue for PS3 games.
            color = if (info != null) CamRed else Ps3Blue,
            fontSize = if (compact) 12.sp else 14.sp,
            fontFamily = CamDisplay,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
        Text(
            game.displayTitle(false),
            color = Color.White,
            fontSize = if (compact) 24.sp else 32.sp,
            lineHeight = if (compact) 28.sp else 38.sp,
            fontFamily = CamDisplay,
            maxLines = if (compact) 2 else 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(if (compact) 8.dp else 10.dp))
        if (info != null) {
            Text(
                info.controls,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = if (compact) 12.sp else 14.sp,
                lineHeight = if (compact) 16.sp else 20.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                // Gun games: RS click flips Always fire in play (com.armsx3.AutoFire.IN_GAME_KEY).
                if (com.armsx3.AutoFire.supports(CamGames.id(game)))
                    "Back = Test · LS click = Coin · RS click = Auto Fire"
                else "Back = Test · LS click = Coin · RS click = Service",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = if (compact) 11.sp else 13.sp,
                lineHeight = if (compact) 15.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
            )
            com.armsx3.AutoFire.revision.intValue
            if (com.armsx3.AutoFire.enabled(CamGames.id(game))) {
                Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
                Text(
                    "AUTO FIRE ON",
                    color = CamRed,
                    fontSize = if (compact) 11.sp else 13.sp,
                    fontFamily = CamDisplay,
                    letterSpacing = 1.5.sp,
                )
            }
        } else {
            game.serial?.let { Text(it, color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Marquees(
    games: List<GameInfo>,
    selectedIndex: Int,
    tileHeight: androidx.compose.ui.unit.Dp,
    onTap: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(selectedIndex, games.size) {
        if (games.isNotEmpty()) {
            // Keep the selection roughly centred.
            val visible = list.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            list.animateScrollToItem((selectedIndex - visible / 2).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = list,
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth().height(tileHeight + 20.dp),
    ) {
        itemsIndexed(games, key = { _, g -> g.uri.toString() }) { i, g ->
            val on = i == selectedIndex
            val scale by animateFloatAsState(if (on) 1.06f else 0.94f, tween(180), label = "tile")
            val dim by animateFloatAsState(if (on) 1f else 0.55f, tween(180), label = "dim")
            Box(
                Modifier
                    .height(tileHeight)
                    .aspectRatio(320f / 176f)
                    .graphicsLayer { scaleX = scale; scaleY = scale; alpha = dim }
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        BorderStroke(if (on) 2.5.dp else 0.dp, if (on) CamRed else Color.Transparent),
                        RoundedCornerShape(10.dp),
                    )
                    .tap(onLongPress = { onLongPress(i) }) { onTap(i) },
            ) { GameArt(g) }
        }
    }
}

@Composable
private fun HintBar(position: String, multiSection: Boolean, scanning: Boolean, autoFireId: String? = null, cardName: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 28.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Hint("A", "Play")
        Hint("X", "Game settings")
        Box(Modifier.tap { CabinetState.rescan() }) { Hint("Y", if (scanning) "Scanning…" else "Rescan") }
        if (multiSection) Hint("↑↓", "Section")
        Hint("B", "Menu")
        // Gun games only: Back flips "Always fire" (com.armsx3.AutoFire).
        if (autoFireId != null) {
            com.armsx3.AutoFire.revision.intValue
            val on = com.armsx3.AutoFire.enabled(autoFireId)
            Box(Modifier.tap { CabinetState.toggleAutoFire() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Namco red so the one game-specific option stands out from the nav hints.
                    Text("Back", color = CamRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text("Auto Fire", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (on) "ON" else "OFF",
                        color = if (on) CamRed else Color.White.copy(alpha = 0.45f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        // DBZ / Gundam: Back opens the card name editor (com.armsx3.PlayerName).
        if (cardName) {
            Box(Modifier.tap { CabinetState.editPlayerName() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Back", color = CamRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text("Card name", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(position, color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp)
    }
}

@Composable
private fun Hint(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(key, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
    }
}

@Composable
private fun EmptyCabinet(scanning: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (scanning) "Looking for your games…" else "No cAm games found",
            color = Color.White,
            fontSize = 24.sp,
            fontFamily = CamDisplay,
        )
        if (!scanning) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Add the folder that holds your game folders (like RZST00000) from the menu (B) → Settings.",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 14.sp,
            )
        }
    }
}

/** Whether a listed game's file or folder is there now. Unsure (a provider error) counts as there. */
internal fun isOnDisk(context: android.content.Context, game: GameInfo): Boolean = runCatching {
    when (game.uri.scheme) {
        null, "file" -> java.io.File(game.uri.path ?: return@runCatching true).exists()
        "content" -> androidx.documentfile.provider.DocumentFile.fromSingleUri(context, game.uri)?.exists() ?: true
        else -> true
    }
}.getOrDefault(true)

/** A game folder as a person reads it: "Roms/Namco System 3xx", not a content:// tree URI. */
private fun prettyFolder(raw: String): String {
    if (!raw.startsWith("content:")) return raw.removePrefix("/storage/emulated/0/")
    val decoded = android.net.Uri.decode(raw)
    val tail = decoded.substringAfterLast("/tree/", decoded).substringBefore("/document/")
    return tail.substringAfter(':', tail).ifBlank { tail }
}

/**
 * The cabinet with no games at all (0.0.4). Shown on launch whenever nothing is found on disk:
 * never a stale list, never an empty strip with a "Play" hint. A adds a game folder (the same
 * picker as Settings > App > Game folders), Y rescans, B opens the menu.
 */
@Composable
private fun NoGamesScreen(
    looking: Boolean,
    folders: List<String>,
    error: String?,
    onRescan: () -> Unit,
    onMenu: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val addFolder = com.armsx2.ui.common.rememberFolderPicker(
        title = "Add game folder",
        onTree = { uri ->
            // Persist the grant before storing it: a SAF uri without one reads as an empty folder.
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            MainActivityRuntime.setRomsDirs((MainActivityRuntime.romsDirs.value + uri.toString()).distinct())
        },
        onPath = { MainActivityRuntime.setRomsDirs((MainActivityRuntime.romsDirs.value + it.absolutePath).distinct()) },
        needsAllFiles = true,
    )
    DisposableEffect(addFolder) {
        CabinetState.emptyAction = addFolder
        onDispose { if (CabinetState.emptyAction === addFolder) CabinetState.emptyAction = null }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.45f }) { CamScreensaver() }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Ink.copy(alpha = 0.35f), 1f to Ink.copy(alpha = 0.9f)),
            ),
        )
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(58.dp).padding(start = 28.dp, end = 28.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Logo(Modifier.offset(y = 6.dp))
                Spacer(Modifier.weight(1f))
                BatteryLabel()
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.padding(horizontal = 40.dp).widthIn(max = 620.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        if (looking) "LOOKING FOR GAMES" else "NO GAMES FOUND",
                        color = CamRed,
                        fontSize = 13.sp,
                        fontFamily = CamDisplay,
                        letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (looking) "One moment…"
                        else if (folders.isEmpty()) "Add your game folder"
                        else "No games in your folders",
                        color = Color.White,
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontFamily = CamDisplay,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    if (!looking) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Pick the folder that holds your game folders, each named after its title ID " +
                                "(like RZST00000 or TTT2U0000).",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        if (folders.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            Text("SCANNED", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp, fontFamily = CamDisplay, letterSpacing = 1.5.sp)
                            Spacer(Modifier.height(4.dp))
                            folders.take(4).forEach {
                                Text(
                                    prettyFolder(it),
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (folders.size > 4) Text("+${folders.size - 4} more", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                        }
                        if (error != null) {
                            Spacer(Modifier.height(10.dp))
                            Text(error, color = CamRed.copy(alpha = 0.9f), fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        Spacer(Modifier.height(22.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            EmptyButton("A", "Add game folder", primary = true, onClick = addFolder)
                            EmptyButton("Y", "Rescan", onClick = onRescan)
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 28.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.tap(onTap = addFolder)) { Hint("A", "Add game folder") }
                Box(Modifier.tap(onTap = onRescan)) { Hint("Y", if (looking) "Scanning…" else "Rescan") }
                Box(Modifier.tap(onTap = onMenu)) { Hint("B", "Menu") }
                Spacer(Modifier.weight(1f))
                Text("0 games", color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun EmptyButton(key: String, label: String, primary: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (primary) CamRed else Color.White.copy(alpha = 0.08f))
            .border(BorderStroke(1.dp, if (primary) CamRed else Color.White.copy(alpha = 0.18f)), RoundedCornerShape(8.dp))
            .tap(onTap = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(key, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Text(label, color = Color.White, fontSize = 15.sp, fontFamily = CamDisplay)
    }
}

/**
 * Tap handling that never takes Android focus. clickable() makes a node focusable, and the
 * first D-pad press then went to focusing it instead of moving the cabinet selection.
 */
private fun Modifier.tap(onLongPress: (() -> Unit)? = null, onTap: () -> Unit): Modifier =
    this.pointerInput(onTap, onLongPress) {
        detectTapGestures(
            onTap = { onTap() },
            onLongPress = onLongPress?.let { lp -> { _: androidx.compose.ui.geometry.Offset -> lp() } },
        )
    }