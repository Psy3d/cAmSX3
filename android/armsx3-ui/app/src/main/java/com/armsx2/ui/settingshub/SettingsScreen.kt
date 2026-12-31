package com.armsx2.ui.settingshub

import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.armsx2.ui.settings.LocalNavLayer
import com.armsx3.cabinet.CamDisplay
import com.armsx3.cabinet.CamRed
import com.armsx3.cabinet.LEAN
import com.armsx3.cabinet.Leaning
import com.armsx3.cabinet.LedMarquee
import com.armsx3.cabinet.MarqueeHeight
import com.armsx3.cabinet.PageWipe
import com.armsx3.cabinet.PanelInk
import com.armsx3.cabinet.RACK_LAYER
import com.armsx3.cabinet.Rack
import com.armsx3.cabinet.RackItem
import com.armsx3.cabinet.RackStrip
import com.armsx3.cabinet.StripAction
import com.armsx3.cabinet.StripButton
import com.armsx3.cabinet.rememberPageDir
import com.armsx3.cabinet.slab
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.armsx2.GameInfo
import com.armsx2.i18n.str
import com.armsx2.navigation.SettingsCategory
import com.armsx2.ui.common.ArmsBackdrop
import com.armsx2.ui.common.RoundAction
import com.armsx2.ui.settings.swipeBetweenTabs
import com.armsx2.ui.settings.controllerFocusable
import com.armsx2.ui.settings.AppTab
import com.armsx2.ui.settings.AudioTab
import com.armsx2.ui.settings.FixesTab
import com.armsx2.ui.settings.HotkeysTab
import com.armsx2.ui.settings.NetworkTab
import com.armsx2.ui.settings.OverlayTab
import com.armsx2.ui.settings.PadTab
import com.armsx2.ui.settings.PerformanceTab
import com.armsx2.ui.settings.RendererTab
import com.armsx2.ui.settings.SegmentedRow
import com.armsx2.ui.settings.SkinsTab
import com.armsx2.ui.settings.LocalSettingsScrollState

private data class SettingsSection(val category: SettingsCategory, val titleKey: String)

/**
 * Lets L1/R1 flick between settings tabs, the way the old Refresh UI did.
 *
 * The callback is registered by [SettingsScreen] while it is composed and cleared on dispose,
 * so in-game shoulder presses still reach the pad untouched. It lives here rather than in
 * Compose focus handling because a shoulder button never reaches a Composable — the overlay
 * nav in MainActivityRuntime.dispatchKeyEvent consumes gamepad keys first, which is the same
 * reason hotkey and pad-bind capture are handled there.
 */
object SettingsCategoryNav {
    /** -1 = previous tab, +1 = next. Null whenever the settings screen isn't showing. */
    @Volatile
    var cycle: ((Int) -> Unit)? = null

    /** Claimed by an overlay with tabs of its own while it is up (the avatar picker's All and
     *  Favorites), so L1/R1 move those instead of the settings tabs behind it. Taken first. */
    @Volatile
    var overlayCycle: ((Int) -> Unit)? = null

    /** B, before it leaves the screen: from the page back to the rack. False when there is nothing to
     *  step back from. */
    @Volatile
    var back: (() -> Boolean)? = null
}

/** Retains the settings page's scroll offset across close/reopen. The selected category is
 *  remembered by SettingsViewModel, so restoring this one offset returns you to where you were (esp.
 *  useful in long lists like Fixes) instead of snapping to the top every time. */
private object SettingsScrollMemory {
    var lastOffset = 0
}

