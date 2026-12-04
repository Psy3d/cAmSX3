package com.armsx3.cabinet

import android.util.Log
import java.io.File

/**
 * cAmSX3: one-shot check of which hardware stats this app may read (SELinux decides, and adb
 * has more rights than an app). Result goes to logcat, tag "cAmSX3Hw". The HUD will only show
 * rows whose source is readable here.
 */
object HwProbe {
    private const val TAG = "cAmSX3Hw"
    @Volatile private var done = false

    private val files = listOf(
        "gpu_busy" to "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
        "gpu_temp" to "/sys/class/kgsl/kgsl-3d0/temp",
        "gpu_clock" to "/sys/class/kgsl/kgsl-3d0/gpuclk",
        "gpu_model" to "/sys/class/kgsl/kgsl-3d0/gpu_model",
        "cpu7_freq" to "/sys/devices/system/cpu/cpu7/cpufreq/scaling_cur_freq",
        "proc_stat" to "/proc/stat",
        "self_stat" to "/proc/self/stat",
    )

    fun run() {
        if (done) return
        done = true
        files.forEach { (name, path) ->
            val v = runCatching { File(path).bufferedReader().use { it.readLine() }?.trim() }
            Log.i(TAG, "$name: " + v.fold({ "OK '${it?.take(60)}'" }, { "DENIED (${it.javaClass.simpleName}: ${it.message})" }))
        }
        val zones = runCatching {
            File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }.orEmpty()
        }.getOrDefault(emptyArray())
        var readable = 0
        val sample = StringBuilder()
        zones.forEach { z ->
            val type = runCatching { File(z, "type").readText().trim() }.getOrNull()
            val temp = runCatching { File(z, "temp").readText().trim() }.getOrNull()
            if (type != null && temp != null) {
                readable++
                if (type.startsWith("cpu") || type.startsWith("gpu")) sample.append("$type=$temp ")
            }
        }
        Log.i(TAG, "thermal zones readable: $readable / ${zones.size}; ${sample.take(300)}")
    }
}
