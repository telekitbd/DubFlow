package com.dubflow.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

data class ProviderConfig(
    val groqKey: String = "",
    val geminiKey: String = "",
    val geminiModel: String = "gemini-flash-latest",
    val hfToken: String = "",
    val libreUrl: String = "",
    val libreKey: String = "",
    val elevenKey: String = "",
    val elevenFemale: String = "",
    val elevenMale: String = "",
    val sarvamKey: String = "",
    val googleTtsKey: String = "",
    val azureKey: String = "",
    val azureRegion: String = ""
) {
    fun ttsProviders(): List<String> {
        val l = ArrayList<String>()
        if (elevenKey.isNotBlank() && (elevenFemale.isNotBlank() || elevenMale.isNotBlank())) l.add("ElevenLabs")
        if (sarvamKey.isNotBlank()) l.add("Sarvam AI")
        if (googleTtsKey.isNotBlank()) l.add("Google Cloud TTS")
        if (azureKey.isNotBlank() && azureRegion.isNotBlank()) l.add("Azure Speech")
        if (geminiKey.isNotBlank()) l.add("Gemini voices")
        return l
    }
}

class Pcm(val samples: ShortArray, val rate: Int)
class SpeechResult(val pcm: Pcm?, val provider: String, val error: String?)
class SpeakerTranscript(val segments: List<Segment>, val genders: Map<String, Gender>)

