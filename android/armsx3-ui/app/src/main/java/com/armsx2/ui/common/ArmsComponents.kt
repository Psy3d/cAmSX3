package com.armsx2.ui.common

import android.content.res.Configuration

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import com.armsx3.cabinet.CabShape as RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import com.armsx3.cabinet.CabOutlinedButton as OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.R
import com.armsx2.ui.theme.ArmsBlue
import com.armsx2.ui.theme.ArmsCyan
import com.armsx2.ui.settings.controllerFocusable
import androidx.compose.ui.draw.drawBehind
import com.armsx3.cabinet.CamRed
import com.armsx3.cabinet.LEAN
import com.armsx3.cabinet.LedMarquee
import com.armsx3.cabinet.MarqueeHeight
import com.armsx3.cabinet.slab

@Composable
fun ArmsBackdrop(
    backgroundLayer: (@Composable BoxScope.() -> Unit)? = null,
    // Lays out as if the phone's keyboard were down: XMB mode's keyboard floats over the XMB,
    // which keeps its size behind it.
    ignoreIme: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val safeSides = if (isLandscape) {
        WindowInsetsSides.Bottom
    } else {
        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.background,
        contentColor = colors.onBackground,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            // A full-bleed wallpaper layer (library video/image background) that
            // deliberately ignores the safe-area insets, so it reaches every screen
            // edge — including behind the gesture bar. Kept OUT of the inset-padded
            // content Box below; otherwise it stops short of the bottom edge and the
            // exposed strip reads as a bar (most visibly in landscape).
            if (backgroundLayer != null) {
                Box(modifier = Modifier.fillMaxSize(), content = backgroundLayer)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        (if (ignoreIme) WindowInsets.systemBars.union(WindowInsets.displayCutout) else WindowInsets.safeDrawing)
                            .only(safeSides),
                    ),
                content = content,
            )
        }
    }
}

@Composable
fun ArmsLogo(modifier: Modifier = Modifier, showWordmark: Boolean = true, iconSize: Dp = 42.dp) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        // cAmSX3: the flat app icon (as on About; the metal one is for the launcher only, user rule),
        // in its rounded square, and the red/white wordmark.
        Image(
            painter = painterResource(id = R.drawable.ic_camsx3_icon),
            contentDescription = "cAmSX3",
            modifier = Modifier.size(iconSize).clip(RoundedCornerShape(iconSize * 0.23f)),
        )
        if (showWordmark) {
            Spacer(Modifier.width(12.dp))
            Text("cAm", color = com.armsx2.ui.theme.NamcoRed, style = MaterialTheme.typography.titleLarge, fontSize = 22.sp)
            Text("SX3", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge, fontSize = 22.sp)
        }
    }
}

@Composable
fun ArmsTopBar(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    horizontalPadding: Dp = 8.dp,
    // When true the bar hugs the BOTTOM of the screen (library toolbar setting): it
    // takes the navigation-bar inset instead of the status-bar inset, but keeps the
    // exact same rounded-pill shape so the top and bottom placements look identical.
    bottomEdge: Boolean = false,
) {
    val statusBarPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Also clear a top/centre display cutout (punch-hole camera). In portrait on a tall panel the
    // status bar can be hidden or shorter than the camera, so statusBars alone leaves the pill riding
    // up under the lens; take the larger of the two so the top bar always sits clear of it.
    // (#Isshin — S24 Ultra portrait.) Landscape/no-cutout devices see no change (cutout top is 0).
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val topInset = maxOf(statusBarPadding, cutoutTop)
    val custom = com.armsx2.ui.theme.LibraryChromePreferences.barColor.value.takeIf { it != 0 }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = if (bottomEdge) 4.dp else topInset, bottom = if (bottomEdge) navBarPadding else 0.dp),
    ) {
        // The title in lamps, right across the screen; the buttons are blades cut out of them.
        Box(Modifier.fillMaxWidth().height(MarqueeHeight)) {
            LedMarquee(title, Modifier.fillMaxSize(), start = if (leading != null) 78.dp else 20.dp, end = 160.dp)
            if (custom != null) Box(Modifier.fillMaxSize().background(Color(custom).copy(alpha = 0.35f)))
            Row(
                Modifier.fillMaxSize().padding(horizontal = horizontalPadding + 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.invoke()
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(CamRed))
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 9.dp, bottom = 3.dp),
            )
        }
    }
}

