package com.dubflow.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Keys {
    const val GROQ = "groq_key"
    const val GEMINI = "gemini_key"
    const val GEMINI_MODEL = "gemini_model"
    const val HF = "hf_token"
    const val LIBRE_URL = "libre_url"
    const val LIBRE_KEY = "libre_key"
    const val ELEVEN_KEY = "eleven_key"
    const val ELEVEN_FEMALE = "eleven_female"
    const val ELEVEN_MALE = "eleven_male"
    const val SARVAM = "sarvam_key"
    const val GOOGLE_TTS = "google_tts_key"
    const val AZURE_KEY = "azure_key"
    const val AZURE_REGION = "azure_region"
    const val ENGINE = "engine" // "device" = phone CPU/RAM (offline), "cloud" = your own API keys
}

/** Holds the whole project (video, text, voices, settings) and runs every long job with progress + cancel. */
class ProjectState(private val app: Context, private val scope: CoroutineScope) {
    private val prefs = app.getSharedPreferences("dubflow_project", Context.MODE_PRIVATE)
    private val settingsPrefs = app.getSharedPreferences("dubflow_settings", Context.MODE_PRIVATE)
    private val api = AiProviderClient()
    private val main = Handler(Looper.getMainLooper())
    private val workDir = File(app.filesDir, "project").also { it.mkdirs() }
    private val tempDir = File(app.cacheDir, "work").also { it.mkdirs() }

    @Volatile private var cancelRequested = false
    @Volatile private var lastPostMs = 0L

    var page by mutableStateOf(Page.PROJECT)
    var video by mutableStateOf<VideoInfo?>(null)
        private set
    var thumb by mutableStateOf<Bitmap?>(null)
        private set
    var job by mutableStateOf<JobState?>(null)
        private set
    var notice by mutableStateOf<String?>(null)

    var transcript by mutableStateOf(prefs.getString("transcript", "") ?: "")
    var translated by mutableStateOf(prefs.getString("translated", "") ?: "")
    var sourceLang by mutableStateOf(prefs.getString("sourceLang", "Auto detect") ?: "Auto detect")
    var targetLang by mutableStateOf(prefs.getString("targetLang", "Bengali") ?: "Bengali")
    val genders = mutableStateMapOf<String, Gender>()
    var maxSpeed by mutableStateOf(1.3f)

    var dubAudio by mutableStateOf<File?>(null)
        private set
    var dubReport by mutableStateOf("")
        private set
    var customAudio by mutableStateOf<Uri?>(null)
        private set
    var customAudioName by mutableStateOf("")
        private set
    var audioChoice by mutableStateOf(AudioChoice.ORIGINAL)
    var lastExport by mutableStateOf<JobResult?>(null)
        private set

    val settings = mutableStateMapOf<String, String>()

    private val persistedKeys = listOf(
        Keys.GROQ, Keys.GEMINI, Keys.GEMINI_MODEL, Keys.HF, Keys.LIBRE_URL, Keys.LIBRE_KEY, Keys.ELEVEN_KEY,
        Keys.ELEVEN_FEMALE, Keys.ELEVEN_MALE, Keys.SARVAM, Keys.GOOGLE_TTS, Keys.AZURE_KEY, Keys.AZURE_REGION, Keys.ENGINE
    )
    var vaultAccess by mutableStateOf(SettingsVault.hasAccess(app))
        private set
    var vaultHasFile by mutableStateOf(false)
        private set

    val isBusy: Boolean get() = job?.running == true
    val hasContent: Boolean get() = video != null || transcript.isNotBlank() || translated.isNotBlank()

