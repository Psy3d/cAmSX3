package com.armsx3.cabinet

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.armsx2.GameInfo
import com.armsx2.ui.common.GameCoverArt
import kotlin.math.roundToInt

/**
 * The cabinet's stage (0.0.4): an LED wall playing the selected game's art, the title set large on
 * top of it, and a rack of slanted blades, one per game, that spring open on the selection.
 *
 * The cAm games carry no artwork but their 320 x 176 icon. Blown up to the whole screen as a
 * picture that is a blur; as an LED panel it is about one lamp per pixel, which is how a real
 * cabinet's marquee would show it.
 */

/** How far a blade leans, as a share of its height. The titles lean by the same amount. */
internal const val LEAN = 0.17f

/** Game titles and menu words: Russo One, leaning with the blades. */
internal val Leaning = TextStyle(
    fontFamily = CamDisplay,
    textGeometricTransform = TextGeometricTransform(skewX = -LEAN),
)

/**
 * p is a pixel, c the centre of its lamp. A change of game sweeps across as a slanted front with a
 * red leading edge; `sweep` is the glint that crosses the wall now and then.
 */
private const val LED_WALL = """
uniform float2 size;
uniform float2 origin;
uniform float2 box;
uniform float2 fromSize;
uniform float2 toSize;
uniform float cell;
uniform float front;
uniform float dir;
uniform float sweep;
uniform float header;
uniform shader fromArt;
uniform shader toArt;

half4 main(float2 p) {
    float2 c = (floor(p / cell) + 0.5) * cell;
    float2 uv = (c - origin) / box;
    float inside = step(0.0, uv.x) * step(uv.x, 1.0) * step(0.0, uv.y) * step(uv.y, 1.0);
    inside *= smoothstep(0.0, 0.16, uv.x);
    float2 fromP = uv * fromSize;
    float2 toP = uv * toSize;
    float3 a = float3(fromArt.eval(fromP).rgb);
    float3 b = float3(toArt.eval(toP).rgb);

    float across = (c.x + c.y * 0.17) / (size.x + size.y * 0.17);
    float d = dir > 0.0 ? 1.0 - across : across;
    float3 col = mix(a, b, step(d, front)) * inside;

    float lum = dot(col, float3(0.30, 0.59, 0.11));
    float r = length(p - c) / cell;
    float radius = 0.20 + 0.27 * sqrt(clamp(lum, 0.0, 1.0));
    float lamp = 1.0 - smoothstep(radius - 0.10, radius + 0.10, r);
    float g = (across - sweep) * 9.0;
    float glint = exp(-g * g);
    float3 lit = col * (1.12 + 0.75 * glint) * lamp + col * 0.10;

    float off = 1.0 - smoothstep(0.14, 0.26, r);
    lit += float3(0.022, 0.022, 0.025) * off * (1.0 + 3.0 * glint);

    float moving = step(-0.04, front) * step(front, 1.19);
    float edge = exp(-abs(d - front) * 42.0) * moving;
    lit += float3(0.93, 0.11, 0.14) * edge * (1.0 - smoothstep(0.30, 0.48, r));

    float left = smoothstep(0.10, 0.78, (p.x + p.y * 0.17) / size.x);
    float low = 1.0 - smoothstep(0.44, 0.62, p.y / size.y);
    float top = 0.10 + 0.90 * smoothstep(header * 0.85, header * 1.55, p.y / size.y);
    lit *= (0.10 + 0.90 * left) * (0.05 + 0.95 * low) * top;
    return half4(half3(float3(0.039, 0.039, 0.043) + lit), 1.0);
}
"""

internal class Panel(bmp: Bitmap) {
    val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val width = bmp.width.toFloat()
    val height = bmp.height.toFloat()
}

/** [header] is the share of the height the tabs take: the wall goes dark behind them. */
@Composable
internal fun LedWall(game: GameInfo?, dir: Int, header: Float, modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT >= 33) LedWall33(game, dir, header, modifier) else PlainWall(game, modifier)
}