@Composable
fun SettingsScreen(
    initialCategory: SettingsCategory,
    game: GameInfo?,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel(),
) {
    // Effective settings scope. Starts on the scope we were opened for (per-game when a game was
    // passed, else global). A running game — even when opened from the global entry — becomes the
    // per-game target so the top toggle can switch between Global and that game. Switching just
    // re-load()s the ViewModel, which re-hydrates settingsState/scope/serial together (no bleed).
    val scopeContext = game ?: com.armsx2.runtime.MainActivityRuntime.currentGame.value
    var scopeGame by remember(game?.uri) { mutableStateOf(game) }
    // Launch the game whose per-game settings are on screen (the "Play" action in the top bar).
    // Return to Home first so the settings route isn't left on the back stack behind the game.
    val playScoped: (com.armsx2.GameInfo) -> Unit = { g ->
        com.armsx2.navigation.UiNavigator.navigate(com.armsx2.navigation.AppRoute.Home)
        // Match the working library cover-tap launch: a file:// game must be passed as a
        // bare filesystem path, not "file:///…", or the native boot rejects the path and
        // kicks straight back to the library (the flash-then-library symptom). Same
        // conversion HomeViewModel.launch / HomeShortcuts use.
        com.armsx2.runtime.MainActivityRuntime.launchGame(g.launchPath, g)
    }
    var showReset by remember { mutableStateOf(false) }
    var showToGlobal by remember { mutableStateOf(false) }
    // Settings-search "jump to control": holds the resolved label of the target row while the
    // freshly-switched tab composes + lays out, then selects it (highlight + scroll into view).
    var pendingJump by remember { mutableStateOf<String?>(null) }
    val openSearch = {
        SettingsSearch.open { category, label ->
            viewModel.selectCategory(category)
            pendingJump = label
        }
    }
    val screenScroll = rememberScrollState(initial = SettingsScrollMemory.lastOffset)
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { SettingsScrollMemory.lastOffset = screenScroll.value }
    }
    LaunchedEffect(initialCategory, game?.uri) { viewModel.load(initialCategory, game) }
    // Search-jump: after selectCategory swaps the tab, retry selecting the target row until its
    // tab has composed + registered (rows self-register via controllerFocusable); the row's own
    // bringIntoView then scrolls it on-screen and draws the focus ring.
    LaunchedEffect(pendingJump) {
        val anchor = pendingJump ?: return@LaunchedEffect
        // The rows are on the page's layer, not the rack's.
        com.armsx2.ui.settings.SettingsControllerNav.activeLayer.value = null
        var tries = 0
        while (tries < 40 && !com.armsx2.ui.settings.SettingsControllerNav.selectByLabel(anchor)) {
            kotlinx.coroutines.delay(25)
            tries++
        }
        pendingJump = null
    }
    val ui = viewModel.uiState.value
    val contentReady = ui.game?.uri?.toString() == scopeGame?.uri?.toString()
    val displayedCategory = if (scopeGame != null && ui.category == SettingsCategory.General) {
        SettingsCategory.Performance
    } else {
        ui.category
    }

    val sections = visibleSections(scopeGame)
    val index = sections.indexOfFirst { it.category == displayedCategory }.coerceAtLeast(0)
    val dir = rememberPageDir(index, sections.size)
    val rack = sections.map { RackItem(rackId(it.category), str(it.titleKey)) }

    // The pad is either on the rack (its own layer, where moving changes the page as you go) or in the
    // page. Right or A goes in; Left or B comes back; B on the rack leaves the screen.
    val nav = com.armsx2.ui.settings.SettingsControllerNav
    val onRack = nav.activeLayer.value == RACK_LAYER
    val toRack = {
        nav.activeLayer.value = RACK_LAYER
        nav.selectById(rackId(displayedCategory))
        Unit
    }
    val latestToRack by androidx.compose.runtime.rememberUpdatedState(toRack)
    val enterPage = {
        nav.activeLayer.value = null
        // The page's first setting, not the marquee's buttons above it; those are one step up.
        if (!nav.selectFirst { !it.startsWith("settings.action.") }) nav.clearSelection()
    }
    DisposableEffect(Unit) {
        nav.activeLayer.value = RACK_LAYER
        nav.edgeLeft = { latestToRack() }
        SettingsCategoryNav.back = {
            // An overlay has its own layer, and its own way out.
            if (nav.activeLayer.value == null && com.armsx2.ui.common.PadInput.active.value) { latestToRack(); true } else false
        }
        onDispose {
            nav.edgeLeft = null
            SettingsCategoryNav.back = null
            if (nav.activeLayer.value == RACK_LAYER) nav.activeLayer.value = null
        }
    }
    // The drawer's rows are on the base layer: give it the pad while it is open over this screen.
    val drawer = com.armsx2.navigation.UiNavigator.drawerOpen.value
    LaunchedEffect(drawer) {
        if (drawer && nav.activeLayer.value == RACK_LAYER) nav.activeLayer.value = null
        else if (!drawer && nav.activeLayer.value == null && pendingJump == null) latestToRack()
    }
    // The selection follows the page (the shoulders, a tap, a search), and the page follows the selection.
    LaunchedEffect(displayedCategory, contentReady) {
        if (pendingJump != null) return@LaunchedEffect
        if (nav.activeLayer.value == RACK_LAYER) {
            repeat(10) {
                if (nav.selectById(rackId(displayedCategory))) return@LaunchedEffect
                androidx.compose.runtime.withFrameNanos {}
            }
        } else if (nav.activeLayer.value == null && com.armsx2.ui.common.PadInput.active.value) {
            // The shoulders turn the page while the pad is in it: start at the new page's top.
            repeat(2) { androidx.compose.runtime.withFrameNanos {} }
            nav.selectFirst { !it.startsWith("settings.action.") }
        }
    }
    val selectedId = nav.currentSelectedId()
    LaunchedEffect(selectedId) {
        if (!onRack || selectedId?.startsWith("settings.rack.") != true) return@LaunchedEffect
        val target = sections.firstOrNull { rackId(it.category) == selectedId }?.category ?: return@LaunchedEffect
        if (target == displayedCategory) return@LaunchedEffect
        // A held direction runs past pages without building each one.
        kotlinx.coroutines.delay(70)
        viewModel.selectCategory(target)
    }
    // A new page starts at its top; only reopening Settings comes back to where it was left.
    val shownBefore = remember { mutableStateOf<SettingsCategory?>(null) }
    LaunchedEffect(displayedCategory) {
        if (shownBefore.value != null && shownBefore.value != displayedCategory && pendingJump == null) screenScroll.scrollTo(0)
        shownBefore.value = displayedCategory
    }

    // L1/R1 tab cycling, registered only while this screen is composed.
    DisposableEffect(displayedCategory, scopeGame?.uri) {
        SettingsCategoryNav.cycle = { direction ->
            if (sections.isNotEmpty()) {
                viewModel.selectCategory(sections[(index + direction + sections.size) % sections.size].category)
            }
        }
        onDispose { SettingsCategoryNav.cycle = null }
    }

    val toTop = androidx.compose.runtime.rememberCoroutineScope()
    ArmsBackdrop {
        CompositionLocalProvider(LocalSettingsScrollState provides screenScroll) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val stacked = maxWidth < 560.dp
                val rackWidth = if (maxWidth < 720.dp) 206.dp else 256.dp
                // The page starts where the panel's slant passes under the marquee.
                val pageStart = if (stacked) 0.dp else rackWidth - MarqueeHeight * LEAN
                val resettable = categoryHasResettableSettings(displayedCategory) || displayedCategory == SettingsCategory.Controls
                val buttons = 1 + (if (resettable) 1 else 0) + (if (scopeGame != null) 1 else 0)
                LedMarquee(
                    text = categoryTitle(displayedCategory),
                    dir = dir,
                    start = if (stacked) 16.dp else rackWidth + 16.dp,
                    end = 36.dp + 50.dp * buttons,
                    game = scopeGame,
                    // A tap on the title goes back to the top of the page.
                    modifier = Modifier.fillMaxWidth().height(MarqueeHeight)
                        .clickable(interactionSource = null, indication = null) { toTop.launch { screenScroll.animateScrollTo(0) } },
                )
                Row(
                    Modifier.align(Alignment.TopEnd).height(MarqueeHeight).padding(end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    // Play: only in per-game scope, launches the game these settings belong to.
                    scopeGame?.let { g -> StripAction(StripButton("\u25B6", str("action.play"), "settings.action.play") { playScoped(g) }) }
                    StripAction(StripButton("\u2315", str("action.search"), "settings.action.search", openSearch))
                    // Only where there is something to reset. Controls owns no Settings fields (its
                    // state lives in ControllerMappings) but is resettable through resetAllControls.
                    if (resettable) StripAction(StripButton("\u21BA", str("action.reset"), "settings.action.reset") { showReset = true })
                }
                Column(Modifier.fillMaxSize().padding(start = pageStart, top = MarqueeHeight)) {
                    if (stacked && contentReady) {
                        Spacer(Modifier.height(8.dp))
                        RackStrip(rack, index) { viewModel.selectCategory(sections[it].category) }
                    }
                    PageWipe(displayedCategory to scopeGame?.uri, dir, Modifier.fillMaxSize().clipToBounds()) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                // Swipe sideways for the next or previous section, as the shoulder buttons do.
                                .swipeBetweenTabs { SettingsCategoryNav.cycle?.invoke(it) }
                                .verticalScroll(screenScroll)
                                .padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 24.dp),
                        ) {
                            if (scopeContext != null) {
                                // Global or this game. Re-load()s the ViewModel for the chosen scope, which
                                // re-hydrates the shared settingsState/scope/serial together (every tab follows).
                                SegmentedRow(
                                    label = str("settings.scope.label"),
                                    options = listOf(str("scope.global"), str("scope.game")),
                                    selectedIndex = if (scopeGame == null) 0 else 1,
                                    description = scopeContext.title,
                                    onChange = { idx ->
                                        val next = if (idx == 0) null else scopeContext
                                        if ((next == null) != (scopeGame == null)) {
                                            scopeGame = next
                                            viewModel.load(ui.category, next)
                                        }
                                    },
                                )
                            }
                            scopeGame?.takeIf { contentReady }?.let { g ->
                                val shown = viewModel.settings.value
                                val own = remember(g.settingsKey, shown, displayedCategory, showToGlobal) { viewModel.ownSettingsCount(g) }
                                ToGlobalRow(own) { showToGlobal = true }
                                if (displayedCategory == SettingsCategory.Graphics) {
                                    RendererToGlobalRow(
                                        key = listOf(g.settingsKey, shown),
                                        count = { ownCount(g.settingsKey, categoryOverrideKeys(SettingsCategory.Graphics)) },
                                        onReset = { viewModel.resetCurrentScope(SettingsCategory.Graphics) },
                                    )
                                }
                            }
                            // cAmSX3: only on the handhelds we tune for, and only for Global
                            if (contentReady && scopeGame == null && displayedCategory == SettingsCategory.Graphics &&
                                com.armsx2.DeviceTier.isMtRsxHandheld()
                            ) {
                                RecommendedRow(viewModel.settings.value) { com.armsx2.ui.InGameOverlay.saveSettings(it) }
                            }
                            if (contentReady) CategoryContent(displayedCategory, viewModel)
                        }
                    }
                }
                if (!stacked) {
                    Rack(
                        title = scopeGame?.title ?: "Settings",
                        items = rack,
                        selected = index,
                        // Under touch there is no pad to have it, and the slab says which page this is.
                        hasPad = onRack || !com.armsx2.ui.common.PadInput.active.value,
                        onSelect = { viewModel.selectCategory(sections[it].category) },
                        onEnter = enterPage,
                        onSecondary = openSearch,
                        onBack = onBack,
                        fontSize = if (rackWidth < 220.dp) 15.sp else 18.sp,
                        modifier = Modifier.width(rackWidth).fillMaxHeight(),
                    )
                }
            }
        }
        // Jump-to-top for long pages, a game's giant cheat list especially. Touch only: the pad has
        // the rack one press away.
        // Controller-native search overlay (own keyboard + result nav); inside ArmsBackdrop's
        // BoxScope so its keyboard can dock to the bottom edge over everything.
        SettingsSearchOverlay(this, scopeGame != null)
    }

    // The RPCN tab's avatar picker, drawn over everything here as the reset prompt is (RpcnAvatar.kt)
    if (com.armsx2.ui.settings.RpcnAvatarPicker.open.value) {
        com.armsx2.ui.settings.RpcnAvatarPickerOverlay()
    }

    if (showToGlobal) {
        com.armsx2.ui.common.ConfirmOverlay(
            title = str("settings.toGlobal"),
            message = scopeGame?.title.orEmpty() + "\n" + str("settings.toGlobal.ask"),
            confirmLabel = str("action.reset"),
            destructive = true,
            idPrefix = "settings-to-global",
            onConfirm = {
                viewModel.resetGameToGlobal()
                showToGlobal = false
            },
            onDismiss = { showToGlobal = false },
        )
    }

    if (showReset) {
        // ConfirmOverlay, not AlertDialog: a Compose dialog is its own window and swallows
        // controller keys, so the old prompt could only be answered by touch.
        com.armsx2.ui.common.ConfirmOverlay(
            title = str("action.reset"),
            // Name the TAB being reset. The old dialog said only "Global"/"Game", so users
            // reasonably assumed Reset applied to the page they were on — and it didn't.
            message = categoryTitle(displayedCategory) + " · " +
                (if (scopeGame == null) str("scope.global") else str("scope.game")),
            confirmLabel = str("action.reset"),
            destructive = true,
            idPrefix = "settings-reset",
            onConfirm = {
                if (displayedCategory == SettingsCategory.Controls) {
                    // Controls lives in ControllerMappings, outside the Settings object, so it
                    // resets through its own path. Per-game scope drops that game's overrides.
                    com.armsx2.input.ControllerMappings.resetAllControls(scopeGame?.settingsKey)
                } else {
                    viewModel.resetCurrentScope(displayedCategory)
                }
                showReset = false
            },
            onDismiss = { showReset = false },
        )
    }
}

