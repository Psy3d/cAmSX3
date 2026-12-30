package com.armsx3.cabinet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.EmuState
import com.armsx2.runtime.MainActivityRuntime
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * cAmSX3 performance HUD, drawn over the game in Compose.
 *
 *   Off       nothing
 *   Minimal   the FPS number, coloured green / amber / red
 *   Standard  FPS and frame time, then cAmSX3 version, device name, GPU driver
 *   Full      FPS, frame time, a frame-time sparkline, the Standard lines, then (smaller)
 *             CPU and GPU load and temperature, and battery
 *   Debug     RPCS3's own performance overlay (the old one), for diagnosing
 *
 * Off to Full switch RPCS3's overlay off. All hardware numbers come from sysfs/procfs, which the
 * Odin 3 lets the app read (HwProbe confirmed it); a row whose source is unreadable is left out.
 */
object Hud {
    enum class Preset(val label: String) { Off("Off"), Minimal("Minimal"), Standard("Standard"), Full("Full"), Debug("Debug (RPCS3)") }
    enum class Corner(val label: String) { TopLeft("Top left"), TopRight("Top right"), BottomLeft("Bottom left"), BottomRight("Bottom right") }

    private const val KEY_PRESET = "camsx3.hud.preset"
    private const val KEY_CORNER = "camsx3.hud.corner"
    private const val KEY_BACKING = "camsx3.hud.backing"
    private const val KEY_OFF_DEFAULT = "camsx3.hud.migrated.offDefault"

    val preset = mutableStateOf(Preset.Off)

    /** The running game's, kept here because the HUD leaves the screen while the pause menu is open. */
    private var speedOf: Pair<String, FullSpeed>? = null
    internal fun fullSpeed(serial: String): FullSpeed {
        speedOf?.let { if (it.first == serial) return it.second }
        val key = "camsx3.hud.is30.$serial"
        return FullSpeed(MainActivityRuntime.prefs.getBoolean(key, false)) {
            if (serial.isNotEmpty()) MainActivityRuntime.prefs.edit().putBoolean(key, true).apply()
        }.also { speedOf = serial to it }
    }

    val corner = mutableStateOf(Corner.TopRight)

    /** How dark the plate behind the HUD is. The numbers themselves stay fully opaque. */
    enum class Backing(val label: String, val alpha: Float) { None("None", 0f), Light("Light", 0.3f), Medium("Medium", 0.55f), Dark("Dark", 0.8f) }
    val backing = mutableStateOf(Backing.None)

    /** How big everything in the HUD is drawn, in percent: text, sparkline, padding (user,
     *  2026-12-10, like EmuCoreC's stats size; a 50-200% slider). Default 125%: the old 100% read
     *  small on a handheld. */
    val SIZE_RANGE = 50..200
    const val DEFAULT_SIZE = 125
    val sizePct = androidx.compose.runtime.mutableIntStateOf(DEFAULT_SIZE)
    private const val KEY_SIZE = "camsx3.hud.sizePct"

    /** Set at boot by MainActivityRuntime from the driver it actually pinned. */
    @Volatile var driverLabel: String = "System driver"

    private var loaded = false

    /**
     * Creates this object, called on the main thread at app start (MainActivityRuntime.onCreate).
     *
     * The first thing to touch it used to be the thread that starts a game (driverLabel), at the
     * same moment the screen first drew the HUD. States created on that thread after the drawing
     * pass had begun do not exist for that pass, so load() threw "Reading a state that was created
     * after the snapshot was taken" and closed the app at the first game start (seen 2026-12-27).
     *
     * It writes a field so that R8 cannot drop the call as empty.
     */
    fun create() {
        driverLabel = "System driver"
    }

    fun load() {
        if (loaded) return
        loaded = true
        val prefs = MainActivityRuntime.prefs
        var saved = prefs.getString(KEY_PRESET, null)
        if (saved == null) {
            // First run of the cAmSX3 HUD: the RPCS3 overlay was the only one, so turn it off once
            // and start with no HUD (user, 2026-12-06: off by default, players turn it on).
            prefs.edit().putString(KEY_PRESET, Preset.Off.name).apply()
            runCatching { com.armsx2.ui.InGameOverlay.setOsdMode(com.armsx2.ui.InGameOverlay.OsdMode.Off) }
            saved = Preset.Off.name
        } else if (!prefs.getBoolean(KEY_OFF_DEFAULT, false)) {
            // Once: installs still on the old default (Minimal) move to Off.
            if (saved == Preset.Minimal.name) {
                prefs.edit().putString(KEY_PRESET, Preset.Off.name).apply()
                saved = Preset.Off.name
            }
        }
        prefs.edit().putBoolean(KEY_OFF_DEFAULT, true).apply()
        preset.value = Preset.entries.firstOrNull { it.name == saved } ?: Preset.Off
        corner.value = Corner.entries.firstOrNull { it.name == prefs.getString(KEY_CORNER, null) } ?: Corner.TopRight
        backing.value = Backing.entries.firstOrNull { it.name == prefs.getString(KEY_BACKING, null) } ?: Backing.None
        sizePct.intValue = prefs.getInt(KEY_SIZE, DEFAULT_SIZE).coerceIn(SIZE_RANGE.first, SIZE_RANGE.last)
    }

