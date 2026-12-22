package com.armsx2.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import android.content.res.Configuration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.i18n.I18n
import com.armsx2.i18n.str
import com.armsx2.ui.settings.controllerFocusable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.armsx3.cabinet.CamDisplay
import com.armsx3.cabinet.CamRed
import com.armsx3.cabinet.LEAN
import com.armsx3.cabinet.Leaning
import com.armsx3.cabinet.slab

// Warm gold for the RetroAchievements trophy, matching the old (refresh) UI's
// gold trophy rather than the flat monochrome nav glyphs.
private val TrophyGold = Color(0xFFFFC93C)

// Exit is the only row here that ends your session, so it gets the standard power-red rather
// than the neutral row tint — the same reason the trophy keeps its gold.
private val ExitRed = Color(0xFFE60012)

// cAmSX3: the menu panel, a shade above the cabinet's near-black.
private val PanelInk = Color(0xFF0E0E10)

// Community/project links for the drawer's About section. Plain https on purpose: Android App
// Links hand these to the Discord/GitHub apps when they're installed and fall back to the
// browser when they aren't, so there's no app-specific scheme to special-case.
// cAmSX3: our own repo. ARMSX3's Discord and website rows are gone (user, 2026-12-05); ARMSX3
// and RPCS3 keep their credit and links on the About page.
internal const val GithubUrl = "https://github.com/Psy3d/cAmSX3"
internal const val Armsx3GithubUrl = "https://github.com/ARMSX2/ARMSX3"
internal const val Rpcs3GithubUrl = "https://github.com/RPCS3/rpcs3"

/**
 * Opens an external link, telling the user when nothing on the device can handle it.
 *
 * Deliberately NOT Compose's LocalUriHandler.openUri(): AndroidUriHandler catches
 * ActivityNotFoundException internally and rethrows it as IllegalArgumentException, so a
 * try/catch on the documented type catches nothing and a browser-less device takes an
 * uncaught crash instead of a Toast (the existing AboutScreen links have that hole).
 *
 * Equally deliberate: no resolveActivity()/queryIntentActivities() pre-check. Those ARE subject
 * to Android 11+ package-visibility filtering (we declare no <queries>), so a "can anything
 * handle this?" guard can read null for a link that would in fact open — turning a working row
 * into a silent no-op. startActivity() is NOT filtered, so launch it and catch the real miss.
 */
internal fun openExternalUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        // Built outside composition, so I18n.get rather than str().
        Toast.makeText(context, I18n.get("about.openFailed"), Toast.LENGTH_LONG).show()
    }
}

private data class DrawerItem(
    val titleKey: String,
    // A nav destination OR an action (onAction): action rows run it and close the drawer.
    val destination: AppRoute? = null,
    val onAction: (() -> Unit)? = null,
    // cAmSX3's own wording where ARMSX3's string reads wrong for the cAm menu; else str(titleKey).
    val label: String? = null,
)

