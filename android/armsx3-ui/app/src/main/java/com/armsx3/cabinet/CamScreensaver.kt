package com.armsx3.cabinet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.armsx2.GameInfo
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * The home screen's LED wall over the whole screen, on true black: unlit lamps are not drawn, so an
 * OLED's pixels are really off. `box` is where the picture is now; two red ribbons roll behind it,
 * faint where `has` says there is a picture.
 */
private const val SAVER_WALL = """
uniform float2 size;
uniform float2 origin;
uniform float2 box;
uniform float2 fromSize;
uniform float2 toSize;
uniform float cell;
uniform float front;
uniform float mid;
uniform float roll;
uniform float swell;
uniform float2 has;
uniform shader fromArt;
uniform shader toArt;

half4 main(float2 p) {
    float2 c = (floor(p / cell) + 0.5) * cell;
    float2 uv = (c - origin) / box;
    float2 e = smoothstep(float2(0.0), float2(0.10), uv) * smoothstep(float2(0.0), float2(0.10), 1.0 - uv);
    float inside = e.x * e.y;
    float2 q = clamp(uv, 0.0, 1.0);
    float2 fromP = q * fromSize;
    float2 toP = q * toSize;
    float3 a = float3(fromArt.eval(fromP).rgb);
    float3 b = float3(toArt.eval(toP).rgb);
    float across = (c.x + c.y * 0.17) / (size.x + size.y * 0.17);
    float3 col = mix(a, b, step(across, front)) * inside;

    float2 u = c / size;
    float y1 = mid + sin(u.x * 5.3 + roll) * 0.13 + sin(u.x * 3.1 - swell) * 0.08;
    float y2 = mid + sin(u.x * 4.1 - roll) * 0.16 + sin(u.x * 6.7 + swell) * 0.05;
    float d1 = (u.y - y1) / 0.055;
    float d2 = (u.y - y2) / 0.030;
    float ribbon = 0.42 * exp(-d1 * d1) + 0.55 * exp(-d2 * d2);
    float ends = smoothstep(0.0, 0.22, u.x) * smoothstep(0.0, 0.22, 1.0 - u.x);
    col += float3(0.93, 0.11, 0.14) * ribbon * ends * (1.0 - 0.80 * inside * mix(has.x, has.y, step(across, front)));

    float lum = max(col.r, max(col.g, col.b));
    float r = length(p - c) / cell;
    float radius = 0.16 + 0.28 * sqrt(clamp(lum, 0.0, 1.0));
    float lamp = 1.0 - smoothstep(radius - 0.10, radius + 0.10, r);
    float3 lit = col * lamp + col * 0.07;

    float moving = step(-0.04, front) * step(front, 1.19);
    float edge = exp(-abs(across - front) * 42.0) * moving;
    lit += float3(0.93, 0.11, 0.14) * edge * (1.0 - smoothstep(0.30, 0.48, r));
    return half4(half3(clamp(lit, 0.0, 1.0)), 1.0);
}
"""

/** How long each picture stays, and how many games pass between two wordmarks. */
private const val HOLD_MS = 9_000L
private const val GAMES_PER_MARK = 4

/** The wall moves slowly, so it is drawn about 30 times a second: half the work of every frame. */
private const val STEP_MS = 32L

/**
 * cAmSX3's idle screensaver: a cabinet's attract mode. The player's own games light up on the LED
 * wall one after another, with the wordmark in between. The picture keeps drifting and nothing is lit
 * for long (the reason a screensaver exists: OLED). App settings picks this, the older
 * red waves ([CamWaves]) or Shuffle, a random one each start. With [attract] off only the ribbons run, which is the background of the
 * "No games found" screen.
 */
@Composable
fun CamScreensaver(attract: Boolean = true) {
    val waves = remember { attract && com.armsx2.ui.home.ScreensaverStyle.drawsWaves(com.armsx2.ui.home.LibraryScreensaver.style.value) }
    // Before Android 13 there are no runtime shaders for the wall, so it is always the waves.
    if (Build.VERSION.SDK_INT >= 33 && !waves) Saver33(attract) else CamWaves()
}