@RequiresApi(33)
@Composable
private fun LedWall33(game: GameInfo?, dir: Int, header: Float, modifier: Modifier) {
    val context = LocalContext.current
    val dark = remember { Panel(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)) }
    var from by remember { mutableStateOf(dark) }
    var to by remember { mutableStateOf(dark) }
    val front = remember { Animatable(1.2f) }
    val sweep = remember { Animatable(-0.5f) }
    val led = remember { RuntimeShader(LED_WALL) }

    LaunchedEffect(game?.uri, game?.discIconFile) {
        val art = game?.let { it.discIconFile ?: it.coverModel }
        val bmp = art?.let {
            // A software bitmap: a hardware one can't feed a BitmapShader on every driver.
            val request = ImageRequest.Builder(context).data(it).allowHardware(false).size(640, 640).build()
            val drawable = (context.imageLoader.execute(request) as? SuccessResult)?.drawable
            (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        }
        from = to
        to = bmp?.let(::Panel) ?: dark
        front.snapTo(-0.05f)
        front.animateTo(1.2f, tween(620, easing = FastOutSlowInEasing))
        // The glint: one pass every few seconds. Between passes nothing here redraws.
        while (true) {
            kotlinx.coroutines.delay(5_000)
            sweep.snapTo(-0.4f)
            sweep.animateTo(1.4f, tween(1_900, easing = LinearEasing))
        }
    }

    Box(
        modifier.drawBehind {
            // The art fills the right four fifths of the wall, behind and beside the title.
            val w = size.width * 0.80f
            val h = w * 176f / 320f
            led.setFloatUniform("size", size.width, size.height)
            led.setFloatUniform("origin", size.width - w * 0.985f, size.height * 0.38f - h / 2f)
            led.setFloatUniform("box", w, h)
            led.setFloatUniform("fromSize", from.width, from.height)
            led.setFloatUniform("toSize", to.width, to.height)
            led.setFloatUniform("cell", (size.width / 300f).coerceAtLeast(3f))
            led.setFloatUniform("front", front.value)
            led.setFloatUniform("dir", if (dir >= 0) 1f else -1f)
            led.setFloatUniform("sweep", sweep.value)
            led.setFloatUniform("header", header)
            led.setInputShader("fromArt", from.shader)
            led.setInputShader("toArt", to.shader)
            drawRect(ShaderBrush(led))
        },
    )
}

/** Before Android 13 there are no runtime shaders: the art itself, dimmed. */
@Composable
private fun PlainWall(game: GameInfo?, modifier: Modifier) {
    Box(modifier) {
        if (game != null) {
            AsyncImage(
                model = game.discIconFile ?: game.coverModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f },
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 0.8f to Color(0xFF0A0A0B))))
    }
}

/** The selected game's name, as large as it fits, with its place in the list and its kind. */
@Composable
internal fun StageTitle(game: GameInfo, position: Int, count: Int, dir: Int, compact: Boolean, modifier: Modifier = Modifier) {
    val info = CamGames.info(game)
    val tint = if (info != null) CamRed else Ps3Blue
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Three slashes at the blades' angle.
            Box(
                Modifier.width(42.dp).height(12.dp).drawBehind {
                    val lean = size.height * 0.45f
                    val bar = 5.dp.toPx()
                    for (i in 0..2) {
                        drawPath(slab(i * (bar + 5.dp.toPx()), 0f, bar + lean, size.height, lean), tint.copy(alpha = 1f - i * 0.3f))
                    }
                },
            )
            Text(
                (info?.kind ?: "PlayStation 3").uppercase(),
                color = Color.White,
                fontSize = if (compact) 12.sp else 14.sp,
                fontFamily = CamDisplay,
                letterSpacing = 2.sp,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(14.dp))
            Text(
                "${position + 1}".padStart(2, '0') + " / " + "$count".padStart(2, '0'),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = if (compact) 12.sp else 14.sp,
                fontFamily = CamDisplay,
                letterSpacing = 1.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
        AnimatedContent(
            targetState = game,
            contentKey = { it.uri },
            transitionSpec = {
                val way = if (dir >= 0) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.78f, stiffness = 420f)) { way * it / 5 } + fadeIn(tween(140)))
                    .togetherWith(slideOutHorizontally(tween(130)) { -way * it / 10 } + fadeOut(tween(100)))
            },
            label = "stage-title",
        ) { g ->
            val name = g.displayTitle(false)
            // Short names go bigger; two lines at most.
            val base = when {
                name.length <= 14 -> 68
                name.length <= 28 -> 54
                else -> 44
            }
            BoxWithConstraints {
            // A name that needs a third line at that size is set smaller until it fits, never cut.
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val room = with(LocalDensity.current) { (maxWidth - 12.dp).roundToPx() }
            val fs = remember(name, room, compact) {
                var size = if (compact) base * 0.72f else base.toFloat()
                while (size > 20f && measurer.measure(name, Leaning.copy(fontSize = size.sp), constraints = Constraints(maxWidth = room.coerceAtLeast(1))).lineCount > 2) size *= 0.94f
                size
            }
            Column {
            Text(
                name,
                color = Color.White,
                fontSize = fs.sp,
                lineHeight = (fs * 1.02f).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = Leaning.copy(shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 6f), 28f)),
                modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
            )
            com.armsx3.Romset.labels[g.uri.toString()]?.let {
                Text(
                    // Only the number has a colour: 2.0 red, 3.0 orange (user).
                    androidx.compose.ui.text.buildAnnotatedString {
                        append("cAm romset ")
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = if (it == com.armsx3.Romset.V2) CamRed else CamOrange))
                        append(it)
                        pop()
                    },
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = if (compact) 11.sp else 13.sp,
                    lineHeight = if (compact) 14.sp else 16.sp,
                    fontFamily = CamDisplay,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                )
            }
            }
            }
        }
    }
}

