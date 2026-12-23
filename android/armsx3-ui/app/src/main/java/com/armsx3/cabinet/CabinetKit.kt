package com.armsx3.cabinet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp

/**
 * The cabinet's parts for every screen behind the home (0.0.5): the same slant, the same red slab for
 * "you are here", the same type. A row is a blade, a choice is a run of blades, a page is wiped in by
 * the slanted red front that changes the game on the LED wall.
 */

/** The menu panels, a shade above the cabinet's near-black. */
internal val PanelInk = Color(0xFF0E0E10)

/** What a slab leans at most: a tall card keeps its corners readable. */
private val MaxLean = 13.dp

private object BladeShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(slab(0f, 0f, size.width, size.height, density.leanOf(size.height)))
}

private fun Density.leanOf(height: Float) = minOf(height * LEAN, MaxLean.toPx())

/**
 * The blade in place of a rounded corner. The screens ported from ARMSX3 import these as
 * RoundedCornerShape, which leaves their code, and a merge from upstream, as it was; the radius they
 * ask for has no use here.
 */
@Suppress("UNUSED_PARAMETER", "FunctionName")
fun CabShape(size: Dp = 0.dp): Shape = BladeShape

@Suppress("UNUSED_PARAMETER", "FunctionName")
fun CabShape(percent: Int): Shape = BladeShape

/** True inside a row the pad is on: it is lying on red, so its controls turn white. */
internal val LocalLit = compositionLocalOf { false }