/** Whether this game has settings of its own, and the way back to following global on every page at once. */
@Composable
private fun ToGlobalRow(own: Int, onReset: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (own == 0) str("settings.toGlobal.none") else "${str("settings.toGlobal.count")}: $own",
            color = Color.White.copy(alpha = if (own == 0) 0.55f else 1f),
            fontSize = 14.sp,
            fontFamily = CamDisplay,
            modifier = Modifier.weight(1f),
        )
        if (own > 0) {
            com.armsx3.cabinet.CabChoice(
                str("settings.toGlobal"), false, onReset,
                Modifier.controllerFocusable("settings.toGlobal", onConfirm = onReset, ring = false),
            )
        }
    }
}

/** The categories this scope has, in rack order. The shoulders walk the same list the rack shows. */
private fun visibleSections(game: GameInfo?): List<SettingsSection> {
    val gameSpecific = game != null
    return settingsSections().filterNot {
        // General is redundant per-game (redirects to Performance); Info only makes
        // sense for a specific game, so hide it in the global settings.
        (gameSpecific && it.category == SettingsCategory.General) ||
            (!gameSpecific && it.category == SettingsCategory.Info) ||
            // Mods are applied into one title's install folder, so the tab has nothing to
            // act on without a game -- same reasoning as Info.
            (!gameSpecific && it.category == SettingsCategory.Mods) ||
            // A Namco arcade game's buttons, Always fire and card name: only for those games.
            (it.category == SettingsCategory.Arcade && !com.armsx3.ArcadeGames.isArcade(game)) ||
            // cAmSX3: per game, ARMSX3's Arcade tab has the controls (player 2 too); the global
            // Arcade Controls tab (pick any game) stays in the main settings.
            (gameSpecific && it.category == SettingsCategory.ArcadeControls)
    }
}