/** Optional, user-keyed provider adapters. No shared credentials are embedded in the APK. */
class AiProviderClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.MINUTES)
        .readTimeout(5, TimeUnit.MINUTES)
        .callTimeout(15, TimeUnit.MINUTES)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun cancelAll() {
        http.dispatcher.cancelAll()
    }

    // ---------- transcription ----------

    /** Groq Whisper large-v3 with segment timestamps. File limit: 25 MB on the free tier. */
    fun transcribeGroq(audio: File, spokenLanguage: String, cfg: ProviderConfig): List<Segment> {
        require(cfg.groqKey.isNotBlank()) { "Add your Groq API key in Settings." }
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "speech.m4a", audio.asRequestBody("audio/mp4".toMediaType()))
            .addFormDataPart("model", "whisper-large-v3")
            .addFormDataPart("response_format", "verbose_json")
            .addFormDataPart("temperature", "0")
        val code = Languages.code(spokenLanguage)
        if (code != "auto") builder.addFormDataPart("language", code)
        val req = Request.Builder().url("https://api.groq.com/openai/v1/audio/transcriptions")
            .addHeader("Authorization", "Bearer ${cfg.groqKey.trim()}")
            .post(builder.build()).build()
        val json = JSONObject(executeText(req, "Groq"))
        val out = ArrayList<Segment>()
        val segs = json.optJSONArray("segments")
        if (segs != null) {
            for (i in 0 until segs.length()) {
                val s = segs.getJSONObject(i)
                val text = s.optString("text").trim()
                if (text.isBlank()) continue
                out.add(Segment((s.optDouble("start", 0.0) * 1000).toLong(), (s.optDouble("end", 0.0) * 1000).toLong(), "Speaker 1", text))
            }
        }
        if (out.isEmpty()) {
            val t = json.optString("text").trim()
            if (t.isNotBlank()) out.add(Segment(0L, 0L, "Speaker 1", t))
        }
        return out
    }

    fun transcribeHuggingFace(audio: File, cfg: ProviderConfig): String {
        require(cfg.hfToken.isNotBlank()) { "Add a Hugging Face token in Settings." }
        val body = audio.readBytes().toRequestBody("audio/mp4".toMediaType())
        val req = Request.Builder().url("https://router.huggingface.co/hf-inference/models/openai/whisper-large-v3")
            .addHeader("Authorization", "Bearer ${cfg.hfToken.trim()}").post(body).build()
        val text = JSONObject(executeText(req, "Hugging Face")).optString("text").trim()
        if (text.isBlank()) error("Whisper returned no transcript.")
        return text
    }

    /** Gemini listens to the audio and returns timestamped lines with speaker labels and estimated gender. */
    fun detectSpeakersGemini(audio: File, spokenLanguage: String, cfg: ProviderConfig): SpeakerTranscript {
        require(cfg.geminiKey.isNotBlank()) { "Add your Gemini API key in Settings." }
        if (audio.length() > 14L * 1024 * 1024) {
            error("Audio is too long for Gemini inline upload (about 55 minutes max). Use Groq Whisper instead.")
        }
        val b64 = Base64.getEncoder().encodeToString(audio.readBytes())
        val langHint = if (Languages.code(spokenLanguage) == "auto") "Detect the spoken language automatically."
        else "The spoken language is $spokenLanguage."
        val prompt = "Transcribe the speech in this audio. $langHint Do not translate. " +
            "Split it into utterances (one speaker turn each, ideally 2 to 15 seconds). " +
            "Identify the distinct speakers, label them consistently as \"Speaker 1\", \"Speaker 2\", and so on, " +
            "and judge each speaker's gender as \"male\" or \"female\". " +
            "Return ONLY a JSON array. Each item: {\"start\":\"MM:SS\",\"end\":\"MM:SS\",\"speaker\":\"Speaker 1\",\"gender\":\"male\",\"text\":\"...\"}. " +
            "Timestamps must match the audio."
        val parts = JSONArray()
            .put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "audio/mp4").put("data", b64)))
        val arr = JSONArray(extractJsonArray(geminiGenerate(cfg, parts)))
        val segs = ArrayList<Segment>()
        val votes = HashMap<String, IntArray>() // [male, female]
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val text = o.optString("text").trim()
            if (text.isBlank()) continue
            val speaker = TranscriptUtils.normalizeSpeaker(o.optString("speaker"))
            val start = TranscriptUtils.parseClock(o.optString("start"))
            var end = TranscriptUtils.parseClock(o.optString("end"))
            if (end <= start) end = start + TranscriptUtils.estimateMs(text)
            segs.add(Segment(start, end, speaker, text))
            val g = o.optString("gender").lowercase()
            val v = votes.getOrPut(speaker) { IntArray(2) }
            if (g.startsWith("m")) v[0]++ else if (g.startsWith("f")) v[1]++
        }
        if (segs.isEmpty()) error("Gemini returned no speech.")
        val genders = HashMap<String, Gender>()
        for ((sp, v) in votes) {
            if (v[0] + v[1] > 0) genders[sp] = if (v[0] > v[1]) Gender.MALE else Gender.FEMALE
        }
        return SpeakerTranscript(segs, genders)
    }

    // ---------- translation ----------

    fun translateSegments(
        segments: List<Segment>, source: String, target: String, cfg: ProviderConfig,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ): List<Segment> {
        val useGemini = cfg.geminiKey.isNotBlank()
        require(useGemini || cfg.libreUrl.isNotBlank()) { "Add a Gemini API key (free) or a LibreTranslate URL in Settings." }
        val out = ArrayList<Segment>(segments.size)
        var done = 0
        for (batch in segments.chunked(40)) {
            if (cancelled()) throw CancelledException()
            val texts = batch.map { it.text }
            val translated = if (useGemini) geminiTranslate(texts, source, target, cfg) else libreTranslate(texts, source, target, cfg)
            for (i in batch.indices) {
                val t = translated.getOrNull(i)
                out.add(batch[i].copy(text = if (t.isNullOrBlank()) batch[i].text else t))
            }
            done += batch.size
            onProgress(done.toFloat() / segments.size)
        }
        return out
    }

    private fun geminiTranslate(texts: List<String>, source: String, target: String, cfg: ProviderConfig): List<String> {
        val from = if (Languages.code(source) == "auto") "" else "from $source "
        val prompt = "Translate each string in this JSON array ${from}into $target. It is dialogue for video dubbing: " +
            "use natural spoken $target, keep the meaning and a similar length, keep names and numbers. " +
            "Return ONLY a JSON array with exactly ${texts.size} strings in the same order.\n\n" + JSONArray(texts).toString()
        val raw = geminiGenerate(cfg, JSONArray().put(JSONObject().put("text", prompt)))
        val arr = runCatching { JSONArray(extractJsonArray(raw)) }.getOrNull()
        if (arr != null && arr.length() == texts.size) return List(texts.size) { arr.optString(it) }
        if (texts.size > 1) {
            val mid = texts.size / 2
            return geminiTranslate(texts.subList(0, mid), source, target, cfg) +
                geminiTranslate(texts.subList(mid, texts.size), source, target, cfg)
        }
        if (arr != null && arr.length() >= 1) return listOf(arr.optString(0))
        error("Gemini returned an unexpected translation format.")
    }

    private fun libreTranslate(texts: List<String>, source: String, target: String, cfg: ProviderConfig): List<String> {
        val body = JSONObject().put("q", JSONArray(texts)).put("source", Languages.code(source))
            .put("target", Languages.code(target)).put("format", "text")
        if (cfg.libreKey.isNotBlank()) body.put("api_key", cfg.libreKey)
        val req = Request.Builder().url(cfg.libreUrl.trim()).post(body.toString().toRequestBody(jsonType)).build()
        val t = JSONObject(executeText(req, "LibreTranslate")).get("translatedText")
        return if (t is JSONArray) List(t.length()) { t.optString(it) } else listOf(t.toString())
    }

    // ---------- Gemini helpers ----------

    private fun geminiGenerate(cfg: ProviderConfig, parts: JSONArray): String {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 0).put("responseMimeType", "application/json"))
        val model = cfg.geminiModel.trim().ifBlank { "gemini-flash-latest" }
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .addHeader("x-goog-api-key", cfg.geminiKey.trim())
            .post(body.toString().toRequestBody(jsonType)).build()
        val resp = executeText(req, "Gemini")
        val cand = JSONObject(resp).optJSONArray("candidates")?.optJSONObject(0)
        val ps = cand?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (ps != null) for (i in 0 until ps.length()) sb.append(ps.optJSONObject(i)?.optString("text").orEmpty())
        if (sb.isBlank()) error("Gemini returned no text: ${resp.take(200)}")
        return sb.toString()
    }

    private fun extractJsonArray(text: String): String {
        val a = text.indexOf('[')
        val b = text.lastIndexOf(']')
        return if (a >= 0 && b > a) text.substring(a, b + 1) else text
    }

    // ---------- text to speech (per line, PCM) ----------

    /** Tries configured voice providers in order; falls through on quota/network/provider errors. */
    fun synthesize(text: String, language: String, gender: Gender, cfg: ProviderConfig): SpeechResult {
        val attempts = ArrayList<Pair<String, () -> Pcm>>()
        if (cfg.elevenKey.isNotBlank() && (cfg.elevenFemale.isNotBlank() || cfg.elevenMale.isNotBlank())) {
            attempts.add("ElevenLabs" to { elevenLabs(text, gender, cfg) })
        }
        if (cfg.sarvamKey.isNotBlank()) attempts.add("Sarvam AI" to { sarvam(text, language, gender, cfg) })
        if (cfg.googleTtsKey.isNotBlank()) attempts.add("Google Cloud TTS" to { googleTts(text, language, gender, cfg) })
        if (cfg.azureKey.isNotBlank() && cfg.azureRegion.isNotBlank()) attempts.add("Azure Speech" to { azureTts(text, language, gender, cfg) })
        if (cfg.geminiKey.isNotBlank()) attempts.add("Gemini voices" to { geminiTts(text, gender, cfg) })
        if (attempts.isEmpty()) return SpeechResult(null, "None", "No voice provider is configured.")
        val errors = ArrayList<String>()
        for ((name, call) in attempts) {
            for (attempt in 1..2) {
                try {
                    return SpeechResult(call(), name, null)
                } catch (t: Throwable) {
                    val m = t.message ?: "error"
                    if (attempt == 1 && (m.contains("HTTP 429") || m.contains("HTTP 5"))) {
                        Thread.sleep(1500)
                        continue
                    }
                    errors.add("$name: ${m.take(160)}")
                    break
                }
            }
        }
        return SpeechResult(null, "None", errors.joinToString(" | "))
    }

    /**
     * Gemini speech models: natural, human-sounding voices that pick the language from the text itself.
     * Uses the same free Gemini API key as translation. Model names change over time, so a few are tried in order.
     */
    private fun geminiTts(text: String, gender: Gender, cfg: ProviderConfig): Pcm {
        val voice = if (gender == Gender.FEMALE) "Kore" else "Orus"
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))
            .put(
                "generationConfig", JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig", JSONObject().put(
                            "voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))
                        )
                    )
            )
        var last: Throwable? = null
        for (model in listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts", "gemini-2.5-flash-preview-tts")) {
            try {
                val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                    .addHeader("x-goog-api-key", cfg.geminiKey.trim())
                    .post(body.toString().toRequestBody(jsonType)).build()
                val resp = JSONObject(executeText(req, "Gemini voices"))
                val parts = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                var data = ""
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data") ?: continue
                        val d = inline.optString("data")
                        if (d.isNotEmpty()) { data = d; break }
                    }
                }
                if (data.isEmpty()) error("Gemini voices returned no audio: ${resp.toString().take(160)}")
                val bytes = Base64.getDecoder().decode(data)
                val isWav = bytes.size > 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                    bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
                return if (isWav) parseWav(bytes) else Pcm(rawPcm(bytes), 24000)
            } catch (t: Throwable) {
                last = t
                val m = t.message ?: ""
                // Unknown or retired model name: try the next one. Anything else (bad key, quota) is reported as is.
                if (m.contains("HTTP 404") || m.contains("HTTP 400")) continue
                throw t
            }
        }
        throw last ?: IllegalStateException("Gemini voices failed")
    }

    private fun elevenLabs(text: String, gender: Gender, cfg: ProviderConfig): Pcm {
        val id = if (gender == Gender.FEMALE) cfg.elevenFemale.ifBlank { cfg.elevenMale } else cfg.elevenMale.ifBlank { cfg.elevenFemale }
        val payload = JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2")
            .put("voice_settings", JSONObject().put("stability", 0.5).put("similarity_boost", 0.75))
        val req = Request.Builder().url("https://api.elevenlabs.io/v1/text-to-speech/${id.trim()}?output_format=pcm_24000")
            .addHeader("xi-api-key", cfg.elevenKey.trim()).post(payload.toString().toRequestBody(jsonType)).build()
        return Pcm(rawPcm(executeBytes(req, "ElevenLabs")), 24000)
    }

    private fun googleTts(text: String, language: String, gender: Gender, cfg: ProviderConfig): Pcm {
        val tag = Languages.googleTag(language) ?: error("Google TTS does not support $language")
        val payload = JSONObject().put("input", JSONObject().put("text", text))
            .put("voice", JSONObject().put("languageCode", tag).put("ssmlGender", if (gender == Gender.FEMALE) "FEMALE" else "MALE"))
            .put("audioConfig", JSONObject().put("audioEncoding", "LINEAR16").put("sampleRateHertz", 24000))
        val req = Request.Builder().url("https://texttospeech.googleapis.com/v1/text:synthesize?key=${android.net.Uri.encode(cfg.googleTtsKey.trim())}")
            .post(payload.toString().toRequestBody(jsonType)).build()
        val b64 = JSONObject(executeText(req, "Google TTS")).getString("audioContent")
        return parseWav(Base64.getDecoder().decode(b64))
    }

    private fun azureTts(text: String, language: String, gender: Gender, cfg: ProviderConfig): Pcm {
        val voices = Languages.azureVoices(language)
        val voice = if (gender == Gender.FEMALE) voices.first else voices.second
        val lang = voice.substring(0, 5)
        val ssml = "<speak version='1.0' xml:lang='$lang'><voice xml:lang='$lang' name='$voice'>${xmlEscape(text)}</voice></speak>"
        val req = Request.Builder().url("https://${cfg.azureRegion.trim()}.tts.speech.microsoft.com/cognitiveservices/v1")
            .addHeader("Ocp-Apim-Subscription-Key", cfg.azureKey.trim())
            .addHeader("X-Microsoft-OutputFormat", "riff-24khz-16bit-mono-pcm")
            .addHeader("User-Agent", "DubFlow")
            .post(ssml.toRequestBody("application/ssml+xml".toMediaType())).build()
        return parseWav(executeBytes(req, "Azure"))
    }

    private fun sarvam(text: String, language: String, gender: Gender, cfg: ProviderConfig): Pcm {
        val tag = Languages.sarvamTag(language) ?: error("Sarvam AI does not support $language")
        val payload = JSONObject().put("inputs", JSONArray().put(text)).put("target_language_code", tag)
            .put("speaker", if (gender == Gender.FEMALE) "anushka" else "abhilash")
            .put("model", "bulbul:v2").put("enable_preprocessing", true)
        val req = Request.Builder().url("https://api.sarvam.ai/text-to-speech")
            .addHeader("api-subscription-key", cfg.sarvamKey.trim()).post(payload.toString().toRequestBody(jsonType)).build()
        val b64 = JSONObject(executeText(req, "Sarvam")).getJSONArray("audios").getString(0)
        return parseWav(Base64.getDecoder().decode(b64))
    }

    // ---------- HTTP + audio helpers ----------

    private fun friendlyHttp(name: String, code: Int, body: String): String = when (code) {
        401, 403 -> "$name rejected the API key (HTTP $code). Check the key in Settings."
        413 -> "$name says the upload is too large (HTTP 413)."
        429 -> "HTTP 429: $name rate limit or quota reached. Wait a bit and retry."
        else -> "HTTP $code from $name: ${body.take(200)}"
    }

    private fun executeBytes(request: Request, name: String): ByteArray = http.newCall(request).execute().use { r ->
        if (!r.isSuccessful) error(friendlyHttp(name, r.code, r.body?.string().orEmpty()))
        r.body?.bytes() ?: error("Empty response from $name")
    }

    private fun executeText(request: Request, name: String): String = http.newCall(request).execute().use { r ->
        val text = r.body?.string().orEmpty()
        if (!r.isSuccessful) error(friendlyHttp(name, r.code, text))
        text
    }

    private fun rawPcm(b: ByteArray): ShortArray {
        val n = b.size / 2
        val out = ShortArray(n)
        for (i in 0 until n) out[i] = ((b[2 * i].toInt() and 0xFF) or (b[2 * i + 1].toInt() shl 8)).toShort()
        return out
    }

    private fun le16(b: ByteArray, i: Int): Int = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
    private fun le32(b: ByteArray, i: Int): Int = le16(b, i) or (le16(b, i + 2) shl 16)

    private fun parseWav(b: ByteArray): Pcm {
        if (b.size < 44 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF") error("Provider did not return WAV audio.")
        var pos = 12
        var rate = 24000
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
                dataLen = if (len < 0 || body + len > b.size) b.size - body else len
                break
            }
            if (len < 0) break
            pos = body + len + (len and 1)
        }
        if (dataStart < 0) error("WAV audio has no data.")
        if (bits != 16) error("Unsupported WAV format ($bits-bit).")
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

    private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("'", "&apos;").replace("\"", "&quot;")
}
