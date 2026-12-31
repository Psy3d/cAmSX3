package com.armsx2.ui.settingshub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.armsx2.config.Settings
import com.armsx2.i18n.str
import com.armsx2.ui.settings.controllerFocusable

/**
 * cAmSX3: the global settings that decide speed and picture. Their defaults are the recommendation
 * for the device in hand (DeviceTier: 0.75x on the RG 477V and the Nova, Multithreaded RSX, compile
 * threads by RAM), so there is one list of values, not two that can drift apart.
 *
 * Left out on purpose: the GPU driver, aspect and screen fit, shaders, frame generation, sound,
 * network and the overlay. Those are the player's.
 */
internal val RECOMMENDED_KEYS: List<String> = listOf(
    "upscaleFloat", "casMode", "vsyncEnable", "vsyncQueueSize", "frameLimitEnable", "fpsLimit", "frameSkip",
    "ps3PpuDecoder", "ps3SpuDecoder", "ps3SpuBlockSize", "ps3PpuThreads", "ps3LlvmThreads",
    "ps3PreferredSpuThreads", "ps3MaxSpursThreads", "ps3SpuLoopDetection", "ps3SpuCache",
    "ps3LlvmPrecompile", "ps3AccurateSpuDma", "ps3ClocksScale", "ps3ResolutionScale", "ps3Resolution",
    "ps3MsaaMode", "ps3ShaderMode", "ps3AnisoFilter", "ps3WriteColorBuffers", "ps3WriteDepthBuffer",
    "ps3ReadColorBuffers", "ps3ReadDepthBuffer", "ps3StrictRendering", "ps3MultithreadedRsx",
    "ps3DisableZcull", "ps3RelaxedZcull", "ps3GpuTextureScaling", "ps3ForceCpuBlit",
    "ps3ShaderCompThreads", "ps3VramLimitMb", "ps3AsyncTexStream", "ps3GpuTurbo", "ps3SpuXFloat",
    "ps3AccurateSpuRsv", "ps3AccurateCacheLine", "ps3AccurateRsxRsv", "ps3SleepTimers",
)

/** How many of [RECOMMENDED_KEYS] differ from the recommendation. */
internal fun Settings.offRecommended(): Int {
    val now = toJson()
    val best = Settings().toJson()
    return RECOMMENDED_KEYS.count { best.has(it) && now.opt(it)?.toString() != best.opt(it)?.toString() }
}

/** These settings with [RECOMMENDED_KEYS] on the recommendation and everything else as it was. */
internal fun Settings.withRecommended(): Settings {
    val json = toJson()
    val best = Settings().toJson()
    for (key in RECOMMENDED_KEYS) if (best.has(key)) json.put(key, best.get(key))
    return Settings.fromJson(json)
}

/**
 * The recommendation as a labelled row at the top of the global Renderer page (Az, 2027-01-01). A new
 * install already starts on it; this is the way back. Asks for a second press, as [RendererToGlobalRow]
 * does, because the pad lands here first.
 */
@Composable
internal fun RecommendedRow(settings: Settings, onApply: (Settings) -> Unit) {
    var armed by remember { mutableStateOf(false) }
    val off = remember(settings) { settings.offRecommended() }
    LaunchedEffect(armed) {
        if (armed) {
            kotlinx.coroutines.delay(4000)
            armed = false
        }
    }
    val label = str(if (armed && off > 0) "renderer.recommended.again" else "renderer.recommended")
    val description = if (off == 0) str("renderer.recommended.on") else "${str("renderer.recommended.off")}: $off"
    val press: () -> Unit = {
        when {
            off == 0 -> Unit
            !armed -> armed = true
            else -> {
                armed = false
                onApply(settings.withRecommended())
            }
        }
    }
    com.armsx3.cabinet.CabRow(
        label = label,
        id = "renderer.recommended",
        description = description,
        onClick = press,
        modifier = Modifier.controllerFocusable("renderer.recommended", onConfirm = press),
        trailing = { com.armsx3.cabinet.RowValue("\u203A") },
    )
}