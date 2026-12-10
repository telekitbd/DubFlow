package com.dubflow.app

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

object Pal {
    val Bg = Color(0xFF111318)
    val Surface = Color(0xFF1C1F26)
    val SurfaceHigh = Color(0xFF272B35)
    val Accent = Color(0xFFB9A5F5)
    val Mint = Color(0xFF5EEAD4)
    val Text = Color(0xFFE6E1E9)
    val Muted = Color(0xFFA9AEB9)
    val Ok = Color(0xFF6EE7A8)
    val Error = Color(0xFFFFB4AB)
}

@Composable
fun DubFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Accent, onPrimary = Color(0xFF2B1B5C), secondary = Pal.Mint,
            background = Pal.Bg, surface = Pal.Surface, onBackground = Pal.Text, onSurface = Pal.Text,
            surfaceVariant = Pal.SurfaceHigh, onSurfaceVariant = Pal.Muted, error = Pal.Error
        ),
        content = content
    )
}

// ---------- shared building blocks ----------

@Composable
fun AppCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Pal.Surface)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
fun Muted(text: String, size: Int = 12) {
    Text(text, color = Pal.Muted, fontSize = size.sp, lineHeight = (size + 4).sp)
}

@Composable
fun BigButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(48.dp), enabled = enabled) {
        Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(text)
    }
}

@Composable
fun SoftButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().height(46.dp), enabled = enabled) {
        Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(text)
    }
}

@Composable
fun ProgressBlock(progress: Float?, step: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (progress != null) {
            LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
        }
        val pct = if (progress != null) "${(progress * 100).toInt()}%  ·  " else ""
        Text(pct + step, color = Pal.Muted, fontSize = 12.sp)
    }
}

