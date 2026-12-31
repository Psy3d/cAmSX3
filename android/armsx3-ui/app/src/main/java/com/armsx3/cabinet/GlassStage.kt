package com.armsx3.cabinet

import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.GameInfo

/**
 * The LED wall home screen: the room ([GlassWall]) with the names and buttons over it. Everything is laid out on a
 * screen 457 dp high, 480 on 4:3, and scaled to the real one, so the texts stay where the room expects them.
 */
@RequiresApi(33)
@Composable
internal fun GlassStage(
    section: CabinetSection,
    sections: List<CabinetSection>,
    games: List<GameInfo>,
    index: Int,
    dir: Int,
    pull: Animatable<Float, AnimationVector1D>,
    onOpenGameSettings: (GameInfo) -> Unit,
    empty: @Composable () -> Unit,
    hints: @Composable () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
    val compact = maxWidth / maxHeight < 1.6f
    val plan = if (compact) GlassPlan.Tall else GlassPlan.Wide
    val unit = constraints.maxHeight / plan.height
    val width = constraints.maxWidth / unit
    CompositionLocalProvider(LocalDensity provides Density(unit, 1f)) {
        val room = rememberGlassRoom(section, games, index, dir, pull, unit)
        val selected = games.getOrNull(index)
        GlassWall(room, plan, Modifier.fillMaxSize())

        // One touch area for the whole room: a capsule selects or starts its game, the rest starts the selection.
        val now by rememberUpdatedState(Triple(games, index, onOpenGameSettings))
        Box(
            Modifier.fillMaxSize()
                .swipeGames(index, games.size, pull, CabinetState::swipeTo)
                .pointerInput(plan, unit, width) {
                    fun under(p: androidx.compose.ui.geometry.Offset) = room.rack(plan, width).hit(p.x / unit, p.y / unit, plan, width, room.cam, room.lean)
                    detectTapGestures(
                        onTap = { p ->
                            val (list, at) = now
                            val i = under(p)
                            if (i in list.indices && i != at) CabinetState.swipeTo(i) else list.getOrNull(at)?.let(CabinetState::play)
                        },
                        onLongPress = { p -> now.first.getOrNull(under(p))?.let(now.third) },
                    )
                },
        )

        if (compact) {
            Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 14.dp).height(26.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassLogo()
                Spacer(Modifier.weight(1f))
                BatteryLabel(short = true)
            }
            Box(Modifier.fillMaxWidth().padding(top = 42.dp), contentAlignment = Alignment.Center) { GlassTabs(section, sections) }
        } else {
            Box(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 12.dp).height(30.dp)) {
                Box(Modifier.align(Alignment.CenterStart)) { GlassLogo() }
                Box(Modifier.align(Alignment.Center)) { GlassTabs(section, sections) }
                Box(Modifier.align(Alignment.CenterEnd)) { BatteryLabel(short = true) }
            }
        }

        if (selected != null) {
            GlassTitle(selected, index, games.size, dir, section.lean, plan, Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = plan.titleBottom.dp).width(plan.titleWidth.dp))
        } else {
            Box(Modifier.align(Alignment.Center).padding(horizontal = 28.dp)) { empty() }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp)) { hints() }
    }
}

/** The version hangs under the wordmark without moving it off the row's centre. */
@Composable
private fun GlassLogo() = Box {
    Row {
        Text("cAm", color = CamRed, fontSize = 21.sp, lineHeight = 26.sp, fontFamily = CamDisplay)
        Text("SX3", color = Color.White, fontSize = 21.sp, lineHeight = 26.sp, fontFamily = CamDisplay)
    }
    Text(
        "v${com.armsx2.BuildConfig.VERSION_NAME}",
        color = Color.White.copy(alpha = 0.4f), fontSize = 9.sp, lineHeight = 11.sp, letterSpacing = 1.sp,
        modifier = Modifier.offset(x = 1.dp, y = 25.dp),
    )
}

private val PILL = RoundedCornerShape(50)

/** The sections between LB and RB; the one you are in sits in a glass pill, in its own colour. */
@Composable
private fun GlassTabs(section: CabinetSection, sections: List<CabinetSection>) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (sections.size > 1) GlassBumper("LB") { CabinetState.switchSection(-1) }
    for (s in sections) {
        val on = s == section
        Box(
            Modifier
                .padding(horizontal = 2.dp)
                .tap {
                    if (CabinetState.section.value != s) {
                        CabinetState.section.value = s
                        com.armsx2.MenuSfx.play(com.armsx2.MenuSfx.Event.NAV)
                    }
                }
                .then(
                    if (!on) Modifier else Modifier
                        .background(Brush.verticalGradient(listOf(Color(0xB826262B), Color(0xB809090B))), PILL)
                        .border(0.8.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .34f), Color.White.copy(alpha = .10f))), PILL),
                )
                .padding(horizontal = 13.dp, vertical = 5.dp),
        ) {
            Text(
                s.label, color = if (on) s.hue.tab else Color.White.copy(alpha = .42f),
                fontSize = 13.sp, lineHeight = 16.sp, fontFamily = CamDisplay, maxLines = 1, softWrap = false,
            )
        }
    }
    if (sections.size > 1) GlassBumper("RB") { CabinetState.switchSection(1) }
}

