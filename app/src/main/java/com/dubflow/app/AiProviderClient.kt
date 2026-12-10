package com.dubflow.app

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Optional, user-keyed provider adapters. No shared credentials are embedded in the APK. */
class AiProviderClient {
    private val http = OkHttpClient.Builder().callTimeout(180, TimeUnit.SECONDS).build()

    data class ProviderConfig(
        val elevenLabsKey: String = "", val elevenLabsVoiceId: String = "",
        val googleTtsKey: String = "", val azureKey: String = "", val azureRegion: String = "",
        val sarvamKey: String = "", val whisperToken: String = "", val libreTranslateUrl: String = "https://libretranslate.com/translate",
        val libreTranslateKey: String = ""
    )

    data class AudioResult(val bytes: ByteArray?, val provider: String, val error: String? = null)

    fun transcribeWithWhisper(context: Context, audioUri: Uri, token: String): Result<String> = runCatching {
        require(token.isNotBlank()) { "Add a Hugging Face token in API & Settings." }
        val bytes = context.contentResolver.openInputStream(audioUri)?.use { it.readBytes() } ?: error("Could not read the extracted audio.")
        val body = bytes.toRequestBody("audio/mp4".toMediaType())
        val request = Request.Builder().url("https://router.huggingface.co/hf-inference/models/openai/whisper-large-v3")
            .addHeader("Authorization", "Bearer $token").post(body).build()
        val response = executeText(request)
        val json = JSONObject(response)
        json.optString("text").takeIf { it.isNotBlank() } ?: error("Whisper returned no transcript: ${response.take(200)}")
    }

    fun translate(text: String, source: String, target: String, cfg: ProviderConfig): Result<String> = runCatching {
        require(text.isNotBlank()) { "Enter text to translate." }
        val body = JSONObject().apply {
            put("q", text); put("source", languageCode(source)); put("target", languageCode(target)); put("format", "text")
            if (cfg.libreTranslateKey.isNotBlank()) put("api_key", cfg.libreTranslateKey)
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(cfg.libreTranslateUrl).post(body).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("LibreTranslate returned HTTP ${response.code}")
            JSONObject(response.body?.string().orEmpty()).getString("translatedText")
        }
    }

    /** Tries configured voice providers in order; falls through on quota/network/provider errors. */
    fun generateSpeech(text: String, language: String, cfg: ProviderConfig): AudioResult {
        val attempts = mutableListOf<Pair<String, () -> ByteArray>>()
        if (cfg.elevenLabsKey.isNotBlank() && cfg.elevenLabsVoiceId.isNotBlank()) attempts += "ElevenLabs" to { elevenLabs(text, cfg) }
        if (cfg.sarvamKey.isNotBlank()) attempts += "Sarvam AI" to { sarvam(text, language, cfg) }
        if (cfg.googleTtsKey.isNotBlank()) attempts += "Google Cloud TTS" to { googleTts(text, language, cfg) }
        if (cfg.azureKey.isNotBlank() && cfg.azureRegion.isNotBlank()) attempts += "Azure Speech" to { azureTts(text, language, cfg) }
        if (attempts.isEmpty()) return AudioResult(null, "None", "Configure at least one TTS provider API key.")
        val errors = mutableListOf<String>()
        for ((name, call) in attempts) {
            try { return AudioResult(call(), name) } catch (t: Throwable) { errors += "$name: ${t.message}" }
        }
        return AudioResult(null, "None", errors.joinToString(" | "))
    }