@RequiresApi(33)
@Composable
private fun Saver33(attract: Boolean) {
    val context = LocalContext.current
    val dark = remember { Panel(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)) }
    var from by remember { mutableStateOf(dark) }
    var to by remember { mutableStateOf(dark) }
    val front = remember { Animatable(1.2f) }
    val time = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { time.floatValue = (it - start) / 1_000_000_000f }
            delay(STEP_MS - 16)
        }
    }
    if (attract) LaunchedEffect(Unit) {
        val mark = Panel(wordmark(context))
        suspend fun show(next: Panel) {
            from = to
            to = next
            front.snapTo(-0.05f)
            front.animateTo(1.2f, tween(1_100, easing = FastOutSlowInEasing))
            from = dark
            delay(HOLD_MS)
        }
        while (true) {
            show(mark)
            // Read again each round, in a new order: games may have been added meanwhile.
            val games = CabinetState.arcade.ifEmpty { CabinetState.ps3 }.shuffled()
            for ((i, game) in games.withIndex()) {
                if (i > 0 && i % GAMES_PER_MARK == 0) show(mark)
                saverArt(context, game)?.let { show(Panel(it)) }
            }
        }
    }
    SaverPicture(from, to, { front.value }, { time.floatValue })
}

/** One moment of the screensaver. The values are read while drawing, so nothing recomposes per frame. */
@RequiresApi(33)
@Composable
internal fun SaverPicture(from: Panel, to: Panel, front: () -> Float, time: () -> Float) {
    val led = remember { RuntimeShader(SAVER_WALL) }
    Box(
        Modifier.fillMaxSize().drawBehind {
            val t = time()
            // The picture wanders over what the screen has to spare, on two periods that rarely meet.
            val w = minOf(size.width * 0.80f, size.height * 0.80f * 320f / 176f)
            val h = w * 176f / 320f
            led.setFloatUniform("size", size.width, size.height)
            led.setFloatUniform("origin", (size.width - w) * (0.5f + 0.45f * turn(t, 97f)), (size.height - h) * (0.5f + 0.45f * turn(t, 71f)))
            led.setFloatUniform("box", w, h)
            led.setFloatUniform("fromSize", from.width, from.height)
            led.setFloatUniform("toSize", to.width, to.height)
            led.setFloatUniform("cell", (size.width / 240f).coerceAtLeast(3f))
            led.setFloatUniform("front", front())
            led.setFloatUniform("mid", 0.5f + 0.22f * turn(t, 180f))
            led.setFloatUniform("roll", t % 24f / 24f * 2f * PI.toFloat())
            led.setFloatUniform("swell", t % 41f / 41f * 2f * PI.toFloat())
            led.setFloatUniform("has", if (from.width > 2f) 1f else 0f, if (to.width > 2f) 1f else 0f)
            led.setInputShader("fromArt", from.shader)
            led.setInputShader("toArt", to.shader)
            drawRect(ShaderBrush(led))
        },
    )
}

/** -1 to 1 and back in [period] seconds. */
private fun turn(t: Float, period: Float) = sin(t % period / period * 2f * PI.toFloat())

private suspend fun saverArt(context: android.content.Context, game: GameInfo): Bitmap? {
    // A software bitmap: a hardware one can't feed a BitmapShader on every driver.
    val request = ImageRequest.Builder(context).data(game.discIconFile ?: game.coverModel ?: return null).allowHardware(false).size(640, 640).build()
    return ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
}

/** The leaning wordmark with its bar and slashes, drawn at the size of a game's icon: a pixel to a lamp. */
internal fun wordmark(context: android.content.Context): Bitmap {
    val bmp = Bitmap.createBitmap(320, 176, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val face = runCatching { ResourcesCompat.getFont(context, com.armsx2.R.font.russo_one) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        textSkewX = -LEAN
        textSize = 100f
    }
    paint.textSize = 100f * 236f / paint.measureText("cAmSX3")
    val left = (bmp.width - 236f) / 2f
    val base = 104f
    val red = android.graphics.Color.rgb(0xED, 0x1C, 0x24)
    paint.color = red
    canvas.drawText("cAm", left, base, paint)
    paint.color = android.graphics.Color.WHITE
    canvas.drawText("SX3", left + paint.measureText("cAm"), base, paint)

    val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    fun slab(x: Float, w: Float, alpha: Int) {
        bar.color = red
        bar.alpha = alpha
        canvas.drawPath(
            android.graphics.Path().apply {
                moveTo(x + 3f, 118f); lineTo(x + w + 3f, 118f); lineTo(x + w, 124f); lineTo(x, 124f); close()
            },
            bar,
        )
    }
    slab(left, 196f, 255)
    for (i in 0..2) slab(left + 201f + i * 12f, 7f, 255 - i * 75)
    return bmp
}