@Composable
private fun GlassBumper(name: String, onTap: () -> Unit) = Box(Modifier.tap(onTap = onTap).padding(vertical = 4.dp, horizontal = 2.dp)) {
    Box(
        Modifier.width(30.dp).height(17.dp).background(Color.White.copy(alpha = .07f), PILL).border(1.dp, Color.White.copy(alpha = .4f), PILL),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, color = Color.White.copy(alpha = .85f), fontSize = 8.5.sp, lineHeight = 10.sp, fontFamily = CamDisplay, maxLines = 1, softWrap = false)
    }
}

@RequiresApi(33)
@Composable
private fun GlassTitle(game: GameInfo, position: Int, count: Int, dir: Int, lean: Float, plan: GlassPlan, modifier: Modifier) {
    val compact = plan === GlassPlan.Tall
    AnimatedContent(
        // With its lean and place, so a title on its way out keeps the ones it had.
        targetState = Triple(game, lean, "${position + 1}".padStart(2, '0') + " / " + "$count".padStart(2, '0')),
        contentKey = { (g, l) -> g.uri to l },
        transitionSpec = {
            val way = if (dir >= 0) 1 else -1
            (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 300f)) { way * it / 9 } + fadeIn(tween(220)))
                .togetherWith(slideOutHorizontally(tween(130)) { -way * it / 14 } + fadeOut(tween(90)))
                .using(null)
        },
        contentAlignment = Alignment.BottomStart,
        label = "glass-title",
        modifier = modifier,
    ) { (g, titleLean, place) ->
        val info = CamGames.info(g)
        val tint = if (info != null) CamRed else Ps3Blue
        val quiet = Color.White.copy(alpha = .55f)
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (a in listOf(1f, .65f, .35f)) {
                    Box(Modifier.width(4.dp).height(10.dp).clip(PILL).background(tint.copy(alpha = a)))
                    Spacer(Modifier.width(4.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    (info?.kind ?: "PlayStation 3").uppercase(), color = Color.White.copy(alpha = .72f),
                    fontSize = if (compact) 9.5.sp else 10.5.sp, lineHeight = 14.sp, letterSpacing = if (compact) 1.6.sp else 2.2.sp,
                    fontFamily = CamDisplay, maxLines = 1, softWrap = false,
                )
            }
            Spacer(Modifier.height(9.dp))
            val name = g.displayTitle(false)
            val style = Leaning.copy(textGeometricTransform = TextGeometricTransform(skewX = -titleLean))
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            // Leaning left, the tops of the letters reach out past the margin: moved in by that much.
            fun inset(size: Float) = size * .75f * (-titleLean).coerceAtLeast(0f)
            // Four lines at most and no word broken in two; a name that needs more is set smaller, never cut.
            val size = remember(name, plan, titleLean, density) {
                var s = plan.fonts[if (name.length <= 14) 0 else if (name.length <= 28) 1 else 2].toFloat()
                while (s > 15f) {
                    val st = style.copy(fontSize = s.sp)
                    val room = with(density) { (plan.titleWidth - inset(s) - 4f).dp.roundToPx() }
                    val fits = measurer.measure(name, st, constraints = Constraints(maxWidth = room)).lineCount <= 4 &&
                        name.split(' ').all { w -> measurer.measure(w, st, softWrap = false).size.width <= room }
                    if (fits) break
                    s *= .95f
                }
                s
            }
            val round = remember(size, density) { roundedLetters(size * density.density) }
            Text(
                name, color = Color.White, fontSize = size.sp, lineHeight = (size * 1.06f).sp, style = style, overflow = TextOverflow.Ellipsis, maxLines = 4,
                modifier = Modifier.fillMaxWidth().graphicsLayer { renderEffect = round; clip = false }.padding(start = inset(size).dp),
            )
            Spacer(Modifier.height(11.dp))
            Text(
                buildAnnotatedString {
                    append(place)
                    com.armsx3.Romset.labels[g.uri.toString()]?.let {
                        withStyle(SpanStyle(color = Color.White.copy(alpha = .22f))) { append("   |   ") }
                        append("cAm romset ")
                        // Only the number has a colour: 2.0 red, 3.0 orange (user).
                        withStyle(SpanStyle(color = if (it == com.armsx3.Romset.V2) CamRed else CamOrange)) { append(it) }
                    }
                },
                color = quiet, fontSize = 11.5.sp, lineHeight = 14.sp, letterSpacing = .4.sp, fontFamily = CamDisplay, maxLines = 1, softWrap = false,
            )
            // DBZ / Gundam: the name on the built-in card, as the game will show it.
            com.armsx3.PlayerName.labels[g.uri.toString()]?.let {
                Text(
                    buildAnnotatedString {
                        append("Card name  ")
                        withStyle(SpanStyle(color = Color.White)) { append(it) }
                    },
                    color = quiet, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = .4.sp, fontFamily = CamDisplay,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }
}