    /** The pause menu's presets: 50, 75 ... 200%. From a slider value between two, it goes to the
     *  next one in that direction; past either end it wraps. */
    private val PRESETS = (SIZE_RANGE.first..SIZE_RANGE.last step 25).toList()

    fun stepPreset(step: Int) {
        load()
        val cur = sizePct.intValue
        val next = if (step > 0) PRESETS.firstOrNull { it > cur } ?: PRESETS.first()
                   else PRESETS.lastOrNull { it < cur } ?: PRESETS.last()
        setSize(next)
    }

    fun setSize(pct: Int) {
        load()
        sizePct.intValue = pct.coerceIn(SIZE_RANGE.first, SIZE_RANGE.last)
        MainActivityRuntime.prefs.edit().putInt(KEY_SIZE, sizePct.intValue).apply()
    }

    fun setPreset(p: Preset) {
        load()
        preset.value = p
        MainActivityRuntime.prefs.edit().putString(KEY_PRESET, p.name).apply()
        runCatching {
            com.armsx2.ui.InGameOverlay.setOsdMode(
                if (p == Preset.Debug) com.armsx2.ui.InGameOverlay.OsdMode.Full else com.armsx2.ui.InGameOverlay.OsdMode.Off,
            )
        }
    }

    fun cycle(step: Int) {
        load()
        val e = Preset.entries
        setPreset(e[((preset.value.ordinal + step) % e.size + e.size) % e.size])
    }

    /** "Reset all settings": no HUD, top right, no plate. */
    fun resetToDefaults() {
        setPreset(Preset.Off)
        setCorner(Corner.TopRight)
        backing.value = Backing.None
        MainActivityRuntime.prefs.edit().putString(KEY_BACKING, Backing.None.name).apply()
        setSize(DEFAULT_SIZE)
    }

    fun setCorner(c: Corner) {
        corner.value = c
        MainActivityRuntime.prefs.edit().putString(KEY_CORNER, c.name).apply()
    }

    fun cycleBacking(step: Int) {
        load()
        val e = Backing.entries
        backing.value = e[((backing.value.ordinal + step) % e.size + e.size) % e.size]
        MainActivityRuntime.prefs.edit().putString(KEY_BACKING, backing.value.name).apply()
    }

    fun cycleCorner(step: Int) {
        load()
        val e = Corner.entries
        setCorner(e[((corner.value.ordinal + step) % e.size + e.size) % e.size])
    }
}

/** One sample of everything the HUD shows. Null = not readable on this device. */
private data class HudSample(
    val fps: Float = 0f,
    val cpuLoad: Int? = null,
    val cpuTemp: Int? = null,
    val gpuLoad: Int? = null,
    val gpuTemp: Int? = null,
    val gpuMhz: Int? = null,
    val battery: Int? = null,
    val batteryTemp: Int? = null,
    val heat: Int? = null,
    val heatLevel: Int? = null,
)

private object HwStats {
    private var lastTotal = 0L
    private var lastIdle = 0L
    private var cpuZones: List<File>? = null

    fun cpuLoad(): Int? = runCatching {
        val p = File("/proc/stat").bufferedReader().use { it.readLine() }
            .trim().split(Regex("\\s+")).drop(1).map { it.toLong() }
        val idle = p[3] + p.getOrElse(4) { 0 }
        val total = p.sum()
        val dt = total - lastTotal
        val di = idle - lastIdle
        lastTotal = total; lastIdle = idle
        if (dt <= 0) null else ((dt - di) * 100 / dt).toInt().coerceIn(0, 100)
    }.getOrNull()

    private var lastCpuMs = 0L
    private var lastCpuAt = 0L

