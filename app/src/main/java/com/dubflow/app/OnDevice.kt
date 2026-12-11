package com.dubflow.app

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

// ---------- phone resources ----------

data class DeviceInfo(val cores: Int, val ramTotalMb: Long, val ramFreeMb: Long, val storageFreeMb: Long, val abi: String)

object DeviceStats {
    fun read(context: Context): DeviceInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val free = runCatching { StatFs(context.filesDir.absolutePath).availableBytes / 1_048_576L }.getOrDefault(0L)
        return DeviceInfo(
            Runtime.getRuntime().availableProcessors(), mi.totalMem / 1_048_576L, mi.availMem / 1_048_576L,
            free, Build.SUPPORTED_ABIS.firstOrNull() ?: ""
        )
    }
}

object AudioStats {
    fun peak(samples: ShortArray): Int {
        var p = 0
        for (s in samples) {
            val a = if (s.toInt() < 0) -s.toInt() else s.toInt()
            if (a > p) p = a
        }
        return p
    }
}

/** Minimal RIFF/WAV reader (16-bit PCM, any channel count mixed to mono). */
object WavReader {
    private fun le16(b: ByteArray, i: Int): Int = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
    private fun le32(b: ByteArray, i: Int): Int = le16(b, i) or (le16(b, i + 2) shl 16)

    fun parse(b: ByteArray): Pcm {
        if (b.size < 44 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF") error("The speech engine did not return WAV audio.")
        var pos = 12
        var rate = 22050
        var ch = 1
        var bits = 16
        var dataStart = -1
        var dataLen = 0
        while (pos + 8 <= b.size) {
            val id = String(b, pos, 4, Charsets.US_ASCII)
            val len = le32(b, pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                ch = le16(b, body + 2)
                rate = le32(b, body + 4)
                bits = le16(b, body + 14)
            } else if (id == "data") {
                dataStart = body
                dataLen = if (len <= 0 || body + len > b.size) b.size - body else len
                break
            }
            if (len < 0) break
            pos = body + len + (len and 1)
        }
        if (dataStart < 0) error("The speech engine returned no audio data.")
        if (bits != 16) error("Unsupported speech format ($bits-bit).")
        val c = ch.coerceAtLeast(1)
        val frames = dataLen / (2 * c)
        val out = ShortArray(frames)
        for (f in 0 until frames) {
            var s = 0
            for (k in 0 until c) s += le16(b, dataStart + (f * c + k) * 2).toShort().toInt()
            out[f] = (s / c).toShort()
        }
        return Pcm(out, rate)
    }
}

// ---------- on-device voice (Android TextToSpeech, runs on the phone's CPU, no key, no internet) ----------

class OnDeviceTts(private val context: Context) {
    companion object { const val PROVIDER = "Phone voice" }

    private var engine: TextToSpeech? = null
    private var female: Voice? = null
    private var male: Voice? = null
    private var baseVoice: Voice? = null
    private var splitByVoice = false

    private fun loc(lang: String, region: String = ""): Locale {
        val b = Locale.Builder().setLanguage(lang)
        if (region.isNotEmpty()) b.setRegion(region)
        return b.build()
    }

    private fun candidates(code: String): List<Locale> = when (code) {
        "bn" -> listOf(loc("bn", "BD"), loc("bn", "IN"), loc("bn"))
        "hi" -> listOf(loc("hi", "IN"), loc("hi"))
        "en" -> listOf(Locale.US, Locale.UK, Locale.ENGLISH)
        "ur" -> listOf(loc("ur", "PK"), loc("ur", "IN"), loc("ur"))
        "es" -> listOf(loc("es", "ES"), loc("es", "US"), loc("es"))
        "pt" -> listOf(loc("pt", "BR"), loc("pt", "PT"), loc("pt"))
        "zh" -> listOf(Locale.SIMPLIFIED_CHINESE, Locale.CHINESE)
        "ta" -> listOf(loc("ta", "IN"), loc("ta"))
        "te" -> listOf(loc("te", "IN"), loc("te"))
        "mr" -> listOf(loc("mr", "IN"), loc("mr"))
        "pa" -> listOf(loc("pa", "IN"), loc("pa"))
        else -> listOf(loc(code))
    }

    /** Starts the phone's speech engine for [language]. Returns an error message, or null when ready. */
    fun start(language: String): String? {
        val latch = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        val e = TextToSpeech(context.applicationContext) { s ->
            status = s
            latch.countDown()
        }
        engine = e
        if (!latch.await(20, TimeUnit.SECONDS)) return "The phone's speech engine did not start in time."
        if (status != TextToSpeech.SUCCESS) {
            return "This phone has no speech engine. Install \"Speech Services by Google\" from the Play Store."
        }
        var chosen: Locale? = null
        for (l in candidates(Languages.code(language))) {
            if (e.isLanguageAvailable(l) >= TextToSpeech.LANG_AVAILABLE) {
                chosen = l
                break
            }
        }
        val loc = chosen ?: return "No offline $language voice is installed. Use \"Phone voice settings\" in Settings to download it."
        if (e.setLanguage(loc) < TextToSpeech.LANG_AVAILABLE) return "The phone could not load the $language voice."
        e.setSpeechRate(1.0f)
        baseVoice = runCatching { e.getVoice() }.getOrNull()
        val voices: List<Voice> = runCatching { e.getVoices()?.toList() }.getOrNull().orEmpty()
            .filter { it.locale.language == loc.language && !it.isNetworkConnectionRequired }
            .sortedByDescending { if (it.locale.country == loc.country) 1 else 0 }
        female = voices.firstOrNull { it.name.contains("female", true) }
        male = voices.firstOrNull { it.name.contains("male", true) && !it.name.contains("female", true) }
        splitByVoice = female != null && male != null
        return null
    }