private fun rackId(category: SettingsCategory) = "settings.rack.${category.name}"

private fun settingsSections() = listOf(
    SettingsSection(SettingsCategory.General, "tab.app"),
    SettingsSection(SettingsCategory.Info, "tab.info"),
    SettingsSection(SettingsCategory.Arcade, "tab.arcade"),
    SettingsSection(SettingsCategory.Performance, "tab.performance"),
    SettingsSection(SettingsCategory.Graphics, "tab.renderer"),
    SettingsSection(SettingsCategory.Audio, "tab.audio"),
    SettingsSection(SettingsCategory.ArcadeControls, "tab.arcadeControls"),
    SettingsSection(SettingsCategory.Controls, "tab.controls"),
    SettingsSection(SettingsCategory.Hotkeys, "tab.hotkeys"),
    // Skins sits with the control-related tabs rather than after On-Screen: it is controller
    // artwork, so people look for it next to Controls and Shortcuts. Requested by Isshin.
    SettingsSection(SettingsCategory.Skins, "tab.skins"),
    SettingsSection(SettingsCategory.Network, "tab.network"),
    SettingsSection(SettingsCategory.OnScreen, "tab.overlay"),
    SettingsSection(SettingsCategory.Advanced, "tab.fixes"),
    SettingsSection(SettingsCategory.Patches, "tab.patches"),
    SettingsSection(SettingsCategory.Mods, "tab.mods"),
)

