package com.dubflow.app

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
    val Warn = Color(0xFFFFC46B)
    val Outline = Color(0xFF2E3340)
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

// ---------- new building blocks ----------

private val SpeakerColors = listOf(Pal.Accent, Pal.Mint, Color(0xFFFFB86B), Color(0xFFFF8FAB), Color(0xFF7DD3FC), Color(0xFFC4F36B))

private fun fmtMb(mb: Long): String = if (mb >= 1024) String.format(Locale.US, "%.1f GB", mb / 1024.0) else "$mb MB"

@Composable
fun Pill(text: String, color: Color) {
    Box(Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color = Pal.Accent, size: Int = 36) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size((size * 0.55f).dp))
    }
}

@Composable
fun SectionCard(
    title: String, icon: ImageVector, subtitle: String? = null, tint: Color = Pal.Accent,
    trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit
) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Pal.Surface), border = BorderStroke(1.dp, Pal.Outline)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon, tint)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    if (subtitle != null) Text(subtitle, color = Pal.Muted, fontSize = 12.sp)
                }
                if (trailing != null) trailing()
            }
            content()
        }
    }
}

@Composable
fun ChoiceTile(
    selected: Boolean, icon: ImageVector, title: String, desc: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val alpha = if (enabled) 1f else 0.4f
    Column(
        modifier.clip(shape)
            .background(if (selected) Pal.Accent.copy(alpha = 0.12f) else Pal.SurfaceHigh.copy(alpha = 0.5f))
            .border(1.5.dp, if (selected) Pal.Accent else Pal.Outline, shape)
            .clickable(enabled = enabled, onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = (if (selected) Pal.Accent else Pal.Muted).copy(alpha = alpha), modifier = Modifier.size(22.dp))
            Spacer(Modifier.weight(1f))
            if (selected) Icon(Icons.Default.CheckCircle, null, tint = Pal.Accent, modifier = Modifier.size(18.dp))
        }
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Pal.Text.copy(alpha = alpha))
        Text(desc, color = Pal.Muted.copy(alpha = alpha), fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
fun StatTile(modifier: Modifier, icon: ImageVector, label: String, value: String) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Pal.SurfaceHigh.copy(alpha = 0.6f)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(icon, null, tint = Pal.Mint, modifier = Modifier.size(16.dp))
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(label, color = Pal.Muted, fontSize = 11.sp)
    }
}

@Composable
fun EngineSelector(state: ProjectState) {
    val device = state.isDeviceEngine
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceTile(
            device, Icons.Default.PhoneAndroid, "On this phone", "Offline voice and translation using your CPU and RAM. No keys needed.",
            Modifier.weight(1f).fillMaxHeight()
        ) { state.setSetting(Keys.ENGINE, "device") }
        ChoiceTile(
            !device, Icons.Default.Cloud, "Cloud APIs", "Your own Gemini, Azure, Google or ElevenLabs keys. Studio quality.",
            Modifier.weight(1f).fillMaxHeight()
        ) { state.setSetting(Keys.ENGINE, "cloud") }
    }
}

@Composable
fun DeviceCard(state: ProjectState) {
    val ctx = LocalContext.current
    val busy = state.job?.running == true
    val info = remember(busy) { DeviceStats.read(ctx) }
    val used = if (info.ramTotalMb > 0) (1f - info.ramFreeMb.toFloat() / info.ramTotalMb).coerceIn(0f, 1f) else 0f
    SectionCard("This phone", Icons.Default.Memory, "Dubbing can run on your own processor and memory", Pal.Mint) {
        EngineSelector(state)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(Modifier.weight(1f), Icons.Default.Speed, "CPU cores", "${info.cores}")
            StatTile(Modifier.weight(1f), Icons.Default.Memory, "RAM free", fmtMb(info.ramFreeMb))
            StatTile(Modifier.weight(1f), Icons.Default.Storage, "Storage free", fmtMb(info.storageFreeMb))
        }
        LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Pal.Mint)
        Muted("RAM in use ${(used * 100).toInt()}% of ${fmtMb(info.ramTotalMb)}  ·  ${info.abi}")
    }
}

