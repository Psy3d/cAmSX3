package com.armsx3.cabinet

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult

/**
 * The December Santa hat on the "3" of the splash wordmark (user's pick, 2026-12-12; the sample
 * is AndroidWorking\splash-santa-sample.html). Every December, any year; no setting.
 *
 * Drawn on a 120 x 100 grid (the sample's SVG viewBox), placed exactly as the sample places it:
 * left = the 3's left + 4% of its advance, width = 112% of the advance, the fur rim resting on the
 * top of the 3, turned 14 degrees clockwise around 45% / 85% of the hat. It drops in onto the 3.
 */
object SantaHat {
    fun isDecember(): Boolean = java.time.LocalDate.now().monthValue == 12

    private val ConeLight = Color(0xFFFF3B42)
    private val ConeMid = Color(0xFFED1C24)
    private val ConeDark = Color(0xFFA80F16)
    private val FurLight = Color(0xFFF4EEE3)
    private val Fur = Color(0xFFE6DCCB)
    private val FurDark = Color(0xFFC9BDA9)
    private val FurEdge = Color(0xFFB9AE9C)

    private val RIM = listOf(
        14f to 80f to 8.5f, 25f to 78f to 9f, 37f to 80f to 8.5f, 49f to 78f to 9f,
        61f to 80f to 8.5f, 73f to 78f to 9f, 85f to 80f to 8.5f, 95f to 78f to 7.5f,
    )
    private val POMPOM = listOf(104f to 48f to 7f, 111f to 53f to 6.5f, 103f to 57f to 6.5f, 108f to 46f to 5f)

    /**
     * Draws the hat over character [index] of [layout] (the wordmark's "3"), font size [emPx].
     * [lean] is the text's skew. [drop] runs 0 -> 1 (a spring may overshoot): the hat falls from above and lands on the 3.
     */
    fun DrawScope.drawOn(layout: TextLayoutResult, index: Int, emPx: Float, drop: Float = 1f, lean: Float = 0f) {
        if (index >= layout.layoutInput.text.length || drop <= 0f) return
        val box = layout.getBoundingBox(index)
        val baseline = layout.getLineBaseline(layout.getLineForOffset(index))
        val width = box.width * 1.12f
        val height = width * 100f / 120f
        // Leaning letters carry their top to the right by the lean over the cap height.
        val left = box.left + box.width * 0.04f + lean * 0.70f * emPx
        // The fur rim (row 79 of the grid) rests on the top of the 3: Russo One digits are
        // cap height, 0.70 em above the baseline. As in the sample, the rim sits on the 3.
        val rest = baseline - 0.70f * emPx - 0.79f * height
        val top = rest - (1f - drop) * 1.1f * emPx
        val alpha = (drop * 2.5f).coerceIn(0f, 1f)
        translate(left, top) {
            rotate(14f, pivot = Offset(width * 0.45f, height * 0.85f)) {
                val s = width / 120f
                if (alpha >= 1f) drawHat(s)
                else drawContext.canvas.saveLayer(
                    androidx.compose.ui.geometry.Rect(-width, -height, width * 2f, height * 2f),
                    androidx.compose.ui.graphics.Paint().apply { this.alpha = alpha },
                ).also { drawHat(s); drawContext.canvas.restore() }
            }
        }
    }

    private fun DrawScope.drawHat(s: Float) {
        fun p(x: Float, y: Float) = Offset(x * s, y * s)

        val cone = Path().apply {
            moveTo(16 * s, 76 * s)
            cubicTo(20 * s, 46 * s, 40 * s, 20 * s, 68 * s, 15 * s)
            cubicTo(90 * s, 11 * s, 106 * s, 22 * s, 105 * s, 48 * s)
            cubicTo(99 * s, 38 * s, 90 * s, 35 * s, 84 * s, 40 * s)
            cubicTo(79 * s, 50 * s, 83 * s, 64 * s, 92 * s, 76 * s)
            close()
        }
        drawPath(
            cone,
            Brush.linearGradient(
                0f to ConeLight, 0.55f to ConeMid, 1f to ConeDark,
                start = p(16f, 11f), end = p(106f, 30.5f),
            ),
        )

        val shade = Path().apply {
            moveTo(84 * s, 40 * s)
            cubicTo(79 * s, 50 * s, 83 * s, 64 * s, 92 * s, 76 * s)
            lineTo(80 * s, 76 * s)
            cubicTo(76 * s, 62 * s, 76 * s, 50 * s, 84 * s, 40 * s)
            close()
        }
        drawPath(shade, Color.Black.copy(alpha = 0.18f))

        val shine = Path().apply {
            moveTo(28 * s, 58 * s)
            cubicTo(34 * s, 40 * s, 48 * s, 26 * s, 64 * s, 21 * s)
        }
        drawPath(shine, Color.White.copy(alpha = 0.28f), style = Stroke(width = 3.5f * s, cap = StrokeCap.Round))

        RIM.forEach { (xy, r) -> furBall(p(xy.first, xy.second), r * s, 1.2f * s) }
        // The band that joins the fur balls, without an edge of its own.
        drawRoundRect(
            furBrush(p(12f + 0.4f * 85f, 74f + 0.35f * 11f), 0.7f * 85f * s),
            topLeft = p(12f, 74f), size = Size(85 * s, 11 * s), cornerRadius = CornerRadius(5 * s),
        )

        POMPOM.forEach { (xy, r) -> furBall(p(xy.first, xy.second), r * s, 1.2f * s) }
        drawCircle(furBrush(p(106f - 1.3f, 51f - 1.95f), 6.5f * 1.4f * s), 6.5f * s, p(106f, 51f))
    }

    private fun furBrush(center: Offset, radius: Float) =
        Brush.radialGradient(0f to FurLight, 0.7f to Fur, 1f to FurDark, center = center, radius = radius)

    private fun DrawScope.furBall(c: Offset, r: Float, edge: Float) {
        drawCircle(furBrush(Offset(c.x - 0.2f * r, c.y - 0.3f * r), 1.4f * r), r, c)
        drawCircle(FurEdge, r, c, style = Stroke(width = edge))
    }
}