@Composable
fun JobCard(
    job: JobState, onCancel: () -> Unit, onDismiss: () -> Unit,
    onOpen: (Uri, String) -> Unit, onShare: (Uri, String) -> Unit
) {
    val err = job.error
    val accent = if (err != null) Pal.Error else if (job.running) Pal.Accent else Pal.Ok
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Pal.SurfaceHigh)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (job.running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                else Icon(if (err != null) Icons.Default.ErrorOutline else Icons.Default.CheckCircle, null, tint = accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(job.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (job.running) TextButton(onClick = onCancel) { Text("Cancel") }
                else IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Dismiss") }
            }
            if (job.running) {
                ProgressBlock(job.progress, job.step)
            } else if (err != null) {
                Text(err, color = Pal.Error, fontSize = 13.sp)
            } else {
                if (job.note.isNotBlank()) Text(job.note, color = Pal.Muted, fontSize = 13.sp)
                val u = job.resultUri
                val m = job.resultMime
                if (u != null && m != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onOpen(u, m) }) { Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Open") }
                        OutlinedButton(onClick = { onShare(u, m) }) { Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Share") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageDropdown(label: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = selected, onValueChange = {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { onSelect(o); expanded = false }) }
        }
    }
}

@Composable
fun StepRow(index: Int, title: String, subtitle: String, done: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(if (done) Pal.Ok else Pal.SurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            if (done) Icon(Icons.Default.Check, null, tint = Color(0xFF06281A), modifier = Modifier.size(18.dp))
            else Text("$index", color = Pal.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun fmtDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

private fun fmtSize(bytes: Long): String =
    if (bytes >= 1_048_576L) String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0) else "${bytes / 1024} KB"

private fun codecName(mime: String): String = when {
    mime.isEmpty() -> "no audio"
    mime.contains("avc") -> "H.264"
    mime.contains("hevc") -> "H.265"
    mime.contains("mp4a") -> "AAC"
    mime.contains("vp9") -> "VP9"
    mime.contains("av01") -> "AV1"
    mime.contains("opus") -> "Opus"
    mime.contains("mpeg") -> "MP3"
    else -> mime.substringAfter('/')
}

// ---------- Project ----------

@Composable
fun ProjectScreen(
    state: ProjectState, onPick: () -> Unit, onRemove: () -> Unit,
    onOpen: (Uri, String) -> Unit, onShare: (Uri, String) -> Unit
) {
    val v = state.video
    val job = state.job
    AppCard {
        if (job != null && job.running && job.kind == JobKind.IMPORT) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Importing video…", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { state.cancel() }) { Text("Cancel") }
            }
            ProgressBlock(job.progress, job.step)
        } else if (v != null) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black)) {
                val t = state.thumb
                if (t != null) {
                    val img = remember(t) { t.asImageBitmap() }
                    Image(img, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Fit)
                }
                Surface(color = Color(0xCC000000), shape = RoundedCornerShape(8.dp), modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = Pal.Ok, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Imported", fontSize = 12.sp, color = Color.White)
                    }
                }
                Surface(color = Color(0xCC000000), shape = RoundedCornerShape(6.dp), modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                    Text(fmtDuration(v.durationMs), fontSize = 12.sp, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
            Text(v.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val swap = v.rotation == 90 || v.rotation == 270
            val w = if (swap) v.height else v.width
            val h = if (swap) v.width else v.height
            Muted("${w}×${h}  ·  ${fmtSize(v.sizeBytes)}  ·  ${codecName(v.videoMime)} / ${codecName(v.audioMime)}")
            if (!v.hasAudio) Text("This video has no audio track, so it can't be transcribed. You can still add a new voice.", color = Pal.Error, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPick, enabled = !state.isBusy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.SwapHoriz, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Change video")
                }
                TextButton(onClick = onRemove, enabled = !state.isBusy) {
                    Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Remove")
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.VideoFile, null, tint = Pal.Accent, modifier = Modifier.size(52.dp))
            }
            Text("Import a video to begin", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Muted("DubFlow copies it into the project, so you will see the copy progress and the details when it is ready.")
            BigButton("Import video", Icons.Default.VideoFile, !state.isBusy, onPick)
        }
    }

    val segCount = if (state.transcript.isBlank()) 0 else TranscriptUtils.parse(state.transcript, 0L).size
    val speakers = TranscriptUtils.speakers(state.transcript).size
    val trSegs = if (state.translated.isBlank()) 0 else TranscriptUtils.parse(state.translated, 0L).size
    AppCard {
        Text("Your dubbing steps", fontWeight = FontWeight.SemiBold)
        StepRow(1, "Import video", if (v != null) "Ready · ${fmtDuration(v.durationMs)}" else "Choose a video from your phone", v != null) { if (v == null) onPick() }
        StepRow(2, "Transcript", if (segCount > 0) "$segCount lines · $speakers speaker(s)" else "Speech to text with timestamps", segCount > 0) { state.page = Page.TRANSCRIPT }
        StepRow(3, "Translate", if (trSegs > 0) "${state.targetLang} · $trSegs lines" else "Into ${state.targetLang}", trSegs > 0) { state.page = Page.TRANSLATE }
        StepRow(4, "Dubbed voice", if (state.dubAudio != null) "Voice track ready" else "Male / female voices per speaker", state.dubAudio != null) { state.page = Page.VOICE }
        StepRow(5, "Export MP4", if (state.lastExport != null) "Exported" else "Video + new audio", state.lastExport != null) { state.page = Page.VOICE }
    }

    AppCard {
        Text("Quick tool", fontWeight = FontWeight.SemiBold)
        SoftButton("Extract audio to Music/DubFlow", Icons.Default.GraphicEq, v != null && !state.isBusy) { state.extractAudioTool() }
    }
}

// ---------- Transcript ----------

@Composable
fun TranscriptScreen(state: ProjectState, onSpeech: () -> Unit) {
    val hasVideo = state.video != null
    AppCard {
        Text("Get the transcript", fontWeight = FontWeight.SemiBold)
        LanguageDropdown("Spoken language", state.sourceLang, listOf("Auto detect") + Languages.all) { state.sourceLang = it }
        BigButton("Groq Whisper · accurate timestamps", Icons.Default.Subtitles, hasVideo && !state.isBusy) { state.transcribeGroq() }
        SoftButton("Gemini · detect speakers + gender", Icons.Default.AutoAwesome, hasVideo && !state.isBusy) { state.transcribeGemini() }
        if (state.setting(Keys.HF).isNotBlank()) {
            SoftButton("Hugging Face Whisper", Icons.Default.Subtitles, hasVideo && !state.isBusy) { state.transcribeHuggingFace() }
        }
        SoftButton("Dictate with phone speech recognition", Icons.Default.Mic, !state.isBusy) { onSpeech() }
        if (!hasVideo) Muted("Import a video on the Project tab first.")
        else Muted("New keys are free to create: Groq (console.groq.com) and Gemini (aistudio.google.com). Add them in Settings.")
    }

    val segs = if (state.transcript.isBlank()) 0 else TranscriptUtils.parse(state.transcript, 0L).size
    AppCard {
        Text("Transcript editor", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            state.transcript, { state.transcript = it }, modifier = Modifier.fillMaxWidth().height(260.dp),
            placeholder = { Text("[00:02-00:05] Speaker 1: Hello…\n[00:05-00:09] Speaker 2: Hi!") }
        )
        Muted(if (segs > 0) "$segs lines · saved automatically" else "Format: [mm:ss-mm:ss] Speaker 1: text. Time and speaker are optional.")
    }

    val speakers = TranscriptUtils.speakers(state.transcript)
    if (speakers.isNotEmpty()) SpeakersCard(state, speakers)
}

@Composable
fun SpeakersCard(state: ProjectState, speakers: List<String>) {
    AppCard {
        Text("Speakers & voices", fontWeight = FontWeight.SemiBold)
        Muted("Each speaker gets a matching male or female voice in the dub.")
        speakers.forEach { sp ->
            val g = state.genderOf(sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sp, modifier = Modifier.weight(1f))
                FilterChip(g == Gender.MALE, { state.setGender(sp, Gender.MALE) }, label = { Text("Male") })
                Spacer(Modifier.width(8.dp))
                FilterChip(g == Gender.FEMALE, { state.setGender(sp, Gender.FEMALE) }, label = { Text("Female") })
            }
        }
    }
}

