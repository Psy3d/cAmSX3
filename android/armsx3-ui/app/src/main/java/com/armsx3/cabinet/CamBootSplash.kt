package com.armsx3.cabinet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * cAmSX3's own boot splash, in place of ARMSX3's bundled "3" intro video: the screensaver's red
 * ribbons on black with the cAmSX3 wordmark (Russo One, not the metal icon art) rising in over
 * them. About 3 s; a tap skips. [onDone] is called once.
 */
@Composable
fun CamBootSplash(onDone: () -> Unit) {
    val scene = remember { Animatable(0f) } // whole screen fade in/out
    val mark = remember { Animatable(0f) } // wordmark rise + fade
    val bar = remember { Animatable(0f) } // red underline sweep
    val finished =remember { booleanArrayOf(false) }
    val finish = {
        if (!finished[0]) {
            finished[0] = true
            onDone()
        }
    }
    LaunchedEffect(Unit) {
        launch { scene.animateTo(1f, tween(400, easing = LinearEasing)) }
        delay(350)
        launch { mark.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
        delay(500)
        bar.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        delay(1100)
        scene.animateTo(0f, tween(350, easing = LinearEasing))
        finish()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
    ) {
        Box(Modifier.fillMaxSize().alpha(scene.value)) {
            CamScreensaver()
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = CamRed)) { append("cAm") }
                        withStyle(SpanStyle(color = Color.White)) { append("SX3") }
                    },
                    fontFamily = CamDisplay,
                    fontSize = 84.sp,
                    modifier = Modifier.graphicsLayer {
                        alpha = mark.value
                        translationY = (1f - mark.value) * 28.dp.toPx()
                    },
                )
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .width(300.dp)
                        .height(3.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(bar.value.coerceAtLeast(0.001f))
                            .height(3.dp)
                            .align(Alignment.Center)
                            .background(
                                Brush.horizontalGradient(
                                    0f to CamRed.copy(alpha = 0f),
                                    0.5f to CamRed,
                                    1f to CamRed.copy(alpha = 0f),
                                ),
                            ),
                    )
                }
                Text(
                    "CLONE ARCADE MACHINE",
                    fontFamily = CamDisplay,
                    fontSize = 14.sp,
                    letterSpacing = 6.sp,
                    color = Color(0xFF9A9AA0),
                    modifier = Modifier.padding(top = 14.dp).alpha(bar.value),
                )
            }
        }
    }
}
