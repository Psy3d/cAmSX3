package com.armsx3.cabinet

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import com.armsx2.R

/**
 * The sting that plays with [CamBootSplash]. Ten of our own sounds (made for cAmSX3, timed to the
 * splash: wordmark at 0.35 s, red bar 0.85-1.45 s, fade from 2.55 s, ~3.4 s with the tail).
 *
 * Order: [FIRST] plays on the very first splash. Then every other sound once, in random order.
 * After all have played once, it is fully random, never the same sound twice in a row.
 *
 * The player lives here, not in the splash activity, so the tail can ring out over the home
 * screen after the splash closes. Media volume; transient focus so other audio ducks.
 */
object SplashSound {
    private const val PREFS = "ARMSX2"
    private const val KEY_ENABLED = "camsx3.splashSound.enabled"
    private const val KEY_PLAYED = "camsx3.splashSound.played"
    private const val KEY_LAST = "camsx3.splashSound.last"

    private const val FIRST = "resolve"
    private val SOUNDS: Map<String, Int> = linkedMapOf(
        "resolve" to R.raw.splash_resolve,
        "thinking" to R.raw.splash_thinking,
        "constellation" to R.raw.splash_constellation,
        "conversation" to R.raw.splash_conversation,
        "bloom" to R.raw.splash_bloom,
        "kind_spark" to R.raw.splash_kind_spark,
        "dreamy" to R.raw.splash_dreamy,
        "swirl" to R.raw.splash_swirl,
        "cinematic" to R.raw.splash_cinematic,
        "arcade" to R.raw.splash_arcade,
    )

    /** Backs the App settings toggle. Default on. */
    val enabled = mutableStateOf(true)

    private var player: MediaPlayer? = null
    private val main = Handler(Looper.getMainLooper())

    private var appContext: Context? = null

    fun load(context: Context) {
        appContext = context.applicationContext
        enabled.value = prefs(context).getBoolean(KEY_ENABLED, true)
    }

    fun set(value: Boolean) {
        enabled.value = value
        appContext?.let { prefs(it).edit { putBoolean(KEY_ENABLED, value) } }
        if (!value) stop()
    }

    /** Picks the next sound by the rotation rules and records it as played. */
    internal fun next(context: Context): String {
        val p = prefs(context)
        val played = p.getString(KEY_PLAYED, "").orEmpty().split(',').filter { it in SOUNDS }.toSet()
        val last = p.getString(KEY_LAST, null)
        val pick = when {
            FIRST !in played -> FIRST
            else -> {
                val fresh = SOUNDS.keys.filter { it !in played }
                if (fresh.isNotEmpty()) fresh.random()
                else SOUNDS.keys.filter { it != last }.random()
            }
        }
        p.edit {
            putString(KEY_PLAYED, (played + pick).joinToString(","))
            putString(KEY_LAST, pick)
        }
        return pick
    }

    /** Starts the next sting, if the player has it on. Safe to call from the main thread. */
    fun play(context: Context) {
        val app = context.applicationContext
        if (!prefs(app).getBoolean(KEY_ENABLED, true)) return
        stop()
        val res = SOUNDS[next(app)] ?: return
        runCatching {
            val mp = MediaPlayer()
            app.resources.openRawResourceFd(res).use { fd ->
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
            mp.setOnCompletionListener { release(app) }
            mp.setOnErrorListener { _, _, _ -> release(app); true }
            mp.prepare() // a 3 s PCM clip from the APK: quick
            requestFocus(app)
            mp.start()
            player = mp
        }.onFailure { release(app) }
    }

    /** The splash was skipped: fade the sting out quickly instead of cutting it. */
    fun fadeOut(context: Context, ms: Long = 450) {
        val mp = player ?: return
        val app = context.applicationContext
        val steps = 9
        for (i in 1..steps) {
            main.postDelayed({
                if (player === mp) {
                    val v = 1f - i / steps.toFloat()
                    runCatching { mp.setVolume(v, v) }
                    if (i == steps) release(app)
                }
            }, ms * i / steps)
        }
    }

    private fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    private fun release(app: Context) {
        stop()
        @Suppress("DEPRECATION")
        runCatching { (app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.abandonAudioFocus(null) }
    }

    @Suppress("DEPRECATION")
    private fun requestFocus(app: Context) {
        runCatching {
            (app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.requestAudioFocus(
                null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
