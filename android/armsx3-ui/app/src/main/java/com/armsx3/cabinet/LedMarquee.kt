package com.armsx3.cabinet

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.armsx2.GameInfo

/**
 * The strip over every inner screen: the home screen's LED wall cut down to a marquee, with the page's
 * name in lamps. Changing page sweeps it with the same slanted red front, and a glint crosses it now
 * and then.
 */

/** One texel is one lamp, so the art is read at whole lamps and needs no scaling here. */
private const val LED_STRIP = """
uniform float2 size;
uniform float cell;
uniform float front;
uniform float dir;
uniform float sweep;
uniform shader fromArt;
uniform shader toArt;

half4 main(float2 p) {
    float2 i = floor(p / cell) + 0.5;
    float2 c = i * cell;
    float3 a = float3(fromArt.eval(i).rgb);
    float3 b = float3(toArt.eval(i).rgb);
    float across = (c.x + c.y * 0.17) / (size.x + size.y * 0.17);
    float d = dir > 0.0 ? 1.0 - across : across;
    float3 col = mix(a, b, step(d, front));

    float lum = max(col.r, max(col.g, col.b));
    float r = length(p - c) / cell;
    float radius = 0.20 + 0.25 * sqrt(clamp(lum, 0.0, 1.0));
    float lamp = 1.0 - smoothstep(radius - 0.12, radius + 0.12, r);
    float g = (across - sweep) * 9.0;
    float glint = exp(-g * g);
    float3 lit = col * (1.0 + 0.6 * glint) * lamp + col * 0.14;

    float off = 1.0 - smoothstep(0.16, 0.30, r);
    lit += float3(0.034, 0.034, 0.038) * off * (1.0 + 3.0 * glint);

    float moving = step(-0.04, front) * step(front, 1.09);
    float edge = exp(-abs(d - front) * 50.0) * moving;
    lit += float3(0.93, 0.11, 0.14) * edge * (1.0 - smoothstep(0.30, 0.50, r));
    return half4(half3(float3(0.030, 0.030, 0.034) + lit), 1.0);
}
"""

/** Lamps from top to bottom. */
private const val ROWS = 21

internal val MarqueeHeight = 60.dp

private class Strip(bmp: Bitmap) {
    val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
}

/**
 * [text] starts at [start] and is kept clear of the last [end], where a screen has its buttons. [game]
 * puts that game's art behind the right half.
 */
@Composable
internal fun LedMarquee(
    text: String,
    modifier: Modifier = Modifier,
    dir: Int = 1,
    start: Dp = 20.dp,
    end: Dp = 20.dp,
    game: GameInfo? = null,
) {
    Box(modifier.semantics { heading(); contentDescription = text }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // A letter is about half the strip's height wide: past this the lamps cannot hold the name.
            val room = maxWidth - start - end
            val lamps = Build.VERSION.SDK_INT >= 33 && maxHeight * 0.49f * text.length + maxHeight * 0.8f <= room
            if (Build.VERSION.SDK_INT >= 33) Marquee33(if (lamps) text else "", dir, start, end, game)
            if (!lamps) {
                // By the letter count, so a long title is smaller rather than cut.
                val size = (room.value / (text.length * 0.74f)).coerceIn(15f, 26f)
                Text(
                    text.uppercase(),
                    color = Color.White,
                    fontSize = size.sp,
                    lineHeight = (size * 1.1f).sp,
                    style = Leaning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = start + 48.dp, end = end),
                )
            }
        }
    }
}

