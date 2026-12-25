package com.armsx3.cabinet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.sin

/**
 * The other screensaver, from before 0.0.4: near-black, with a bundle of Namco red ribbons rolling slowly through the middle of the screen. The whole bundle drifts up and
 * down over a few minutes, so no pixel stays lit for long (the reason the screensaver exists: OLED).
 */
@Composable
internal fun CamWaves() {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time.floatValue = (it - start) / 1_000_000_000f }
    }
    WavesPicture { time.floatValue }
}

/** One moment of the waves. */
@Composable
internal fun WavesPicture(time: () -> Float) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time()
            // A faint red glow behind the ribbons, centred where they run.
            val drift = sin(t * 2f * PI.toFloat() / 180f) * size.height * 0.12f
            val mid = size.height * 0.5f + drift
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    (mid / size.height - 0.18f).coerceIn(0.01f, 0.98f) to Color.Transparent,
                    (mid / size.height).coerceIn(0.02f, 0.99f) to CamRed.copy(alpha = 0.10f),
                    (mid / size.height + 0.18f).coerceIn(0.03f, 1f) to Color.Transparent,
                    1f to Color.Transparent,
                ),
            )
            // Strands: (amplitude as a share of height, wavelength in screen widths, speed, phase, alpha, width dp).
            STRANDS.forEach { s -> strand(t, mid, s) }
        }
    }
}

private class Strand(
    val amp: Float,
    val waves: Float,
    val speed: Float,
    val phase: Float,
    val alpha: Float,
    val width: Float,
)

private val STRANDS = listOf(
    Strand(0.060f, 0.85f, 0.18f, 0.0f, 0.22f, 26f), // wide soft body
    Strand(0.055f, 0.85f, 0.18f, 0.4f, 0.18f, 14f),
    Strand(0.070f, 1.10f, 0.25f, 1.3f, 0.55f, 2.5f),
    Strand(0.050f, 0.95f, 0.21f, 2.1f, 0.75f, 1.6f),
    Strand(0.080f, 1.30f, 0.15f, 3.0f, 0.45f, 2.0f),
    Strand(0.040f, 0.75f, 0.28f, 4.2f, 0.90f, 1.2f), // bright core line
    Strand(0.065f, 1.20f, 0.12f, 5.1f, 0.35f, 3.5f),
)

private fun DrawScope.strand(t: Float, mid: Float, s: Strand) {
    val path = Path()
    val steps = 96
    val twoPi = 2f * PI.toFloat()
    for (i in 0..steps) {
        val x = size.width * i / steps
        val u = i.toFloat() / steps
        // Two sines per strand: a long roll and a slower swell, so the strands cross and part.
        val y = mid +
            sin(u * twoPi * s.waves + t * s.speed + s.phase) * size.height * s.amp +
            sin(u * twoPi * 0.5f - t * s.speed * 0.6f + s.phase * 1.7f) * size.height * s.amp * 0.6f
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path,
        brush = Brush.horizontalGradient(
            0f to CamRed.copy(alpha = 0f),
            0.2f to CamRed.copy(alpha = s.alpha),
            0.8f to CamRed.copy(alpha = s.alpha),
            1f to CamRed.copy(alpha = 0f),
        ),
        style = Stroke(width = s.width * density, cap = StrokeCap.Round),
        blendMode = BlendMode.Plus,
    )
    // A white-hot touch on the thinnest strands, as light catching the ribbon.
    if (s.width < 2f) {
        drawPath(
            path,
            color = Color.White.copy(alpha = 0.18f),
            style = Stroke(width = 0.8f * density),
            blendMode = BlendMode.Plus,
        )
    }
}
