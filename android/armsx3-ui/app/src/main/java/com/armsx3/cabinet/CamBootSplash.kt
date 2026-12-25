package com.armsx3.cabinet

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The home screen's background: the splash fades into it, not through black. */
private val Chrome = Color(0xFF0A0A0B)

/**
 * The menu's LED panel (see LED_WALL) with a red glow in place of game art, as on the app icon.
 * `front` lights it from left to right behind a slanted edge; `sweep` is the glint.
 */
private const val SPLASH_WALL = """
uniform float2 size;
uniform float cell;
uniform float front;
uniform float sweep;

half4 main(float2 p) {
    float2 c = (floor(p / cell) + 0.5) * cell;
    float across = (c.x + c.y * 0.17) / (size.x + size.y * 0.17);
    float2 q = (c - size * float2(0.5, 0.60)) / size.y;
    float2 s = (p - size * float2(0.5, 0.60)) / size.y;
    float on = step(across, front);
    float glow = exp(-(q.x * q.x) / 0.36 - (q.y * q.y) / 0.055) * on;
    float halo = exp(-(s.x * s.x) / 0.40 - (s.y * s.y) / 0.075) * smoothstep(0.0, 0.5, front - across);

    float r = length(p - c) / cell;
    float radius = 0.16 + 0.24 * glow;
    float lamp = 1.0 - smoothstep(radius - 0.10, radius + 0.10, r);
    float g = (across - sweep) * 9.0;
    float glint = exp(-g * g);
    float3 red = float3(0.93, 0.11, 0.14);
    float3 lit = red * glow * lamp * (0.85 + 0.9 * glint) + red * halo * 0.16;

    float off = 1.0 - smoothstep(0.14, 0.26, r);
    lit += float3(0.022, 0.022, 0.025) * off * (1.0 + 3.0 * glint);

    float moving = step(-0.04, front) * step(front, 1.19);
    float edge = exp(-abs(across - front) * 42.0) * moving;
    lit += red * edge * (1.0 - smoothstep(0.30, 0.48, r));
    return half4(half3(float3(0.039, 0.039, 0.043) + lit), 1.0);
}
"""

/**
 * cAmSX3's own boot splash, in the style of the menu and the app icon: the LED wall lights up red
 * behind a slanted front, the leaning wordmark slides in, and the menu's slashes run out under it.
 * About 3 s; a tap skips. [onDone] is called once. The boot sounds (SplashSound) are timed to it:
 * wordmark at 0.35 s, red bar 0.85-1.45 s, fade from 2.55 s.
 */
@Composable
fun CamBootSplash(onDone: () -> Unit) {
    val scene = remember { Animatable(0f) } // whole screen fade in/out
    val front = remember { Animatable(-0.05f) } // the wall lighting up
    val mark = remember { Animatable(0f) } // wordmark slide + fade
    val bar = remember { Animatable(0f) } // red bar and slashes
    val sweep = remember { Animatable(-0.5f) } // glint across the wall
    val hatDrop = remember { Animatable(0f) } // December: the Santa hat falls onto the "3"
    val finished = remember { booleanArrayOf(false) }
    val finish = {
        if (!finished[0]) {
            finished[0] = true
            onDone()
        }
    }
    LaunchedEffect(Unit) {
        launch { scene.animateTo(1f, tween(250, easing = LinearEasing)) }
        launch { front.animateTo(1.2f, tween(1_000, easing = FastOutSlowInEasing)) }
        delay(350)
        launch { mark.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
        delay(500)
        // Lands with a small bounce while the bar sweeps (only drawn in December).
        launch {
            delay(200)
            hatDrop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f))
        }
        launch {
            delay(550)
            sweep.animateTo(1.4f, tween(1_300, easing = LinearEasing))
        }
        bar.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        delay(1100)
        scene.animateTo(0f, tween(350, easing = LinearEasing))
        finish()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Chrome)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
    ) {
        SplashPicture(
            scene = { scene.value },
            front = { front.value },
            mark = { mark.value },
            bar = { bar.value },
            sweep = { sweep.value },
            hat = { hatDrop.value },
        )
    }
}