    init {
        for (k in listOf(Keys.GROQ, Keys.GEMINI, Keys.HF, Keys.LIBRE_KEY, Keys.ELEVEN_KEY, Keys.ELEVEN_FEMALE,
            Keys.ELEVEN_MALE, Keys.SARVAM, Keys.GOOGLE_TTS, Keys.AZURE_KEY, Keys.AZURE_REGION)) {
            settings[k] = settingsPrefs.getString(k, "") ?: ""
        }
        settings[Keys.GEMINI_MODEL] = settingsPrefs.getString(Keys.GEMINI_MODEL, "gemini-flash-latest") ?: "gemini-flash-latest"
        settings[Keys.LIBRE_URL] = settingsPrefs.getString(Keys.LIBRE_URL, "") ?: ""
        settings[Keys.ENGINE] = settingsPrefs.getString(Keys.ENGINE, "device") ?: "device"
        val g = prefs.getString("genders", "") ?: ""
        for (pair in g.split(";")) {
            val kv = pair.split("=")
            if (kv.size == 2) genders[kv[0]] = if (kv[1] == "M") Gender.MALE else Gender.FEMALE
        }
        refreshVault()
        restoreProject()
    }

    // ---------- settings ----------

    fun setting(key: String): String = settings[key] ?: ""

    val isDeviceEngine: Boolean get() = setting(Keys.ENGINE) != "cloud"
    /** The project was started from an audio file (e.g. MP3): output is an MP3, not an MP4. */
    val isAudioOnly: Boolean get() = video?.isAudioOnly == true

    fun setSetting(key: String, value: String) {
        settings[key] = value
        settingsPrefs.edit().putString(key, value).apply()
        writeVault()
    }

    /** Re-checks storage access (call after the permission screen). Restores keys after a reinstall, then saves a fresh copy. */
    fun refreshVault() {
        vaultAccess = SettingsVault.hasAccess(app)
        if (!vaultAccess) {
            vaultHasFile = false
            return
        }
        val stored = SettingsVault.read()
        if (stored != null) {
            for ((k, v) in stored) {
                if (k !in persistedKeys || v.isBlank()) continue
                val have = settingsPrefs.getString(k, "").orEmpty()
                if (have.isBlank()) {
                    settings[k] = v
                    settingsPrefs.edit().putString(k, v).apply()
                }
            }
        }
        writeVault()
    }

    private fun writeVault() {
        if (!vaultAccess) return
        scope.launch(Dispatchers.IO) {
            val ok = SettingsVault.write(persistedKeys.associateWith { setting(it) })
            withContext(Dispatchers.Main) { vaultHasFile = ok && SettingsVault.exists() }
        }
    }

    /** The only way saved keys are removed: wipes the app copy and the permanent copy. */
    fun deleteAllKeys() {
        val e = settingsPrefs.edit()
        for (k in persistedKeys) {
            e.remove(k)
            settings[k] = ""
        }
        e.apply()
        settings[Keys.GEMINI_MODEL] = "gemini-flash-latest"
        settings[Keys.ENGINE] = "device"
        SettingsVault.delete()
        vaultHasFile = false
        notice = "All saved keys were deleted."
    }

    fun config() = ProviderConfig(
        groqKey = setting(Keys.GROQ), geminiKey = setting(Keys.GEMINI),
        geminiModel = setting(Keys.GEMINI_MODEL).ifBlank { "gemini-flash-latest" },
        hfToken = setting(Keys.HF), libreUrl = setting(Keys.LIBRE_URL), libreKey = setting(Keys.LIBRE_KEY),
        elevenKey = setting(Keys.ELEVEN_KEY), elevenFemale = setting(Keys.ELEVEN_FEMALE), elevenMale = setting(Keys.ELEVEN_MALE),
        sarvamKey = setting(Keys.SARVAM), googleTtsKey = setting(Keys.GOOGLE_TTS),
        azureKey = setting(Keys.AZURE_KEY), azureRegion = setting(Keys.AZURE_REGION)
    )

    fun translateProviderLabel(): String {
        val c = config()
        return if (isDeviceEngine) "this phone (offline)" else if (c.geminiKey.isNotBlank()) "Gemini" else if (c.libreUrl.isNotBlank()) "LibreTranslate" else ""
    }

    // ---------- small state helpers ----------

    fun persistText() {
        prefs.edit().putString("transcript", transcript).putString("translated", translated)
            .putString("sourceLang", sourceLang).putString("targetLang", targetLang).apply()
    }