    fun saveAudio(context: Context, bytes: ByteArray, extension: String = "mp3"): Uri? {
        val values = android.content.ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "DubFlow_Voice_${System.currentTimeMillis()}.$extension")
            put(MediaStore.MediaColumns.MIME_TYPE, if (extension == "wav") "audio/wav" else "audio/mpeg")
            if (android.os.Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/DubFlow")
        }
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
        return uri
    }

    private fun elevenLabs(text: String, cfg: ProviderConfig): ByteArray {
        val payload = JSONObject().apply {
            put("text", text); put("model_id", "eleven_multilingual_v2")
            put("voice_settings", JSONObject().put("stability", 0.5).put("similarity_boost", 0.75))
        }.toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("https://api.elevenlabs.io/v1/text-to-speech/${cfg.elevenLabsVoiceId}")
            .addHeader("xi-api-key", cfg.elevenLabsKey).addHeader("Accept", "audio/mpeg").post(payload).build()
        return executeBytes(req)
    }

    private fun googleTts(text: String, language: String, cfg: ProviderConfig): ByteArray {
        val lang = languageTag(language)
        val payload = JSONObject().put("input", JSONObject().put("text", text))
            .put("voice", JSONObject().put("languageCode", lang).put("ssmlGender", "NEUTRAL"))
            .put("audioConfig", JSONObject().put("audioEncoding", "MP3")).toString()
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("https://texttospeech.googleapis.com/v1/text:synthesize?key=${Uri.encode(cfg.googleTtsKey)}").post(payload).build()
        val json = executeText(req)
        return Base64.getDecoder().decode(JSONObject(json).getString("audioContent"))
    }

    private fun azureTts(text: String, language: String, cfg: ProviderConfig): ByteArray {
        val lang = languageTag(language)
        val ssml = "<speak version='1.0' xml:lang='$lang'><voice xml:lang='$lang' name='${defaultAzureVoice(language)}'>${xmlEscape(text)}</voice></speak>"
        val req = Request.Builder().url("https://${cfg.azureRegion}.tts.speech.microsoft.com/cognitiveservices/v1")
            .addHeader("Ocp-Apim-Subscription-Key", cfg.azureKey).addHeader("Content-Type", "application/ssml+xml")
            .addHeader("X-Microsoft-OutputFormat", "audio-16khz-128kbitrate-mono-mp3")
            .post(ssml.toRequestBody("application/ssml+xml".toMediaType())).build()
        return executeBytes(req)
    }

    private fun sarvam(text: String, language: String, cfg: ProviderConfig): ByteArray {
        val lang = when (language.lowercase()) { "bengali", "bangla" -> "bn-IN"; "hindi" -> "hi-IN"; "english" -> "en-IN"; else -> languageTag(language) }
        val payload = JSONObject().put("inputs", JSONArray().put(text)).put("target_language_code", lang)
            .put("speaker", "anushka").put("model", "bulbul:v2").put("enable_preprocessing", true).toString()
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("https://api.sarvam.ai/text-to-speech")
            .addHeader("api-subscription-key", cfg.sarvamKey).post(payload).build()
        val json = JSONObject(executeText(req))
        return Base64.getDecoder().decode(json.getJSONArray("audios").getString(0))
    }

    private fun executeBytes(request: Request): ByteArray = http.newCall(request).execute().use { r ->
        if (!r.isSuccessful) error("HTTP ${r.code}: ${r.body?.string()?.take(300)}")
        r.body?.bytes() ?: error("Empty audio response")
    }
    private fun executeText(request: Request): String = http.newCall(request).execute().use { r ->
        if (!r.isSuccessful) error("HTTP ${r.code}: ${r.body?.string()?.take(300)}")
        r.body?.string() ?: error("Empty response")
    }

    private fun languageCode(name: String) = when (name.lowercase()) {
        "auto detect" -> "auto"; "bengali", "bangla" -> "bn"; "hindi" -> "hi"; "english" -> "en"; "arabic" -> "ar"; "spanish" -> "es"; "french" -> "fr"; "german" -> "de"; "urdu" -> "ur"; "japanese" -> "ja"; "chinese" -> "zh"; "portuguese" -> "pt"; "indonesian" -> "id"; "tamil" -> "ta"; "telugu" -> "te"; else -> name.take(2).lowercase()
    }
    private fun languageTag(name: String) = when (name.lowercase()) {
        "bengali", "bangla" -> "bn-IN"; "hindi" -> "hi-IN"; "english" -> "en-US"; "arabic" -> "ar-SA"; "spanish" -> "es-ES"; "french" -> "fr-FR"; "german" -> "de-DE"; "urdu" -> "ur-PK"; "japanese" -> "ja-JP"; "chinese" -> "zh-CN"; "tamil" -> "ta-IN"; "telugu" -> "te-IN"; else -> "en-US"
    }
    private fun defaultAzureVoice(language: String) = when (language.lowercase()) {
        "bengali", "bangla" -> "bn-IN-TanishaaNeural"; "hindi" -> "hi-IN-SwaraNeural"; "english" -> "en-US-JennyNeural"; else -> "en-US-JennyNeural"
    }
    private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&apos;").replace("\"", "&quot;")
}
