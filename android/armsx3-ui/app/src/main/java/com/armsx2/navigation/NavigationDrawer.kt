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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.i18n.I18n
import com.armsx2.i18n.str
import com.armsx2.ui.common.ArmsLogo
import com.armsx2.ui.common.StatusChip
import com.armsx2.ui.settings.controllerFocusable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.armsx3.cabinet.CamDisplay
import com.armsx3.cabinet.CamRed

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
    val glyph: Glyph,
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
            enter = slideInHorizontally(tween(320, easing = EaseOut)) { -it },
            exit = slideOutHorizontally(tween(220, easing = EaseIn)) { -it },
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            // cAmSX3 0.0.4: the cabinet's panel. Near-black, square, one thin Namco red edge.
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(min = 280.dp, max = 330.dp)
                    .fillMaxWidth(0.40f)
                    .drawBehind {
                        val w = 2.dp.toPx()
                        drawRect(CamRed.copy(alpha = 0.85f), topLeft = Offset(size.width - w, 0f), size = Size(w, size.height))
                    },
                shape = RoundedCornerShape(0.dp),
                color = PanelInk,
                shadowElevation = 18.dp,
            ) {
                DrawerContent(selected, onNavigate, onDismiss, onExit = { exitConfirm.value = true })
            }
        }
        // Exit keeps its confirmation: quitting mid-session without one loses whatever is not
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

/**
 * cAmSX3 0.0.4: the menu (B on the cabinet). What a cAm player uses sits up front: the games,
 * settings, controls, the game folders and the firmware. ARMSX3's PS3 tools (core settings,
 * packages, saves, patches, mods, trophies, online...) are all still here, folded under
 * "Advanced" so they don't crowd the list; it opens by itself when one of them is the current
 * screen. Flat line glyphs, Russo One, Namco red as the only accent.
 */
@Composable
private fun DrawerContent(selected: AppRoute, onNavigate: (AppRoute) -> Unit, onDismiss: () -> Unit, onExit: () -> Unit) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val context = LocalContext.current
    val xmbEnabled = com.armsx2.ui.xmb.XmbMode.enabled.value

    val play = listOfNotNull(
        DrawerItem("games.section.library", Glyph.Games, AppRoute.Home, label = "Games"),
        // The app laid out as the console's XMB. Only while App settings > XMB Mode is on.
        if (xmbEnabled) DrawerItem("xmb.mode", Glyph.Wave, onAction = { com.armsx2.ui.xmb.XmbMode.enter(); onDismiss() }) else null,
    )
    val setup = listOf(
        DrawerItem("action.appSettings", Glyph.Settings, AppRoute.Settings(), label = "Settings"),
        DrawerItem("tab.controls", Glyph.Pad, AppRoute.ControllerManager, label = "Controllers"),
        DrawerItem("games.overflow.setup", Glyph.Folder, onAction = { MainActivityRuntime.reopenSetup(); onDismiss() }, label = "Game folders"),
        DrawerItem("setup.step.bios.title", Glyph.Disc, AppRoute.BiosManager),
    )
    val advanced = listOf(
        DrawerItem("core.settings.title", Glyph.Dot, AppRoute.CoreSettings),
        DrawerItem("action.launchGame", Glyph.Dot, onAction = { MainActivityRuntime.promptLaunchGame(); onDismiss() }, label = "Launch a file"),
        DrawerItem("bios.boot.title", Glyph.Dot, onAction = { MainActivityRuntime.startBios(); onDismiss() }),
        DrawerItem("packages.title", Glyph.Dot, AppRoute.PackageInstaller),
        DrawerItem("savestate.title.loadManage", Glyph.Dot, AppRoute.SaveManager()),
        DrawerItem("tab.patches", Glyph.Dot, AppRoute.Settings(SettingsCategory.Patches)),
        DrawerItem("mods.library.title", Glyph.Dot, AppRoute.ModLibrary),
        DrawerItem("underclock.title", Glyph.Dot, AppRoute.Underclocking),
        DrawerItem("trophies.title", Glyph.Dot, AppRoute.Trophies),
        DrawerItem("rpcn.screen.title", Glyph.Dot, AppRoute.Rpcn),
        DrawerItem("friends.title", Glyph.Dot, AppRoute.Friends),
        DrawerItem("remoteplay.title", Glyph.Dot, AppRoute.RemotePlay),
    )
    val info = listOf(
        DrawerItem("news.title", Glyph.News, AppRoute.News),
        DrawerItem("about.github", Glyph.Link, onAction = { openExternalUrl(context, GithubUrl); onDismiss() }),
        DrawerItem("about.title", Glyph.Info, AppRoute.About, label = "About"),
    )
    val exit = DrawerItem("games.toolbar.exit", Glyph.Power, onAction = onExit)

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
            .padding(start = 10.dp, end = 14.dp, top = 18.dp, bottom = 12.dp),
    ) {
        DrawerHeader()
        Spacer(Modifier.height(18.dp))

        DrawerSection("Play")
        play.forEach { DrawerRow(it, isOn(it), onNavigate = onNavigate) }

        DrawerSection("Set up")
        setup.forEach { DrawerRow(it, isOn(it), onNavigate = onNavigate) }

        // Advanced: one row that folds the PS3 tools in and out.
        val toggle = { advancedOpen.value = !advancedOpen.value }
        DrawerRowShell(
            controllerId = "drawer.advanced",
            selected = false,
            onClick = toggle,
        ) { color ->
            LineGlyph(Glyph.More, color)
            Text("Advanced", color = color, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                if (advancedOpen.value) "−" else "+",
                color = if (advancedOpen.value) CamRed else color.copy(alpha = 0.6f),
                fontSize = 20.sp,
                fontFamily = CamDisplay,
            )
        }
        AnimatedVisibility(advancedOpen.value) {
            Column(Modifier.padding(start = 14.dp)) {
                advanced.forEach { DrawerRow(it, isOn(it), compact = true, onNavigate = onNavigate) }
            }
        }

        DrawerSection("Info")
        info.forEach { DrawerRow(it, isOn(it), onNavigate = onNavigate) }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        Spacer(Modifier.height(6.dp))
        DrawerRow(exit, false, accent = ExitRed, onNavigate = onNavigate)

        Spacer(Modifier.height(14.dp))
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DrawerHint("A", "Select")
            DrawerHint("B", "Close")
        }
    }
}

