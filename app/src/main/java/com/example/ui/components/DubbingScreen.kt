package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.tts.AudioPlaybackUiState
import com.example.tts.CueDubbingState
import com.example.tts.DubbingCueItem
import com.example.tts.DubbingJobState
import com.example.tts.DubbingSourceMode
import com.example.tts.VoiceOption
import com.example.tts.VoicesLoadState
import com.example.ui.DubbingUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.IndigoTertiary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.RoseError
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioSurfaceHighlight
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun DubbingScreen(
    uiState: DubbingUiState,
    studioCueCount: Int,
    onSelectSourceMode: (DubbingSourceMode) -> Unit,
    onImportStudioScript: () -> Unit,
    onLoadSrtFromStudio: () -> Unit,
    onPickSrtFile: () -> Unit,
    onTextChange: (String) -> Unit,
    onSpeechSpeedChange: (Float) -> Unit,
    onConcurrencyChange: (Int) -> Unit,
    onSelectVoice: (String) -> Unit,
    onRefreshVoices: () -> Unit,
    onGenerateClick: () -> Unit,
    onRetryFailedSrtClick: () -> Unit,
    onRetrySingleCueClick: (Int) -> Unit,
    onPlayCueAtPosition: (Int) -> Unit,
    onCancelClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekAudio: (Long) -> Unit,
    onReplayAudio: () -> Unit,
    onSaveAudioClick: () -> Unit,
    onSaveAudioAsClick: () -> Unit,
    onShareAudioClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasStudioScript = studioCueCount > 0

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DubbingHeaderCard(
                language = uiState.language,
                sourceMode = uiState.sourceMode,
                enabled = !uiState.isBusy,
                onSelectSourceMode = onSelectSourceMode
            )

            when (uiState.sourceMode) {
                DubbingSourceMode.MANUAL_TEXT -> {
                    DubbingTextInputCard(
                        text = uiState.text,
                        maxCharacters = uiState.maxCharacters,
                        validationError = uiState.textValidationError,
                        enabled = !uiState.isBusy,
                        hasStudioScript = hasStudioScript,
                        onImportStudioScript = onImportStudioScript,
                        onTextChange = onTextChange
                    )
                }

                DubbingSourceMode.SUBTITLE_SRT -> {
                    DubbingSrtInputCard(
                        srtSourceLabel = uiState.srtSourceLabel,
                        srtCues = uiState.srtCues,
                        studioCueCount = studioCueCount,
                        enabled = !uiState.isBusy,
                        onPickSrtFile = onPickSrtFile,
                        onLoadSrtFromStudio = onLoadSrtFromStudio,
                        onPlayCueAtPosition = onPlayCueAtPosition,
                        onRetrySingleCue = onRetrySingleCueClick
                    )
                }
            }

            DubbingSettingsCard(
                speechSpeed = uiState.speechSpeed,
                concurrencyThreads = uiState.concurrencyThreads,
                concurrencyEditable = !uiState.isBusy,
                onSpeechSpeedChange = onSpeechSpeedChange,
                onConcurrencyChange = onConcurrencyChange
            )

            DubbingVoiceSelectorCard(
                voicesState = uiState.voicesState,
                selectedVoiceId = uiState.selectedVoiceId,
                enabled = !uiState.isBusy,
                onSelectVoice = onSelectVoice,
                onRefreshVoices = onRefreshVoices
            )

            DubbingGenerationControlsCard(
                uiState = uiState,
                onGenerateClick = onGenerateClick,
                onRetryFailedSrtClick = onRetryFailedSrtClick,
                onCancelClick = onCancelClick
            )

            AnimatedVisibility(visible = uiState.activeDownloadableUrls.isNotEmpty()) {
                DubbingAudioPlayerCard(
                    voiceName = uiState.selectedVoice?.name ?: uiState.selectedVoiceId.orEmpty(),
                    isBatchPlaylist = uiState.sourceMode == DubbingSourceMode.SUBTITLE_SRT &&
                        uiState.activeDownloadableUrls.size > 1,
                    playbackState = uiState.playbackState,
                    isSavingAudio = uiState.isSavingAudio,
                    lastSavedSummary = uiState.lastSavedSummary,
                    lastSaveError = uiState.lastSaveError,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekAudio = onSeekAudio,
                    onReplayAudio = onReplayAudio,
                    onSaveAudioClick = onSaveAudioClick,
                    onSaveAudioAsClick = onSaveAudioAsClick,
                    onShareAudioClick = onShareAudioClick
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DubbingHeaderCard(
    language: String,
    sourceMode: DubbingSourceMode,
    enabled: Boolean,
    onSelectSourceMode: (DubbingSourceMode) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = JadeContainer
                ) {
                    Icon(
                        imageVector = Icons.Default.RecordVoiceOver,
                        contentDescription = null,
                        tint = JadeSecondary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Lồng tiếng AI (TTS Backend)",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Mặc định ngôn ngữ: Tiếng Việt ($language)",
                        style = MaterialTheme.typography.labelMedium,
                        color = JadeSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DubbingSourceMode.entries.forEach { mode ->
                    val selected = mode == sourceMode
                    FilterChip(
                        selected = selected,
                        enabled = enabled,
                        onClick = { onSelectSourceMode(mode) },
                        label = {
                            Text(
                                text = mode.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberContainer,
                            selectedLabelColor = AmberLight
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("dubbing_mode_${mode.name.lowercase()}")
                    )
                }
            }

            Text(
                text = "Hỗ trợ đọc đoạn văn hoặc đọc hàng loạt theo tệp phụ đề .SRT đã dịch. Audio được tạo và phát độc lập (chưa tự ghép vào track video).",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun DubbingTextInputCard(
    text: String,
    maxCharacters: Int,
    validationError: String?,
    enabled: Boolean,
    hasStudioScript: Boolean,
    onImportStudioScript: () -> Unit,
    onTextChange: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Văn bản cần đọc",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = "${text.length} / $maxCharacters ký tự",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (text.length >= maxCharacters) AmberLight else TextSecondary,
                    modifier = Modifier.testTag("dubbing_char_counter")
                )
            }

            if (hasStudioScript) {
                FilledTonalButton(
                    onClick = onImportStudioScript,
                    enabled = enabled,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = AmberContainer,
                        contentColor = AmberLight
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dubbing_import_studio_script_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Subtitles,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Dán toàn bộ lời phụ đề từ tab Trích xuất")
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                enabled = enabled,
                isError = validationError != null,
                placeholder = {
                    Text(
                        text = "Nhập hoặc dán lời thoại tiếng Việt để tạo giọng đọc AI...",
                        color = TextMuted
                    )
                },
                trailingIcon = {
                    if (text.isNotEmpty() && enabled) {
                        IconButton(
                            onClick = { onTextChange("") },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("dubbing_clear_text_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Xóa nội dung văn bản",
                                tint = TextMuted
                            )
                        }
                    }
                },
                minLines = 4,
                maxLines = 8,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AmberPrimary,
                    unfocusedBorderColor = StudioOutline,
                    errorBorderColor = RoseError,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = AmberPrimary,
                    focusedContainerColor = StudioSurfaceElevated,
                    unfocusedContainerColor = StudioSurfaceElevated
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dubbing_text_input")
            )

            if (validationError != null) {
                Text(
                    text = validationError,
                    style = MaterialTheme.typography.labelMedium,
                    color = RoseError,
                    modifier = Modifier.testTag("dubbing_validation_error")
                )
            }
        }
    }
}

@Composable
private fun DubbingSrtInputCard(
    srtSourceLabel: String,
    srtCues: List<DubbingCueItem>,
    studioCueCount: Int,
    enabled: Boolean,
    onPickSrtFile: () -> Unit,
    onLoadSrtFromStudio: () -> Unit,
    onPlayCueAtPosition: (Int) -> Unit,
    onRetrySingleCue: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Nguồn phụ đề đã dịch (.SRT)",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                if (srtCues.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = JadeContainer
                    ) {
                        Text(
                            text = "${srtCues.size} câu",
                            style = MaterialTheme.typography.labelMedium,
                            color = JadeSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickSrtFile,
                    enabled = enabled,
                    border = BorderStroke(1.dp, AmberPrimary.copy(alpha = 0.7f)),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("dubbing_pick_srt_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = AmberLight,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Chọn file .SRT",
                        color = AmberLight,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onLoadSrtFromStudio,
                    enabled = enabled && studioCueCount > 0,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = JadeContainer,
                        contentColor = JadeSecondary
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("dubbing_load_srt_from_studio_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Subtitles,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (studioCueCount > 0) "Nạp Studio ($studioCueCount)" else "Studio trống",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (srtSourceLabel.isNotBlank()) {
                Text(
                    text = "Nguồn đang chọn: $srtSourceLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            if (srtCues.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, StudioOutline)
                ) {
                    Text(
                        text = "Chọn một tệp .SRT tiếng Việt từ máy hoặc nạp trực tiếp danh sách phụ đề sau khi dịch từ tab Trích xuất.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .testTag("dubbing_srt_cues_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(srtCues, key = { idx, item -> "${idx}_${item.index}" }) { pos, cue ->
                        SrtDubbingCueRow(
                            cue = cue,
                            enabled = enabled,
                            onPlayClick = { onPlayCueAtPosition(pos) },
                            onRetryClick = { onRetrySingleCue(pos) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SrtDubbingCueRow(
    cue: DubbingCueItem,
    enabled: Boolean,
    onPlayClick: () -> Unit,
    onRetryClick: () -> Unit
) {
    val borderColor = when (cue.state) {
        is CueDubbingState.Succeeded -> JadeSecondary.copy(alpha = 0.5f)
        is CueDubbingState.Failed -> RoseError.copy(alpha = 0.6f)
        is CueDubbingState.Processing -> AmberPrimary.copy(alpha = 0.7f)
        else -> StudioOutline
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (cue.state is CueDubbingState.Succeeded) {
                    Modifier.clickable(onClick = onPlayClick)
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "#${cue.index}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = AmberLight
                    )
                    Text(
                        text = "${formatAudioTime(cue.startMs)} → ${formatAudioTime(cue.endMs)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = TextMuted
                    )
                }
                Text(
                    text = cue.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (cue.state is CueDubbingState.Failed) {
                    Text(
                        text = cue.state.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = RoseError
                    )
                }
            }

            when (cue.state) {
                CueDubbingState.Idle -> {
                    Text("Chờ", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }

                CueDubbingState.Queued -> {
                    Text("Hàng đợi", style = MaterialTheme.typography.labelSmall, color = AmberLight)
                }

                CueDubbingState.Processing -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = AmberPrimary
                    )
                }

                is CueDubbingState.Succeeded -> {
                    IconButton(
                        onClick = onPlayClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Nghe câu #${cue.index}",
                            tint = JadeSecondary
                        )
                    }
                }

                is CueDubbingState.Failed -> {
                    IconButton(
                        onClick = onRetryClick,
                        enabled = enabled,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Thử lại câu #${cue.index}",
                            tint = RoseError
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DubbingSettingsCard(
    speechSpeed: Float,
    concurrencyThreads: Int,
    concurrencyEditable: Boolean,
    onSpeechSpeedChange: (Float) -> Unit,
    onConcurrencyChange: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = AmberLight,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Cài đặt tốc độ đọc & số luồng",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }

            // Reading speed control
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = JadeSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Tốc độ đọc",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = JadeContainer
                    ) {
                        Text(
                            text = "${formatSpeedLabel(speechSpeed)}x",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = JadeSecondary,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("dubbing_speed_value")
                        )
                    }
                }

                Slider(
                    value = speechSpeed,
                    onValueChange = onSpeechSpeedChange,
                    valueRange = 0.75f..1.6f,
                    colors = SliderDefaults.colors(
                        thumbColor = JadeSecondary,
                        activeTrackColor = JadeSecondary,
                        inactiveTrackColor = StudioSurfaceHighlight
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dubbing_speed_slider")
                )

                val speedPresets = listOf(0.8f, 0.9f, 1.0f, 1.15f, 1.3f, 1.5f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speedPresets.forEach { preset ->
                        val isSelected = kotlin.math.abs(speechSpeed - preset) < 0.03f
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSpeechSpeedChange(preset) },
                            label = { Text("${formatSpeedLabel(preset)}x") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = JadeContainer,
                                selectedLabelColor = JadeSecondary
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("speed_preset_${formatSpeedLabel(preset)}")
                        )
                    }
                }
            }

            // Concurrency threads control
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Số luồng xử lý song song",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AmberContainer
                    ) {
                        Text(
                            text = "$concurrencyThreads luồng",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = AmberLight,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("dubbing_threads_value")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    (1..5).forEach { count ->
                        FilterChip(
                            selected = concurrencyThreads == count,
                            enabled = concurrencyEditable,
                            onClick = { onConcurrencyChange(count) },
                            label = { Text("${count}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberContainer,
                                selectedLabelColor = AmberLight
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dubbing_threads_chip_$count")
                        )
                    }
                }

                Text(
                    text = "Dùng 2–3 luồng giúp tạo giọng cho file .SRT nhiều câu nhanh hơn mà vẫn ổn định với máy chủ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun DubbingVoiceSelectorCard(
    voicesState: VoicesLoadState,
    selectedVoiceId: String?,
    enabled: Boolean,
    onSelectVoice: (String) -> Unit,
    onRefreshVoices: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Chọn giọng đọc",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Khả năng tạo giọng phụ thuộc trạng thái từng voice trên backend.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                IconButton(
                    onClick = onRefreshVoices,
                    enabled = enabled && voicesState !is VoicesLoadState.Loading,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("dubbing_refresh_voices_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Tải lại danh sách giọng đọc",
                        tint = AmberLight
                    )
                }
            }

            when (voicesState) {
                is VoicesLoadState.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = JadeSecondary
                        )
                        Text(
                            text = "Đang tải danh sách giọng đọc từ backend...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }

                is VoicesLoadState.Error -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = RoseContainer,
                        border = BorderStroke(1.dp, RoseError.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = voicesState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = RoseError
                            )
                            OutlinedButton(
                                onClick = onRefreshVoices,
                                border = BorderStroke(1.dp, RoseError.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("dubbing_retry_voices_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tải lại giọng đọc", color = TextPrimary)
                            }
                        }
                    }
                }

                is VoicesLoadState.Loaded -> {
                    if (voicesState.voices.isEmpty()) {
                        Text(
                            text = "Backend chưa trả về giọng đọc nào cho ngôn ngữ vi-VN.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            modifier = Modifier.testTag("dubbing_voices_list")
                        ) {
                            items(voicesState.voices, key = { it.id }) { voice ->
                                VoiceOptionChipCard(
                                    voice = voice,
                                    isSelected = voice.id == selectedVoiceId,
                                    enabled = enabled,
                                    onClick = { onSelectVoice(voice.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceOptionChipCard(
    voice: VoiceOption,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) JadeContainer else StudioSurfaceElevated,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) JadeSecondary else StudioOutline
        ),
        modifier = Modifier
            .widthIn(min = 165.dp, max = 230.dp)
            .heightIn(min = 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("voice_card_${voice.id}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = voice.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) JadeSecondary else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = JadeSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = voice.id,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DubbingGenerationControlsCard(
    uiState: DubbingUiState,
    onGenerateClick: () -> Unit,
    onRetryFailedSrtClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (val job = uiState.jobState) {
                is DubbingJobState.Submitting, is DubbingJobState.Polling, is DubbingJobState.BatchRunning -> {
                    val statusMsg = when (job) {
                        is DubbingJobState.Submitting -> "Đang gửi yêu cầu tới backend..."
                        is DubbingJobState.Polling -> {
                            val sec = (job.elapsedMs / 1000L)
                            "${job.status.displayLabel} (${job.status.wireValue}) • Lần ${job.attempt} • ${sec}s"
                        }
                        is DubbingJobState.BatchRunning -> {
                            "Đang tạo giọng (${job.activeThreads} luồng): ${job.completedCues}/${job.totalCues} câu" +
                                if (job.failedCues > 0) " • Lỗi: ${job.failedCues}" else ""
                        }
                        else -> ""
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dubbing_job_status_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = statusMsg,
                                style = MaterialTheme.typography.labelLarge,
                                color = AmberLight,
                                modifier = Modifier.weight(1f)
                            )
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = AmberPrimary
                            )
                        }
                        if (job is DubbingJobState.BatchRunning && job.totalCues > 0) {
                            LinearProgressIndicator(
                                progress = { (job.completedCues.toFloat() / job.totalCues.toFloat()).coerceIn(0f, 1f) },
                                color = AmberPrimary,
                                trackColor = StudioSurfaceHighlight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = AmberPrimary,
                                trackColor = StudioSurfaceHighlight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                        OutlinedButton(
                            onClick = onCancelClick,
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("dubbing_cancel_button")
                        ) {
                            Text("Hủy tác vụ", color = RoseError)
                        }
                    }
                }

                is DubbingJobState.Error -> {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dubbing_error_card"),
                        shape = MaterialTheme.shapes.medium,
                        color = RoseContainer,
                        border = BorderStroke(1.dp, RoseError.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = RoseError,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = job.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }

                            if (job.canRetry) {
                                Button(
                                    onClick = onGenerateClick,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AmberPrimary,
                                        contentColor = TextPrimary
                                    ),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("dubbing_retry_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.dubbing_retry_action))
                                }
                            }
                        }
                    }
                }

                is DubbingJobState.Idle,
                is DubbingJobState.Succeeded,
                is DubbingJobState.BatchCompleted -> {
                    val canRun = uiState.selectedVoice != null &&
                        (uiState.sourceMode == DubbingSourceMode.MANUAL_TEXT || uiState.srtCues.isNotEmpty())

                    if (job is DubbingJobState.BatchCompleted && job.failedCues > 0) {
                        OutlinedButton(
                            onClick = onRetryFailedSrtClick,
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.7f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("dubbing_retry_failed_srt_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = RoseError,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Thử lại ${job.failedCues} câu bị lỗi",
                                color = RoseError
                            )
                        }
                    }

                    Button(
                        onClick = onGenerateClick,
                        enabled = canRun,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberPrimary,
                            contentColor = TextPrimary
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("dubbing_generate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val label = when {
                            uiState.sourceMode == DubbingSourceMode.SUBTITLE_SRT ->
                                "Tạo giọng từ ${uiState.srtCues.size} câu SRT (${uiState.concurrencyThreads} luồng)"
                            job is DubbingJobState.Succeeded -> "Tạo bản lồng tiếng mới"
                            else -> stringResource(R.string.dubbing_generate_action)
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DubbingAudioPlayerCard(
    voiceName: String,
    isBatchPlaylist: Boolean,
    playbackState: AudioPlaybackUiState,
    isSavingAudio: Boolean,
    lastSavedSummary: String?,
    lastSaveError: String?,
    onTogglePlayPause: () -> Unit,
    onSeekAudio: (Long) -> Unit,
    onReplayAudio: () -> Unit,
    onSaveAudioClick: () -> Unit,
    onSaveAudioAsClick: () -> Unit,
    onShareAudioClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dubbing_player_card"),
        shape = MaterialTheme.shapes.large,
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, JadeSecondary.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBatchPlaylist) {
                            "Nghe thử phụ đề SRT (${playbackState.currentTrackIndex + 1}/${playbackState.trackCount})"
                        } else {
                            "Bản nghe thử lồng tiếng AI"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = JadeSecondary
                    )
                    val subtitle = buildString {
                        if (voiceName.isNotBlank()) append("Giọng: $voiceName • ")
                        append("Tốc độ: ${formatSpeedLabel(playbackState.speed)}x")
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (playbackState.isPreparing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = JadeSecondary
                    )
                }
            }

            if (playbackState.playbackError != null) {
                Text(
                    text = playbackState.playbackError,
                    style = MaterialTheme.typography.bodySmall,
                    color = RoseError
                )
            }

            val totalMs = playbackState.durationMs.coerceAtLeast(1L)
            val currentMs = playbackState.positionMs.coerceIn(0L, totalMs)
            val sliderProgress = if (playbackState.durationMs > 0L) {
                (currentMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            Column {
                Slider(
                    value = sliderProgress,
                    onValueChange = { fraction ->
                        if (playbackState.durationMs > 0L) {
                            onSeekAudio((fraction * playbackState.durationMs).toLong())
                        }
                    },
                    enabled = playbackState.durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = JadeSecondary,
                        activeTrackColor = JadeSecondary,
                        inactiveTrackColor = StudioSurfaceHighlight
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dubbing_audio_seek_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatAudioTime(playbackState.positionMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = TextSecondary
                    )
                    Text(
                        text = formatAudioTime(playbackState.durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = TextMuted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onTogglePlayPause,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JadeSecondary,
                        contentColor = ObsidianBg
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("dubbing_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.cd_dubbing_play_pause),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (playbackState.isPlaying) "Tạm dừng" else "Phát",
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onReplayAudio,
                    border = BorderStroke(1.dp, StudioOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dubbing_replay_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = stringResource(R.string.cd_dubbing_replay),
                        tint = IndigoTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Phát lại", color = TextPrimary)
                }
            }

            Button(
                onClick = onSaveAudioClick,
                enabled = !isSavingAudio,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberPrimary,
                    contentColor = TextPrimary
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("dubbing_save_audio_button")
            ) {
                if (isSavingAudio) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = TextPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isSavingAudio -> "Đang lưu file audio..."
                        isBatchPlaylist -> "Lưu MP3 ghép nối (Music/HanSub)"
                        else -> "Lưu tệp MP3 (Music/HanSub)"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSaveAudioAsClick,
                    enabled = !isSavingAudio,
                    border = BorderStroke(1.dp, StudioOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("dubbing_save_as_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = null,
                        tint = AmberLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Chọn thư mục", color = AmberLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = onShareAudioClick,
                    enabled = !isSavingAudio,
                    border = BorderStroke(1.dp, JadeSecondary.copy(alpha = 0.6f)),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("dubbing_share_audio_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = JadeSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Chia sẻ .MP3", color = JadeSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (lastSavedSummary != null) {
                Text(
                    text = lastSavedSummary,
                    style = MaterialTheme.typography.labelMedium,
                    color = JadeSecondary,
                    modifier = Modifier.testTag("dubbing_saved_summary")
                )
            }
            if (lastSaveError != null) {
                Text(
                    text = lastSaveError,
                    style = MaterialTheme.typography.labelMedium,
                    color = RoseError,
                    modifier = Modifier.testTag("dubbing_save_error")
                )
            }
        }
    }
}

private fun formatAudioTime(ms: Long): String {
    val safeSec = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = safeSec / 60L
    val seconds = safeSec % 60L
    return "%02d:%02d".format(minutes, seconds)
}

private fun formatSpeedLabel(speed: Float): String {
    val text = String.format(Locale.US, "%.2f", speed)
    return text.trimEnd('0').trimEnd('.')
}