enum class StepStatus { DONE, NEXT, TODO }

@Composable
fun PipelineRow(index: Int, icon: ImageVector, title: String, subtitle: String, status: StepStatus, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val next = status == StepStatus.NEXT
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (next) Pal.Accent.copy(alpha = 0.10f) else Color.Transparent)
            .border(1.dp, if (next) Pal.Accent.copy(alpha = 0.6f) else Color.Transparent, shape)
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(when (status) { StepStatus.DONE -> Pal.Ok; StepStatus.NEXT -> Pal.Accent; StepStatus.TODO -> Pal.SurfaceHigh }),
            contentAlignment = Alignment.Center
        ) {
            if (status == StepStatus.DONE) Icon(Icons.Default.Check, null, tint = Color(0xFF06281A), modifier = Modifier.size(19.dp))
            else Icon(icon, null, tint = if (next) Color(0xFF2B1B5C) else Pal.Muted, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("$index · $title", fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = Pal.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (status == StepStatus.DONE) Pill("Done", Pal.Ok) else if (next) Pill("Next", Pal.Accent)
    }
}

@Composable
fun LinePreview(text: String, maxLines: Int = 6) {
    val segs = remember(text) { if (text.isBlank()) emptyList() else TranscriptUtils.parse(text, 0L) }
    if (segs.isNotEmpty()) {
        val speakers = remember(segs) { segs.map { it.speaker }.distinct() }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            segs.take(maxLines).forEach { sg ->
                val c = SpeakerColors[speakers.indexOf(sg.speaker).coerceAtLeast(0) % SpeakerColors.size]
                Row(verticalAlignment = Alignment.Top) {
                    Text(TranscriptUtils.formatTime(sg.startMs), color = Pal.Muted, fontSize = 11.sp, modifier = Modifier.width(40.dp).padding(top = 4.dp))
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.10f)).padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Text(sg.speaker, color = c, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(sg.text, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
            if (segs.size > maxLines) Muted("+ ${segs.size - maxLines} more lines in the editor below")
        }
    }
}

@Composable
fun PairPreview(original: String, translated: String, maxPairs: Int = 4) {
    val a = remember(original) { if (original.isBlank()) emptyList() else TranscriptUtils.parse(original, 0L) }
    val b = remember(translated) { if (translated.isBlank()) emptyList() else TranscriptUtils.parse(translated, 0L) }
    if (a.isNotEmpty() && b.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0 until minOf(maxPairs, a.size, b.size)) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Pal.SurfaceHigh.copy(alpha = 0.5f)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(a[i].text, color = Pal.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                    Text(b[i].text, color = Pal.Mint, fontSize = 14.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}

// ---------- Project ----------

@Composable
fun ProjectScreen(
    state: ProjectState, onPick: () -> Unit, onRemove: () -> Unit, onEnableVault: () -> Unit,
    onOpen: (Uri, String) -> Unit, onShare: (Uri, String) -> Unit
) {
    val v = state.video
    val job = state.job
    val segCount = if (state.transcript.isBlank()) 0 else TranscriptUtils.parse(state.transcript, 0L).size
    val speakers = TranscriptUtils.speakers(state.transcript).size
    val trSegs = if (state.translated.isBlank()) 0 else TranscriptUtils.parse(state.translated, 0L).size

    if (!state.vaultAccess) {
        Card(
            Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Pal.Warn.copy(alpha = 0.12f)),
            border = BorderStroke(1.dp, Pal.Warn.copy(alpha = 0.5f))
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, null, tint = Pal.Warn, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Keep your API keys safe", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Keys are lost on uninstall unless you allow permanent storage once.", color = Pal.Muted, fontSize = 12.sp)
                }
                TextButton(onClick = onEnableVault) { Text("Allow") }
            }
        }
    }

    // hero / video
    if (job != null && job.running && job.kind == JobKind.IMPORT) {
        SectionCard("Importing video", Icons.Default.VideoFile, "Copying into the project", trailing = { TextButton(onClick = { state.cancel() }) { Text("Cancel") } }) {
            ProgressBlock(job.progress, job.step)
        }
    } else if (v != null) {
        Card(
            Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Pal.Surface), border = BorderStroke(1.dp, Pal.Outline)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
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
                Text(v.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val swap = v.rotation == 90 || v.rotation == 270
                val w = if (swap) v.height else v.width
                val h = if (swap) v.width else v.height
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (v.isAudioOnly) Pill("Audio only", Pal.Accent) else Pill("${w}×${h}", Pal.Accent)
                    Pill(fmtSize(v.sizeBytes), Pal.Mint)
                    Pill(if (v.isAudioOnly) codecName(v.audioMime) else "${codecName(v.videoMime)} / ${codecName(v.audioMime)}", Pal.Muted)
                }
                if (!v.hasAudio) Text("This video has no audio track, so it can't be transcribed. You can still add a new voice.", color = Pal.Error, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPick, enabled = !state.isBusy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.SwapHoriz, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Change file")
                    }
                    TextButton(onClick = onRemove, enabled = !state.isBusy) {
                        Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Remove")
                    }
                }
            }
        }
    } else {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3B2A78), Color(0xFF173B4B))))
                .padding(22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Movie, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Text("Dub any video or audio into your language", fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, color = Color.White)
                Text(
                    "Transcribe, translate and speak it with male and female voices, then export a new MP4 (or MP3 for an audio file). " +
                        if (state.isDeviceEngine) "Translation and voice run on this phone." else "Using your cloud keys.",
                    color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, lineHeight = 18.sp
                )
                BigButton("Import video or audio", Icons.Default.VideoFile, !state.isBusy, onPick)
            }
        }
    }

    // pipeline
    val done = listOf(v != null, segCount > 0, trSegs > 0, state.dubAudio != null, state.lastExport != null)
    val nextIdx = done.indexOfFirst { !it }
    fun status(i: Int) = if (done[i]) StepStatus.DONE else if (i == nextIdx) StepStatus.NEXT else StepStatus.TODO
    val go: (Int) -> Unit = { i ->
        when (i) {
            0 -> onPick()
            1 -> state.page = Page.TRANSCRIPT
            2 -> state.page = Page.TRANSLATE
            else -> state.page = Page.VOICE
        }
    }
    val titles = listOf("Import video or audio", "Transcript", "Translate", "Dubbed voice", if (state.isAudioOnly) "Export MP3" else "Export MP4")
    SectionCard(
        "Your dubbing steps", Icons.Default.AutoAwesome, "${done.count { it }} of 5 complete",
        trailing = { Pill(if (state.isDeviceEngine) "On this phone" else "Cloud", if (state.isDeviceEngine) Pal.Mint else Pal.Accent) }
    ) {
        LinearProgressIndicator(progress = { done.count { it } / 5f }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
        PipelineRow(1, Icons.Default.VideoFile, titles[0], if (v != null) "Ready · ${fmtDuration(v.durationMs)}" else "Choose a video or MP3 from your phone", status(0)) { go(0) }
        PipelineRow(2, Icons.Default.Subtitles, titles[1], if (segCount > 0) "$segCount lines · $speakers speaker(s)" else "Speech to text with timestamps", status(1)) { go(1) }
        PipelineRow(3, Icons.Default.Translate, titles[2], if (trSegs > 0) "${state.targetLang} · $trSegs lines" else "Into ${state.targetLang}", status(2)) { go(2) }
        PipelineRow(4, Icons.Default.RecordVoiceOver, titles[3], if (state.dubAudio != null) "Voice track ready" else "Male / female voice per speaker", status(3)) { go(3) }
        PipelineRow(5, Icons.Default.Movie, titles[4], if (state.lastExport != null) (if (state.isAudioOnly) "Exported to Music/DubFlow" else "Exported to Movies/DubFlow") else (if (state.isAudioOnly) "Dubbed voice as MP3" else "Video + new audio"), status(4)) { go(4) }
        if (nextIdx in 1..4 && v != null) {
            BigButton("Continue: ${titles[nextIdx]}", Icons.AutoMirrored.Filled.ArrowForward, !state.isBusy) { go(nextIdx) }
        }
    }

    DeviceCard(state)

    SectionCard("Quick tool", Icons.Default.GraphicEq, "Save the original audio as an MP3 file", Pal.Mint) {
        SoftButton("Extract audio to MP3 (Music/DubFlow)", Icons.Default.GraphicEq, v != null && !state.isBusy) { state.extractAudioTool() }
    }
}