    /** Without /proc/stat (closed to apps on the RG 477V): the processor time this app used, over all cores. */
    fun ownCpuLoad(): Int? {
        val used = android.os.Process.getElapsedCpuTime()
        val now = android.os.SystemClock.elapsedRealtime()
        val dt = now - lastCpuAt
        val load = if (lastCpuAt == 0L || dt !in 1..5000) null
            else ((used - lastCpuMs) * 100 / (dt * Runtime.getRuntime().availableProcessors())).toInt().coerceIn(0, 100)
        lastCpuMs = used; lastCpuAt = now
        return load
    }

    private var lastGpuNs = -1L
    private var lastGpuAt = 0L
    private val kgsl by lazy { runCatching { File("/sys/class/kgsl/kgsl-3d0/gpubusy").readText() }.isSuccess }

    /** Without the Adreno counters: GPU time measured by the core, over the time that passed. */
    fun timedGpuLoad(): Int? {
        if (kgsl) return null
        val busy = runCatching { com.armsx3.core.ARMSX3.instance.getGpuBusyNs() }.getOrDefault(-1L)
        val now = System.nanoTime()
        val dt = now - lastGpuAt
        val load = if (busy <= 0 || lastGpuNs < 0 || busy <= lastGpuNs || dt !in 1..5_000_000_000L) null
            else ((busy - lastGpuNs) * 100 / dt).toInt().coerceIn(0, 100)
        lastGpuNs = busy; lastGpuAt = now
        return load
    }

    private var heat: Int? = null
    private var heatAt = 0L

    /** Android's own heat reading in percent: at 100 it slows the device down. Asked every 5 s; more often it answers nothing. */
    fun heat(context: android.content.Context): Int? {
        val now = android.os.SystemClock.elapsedRealtime()
        if (android.os.Build.VERSION.SDK_INT < 30 || (heatAt != 0L && now - heatAt < 5000)) return heat
        heatAt = now
        val h = runCatching {
            (context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).getThermalHeadroom(0)
        }.getOrDefault(Float.NaN)
        heat = if (h.isNaN() || h <= 0f) null else (h * 100).toInt()
        return heat
    }

    fun batteryTemp(context: android.content.Context): Int? = runCatching {
        context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.let { it / 10 }
    }.getOrNull()

    /** Android's heat level, 0 (none) to 6, for devices whose heat reading above stays empty (RG 477V). */
    fun heatLevel(context: android.content.Context): Int? = if (android.os.Build.VERSION.SDK_INT < 29) null else runCatching {
        (context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus
    }.getOrNull()

    /** Hottest CPU core zone, in degrees. */
    fun cpuTemp(): Int? = runCatching {
        val zones = cpuZones ?: File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }
            .orEmpty().filter {
                runCatching { File(it, "type").readText().trim() }.getOrDefault("").let { t -> t.startsWith("cpu-") || t.startsWith("cpuss") }
            }.also { cpuZones = it }
        zones.mapNotNull { runCatching { File(it, "temp").readText().trim().toLong() }.getOrNull() }
            .maxOrNull()?.let { milli(it) }
    }.getOrNull()

    private var lastGpuTotal = -1L

    /** Busy share from kgsl's "busy total" counters. Null when the driver leaves them frozen,
     *  which the Odin 3 does while a game runs; the HUD then shows the GPU clock instead. */
    fun gpuLoad(): Int? = runCatching {
        val (busy, total) = File("/sys/class/kgsl/kgsl-3d0/gpubusy").readText().trim().split(Regex("\\s+")).map { it.toLong() }
        val live = total > 0 && total != lastGpuTotal
        lastGpuTotal = total
        if (live) (busy * 100 / total).toInt().coerceIn(0, 100) else null
    }.getOrNull()

    fun gpuMhz(): Int? = runCatching {
        (File("/sys/class/kgsl/kgsl-3d0/gpuclk").readText().trim().toLong() / 1_000_000).toInt()
    }.getOrNull()

    fun gpuTemp(): Int? = runCatching {
        milli(File("/sys/class/kgsl/kgsl-3d0/temp").readText().trim().toLong())
    }.getOrNull()

    private fun milli(raw: Long): Int = when {
        raw > 10_000 -> (raw / 1000).toInt()
        raw > 1_000 -> (raw / 100).toInt()
        else -> raw.toInt()
    }
}

/** "AYN Odin3", "Retroid Pocket 5": the maker (short ones in capitals) and the model, without
 *  repeating the maker when the model already starts with it. */
private val deviceName: String by lazy {
    val maker = android.os.Build.MANUFACTURER.orEmpty().trim()
    val model = android.os.Build.MODEL.orEmpty().trim()
    val shownMaker = if (maker.length <= 4) maker.uppercase() else maker.replaceFirstChar { it.uppercase() }
    when {
        maker.isEmpty() -> model
        model.startsWith(maker, ignoreCase = true) -> model
        else -> "$shownMaker $model"
    }
}

