package com.armsx3.cabinet

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The one slant everything shares, as a share of the height: capsules, titles, the B menu. */
internal const val LEAN = 0.17f

/** Game titles and menu words: Russo One, leaning with the capsules. */
internal val Leaning = TextStyle(
    fontFamily = CamDisplay,
    textGeometricTransform = TextGeometricTransform(skewX = -LEAN),
)

/** A picture for a runtime shader: the screensaver's wall. */
internal class Panel(bmp: Bitmap) {
    val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val width = bmp.width.toFloat()
    val height = bmp.height.toFloat()
}

/** A slab [w] wide in all, [lean] of it taken by the slant: above 0 leans right, below 0 left, 0 is a box. */
internal fun slab(x: Float, y: Float, w: Float, h: Float, lean: Float) = Path().apply {
    val right = lean.coerceAtLeast(0f)
    val left = (-lean).coerceAtLeast(0f)
    moveTo(x + right, y)
    lineTo(x + w - left, y)
    lineTo(x + w - right, y + h)
    lineTo(x + left, y + h)
    close()
}

/** How far a finger travels for one game. */
private val SWIPE_STEP = 52.dp

/** Where a swipe of [px] from game [start] lands: to the left is on to the next games. */
internal fun swipeTarget(start: Int, px: Float, step: Float, count: Int): Int =
    (start - px / step).roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))

/**
 * Moves through the games with a finger. The selection steps along under it, a flick carries on, and
 * [pull] is how far the rack gives towards the finger: it springs back when the finger lifts.
 */
@Composable
internal fun Modifier.swipeGames(index: Int, count: Int, pull: Animatable<Float, AnimationVector1D>, onMove: (Int) -> Unit): Modifier {
    val step = with(LocalDensity.current) { SWIPE_STEP.toPx() }
    val now by rememberUpdatedState(index)
    val games by rememberUpdatedState(count)
    val move by rememberUpdatedState(onMove)
    val scope = rememberCoroutineScope()
    val drag = remember { floatArrayOf(0f, 0f) } // the game it started on, the distance so far
    return draggable(
        state = rememberDraggableState { dx ->
            drag[1] += dx
            val target = swipeTarget(drag[0].toInt(), drag[1], step, games)
            if (target != now) move(target)
            // Gives less the further it is pulled, never more than one step.
            scope.launch { pull.snapTo(step * drag[1] / (abs(drag[1]) + step * 2f)) }
        },
        orientation = Orientation.Horizontal,
        enabled = count > 1,
        onDragStarted = { drag[0] = now.toFloat(); drag[1] = 0f },
        onDragStopped = { velocity ->
            // A flick goes as far as the finger would have in another 0.15 s.
            val target = swipeTarget(drag[0].toInt(), drag[1] + velocity * 0.15f, step, games)
            if (target != now) move(target)
            scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.70f, stiffness = 420f)) }
        },
    )
}