/** The cabinet's wordmark and version, and whether the core is up. */
@Composable
private fun DrawerHeader() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun DrawerSection(title: String) {
    Text(
        title.uppercase(),
        color = CamRed,
        fontSize = 11.sp,
        fontFamily = CamDisplay,
        letterSpacing = 1.8.sp,
        modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun DrawerHint(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(key, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(5.dp))
        Text(label, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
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
    ) { color ->
        val c = accent ?: color
        if (item.glyph == Glyph.Wave) {
            Box(Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) {
                com.armsx2.ui.xmb.XmbWaveIcon(Modifier.size(22.dp))
            }
        } else {
            LineGlyph(item.glyph, if (selected) CamRed else c, small = compact)
        }
        Text(
            item.label ?: str(item.titleKey),
            color = c,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
    }
}

/** One row: a red bar and a faint plate when it is the current screen. */
@Composable
private fun DrawerRowShell(
    controllerId: String,
    selected: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.RowScope.(Color) -> Unit,
) {
    val color = if (selected) Color.White else Color.White.copy(alpha = 0.78f)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
            .controllerFocusable(controllerId, RoundedCornerShape(6.dp), onConfirm = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) Color.White.copy(alpha = 0.07f) else Color.Transparent,
    ) {
        Row(
            modifier = Modifier
                .drawBehind {
                    if (selected) {
                        val w = 3.dp.toPx()
                        val inset = size.height * 0.22f
                        drawRect(CamRed, topLeft = Offset(0f, inset), size = Size(w, size.height - inset * 2))
                    }
                }
                .padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) { content(color) }
    }
}

/** Flat line glyphs for the menu, drawn rather than emoji: they take the row's colour. */
private enum class Glyph { Games, Wave, Settings, Pad, Folder, Disc, More, Dot, News, Link, Info, Power }

@Composable
private fun LineGlyph(glyph: Glyph, color: Color, small: Boolean = false) {
    val box = if (small) 18.dp else 22.dp
    androidx.compose.foundation.Canvas(Modifier.width(26.dp).height(box)) {
        val s = size.height
        val ox = (size.width - s) / 2f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        fun p(x: Float, y: Float) = Offset(ox + x * s, y * s)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, p(x1, y1), p(x2, y2), strokeWidth = stroke.width, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        when (glyph) {
            Glyph.Games -> {
                // Arcade stick: a ball top on a shaft, on a base.
                drawCircle(color, radius = s * 0.17f, center = p(0.5f, 0.26f), style = stroke)
                line(0.5f, 0.43f, 0.5f, 0.68f)
                drawRoundRect(color, topLeft = p(0.1f, 0.68f), size = Size(s * 0.8f, s * 0.22f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.06f), style = stroke)
            }
            Glyph.Settings -> {
                // Three sliders.
                for ((i, k) in listOf(0.3f, 0.7f, 0.45f).withIndex()) {
                    val y = 0.22f + i * 0.28f
                    line(0.08f, y, 0.92f, y)
                    drawCircle(color, radius = s * 0.09f, center = p(k, y))
                }
            }
            Glyph.Pad -> {
                drawRoundRect(color, topLeft = p(0.04f, 0.26f), size = Size(s * 0.92f, s * 0.5f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.22f), style = stroke)
                line(0.22f, 0.51f, 0.40f, 0.51f)
                line(0.31f, 0.42f, 0.31f, 0.60f)
                drawCircle(color, radius = s * 0.05f, center = p(0.66f, 0.45f))
                drawCircle(color, radius = s * 0.05f, center = p(0.77f, 0.57f))
            }
            Glyph.Folder -> {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(ox + 0.06f * s, 0.84f * s)
                    lineTo(ox + 0.06f * s, 0.18f * s)
                    lineTo(ox + 0.38f * s, 0.18f * s)
                    lineTo(ox + 0.48f * s, 0.30f * s)
                    lineTo(ox + 0.94f * s, 0.30f * s)
                    lineTo(ox + 0.94f * s, 0.84f * s)
                    close()
                }
                drawPath(path, color, style = stroke)
            }
            Glyph.Disc -> {
                drawCircle(color, radius = s * 0.42f, center = p(0.5f, 0.5f), style = stroke)
                drawCircle(color, radius = s * 0.10f, center = p(0.5f, 0.5f), style = stroke)
            }
            Glyph.More -> {
                for (x in listOf(0.2f, 0.5f, 0.8f)) drawCircle(color, radius = s * 0.08f, center = p(x, 0.5f))
            }
            Glyph.Dot -> drawRect(color.copy(alpha = 0.6f), topLeft = p(0.42f, 0.42f), size = Size(s * 0.16f, s * 0.16f))
            Glyph.News -> {
                drawRoundRect(color, topLeft = p(0.1f, 0.12f), size = Size(s * 0.8f, s * 0.76f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.08f), style = stroke)
                line(0.26f, 0.34f, 0.74f, 0.34f)
                line(0.26f, 0.5f, 0.74f, 0.5f)
                line(0.26f, 0.66f, 0.56f, 0.66f)
            }
            Glyph.Link -> {
                // Two linked rings.
                drawRoundRect(color, topLeft = p(0.04f, 0.32f), size = Size(s * 0.5f, s * 0.36f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.18f), style = stroke)
                drawRoundRect(color, topLeft = p(0.46f, 0.32f), size = Size(s * 0.5f, s * 0.36f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.18f), style = stroke)
            }
            Glyph.Info -> {
                drawCircle(color, radius = s * 0.42f, center = p(0.5f, 0.5f), style = stroke)
                drawCircle(color, radius = s * 0.04f, center = p(0.5f, 0.3f))
                line(0.5f, 0.45f, 0.5f, 0.72f)
            }
            Glyph.Power -> {
                drawArc(color, startAngle = -60f, sweepAngle = 300f, useCenter = false,
                    topLeft = p(0.12f, 0.14f), size = Size(s * 0.76f, s * 0.76f), style = stroke)
                line(0.5f, 0.06f, 0.5f, 0.46f)
            }
            Glyph.Wave -> Unit
        }
    }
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