private val Good = Color(0xFF8BD450)
private val Warn = Color(0xFFF2B33D)
private val Bad = Color(0xFFFF5A55)
/** Against the game's own full speed, [target]: at 30, a game made for 30 is as green as one at 60. */
private fun fpsColor(f: Float, target: Float) = when { f >= target * 0.95f -> Good; f >= target * 0.75f -> Warn; else -> Bad }
private fun tempColor(t: Int) = when { t < 65 -> Color.White.copy(alpha = 0.8f); t < 80 -> Warn; else -> Bad }

@Composable
fun CamHud() {
    Hud.load()
    val preset = Hud.preset.value
    val state = MainActivityRuntime.eState.value
    val running = state == EmuState.RUNNING
    if (preset == Hud.Preset.Off || preset == Hud.Preset.Debug || !running) return
    if (com.armsx2.ui.WindowImpl.overlayVisible.value) return

    val context = androidx.compose.ui.platform.LocalContext.current
    val sample = remember { mutableStateOf(HudSample()) }
    val frameTimes = remember { mutableStateOf(List(40) { 16.7f }) }
    val tick = remember { mutableIntStateOf(0) }
    val serial = MainActivityRuntime.currentGame.value?.serial.orEmpty()
    val fullSpeed = remember(serial) { Hud.fullSpeed(serial) }

    LaunchedEffect(preset, serial) {
        var lastFrames = runCatching { com.armsx3.core.ARMSX3.instance.getPresentedFrames() }.getOrDefault(0L)
        var lastNs = System.nanoTime()
        var slow = 0
        while (true) {
            delay(500)
            val frames = runCatching { com.armsx3.core.ARMSX3.instance.getPresentedFrames() }.getOrDefault(lastFrames)
            val now = System.nanoTime()
            val fps = ((frames - lastFrames) * 1e9 / (now - lastNs).coerceAtLeast(1)).toFloat().coerceIn(0f, 240f)
            lastFrames = frames; lastNs = now
            fullSpeed.add(fps)
            var s = sample.value.copy(fps = fps)
            if (preset == Hud.Preset.Full && slow++ % 2 == 0) {
                // Once a second: the file reads.
                s = withContext(Dispatchers.IO) {
                    s.copy(
                        cpuLoad = HwStats.cpuLoad() ?: HwStats.ownCpuLoad(),
                        cpuTemp = HwStats.cpuTemp(),
                        gpuLoad = HwStats.gpuLoad() ?: HwStats.timedGpuLoad(),
                        gpuTemp = HwStats.gpuTemp(),
                        gpuMhz = HwStats.gpuMhz(),
                        batteryTemp = HwStats.batteryTemp(context),
                        heat = HwStats.heat(context),
                        heatLevel = HwStats.heatLevel(context),
                        battery = runCatching {
                            (context.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager)
                                .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                        }.getOrNull(),
                    )
                }
            }
            sample.value = s
            if (fps > 0.5f) frameTimes.value = frameTimes.value.drop(1) + (1000f / fps)
            tick.intValue++
        }
    }

    val align = when (Hud.corner.value) {
        Hud.Corner.TopLeft -> Alignment.TopStart
        Hud.Corner.TopRight -> Alignment.TopEnd
        Hud.Corner.BottomLeft -> Alignment.BottomStart
        Hud.Corner.BottomRight -> Alignment.BottomEnd
    }
    val s = sample.value
    val speedColor = fpsColor(s.fps, fullSpeed.fps)
    // HUD size: every text size, gap and the sparkline scale together.
    val k = Hud.sizePct.intValue / 100f
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = (13 * k).sp, color = Color.White.copy(alpha = 0.85f))

    Box(Modifier.fillMaxSize().padding(14.dp), contentAlignment = align) {
        if (preset == Hud.Preset.Minimal) {
            Text(
                "%.0f".format(s.fps),
                style = mono.copy(fontSize = (18 * k).sp, fontWeight = FontWeight.Bold, color = speedColor),
                modifier = Modifier.background(Color.Black.copy(alpha = Hud.backing.value.alpha * 0.7f), RoundedCornerShape((6 * k).dp))
                    .padding(horizontal = (7 * k).dp, vertical = (1 * k).dp),
            )
            return@Box
        }
        // OSD style (user, 2026-12-05, after a PCSX2-type overlay): "Label:value" lines hugging
        // the screen edge, dim labels, bright values, a dark shadow instead of a plate.
        val right = Hud.corner.value == Hud.Corner.TopRight || Hud.corner.value == Hud.Corner.BottomRight
        val osd = mono.copy(
            fontSize = (14 * k).sp,
            color = Color.White,
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.9f), Offset(1.5f * k, 1.5f * k), 3f * k),
        )
        val small = osd.copy(fontSize = (11 * k).sp)
        // Labels in full white: the dim grey looked dull (user, 2026-12-05).
        val label = Color.White
        val gap = (3 * k).dp
        Column(
            Modifier.background(Color.Black.copy(alpha = Hud.backing.value.alpha * 0.6f), RoundedCornerShape((8 * k).dp))
                .padding(horizontal = (8 * k).dp, vertical = (5 * k).dp),
            horizontalAlignment = if (right) Alignment.End else Alignment.Start,
        ) {
            OsdLine(
                osd,
                "FPS - " to label,
                "%.0f".format(s.fps) to speedColor,
                " | " to label,
                (if (s.fps > 0.5f) "%.1fms".format(1000f / s.fps) else "--ms") to Color.White,
            )
            // The frame-time sparkline is Full only (user, 2026-12-05).
            if (preset == Hud.Preset.Full) {
                Spacer(Modifier.height(gap))
                Sparkline(frameTimes.value, k, speedColor, 1000f / fullSpeed.fps)
            }
            Spacer(Modifier.height(gap))
            // Version, device, driver: the bigger lines. Red version, PS3-blue device, orange driver.
            OsdLine(osd, "cAmSX3 " to CamRed, com.armsx2.BuildConfig.VERSION_NAME to CamRed)
            // Device and driver in plain white (user, 2026-12-06).
            OsdLine(osd, "Device - " to label, deviceName to Color.White)
            OsdLine(osd, "Driver - " to label, Hud.driverLabel to Color.White)
            if (preset == Hud.Preset.Full) {
                Spacer(Modifier.height(gap))
                // CPU / GPU / BAT: the small lines.
                StatLine(small, label, "CPU - ", s.cpuLoad?.let { "$it%" }, s.cpuTemp)
                StatLine(small, label, "GPU - ", s.gpuLoad?.let { "$it%" } ?: s.gpuMhz?.let { "${it}MHz" }, s.gpuTemp)
                // Chips that show apps no temperature: Android's heat reading instead.
                if (s.cpuTemp == null && s.gpuTemp == null) {
                    val level = s.heatLevel
                    if (s.heat != null) {
                        OsdLine(small, "HEAT - " to label, "${s.heat}% of limit" to (if (s.heat < 85) Color.White else if (s.heat < 100) Warn else Bad))
                    } else if (level != null) {
                        val name = listOf("normal", "light", "moderate", "severe", "critical", "emergency", "shutdown").getOrElse(level) { "level $level" }
                        OsdLine(small, "HEAT - " to label, name to (if (level < 2) Color.White else if (level == 2) Warn else Bad))
                    }
                }
                StatLine(small, label, "BAT - ", s.battery?.let { "$it%" }, s.batteryTemp)
            }
        }
    }
}

