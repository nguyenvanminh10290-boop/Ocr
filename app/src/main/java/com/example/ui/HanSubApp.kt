package com.example.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.OcrScanConfig
import com.example.model.ScanProgress
import com.example.model.SrtExportMode
import com.example.model.SubtitleCue
import com.example.ocr.SrtFormatter
import com.example.ui.components.ChatGptWebAutomationDialog
import com.example.ui.components.CueEditDialog
import com.example.ui.components.DubbingScreen
import com.example.ui.components.ProjectsHistoryScreen
import com.example.ui.components.SubtitleCueCard
import com.example.ui.components.TranslateMasterPromptSheet
import com.example.ui.components.VideoEditorScreen
import com.example.ui.components.VideoRoiPreviewPanel
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.RoseError
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HanSubApp(
    viewModel: HanSubViewModel = viewModel(),
    dubbingViewModel: DubbingViewModel = viewModel(),
    editorViewModel: VideoEditorViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dubbingUiState by dubbingViewModel.uiState.collectAsStateWithLifecycle()
    val editorUiState by editorViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    var editingCue by remember { mutableStateOf<SubtitleCue?>(null) }
    var showTranslateSheet by remember { mutableStateOf(false) }
    var activeWebViewPrompt by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            uri?.let { viewModel.onVideoPicked(it, takePersistablePermission = true) }
        }
    )

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let { viewModel.onVideoPicked(it, takePersistablePermission = true) }
        }
    )

    val exportSrtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-subrip"),
        onResult = { uri ->
            uri?.let { viewModel.exportSrtToUri(it) }
        }
    )

    val exportDubbingAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/mpeg"),
        onResult = { uri ->
            uri?.let { dubbingViewModel.saveAudioToUri(it) }
        }
    )

    val pickSrtFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let { dubbingViewModel.loadSrtFromUri(it) }
        }
    )

    val editorPickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            uri?.let { editorViewModel.onPickVideoUri(it) }
        }
    )

    val editorPickSrtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let { editorViewModel.loadSrtFromUri(it) }
        }
    )

    val editorImportFontLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let { editorViewModel.importCustomFontUri(it) }
        }
    )

    val editorExportVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4"),
        onResult = { uri ->
            uri?.let { editorViewModel.exportEditedVideo(it) }
        }
    )

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(dubbingUiState.snackbarMessage) {
        val msg = dubbingUiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            dubbingViewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(editorUiState.snackbarMessage) {
        val msg = editorUiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            editorViewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(uiState.activeTab, uiState.videoUri, uiState.cues) {
        if (uiState.activeTab == AppTab.EDITOR) {
            if (viewModel.player.isPlaying) {
                viewModel.player.pause()
            }
            if (uiState.videoUri != null && editorUiState.videoUri == null) {
                editorViewModel.syncFromStudio(
                    videoUri = uiState.videoUri,
                    videoTitle = uiState.videoTitle,
                    durationMs = uiState.durationMs,
                    aspectRatio = uiState.videoAspectRatio,
                    studioCues = uiState.cues,
                    studioRoi = uiState.roi
                )
            }
        }
    }

    if (uiState.activeTab == AppTab.HISTORY ||
        uiState.activeTab == AppTab.DUBBING ||
        uiState.activeTab == AppTab.EDITOR
    ) {
        BackHandler {
            viewModel.selectTab(AppTab.STUDIO)
        }
    }

    val activeCue = remember(uiState.cues, uiState.currentPositionMs) {
        uiState.cues.firstOrNull { cue ->
            uiState.currentPositionMs in cue.startMs..cue.endMs
        }
    }

    val openGalleryPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    val openFilePicker = {
        documentPickerLauncher.launch(arrayOf("video/*"))
    }

    val triggerSrtExport = {
        exportSrtLauncher.launch(viewModel.suggestedSrtFileName())
    }

    val triggerSrtShare = {
        viewModel.prepareShareSrt { shareUri ->
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/x-subrip"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Chia sẻ tệp phụ đề .SRT"))
        }
    }

    val triggerSrtCopy = {
        val srt = viewModel.buildFullSrtText()
        if (srt.isNotBlank()) {
            clipboardManager.setText(AnnotatedString(srt))
            viewModel.showMessage("Đã sao chép toàn bộ nội dung SRT vào khay nhớ tạm.")
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 760.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ObsidianBg,
                        titleContentColor = TextPrimary
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = AmberContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Subtitles,
                                    contentDescription = null,
                                    tint = AmberPrimary,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "OCR phụ đề cứng tiếng Trung → SRT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                        }
                    },
                    actions = {
                        if (uiState.videoUri != null && uiState.activeTab == AppTab.STUDIO) {
                            FilledTonalButton(
                                onClick = openGalleryPicker,
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .heightIn(min = 48.dp)
                                    .testTag("change_video_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VideoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.change_video))
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar(
                        containerColor = StudioSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NavigationBarItem(
                            selected = uiState.activeTab == AppTab.STUDIO,
                            onClick = { viewModel.selectTab(AppTab.STUDIO) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.STUDIO) Icons.Filled.Subtitles else Icons.Outlined.Subtitles,
                                    contentDescription = stringResource(R.string.studio_tab_title)
                                )
                            },
                            label = { Text(stringResource(R.string.studio_tab_title), maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AmberPrimary,
                                selectedTextColor = AmberLight,
                                indicatorColor = AmberContainer,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            ),
                            modifier = Modifier.testTag("nav_studio_tab")
                        )
                        NavigationBarItem(
                            selected = uiState.activeTab == AppTab.EDITOR,
                            onClick = { viewModel.selectTab(AppTab.EDITOR) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.EDITOR) Icons.Filled.Movie else Icons.Outlined.Movie,
                                    contentDescription = stringResource(R.string.editor_tab_title)
                                )
                            },
                            label = { Text(stringResource(R.string.editor_tab_title), maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AmberPrimary,
                                selectedTextColor = AmberLight,
                                indicatorColor = AmberContainer,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            ),
                            modifier = Modifier.testTag("nav_editor_tab")
                        )
                        NavigationBarItem(
                            selected = uiState.activeTab == AppTab.DUBBING,
                            onClick = { viewModel.selectTab(AppTab.DUBBING) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.DUBBING) Icons.Filled.RecordVoiceOver else Icons.Outlined.RecordVoiceOver,
                                    contentDescription = stringResource(R.string.dubbing_tab_title)
                                )
                            },
                            label = { Text(stringResource(R.string.dubbing_tab_title), maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = JadeSecondary,
                                selectedTextColor = JadeSecondary,
                                indicatorColor = JadeContainer,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            ),
                            modifier = Modifier.testTag("nav_dubbing_tab")
                        )
                        NavigationBarItem(
                            selected = uiState.activeTab == AppTab.HISTORY,
                            onClick = { viewModel.selectTab(AppTab.HISTORY) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (uiState.savedProjects.isNotEmpty()) {
                                            Badge(containerColor = JadeSecondary, contentColor = ObsidianBg) {
                                                Text("${uiState.savedProjects.size}")
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (uiState.activeTab == AppTab.HISTORY) Icons.Filled.History else Icons.Outlined.History,
                                        contentDescription = stringResource(R.string.history_tab_title)
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.history_tab_title), maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AmberPrimary,
                                selectedTextColor = AmberLight,
                                indicatorColor = AmberContainer,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            ),
                            modifier = Modifier.testTag("nav_history_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = StudioSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.STUDIO,
                            onClick = { viewModel.selectTab(AppTab.STUDIO) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.STUDIO) Icons.Filled.Subtitles else Icons.Outlined.Subtitles,
                                    contentDescription = stringResource(R.string.studio_tab_title)
                                )
                            },
                            label = { Text(stringResource(R.string.studio_tab_title)) },
                            modifier = Modifier.testTag("rail_studio_tab")
                        )
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.EDITOR,
                            onClick = { viewModel.selectTab(AppTab.EDITOR) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.EDITOR) Icons.Filled.Movie else Icons.Outlined.Movie,
                                    contentDescription = stringResource(R.string.editor_tab_title)
                                )
                            },
                            label = { Text(stringResource(R.string.editor_tab_title)) },
                            modifier = Modifier.testTag("rail_editor_tab")
                        )
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.DUBBING,
                            onClick = { viewModel.selectTab(AppTab.DUBBING) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.DUBBING) Icons.Filled.RecordVoiceOver else Icons.Outlined.RecordVoiceOver,
                                    contentDescription = stringResource(R.string.dubbing_tab_title)
                                )
                            },
                            label = { Text(stringResource(R.string.dubbing_tab_title)) },
                            modifier = Modifier.testTag("rail_dubbing_tab")
                        )
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.HISTORY,
                            onClick = { viewModel.selectTab(AppTab.HISTORY) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.HISTORY) Icons.Filled.History else Icons.Outlined.History,
                                    contentDescription = stringResource(R.string.history_tab_title)
                                )
                            },
                            label = { Text(stringResource(R.string.history_tab_title)) },
                            modifier = Modifier.testTag("rail_history_tab")
                        )
                    }
                }

                when (uiState.activeTab) {
                    AppTab.HISTORY -> {
                        ProjectsHistoryScreen(
                            projects = uiState.savedProjects,
                            onOpenProject = { viewModel.openSavedProject(it) },
                            onDeleteProject = { viewModel.deleteSavedProject(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    AppTab.EDITOR -> {
                        VideoEditorScreen(
                            uiState = editorUiState,
                            playheadMsFlow = editorViewModel.playheadMs,
                            videoPlayer = editorViewModel.videoPlayer,
                            studioHasVideo = uiState.videoUri != null,
                            studioCueCount = uiState.cues.size,
                            onImportFromStudio = {
                                editorViewModel.syncFromStudio(
                                    videoUri = uiState.videoUri,
                                    videoTitle = uiState.videoTitle,
                                    durationMs = uiState.durationMs,
                                    aspectRatio = uiState.videoAspectRatio,
                                    studioCues = uiState.cues,
                                    studioRoi = uiState.roi
                                )
                            },
                            onPickVideo = {
                                editorPickVideoLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            onPickSrtFile = {
                                editorPickSrtLauncher.launch(
                                    arrayOf("application/x-subrip", "text/plain", "*/*")
                                )
                            },
                            onImportTtfFont = {
                                editorImportFontLauncher.launch(
                                    arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")
                                )
                            },
                            onTogglePlayPause = editorViewModel::togglePlayPause,
                            onSeekTo = editorViewModel::seekTo,
                            onStepTimeline = editorViewModel::stepTimeline,
                            onTimelineZoomChange = editorViewModel::setTimelineZoomScale,
                            onSelectAndSeekCue = editorViewModel::selectAndSeekToCue,
                            onUpdateCueTiming = editorViewModel::updateCueTiming,
                            onShiftCueTiming = editorViewModel::shiftCueTiming,
                            onSelectToolTab = editorViewModel::selectToolTab,
                            onUpdateCueText = editorViewModel::updateCueText,
                            onUpdatePosition = editorViewModel::updateSubtitlePosition,
                            onUpdateScale = editorViewModel::updateSubtitleScale,
                            onUpdateAlign = editorViewModel::updateSubtitleAlign,
                            onSetBlurEnabled = editorViewModel::setBlurEnabled,
                            onUpdateBlurRegion = editorViewModel::updateBlurRegion,
                            onSetBlurIntensity = editorViewModel::setBlurIntensity,
                            onResetBlurRegion = {
                                editorViewModel.resetBlurRegionToStudio(uiState.roi)
                            },
                            onAddCustomText = { text, startMs, endMs, pos, templateId, colorArgb ->
                                editorViewModel.addCustomText(
                                    text = text,
                                    startMs = startMs,
                                    endMs = endMs,
                                    position = pos,
                                    templateId = templateId,
                                    customColorArgb = colorArgb
                                )
                            },
                            onUpdateCustomText = { item ->
                                editorViewModel.updateCustomText(
                                    id = item.id,
                                    text = item.text,
                                    startMs = item.startMs,
                                    endMs = item.endMs,
                                    position = item.position,
                                    templateId = item.templateId,
                                    customColorArgb = item.customColorArgb
                                )
                            },
                            onUpdateCustomTextPosition = { id, pos ->
                                editorViewModel.updateCustomText(id = id, position = pos)
                            },
                            onSelectCustomText = editorViewModel::selectCustomText,
                            onDeleteCustomText = editorViewModel::deleteCustomText,
                            onVideoSpeedChange = editorViewModel::setVideoSpeed,
                            onToggleMirror = editorViewModel::toggleMirror,
                            onToggleAutoFitVoice = editorViewModel::setAutoFitVoiceToSlot,
                            onSelectFont = editorViewModel::selectFont,
                            onDeleteCustomFont = editorViewModel::deleteCustomFont,
                            onSelectTemplate = editorViewModel::selectTemplate,
                            onSelectCustomTextColor = editorViewModel::setCustomTextColor,
                            onScopeChange = editorViewModel::setVoiceApplyScope,
                            onAssignVoice = editorViewModel::assignVoice,
                            onApplyVoiceToAll = editorViewModel::applySelectedCueVoiceToAll,
                            onAssignSpeed = editorViewModel::assignSpeed,
                            onApplySpeedToAll = editorViewModel::applySelectedCueSpeedToAll,
                            onConcurrencyChange = editorViewModel::setConcurrencyThreads,
                            onRefreshVoices = editorViewModel::refreshVoices,
                            onSynthesizeSelectedCue = editorViewModel::synthesizeSelectedCue,
                            onRetryFailedCues = editorViewModel::retryFailedCues,
                            onRetrySingleCue = editorViewModel::retrySingleCue,
                            onSynthesizeAllCues = editorViewModel::synthesizeAllCues,
                            onCancelSynthesis = editorViewModel::cancelSynthesis,
                            onPlayCueAudio = editorViewModel::playCueAudio,
                            onOriginalVolumeChange = editorViewModel::setOriginalAudioVolume,
                            onDubbingVolumeChange = editorViewModel::setDubbingAudioVolume,
                            onToggleVoiceSync = editorViewModel::setVoiceoverSyncEnabled,
                            onExportToMediaStore = {
                                editorViewModel.exportEditedVideoToMediaStore {
                                    editorExportVideoLauncher.launch(editorViewModel.suggestedExportVideoName())
                                }
                            },
                            onExportToSaf = {
                                editorExportVideoLauncher.launch(editorViewModel.suggestedExportVideoName())
                            },
                            onShareExportedVideo = {
                                editorViewModel.prepareShareExportedVideo { shareUri ->
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, shareUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Chia sẻ video MP4"))
                                }
                            },
                            onCancelExport = editorViewModel::cancelExport,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    AppTab.DUBBING -> {
                        DubbingScreen(
                            uiState = dubbingUiState,
                            studioCueCount = uiState.cues.size,
                            onSelectSourceMode = dubbingViewModel::setSourceMode,
                            onImportStudioScript = {
                                dubbingViewModel.importScript(viewModel.buildDubbingScript())
                            },
                            onLoadSrtFromStudio = {
                                dubbingViewModel.loadSrtFromStudio(uiState.cues)
                            },
                            onPickSrtFile = {
                                pickSrtFileLauncher.launch(
                                    arrayOf("application/x-subrip", "text/plain", "*/*")
                                )
                            },
                            onTextChange = dubbingViewModel::updateText,
                            onSpeechSpeedChange = dubbingViewModel::setSpeechSpeed,
                            onConcurrencyChange = dubbingViewModel::setConcurrencyThreads,
                            onSelectVoice = dubbingViewModel::selectVoice,
                            onRefreshVoices = dubbingViewModel::refreshVoices,
                            onGenerateClick = dubbingViewModel::generateDubbing,
                            onRetryFailedSrtClick = dubbingViewModel::retryFailedSrtCues,
                            onRetrySingleCueClick = dubbingViewModel::retrySingleSrtCue,
                            onPlayCueAtPosition = dubbingViewModel::playCueAtPosition,
                            onCancelClick = dubbingViewModel::cancelGeneration,
                            onTogglePlayPause = dubbingViewModel::togglePlayPause,
                            onSeekAudio = dubbingViewModel::seekAudio,
                            onReplayAudio = dubbingViewModel::replayAudio,
                            onSaveAudioClick = {
                                dubbingViewModel.saveAudioToMediaStore {
                                    exportDubbingAudioLauncher.launch(dubbingViewModel.suggestedAudioFileName())
                                }
                            },
                            onSaveAudioAsClick = {
                                exportDubbingAudioLauncher.launch(dubbingViewModel.suggestedAudioFileName())
                            },
                            onShareAudioClick = {
                                dubbingViewModel.prepareShareAudio { shareUri ->
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/mpeg"
                                        putExtra(Intent.EXTRA_STREAM, shareUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Chia sẻ tệp âm thanh .MP3"))
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    AppTab.STUDIO -> {
                        val openCapCutEditor: () -> Unit = {
                            editorViewModel.syncFromStudio(
                                videoUri = uiState.videoUri,
                                videoTitle = uiState.videoTitle,
                                durationMs = uiState.durationMs,
                                aspectRatio = uiState.videoAspectRatio,
                                studioCues = uiState.cues,
                                studioRoi = uiState.roi
                            )
                            viewModel.selectTab(AppTab.EDITOR)
                        }
                        if (uiState.videoUri == null) {
                            EmptyStudioHero(
                                onPickFromGallery = openGalleryPicker,
                                onPickFromFiles = openFilePicker,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (isWideScreen) {
                            WideStudioWorkspace(
                                uiState = uiState,
                                activeCue = activeCue,
                                viewModel = viewModel,
                                onEditCue = { editingCue = it },
                                onOpenTranslate = { showTranslateSheet = true },
                                onOpenCapCutEditor = openCapCutEditor,
                                onExportSrt = triggerSrtExport,
                                onShareSrt = triggerSrtShare,
                                onCopySrt = triggerSrtCopy,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CompactStudioWorkspace(
                                uiState = uiState,
                                activeCue = activeCue,
                                viewModel = viewModel,
                                onEditCue = { editingCue = it },
                                onOpenTranslate = { showTranslateSheet = true },
                                onOpenCapCutEditor = openCapCutEditor,
                                onExportSrt = triggerSrtExport,
                                onShareSrt = triggerSrtShare,
                                onCopySrt = triggerSrtCopy,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }

    editingCue?.let { cue ->
        CueEditDialog(
            cue = cue,
            onDismiss = { editingCue = null },
            onSave = { newText, newTranslatedText, newStart, newEnd ->
                viewModel.updateCue(cue.id, newText, newTranslatedText, newStart, newEnd)
                editingCue = null
            }
        )
    }

    if (showTranslateSheet && uiState.cues.isNotEmpty()) {
        val promptText = remember(
            uiState.cues,
            uiState.selectedGenre,
            uiState.customTranslateNote,
            uiState.optimizeTranslateForTts
        ) {
            viewModel.buildMasterPrompt()
        }
        TranslateMasterPromptSheet(
            cueCount = uiState.cues.size,
            selectedGenre = uiState.selectedGenre,
            customNote = uiState.customTranslateNote,
            optimizeForTts = uiState.optimizeTranslateForTts,
            generatedPrompt = promptText,
            onSelectGenre = viewModel::selectGenre,
            onCustomNoteChange = viewModel::updateCustomTranslateNote,
            onToggleOptimizeForTts = viewModel::toggleOptimizeTranslateForTts,
            onLaunchInAppChatGpt = { finalPrompt ->
                showTranslateSheet = false
                activeWebViewPrompt = finalPrompt
            },
            onApplyTranslation = viewModel::applyTranslationResult,
            onNotify = viewModel::showMessage,
            onDismiss = { showTranslateSheet = false }
        )
    }

    activeWebViewPrompt?.let { promptToRun ->
        ChatGptWebAutomationDialog(
            prompt = promptToRun,
            onTranslationReceived = { response ->
                viewModel.applyTranslationResult(response)
            },
            onDismiss = { activeWebViewPrompt = null }
        )
    }
}

@Composable
private fun EmptyStudioHero(
    onPickFromGallery: () -> Unit,
    onPickFromFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_studio),
                    contentDescription = stringResource(R.string.cd_hero_banner),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xD90D0F14)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AmberContainer
                    ) {
                        Text(
                            text = "ML Kit Chinese OCR • Offline & Chính xác",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberLight,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.hero_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                }
            }

            Text(
                text = stringResource(R.string.hero_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary
            )

            // 3 concise workflow steps
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = StudioSurface,
                border = BorderStroke(1.dp, StudioOutline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    WorkflowStepRow(
                        number = "1",
                        title = "Chọn video phụ đề cứng",
                        subtitle = "Hỗ trợ MP4, MKV, MOV từ thư viện hoặc tệp nội bộ"
                    )
                    WorkflowStepRow(
                        number = "2",
                        title = "Căn chỉnh vùng phụ đề trên video",
                        subtitle = "Kéo khung cam vừa khít hàng chữ Trung & quét thử 1 khung"
                    )
                    WorkflowStepRow(
                        number = "3",
                        title = "Gộp dòng thông minh & xuất .SRT",
                        subtitle = "Khử nhiễu ký tự lặp, đồng bộ timecode và xuất tệp SRT"
                    )
                }
            }

            Button(
                onClick = onPickFromGallery,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberPrimary,
                    contentColor = TextPrimary
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("pick_video_gallery_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.pick_video_gallery),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            OutlinedButton(
                onClick = onPickFromFiles,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, StudioOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("pick_video_files_button")
            ) {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = TextSecondary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.pick_video_files),
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun WorkflowStepRow(
    number: String,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = JadeContainer,
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.labelLarge,
                    color = JadeSecondary
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun CompactStudioWorkspace(
    uiState: HanSubUiState,
    activeCue: SubtitleCue?,
    viewModel: HanSubViewModel,
    onEditCue: (SubtitleCue) -> Unit,
    onOpenTranslate: () -> Unit,
    onOpenCapCutEditor: () -> Unit,
    onExportSrt: () -> Unit,
    onShareSrt: () -> Unit,
    onCopySrt: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "preview_panel") {
                VideoRoiPreviewPanel(
                    player = viewModel.player,
                    videoTitle = uiState.videoTitle,
                    videoAspectRatio = uiState.videoAspectRatio,
                    durationMs = uiState.durationMs,
                    currentPositionMs = uiState.currentPositionMs,
                    isPlaying = uiState.isPlaying,
                    playbackError = uiState.playbackError,
                    roi = uiState.roi,
                    showAlignmentGrid = uiState.showAlignmentGrid,
                    activeCue = activeCue,
                    isTestingFrame = uiState.isTestingFrame,
                    frameTestResult = uiState.frameTestResult,
                    frameTestError = uiState.frameTestError,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onStepBy = viewModel::stepBy,
                    onRoiChange = viewModel::updateRoi,
                    onToggleGrid = viewModel::toggleAlignmentGrid,
                    onTestFrameOcr = viewModel::testCurrentFrame
                )
            }

            item(key = "scan_controls") {
                OcrScanControlCard(
                    config = uiState.scanConfig,
                    progress = uiState.scanProgress,
                    cueCount = uiState.cues.size,
                    onConfigChange = viewModel::updateScanConfig,
                    onStartScan = viewModel::startFullScan,
                    onStopScan = viewModel::stopScan
                )
            }

            if (uiState.cues.isEmpty()) {
                item(key = "empty_cues") {
                    EmptyCuesNotice()
                }
            } else {
                item(key = "cues_header") {
                    CuesSectionHeader(
                        cueCount = uiState.cues.size,
                        hasVietnamese = uiState.hasVietnameseTranslation,
                        optimizeTranslateForTts = uiState.optimizeTranslateForTts,
                        onToggleOptimizeForTts = viewModel::toggleOptimizeTranslateForTts,
                        onOpenTranslate = onOpenTranslate,
                        onOpenCapCutEditor = onOpenCapCutEditor
                    )
                }

                itemsIndexed(uiState.cues, key = { _, cue -> cue.id }) { index, cue ->
                    SubtitleCueCard(
                        cue = cue,
                        isActive = activeCue?.id == cue.id,
                        canMergeNext = index < uiState.cues.lastIndex,
                        onSeekToCue = { viewModel.seekTo(cue.startMs) },
                        onEditClick = { onEditCue(cue) },
                        onMergeNextClick = { viewModel.mergeCueWithNext(cue.id) },
                        onDeleteClick = { viewModel.deleteCue(cue.id) }
                    )
                }
            }
        }

        AnimatedVisibility(visible = uiState.cues.isNotEmpty()) {
            SrtExportBottomBar(
                cueCount = uiState.cues.size,
                hasVietnamese = uiState.hasVietnameseTranslation,
                exportMode = uiState.exportMode,
                onSelectExportMode = viewModel::selectExportMode,
                onExportSrt = onExportSrt,
                onShareSrt = onShareSrt,
                onCopySrt = onCopySrt
            )
        }
    }
}

@Composable
private fun WideStudioWorkspace(
    uiState: HanSubUiState,
    activeCue: SubtitleCue?,
    viewModel: HanSubViewModel,
    onEditCue: (SubtitleCue) -> Unit,
    onOpenTranslate: () -> Unit,
    onOpenCapCutEditor: () -> Unit,
    onExportSrt: () -> Unit,
    onShareSrt: () -> Unit,
    onCopySrt: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(0.54f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VideoRoiPreviewPanel(
                player = viewModel.player,
                videoTitle = uiState.videoTitle,
                videoAspectRatio = uiState.videoAspectRatio,
                durationMs = uiState.durationMs,
                currentPositionMs = uiState.currentPositionMs,
                isPlaying = uiState.isPlaying,
                playbackError = uiState.playbackError,
                roi = uiState.roi,
                showAlignmentGrid = uiState.showAlignmentGrid,
                activeCue = activeCue,
                isTestingFrame = uiState.isTestingFrame,
                frameTestResult = uiState.frameTestResult,
                frameTestError = uiState.frameTestError,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onStepBy = viewModel::stepBy,
                onRoiChange = viewModel::updateRoi,
                onToggleGrid = viewModel::toggleAlignmentGrid,
                onTestFrameOcr = viewModel::testCurrentFrame
            )

            OcrScanControlCard(
                config = uiState.scanConfig,
                progress = uiState.scanProgress,
                cueCount = uiState.cues.size,
                onConfigChange = viewModel::updateScanConfig,
                onStartScan = viewModel::startFullScan,
                onStopScan = viewModel::stopScan
            )
        }

        Column(
            modifier = Modifier
                .weight(0.46f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CuesSectionHeader(
                cueCount = uiState.cues.size,
                hasVietnamese = uiState.hasVietnameseTranslation,
                optimizeTranslateForTts = uiState.optimizeTranslateForTts,
                onToggleOptimizeForTts = viewModel::toggleOptimizeTranslateForTts,
                onOpenTranslate = onOpenTranslate,
                onOpenCapCutEditor = onOpenCapCutEditor
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (uiState.cues.isEmpty()) {
                    item { EmptyCuesNotice() }
                } else {
                    itemsIndexed(uiState.cues, key = { _, cue -> cue.id }) { index, cue ->
                        SubtitleCueCard(
                            cue = cue,
                            isActive = activeCue?.id == cue.id,
                            canMergeNext = index < uiState.cues.lastIndex,
                            onSeekToCue = { viewModel.seekTo(cue.startMs) },
                            onEditClick = { onEditCue(cue) },
                            onMergeNextClick = { viewModel.mergeCueWithNext(cue.id) },
                            onDeleteClick = { viewModel.deleteCue(cue.id) }
                        )
                    }
                }
            }

            if (uiState.cues.isNotEmpty()) {
                SrtExportBottomBar(
                    cueCount = uiState.cues.size,
                    hasVietnamese = uiState.hasVietnameseTranslation,
                    exportMode = uiState.exportMode,
                    onSelectExportMode = viewModel::selectExportMode,
                    onExportSrt = onExportSrt,
                    onShareSrt = onShareSrt,
                    onCopySrt = onCopySrt
                )
            }
        }
    }
}

@Composable
private fun OcrScanControlCard(
    config: OcrScanConfig,
    progress: ScanProgress,
    cueCount: Int,
    onConfigChange: ((OcrScanConfig) -> OcrScanConfig) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val intervalOptions = listOf(200L to "0.2s", 250L to "0.25s", 400L to "0.4s", 700L to "0.7s")
                intervalOptions.forEach { (ms, label) ->
                    FilterChip(
                        selected = config.sampleIntervalMs == ms,
                        enabled = !progress.isScanning,
                        onClick = { onConfigChange { it.copy(sampleIntervalMs = ms) } },
                        label = { Text("Bước $label") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberContainer,
                            selectedLabelColor = AmberLight
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                FilterChip(
                    selected = config.enhanceContrast,
                    enabled = !progress.isScanning,
                    onClick = { onConfigChange { it.copy(enhanceContrast = !it.enhanceContrast) } },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Cứu chữ mờ") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = JadeContainer,
                        selectedLabelColor = JadeSecondary
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )

                FilterChip(
                    selected = config.chineseOnlyFilter,
                    enabled = !progress.isScanning,
                    onClick = { onConfigChange { it.copy(chineseOnlyFilter = !it.chineseOnlyFilter) } },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Translate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Chỉ giữ tiếng Trung") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = JadeContainer,
                        selectedLabelColor = JadeSecondary
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }

            if (progress.isScanning) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (progress.totalFrames > 0) {
                                "Đang quét khung ${progress.processedFrames}/${progress.totalFrames} (${(progress.fraction * 100).roundToInt()}%)"
                            } else {
                                "Đang khởi tạo bộ giải mã video..."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberLight
                        )
                        Text(
                            text = "$cueCount dòng",
                            style = MaterialTheme.typography.labelMedium,
                            color = JadeSecondary
                        )
                    }

                    if (progress.totalFrames > 0) {
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            color = AmberPrimary,
                            trackColor = StudioSurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            color = AmberPrimary,
                            trackColor = StudioSurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }

                    Button(
                        onClick = onStopScan,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RoseContainer,
                            contentColor = RoseError
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("stop_ocr_scan_button")
                    ) {
                        Icon(imageVector = Icons.Default.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.stop_ocr_scan))
                    }
                }
            } else {
                Button(
                    onClick = onStartScan,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberPrimary,
                        contentColor = TextPrimary
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("start_ocr_scan_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Subtitles,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.start_ocr_scan),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun CuesSectionHeader(
    cueCount: Int,
    hasVietnamese: Boolean,
    optimizeTranslateForTts: Boolean,
    onToggleOptimizeForTts: (Boolean) -> Unit,
    onOpenTranslate: () -> Unit,
    onOpenCapCutEditor: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (hasVietnamese) "Phụ đề Trung - Việt" else "Danh sách phụ đề tiếng Trung",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = JadeContainer
            ) {
                Text(
                    text = "$cueCount dòng SRT",
                    style = MaterialTheme.typography.labelMedium,
                    color = JadeSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Prominent ON/OFF switch for TTS-optimized AI translation prompt
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (optimizeTranslateForTts) JadeContainer.copy(alpha = 0.45f) else StudioSurface,
            border = BorderStroke(
                width = 1.dp,
                color = if (optimizeTranslateForTts) JadeSecondary.copy(alpha = 0.65f) else StudioOutline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable { onToggleOptimizeForTts(!optimizeTranslateForTts) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Prompt tối ưu TTS (chống giãn giọng)",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (optimizeTranslateForTts) JadeSecondary else TextPrimary
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (optimizeTranslateForTts) JadeSecondary else StudioSurfaceElevated
                        ) {
                            Text(
                                text = if (optimizeTranslateForTts) "BẬT" else "TẮT",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (optimizeTranslateForTts) ObsidianBg else TextMuted,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = if (optimizeTranslateForTts) {
                            "AI tự rút gọn lời dịch vừa khung giây từng câu để đọc không bị dồn"
                        } else {
                            "Dịch tự nhiên theo ngữ cảnh, không ép giới hạn chữ cho TTS"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = optimizeTranslateForTts,
                    onCheckedChange = onToggleOptimizeForTts,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = JadeSecondary
                    ),
                    modifier = Modifier.testTag("studio_toggle_tts_optimize_prompt")
                )
            }
        }

        FilledTonalButton(
            onClick = onOpenTranslate,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = AmberContainer,
                contentColor = AmberLight
            ),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("open_translate_sheet_button")
        ) {
            Icon(
                imageVector = Icons.Default.Translate,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (hasVietnamese) {
                    "Dịch lại / Đổi phong cách Short (ChatGPT Web)"
                } else {
                    "Dịch sang Tiếng Việt bằng ChatGPT Web (Không cần đăng nhập)"
                },
                style = MaterialTheme.typography.labelLarge
            )
        }

        FilledTonalButton(
            onClick = onOpenCapCutEditor,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = JadeContainer,
                contentColor = JadeSecondary
            ),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("open_capcut_editor_from_studio_button")
        ) {
            Icon(
                imageVector = Icons.Default.MovieCreation,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Dựng Video trực tiếp (Vị trí, Font .TTF, Mẫu & Giọng từng câu)",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun EmptyCuesNotice() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.empty_cues_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = stringResource(R.string.empty_cues_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun SrtExportBottomBar(
    cueCount: Int,
    hasVietnamese: Boolean,
    exportMode: SrtExportMode,
    onSelectExportMode: (SrtExportMode) -> Unit,
    onExportSrt: () -> Unit,
    onShareSrt: () -> Unit,
    onCopySrt: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = StudioSurfaceElevated,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (hasVietnamese) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Xuất:",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    SrtExportMode.entries.forEach { mode ->
                        FilterChip(
                            selected = exportMode == mode,
                            onClick = { onSelectExportMode(mode) },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = JadeContainer,
                                selectedLabelColor = JadeSecondary
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("export_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onExportSrt,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JadeSecondary,
                        contentColor = ObsidianBg
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_srt_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${stringResource(R.string.export_srt)} ${exportMode.label} ($cueCount)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }

                IconButton(
                    onClick = onShareSrt,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("share_srt_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = stringResource(R.string.share_srt),
                        tint = TextPrimary
                    )
                }

                IconButton(
                    onClick = onCopySrt,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_srt_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = stringResource(R.string.copy_srt),
                        tint = TextPrimary
                    )
                }
            }
        }
    }
}