@RequiresApi(33)
@Composable
private fun Marquee33(text: String, dir: Int, start: Dp, end: Dp, game: GameInfo?) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val height = constraints.maxHeight.coerceAtLeast(1)
    val cell = height / ROWS.toFloat()
    val cols = (constraints.maxWidth / cell).toInt() + 2
    val startLamp = with(density) { start.toPx() } / cell
    val endLamp = with(density) { end.toPx() } / cell
    val dark = remember { Strip(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)) }
    var from by remember { mutableStateOf(dark) }
    var to by remember { mutableStateOf(dark) }
    val front = remember { Animatable(1.1f) }
    val sweep = remember { Animatable(-0.5f) }
    val led = remember { RuntimeShader(LED_STRIP) }

    LaunchedEffect(text, cols, startLamp, endLamp, game?.uri) {
        val art = game?.let { it.discIconFile ?: it.coverModel }?.let {
            val request = ImageRequest.Builder(context).data(it).allowHardware(false).size(320, 320).build()
            ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        }
        val face = runCatching { ResourcesCompat.getFont(context, com.armsx2.R.font.russo_one) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        from = to
        to = Strip(lamps(text.uppercase(), face, cols, startLamp, endLamp, art))
        front.snapTo(-0.05f)
        front.animateTo(1.1f, tween(520, easing = FastOutSlowInEasing))
        // Between glints nothing here redraws.
        while (true) {
            kotlinx.coroutines.delay(6_000)
            sweep.snapTo(-0.4f)
            sweep.animateTo(1.4f, tween(1_700, easing = LinearEasing))
        }
    }
    Box(
        Modifier.fillMaxSize().drawBehind {
            led.setFloatUniform("size", size.width, size.height)
            led.setFloatUniform("cell", cell)
            led.setFloatUniform("front", front.value)
            led.setFloatUniform("dir", if (dir >= 0) 1f else -1f)
            led.setFloatUniform("sweep", sweep.value)
            led.setInputShader("fromArt", from.shader)
            led.setInputShader("toArt", to.shader)
            drawRect(ShaderBrush(led))
        },
    )
}

/** The strip's picture, one pixel to a lamp: three red slashes, the words, the game's art far right. */
private fun lamps(text: String, face: Typeface, cols: Int, start: Float, end: Float, art: Bitmap?): Bitmap {
    val bmp = Bitmap.createBitmap(cols, ROWS, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(android.graphics.Color.BLACK)
    if (art != null) {
        val left = cols * 0.46f
        val dst = RectF(left, 0f, cols.toFloat(), ROWS.toFloat())
        val srcH = (art.width * dst.height() / dst.width()).toInt().coerceIn(1, art.height)
        val top = ((art.height - srcH) * 0.42f).toInt()
        canvas.drawBitmap(art, Rect(0, top, art.width, top + srcH), dst, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 120 })
        canvas.drawRect(
            dst,
            Paint().apply {
                shader = LinearGradient(left, 0f, cols * 0.80f, 0f, android.graphics.Color.BLACK, 0x00000000, Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
            },
        )
    }
    val red = Paint(Paint.ANTI_ALIAS_FLAG)
    val cap = ROWS * 0.52f
    val base = (ROWS + cap) / 2f
    var x = start
    for (i in 0..2) {
        red.color = android.graphics.Color.argb(255 - i * 80, 0xED, 0x1C, 0x24)
        val lean = cap * LEAN * 1.6f
        canvas.drawPath(
            android.graphics.Path().apply {
                moveTo(x + lean, base - cap); lineTo(x + lean + 2.6f, base - cap); lineTo(x + 2.6f, base); lineTo(x, base); close()
            },
            red,
        )
        x += 4.6f
    }
    x += 5f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        color = android.graphics.Color.WHITE
        textSkewX = -LEAN
        letterSpacing = 0.05f
        textSize = 100f
    }
    // Set by the height of a capital, which is what a lamp row has to land on.
    val bounds = Rect().also { paint.getTextBounds("H", 0, 1, it) }
    paint.textSize = 100f * cap / bounds.height().coerceAtLeast(1)
    val room = (cols - end - x).coerceAtLeast(8f)
    val width = paint.measureText(text)
    if (width > room) {
        paint.textScaleX = (room / width).coerceAtLeast(0.72f)
        val squeezed = paint.measureText(text)
        if (squeezed > room) paint.textSize *= room / squeezed
    }
    canvas.drawText(text, x, base, paint)
    return bmp
}
