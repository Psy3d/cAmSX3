package com.armsx3.cabinet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.armsx2.GameInfo
import com.armsx2.runtime.MainActivityRuntime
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
/** Only for the number of cAm romset 3.0 on the home screen; 2.0 is [CamRed]. */
val CamOrange = Color(0xFFFF7F00) // Namco orange
private val Ink = Color(0xFF0A0A0B)

/**
 * Top to bottom; Up/Down walk this order. Recent and PS3 only show when they have games.
 * [lean] is which way its blades, title and wall lean (user): right, straight, left.
 */
enum class CabinetSection(val label: String, val lean: Float) {
    Recent("Recently Played", LEAN), Arcade("Namco System 3xx", 0f), Ps3("PlayStation 3", -LEAN),
}

/** How many games Recently Played keeps on the cabinet. */
private const val RECENT_LIMIT = 10

/** PlayStation blue, lifted for a near-black background: the system label of PS3 games. */
val Ps3Blue = Color(0xFF3D9BFF)

/** Russo One (SIL OFL, docs/licenses/RussoOne-OFL.txt): the cabinet's display face. One weight only. */
val CamDisplay = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.armsx2.R.font.russo_one))

object CamGames {
    data class Info(val kind: String)

    /** The Namco cAm set: title ID -> what kind of cabinet it was. */
    val all: Map<String, Info> = mapOf(
        "T6AR00000" to Info("Arcade Fighter"),
        "T6BR00000" to Info("Arcade Fighter"),
        "TTT2A0000" to Info("Arcade Fighter"),
        "TTT2U0000" to Info("Arcade Fighter"),
        "DBZBR0000" to Info("Arcade Fighter"),
        "EXVSFB000" to Info("Arcade Versus"),
        "TAIKOGRN0" to Info("Arcade Rhythm"),
        "RZST00000" to Info("Arcade Gun · pedal"),
        "DPSE00000" to Info("Arcade Gun · wheel"),
        "DE4D00000" to Info("Arcade Gun"),
        "SZAKB0000" to Info("Arcade Gun"),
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
    /** The last answer to which games are on disk, so coming back from Settings or a game shows them at once. */
    internal var onDisk: Set<String>? = null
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

    /** Y switches between the arcade hall and the LED wall. On the "No games found" screen it rescans. */
    fun yButton(): Boolean {
        if (emptyAction != null) return rescan()
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
        HomeLook.setHall(!HomeLook.hall)
        return true
    }

    /** L3 / R3: in the hall it shows or hides the list and card, on the LED wall it rescans the game folders. */
    fun stickClick(): Boolean {
        if (!HomeLook.hall || selected() == null) return rescan()
        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.SELECT)
        HomeLook.setClean(!HomeLook.clean)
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

    /** A finger swiped to game [i]. */
    fun swipeTo(i: Int) {
        val before = indexState().intValue
        select(i)
        if (indexState().intValue != before) com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.NAV)
    }

    fun move(dx: Int, dy: Int): Boolean {
        // The hall's games are a list: Up/Down walk it too, and LB/RB change the section.
        if (dy != 0 && !HomeLook.hall) return switchSection(dy)
        val before = indexState().intValue
        select(before + if (dy != 0) dy else dx)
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
    val onDisk = remember { mutableStateOf(CabinetState.onDisk) }
    LaunchedEffect(state.allGames) {
        val games = state.allGames
        val present = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            games.filter { isOnDisk(context, it) }.map { it.uri.toString() }.toSet()
        }
        onDisk.value = present
        CabinetState.onDisk = present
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
    // Only once the library and the disk check have an answer, so neither flips the section meanwhile:
    // coming back to the home screen used to land on Namco System 3xx instead of where you were.
    if (!checking && CabinetState.section.value !in CabinetState.available() && (state.initialized || all.isNotEmpty())) {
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

    LaunchedEffect(arcade) { com.armsx3.Romset.read(arcade) }
    // Again after the player saves a name: the other romset's copy of the game gets it too.
    LaunchedEffect(arcade, com.armsx3.PlayerName.revision.intValue) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.armsx3.PlayerName.refresh(context.applicationContext, arcade) } }
    }

    val section = CabinetState.section.value
    val games = CabinetState.gamesOf(section)
    val index = CabinetState.indexOf(section).intValue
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

    Box(Modifier.fillMaxSize()) {
        CabinetScreen(
            section = section,
            sections = sections,
            games = games,
            index = index,
            scanning = state.scanning,
            initialized = state.initialized,
            onOpenGameSettings = onOpenGameSettings,
            hall = HomeLook.hall,
            clean = HomeLook.clean,
        )
        CabinetState.nameEditor.value?.let { g ->
            PlayerNameDialog(g) { CabinetState.nameEditor.value = null }
        }
    }
}