// ---------- Transcript ----------

@Composable
fun TranscriptScreen(state: ProjectState, onSpeech: () -> Unit) {
    val hasVideo = state.video != null
    SectionCard("Get the transcript", Icons.Default.Subtitles, "Speech to text with timestamps") {
        LanguageDropdown("Spoken language", state.sourceLang, listOf("Auto detect") + Languages.all) { state.sourceLang = it }
        BigButton("Groq Whisper · accurate timestamps", Icons.Default.Subtitles, hasVideo && !state.isBusy) { state.transcribeGroq() }
        SoftButton("Gemini · detect speakers + gender", Icons.Default.AutoAwesome, hasVideo && !state.isBusy) { state.transcribeGemini() }
        if (state.setting(Keys.HF).isNotBlank()) {
            SoftButton("Hugging Face Whisper", Icons.Default.Subtitles, hasVideo && !state.isBusy) { state.transcribeHuggingFace() }
        }
        SoftButton("Dictate with phone speech recognition", Icons.Default.Mic, !state.isBusy) { onSpeech() }
        if (!hasVideo) Muted("Import a video or audio file on the Project tab first.")
        else Muted("Free keys: Groq (console.groq.com) and Gemini (aistudio.google.com). Add them in Settings once; they stay saved.")
    }

    val segs = if (state.transcript.isBlank()) 0 else TranscriptUtils.parse(state.transcript, 0L).size
    val speakers = TranscriptUtils.speakers(state.transcript)
    if (segs > 0) {
        SectionCard(
            "Preview", Icons.Default.Mic, "$segs lines · ${speakers.size} speaker(s)", Pal.Mint
        ) { LinePreview(state.transcript) }
    }
    SectionCard("Transcript editor", Icons.Default.AudioFile, "Edit freely, it is saved automatically") {
        OutlinedTextField(
            state.transcript, { state.transcript = it }, modifier = Modifier.fillMaxWidth().height(260.dp),
            placeholder = { Text("[00:02-00:05] Speaker 1: Hello…\n[00:05-00:09] Speaker 2: Hi!") }
        )
        Muted(if (segs > 0) "$segs lines · saved automatically" else "Format: [mm:ss-mm:ss] Speaker 1: text. Time and speaker are optional.")
    }
    if (speakers.isNotEmpty()) SpeakersCard(state, speakers)
}