@Composable
internal fun CategoryContent(category: SettingsCategory, viewModel: SettingsViewModel) {
    when (category) {
        SettingsCategory.General -> AppTab()
        SettingsCategory.Info -> com.armsx2.ui.settings.InfoTab(viewModel.uiState.value.game)
        SettingsCategory.Arcade -> com.armsx2.ui.settings.ArcadeTab(viewModel.uiState.value.game)
        SettingsCategory.Performance -> PerformanceTab(viewModel.settings)
        SettingsCategory.Graphics -> RendererTab(viewModel.settings)
        SettingsCategory.Audio -> AudioTab(viewModel.settings)
        SettingsCategory.ArcadeControls -> com.armsx2.ui.settings.ArcadeControlsTab(viewModel.uiState.value.game)
        SettingsCategory.Controls -> PadTab(viewModel.settings)
        SettingsCategory.Hotkeys -> HotkeysTab(viewModel.settings)
        SettingsCategory.Network -> NetworkTab(viewModel.settings)
        SettingsCategory.OnScreen -> OverlayTab(viewModel.settings)
        SettingsCategory.Skins -> SkinsTab(viewModel.settings)
        SettingsCategory.Advanced -> FixesTab(viewModel.settings)
        // Serial drives the filter: in a per-game scope show that game's patches,
        // otherwise the whole database.
        SettingsCategory.Patches -> com.armsx2.ui.patches.Ps3PatchesTab(
            viewModel.uiState.value.game?.serial.orEmpty()
        )
        // Serial-scoped like Patches: mods are applied into one title's install folder,
        // so the whole screen is meaningless without knowing which game.
        SettingsCategory.Mods -> com.armsx2.ui.mods.ModsTab(
            viewModel.uiState.value.game?.serial.orEmpty()
        )
        SettingsCategory.About -> Unit
    }
}

@Composable
internal fun categoryTitle(category: SettingsCategory): String = when (category) {
    SettingsCategory.General -> str("tab.app")
    SettingsCategory.Info -> str("tab.info")
    SettingsCategory.Arcade -> str("tab.arcade")
    SettingsCategory.Performance -> str("tab.performance")
    SettingsCategory.Graphics -> str("tab.renderer")
    SettingsCategory.Audio -> str("tab.audio")
    SettingsCategory.ArcadeControls -> str("tab.arcadeControls")
    SettingsCategory.Controls -> str("tab.controls")
    SettingsCategory.Hotkeys -> str("tab.hotkeys")
    SettingsCategory.Network -> str("tab.network")
    SettingsCategory.OnScreen -> str("tab.overlay")
    SettingsCategory.Skins -> str("tab.skins")
    SettingsCategory.Advanced -> str("tab.fixes")
    SettingsCategory.Patches -> str("patches.dialog.patchesAndCheats")
    SettingsCategory.Mods -> str("tab.mods")
    SettingsCategory.About -> str("about.title")
}