/** A group of rows. Flat: the rows are blades, and a card around them was one frame too many. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
        Box(modifier.padding(contentPadding * 0.5f)) { content() }
    }
}
@Composable
fun RoundAction(
    glyph: String,
    description: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    framed: Boolean = true,
    buttonSize: Dp = 42.dp,
    buttonShape: Shape = CircleShape,
    subtleFrame: Boolean = false,
    glyphColor: Color? = null,
    /** Register this action with the controller-nav registry under this id so a pad can reach it.
     *  Opt-in (null = today's touch-only behaviour): these live in top bars, and registering every
     *  one of them app-wide would reshuffle the nav order of screens that are already tuned. */
    controllerId: String? = null,
) {
    // A circle's side is kept as the height; a blade is wider than it is tall.
    val lit = controllerId != null && com.armsx3.cabinet.isLit(controllerId)
    Box(
        Modifier
            .then(if (controllerId != null) Modifier.controllerFocusable(controllerId, onConfirm = onClick, ring = false) else Modifier)
            .size(buttonSize * 1.15f, buttonSize * 0.88f)
            .semantics { contentDescription = description }
            .drawBehind {
                val fill = when {
                    lit || selected -> CamRed
                    framed -> Color(0xFF1D1D21)
                    else -> Color.Transparent
                }
                drawPath(slab(0f, 0f, size.width, size.height, size.height * LEAN), fill)
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            // Arrows and symbols carry no descender, so their ink reads low in a centred box.
            modifier = Modifier.offset(y = (-1.5).dp),
            text = glyph,
            color = glyphColor ?: Color.White,
            fontSize = when {
                glyph.length >= 3 -> 13.sp
                glyph.length == 2 -> 18.sp
                else -> 22.sp
            },
            fontWeight = FontWeight.Bold,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

@Composable
fun SectionTitle(title: String, detail: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = 14.dp, top = 6.dp, end = 6.dp)) {
        com.armsx3.cabinet.CabHeading(title)
        if (!detail.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(detail, fontSize = 13.sp, lineHeight = 17.sp, color = Color.White.copy(alpha = 0.55f))
        }
    }
}
@Composable
fun StatusChip(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFamily = com.armsx3.cabinet.CamDisplay,
        modifier = Modifier
            .drawBehind { drawPath(slab(0f, 0f, size.width, size.height, size.height * LEAN), color.copy(alpha = 0.34f)) }
            .padding(horizontal = 11.dp, vertical = 4.dp),
    )
}

/** Tappable search bar — deliberately NOT an editable TextField, so it never summons the Android
 *  system IME. Tapping it (or the controller's A on the Search zone) opens the app's own D-pad +
 *  touch keyboard (LibraryKeyboard), which owns and edits the query. Shows the current query, or
 *  the placeholder when empty; mirrors the old field's look (rounded, leading ⌕, selected border). */
@Composable
fun SearchField(
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    selected: Boolean = false,
    // Shown as a ✕ while there is a search, to end it in one tap.
    onClear: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("⌕", fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            Text(
                text = value.ifEmpty { placeholder },
                color = if (value.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onClear != null && value.isNotEmpty()) {
                val clearLabel = com.armsx2.i18n.str("games.search.clear")
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClear)
                        .semantics { contentDescription = clearLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ArmsLogo(showWordmark = false)
            Spacer(Modifier.height(18.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(18.dp))
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