/** One OSD line made of coloured pieces, e.g. "FPS - " dim + "60" green. */
@Composable
private fun OsdLine(style: TextStyle, vararg parts: Pair<String, Color>) {
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            parts.forEach { (text, color) ->
                pushStyle(androidx.compose.ui.text.SpanStyle(color = color)); append(text); pop()
            }
        },
        style = style,
        maxLines = 1,
    )
}

/** "CPU - 50% | 76°C"; the temperature is coloured by heat. */
@Composable
private fun StatLine(style: TextStyle, label: Color, name: String, load: String?, temp: Int?) {
    if (load == null && temp == null) return
    val parts = mutableListOf(name to label, (load ?: "--") to Color.White)
    if (temp != null) {
        parts += " | " to label
        parts += "$temp°C" to tempColor(temp)
    }
    OsdLine(style, *parts.toTypedArray())
}

@Composable
private fun Sparkline(values: List<Float>, k: Float, color: Color, normalMs: Float) {
    Canvas(Modifier.width((120 * k).dp).height((18 * k).dp)) {
        // Spikes point up: 0 ms at the bottom, twice the game's normal frame time at the top; the normal one faint.
        fun y(ms: Float) = size.height * (1f - (ms / (normalMs * 2f)).coerceIn(0f, 1f))
        drawLine(Color.White.copy(alpha = 0.15f), Offset(0f, y(normalMs)), Offset(size.width, y(normalMs)), 1f)
        if (values.size < 2) return@Canvas
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        drawPath(path, color, style = Stroke(width = (1.5f * k).dp.toPx()))
    }
}