// ---------- Translate ----------

@Composable
fun TranslateScreen(state: ProjectState) {
    val provider = state.translateProviderLabel()
    AppCard {
        Text("Translate", fontWeight = FontWeight.SemiBold)
        LanguageDropdown("From", state.sourceLang, listOf("Auto detect") + Languages.all) { state.sourceLang = it }
        LanguageDropdown("To", state.targetLang, Languages.all) { state.targetLang = it }
        BigButton("Translate transcript", Icons.Default.Translate, state.transcript.isNotBlank() && !state.isBusy) { state.translate() }
        Muted(
            if (provider.isEmpty()) "No translation provider yet. A free Gemini key in Settings is the easiest."
            else "Using $provider. Timestamps and speakers are kept."
        )
        if (state.transcript.isBlank()) Muted("The transcript is empty. Create it on the Transcript tab first.")
    }
    AppCard {
        Text("Translated text (editable)", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            state.translated, { state.translated = it }, modifier = Modifier.fillMaxWidth().height(300.dp),
            placeholder = { Text("The dubbing voice reads exactly this text.") }
        )
        Muted("Fix wording here before generating the voice. Saved automatically.")
    }
    val speakers = TranscriptUtils.speakers(state.translated)
    if (speakers.isNotEmpty()) SpeakersCard(state, speakers)
}

// ---------- Voice & Export ----------