@Composable
fun NavigationDrawer(
    visible: Boolean,
    selected: AppRoute,
    onDismiss: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val scrimState = remember { MutableTransitionState(false) }
    val panelState = remember { MutableTransitionState(false) }
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(visible) {
        scrimState.targetState = visible
        panelState.targetState = visible
        // XMB Mode's row plays the console's chime the moment it is picked, so the XMB's sounds
        // are read from the firmware (and the theme) while the drawer opens, once per run
        if (visible && !com.armsx2.ui.xmb.XmbSounds.loaded()) {
            val theme = com.armsx2.ui.xmb.XmbTheme.entry()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                if (com.armsx2.ui.xmb.XmbFirmware.devFlash() != null) com.armsx2.ui.xmb.XmbTheme.apply(appContext, theme)
            }
        }
    }
    val exitConfirm = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visibleState = scrimState,
            enter = fadeIn(tween(210, easing = EaseOut)),
            exit = fadeOut(tween(250, easing = EaseIn)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.54f))
                    .clickable(onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visibleState = panelState,
            enter = slideInHorizontally(androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f)) { -it },
            exit = slideOutHorizontally(tween(220, easing = EaseIn)) { -it },
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            MenuPanel(selected, onNavigate, onDismiss, onExit = { exitConfirm.value = true })
        }        // Exit keeps its confirmation: quitting mid-session without one loses whatever is not
        // saved. Drawn over the whole screen rather than inside the drawer, and an overlay rather
        // than an AlertDialog, whose window a controller could not reach (no way to pick Cancel or
        // Exit).
        if (exitConfirm.value) {
            com.armsx2.ui.common.ConfirmOverlay(
                title = str("games.exit.title"),
                message = str("games.exit.message"),
                confirmLabel = str("games.toolbar.exit"),
                destructive = true,
                idPrefix = "drawer-exit",
                onConfirm = {
                    exitConfirm.value = false
                    MainActivityRuntime.exitApp()
                },
                onDismiss = { exitConfirm.value = false },
            )
        }
    }
}

/** The menu's panel: near-black, its right edge leaning like the cabinet's blades, one red line. */
@Composable
internal fun MenuPanel(selected: AppRoute, onNavigate: (AppRoute) -> Unit, onDismiss: () -> Unit, onExit: () -> Unit) {
    Box(
        Modifier
            .fillMaxHeight()
            .widthIn(min = 320.dp, max = 430.dp)
            .fillMaxWidth(0.52f)
            // The lean runs over the scrim, so taps there still belong to the panel.
            .pointerInput(Unit) { detectTapGestures { } }
            .drawBehind {
                val lean = size.height * LEAN
                val edge = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width - lean, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(edge, PanelInk)
                drawLine(CamRed, Offset(size.width, 0f), Offset(size.width - lean, size.height), strokeWidth = 3.dp.toPx())
            },
    ) { DrawerContent(selected, onNavigate, onDismiss, onExit) }
}

/**
 * cAmSX3 0.0.4: the menu (B on the cabinet), set as type: large leaning words, no icons and no
 * headings. What a cAm player uses sits up front. ARMSX3's PS3 tools (core settings, packages,
 * saves, patches, mods, trophies, online...) are all still here, folded under "Advanced"; it opens
 * by itself when one of them is the current screen.
 */@Composable
