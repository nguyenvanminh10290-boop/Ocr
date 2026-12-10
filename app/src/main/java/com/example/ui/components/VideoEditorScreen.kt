package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.example.editor.EditorCueItem
import com.example.editor.EditorFontItem
import com.example.editor.EditorToolTab
import com.example.editor.FontLibraryManager
import com.example.editor.SubtitleAlign
import com.example.editor.SubtitlePosition
import com.example.editor.SubtitleStyleTemplate
import com.example.editor.VoiceApplyScope
import com.example.ocr.SrtFormatter
import com.example.tts.CueDubbingState
import com.example.tts.VoiceOption
import com.example.ui.VideoEditorUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseError
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioSurfaceHighlight
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun VideoEditorScreen(
    uiState: VideoEditorUiState,
    videoPlayer: Player,
    studioHasVideo: Boolean,
    studioCueCount: Int,
    onImportFromStudio: () -> Unit,
    onPickVideo: () -> Unit,
    onPickSrtFile: () -> Unit,
    onImportTtfFont: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onStepTimeline: (Long) -> Unit,
    onSelectAndSeekCue: (Int) -> Unit,
    onSelectToolTab: (EditorToolTab) -> Unit,
    onUpdateCueText: (Int, String) -> Unit,
    onUpdatePosition: (SubtitlePosition) -> Unit,
    onUpdateScale: (Float) -> Unit,
    onUpdateAlign: (SubtitleAlign) -> Unit,
    onSelectFont: (String) -> Unit,
    onDeleteCustomFont: (EditorFontItem) -> Unit,
    onSelectTemplate: (SubtitleStyleTemplate) -> Unit,
    onSelectCustomTextColor: (Int?) -> Unit,
    onScopeChange: (VoiceApplyScope) -> Unit,
    onAssignVoice: (VoiceOption) -> Unit,
    onApplyVoiceToAll: () -> Unit,
    onAssignSpeed: (Float) -> Unit,
    onApplySpeedToAll: () -> Unit,
    onConcurrencyChange: (Int) -> Unit,
    onRefreshVoices: () -> Unit,
    onSynthesizeSelectedCue: () -> Unit,
    onSynthesizeAllCues: () -> Unit,
    onCancelSynthesis: () -> Unit,
    onPlayCueAudio: (Int) -> Unit,
    onOriginalVolumeChange: (Float) -> Unit,
    onDubbingVolumeChange: (Float) -> Unit,
    onToggleVoiceSync: (Boolean) -> Unit,
    onExportVideoClick: () -> Unit,
    onCancelExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (uiState.videoUri == null) {
        EmptyVideoEditorHero(
            studioHasVideo = studioHasVideo,
            studioCueCount = studioCueCount,
            onImportFromStudio = onImportFromStudio,
            onPickVideo = onPickVideo,
            modifier = modifier
        )
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 820.dp
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EditorTopActionBar(
                        uiState = uiState,
                        studioCueCount = studioCueCount,
                        onPickVideo = onPickVideo,
                        onPickSrtFile = onPickSrtFile,
                        onImportFromStudio = onImportFromStudio,
                        onExportClick = onExportVideoClick
                    )
                    EditorStageAndTimelineSection(
                        uiState = uiState,
                        videoPlayer = videoPlayer,
                        onUpdatePosition = onUpdatePosition,
                        onTogglePlayPause = onTogglePlayPause,
                        onSeekTo = onSeekTo,
                        onStepTimeline = onStepTimeline,
                        onSelectAndSeekCue = onSelectAndSeekCue
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CapCutToolDock(
                        activeTab = uiState.activeToolTab,
                        onSelectTab = onSelectToolTab
                    )
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = StudioSurface,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        ) {
                            ActiveEditorToolContent(
                                uiState = uiState,
                                onSelectAndSeekCue = onSelectAndSeekCue,
                                onUpdateCueText = onUpdateCueText,
                                onUpdatePosition = onUpdatePosition,
                                onUpdateScale = onUpdateScale,
                                onUpdateAlign = onUpdateAlign,
                                onSelectFont = onSelectFont,
                                onImportTtfFont = onImportTtfFont,
                                onDeleteCustomFont = onDeleteCustomFont,
                                onSelectTemplate = onSelectTemplate,
                                onSelectCustomTextColor = onSelectCustomTextColor,
                                onScopeChange = onScopeChange,
                                onAssignVoice = onAssignVoice,
                                onApplyVoiceToAll = onApplyVoiceToAll,
                                onAssignSpeed = onAssignSpeed,
                                onApplySpeedToAll = onApplySpeedToAll,
                                onConcurrencyChange = onConcurrencyChange,
                                onRefreshVoices = onRefreshVoices,
                                onSynthesizeSelectedCue = onSynthesizeSelectedCue,
                                onSynthesizeAllCues = onSynthesizeAllCues,
                                onCancelSynthesis = onCancelSynthesis,
                                onPlayCueAudio = onPlayCueAudio,
                                onOriginalVolumeChange = onOriginalVolumeChange,
                                onDubbingVolumeChange = onDubbingVolumeChange,
                                onToggleVoiceSync = onToggleVoiceSync,
                                onExportVideoClick = onExportVideoClick,
                                onCancelExport = onCancelExport
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EditorTopActionBar(
                    uiState = uiState,
                    studioCueCount = studioCueCount,
                    onPickVideo = onPickVideo,
                    onPickSrtFile = onPickSrtFile,
                    onImportFromStudio = onImportFromStudio,
                    onExportClick = onExportVideoClick
                )

                EditorStageAndTimelineSection(
                    uiState = uiState,
                    videoPlayer = videoPlayer,
                    onUpdatePosition = onUpdatePosition,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekTo = onSeekTo,
                    onStepTimeline = onStepTimeline,
                    onSelectAndSeekCue = onSelectAndSeekCue
                )

                CapCutToolDock(
                    activeTab = uiState.activeToolTab,
                    onSelectTab = onSelectToolTab
                )

                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = StudioSurface,
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(14.dp)) {
                        ActiveEditorToolContent(
                            uiState = uiState,
                            onSelectAndSeekCue = onSelectAndSeekCue,
                            onUpdateCueText = onUpdateCueText,
                            onUpdatePosition = onUpdatePosition,
                            onUpdateScale = onUpdateScale,
                            onUpdateAlign = onUpdateAlign,
                            onSelectFont = onSelectFont,
                            onImportTtfFont = onImportTtfFont,
                            onDeleteCustomFont = onDeleteCustomFont,
                            onSelectTemplate = onSelectTemplate,
                            onSelectCustomTextColor = onSelectCustomTextColor,
                            onScopeChange = onScopeChange,
                            onAssignVoice = onAssignVoice,
                            onApplyVoiceToAll = onApplyVoiceToAll,
                            onAssignSpeed = onAssignSpeed,
                            onApplySpeedToAll = onApplySpeedToAll,
                            onConcurrencyChange = onConcurrencyChange,
                            onRefreshVoices = onRefreshVoices,
                            onSynthesizeSelectedCue = onSynthesizeSelectedCue,
                            onSynthesizeAllCues = onSynthesizeAllCues,
                            onCancelSynthesis = onCancelSynthesis,
                            onPlayCueAudio = onPlayCueAudio,
                            onOriginalVolumeChange = onOriginalVolumeChange,
                            onDubbingVolumeChange = onDubbingVolumeChange,
                            onToggleVoiceSync = onToggleVoiceSync,
                            onExportVideoClick = onExportVideoClick,
                            onCancelExport = onCancelExport
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun EmptyVideoEditorHero(
    studioHasVideo: Boolean,
    studioCueCount: Int,
    onImportFromStudio: () -> Unit,
    onPickVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(shape = RoundedCornerShape(14.dp), color = AmberContainer) {
                    Icon(
                        imageVector = Icons.Default.MovieCreation,
                        contentDescription = null,
                        tint = AmberPrimary,
                        modifier = Modifier
                            .padding(14.dp)
                            .size(34.dp)
                    )
                }
                Text(
                    text = "Trình dựng Video CapCut Studio",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Kéo đặt vị trí phụ đề trực tiếp trên video, chọn thư viện font & file .TTF, mẫu chữ CapCut, tốc độ & giọng đọc riêng cho từng câu rồi xuất MP4.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                if (studioHasVideo) {
                    Button(
                        onClick = onImportFromStudio,
                        colors = ButtonDefaults.buttonColors(containerColor = JadeSecondary, contentColor = ObsidianBg),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("editor_load_from_studio_button")
                    ) {
                        Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (studioCueCount > 0) {
                                "Mở video & $studioCueCount phụ đề từ Studio"
                            } else {
                                "Mở video đang xem từ Studio"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = onPickVideo,
                    border = BorderStroke(1.dp, AmberPrimary),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("editor_pick_video_button")
                ) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = AmberLight, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Chọn video từ thiết bị", color = AmberLight)
                }
            }
        }
    }
}

@Composable
private fun EditorTopActionBar(
    uiState: VideoEditorUiState,
    studioCueCount: Int,
    onPickVideo: () -> Unit,
    onPickSrtFile: () -> Unit,
    onImportFromStudio: () -> Unit,
    onExportClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onPickVideo,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("editor_change_video_button")
        ) {
            Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Đổi video")
        }

        OutlinedButton(
            onClick = onPickSrtFile,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("editor_load_srt_button")
        ) {
            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Nạp .SRT")
        }

        if (studioCueCount > 0) {
            FilledTonalButton(
                onClick = onImportFromStudio,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = AmberContainer,
                    contentColor = AmberLight
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Đồng bộ Studio ($studioCueCount)")
            }
        }

        Button(
            onClick = onExportClick,
            enabled = !uiState.isExporting,
            colors = ButtonDefaults.buttonColors(containerColor = JadeSecondary, contentColor = ObsidianBg),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("editor_top_export_button")
        ) {
            Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Xuất MP4", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun EditorStageAndTimelineSection(
    uiState: VideoEditorUiState,
    videoPlayer: Player,
    onUpdatePosition: (SubtitlePosition) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onStepTimeline: (Long) -> Unit,
    onSelectAndSeekCue: (Int) -> Unit
) {
    val context = LocalContext.current
    val previewCue = uiState.activeTimelineCue ?: uiState.selectedCue
    val fontFamily = remember(uiState.selectedFont.id, uiState.selectedFont.customFilePath) {
        FontLibraryManager.resolveComposeFontFamily(context, uiState.selectedFont)
    }

    // 1. CapCut Video Canvas with Live Draggable Styled Subtitle
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.Black,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 210.dp, max = 330.dp)
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val safeAspect = uiState.videoAspectRatio.coerceIn(0.45f, 2.2f)
                val boxMod = if (maxWidth / maxHeight > safeAspect) {
                    Modifier.height(maxHeight).aspectRatio(safeAspect)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(safeAspect)
                }

                Box(
                    modifier = boxMod
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black)
                ) {
                    if (uiState.playbackError == null) {
                        ContentFrame(
                            player = videoPlayer,
                            modifier = Modifier.fillMaxSize(),
                            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(uiState.playbackError, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    DraggableCapCutSubtitleLayer(
                        subtitleText = previewCue?.subtitleText.orEmpty(),
                        position = uiState.subtitlePosition,
                        template = uiState.selectedTemplate,
                        textColorOverrideArgb = uiState.customTextColorArgb,
                        fontFamily = fontFamily,
                        onPositionChange = onUpdatePosition,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("editor_subtitle_stage_overlay")
                    )
                }
            }

            // 2. CapCut Transport Bar
            val safeDuration = uiState.durationMs.coerceAtLeast(1L)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioSurface)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Slider(
                    value = (uiState.currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { fraction -> onSeekTo((fraction * safeDuration).toLong()) },
                    enabled = uiState.durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = AmberPrimary,
                        activeTrackColor = AmberPrimary,
                        inactiveTrackColor = StudioOutline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_timeline_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${SrtFormatter.formatCompactTime(uiState.currentPositionMs)} / ${SrtFormatter.formatCompactTime(uiState.durationMs)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = TextSecondary
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { onStepTimeline(-500L) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Replay5, contentDescription = "Lùi 0.5s", tint = TextPrimary)
                        }

                        FilledTonalIconButton(
                            onClick = onTogglePlayPause,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = AmberPrimary,
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("editor_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Phát hoặc tạm dừng"
                            )
                        }

                        IconButton(
                            onClick = { onStepTimeline(500L) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Forward5, contentDescription = "Tua 0.5s", tint = TextPrimary)
                        }
                    }

                    Text(
                        text = "${uiState.synthesizedCueCount}/${uiState.cues.size} giọng",
                        style = MaterialTheme.typography.labelSmall,
                        color = JadeSecondary
                    )
                }
            }
        }
    }

    // 3. CapCut Multi-Track Timeline (Video / Subtitle / Voiceover)
    CapCutMultiTrackTimeline(
        cues = uiState.cues,
        selectedCueIndex = uiState.selectedCueIndex,
        currentPositionMs = uiState.currentPositionMs,
        durationMs = uiState.durationMs,
        onSelectCue = onSelectAndSeekCue
    )
}