    fun setGender(speaker: String, g: Gender) {
        genders[speaker] = g
        persistGenders()
    }

    private fun persistGenders() {
        prefs.edit().putString("genders", genders.entries.joinToString(";") { it.key + "=" + (if (it.value == Gender.MALE) "M" else "F") }).apply()
    }

    fun genderOf(speaker: String): Gender = genders[speaker] ?: Gender.FEMALE

    fun appendSpoken(text: String) {
        transcript = if (transcript.isBlank()) text else transcript + "\n" + text
    }

    fun pickCustomAudio(uri: Uri) {
        customAudio = uri
        customAudioName = MediaPipeline.displayName(app, uri)
        audioChoice = AudioChoice.CUSTOM
    }

    fun dismissJob() {
        if (job?.running != true) job = null
    }

    fun cancel() {
        if (!isBusy) return
        cancelRequested = true
        api.cancelAll()
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    private fun mb(bytes: Long) = "${bytes / 1_048_576L} MB"

    // ---------- job runner ----------

    private fun postProgress(p: Float?, step: String?) {
        val now = SystemClock.uptimeMillis()
        if (step == null && p != null && now - lastPostMs < 150) return
        lastPostMs = now
        main.post {
            val j = job
            if (j != null && j.running) job = j.copy(progress = p, step = step ?: j.step)
        }
    }

    private fun friendly(e: Throwable?): String {
        val m = e?.message
        return if (m.isNullOrBlank()) (e?.javaClass?.simpleName ?: "Unknown error") else m
    }

    private fun launchJob(
        kind: JobKind, title: String, firstStep: String,
        onSuccess: (JobResult) -> Unit = {},
        work: (report: (Float?, String?) -> Unit) -> JobResult
    ) {
        if (isBusy) {
            notice = "Another task is still running."
            return
        }
        cancelRequested = false
        lastPostMs = 0L
        job = JobState(kind, title, firstStep, null)
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { runCatching { work { p, s -> postProgress(p, s) } } }
            val r = outcome.getOrNull()
            if (r != null) {
                runCatching { onSuccess(r) }
                job = JobState(kind, title, "Done", 1f, running = false, note = r.note, resultUri = r.uri, resultMime = r.mime)
            } else {
                val e = outcome.exceptionOrNull()
                val cancelled = cancelRequested || e is CancelledException
                job = JobState(kind, title, running = false, error = if (cancelled) "Cancelled" else friendly(e))
            }
            tempDir.listFiles()?.forEach { it.delete() }
        }
    }

    // ---------- project files ----------