private fun DrawerContent(selected: AppRoute, onNavigate: (AppRoute) -> Unit, onDismiss: () -> Unit, onExit: () -> Unit) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val context = LocalContext.current
    val xmbEnabled = com.armsx2.ui.xmb.XmbMode.enabled.value

    val play = listOfNotNull(
        DrawerItem("games.section.library", AppRoute.Home, label = "Games"),
        // The app laid out as the console's XMB. Only while App settings > XMB Mode is on.
        if (xmbEnabled) DrawerItem("xmb.mode", onAction = { com.armsx2.ui.xmb.XmbMode.enter(); onDismiss() }) else null,
    )
    val setup = listOf(
        DrawerItem("action.appSettings", AppRoute.Settings(), label = "Settings"),
        DrawerItem("tab.controls", AppRoute.ControllerManager, label = "Controllers"),
        DrawerItem("games.overflow.setup", onAction = { MainActivityRuntime.reopenSetup(); onDismiss() }, label = "Game folders"),
        DrawerItem("setup.step.bios.title", AppRoute.BiosManager),
    )
    val advanced = listOf(
        DrawerItem("core.settings.title", AppRoute.CoreSettings),
        DrawerItem("action.launchGame", onAction = { MainActivityRuntime.promptLaunchGame(); onDismiss() }, label = "Launch a file"),
        DrawerItem("bios.boot.title", onAction = { MainActivityRuntime.startBios(); onDismiss() }),
        DrawerItem("packages.title", AppRoute.PackageInstaller),
        DrawerItem("savestate.title.loadManage", AppRoute.SaveManager()),
        DrawerItem("tab.patches", AppRoute.Settings(SettingsCategory.Patches)),
        DrawerItem("mods.library.title", AppRoute.ModLibrary),
        DrawerItem("underclock.title", AppRoute.Underclocking),
        DrawerItem("trophies.title", AppRoute.Trophies),
        DrawerItem("rpcn.screen.title", AppRoute.Rpcn),
        DrawerItem("friends.title", AppRoute.Friends),
        DrawerItem("remoteplay.title", AppRoute.RemotePlay),
    )
    val info = listOf(
        DrawerItem("news.title", AppRoute.News),
        DrawerItem("about.github", onAction = { openExternalUrl(context, GithubUrl); onDismiss() }),
        DrawerItem("about.title", AppRoute.About, label = "About"),
    )
    val exit = DrawerItem("games.toolbar.exit", onAction = onExit)

    // Settings and Patches share AppRoute.Settings: only the Patches row lights up on the Patches page.
    fun isOn(item: DrawerItem): Boolean {
        val d = item.destination ?: return false
        if (!sameDestination(selected, d)) return false
        if (d is AppRoute.Settings) {
            val onPatches = (selected as? AppRoute.Settings)?.category == SettingsCategory.Patches
            return (d.category == SettingsCategory.Patches) == onPatches
        }
        return true
    }

    val advancedOpen = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (advanced.any(::isOn)) advancedOpen.value = true

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    if (isLandscape) WindowInsetsSides.Bottom else WindowInsetsSides.Vertical,
                ),
            )
            .padding(top = 18.dp, bottom = 12.dp),
    ) {
        DrawerHeader()
        Spacer(Modifier.height(18.dp))

        play.forEach { DrawerRow(it, isOn(it), onNavigate = onNavigate) }
        setup.forEach { DrawerRow(it, isOn(it), onNavigate = onNavigate) }

        // Advanced: one row that folds the PS3 tools in and out.
        DrawerRowShell("drawer.advanced", selected = false, onClick = { advancedOpen.value = !advancedOpen.value }) {
            MenuWord("Advanced")
            Text(if (advancedOpen.value) "\u2212" else "+", color = Color.White, fontSize = 22.sp, style = Leaning)
        }
        AnimatedVisibility(advancedOpen.value) {
            Column(Modifier.padding(start = 18.dp)) {
                advanced.forEach { DrawerRow(it, isOn(it), compact = true, onNavigate = onNavigate) }
            }
        }

        Spacer(Modifier.height(10.dp))
        info.forEach { DrawerRow(it, isOn(it), compact = true, onNavigate = onNavigate) }
        DrawerRow(exit, false, compact = true, accent = ExitRed, onNavigate = onNavigate)
    }
}
/** The cabinet's wordmark and version, and whether the core is up. */
@Composable
private fun DrawerHeader() {
    Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row {
                Text("cAm", color = CamRed, fontSize = 26.sp, lineHeight = 28.sp, fontFamily = CamDisplay)
                Text("SX3", color = Color.White, fontSize = 26.sp, lineHeight = 28.sp, fontFamily = CamDisplay)
            }
            Text(
                "v${com.armsx2.BuildConfig.VERSION_NAME}",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 10.sp,
                letterSpacing = 1.sp,
            )
        }
        val ready = MainActivityRuntime.nativeReady.value
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(7.dp).background(
                    if (ready) Color(0xFF3DDC84) else Color(0xFFFFB020),
                    androidx.compose.foundation.shape.CircleShape,
                ),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (ready) "Ready" else "Starting…",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp,
                fontFamily = CamDisplay,
            )
        }
    }
}

