package com.armsx3

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * cAmSX3: download the official PS3 system software (PS3UPDAT.PUP) straight from Sony.
 *
 * Same idea as EmuCoreC's first-run download: the file is Sony's own, fetched from the URL that
 * the official PlayStation support page links to. Nothing is bundled. Sony's legacy PS3 host has
 * an invalid TLS certificate, so when the official URL fails the same path is fetched from the
 * Akamai edge that serves it, with the PS3 host name in the Host header.
 *
 * The result is only handed on if its size and SHA-256 match Sony's 4.93 image exactly.
 */
object FirmwareDownload {
    const val VERSION = "4.93"
    private const val PATH =
        "/update/ps3/image/eu/2026_0318_a2b60b6ac1d2e49e230144345616927c/PS3UPDAT.PUP"
    private const val OFFICIAL_HOST = "deu01.ps3.update.playstation.net"
    private const val OFFICIAL_URL = "https://$OFFICIAL_HOST$PATH"
    private const val TRANSPORT_URL = "https://a248.e.akamai.net$PATH"
    const val SIZE_BYTES = 206_197_916L
    private const val SHA256 = "158471fd834f8ea8036136b6aab43cd86c7ba73d79ca30e0af3c0fe0001cf365"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    class Failure(message: String) : Exception(message)

    /**
     * Blocking. Returns the verified file in the app cache. [onProgress] gets 0..1.
     * Throws [Failure] with a user-readable reason.
     */
    fun download(context: Context, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "firmware").apply { mkdirs() }
        val target = File(dir, "PS3UPDAT.PUP")
        if (target.length() == SIZE_BYTES && sha256(target) == SHA256) {
            onProgress(1f)
            return target
        }
        val part = File(dir, "PS3UPDAT.PUP.part")
        part.delete()

        var lastError: String? = null
        for ((url, host) in listOf(OFFICIAL_URL to null, TRANSPORT_URL to OFFICIAL_HOST)) {
            try {
                fetch(url, host, part, onProgress)
                lastError = null
                break
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                part.delete()
            }
        }
        if (lastError != null) throw Failure("Couldn't reach Sony's update server ($lastError).")

        if (part.length() != SIZE_BYTES) {
            part.delete()
            throw Failure("The download was incomplete. Try again.")
        }
        if (sha256(part) != SHA256) {
            part.delete()
            throw Failure("The downloaded file didn't match Sony's $VERSION firmware. Try again.")
        }
        target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        return target
    }

    /** Frees the ~200 MB copy once the core has installed it. */
    fun cleanup(context: Context) {
        runCatching { File(context.cacheDir, "firmware").deleteRecursively() }
    }

    private fun fetch(url: String, host: String?, out: File, onProgress: (Float) -> Unit) {
        val req = Request.Builder().url(url).get().apply {
            if (host != null) header("Host", host)
            header("User-Agent", "cAmSX3")
        }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw Failure("HTTP ${resp.code}")
            val body = resp.body ?: throw Failure("empty response")
            val total = body.contentLength().takeIf { it > 0 } ?: SIZE_BYTES
            body.byteStream().use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(256 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        val pct = (done * 100 / total).toInt()
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
