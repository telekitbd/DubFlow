package com.dubflow.app

import android.net.Uri
import java.io.File
import java.util.Locale

class CancelledException : RuntimeException("Cancelled")

enum class Page { PROJECT, TRANSCRIPT, TRANSLATE, VOICE, SETTINGS }
enum class JobKind { IMPORT, EXTRACT, TRANSCRIBE, TRANSLATE, VOICE, EXPORT }
enum class AudioChoice { DUB, CUSTOM, MUTE, ORIGINAL }
enum class Gender { MALE, FEMALE }

data class VideoInfo(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotation: Int,
    val videoMime: String,
    val audioMime: String
) {
    val hasAudio: Boolean get() = audioMime.isNotEmpty()
    /** True when the imported file is an audio file (MP3, M4A, WAV…) with no picture. */
    val isAudioOnly: Boolean get() = videoMime.isEmpty()
}

data class Segment(val startMs: Long, val endMs: Long, val speaker: String, val text: String)

data class JobState(
    val kind: JobKind,
    val title: String,
    val step: String = "",
    val progress: Float? = null,
    val running: Boolean = true,
    val error: String? = null,
    val note: String = "",
    val resultUri: Uri? = null,
    val resultMime: String? = null
)

class JobResult(val note: String, val uri: Uri? = null, val mime: String? = null)

object Languages {
    val all = listOf(
        "Bengali", "Hindi", "English", "Arabic", "Urdu", "Spanish", "French", "German", "Portuguese",
        "Japanese", "Chinese", "Indonesian", "Tamil", "Telugu", "Korean", "Russian", "Turkish", "Thai",
        "Vietnamese", "Italian", "Dutch", "Persian", "Nepali", "Punjabi", "Marathi"
    )

    fun code(name: String): String = when (name.lowercase(Locale.US)) {
        "auto detect" -> "auto"
        "bengali", "bangla" -> "bn"
        "hindi" -> "hi"
        "english" -> "en"
        "arabic" -> "ar"
        "urdu" -> "ur"
        "spanish" -> "es"
        "french" -> "fr"
        "german" -> "de"
        "portuguese" -> "pt"
        "japanese" -> "ja"
        "chinese" -> "zh"
        "indonesian" -> "id"
        "tamil" -> "ta"
        "telugu" -> "te"
        "korean" -> "ko"
        "russian" -> "ru"
        "turkish" -> "tr"
        "thai" -> "th"
        "vietnamese" -> "vi"
        "italian" -> "it"
        "dutch" -> "nl"
        "persian" -> "fa"
        "nepali" -> "ne"
        "punjabi" -> "pa"
        "marathi" -> "mr"
        else -> name.take(2).lowercase(Locale.US)
    }

    /** BCP-47 tag used by Google Cloud TTS; null when unsupported. */
    fun googleTag(name: String): String? = when (code(name)) {
        "bn" -> "bn-IN"
        "hi" -> "hi-IN"
        "en" -> "en-US"
        "ar" -> "ar-XA"
        "ur" -> "ur-IN"
        "es" -> "es-ES"
        "fr" -> "fr-FR"
        "de" -> "de-DE"
        "pt" -> "pt-BR"
        "ja" -> "ja-JP"
        "zh" -> "cmn-CN"
        "id" -> "id-ID"
        "ta" -> "ta-IN"
        "te" -> "te-IN"
        "ko" -> "ko-KR"
        "ru" -> "ru-RU"
        "tr" -> "tr-TR"
        "th" -> "th-TH"
        "vi" -> "vi-VN"
        "it" -> "it-IT"
        "nl" -> "nl-NL"
        "mr" -> "mr-IN"
        "pa" -> "pa-IN"
        else -> null
    }

    fun sarvamTag(name: String): String? = when (code(name)) {
        "bn" -> "bn-IN"
        "hi" -> "hi-IN"
        "en" -> "en-IN"
        "ta" -> "ta-IN"
        "te" -> "te-IN"
        "mr" -> "mr-IN"
        "pa" -> "pa-IN"
        else -> null
    }