@Composable
private fun DrawerRow(
    item: DrawerItem,
    selected: Boolean,
    onNavigate: (AppRoute) -> Unit,
    compact: Boolean = false,
    accent: Color? = null,
) {
    // Keyed by titleKey, NOT by the destination: Settings and Patches are both AppRoute.Settings,
    // and two rows sharing one controller id collapse into one (the other becomes unreachable by pad).
    DrawerRowShell(
        controllerId = "drawer.${item.titleKey}",
        selected = selected,
        compact = compact,
        onClick = { item.onAction?.invoke() ?: item.destination?.let(onNavigate) },
    ) { on -> MenuWord(item.label ?: str(item.titleKey), compact, if (on) null else accent) }
}

@Composable
private fun MenuWord(text: String, compact: Boolean = false, color: Color? = null) {
    Text(
        text.uppercase(),
        color = color ?: Color.White.copy(alpha = if (compact) 0.8f else 1f),
        fontSize = if (compact) 14.sp else 24.sp,
        lineHeight = if (compact) 18.sp else 28.sp,
        style = Leaning,
        maxLines = 1,
        softWrap = false,
    )
}

/**
 * One row. The pad's selection is a red slab that springs out from the left edge and nudges the
 * word along; the screen you are on carries a red tick. Under touch there is no selection to show.
 */
@Composable
private fun DrawerRowShell(
    controllerId: String,
    selected: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.RowScope.(Boolean) -> Unit,
) {
    val on = com.armsx2.ui.settings.SettingsControllerNav.isSelected(controllerId) && com.armsx2.ui.common.PadInput.active.value
    val reach by androidx.compose.animation.core.animateFloatAsState(
        if (on) 1f else 0f,
        androidx.compose.animation.core.spring(dampingRatio = 0.68f, stiffness = 700f),
        label = "menu-row",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .controllerFocusable(controllerId, RoundedCornerShape(0.dp), onConfirm = onClick, ring = false)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .drawBehind {
                val lean = size.height * LEAN
                if (reach > 0.01f) {
                    drawPath(slab(-lean, 0f, (size.width * 0.80f + lean) * reach, size.height, lean), CamRed)
                } else if (selected) {
                    drawPath(slab(10.dp.toPx(), size.height * 0.26f, 5.dp.toPx() + lean, size.height * 0.48f, lean * 0.5f), CamRed)
                }
            }
            .padding(start = 28.dp, end = 60.dp, top = if (compact) 6.dp else 5.dp, bottom = if (compact) 6.dp else 5.dp)
            .graphicsLayer { translationX = 12.dp.toPx() * reach },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) { content(on) }
}
private fun sameDestination(current: AppRoute, target: AppRoute): Boolean = when (target) {
    AppRoute.Home -> current is AppRoute.Home
    is AppRoute.Settings -> current is AppRoute.Settings
    is AppRoute.BiosManager -> current is AppRoute.BiosManager
    AppRoute.PackageInstaller -> current is AppRoute.PackageInstaller
    AppRoute.CoreSettings -> current is AppRoute.CoreSettings
    is AppRoute.SaveManager -> current is AppRoute.SaveManager
    AppRoute.ModLibrary -> current is AppRoute.ModLibrary
    AppRoute.Underclocking -> current is AppRoute.Underclocking
    AppRoute.ControllerManager -> current is AppRoute.ControllerManager
    AppRoute.TextureManager -> current is AppRoute.TextureManager
    AppRoute.Achievements -> current is AppRoute.Achievements
    AppRoute.Trophies -> current is AppRoute.Trophies
    AppRoute.Language -> current is AppRoute.Language
    AppRoute.News -> current is AppRoute.News
    AppRoute.Friends -> current is AppRoute.Friends
    AppRoute.Rpcn -> current is AppRoute.Rpcn
    AppRoute.RemotePlay -> current is AppRoute.RemotePlay
    // The licenses screen is a page of About, so the drawer keeps About lit there.
    AppRoute.About -> current is AppRoute.About || current is AppRoute.Licenses
    AppRoute.Licenses -> current is AppRoute.Licenses
}
