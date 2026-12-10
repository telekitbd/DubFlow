package com.dubflow.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF111318)
private val Surface = Color(0xFF1C1F26)
private val Accent = Color(0xFFB9A5F5)
private val TextMain = Color(0xFFE6E1E9)
private val TextMuted = Color(0xFFBFC3CC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { DubFlowApp() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DubFlowApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("dubflow_project", 0) }
    var page by remember { mutableStateOf("Home") }
    var videoUri by remember { mutableStateOf(prefs.getString("video", null)?.let(Uri::parse)) }
    var videoName by remember { mutableStateOf(prefs.getString("videoName", "") ?: "") }
    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var audioName by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Ready") }
    var busy by remember { mutableStateOf(false) }
    var muteOriginal by remember { mutableStateOf(true) }
    var transcript by remember { mutableStateOf(prefs.getString("transcript", "") ?: "") }
    var translated by remember { mutableStateOf(prefs.getString("translated", "") ?: "") }
    var sourceLang by remember { mutableStateOf("Auto detect") }
    var targetLang by remember { mutableStateOf("Bengali") }
    val languages = listOf("Bengali", "Hindi", "English", "Arabic", "Urdu", "Spanish", "French", "German", "Portuguese", "Japanese", "Chinese", "Indonesian", "Tamil", "Telugu", "Korean", "Russian", "Turkish", "Thai", "Vietnamese", "Italian", "Dutch", "Persian", "Nepali", "Punjabi", "Marathi")
    var keys by remember { mutableStateOf(mapOf(
        "ElevenLabs API Key" to "", "ElevenLabs Voice ID" to "", "Google Cloud TTS API Key" to "",
        "Azure Speech Key" to "", "Azure Region" to "", "Sarvam AI API Key" to "", "Hugging Face Whisper Token" to "",
        "LibreTranslate URL" to "https://libretranslate.com/translate", "LibreTranslate API Key" to ""
    )) }
    val api = remember { AiProviderClient() }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            videoUri = uri; videoName = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected video"
            prefs.edit().putString("video", uri.toString()).putString("videoName", videoName).apply()
            status = "Video selected"; page = "Home"
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            audioUri = uri; audioName = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected audio"; status = "Replacement audio selected"
        }
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) { transcript = (transcript + if (transcript.isBlank()) "" else "\n" + spoken); status = "Speech recognition completed" }
        else status = "No speech result. You can type or paste the transcript manually."
    }

    fun config() = AiProviderClient.ProviderConfig(
        elevenLabsKey = keys["ElevenLabs API Key"].orEmpty(), elevenLabsVoiceId = keys["ElevenLabs Voice ID"].orEmpty(),
        googleTtsKey = keys["Google Cloud TTS API Key"].orEmpty(), azureKey = keys["Azure Speech Key"].orEmpty(), azureRegion = keys["Azure Region"].orEmpty(),
        sarvamKey = keys["Sarvam AI API Key"].orEmpty(), whisperToken = keys["Hugging Face Whisper Token"].orEmpty(), libreTranslateUrl = keys["LibreTranslate URL"].orEmpty(), libreTranslateKey = keys["LibreTranslate API Key"].orEmpty()
    )
    fun runJob(message: String, onSuccess: (String) -> Unit = {}, job: suspend () -> String) {
        busy = true
        status = message
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { job() }.getOrElse { "Error: ${it.message ?: "Unknown error"}" }
            }
            status = result
            if (!result.startsWith("Error:")) onSuccess(result)
            busy = false
            Toast.makeText(context, status.take(180), Toast.LENGTH_LONG).show()
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Surface, onBackground = TextMain, onSurface = TextMain)) {
        Scaffold(containerColor = Bg, topBar = {
            TopAppBar(title = { Text(if (page == "Home") "DubFlow" else page, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { if (page != "Home") IconButton(onClick = { page = "Home" }) { Icon(Icons.Default.ArrowBack, "Back") } },
                actions = { IconButton(onClick = { page = "API & Settings" }) { Icon(Icons.Default.Settings, "Settings") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg, titleContentColor = TextMain, navigationIconContentColor = TextMain, actionIconContentColor = TextMain))
        }, bottomBar = {
            NavigationBar(containerColor = Surface) {
                listOf("Home" to Icons.Default.Home, "Transcript" to Icons.Default.Article, "Translate" to Icons.Default.Translate, "Audio" to Icons.Default.Audiotrack).forEach { (label, icon) ->
                    NavigationBarItem(selected = page == label, onClick = { page = label }, icon = { Icon(icon, null) }, label = { Text(label, fontSize = 11.sp) })
                }
            }
        }) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (page) {
                    "Home" -> {
                        Text("Video audio tools", color = TextMuted, fontSize = 13.sp)
                        CardBlock {
                            Text(if (videoUri == null) "Start a project" else "Current video", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                            Text(if (videoUri == null) "Import a video to extract, replace or mute its audio." else videoName, color = TextMuted, fontSize = 12.sp)
                            Button(onClick = { videoPicker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.VideoFile, null); Spacer(Modifier.width(8.dp)); Text("Import video") }
                            Text("The picker accepts video files available on your device. Playback and processing depend on Android-supported container and codecs.", color = TextMuted, fontSize = 11.sp)
                        }
                        ToolRow("Extract audio", "Save the video's audio track", Icons.Default.GraphicEq) {
                            val v = videoUri
                            if (v == null) videoPicker.launch(arrayOf("video/*")) else runJob("Extracting audio…") { MediaPipeline.extractAudio(context, v).message }
                        }
                        ToolRow("Transcribe speech", "Use your device speech recognition", Icons.Default.Mic) {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak or dictate the transcript") }
                            runCatching { speechLauncher.launch(intent) }.onFailure { status = "Speech recognition is unavailable on this device." }
                            page = "Transcript"
                        }
                        ToolRow("Translate text", "Bengali, Hindi and more", Icons.Default.Translate) { page = "Translate" }
                        ToolRow("Replace audio & export", "Mute original audio or add your own track", Icons.Default.Audiotrack) { page = "Audio" }
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Status: $status", color = TextMuted, fontSize = 12.sp)
                    }
                    "Transcript" -> {
                        Text("Transcript editor", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text("Dictate using your device's speech recognition, or edit/paste text. Add timestamps and speaker labels manually where needed.", color = TextMuted, fontSize = 12.sp)
                        OutlinedButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_PROMPT, "Dictate dialogue") }
                            runCatching { speechLauncher.launch(intent) }.onFailure { status = "Speech recognition is unavailable." }
                        }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(8.dp)); Text("Use speech recognition") }
                        OutlinedButton(enabled = !busy && videoUri != null && keys["Hugging Face Whisper Token"].orEmpty().isNotBlank(), onClick = {
                            val v = videoUri!!; val token = keys["Hugging Face Whisper Token"].orEmpty()
                            runJob("Extracting audio and transcribing with Whisper…", onSuccess = {
                                transcript = it
                                status = "Transcription completed"
                            }) {
                                val extracted = MediaPipeline.extractAudio(context, v)
                                val audio = extracted.uri ?: error(extracted.message)
                                api.transcribeWithWhisper(context, audio, token).getOrThrow()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.ClosedCaption, null); Spacer(Modifier.width(8.dp)); Text("Transcribe video with Whisper API") }
                        OutlinedTextField(transcript, { transcript = it }, modifier = Modifier.fillMaxWidth().height(230.dp), label = { Text("Transcript / speaker labels / timestamps") }, placeholder = { Text("[00:00:02] Speaker 1: Hello…\n[00:00:05] Speaker 2: Hi…") })
                        Button(onClick = { prefs.edit().putString("transcript", transcript).apply(); status = "Transcript saved on this device" }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(8.dp)); Text("Save transcript") }
                    }
                    "Translate" -> {
                        Text("Translate text", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        LanguageDropdown("Source language", sourceLang, listOf("Auto detect") + languages) { sourceLang = it }
                        LanguageDropdown("Target language", targetLang, languages) { targetLang = it }
                        OutlinedTextField(transcript, { transcript = it }, modifier = Modifier.fillMaxWidth().height(120.dp), label = { Text("Original text") })
                        OutlinedTextField(translated, { translated = it }, modifier = Modifier.fillMaxWidth().height(140.dp), label = { Text("Translated text (editable)") })
                        Button(enabled = !busy, onClick = {
                            val cfg = config()
                            runJob("Translating with LibreTranslate…", onSuccess = {
                                translated = it
                                status = "Translation completed"
                            }) { api.translate(transcript, sourceLang, targetLang, cfg).getOrThrow() }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Translate text") }
                        OutlinedButton(enabled = !busy && translated.isNotBlank(), onClick = {
                            val cfg = config(); val textToSpeak = translated
                            busy = true; status = "Generating natural voice…"
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { api.generateSpeech(textToSpeak, targetLang, cfg) }
                                busy = false
                                if (result.bytes != null) {
                                    val saved = withContext(Dispatchers.IO) { api.saveAudio(context, result.bytes) }
                                    audioUri = saved; audioName = "Generated voice (${result.provider})"; status = "Voice generated with ${result.provider}; ready in Audio Replacement."
                                } else status = "Voice generation failed: ${result.error}"
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.RecordVoiceOver, null); Spacer(Modifier.width(8.dp)); Text("Generate AI voice (optional)") }
                        Text("Translation requires a configured LibreTranslate endpoint. Voice generation tries configured providers in order. Free quotas and language quality vary.", color = TextMuted, fontSize = 11.sp)
                        Button(onClick = { prefs.edit().putString("transcript", transcript).putString("translated", translated).apply(); status = "Text saved on this device" }, modifier = Modifier.fillMaxWidth()) { Text("Save text") }
                    }
                    "Audio" -> {
                        Text("Audio replacement", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        CardBlock {
                            Text("Original audio", fontWeight = FontWeight.Medium)
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Mute original audio", Modifier.weight(1f)); Switch(muteOriginal, { muteOriginal = it }) }
                            Text("When enabled, the exported video contains no original audio track.", color = TextMuted, fontSize = 11.sp)
                        }
                        CardBlock {
                            Text("Replacement audio", fontWeight = FontWeight.Medium)
                            Text(if (audioUri == null) "No replacement audio selected" else audioName, color = TextMuted, fontSize = 12.sp)
                            OutlinedButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.AudioFile, null); Spacer(Modifier.width(8.dp)); Text("Import audio file") }
                        }
                        Button(enabled = !busy && videoUri != null && (audioUri != null || muteOriginal), onClick = {
                            val v = videoUri!!; val a = audioUri
                            runJob("Creating MP4 video…") { MediaPipeline.replaceAudio(context, v, a, muteOriginal).message }
                        }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Movie, null); Spacer(Modifier.width(8.dp)); Text("Export MP4 video") }
                        Text("Export uses Android stream-copy muxing. MP4/H.264 video and AAC audio are the most compatible. Unsupported codecs will show an error rather than silently damaging the file.", color = TextMuted, fontSize = 11.sp)
                    }
                    "API & Settings" -> {
                        Text("Optional API providers", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text("Add your own keys. No paid subscription is required by DubFlow itself, but providers may have quotas, billing requirements or change their free plans. Keys are kept in this app session only in this build.", color = TextMuted, fontSize = 12.sp)
                        keys.forEach { (label, value) ->
                            OutlinedTextField(value, { keys = keys + (label to it) }, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
                        }
                        Text("Fallback order for voice: ElevenLabs → Sarvam AI → Google Cloud TTS → Azure Speech. Only configured providers are attempted. LibreTranslate is used for text translation.", color = TextMuted, fontSize = 11.sp)
                        Text("Speech recognition uses the recognition service installed on the phone; it may require internet and does not provide word-level timestamps. Manual transcript editing remains available offline.", color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable private fun CardBlock(content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable private fun ToolRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(11.dp)) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp); Text(subtitle, color = TextMuted, fontSize = 11.sp) }
            Icon(Icons.Default.ChevronRight, null, tint = TextMuted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun LanguageDropdown(label: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(value = selected, onValueChange = {}, readOnly = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false }) }
        }
    }
}
