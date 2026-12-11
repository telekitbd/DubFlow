package com.dubflow.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf<Uri?>(null)
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incoming = sharedVideo(intent)
        setContent {
            DubFlowTheme { DubFlowApp(incoming, resumeTick) { incoming = null } }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = sharedVideo(intent)
    }

    @Suppress("DEPRECATION")
    private fun sharedVideo(i: Intent?): Uri? {
        if (i == null || i.action != Intent.ACTION_SEND) return null
        return if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
    }
}

fun openResult(context: Context, uri: Uri, mime: String) {
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(i) } catch (e: ActivityNotFoundException) { /* no app can open it */ }
}

fun shareResult(context: Context, uri: Uri, mime: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(chooser) } catch (e: ActivityNotFoundException) { /* nothing to share with */ }
}

/** Opens the phone's text-to-speech settings so the user can download offline voice data. */
fun openVoiceSettings(context: Context) {
    val tries = listOf(Intent("com.android.settings.TTS_SETTINGS"), Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
    for (i in tries) {
        try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) { /* try the next one */ }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DubFlowApp(incoming: Uri?, resumeTick: Int, onIncomingHandled: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { ProjectState(context.applicationContext, scope) }
    val snackbar = remember { SnackbarHostState() }
    val view = LocalView.current

    var pendingVideo by remember { mutableStateOf<Uri?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingVideo = uri
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            state.pickCustomAudio(uri)
        }
    }
    val vaultScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { state.refreshVault() }
    val vaultPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { state.refreshVault() }
    val enableVault: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 30) {
            val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName))
            try { vaultScreen.launch(i) } catch (e: Exception) {
                try { vaultScreen.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } catch (e2: Exception) {
                    state.notice = "Could not open the storage permission screen."
                }
            }
        } else {
            vaultPermission.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) state.appendSpoken(spoken) else state.notice = "No speech was recognised."
    }

    LaunchedEffect(incoming) {
        if (incoming != null) {
            pendingVideo = incoming
            onIncomingHandled()
        }
    }
    LaunchedEffect(pendingVideo) {
        val u = pendingVideo
        if (u != null && !state.hasContent) {
            state.importVideo(u)
            pendingVideo = null
        }
    }
    LaunchedEffect(resumeTick) { state.refreshVault() }
    LaunchedEffect(state.transcript, state.translated, state.sourceLang, state.targetLang) {
        delay(700)
        state.persistText()
    }
    LaunchedEffect(state.notice) {
        val n = state.notice
        if (n != null) {
            state.notice = null
            snackbar.showSnackbar(n)
        }
    }
    LaunchedEffect(state.isBusy) { view.keepScreenOn = state.isBusy }
    BackHandler(enabled = state.page != Page.PROJECT) { state.page = Page.PROJECT }

    val pickVideo: () -> Unit = { videoPicker.launch(arrayOf("video/*", "audio/*")) }
    val pickAudio: () -> Unit = { audioPicker.launch(arrayOf("audio/*")) }
    val startSpeech: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak the dialogue")
        }
        try { speechLauncher.launch(intent) } catch (e: Exception) { state.notice = "Speech recognition is not available on this device." }
    }

    val pending = pendingVideo
    if (pending != null && state.hasContent) {
        AlertDialog(
            onDismissRequest = { pendingVideo = null },
            title = { Text("Start a new project?") },
            text = { Text("Importing this video replaces the current video, transcript, translation and dubbed voice.") },
            confirmButton = { TextButton(onClick = { pendingVideo = null; state.importVideo(pending) }) { Text("Replace") } },
            dismissButton = { TextButton(onClick = { pendingVideo = null }) { Text("Keep current") } }
        )
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove this project?") },
            text = { Text("The imported video copy, transcript, translation and dubbed voice will be deleted from DubFlow. Exported files stay in your gallery.") },
            confirmButton = { TextButton(onClick = { confirmRemove = false; state.removeProject() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        containerColor = Pal.Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (state.page) {
                            Page.PROJECT -> "DubFlow"
                            Page.TRANSCRIPT -> "Transcript"
                            Page.TRANSLATE -> "Translate"
                            Page.VOICE -> "Voice & Export"
                            Page.SETTINGS -> "Settings"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    if (state.page == Page.SETTINGS) IconButton(onClick = { state.page = Page.PROJECT }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (state.page != Page.SETTINGS) IconButton(onClick = { state.page = Page.SETTINGS }) {
                        Icon(Icons.Default.Settings, "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Pal.Bg, titleContentColor = Pal.Text,
                    navigationIconContentColor = Pal.Text, actionIconContentColor = Pal.Text
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Pal.Surface) {
                listOf(
                    Triple(Page.PROJECT, "Project", Icons.Default.Home),
                    Triple(Page.TRANSCRIPT, "Transcript", Icons.Default.Subtitles),
                    Triple(Page.TRANSLATE, "Translate", Icons.Default.Translate),
                    Triple(Page.VOICE, "Voice", Icons.Default.RecordVoiceOver)
                ).forEach { (p, label, icon) ->
                    NavigationBarItem(
                        selected = state.page == p, onClick = { state.page = p },
                        icon = { Icon(icon, null) }, label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val job = state.job
            if (job != null && !(job.running && job.kind == JobKind.IMPORT && state.page == Page.PROJECT)) {
                JobCard(
                    job, onCancel = { state.cancel() }, onDismiss = { state.dismissJob() },
                    onOpen = { u, m -> openResult(context, u, m) }, onShare = { u, m -> shareResult(context, u, m) }
                )
            }
            Column(
                Modifier.weight(1f).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (state.page) {
                    Page.PROJECT -> ProjectScreen(state, pickVideo, { confirmRemove = true }, enableVault,
                        { u, m -> openResult(context, u, m) }, { u, m -> shareResult(context, u, m) })
                    Page.TRANSCRIPT -> TranscriptScreen(state, startSpeech)
                    Page.TRANSLATE -> TranslateScreen(state)
                    Page.VOICE -> VoiceScreen(state, pickAudio,
                        { u, m -> openResult(context, u, m) }, { u, m -> shareResult(context, u, m) })
                    Page.SETTINGS -> SettingsScreen(state, enableVault) { openVoiceSettings(context) }
                }
            }
        }
    }
}
