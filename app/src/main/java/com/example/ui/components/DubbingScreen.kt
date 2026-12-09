package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import com.example.tts.DubbingJobState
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

@Composable
fun DubbingScreen(
    uiState: DubbingUiState,
    hasStudioScript: Boolean,
    onImportStudioScript: () -> Unit,
    onTextChange: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    onRefreshVoices: () -> Unit,
    onGenerateClick: () -> Unit,
    onCancelClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekAudio: (Long) -> Unit,
    onReplayAudio: () -> Unit,
    onSaveAudioClick: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                hasStudioScript = hasStudioScript,
                onImportStudioScript = onImportStudioScript
            )

            DubbingTextInputCard(
                text = uiState.text,
                maxCharacters = uiState.maxCharacters,
                validationError = uiState.textValidationError,
                enabled = !uiState.isBusy,
                onTextChange = onTextChange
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
                onCancelClick = onCancelClick
            )

            AnimatedVisibility(visible = uiState.jobState is DubbingJobState.Succeeded) {
                val succeeded = uiState.jobState as? DubbingJobState.Succeeded
                if (succeeded != null) {
                    DubbingAudioPlayerCard(
                        voiceName = uiState.selectedVoice?.name ?: uiState.selectedVoiceId.orEmpty(),
                        playbackState = uiState.playbackState,
                        isSavingAudio = uiState.isSavingAudio,
                        onTogglePlayPause = onTogglePlayPause,
                        onSeekAudio = onSeekAudio,
                        onReplayAudio = onReplayAudio,
                        onSaveAudioClick = onSaveAudioClick
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DubbingHeaderCard(
    language: String,
    hasStudioScript: Boolean,
    onImportStudioScript: () -> Unit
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            }

            Text(
                text = "Tạo và nghe thử file audio lồng tiếng AI qua backend HTTPS. Tệp audio được phát độc lập và chưa tự động ghép/đồng bộ vào track video.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            if (hasStudioScript) {
                FilledTonalButton(
                    onClick = onImportStudioScript,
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
                    Text("Nạp lời phụ đề từ tab Trích xuất")
                }
            }
        }
    }
}

@Composable
private fun DubbingTextInputCard(
    text: String,
    maxCharacters: Int,
    validationError: String?,
    enabled: Boolean,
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
                is DubbingJobState.Submitting, is DubbingJobState.Polling -> {
                    val statusMsg = when (job) {
                        is DubbingJobState.Submitting -> "Đang gửi yêu cầu tới backend..."
                        is DubbingJobState.Polling -> {
                            val sec = (job.elapsedMs / 1000L)
                            "${job.status.displayLabel} (${job.status.wireValue}) • Lần ${job.attempt} • ${sec}s"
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
                        LinearProgressIndicator(
                            color = AmberPrimary,
                            trackColor = StudioSurfaceHighlight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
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

                is DubbingJobState.Idle, is DubbingJobState.Succeeded -> {
                    Button(
                        onClick = onGenerateClick,
                        enabled = uiState.selectedVoice != null,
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
                        Text(
                            text = if (job is DubbingJobState.Succeeded) {
                                "Tạo bản lồng tiếng mới"
                            } else {
                                stringResource(R.string.dubbing_generate_action)
                            },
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
    playbackState: AudioPlaybackUiState,
    isSavingAudio: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekAudio: (Long) -> Unit,
    onReplayAudio: () -> Unit,
    onSaveAudioClick: () -> Unit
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
                        text = "Bản nghe thử lồng tiếng AI",
                        style = MaterialTheme.typography.titleMedium,
                        color = JadeSecondary
                    )
                    if (voiceName.isNotBlank()) {
                        Text(
                            text = "Giọng đọc: $voiceName",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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

            OutlinedButton(
                onClick = onSaveAudioClick,
                enabled = !isSavingAudio,
                border = BorderStroke(1.dp, AmberPrimary.copy(alpha = 0.6f)),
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
                        color = AmberLight
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = AmberLight,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSavingAudio) "Đang lưu file audio..." else stringResource(R.string.dubbing_save_audio),
                    color = AmberLight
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