@Composable
private fun DraggableCapCutSubtitleLayer(
    subtitleText: String,
    position: SubtitlePosition,
    template: SubtitleStyleTemplate,
    textColorOverrideArgb: Int?,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onPositionChange: (SubtitlePosition) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentPos by rememberUpdatedState(position)
    val currentOnChange by rememberUpdatedState(onPositionChange)
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var textBoxSize by remember { mutableStateOf(IntSize.Zero) }
    var isDragging by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .onSizeChanged { containerSize = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val w = containerSize.width.toFloat().coerceAtLeast(1f)
                        val h = containerSize.height.toFloat().coerceAtLeast(1f)
                        var nextX = (currentPos.xFraction + dragAmount.x / w).coerceIn(0.08f, 0.92f)
                        val nextY = (currentPos.yFraction + dragAmount.y / h).coerceIn(0.08f, 0.92f)
                        // Subtle CapCut-style magnetic snap to horizontal center
                        if (abs(nextX - 0.5f) < 0.025f) nextX = 0.5f
                        currentOnChange(currentPos.copy(xFraction = nextX, yFraction = nextY))
                    }
                )
            }
    ) {
        // Alignment guidelines when dragging like CapCut
        if (isDragging) {
            val isCenteredX = abs(position.xFraction - 0.5f) < 0.02f
            val isCenteredY = abs(position.yFraction - 0.5f) < 0.03f
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                drawLine(
                    color = if (isCenteredX) JadeSecondary else Color(0x66FFFFFF),
                    start = Offset(size.width / 2f, 0f),
                    end = Offset(size.width / 2f, size.height),
                    strokeWidth = if (isCenteredX) 2.5f else 1.2f,
                    pathEffect = if (isCenteredX) null else dash
                )
                drawLine(
                    color = if (isCenteredY) JadeSecondary else Color(0x44FFFFFF),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = if (isCenteredY) 2.5f else 1.2f,
                    pathEffect = if (isCenteredY) null else dash
                )
            }
        }

        if (subtitleText.isNotBlank() && containerSize.width > 0 && containerSize.height > 0) {
            val scaledSp = (16f * position.scaleFactor).coerceIn(10f, 34f)
            val anchorX = (position.xFraction * containerSize.width).roundToInt()
            val anchorY = (position.yFraction * containerSize.height).roundToInt()
            val maxOffsetX = (containerSize.width - textBoxSize.width).coerceAtLeast(0)
            val maxOffsetY = (containerSize.height - textBoxSize.height).coerceAtLeast(0)
            val offsetX = (anchorX - textBoxSize.width / 2).coerceIn(0, maxOffsetX)
            val offsetY = (anchorY - textBoxSize.height / 2).coerceIn(0, maxOffsetY)

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX, offsetY) }
                    .onSizeChanged { textBoxSize = it }
                    .border(
                        width = if (isDragging) 1.5.dp else 1.dp,
                        color = if (isDragging) AmberPrimary else Color.White.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(6.dp)
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                StyledSubtitlePreviewText(
                    text = subtitleText,
                    template = template,
                    textColorOverrideArgb = textColorOverrideArgb,
                    fontFamily = fontFamily,
                    fontSizeSp = scaledSp
                )
            }
        }
    }
}