/** The pad's selection: a red slab that springs out from the left, a little larger than the control. */
@Composable
internal fun Modifier.focusSlab(lit: Boolean): Modifier {
    val reach by animateFloatAsState(if (lit) 1f else 0f, spring(dampingRatio = 0.70f, stiffness = 720f), label = "slab")
    // The XMB marks its own selection in white.
    val color = if (com.armsx2.ui.xmb.XmbMode.active.value) Color.White.copy(alpha = 0.28f) else CamRed
    return drawBehind {
        if (reach > 0.01f) {
            val out = 3.dp.toPx()
            val h = size.height + out * 2
            val lean = leanOf(h)
            drawPath(slab(-out, -out, ((size.width + out * 2) * reach).coerceAtLeast(lean * 2), h, lean), color)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pages

/**
 * A page change, as the LED wall does it: the new page is uncovered by a slanted front with a red
 * leading edge, from the side it comes from, and slides the last of the way in. [dir] is 1 for the
 * next page, -1 for the one before.
 */
@Composable
internal fun PageWipe(page: Any?, dir: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val front = remember(page) { Animatable(0f) }
    LaunchedEffect(page) { front.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
    Box(
        modifier.drawWithContent {
            val f = front.value
            if (f >= 1f) {
                drawContent()
                return@drawWithContent
            }
            val lean = size.height * LEAN
            val span = size.width + lean
            val x = if (dir >= 0) span * (1f - f) else span * f
            val shown = Path().apply {
                if (dir >= 0) {
                    moveTo(x, 0f); lineTo(size.width + lean, 0f); lineTo(size.width + lean, size.height); lineTo(x - lean, size.height)
                } else {
                    moveTo(-lean, 0f); lineTo(x, 0f); lineTo(x - lean, size.height); lineTo(-lean, size.height)
                }
                close()
            }
            clipPath(shown) { this@drawWithContent.drawContent() }
            val fade = 1f - f * f * f
            drawLine(CamRed.copy(alpha = 0.25f * fade), Offset(x, 0f), Offset(x - lean, size.height), 18.dp.toPx())
            drawLine(CamRed.copy(alpha = fade), Offset(x, 0f), Offset(x - lean, size.height), 4.dp.toPx())
        },
    ) {
        Box(Modifier.graphicsLayer { translationX = dir * 72.dp.toPx() * (1f - front.value) }) { content() }
    }
}

/** 1 or -1: which way page [index] lies from the last one shown, going the short way round the ends. */
@Composable
internal fun rememberPageDir(index: Int, count: Int): Int {
    val last = remember { intArrayOf(index, 1) }
    if (index != last[0]) {
        val d = index - last[0]
        last[1] = if (count > 2 && kotlin.math.abs(d) == count - 1) -kotlin.math.sign(d.toFloat()).toInt() else kotlin.math.sign(d.toFloat()).toInt()
        last[0] = index
    }
    return last[1]
}

/** The fixed height of a word in a rack, so a rack can centre one without measuring. */
internal val RackWordHeight = 40.dp

/**
 * A page's name in a rack of them. The current one grows, brightens and lies on the red slab while the
 * rack has the pad (or under touch); once the pad is in the page it keeps only a red tick.
 *
 * [mirrored] is the in-game menu's rack: its panel leans the other way, so the slab's left side
 * follows the panel's edge while its right side leans with the word.
 */
@Composable
internal fun RackWord(
    text: String,
    current: Boolean,
    slab: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 19.sp,
    mirrored: Boolean = false,
    start: Dp = 26.dp,
) {
    val reach by animateFloatAsState(if (current && slab) 1f else 0f, spring(dampingRatio = 0.68f, stiffness = 620f), label = "rack-slab")
    val grow by animateFloatAsState(if (current) 1f else 0f, spring(dampingRatio = 0.60f, stiffness = 480f), label = "rack-word")
    Row(
        modifier
            .fillMaxWidth()
            .height(RackWordHeight)
            .clickable(interactionSource = null, indication = null, role = Role.Tab, onClick = onTap)
            .drawBehind {
                val lean = size.height * LEAN
                if (reach > 0.01f) {
                    val w = size.width * reach
                    if (mirrored) {
                        drawPath(
                            Path().apply {
                                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - lean, size.height); lineTo(lean, size.height); close()
                            },
                            CamRed,
                        )
                    } else {
                        drawPath(slab(-lean, 0f, w + lean, size.height, lean), CamRed)
                    }
                } else if (current) {
                    drawPath(slab(start.toPx() - 14.dp.toPx(), size.height * 0.28f, 5.dp.toPx() + lean * 0.5f, size.height * 0.44f, lean * 0.5f), CamRed)
                }
            }
            .padding(start = start, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(),
            color = lerp(Color.White.copy(alpha = 0.46f), Color.White, grow.coerceIn(0f, 1f)),
            // A long name is set smaller, so it stays on its slab.
            fontSize = fontSize * (13.5f / text.length).coerceIn(0.66f, 1f),
            style = Leaning,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            modifier = Modifier.graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0.5f)
                val s = 1f + 0.10f * grow
                scaleX = s
                scaleY = s
                translationX = 8.dp.toPx() * reach
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Rows

/**
 * A setting: one blade. Name, a dim line under it, the control on the right or below. [modifier] carries
 * the caller's controllerFocusable; [id] is the same id, for the row to know it is lit.
 */
@Composable
internal fun CabRow(
    label: String,
    modifier: Modifier = Modifier,
    id: String? = null,
    description: String? = null,
    descriptionLines: Int = 2,
    notDefault: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val lit = isLit(id)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var cut by remember(description) { mutableStateOf(false) }
    CompositionLocalProvider(LocalLit provides lit, LocalContentColor provides Color.White) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .then(modifier)
                .drawBehind {
                    // The blade itself is a breath of light; under the pad the red slab is the blade.
                    if (!lit) drawPath(slab(0f, 0f, size.width, size.height, leanOf(size.height)), Color.White.copy(alpha = if (pressed) 0.12f else 0.045f))
                }
                .then(
                    if (onClick == null) Modifier
                    else Modifier.clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
                )
                .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                .padding(start = 20.dp, end = 20.dp, top = 9.dp, bottom = 9.dp),
        ) {
            Row(Modifier.defaultMinSize(minHeight = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Changed from the shipped value: a red mark, where a whole line used to say it.
                        if (notDefault) {
                            Box(
                                Modifier.padding(end = 8.dp).size(9.dp, 13.dp).drawBehind {
                                    drawPath(slab(0f, 0f, size.width, size.height, size.height * 0.3f), if (lit) Color.White else CamRed)
                                }.semantics { stateDescription = com.armsx2.i18n.I18n.get("settings.notDefault") },
                            )
                        }
                        Text(label, fontSize = 16.sp, lineHeight = 20.sp, fontFamily = CamDisplay, color = Color.White, modifier = Modifier.weight(1f, fill = false))
                        // The whole text only needs a way in where the row cuts it. Square opens it anyway.
                        if (description != null) com.armsx2.ui.settings.InfoHint(label, description, glyph = cut)
                    }
                    if (!description.isNullOrBlank()) {
                        Text(
                            description,
                            color = Color.White.copy(alpha = if (lit) 0.88f else 0.52f),
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            maxLines = descriptionLines,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { cut = it.hasVisualOverflow },
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                if (trailing != null) {
                    Spacer(Modifier.width(14.dp))
                    trailing()
                }
            }
            below?.invoke(this)
        }
    }
}

@Composable
internal fun isLit(id: String?): Boolean =
    id != null && com.armsx2.ui.settings.SettingsControllerNav.isSelected(id) && com.armsx2.ui.common.PadInput.active.value

/** A row's value, as type. */
@Composable
internal fun RowValue(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 16.sp,
        style = Leaning,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** A part of a page: leaning, with a line running off to the right. */
@Composable
internal fun CabHeading(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    val lit = LocalLit.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), color = Color.White, fontSize = 19.sp, lineHeight = 24.sp, style = Leaning)
        Box(
            Modifier.padding(start = 14.dp, end = if (trailing != null) 14.dp else 0.dp).weight(1f).height(4.dp).drawBehind {
                val lean = size.height * 0.6f
                val head = 26.dp.toPx()
                drawPath(slab(0f, 0f, head, size.height, lean), if (lit) Color.White else CamRed)
                drawPath(slab(head + 2.dp.toPx(), size.height * 0.4f, (size.width - head).coerceAtLeast(1f), size.height * 0.25f, 0f), Color.White.copy(alpha = if (lit) 0.5f else 0.12f))
            },
        )
        trailing?.invoke()
    }
}

// ---------------------------------------------------------------------------------------------
// Controls

/** On is red; on a lit row, which is red already, on is white. */
@Composable
fun CabSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val lit = LocalLit.current
    val on by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.66f, stiffness = 700f), label = "switch")
    Box(
        modifier
            .size(52.dp, 24.dp)
            .semantics { role = Role.Switch }
            .then(
                if (onCheckedChange == null) Modifier
                else Modifier.clickable(interactionSource = null, indication = null, enabled = enabled) { onCheckedChange(!checked) },
            )
            .drawBehind {
                val o = on.coerceIn(0f, 1f)
                val lean = size.height * 0.30f
                val off = if (lit) Color.Black.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.13f)
                drawPath(slab(0f, 0f, size.width, size.height, lean), lerp(off, if (lit) Color.White else CamRed, o))
                val gap = 3.dp.toPx()
                val h = size.height - gap * 2
                val w = size.width * 0.46f
                val x = gap + (size.width - w - gap * 2) * on
                val thumb = lerp(Color.White.copy(alpha = if (lit) 0.9f else 0.6f), if (lit) CamRed else Color.White, o)
                drawPath(slab(x, gap, w, h, h * 0.30f), thumb)
            }
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
    )
}