@Composable
fun VoiceScreen(state: ProjectState, onPickAudio: () -> Unit, onOpen: (Uri, String) -> Unit, onShare: (Uri, String) -> Unit) {
    val providers = state.config().ttsProviders()
    AppCard {
        Text("1 · Dubbed voice", fontWeight = FontWeight.SemiBold)
        Muted(
            if (providers.isEmpty()) "No voice provider yet. Add one in Settings (Azure, Google, Sarvam or ElevenLabs)."
            else "Voices from: " + providers.joinToString(" → ") + " (falls back in this order)"
        )
        Text("Max speed-up for long lines: ${String.format(Locale.US, "%.2f", state.maxSpeed)}×", fontSize = 13.sp)
        Slider(state.maxSpeed, { state.maxSpeed = it }, valueRange = 1.0f..1.6f)
        BigButton("Generate dubbed voice", Icons.Default.RecordVoiceOver, state.translated.isNotBlank() && !state.isBusy) { state.renderVoice() }
        if (state.translated.isBlank()) Muted("Translate the transcript first.")
        if (state.dubAudio != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, null, tint = Pal.Ok, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Dubbed voice ready", color = Pal.Ok, fontSize = 13.sp)
            }
            if (state.dubReport.isNotBlank()) Muted(state.dubReport)
        }
    }

    AppCard {
        Text("2 · Audio for the video", fontWeight = FontWeight.SemiBold)
        val options = listOf(
            AudioChoice.DUB to "Dubbed voice", AudioChoice.CUSTOM to "My audio file",
            AudioChoice.MUTE to "Silent", AudioChoice.ORIGINAL to "Original audio"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.take(2).forEach { (c, l) ->
                FilterChip(state.audioChoice == c, { state.audioChoice = c }, label = { Text(l) },
                    enabled = (c != AudioChoice.DUB || state.dubAudio != null) && (c != AudioChoice.CUSTOM || state.customAudio != null))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.drop(2).forEach { (c, l) -> FilterChip(state.audioChoice == c, { state.audioChoice = c }, label = { Text(l) }) }
        }
        SoftButton(if (state.customAudio == null) "Import my own audio file" else "Audio: ${state.customAudioName}", Icons.Default.AudioFile, !state.isBusy, onPickAudio)
        Muted("Any audio Android can decode works (MP3, WAV, M4A…). It is converted to AAC automatically.")
    }

    AppCard {
        Text("3 · Export", fontWeight = FontWeight.SemiBold)
        BigButton("Export MP4", Icons.Default.Movie, state.video != null && !state.isBusy) { state.exportVideo() }
        Muted("The video image is copied without re-encoding, so it is fast and keeps full quality. H.264 / H.265 videos work best.")
        val r = state.lastExport
        val u = r?.uri
        val m = r?.mime
        if (r != null && u != null && m != null) {
            Muted(r.note)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onOpen(u, m) }) { Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Play") }
                OutlinedButton(onClick = { onShare(u, m) }) { Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Share") }
            }
        }
    }
}

// ---------- Settings ----------

private class Field(val key: String, val label: String, val secret: Boolean = true, val hint: String = "")

@Composable
fun SettingsScreen(state: ProjectState) {
    var showKeys by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Show keys", modifier = Modifier.weight(1f))
        Switch(showKeys, { showKeys = it })
    }
    Muted("Keys are saved on this phone only and never leave it except to call the provider you chose. Everything below is optional.")

    @Composable
    fun Group(title: String, note: String, fields: List<Field>) {
        AppCard {
            Text(title, fontWeight = FontWeight.SemiBold)
            Muted(note)
            fields.forEach { f ->
                OutlinedTextField(
                    value = state.setting(f.key), onValueChange = { state.setSetting(f.key, it) },
                    label = { Text(f.label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { if (f.hint.isNotEmpty()) Text(f.hint) },
                    visualTransformation = if (f.secret && !showKeys) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions.Default
                )
            }
        }
    }

    Group("Transcription", "Groq gives timestamps (free key, 25 MB audio limit). Gemini detects speakers and gender.", listOf(
        Field(Keys.GROQ, "Groq API key"),
        Field(Keys.GEMINI, "Gemini API key"),
        Field(Keys.GEMINI_MODEL, "Gemini model", false, "gemini-flash-latest"),
        Field(Keys.HF, "Hugging Face token (optional)")
    ))
    Group("Translation", "Gemini is used first when its key is set; otherwise LibreTranslate.", listOf(
        Field(Keys.LIBRE_URL, "LibreTranslate URL", false, "https://your-server/translate"),
        Field(Keys.LIBRE_KEY, "LibreTranslate API key")
    ))
    Group("Voices", "Tried in this order: ElevenLabs, Sarvam AI, Google Cloud TTS, Azure. Only configured ones run.", listOf(
        Field(Keys.AZURE_KEY, "Azure Speech key"),
        Field(Keys.AZURE_REGION, "Azure region", false, "e.g. southeastasia"),
        Field(Keys.GOOGLE_TTS, "Google Cloud TTS key"),
        Field(Keys.SARVAM, "Sarvam AI key"),
        Field(Keys.ELEVEN_KEY, "ElevenLabs key"),
        Field(Keys.ELEVEN_FEMALE, "ElevenLabs female voice ID", false),
        Field(Keys.ELEVEN_MALE, "ElevenLabs male voice ID", false)
    ))
}