@Composable
private fun CapCutMultiTrackTimeline(
    cues: List<EditorCueItem>,
    selectedCueIndex: Int,
    currentPositionMs: Long,
    durationMs: Long,
    onSelectCue: (Int) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Timeline Đa Track (Phụ đề & Lồng tiếng)",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Chạm câu để chỉnh sửa",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            // Video Track strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TrackBadge(label = "V", color = StudioSurfaceHighlight)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioSurfaceElevated)
                        .border(1.dp, StudioOutline, RoundedCornerShape(6.dp))
                ) {
                    val progress = if (durationMs > 0L) {
                        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .background(AmberPrimary.copy(alpha = 0.28f))
                    )
                    Text(
                        text = "Track Video • ${SrtFormatter.formatCompactTime(durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = 8.dp)
                    )
                }
            }

            if (cues.isEmpty()) {
                Text(
                    text = "Chưa có block phụ đề trên timeline. Bấm 'Nạp .SRT' hoặc 'Đồng bộ Studio'.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_timeline_cues_row")
                ) {
                    itemsIndexed(cues, key = { idx, item -> "${idx}_${item.id}" }) { idx, cue ->
                        val isSelected = idx == selectedCueIndex
                        val isActiveAtPlayhead = currentPositionMs in cue.startMs..cue.endMs
                        val speedLabel = String.format(Locale.US, "%.2f", cue.speechSpeed)
                            .trimEnd('0')
                            .trimEnd('.')

                        val voiceStatusColor = when (cue.dubbingState) {
                            is CueDubbingState.Succeeded -> JadeSecondary
                            CueDubbingState.Processing, CueDubbingState.Queued -> AmberLight
                            is CueDubbingState.Failed -> RoseError
                            CueDubbingState.Idle -> TextMuted
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                isSelected -> AmberContainer
                                isActiveAtPlayhead -> JadeContainer
                                else -> StudioSurfaceElevated
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = when {
                                    isSelected -> AmberPrimary
                                    isActiveAtPlayhead -> JadeSecondary
                                    else -> StudioOutline
                                }
                            ),
                            modifier = Modifier
                                .width(136.dp)
                                .clickable { onSelectCue(idx) }
                                .testTag("editor_timeline_cue_${cue.index}")
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // Subtitle track block
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "T #${cue.index}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = if (isSelected) AmberLight else JadeSecondary
                                    )
                                    Text(
                                        text = SrtFormatter.formatCompactTime(cue.startMs),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = TextMuted
                                    )
                                }
                                Text(
                                    text = cue.subtitleText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                // Voiceover mini track pill inside timeline block
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = ObsidianBg.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "♪ ${cue.effectiveVoiceLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = voiceStatusColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "${speedLabel}x",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = AmberLight
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackBadge(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color,
        modifier = Modifier.size(22.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun CapCutToolDock(
    activeTab: EditorToolTab,
    onSelectTab: (EditorToolTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        EditorToolTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val icon = when (tab) {
                EditorToolTab.SUBTITLE_POSITION -> Icons.Default.OpenWith
                EditorToolTab.FONT_LIBRARY -> Icons.Default.FontDownload
                EditorToolTab.STYLE_TEMPLATES -> Icons.Default.AutoAwesome
                EditorToolTab.VOICE_SPEED -> Icons.Default.RecordVoiceOver
                EditorToolTab.AUDIO_EXPORT -> Icons.Default.GraphicEq
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) AmberContainer else StudioSurface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) AmberPrimary else StudioOutline
                ),
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .clickable { onSelectTab(tab) }
                    .testTag("editor_tool_tab_${tab.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = if (selected) AmberPrimary else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) AmberLight else TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveEditorToolContent(
    uiState: VideoEditorUiState,
    onSelectAndSeekCue: (Int) -> Unit,
    onUpdateCueText: (Int, String) -> Unit,
    onUpdatePosition: (SubtitlePosition) -> Unit,
    onUpdateScale: (Float) -> Unit,
    onUpdateAlign: (SubtitleAlign) -> Unit,
    onSelectFont: (String) -> Unit,
    onImportTtfFont: () -> Unit,
    onDeleteCustomFont: (EditorFontItem) -> Unit,
    onSelectTemplate: (SubtitleStyleTemplate) -> Unit,
    onSelectCustomTextColor: (Int?) -> Unit,
    onScopeChange: (VoiceApplyScope) -> Unit,
    onAssignVoice: (VoiceOption) -> Unit,
    onApplyVoiceToAll: () -> Unit,
    onAssignSpeed: (Float) -> Unit,
    onApplySpeedToAll: () -> Unit,
    onConcurrencyChange: (Int) -> Unit,
    onRefreshVoices: () -> Unit,
    onSynthesizeSelectedCue: () -> Unit,
    onSynthesizeAllCues: () -> Unit,
    onCancelSynthesis: () -> Unit,
    onPlayCueAudio: (Int) -> Unit,
    onOriginalVolumeChange: (Float) -> Unit,
    onDubbingVolumeChange: (Float) -> Unit,
    onToggleVoiceSync: (Boolean) -> Unit,
    onExportVideoClick: () -> Unit,
    onCancelExport: () -> Unit
) {
    when (uiState.activeToolTab) {
        EditorToolTab.SUBTITLE_POSITION -> {
            SubtitlePositionPanel(
                uiState = uiState,
                onSelectCue = onSelectAndSeekCue,
                onUpdateCueText = onUpdateCueText,
                onUpdatePosition = onUpdatePosition,
                onUpdateScale = onUpdateScale,
                onUpdateAlign = onUpdateAlign
            )
        }

        EditorToolTab.FONT_LIBRARY -> {
            FontLibraryPanel(
                fonts = uiState.fonts,
                selectedFontId = uiState.selectedFontId,
                onSelectFont = onSelectFont,
                onImportTtfClick = onImportTtfFont,
                onDeleteCustomFont = onDeleteCustomFont
            )
        }

        EditorToolTab.STYLE_TEMPLATES -> {
            StyleTemplatesPanel(
                selectedTemplate = uiState.selectedTemplate,
                customTextColorArgb = uiState.customTextColorArgb,
                selectedFont = uiState.selectedFont,
                onSelectTemplate = onSelectTemplate,
                onSelectCustomTextColor = onSelectCustomTextColor
            )
        }

        EditorToolTab.VOICE_SPEED -> {
            VoiceAndSpeedPanel(
                uiState = uiState,
                onSelectCue = onSelectAndSeekCue,
                onScopeChange = onScopeChange,
                onAssignVoice = onAssignVoice,
                onApplyVoiceToAll = onApplyVoiceToAll,
                onAssignSpeed = onAssignSpeed,
                onApplySpeedToAll = onApplySpeedToAll,
                onConcurrencyChange = onConcurrencyChange,
                onRefreshVoices = onRefreshVoices,
                onSynthesizeSelectedCue = onSynthesizeSelectedCue,
                onSynthesizeAllCues = onSynthesizeAllCues,
                onCancelSynthesis = onCancelSynthesis,
                onPlayCueAudio = onPlayCueAudio
            )
        }

        EditorToolTab.AUDIO_EXPORT -> {
            AudioAndExportPanel(
                uiState = uiState,
                onOriginalVolumeChange = onOriginalVolumeChange,
                onDubbingVolumeChange = onDubbingVolumeChange,
                onToggleVoiceSync = onToggleVoiceSync,
                onExportVideoClick = onExportVideoClick,
                onCancelExport = onCancelExport
            )
        }
    }
}