/** One of a run of choices. */
@Composable
internal fun CabChoice(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, pad: Dp = 15.dp) {
    val lit = LocalLit.current
    val on by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 700f), label = "choice")
    Box(
        modifier
            .defaultMinSize(minWidth = 46.dp, minHeight = 32.dp)
            .drawBehind {
                val o = on.coerceIn(0f, 1f)
                val off = if (lit) Color.Black.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.09f)
                drawPath(slab(0f, 0f, size.width, size.height, size.height * 0.22f), lerp(off, if (lit) Color.White else CamRed, o))
            }
            .clickable(interactionSource = null, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = pad, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = when {
                selected && lit -> CamRed
                selected -> Color.White
                else -> Color.White.copy(alpha = if (lit) 0.92f else 0.66f)
            },
            fontSize = 13.5.sp,
            lineHeight = 17.sp,
            fontFamily = CamDisplay,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The whole run, wrapping, so no choice is ever off the edge. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CabChoices(options: List<String>, selectedIndex: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    // Side by side the slants already leave an even gap, so the blades need none of their own.
    FlowRow(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        options.forEachIndexed { i, option -> CabChoice(option, i == selectedIndex, { onChange(i) }) }
    }
}

/** Few and short enough to sit on the row's own line. */
internal fun choicesFitInline(label: String, options: List<String>): Boolean =
    options.size <= 5 && options.sumOf { it.length + 4 } + label.length <= 52 && options.sumOf { it.length + 4 } <= 34

// ---------------------------------------------------------------------------------------------
// Buttons. The same signatures as Material's, for the screens that import them in Material's place.

@Composable
private fun BladeButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    fill: Float,
    contentPadding: PaddingValues,
    accent: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Screens the pad walks by Compose focus (dialogs, setup) have no slab behind the control.
    val focused = interaction.collectIsFocusedAsState().value && com.armsx2.ui.common.PadInput.active.value
    val inverted = accent && focused
    CompositionLocalProvider(LocalContentColor provides (if (inverted) CamRed else Color.White).copy(alpha = if (enabled) 1f else 0.4f)) {
        ProvideTextStyle(TextStyle(fontFamily = CamDisplay, fontSize = 14.sp, lineHeight = 18.sp, color = LocalContentColor.current)) {
            Row(
                modifier
                    .drawBehind {
                        drawPath(
                            slab(0f, 0f, size.width, size.height, size.height * 0.22f),
                            when {
                                inverted -> Color.White
                                pressed || focused || (accent && enabled) -> CamRed
                                else -> Color.White.copy(alpha = if (enabled) fill else fill * 0.5f)
                            },
                        )
                    }
                    .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                    .defaultMinSize(minWidth = 58.dp, minHeight = 38.dp)
                    .padding(contentPadding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp)

@Suppress("UNUSED_PARAMETER")
@Composable
fun CabButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: Any? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonPadding,
    /** The one button a screen wants pressed. */
    accent: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = BladeButton(onClick, modifier, enabled, 0.20f, contentPadding, accent, content)

@Suppress("UNUSED_PARAMETER")
@Composable
fun CabOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: Any? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonPadding,
    content: @Composable RowScope.() -> Unit,
) = BladeButton(onClick, modifier, enabled, 0.12f, contentPadding, content = content)

@Suppress("UNUSED_PARAMETER")
@Composable
fun CabTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: Any? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) = BladeButton(onClick, modifier, enabled, 0.07f, contentPadding, content = content)

/** A tap that shows nothing of its own, for a control drawn by its state. */
internal fun Modifier.quietClick(onClick: () -> Unit): Modifier = composed { clickable(interactionSource = null, indication = null, onClick = onClick) }

// ---------------------------------------------------------------------------------------------
// Material's Surface and FilterChip, for the same screens.

/** What a card's colour means here: a neutral card is a breath of light, a chosen one is red. */
private fun bladeFill(color: Color, border: BorderStroke?): Color {
    if (color.alpha == 0f) return Color.Transparent
    val edge = (border?.brush as? androidx.compose.ui.graphics.SolidColor)?.value
    if (edge != null && edge.isRed() && edge.alpha > 0.5f) return CamRed.copy(alpha = 0.85f)
    return if (color.isNeutral()) Color.White.copy(alpha = 0.055f) else color
}

private fun Color.isNeutral(): Boolean {
    val hi = maxOf(red, green, blue)
    return hi - minOf(red, green, blue) < 0.16f && hi < 0.45f
}

private fun Color.isRed(): Boolean = red > 0.6f && green < 0.35f && blue < 0.35f

/** Room for the slant in a full-width card, whose text was set for a rounded corner. */
private fun Modifier.slantPadding(): Modifier = layout { measurable, constraints ->
    val wide = constraints.minWidth == constraints.maxWidth && constraints.maxWidth > 260.dp.roundToPx()
    val pad = if (wide) 9.dp.roundToPx() else 0
    val placed = measurable.measure(constraints.offset(horizontal = -pad * 2))
    layout(placed.width + pad * 2, placed.height) { placed.place(pad, 0) }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun CabSurface(
    modifier: Modifier = Modifier,
    shape: Shape = BladeShape,
    color: Color = Color(0xFF121212),
    contentColor: Color = Color.White,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val fill = bladeFill(color, border)
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(modifier.clip(shape).background(fill).slantPadding(), propagateMinConstraints = true) { content() }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun CabSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = BladeShape,
    color: Color = Color(0xFF121212),
    contentColor: Color = Color.White,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val fill = bladeFill(color, border)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused = interaction.collectIsFocusedAsState().value && com.armsx2.ui.common.PadInput.active.value
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier
                .clip(shape)
                .background(if (focused) CamRed else if (pressed) Color.White.copy(alpha = 0.14f) else fill)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
                .slantPadding(),
            propagateMinConstraints = true,
        ) { content() }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun CabFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    colors: Any? = null,
) {
    CompositionLocalProvider(LocalContentColor provides Color.White.copy(alpha = if (selected) 1f else 0.66f)) {
        ProvideTextStyle(TextStyle(fontFamily = CamDisplay, fontSize = 13.5.sp, color = LocalContentColor.current)) {
            Box(
                modifier
                    .defaultMinSize(minWidth = 46.dp, minHeight = 32.dp)
                    .drawBehind {
                        drawPath(slab(0f, 0f, size.width, size.height, size.height * 0.22f), if (selected) CamRed else Color.White.copy(alpha = 0.09f))
                    }
                    .clickable(interactionSource = null, indication = null, enabled = enabled, onClick = onClick)
                    .padding(horizontal = 15.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { label() }
        }
    }
}

/** A step back or on beside a row's value; the pad has Left and Right for it. */
@Composable
internal fun StepMark(glyph: String, onClick: () -> Unit) {
    Text(
        glyph,
        color = Color.White.copy(alpha = 0.55f),
        fontSize = 22.sp,
        lineHeight = 22.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = onClick).padding(horizontal = 11.dp),
    )
}

/** A text field cut like everything else: a faint blade, edged red while typing in it. */
@Composable
internal fun CabField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
) = androidx.compose.material3.OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    label = label,
    placeholder = placeholder,
    trailingIcon = trailingIcon,
    supportingText = supportingText,
    isError = isError,
    visualTransformation = visualTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = singleLine,
    maxLines = maxLines,
    minLines = minLines,
    shape = CabShape(12.dp),
    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        cursorColor = CamRed,
        focusedBorderColor = CamRed,
        unfocusedBorderColor = Color.Transparent,
        disabledBorderColor = Color.Transparent,
        focusedLabelColor = Color.White,
        unfocusedLabelColor = Color.White.copy(alpha = 0.55f),
        focusedContainerColor = Color.White.copy(alpha = 0.09f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.07f),
        disabledContainerColor = Color.White.copy(alpha = 0.03f),
    ),
)