    /** Azure neural voice (female, male). */
    fun azureVoices(name: String): Pair<String, String> = when (code(name)) {
        "bn" -> "bn-BD-NabanitaNeural" to "bn-BD-PradeepNeural"
        "hi" -> "hi-IN-SwaraNeural" to "hi-IN-MadhurNeural"
        "ar" -> "ar-SA-ZariyahNeural" to "ar-SA-HamedNeural"
        "ur" -> "ur-PK-UzmaNeural" to "ur-PK-AsadNeural"
        "es" -> "es-ES-ElviraNeural" to "es-ES-AlvaroNeural"
        "fr" -> "fr-FR-DeniseNeural" to "fr-FR-HenriNeural"
        "de" -> "de-DE-KatjaNeural" to "de-DE-ConradNeural"
        "pt" -> "pt-BR-FranciscaNeural" to "pt-BR-AntonioNeural"
        "ja" -> "ja-JP-NanamiNeural" to "ja-JP-KeitaNeural"
        "zh" -> "zh-CN-XiaoxiaoNeural" to "zh-CN-YunxiNeural"
        "id" -> "id-ID-GadisNeural" to "id-ID-ArdiNeural"
        "ta" -> "ta-IN-PallaviNeural" to "ta-IN-ValluvarNeural"
        "te" -> "te-IN-ShrutiNeural" to "te-IN-MohanNeural"
        "ko" -> "ko-KR-SunHiNeural" to "ko-KR-InJoonNeural"
        "ru" -> "ru-RU-SvetlanaNeural" to "ru-RU-DmitryNeural"
        "tr" -> "tr-TR-EmelNeural" to "tr-TR-AhmetNeural"
        "it" -> "it-IT-ElsaNeural" to "it-IT-DiegoNeural"
        "ne" -> "ne-NP-HemkalaNeural" to "ne-NP-SagarNeural"
        "mr" -> "mr-IN-AarohiNeural" to "mr-IN-ManoharNeural"
        else -> "en-US-JennyNeural" to "en-US-GuyNeural"
    }
}

/**
 * Transcript text format (one line per segment):
 *   [00:02-00:05] Speaker 1: Hello there
 * The end time and the speaker label are optional.
 */
object TranscriptUtils {
    private val lineRegex = Regex("""^\s*\[(\d+):(\d{2})(?:\s*-\s*(\d+):(\d{2}))?]\s*(.*)$""")
    private val speakerRegex = Regex("""^(?:Speaker|speaker|SPEAKER|স্পিকার)\s*(\d+)\s*[:：]\s*(.*)$""")

    fun formatTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
    }

    fun estimateMs(text: String): Long = maxOf(1500L, text.length * 70L)

    fun format(segments: List<Segment>): String = segments.joinToString("\n") {
        "[${formatTime(it.startMs)}-${formatTime(it.endMs)}] ${it.speaker}: ${it.text}"
    }

    fun normalizeSpeaker(raw: String): String {
        val digits = raw.filter { it in '0'..'9' }
        return if (digits.isEmpty()) "Speaker 1" else "Speaker $digits"
    }

    fun parseClock(s: String): Long {
        var seconds = 0.0
        for (p in s.trim().split(":")) seconds = seconds * 60 + (p.trim().toDoubleOrNull() ?: 0.0)
        return (seconds * 1000).toLong()
    }

    private class Item(var start: Long?, val end: Long?, val speaker: String, val text: String)

    fun parse(text: String, totalMs: Long): List<Segment> {
        val items = ArrayList<Item>()
        var lastSpeaker = "Speaker 1"
        for (line in text.lines()) {
            if (line.isBlank()) continue
            var start: Long? = null
            var end: Long? = null
            var body = line.trim()
            val m = lineRegex.matchEntire(line)
            if (m != null) {
                start = (m.groupValues[1].toLong() * 60 + m.groupValues[2].toLong()) * 1000
                if (m.groupValues[3].isNotEmpty()) {
                    end = (m.groupValues[3].toLong() * 60 + m.groupValues[4].toLong()) * 1000
                }
                body = m.groupValues[5].trim()
            }
            var content = body
            val sm = speakerRegex.matchEntire(body)
            if (sm != null) {
                lastSpeaker = "Speaker " + sm.groupValues[1]
                content = sm.groupValues[2].trim()
            }
            if (content.isBlank()) continue
            items.add(Item(start, end, lastSpeaker, content))
        }
        var cursor = 0L
        for (p in items) {
            val st = p.start ?: cursor
            p.start = st
            cursor = p.end ?: (st + estimateMs(p.text))
        }
        items.sortBy { it.start ?: 0L }
        val out = ArrayList<Segment>()
        for (i in items.indices) {
            val p = items[i]
            val st = p.start ?: 0L
            val nextStart = if (i + 1 < items.size) items[i + 1].start else null
            var en = p.end ?: nextStart ?: (if (totalMs > st) totalMs else st + estimateMs(p.text))
            if (en <= st) en = st + estimateMs(p.text)
            out.add(Segment(st, en, p.speaker, p.text))
        }
        return out
    }

    fun speakers(text: String): List<String> = parse(text, 0L).map { it.speaker }.distinct()
}