    private fun apply(g: Gender) {
        val e = engine ?: return
        if (splitByVoice) {
            e.setVoice(if (g == Gender.FEMALE) female else male)
            e.setPitch(1.0f)
        } else {
            baseVoice?.let { e.setVoice(it) }
            e.setPitch(if (g == Gender.FEMALE) 1.12f else 0.78f)
        }
    }

    private fun trim(s: ShortArray): ShortArray {
        val th = 160
        var a = 0
        var b = s.size
        while (a < b && Math.abs(s[a].toInt()) < th) a++
        while (b > a && Math.abs(s[b - 1].toInt()) < th) b--
        if (a >= b) return s
        return s.copyOfRange(maxOf(0, a - 600), minOf(s.size, b + 1500))
    }

    fun speak(text: String, gender: Gender): SpeechResult {
        val e = engine ?: return SpeechResult(null, PROVIDER, "The speech engine is not running.")
        val out = File(context.cacheDir, "tts_${System.nanoTime()}.wav")
        return try {
            apply(gender)
            val id = "dub${System.nanoTime()}"
            val latch = CountDownLatch(1)
            var err: String? = null
            e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == id) latch.countDown()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == id) {
                        err = "The speech engine failed on this line."
                        latch.countDown()
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (utteranceId == id) {
                        err = "The speech engine failed on this line (code $errorCode)."
                        latch.countDown()
                    }
                }
            })
            if (e.synthesizeToFile(text, Bundle(), out, id) != TextToSpeech.SUCCESS) {
                return SpeechResult(null, PROVIDER, "The speech engine rejected this line.")
            }
            if (!latch.await(90, TimeUnit.SECONDS)) return SpeechResult(null, PROVIDER, "The speech engine timed out.")
            val problem = err
            if (problem != null) return SpeechResult(null, PROVIDER, problem)
            val pcm = WavReader.parse(out.readBytes())
            val samples = trim(pcm.samples)
            if (samples.size < 400 || AudioStats.peak(samples) < 100) {
                return SpeechResult(null, PROVIDER, "The phone voice produced silence. Download the voice data in phone Settings.")
            }
            SpeechResult(Pcm(samples, pcm.rate), PROVIDER, null)
        } catch (t: Throwable) {
            SpeechResult(null, PROVIDER, t.message ?: "Phone voice error")
        } finally {
            out.delete()
        }
    }

    fun shutdown() {
        runCatching { engine?.stop() }
        runCatching { engine?.shutdown() }
        engine = null
    }
}

// ---------- on-device translation (Google ML Kit; the language pack is downloaded once, then it works offline) ----------

object OnDeviceTranslator {
    private fun <T> await(task: Task<T>, seconds: Long): T = try {
        Tasks.await(task, seconds, TimeUnit.SECONDS)
    } catch (e: ExecutionException) {
        throw IllegalStateException(e.cause?.message ?: e.message ?: "Offline translation failed.", e.cause ?: e)
    } catch (e: TimeoutException) {
        throw IllegalStateException("Timed out. The first translation needs internet to download the language pack (about 30 MB).")
    }

    private fun detect(text: String): String? {
        val client = LanguageIdentification.getClient()
        return try {
            val tag = await(client.identifyLanguage(text.take(800)), 30)
            if (tag == "und") null else tag
        } finally {
            runCatching { client.close() }
        }
    }

    fun translate(
        texts: List<String>, sourceName: String, targetName: String,
        onStatus: (Float?, String) -> Unit, cancelled: () -> Boolean
    ): List<String> {
        val tgt = TranslateLanguage.fromLanguageTag(Languages.code(targetName))
            ?: error("Offline translation does not support $targetName yet. Switch the engine to Cloud APIs.")
        var srcCode = Languages.code(sourceName)
        if (srcCode == "auto") {
            onStatus(null, "Detecting the spoken language…")
            srcCode = detect(texts.joinToString(" ")) ?: error("Could not detect the language. Pick it in the From box.")
        }
        val src = TranslateLanguage.fromLanguageTag(srcCode)
            ?: error("Offline translation does not support the source language ($srcCode).")
        if (src == tgt) return texts
        val translator = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(tgt).build()
        )
        try {
            onStatus(null, "Preparing the language pack (first time only)…")
            await(translator.downloadModelIfNeeded(DownloadConditions.Builder().build()), 900)
            val out = ArrayList<String>(texts.size)
            for ((i, t) in texts.withIndex()) {
                if (cancelled()) throw CancelledException()
                out.add(if (t.isBlank()) t else await(translator.translate(t), 60))
                onStatus((i + 1).toFloat() / texts.size, "Translating on this phone…")
            }
            return out
        } finally {
            runCatching { translator.close() }
        }
    }
}