/** One moment of the splash. The values are read while drawing, so nothing recomposes per frame. */
@Composable
internal fun SplashPicture(
    scene: () -> Float,
    front: () -> Float,
    mark: () -> Float,
    bar: () -> Float,
    sweep: () -> Float,
    hat: () -> Float,
    santa: Boolean = remember { SantaHat.isDecember() },
) {
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = scene() },
        contentAlignment = Alignment.Center,
    ) {
        if (Build.VERSION.SDK_INT >= 33) SplashWall(front, sweep) else PlainGlow()
        // In dp, not sp: a wordmark must not outgrow the screen with the system's font size.
        val em = minOf(maxWidth * 0.17f, maxHeight * 0.36f, 150.dp)
        val fontSize = with(LocalDensity.current) { em.toSp() }
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = CamRed)) { append("cAm") }
                withStyle(SpanStyle(color = Color.White)) { append("SX3") }
            },
            fontSize = fontSize,
            lineHeight = fontSize * 1.2f,
            maxLines = 1,
            softWrap = false,
            style = Leaning.copy(shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 6f), 28f)),
            onTextLayout = { layout = it },
            modifier = Modifier
                .graphicsLayer {
                    alpha = mark()
                    translationX = (mark() - 1f) * 56.dp.toPx()
                }
                // Room inside the fading layer: it cuts off the leaning 3, the shadow and the hat.
                .padding(horizontal = em * 0.45f, vertical = em * 0.6f)
                .drawWithContent {
                    drawContent()
                    val l = layout ?: return@drawWithContent
                    val emPx = em.toPx()
                    slashes(l, emPx, bar())
                    if (santa) with(SantaHat) { drawOn(l, index = 5, emPx = emPx, drop = hat(), lean = LEAN) }
                },
        )
    }
}

/** A bar running out from under the wordmark, ending in the menu's three slashes. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.slashes(l: TextLayoutResult, emPx: Float, t: Float) {
    if (t <= 0f) return
    val h = emPx * 0.085f
    val lean = h * 0.45f
    val y = l.getLineBaseline(0) + emPx * 0.20f
    val piece = h * 1.1f + lean
    val step = piece + h * 0.55f
    val x0 = l.getBoundingBox(0).left
    val x1 = l.getBoundingBox(5).right - 3 * step
    val end = x0 + (x1 - x0) * (t / 0.7f).coerceAtMost(1f)
    drawPath(slab(x0, y, end - x0 + lean, h, lean), Brush.horizontalGradient(listOf(CamRed.copy(alpha = 0f), CamRed), x0, x1))
    for (i in 0..2) {
        val a = ((t - 0.7f - i * 0.1f) / 0.1f).coerceIn(0f, 1f) * (1f - i * 0.3f)
        if (a > 0f) drawPath(slab(x1 + h * 0.55f + lean + i * step, y, piece, h, lean), CamRed.copy(alpha = a))
    }
}

@RequiresApi(33)
@Composable
private fun SplashWall(front: () -> Float, sweep: () -> Float) {
    val led = remember { RuntimeShader(SPLASH_WALL) }
    Box(
        Modifier.fillMaxSize().drawBehind {
            led.setFloatUniform("size", size.width, size.height)
            led.setFloatUniform("cell", (maxOf(size.width, size.height) / 170f).coerceAtLeast(4f))
            led.setFloatUniform("front", front())
            led.setFloatUniform("sweep", sweep())
            drawRect(ShaderBrush(led))
        },
    )
}

/** Before Android 13 there are no runtime shaders: just the glow. */
@Composable
private fun PlainGlow() = Box(
    Modifier.fillMaxSize().background(Chrome).background(Brush.radialGradient(listOf(CamRed.copy(alpha = 0.35f), Color.Transparent))),
)