/** A slab leaning right: [w] wide in all, [lean] of it taken by the slant. */
internal fun slab(x: Float, y: Float, w: Float, h: Float, lean: Float) = Path().apply {
    moveTo(x + lean, y)
    lineTo(x + w, y)
    lineTo(x + w - lean, y + h)
    lineTo(x, y + h)
    close()
}

private val SlabShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    addPath(slab(0f, 0f, size.width, size.height, size.height * LEAN))
}

/** Blades kept composed on each side of the selection; a PS3 library can hold hundreds. */
private const val AROUND = 14

/**
 * The rack. Every game is a slice of its own art; the selected one opens to the whole of it. The
 * widths are springs, so a run along the rack ripples instead of scrolling.
 */
@Composable
internal fun Blades(
    section: CabinetSection,
    games: List<GameInfo>,
    selectedIndex: Int,
    height: Dp,
    onTap: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (games.isEmpty()) return@BoxWithConstraints
    val density = LocalDensity.current
    val lift = 12.dp
    val side = with(density) { 28.dp.toPx() }
    val gap = with(density) { 5.dp.toPx() }
    val h = with(density) { height.toPx() }
    val lean = h * LEAN
    val room = constraints.maxWidth - side * 2
    // Widths without the slant, which the neighbours share.
    val open = h * (320f / 176f) - lean
    val n = games.size
    // A small set fills the rack exactly; a large one keeps a width that still reads, and moves.
    val slice = if (n <= 1) open else ((room - lean - open - gap * (n - 1)) / (n - 1)).coerceIn(h * 0.28f, h * 0.80f)
    val step = slice + gap

    key(section) {
        val focus by animateFloatAsState(selectedIndex.toFloat(), spring(dampingRatio = 0.86f, stiffness = 380f), label = "rack")
        val from = (selectedIndex - AROUND).coerceAtLeast(0)
        val to = (selectedIndex + AROUND).coerceAtMost(n - 1)
        val openness = HashMap<Int, Float>()
        for (i in from..to) key(games[i].uri.toString()) {
            val o by animateFloatAsState(if (i == selectedIndex) 1f else 0f, spring(dampingRatio = 0.70f, stiffness = 420f), label = "blade")
            openness[i] = o
        }
        val total = n * step - gap + (open - slice) + lean
        val scroll = (focus * step + open / 2f - room / 2f).coerceIn(0f, (total - room).coerceAtLeast(0f))
        Layout(
            modifier = Modifier.fillMaxWidth().height(height + lift),
            content = {
                for (i in from..to) key(games[i].uri.toString()) {
                    Blade(
                        game = games[i],
                        openness = openness.getValue(i),
                        artWidth = with(density) { (open + lean).toDp() },
                        height = height,
                        modifier = Modifier.layoutId(i).tap(onLongPress = { onLongPress(i) }) { onTap(i) },
                    )
                }
            },
        ) { measurables, c ->
            val placed = measurables.map { m ->
                val i = m.layoutId as Int
                // A springy overshoot may take a blade below its slice width, never below nothing.
                val w = (slice + (open - slice) * openness.getValue(i) + lean).roundToInt().coerceAtLeast(1)
                Triple(i, openness.getValue(i), m.measure(Constraints.fixed(w, h.roundToInt())))
            }
            layout(c.maxWidth, (height + lift).roundToPx()) {
                var x = side - scroll + from * step
                for ((_, o, p) in placed) {
                    p.place(x.roundToInt(), ((1f - o) * lift.toPx()).roundToInt(), zIndex = o)
                    x += slice + (open - slice) * o + gap
                }
            }
        }
    }
}

@Composable
private fun Blade(game: GameInfo, openness: Float, artWidth: Dp, height: Dp, modifier: Modifier) {
    val o = openness.coerceIn(0f, 1f)
    Box(
        modifier
            .drawWithContent {
                drawContent()
                // The slice's edge is a hairline; the selection's is Namco red.
                drawPath(
                    slab(0f, 0f, size.width, size.height, size.height * LEAN),
                    if (o > 0.5f) CamRed else Color.White.copy(alpha = 0.16f),
                    style = Stroke(width = (1f + 2f * o).dp.toPx()),
                )
            }
            .clip(SlabShape)
            .background(Color(0xFF151517)),
        contentAlignment = Alignment.Center,
    ) {
        // Always the full picture's size, so opening uncovers it instead of stretching it.
        val art = Modifier.requiredSize(artWidth, height).graphicsLayer { alpha = 0.55f + 0.45f * o }
        val icon = game.discIconFile
        if (icon != null) {
            AsyncImage(
                model = icon,
                contentDescription = game.title,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.25f + 0.75f * o) }),
                modifier = art,
            )
        } else {
            Box(art) { GameCoverArt(game, Modifier.fillMaxSize()) }
        }
    }
}