/** The cabinet as drawn: no scanning, no view model. */
@Composable
internal fun CabinetScreen(
    section: CabinetSection,
    sections: List<CabinetSection>,
    games: List<GameInfo>,
    index: Int,
    scanning: Boolean,
    initialized: Boolean,
    hall: Boolean = false,
    clean: Boolean = false,
    onOpenGameSettings: (GameInfo) -> Unit,
) {
    val selected = games.getOrNull(index)
    if (hall) {
        HallScreen(
            games = games,
            index = index,
            clean = clean,
            topBar = { compact -> if (compact) HallTopBarCompact(section, sections) else TopBar(section, sections) },
            hintBar = {
                HintBar(
                    hasGame = selected != null,
                    scanning = scanning,
                    autoFireId = selected?.let(CamGames::id)?.takeIf(com.armsx3.AutoFire::supports),
                    cardName = selected?.let(CamGames::id)?.let(com.armsx3.PlayerName::supports) == true,
                    hall = true,
                    view = if (selected == null) null else if (clean) "Show list" else "Hide list",
                )
            },
            empty = { EmptyCabinet(scanning = scanning || !initialized) },
            onOpenGameSettings = onOpenGameSettings,
        )
        return
    }
    // Which way the last move went: the wall sweeps and the title slides from that side.
    val last = remember { intArrayOf(index, 1, section.ordinal) }
    if (last[2] != section.ordinal) {
        last[1] = if (section.ordinal > last[2]) 1 else -1
    } else if (index != last[0]) {
        last[1] = if (index > last[0]) 1 else -1
    }
    last[0] = index
    last[2] = section.ordinal
    val dir = last[1]
    // How far a swiping finger has the rack pulled; the title area and the rack share it.
    val pull = remember { androidx.compose.animation.core.Animatable(0f) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val h = maxHeight
        // 4:3-ish screens (640x480 dp): a two-row header, a smaller title and lower blades.
        val compact = maxWidth / maxHeight < 1.6f
        LedWall(selected, dir, header = if (compact) 0.20f else 0.13f, section.lean, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize()) {
            if (compact) TopBarCompact(section, sections) else TopBar(section, sections)
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .swipeGames(index, games.size, pull, CabinetState::swipeTo)
                    .padding(horizontal = 28.dp).tap { selected?.let(CabinetState::play) },
                contentAlignment = Alignment.BottomStart,
            ) {
                if (selected != null) {
                    StageTitle(selected, index, games.size, dir, compact, section.lean, Modifier.fillMaxWidth(if (compact) 0.92f else 0.74f))
                } else {
                    EmptyCabinet(scanning = scanning || !initialized)
                }
            }
            Spacer(Modifier.height(if (compact) 10.dp else 12.dp))
            Blades(
                section = section,
                games = games,
                selectedIndex = index,
                height = h * (if (compact) 0.25f else 0.31f),
                pull = pull,
                onSwipe = CabinetState::swipeTo,
                onTap = { i -> if (i == index) games.getOrNull(i)?.let(CabinetState::play) else CabinetState.select(i) },
                onLongPress = { i -> games.getOrNull(i)?.let(onOpenGameSettings) },
            )
            HintBar(
                hasGame = selected != null,
                scanning = scanning,
                autoFireId = selected?.let(CamGames::id)?.takeIf(com.armsx3.AutoFire::supports),
                cardName = selected?.let(CamGames::id)?.let(com.armsx3.PlayerName::supports) == true,
            )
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

/** The hall on a 4:3 screen: one row, with only the section you are in, so the cabinet keeps the height. */
@Composable
private fun HallTopBarCompact(section: CabinetSection, sections: List<CabinetSection>) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo()
        Spacer(Modifier.weight(1f))
        if (sections.size > 1) Bumper("LB") { CabinetState.switchSection(-1) }
        Text(
            section.label,
            color = when (section) { CabinetSection.Arcade -> CamRed; CabinetSection.Ps3 -> Ps3Blue; else -> Color.White },
            fontSize = 15.sp,
            maxLines = 1,
            softWrap = false,
            fontFamily = CamDisplay,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        if (sections.size > 1) Bumper("RB") { CabinetState.switchSection(1) }
        Spacer(Modifier.weight(1f))
        BatteryLabel()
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

/** A pad button: a ring for A / B / X / Y, a pill for everything else. */
@Composable
internal fun PadGlyph(name: String, size: androidx.compose.ui.unit.Dp, quiet: Boolean = false, accent: Color? = null) {
    val shape = if (name.length == 1) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(size * 0.3f)
    val ink = accent ?: Color.White
    Box(
        Modifier
            .height(size)
            .widthIn(min = size)
            .clip(shape)
            .background(ink.copy(alpha = if (quiet) 0.06f else 0.14f))
            .border(BorderStroke(1.2.dp, ink.copy(alpha = if (quiet) 0.35f else 0.75f)), shape)
            .padding(horizontal = if (name.length == 1) 0.dp else size * 0.28f),
        contentAlignment = Alignment.Center,
    ) {
        val fs = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.54f).toSp() }
        Text(
            name,
            color = ink.copy(alpha = if (quiet) 0.7f else 1f),
            fontSize = fs,
            lineHeight = fs,
            fontFamily = CamDisplay,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** What the buttons do here. Every hint is also a touch target. */
@Composable
private fun HintBar(hasGame: Boolean, scanning: Boolean, autoFireId: String? = null, cardName: Boolean = false, hall: Boolean = false, view: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasGame) {
            Hint("A", "Play") { CabinetState.confirm() }
            Hint("X", "Settings") { CabinetState.options() }
        }
        Hint("Y", if (hall) "LED wall" else "Arcade hall") { CabinetState.yButton() }
        Hint("R3", view ?: if (scanning) "Scanning…" else "Rescan") { CabinetState.stickClick() }
        Hint("B", "Menu") { CabinetState.back() }
        // Gun games only: Back flips Auto Fire (com.armsx3.AutoFire). Namco red, so the one
        // game-specific option stands out from the rest.
        if (autoFireId != null) {
            com.armsx3.AutoFire.revision.intValue
            val on = com.armsx3.AutoFire.enabled(autoFireId)
            Hint("Back", "Auto Fire", accent = CamRed, value = if (on) "ON" else "OFF", valueOn = on) { CabinetState.toggleAutoFire() }
        }
        // DBZ / Gundam: Back opens the card name editor (com.armsx3.PlayerName).
        if (cardName) Hint("Back", "Card name", accent = CamRed) { CabinetState.editPlayerName() }
    }
}

@Composable
private fun Hint(
    key: String,
    label: String,
    accent: Color? = null,
    value: String? = null,
    valueOn: Boolean = false,
    onTap: () -> Unit,
) {
    // The padding is inside the tap area, so the whole height of the bar answers a finger.
    Row(Modifier.tap(onTap = onTap).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        PadGlyph(key, 20.dp, accent = accent)
        Spacer(Modifier.width(7.dp))
        Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, softWrap = false)
        if (value != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                value,
                color = if (valueOn) CamRed else Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                fontFamily = CamDisplay,
                maxLines = 1,
                softWrap = false,
            )
        }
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
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.45f }) { CamScreensaver(attract = false) }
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
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Hint("A", "Add game folder", onTap = addFolder)
                Hint("Y", if (looking) "Scanning…" else "Rescan", onTap = onRescan)
                Hint("B", "Menu", onTap = onMenu)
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
        PadGlyph(key, 22.dp)
        Spacer(Modifier.width(10.dp))
        Text(label, color = Color.White, fontSize = 15.sp, fontFamily = CamDisplay)
    }
}

/**
 * Tap handling that never takes Android focus. clickable() makes a node focusable, and the
 * first D-pad press then went to focusing it instead of moving the cabinet selection.
 */
internal fun Modifier.tap(onLongPress: (() -> Unit)? = null, onTap: () -> Unit): Modifier =
    this.pointerInput(onTap, onLongPress) {
        detectTapGestures(
            onTap = { onTap() },
            onLongPress = onLongPress?.let { lp -> { _: androidx.compose.ui.geometry.Offset -> lp() } },
        )
    }