package com.tinyasr.lab

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tinyasr.lab.ui.AppTab
import com.tinyasr.lab.ui.TinyAsrViewModel
import com.tinyasr.lab.ui.components.EngineSettingsSheet
import com.tinyasr.lab.ui.components.LanguagePickerSheet
import com.tinyasr.lab.ui.screens.FileScreen
import com.tinyasr.lab.ui.screens.LidScreen
import com.tinyasr.lab.ui.screens.LiveScreen
import com.tinyasr.lab.ui.screens.ModelsScreen
import com.tinyasr.lab.ui.theme.TinyAsrTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TinyAsrTheme {
                TinyAsrApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TinyAsrApp(viewModel: TinyAsrViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showLanguageSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        } else {
            viewModel.showMessage("Microphone permission is required for live recording")
        }
        pendingMicAction = null
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.transcribeAudioUri(uri)
        }
    }

    val lidFilePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.analyzeLidAudioUri(uri)
        }
    }

    fun requireMicPermission(action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingMicAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "TinyASR",
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "OFFLINE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Engine settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = state.currentTab == AppTab.Live,
                    onClick = { viewModel.selectTab(AppTab.Live) },
                    icon = { Icon(Icons.Rounded.Mic, contentDescription = "Live") },
                    label = { Text("Live") }
                )
                NavigationBarItem(
                    selected = state.currentTab == AppTab.File,
                    onClick = { viewModel.selectTab(AppTab.File) },
                    icon = { Icon(Icons.Rounded.AudioFile, contentDescription = "File") },
                    label = { Text("File") }
                )
                NavigationBarItem(
                    selected = state.currentTab == AppTab.Lid,
                    onClick = { viewModel.selectTab(AppTab.Lid) },
                    icon = { Icon(Icons.Rounded.Language, contentDescription = "Detect") },
                    label = { Text("Detect") }
                )
                NavigationBarItem(
                    selected = state.currentTab == AppTab.Models,
                    onClick = { viewModel.selectTab(AppTab.Models) },
                    icon = { Icon(Icons.Rounded.CloudDone, contentDescription = "Models") },
                    label = { Text("Models") }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.isInitializing) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = state.initStatus,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Unpacking bundled INT4 Zipformer, Silero VAD, TinyLID & TinyPAR",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    state.errorBanner?.let { err ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = viewModel::dismissError,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Dismiss",
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }

                    when (state.currentTab) {
                        AppTab.Live -> LiveScreen(
                            state = state,
                            onToggleRecording = { requireMicPermission(viewModel::toggleLiveRecording) },
                            onOpenLanguagePicker = { showLanguageSheet = true },
                            onOpenSettings = { showSettingsSheet = true },
                            onToggleTimestamps = viewModel::toggleLiveTimestamps,
                            onClear = viewModel::clearLiveTranscript,
                            onCopiedMessage = viewModel::showMessage,
                            modifier = Modifier.weight(1f)
                        )
                        AppTab.File -> FileScreen(
                            state = state,
                            onPickAudioFile = { filePickerLauncher.launch(arrayOf("audio/*")) },
                            onTranscribeLastRecording = viewModel::transcribeLastRecording,
                            onToggleAutoDetect = viewModel::setFileAutoDetect,
                            onToggleTimestamps = viewModel::toggleFileTimestamps,
                            onCancel = viewModel::cancelFileTranscription,
                            onCopiedMessage = viewModel::showMessage,
                            modifier = Modifier.weight(1f)
                        )
                        AppTab.Lid -> LidScreen(
                            state = state,
                            onToggleRecord = { requireMicPermission(viewModel::toggleLidRecording) },
                            onPickFileForLid = { lidFilePickerLauncher.launch(arrayOf("audio/*")) },
                            onToggleExactMode = viewModel::setLidExactMode,
                            onToggleRestrict = viewModel::setLidRestrictToInstalled,
                            onUseDetectedLanguage = viewModel::jumpToLiveWithDetectedLanguage,
                            modifier = Modifier.weight(1f)
                        )
                        AppTab.Models -> ModelsScreen(
                            state = state,
                            onSearchChange = viewModel::updateModelSearch,
                            onDownloadPack = viewModel::downloadModelPack,
                            onCancelDownload = viewModel::cancelModelDownload,
                            onDeletePack = viewModel::deleteModelPack,
                            onActivatePack = viewModel::activateModelPack,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (showLanguageSheet) {
        LanguagePickerSheet(
            installedPackIds = state.models.installedPackIds,
            selectedPackId = state.live.selectedPackId,
            selectedLangCode = state.live.selectedLangCode,
            autoDetectEnabled = state.live.autoDetectLanguage,
            onSelectAutoDetect = { viewModel.setLiveAutoDetect(true) },
            onSelectLanguage = { pack, lang -> viewModel.selectLiveLanguage(pack, lang) },
            onOpenModelsTab = { viewModel.selectTab(AppTab.Models) },
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showSettingsSheet) {
        EngineSettingsSheet(
            settings = state.settings,
            engineVersion = state.engineVersion,
            bigCoreCount = state.bigCoreCount,
            activeThreads = state.activeThreads,
            onUpdateSettings = viewModel::updateSettings,
            onDismiss = { showSettingsSheet = false }
        )
    }
}