@Composable
fun SpeakersCard(state: ProjectState, speakers: List<String>) {
    SectionCard("Speakers & voices", Icons.Default.RecordVoiceOver, "Each speaker gets a matching male or female voice") {
        speakers.forEachIndexed { i, sp ->
            val g = state.genderOf(sp)
            val c = SpeakerColors[i % SpeakerColors.size]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c))
                Spacer(Modifier.width(10.dp))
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
    SectionCard(
        "Translate", Icons.Default.Translate, if (provider.isEmpty()) "No provider yet" else "Using $provider",
        trailing = { Pill(if (state.isDeviceEngine) "Offline" else "Cloud", if (state.isDeviceEngine) Pal.Mint else Pal.Accent) }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                LanguageDropdown("From", state.sourceLang, listOf("Auto detect") + Languages.all) { state.sourceLang = it }
            }
            IconButton(
                onClick = {
                    if (state.sourceLang != "Auto detect") {
                        val a = state.sourceLang
                        state.sourceLang = state.targetLang
                        state.targetLang = a
                    }
                },
                enabled = state.sourceLang != "Auto detect"
            ) { Icon(Icons.Default.SwapHoriz, "Swap languages") }
            Box(Modifier.weight(1f)) {
                LanguageDropdown("To", state.targetLang, Languages.all) { state.targetLang = it }
            }
        }
        BigButton("Translate transcript", Icons.Default.Translate, state.transcript.isNotBlank() && !state.isBusy) { state.translate() }
        Muted(
            if (state.isDeviceEngine) "Runs on this phone. The first time for a language pair it downloads a small language pack (about 30 MB), then it works offline. Timestamps and speakers are kept."
            else if (provider.isEmpty()) "No translation provider yet. A free Gemini key in Settings is the easiest, or switch to On this phone."
            else "Timestamps and speakers are kept."
        )
        if (state.transcript.isBlank()) Muted("The transcript is empty. Create it on the Transcript tab first.")
    }
    if (state.translated.isNotBlank() && state.transcript.isNotBlank()) {
        SectionCard("Side by side", Icons.Default.SwapHoriz, "Original and ${state.targetLang}", Pal.Mint) {
            PairPreview(state.transcript, state.translated)
        }
    }
    SectionCard("Translated text", Icons.Default.Subtitles, "The dubbing voice reads exactly this text") {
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
    val device = state.isDeviceEngine
    SectionCard(
        "Dubbed voice", Icons.Default.RecordVoiceOver,
        if (device) "Made by your phone's own speech engine" else if (providers.isEmpty()) "No voice provider yet" else providers.joinToString(" → "),
        trailing = { Pill(if (device) "On this phone" else "Cloud", if (device) Pal.Mint else Pal.Accent) }
    ) {
        if (device) Muted("Uses your processor and RAM, no internet or key. If a voice is missing, download it from Settings → Phone voice settings.")
        else if (providers.isEmpty()) Muted("Add a free Gemini key (natural voices), or Azure, Google, Sarvam, ElevenLabs, in Settings, or switch to On this phone.")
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

    val speakers = TranscriptUtils.speakers(state.translated)
    if (speakers.isNotEmpty()) SpeakersCard(state, speakers)

    if (!state.isAudioOnly) SectionCard("Audio for the video", Icons.Default.MusicNote, "Pick what the exported video plays", Pal.Mint) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile(
                state.audioChoice == AudioChoice.DUB, Icons.Default.RecordVoiceOver, "Dubbed voice",
                if (state.dubAudio != null) "Your new voice track" else "Generate it first",
                Modifier.weight(1f).fillMaxHeight(), enabled = state.dubAudio != null
            ) { state.audioChoice = AudioChoice.DUB }
            ChoiceTile(
                state.audioChoice == AudioChoice.ORIGINAL, Icons.Default.GraphicEq, "Original audio",
                "Keep the video's own sound", Modifier.weight(1f).fillMaxHeight()
            ) { state.audioChoice = AudioChoice.ORIGINAL }
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile(
                state.audioChoice == AudioChoice.CUSTOM, Icons.Default.AudioFile, "My audio file",
                if (state.customAudio != null) state.customAudioName else "Import one below",
                Modifier.weight(1f).fillMaxHeight(), enabled = state.customAudio != null
            ) { state.audioChoice = AudioChoice.CUSTOM }
            ChoiceTile(
                state.audioChoice == AudioChoice.MUTE, Icons.Default.MicOff, "Silent",
                "No sound at all", Modifier.weight(1f).fillMaxHeight()
            ) { state.audioChoice = AudioChoice.MUTE }
        }
        if (state.audioChoice == AudioChoice.MUTE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = Pal.Warn, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Silent is selected, so the exported video will have no sound.", color = Pal.Warn, fontSize = 12.sp)
            }
        }
        SoftButton(if (state.customAudio == null) "Import my own audio file" else "Change audio file", Icons.Default.AudioFile, !state.isBusy, onPickAudio)
        Muted("Any audio Android can decode works (MP3, WAV, M4A…). It is converted to AAC automatically.")
    }

    SectionCard("Export", Icons.Default.Movie, if (state.isAudioOnly) "Saved to Music/DubFlow" else "Saved to Movies/DubFlow") {
        BigButton(if (state.isAudioOnly) "Export MP3" else "Export MP4", Icons.Default.Movie, state.video != null && !state.isBusy) { state.exportVideo() }
        if (state.isAudioOnly) Muted("Saves the dubbed voice as a normal MP3 that plays in any player.")
        else Muted("The video image is copied without re-encoding, so it is fast and keeps full quality. H.264 / H.265 videos work best.")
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
fun SettingsScreen(state: ProjectState, onEnableVault: () -> Unit, onVoiceSettings: () -> Unit) {
    var showKeys by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all saved keys?") },
            text = { Text("Every API key and voice ID is erased from this app and from ${SettingsVault.displayPath()}. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; state.deleteAllKeys() }) { Text("Delete", color = Pal.Error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    SectionCard("Processing engine", Icons.Default.Memory, "Where translation and voice are made", Pal.Mint) {
        EngineSelector(state)
        if (state.isDeviceEngine) {
            Muted("Translation uses an offline language pack and the voice comes from your phone's speech engine. Transcription still needs a free Groq or Gemini key.")
            SoftButton("Phone voice settings (download offline voices)", Icons.Default.RecordVoiceOver, true, onVoiceSettings)
        } else {
            Muted("Cloud mode uses the keys below.")
        }
    }

    val protectedNow = state.vaultAccess
    SectionCard(
        "Key storage", Icons.Default.Shield, "Survives uninstall and reinstall",
        trailing = { Pill(if (protectedNow) "Protected" else "Not protected", if (protectedNow) Pal.Ok else Pal.Warn) }
    ) {
        if (protectedNow) {
            Muted("Your keys are also saved in ${SettingsVault.displayPath()} on this phone. After a reinstall, open DubFlow, allow storage access once, and they come back automatically. They are removed only when you delete them here.")
        } else {
            Muted("Allow storage access once so your keys are kept in ${SettingsVault.displayPath()} and survive uninstall and reinstall.")
            BigButton("Allow permanent storage", Icons.Default.Lock, true, onEnableVault)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show keys", modifier = Modifier.weight(1f))
            Switch(showKeys, { showKeys = it })
        }
        OutlinedButton(
            onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().height(46.dp)
        ) {
            Icon(Icons.Default.Delete, null, Modifier.size(20.dp), tint = Pal.Error)
            Spacer(Modifier.width(8.dp))
            Text("Delete all saved keys", color = Pal.Error)
        }
    }

    @Composable
    fun Group(title: String, icon: ImageVector, note: String, fields: List<Field>) {
        val set = fields.count { state.setting(it.key).isNotBlank() }
        SectionCard(
            title, icon, note,
            trailing = { Pill("$set / ${fields.size} set", if (set > 0) Pal.Ok else Pal.Muted) }
        ) {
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

    Group("Transcription", Icons.Default.Subtitles, "Groq gives timestamps (free, 25 MB limit). Gemini detects speakers and gender.", listOf(
        Field(Keys.GROQ, "Groq API key"),
        Field(Keys.GEMINI, "Gemini API key"),
        Field(Keys.GEMINI_MODEL, "Gemini model", false, "gemini-flash-latest"),
        Field(Keys.HF, "Hugging Face token (optional)")
    ))
    Group("Translation (Cloud mode)", Icons.Default.Translate, "Gemini is used first when its key is set; otherwise LibreTranslate.", listOf(
        Field(Keys.LIBRE_URL, "LibreTranslate URL", false, "https://your-server/translate"),
        Field(Keys.LIBRE_KEY, "LibreTranslate API key")
    ))
    Group("Voices (Cloud mode)", Icons.Default.RecordVoiceOver, "Tried in order: ElevenLabs, Sarvam AI, Google Cloud TTS, Azure.", listOf(
        Field(Keys.AZURE_KEY, "Azure Speech key"),
        Field(Keys.AZURE_REGION, "Azure region", false, "e.g. southeastasia"),
        Field(Keys.GOOGLE_TTS, "Google Cloud TTS key"),
        Field(Keys.SARVAM, "Sarvam AI key"),
        Field(Keys.ELEVEN_KEY, "ElevenLabs key"),
        Field(Keys.ELEVEN_FEMALE, "ElevenLabs female voice ID", false),
        Field(Keys.ELEVEN_MALE, "ElevenLabs male voice ID", false)
    ))
}
