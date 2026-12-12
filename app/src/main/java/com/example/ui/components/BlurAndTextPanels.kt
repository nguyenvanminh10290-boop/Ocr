package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.editor.CapCutTemplates
import com.example.editor.CueSlotFitCalculator
import com.example.editor.CustomTextItem
import com.example.editor.EditorCueItem
import com.example.editor.SubtitlePosition
import com.example.ocr.SrtFormatter
import com.example.ui.VideoEditorUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.IndigoTertiary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseError
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioSurfaceHighlight
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun BlurAndCustomTextPanel(
    uiState: VideoEditorUiState,
    onSetBlurEnabled: (Boolean) -> Unit,
    onSetBlurIntensity: (Float) -> Unit,
    onResetBlurRegion: () -> Unit,
    onAddCustomText: (text: String, startMs: Long, endMs: Long, position: SubtitlePosition, templateId: String, customColorArgb: Int?) -> Unit,
    onUpdateCustomText: (CustomTextItem) -> Unit,
    onSelectCustomText: (String?) -> Unit,
    onDeleteCustomText: (String) -> Unit
) {
    var draftText by remember { mutableStateOf("") }
    var draftRangeMode by remember { mutableIntStateOf(0) } // 0: Full video, 1: Playhead + 3s, 2: Intro 5s
    var draftTemplateId by remember { mutableStateOf(CapCutTemplates.PRESETS.first().id) }
    var draftColorArgb by remember { mutableStateOf<Int?>(null) }

    val safeDuration = uiState.durationMs.coerceAtLeast(10_000L)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Section 1: Blur Hardcoded Chinese Subtitle Region
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = StudioSurfaceElevated,
            border = BorderStroke(
                width = 1.dp,
                color = if (uiState.blurConfig.enabled) IndigoTertiary else StudioOutline
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.BlurOn, contentDescription = null, tint = IndigoTertiary, modifier = Modifier.size(20.dp))
                        Column {
                            Text(
                                text = "Làm mờ phụ đề gốc tiếng Trung",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = if (uiState.blurConfig.enabled) {
                                    "Kéo khung màu tím trên video để căn khít hàng chữ gốc"
                                } else {
                                    "Bật để làm mờ chữ Trung cứng sẵn trên video khi xuất MP4"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }
                    Switch(
                        checked = uiState.blurConfig.enabled,
                        onCheckedChange = onSetBlurEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBg,
                            checkedTrackColor = IndigoTertiary
                        ),
                        modifier = Modifier.testTag("editor_blur_toggle")
                    )
                }

                if (uiState.blurConfig.enabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Độ mờ vùng che", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Text(
                            text = "${(uiState.blurConfig.intensity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = IndigoTertiary
                        )
                    }
                    Slider(
                        value = uiState.blurConfig.intensity,
                        onValueChange = onSetBlurIntensity,
                        valueRange = 0.2f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = IndigoTertiary,
                            activeTrackColor = IndigoTertiary,
                            inactiveTrackColor = StudioSurfaceHighlight
                        ),
                        modifier = Modifier.testTag("editor_blur_intensity_slider")
                    )

                    OutlinedButton(
                        onClick = onResetBlurRegion,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("editor_blur_reset_roi_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Đặt lại khung mờ theo vùng OCR")
                    }
                }
            }
        }

        // Section 2: Add Free-Form Custom Text Overlays
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = StudioSurfaceElevated,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.TextFields, contentDescription = null, tint = JadeSecondary, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = "Thêm chữ tùy ý lên video",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "Tiêu đề cuốn hút, ghi chú ý tưởng, CTA — kéo trực tiếp trên màn hình",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }

                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("Ví dụ: Phần 1 • Xe sang Trung Quốc...") },
                    minLines = 1,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JadeSecondary,
                        unfocusedBorderColor = StudioOutline,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_custom_text_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val timingOptions = listOf(
                        0 to "Toàn video",
                        1 to "Tại ${SrtFormatter.formatCompactTime(uiState.currentPositionMs)} (+3s)",
                        2 to "5 giây đầu"
                    )
                    timingOptions.forEach { (mode, label) ->
                        FilterChip(
                            selected = draftRangeMode == mode,
                            onClick = { draftRangeMode = mode },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = IndigoTertiary.copy(alpha = 0.22f),
                                selectedLabelColor = TextPrimary
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CapCutTemplates.PRESETS.take(5).forEach { tpl ->
                        FilterChip(
                            selected = draftTemplateId == tpl.id,
                            onClick = { draftTemplateId = tpl.id },
                            label = { Text(tpl.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberContainer,
                                selectedLabelColor = AmberLight
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                val quickColors = listOf<Pair<String, Int?>>(
                    "Theo mẫu" to null,
                    "Trắng" to 0xFFFFFFFF.toInt(),
                    "Vàng" to 0xFFFFEA00.toInt(),
                    "Ngọc" to 0xFF2EC4B6.toInt(),
                    "Cam" to 0xFFFF6B35.toInt()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickColors.forEach { (label, cInt) ->
                        FilterChip(
                            selected = draftColorArgb == cInt,
                            onClick = { draftColorArgb = cInt },
                            leadingIcon = if (cInt != null) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(cInt))
                                            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                    )
                                }
                            } else null,
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        val (startMs, endMs) = when (draftRangeMode) {
                            1 -> {
                                val s = uiState.currentPositionMs.coerceIn(0L, (safeDuration - 500L).coerceAtLeast(0L))
                                s to (s + 3000L).coerceAtMost(safeDuration)
                            }
                            2 -> 0L to 5000L.coerceAtMost(safeDuration)
                            else -> 0L to safeDuration
                        }
                        onAddCustomText(
                            draftText,
                            startMs,
                            endMs,
                            SubtitlePosition.TopCaption,
                            draftTemplateId,
                            draftColorArgb
                        )
                        if (draftText.isNotBlank()) {
                            draftText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JadeSecondary, contentColor = ObsidianBg),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("editor_add_custom_text_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Thêm chữ lên video", fontWeight = FontWeight.Bold)
                }

                if (uiState.customTexts.isNotEmpty()) {
                    Text(
                        text = "Danh sách chữ đã thêm (${uiState.customTexts.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    uiState.customTexts.forEach { item ->
                        val isSel = item.id == uiState.selectedCustomTextId
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) JadeContainer else StudioSurfaceHighlight,
                            border = BorderStroke(1.dp, if (isSel) JadeSecondary else StudioOutline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCustomText(item.id) }
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.text,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${SrtFormatter.formatCompactTime(item.startMs)} → ${SrtFormatter.formatCompactTime(item.endMs)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = TextMuted
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteCustomText(item.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa chữ", tint = RoseError)
                                    }
                                }
                                if (isSel) {
                                    OutlinedTextField(
                                        value = item.text,
                                        onValueChange = { updated ->
                                            onUpdateCustomText(item.copy(text = updated))
                                        },
                                        label = { Text("Sửa nội dung lớp chữ này") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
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

@Composable
fun VideoTransformPanel(
    videoSpeed: Float,
    isMirrored: Boolean,
    cues: List<EditorCueItem>,
    durationMs: Long,
    autoFitVoiceToSlot: Boolean,
    onVideoSpeedChange: (Float) -> Unit,
    onToggleMirror: () -> Unit
) {
    val safeSpeed = videoSpeed.coerceIn(0.5f, 2.0f)
    val stretchPercent = ((1f / safeSpeed) * 100f).roundToInt()
    val fitSummary = remember(cues, durationMs, safeSpeed, autoFitVoiceToSlot) {
        val fits = CueSlotFitCalculator.computeSequenceFits(
            dubbedCues = cues,
            rawDurationsMs = cues.associate { it.id to it.audioDurationMs },
            videoDurationMs = durationMs,
            videoSpeed = safeSpeed,
            autoFitVoiceToSlot = autoFitVoiceToSlot
        )
        CueSlotFitCalculator.summarizeFits(fits)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Original Video Speed Control
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = StudioSurfaceElevated,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = AmberPrimary, modifier = Modifier.size(20.dp))
                        Text("Tốc độ video gốc", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    }
                    Text(
                        text = if (abs(safeSpeed - 1.0f) > 0.02f) {
                            "${formatSpeedText(safeSpeed)}x (Giãn $stretchPercent%)"
                        } else {
                            "${formatSpeedText(safeSpeed)}x"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = AmberLight,
                        modifier = Modifier.testTag("editor_video_speed_value")
                    )
                }

                Text(
                    text = "Chậm lại (<1.0x) sẽ tự động giãn đều timeline phụ đề giúp tiếng Việt đọc thư thả, giảm hẳn tình trạng dồn lên nhau.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )

                // Live sync & anti-crowding summary card
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (fitSummary.totalDubbedCount > 0 && fitSummary.crowdedCount == 0) {
                        JadeContainer.copy(alpha = 0.5f)
                    } else {
                        ObsidianBg.copy(alpha = 0.65f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (fitSummary.totalDubbedCount > 0 && fitSummary.crowdedCount == 0) JadeSecondary.copy(alpha = 0.6f) else StudioOutline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_speed_sync_summary_card")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val origOut = SrtFormatter.formatCompactTime(durationMs.coerceAtLeast(0L))
                        val stretchedOut = SrtFormatter.formatCompactTime(
                            CueSlotFitCalculator.toOutputTimeMs(durationMs.coerceAtLeast(0L), safeSpeed)
                        )
                        Text(
                            text = "Đồng bộ phụ đề & giảm đọc dồn",
                            style = MaterialTheme.typography.labelLarge,
                            color = JadeSecondary
                        )
                        if (durationMs > 0L) {
                            Text(
                                text = "Thời lượng hiển thị: $origOut → $stretchedOut (${cues.size} câu phụ đề giãn theo)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = TextPrimary
                            )
                        }
                        if (fitSummary.totalDubbedCount > 0) {
                            val crowdMsg = if (fitSummary.crowdedCount == 0) {
                                "${fitSummary.naturalFitCount}/${fitSummary.totalDubbedCount} câu đọc vừa tự nhiên • Không còn dồn giọng"
                            } else {
                                "${fitSummary.naturalFitCount}/${fitSummary.totalDubbedCount} câu vừa tự nhiên • Còn ${fitSummary.crowdedCount} câu dài (nên giảm tốc video hoặc chọn prompt TTS ngắn)"
                            }
                            Text(
                                text = crowdMsg,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (fitSummary.crowdedCount == 0) JadeSecondary else AmberLight
                            )
                        } else {
                            Text(
                                text = "Khi giảm tốc độ (vd 0.75x - 0.85x), khoảng trống mỗi câu trên timeline sẽ nới rộng tương ứng.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                Slider(
                    value = videoSpeed,
                    onValueChange = onVideoSpeedChange,
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = AmberPrimary,
                        activeTrackColor = AmberPrimary,
                        inactiveTrackColor = StudioSurfaceHighlight
                    ),
                    modifier = Modifier.testTag("editor_video_speed_slider")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { preset ->
                        FilterChip(
                            selected = abs(videoSpeed - preset) < 0.03f,
                            onClick = { onVideoSpeedChange(preset) },
                            label = { Text("${formatSpeedText(preset)}x") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberContainer,
                                selectedLabelColor = AmberLight
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }

        // Mirror / Horizontal Flip Video Control
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (isMirrored) JadeContainer else StudioSurfaceElevated,
            border = BorderStroke(1.dp, if (isMirrored) JadeSecondary else StudioOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleMirror() }
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Flip,
                        contentDescription = null,
                        tint = if (isMirrored) JadeSecondary else TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Lật gương ngang video (Mirror)",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "Chỉ lật khung hình video gốc — phụ đề & chữ tùy ý vẫn giữ đúng chiều đọc",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = isMirrored,
                    onCheckedChange = { onToggleMirror() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = JadeSecondary
                    ),
                    modifier = Modifier.testTag("editor_mirror_toggle")
                )
            }
        }
    }
}

private fun formatSpeedText(speed: Float): String {
    val raw = String.format(Locale.US, "%.2f", speed)
    return raw.trimEnd('0').trimEnd('.')
}