    private fun restoreProject() {
        val fileName = prefs.getString("videoFile", null) ?: return
        val f = File(workDir, fileName)
        if (!f.exists()) return
        val name = prefs.getString("videoName", f.name) ?: f.name
        val dub = listOf("dub.mp3", "dub.m4a").map { File(workDir, it) }.firstOrNull { it.exists() && it.length() > 1000 } ?: File(workDir, "dub.m4a")
        if (dub.exists() && dub.length() > 1000) {
            dubAudio = dub
            dubReport = prefs.getString("dubReport", "") ?: ""
            audioChoice = AudioChoice.DUB
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { Pair(MediaPipeline.probe(app, f, name), MediaPipeline.thumbnail(app, f)) }
            }
            val p = res.getOrNull()
            if (p != null) {
                video = p.first
                thumb = p.second
            }
        }
    }

    private fun clearProjectFiles(keep: File?) {
        workDir.listFiles()?.forEach { if (keep == null || it != keep) it.delete() }
    }

    private fun resetProjectData() {
        transcript = ""
        translated = ""
        genders.clear()
        persistGenders()
        dubAudio = null
        dubReport = ""
        lastExport = null
        audioChoice = AudioChoice.ORIGINAL
        persistText()
    }

    fun removeProject() {
        if (isBusy) return
        clearProjectFiles(null)
        video = null
        thumb = null
        resetProjectData()
        prefs.edit().remove("videoFile").remove("videoName").remove("dubReport").apply()
    }

    // ---------- 1. import ----------

    fun importVideo(uri: Uri) {
        if (isBusy) return
        val name = MediaPipeline.displayName(app, uri)
        val size = MediaPipeline.querySize(app, uri)
        var newInfo: VideoInfo? = null
        var newThumb: Bitmap? = null
        launchJob(JobKind.IMPORT, "Importing video", "Starting…", onSuccess = {
            val info = newInfo
            if (info != null) {
                clearProjectFiles(info.file)
                resetProjectData()
                video = info
                thumb = newThumb
                prefs.edit().putString("videoFile", info.file.name).putString("videoName", info.name).remove("dubReport").apply()
            }
        }) { report ->
            val ext = name.substringAfterLast('.', "mp4").lowercase(Locale.US).filter { it.isLetterOrDigit() }.take(5).ifEmpty { "mp4" }
            val dest = File(workDir, "source_${System.currentTimeMillis()}.$ext")
            if (size > 0 && workDir.usableSpace < size + 64L * 1024 * 1024) {
                error("Not enough free storage. About ${size / 1_048_576L + 64} MB is needed.")
            }
            report(0f, "Copying into the project…")
            MediaPipeline.copyToLocal(app, uri, dest, size, { p ->
                report(p, if (p != null && size > 0) "Copying ${mb((p * size).toLong())} of ${mb(size)}" else "Copying…")
            }, { cancelRequested })
            report(null, "Reading video details…")
            val info = try {
                MediaPipeline.probe(app, dest, name)
            } catch (t: Throwable) {
                dest.delete()
                throw t
            }
            newThumb = MediaPipeline.thumbnail(app, dest)
            newInfo = info
            JobResult("$name imported")
        }
    }

    // ---------- tools ----------

    fun extractAudioTool() {
        val v = video ?: return
        if (!v.hasAudio) {
            notice = "This video has no audio track."
            return
        }
        launchJob(JobKind.EXTRACT, "Extracting audio", "Reading audio track…") { report ->
            // MP3 plays in every player; AAC-in-MP4 (.m4a) written by MediaMuxer was rejected by some of them.
            val tmp = File(tempDir, "extract.mp3")
            val peak = MediaPipeline.extractAudioToMp3(app, Uri.fromFile(v.file), tmp, 192, { report(it * 0.85f, null) }, { cancelRequested })
            report(0.85f, "Saving to Music/DubFlow…")
            val name = "DubFlow_Audio_${stamp()}.mp3"
            val uri = MediaPipeline.publish(app, tmp, name, "audio/mpeg", false, { report(0.85f + it * 0.15f, null) }, { cancelRequested })
            val warn = if (peak in 0..99) " ⚠ The audio in this video is almost silent." else ""
            JobResult("Saved to Music/DubFlow/$name$warn", uri, "audio/mpeg")
        }
    }

    private fun ensureSpeechAudio(v: VideoInfo, report: (Float?, String?) -> Unit, span: Float): File {
        val f = File(workDir, "speech.m4a")
        if (f.exists() && f.length() > 1000) return f
        report(0f, "Preparing audio (16 kHz mono)…")
        val tmp = File(tempDir, "speech_tmp.m4a")
        MediaPipeline.extractAudioToFile(app, Uri.fromFile(v.file), tmp, true, { report(it * span, null) }, { cancelRequested })
        f.delete()
        if (!tmp.renameTo(f)) {
            tmp.copyTo(f, true)
            tmp.delete()
        }
        return f
    }

    private fun needKey(value: String, what: String): Boolean {
        if (value.isNotBlank()) return false
        notice = "Add your $what in Settings first."
        page = Page.SETTINGS
        return true
    }

    // ---------- 2. transcript ----------

    fun transcribeGroq() {
        val v = video ?: return
        if (!v.hasAudio) { notice = "This video has no audio track."; return }
        val cfg = config()
        if (needKey(cfg.groqKey, "Groq API key")) return
        val lang = sourceLang
        var result: List<Segment> = emptyList()
        launchJob(JobKind.TRANSCRIBE, "Transcribing (Groq Whisper)", "Preparing audio…", onSuccess = {
            transcript = TranscriptUtils.format(result)
            translated = ""
        }) { report ->
            val audio = ensureSpeechAudio(v, report, 0.6f)
            if (audio.length() > 25L * 1024 * 1024) {
                error("Prepared audio is ${mb(audio.length())}; the free Groq limit is 25 MB. Try a shorter video.")
            }
            report(null, "Transcribing with Whisper large-v3…")
            val segs = api.transcribeGroq(audio, lang, cfg)
            if (segs.isEmpty()) error("Whisper found no speech.")
            result = segs
            JobResult("${segs.size} lines transcribed")
        }
    }

    fun transcribeGemini() {
        val v = video ?: return
        if (!v.hasAudio) { notice = "This video has no audio track."; return }
        val cfg = config()
        if (needKey(cfg.geminiKey, "Gemini API key")) return
        val lang = sourceLang
        var result: SpeakerTranscript? = null
        launchJob(JobKind.TRANSCRIBE, "Transcribing + detecting speakers", "Preparing audio…", onSuccess = {
            val r = result
            if (r != null) {
                transcript = TranscriptUtils.format(r.segments)
                translated = ""
                for ((k, g) in r.genders) genders[k] = g
                persistGenders()
            }
        }) { report ->
            val audio = ensureSpeechAudio(v, report, 0.5f)
            report(null, "Gemini is listening…")
            val r = api.detectSpeakersGemini(audio, lang, cfg)
            result = r
            val sp = r.segments.map { it.speaker }.distinct().size
            JobResult("${r.segments.size} lines, $sp speaker(s) detected")
        }
    }

    fun transcribeHuggingFace() {
        val v = video ?: return
        if (!v.hasAudio) { notice = "This video has no audio track."; return }
        val cfg = config()
        if (needKey(cfg.hfToken, "Hugging Face token")) return
        var text = ""
        launchJob(JobKind.TRANSCRIBE, "Transcribing (Hugging Face)", "Preparing audio…", onSuccess = {
            transcript = "[00:00] Speaker 1: $text"
            translated = ""
        }) { report ->
            val audio = ensureSpeechAudio(v, report, 0.6f)
            report(null, "Transcribing with Whisper…")
            text = api.transcribeHuggingFace(audio, cfg)
            JobResult("Transcript ready (no timestamps)")
        }
    }

    // ---------- 3. translate ----------

    fun translate() {
        if (transcript.isBlank()) { notice = "The transcript is empty."; return }
        val cfg = config()
        val device = isDeviceEngine
        if (!device && cfg.geminiKey.isBlank() && cfg.libreUrl.isBlank()) {
            notice = "Add a Gemini API key (free) or a LibreTranslate URL in Settings, or switch to On this phone."
            page = Page.SETTINGS
            return
        }
        val segs = TranscriptUtils.parse(transcript, video?.durationMs ?: 0L)
        val src = sourceLang
        val tgt = targetLang
        var out = ""
        launchJob(JobKind.TRANSLATE, "Translating to $tgt", "Starting…", onSuccess = { translated = out }) { report ->
            val r = if (device) {
                val texts = OnDeviceTranslator.translate(segs.map { it.text }, src, tgt, { p, step -> report(p, step) }, { cancelRequested })
                segs.mapIndexed { i, sg -> sg.copy(text = texts.getOrNull(i)?.takeIf { it.isNotBlank() } ?: sg.text) }
            } else {
                api.translateSegments(segs, src, tgt, cfg, { report(it, "Translating with ${translateProviderLabel()}…") }, { cancelRequested })
            }
            out = TranscriptUtils.format(r)
            JobResult("${r.size} lines translated")
        }
    }

    // ---------- 4. voice ----------

    fun renderVoice() {
        if (translated.isBlank()) { notice = "Translate first, or paste the translated text."; return }
        val cfg = config()
        val device = isDeviceEngine
        if (!device && cfg.ttsProviders().isEmpty()) {
            notice = "Add a voice provider in Settings, or switch to On this phone."
            page = Page.SETTINGS
            return
        }
        val total = video?.durationMs ?: 0L
        val segs = TranscriptUtils.parse(translated, total)
        val gmap = genders.toMap()
        val speed = maxSpeed
        val lang = targetLang
        val audioOnly = isAudioOnly
        val dubName = if (audioOnly) "dub.mp3" else "dub.m4a"
        launchJob(JobKind.VOICE, "Generating dubbed voice", "Starting…", onSuccess = {
            val f = File(workDir, dubName)
            dubAudio = f
            dubReport = it.note
            audioChoice = AudioChoice.DUB
            prefs.edit().putString("dubReport", it.note).apply()
        }) { report ->
            val tmp = File(tempDir, if (audioOnly) "dub_tmp.mp3" else "dub_tmp.m4a")
            var phoneVoice: OnDeviceTts? = null
            try {
                val synth: (String, Gender) -> SpeechResult
                if (device) {
                    report(null, "Starting the phone's voice engine…")
                    val t = OnDeviceTts(app)
                    phoneVoice = t
                    t.start(lang)?.let { error(it) }
                    synth = { text, g -> t.speak(text, g) }
                } else {
                    synth = { text, g -> api.synthesize(text, lang, g, cfg) }
                }
                val rep = DubRenderer.render(synth, segs, { gmap[it] ?: Gender.FEMALE }, total, speed, tmp,
                    { p, s -> report(p, s) }, { cancelRequested }, audioOnly)
                val dest = File(workDir, dubName)
                dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, true)
                    tmp.delete()
                }
                JobResult(rep.summary())
            } finally {
                phoneVoice?.shutdown()
            }
        }
    }

    // ---------- 5. export ----------

    /** Audio projects: save the dubbed voice as an MP3 in Music/DubFlow. */
    private fun exportAudio() {
        val dub = dubAudio
        if (dub == null || !dub.exists()) {
            notice = "Generate the dubbed voice first."
            return
        }
        launchJob(JobKind.EXPORT, "Exporting MP3", "Preparing…", onSuccess = { lastExport = it }) { report ->
            val tmp = File(tempDir, "export.mp3")
            dub.copyTo(tmp, true)
            report(0.5f, "Saving to Music/DubFlow…")
            val name = "DubFlow_${stamp()}.mp3"
            val uri = MediaPipeline.publish(app, tmp, name, "audio/mpeg", false, { report(0.5f + it * 0.5f, null) }, { cancelRequested })
            JobResult("Saved to Music/DubFlow/$name", uri, "audio/mpeg")
        }
    }

    fun exportVideo() {
        val v = video ?: return
        if (v.isAudioOnly) {
            exportAudio()
            return
        }
        val choice = audioChoice
        val audioUri: Uri? = when (choice) {
            AudioChoice.DUB -> dubAudio?.let { Uri.fromFile(it) }
            AudioChoice.CUSTOM -> customAudio
            else -> null
        }
        if ((choice == AudioChoice.DUB || choice == AudioChoice.CUSTOM) && audioUri == null) {
            notice = "The selected audio is not available."
            return
        }
        val keep = choice == AudioChoice.ORIGINAL
        launchJob(JobKind.EXPORT, "Exporting MP4", "Preparing…", onSuccess = { lastExport = it }) { report ->
            val tmp = File(tempDir, "export.mp4")
            MediaPipeline.exportVideo(app, v, audioUri, keep, tempDir, tmp, { report(it * 0.85f, null) }, { cancelRequested })
            report(0.85f, "Saving to Movies/DubFlow…")
            val name = "DubFlow_${stamp()}.mp4"
            val uri = MediaPipeline.publish(app, tmp, name, "video/mp4", true, { report(0.85f + it * 0.15f, null) }, { cancelRequested })
            JobResult("Saved to Movies/DubFlow/$name", uri, "video/mp4")
        }
    }
}
