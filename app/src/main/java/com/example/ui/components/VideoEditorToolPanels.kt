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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.editor.CapCutTemplates
import com.example.editor.CueSlotFitCalculator
import com.example.editor.EditorCueItem
import com.example.editor.EditorFontItem
import com.example.editor.FontLibraryManager
import com.example.editor.SubtitleAlign
import com.example.editor.SubtitlePosition
import com.example.editor.SubtitleStyleTemplate
import com.example.editor.VideoExportState
import com.example.editor.VoiceApplyScope
import com.example.ocr.SrtFormatter
import com.example.tts.CueDubbingState
import com.example.tts.VoiceOption
import com.example.tts.VoicesLoadState
import com.example.ui.VideoEditorUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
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
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SubtitlePositionPanel(
    uiState: VideoEditorUiState,
    onSelectCue: (Int) -> Unit,
    onUpdateCueText: (Int, String) -> Unit,
    onUpdatePosition: (SubtitlePosition) -> Unit,
    onUpdateScale: (Float) -> Unit,
    onUpdateAlign: (SubtitleAlign) -> Unit
) {
    val selectedCue = uiState.selectedCue
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Position presets & Alignment row
        Text(
            text = "Vị trí phụ đề trên khung hình (hoặc kéo trực tiếp trên video)",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val presets = listOf(
                "Dưới chuẩn" to SubtitlePosition.BottomStandard,
                "Sát đáy" to SubtitlePosition.BottomLow,
                "Giữa màn" to SubtitlePosition.CenterDrama,
                "Phía trên" to SubtitlePosition.TopCaption
            )
            presets.forEach { (label, preset) ->
                val isSelected = abs(uiState.subtitlePosition.yFraction - preset.yFraction) < 0.04f &&
                    abs(uiState.subtitlePosition.xFraction - preset.xFraction) < 0.05f
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        onUpdatePosition(
                            uiState.subtitlePosition.copy(
                                xFraction = preset.xFraction,
                                yFraction = preset.yFraction
                            )
                        )
                    },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberContainer,
                        selectedLabelColor = AmberLight
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        // Font size + Text align controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Cỡ chữ", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Text(
                        text = "${(uiState.subtitlePosition.scaleFactor * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = AmberLight
                    )
                }
                Slider(
                    value = uiState.subtitlePosition.scaleFactor,
                    onValueChange = onUpdateScale,
                    valueRange = 0.6f..1.8f,
                    colors = SliderDefaults.colors(
                        thumbColor = AmberPrimary,
                        activeTrackColor = AmberPrimary,
                        inactiveTrackColor = StudioSurfaceHighlight
                    ),
                    modifier = Modifier.testTag("editor_subtitle_scale_slider")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtitleAlign.entries.forEach { align ->
                    val isSelected = uiState.subtitlePosition.align == align
                    val icon = when (align) {
                        SubtitleAlign.LEFT -> Icons.AutoMirrored.Filled.FormatAlignLeft
                        SubtitleAlign.CENTER -> Icons.Default.FormatAlignCenter
                        SubtitleAlign.RIGHT -> Icons.AutoMirrored.Filled.FormatAlignRight
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) JadeContainer else StudioSurfaceElevated,
                        border = BorderStroke(1.dp, if (isSelected) JadeSecondary else StudioOutline),
                        modifier = Modifier
                            .size(48.dp)
                            .clickable { onUpdateAlign(align) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = "Căn ${align.label}",
                                tint = if (isSelected) JadeSecondary else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Selected cue text & timing editor
        if (selectedCue != null) {
            CueNavigationHeader(
                cues = uiState.cues,
                selectedIndex = uiState.selectedCueIndex,
                videoSpeed = uiState.videoSpeed,
                onSelectCue = onSelectCue
            )
            OutlinedTextField(
                value = selectedCue.subtitleText,
                onValueChange = { onUpdateCueText(uiState.selectedCueIndex, it) },
                label = { Text("Nội dung phụ đề câu #${selectedCue.index}") },
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AmberPrimary,
                    unfocusedBorderColor = StudioOutline,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = StudioSurfaceElevated,
                    unfocusedContainerColor = StudioSurfaceElevated
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_cue_text_input")
            )
        } else {
            Text(
                text = "Chưa có câu phụ đề nào. Hãy trích xuất ở tab Trích xuất hoặc bấm Nạp .SRT ở trên.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

@Composable
fun FontLibraryPanel(
    fonts: List<EditorFontItem>,
    selectedFontId: String,
    onSelectFont: (String) -> Unit,
    onImportTtfClick: () -> Unit,
    onDeleteCustomFont: (EditorFontItem) -> Unit
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Thư viện Font chữ (${fonts.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Font có sẵn hỗ trợ dấu tiếng Việt & nhập trực tiếp file .TTF/.OTF",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            OutlinedButton(
                onClick = onImportTtfClick,
                border = BorderStroke(1.dp, JadeSecondary),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("editor_import_ttf_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = JadeSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Thêm .TTF", color = JadeSecondary)
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_font_library_row")
        ) {
            items(fonts, key = { it.id }) { font ->
                val selected = font.id == selectedFontId
                val fontFamily = remember(font.id, font.customFilePath) {
                    FontLibraryManager.resolveComposeFontFamily(context, font)
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (selected) AmberContainer else StudioSurfaceElevated,
                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) AmberPrimary else StudioOutline),
                    modifier = Modifier
                        .width(154.dp)
                        .heightIn(min = 86.dp)
                        .clickable { onSelectFont(font.id) }
                        .testTag("editor_font_card_${font.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = font.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (font.isCustom) JadeSecondary else TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (font.isCustom) {
                                IconButton(
                                    onClick = { onDeleteCustomFont(font) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Xóa font ${font.displayName}",
                                        tint = RoseError,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = AmberPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Text(
                            text = "Xin chào Việt Nam",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = fontFamily,
                                fontSize = 15.sp
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = font.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) AmberLight else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StyleTemplatesPanel(
    selectedTemplate: SubtitleStyleTemplate,
    customTextColorArgb: Int?,
    selectedFont: EditorFontItem,
    onSelectTemplate: (SubtitleStyleTemplate) -> Unit,
    onSelectCustomTextColor: (Int?) -> Unit
) {
    val context = LocalContext.current
    val fontFamily = remember(selectedFont.id, selectedFont.customFilePath) {
        FontLibraryManager.resolveComposeFontFamily(context, selectedFont)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Mẫu chữ CapCut (nhấn để áp dụng ngay)",
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_templates_row")
        ) {
            items(CapCutTemplates.PRESETS, key = { it.id }) { tpl ->
                val isSelected = tpl.id == selectedTemplate.id
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) JadeContainer else StudioSurfaceElevated,
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) JadeSecondary else StudioOutline),
                    modifier = Modifier
                        .width(148.dp)
                        .clickable { onSelectTemplate(tpl) }
                        .testTag("editor_template_card_${tpl.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF10131C)),
                            contentAlignment = Alignment.Center
                        ) {
                            StyledSubtitlePreviewText(
                                text = "Mẫu Phụ Đề",
                                template = tpl,
                                textColorOverrideArgb = null,
                                fontFamily = fontFamily,
                                fontSizeSp = 14f
                            )
                        }
                        Text(
                            text = tpl.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) JadeSecondary else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Quick Color Overrides
        Text(
            text = "Tùy chỉnh nhanh màu chữ",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
        val palette: List<Pair<String, Int?>> = listOf(
            "Mặc định" to null,
            "Trắng" to 0xFFFFFFFF.toInt(),
            "Vàng" to 0xFFFFEA00.toInt(),
            "Cam" to 0xFFFF6B35.toInt(),
            "Ngọc" to 0xFF2EC4B6.toInt(),
            "Hồng" to 0xFFFF5A9E.toInt(),
            "Đen" to 0xFF111318.toInt()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            palette.forEach { (label, colorInt) ->
                val isSelected = customTextColorArgb == colorInt
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectCustomTextColor(colorInt) },
                    leadingIcon = if (colorInt != null) {
                        {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorInt))
                                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                            )
                        }
                    } else null,
                    label = { Text(label) },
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

@Composable
fun VoiceAndSpeedPanel(
    uiState: VideoEditorUiState,
    onSelectCue: (Int) -> Unit,
    onScopeChange: (VoiceApplyScope) -> Unit,
    onAssignVoice: (VoiceOption) -> Unit,
    onApplyVoiceToAll: () -> Unit,
    onAssignSpeed: (Float) -> Unit,
    onApplySpeedToAll: () -> Unit,
    onConcurrencyChange: (Int) -> Unit,
    onRefreshVoices: () -> Unit,
    onSynthesizeSelectedCue: () -> Unit,
    onRetryFailedCues: () -> Unit,
    onRetrySingleCue: (Int) -> Unit,
    onSynthesizeAllCues: () -> Unit,
    onCancelSynthesis: () -> Unit,
    onPlayCueAudio: (Int) -> Unit,
    onToggleAutoFitVoice: (Boolean) -> Unit
) {
    val selectedCue = uiState.selectedCue
    val activeScope = uiState.voiceApplyScope
    val displayedSpeed = if (activeScope == VoiceApplyScope.SELECTED_CUE && selectedCue != null) {
        selectedCue.speechSpeed
    } else {
        uiState.globalSpeechSpeed
    }
    val displayedVoiceId = if (activeScope == VoiceApplyScope.SELECTED_CUE && selectedCue != null) {
        selectedCue.voiceId ?: uiState.globalVoiceId
    } else {
        uiState.globalVoiceId
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Prominent Retry Failed Banner when any dubbing cue failed
        if (uiState.failedCueCount > 0 && !uiState.isSynthesizingBatch) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = RoseContainer,
                border = BorderStroke(1.dp, RoseError),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Có ${uiState.failedCueCount} đoạn bị lỗi khi lồng tiếng",
                        style = MaterialTheme.typography.labelLarge,
                        color = RoseError,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onRetryFailedCues,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = RoseError,
                            contentColor = ObsidianBg
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("editor_retry_failed_banner_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Lồng lại lỗi", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Scope toggle: Selected Cue vs All Cues
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VoiceApplyScope.entries.forEach { scopeOption ->
                val isSelected = scopeOption == activeScope
                FilterChip(
                    selected = isSelected,
                    onClick = { onScopeChange(scopeOption) },
                    label = {
                        val suffix = if (scopeOption == VoiceApplyScope.SELECTED_CUE && selectedCue != null) {
                            " (#${selectedCue.index})"
                        } else if (scopeOption == VoiceApplyScope.ALL_CUES) {
                            " (${uiState.cues.size})"
                        } else {
                            ""
                        }
                        Text("${scopeOption.label}$suffix", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = JadeContainer,
                        selectedLabelColor = JadeSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("editor_voice_scope_${scopeOption.name.lowercase()}")
                )
            }
        }

        if (selectedCue != null) {
            CueNavigationHeader(
                cues = uiState.cues,
                selectedIndex = uiState.selectedCueIndex,
                videoSpeed = uiState.videoSpeed,
                onSelectCue = onSelectCue
            )

            // Active cue card with quick voice + speed summary and preview/retry button
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = StudioSurfaceElevated,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selectedCue.dubbingState is CueDubbingState.Failed) RoseError else StudioOutline
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = selectedCue.subtitleText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Giọng: ${selectedCue.effectiveVoiceLabel} • Tốc độ: ${formatSpeedStr(selectedCue.speechSpeed)}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = JadeSecondary
                        )
                        if (selectedCue.audioDurationMs > 0L) {
                            val cueFit = CueSlotFitCalculator.computeFitForCue(
                                cues = uiState.cues,
                                cueId = selectedCue.id,
                                videoDurationMs = uiState.durationMs,
                                videoSpeed = uiState.videoSpeed,
                                autoFitVoiceToSlot = uiState.autoFitVoiceToSlot
                            )
                            val slotMs = cueFit?.availableSlotOutputMs ?: (selectedCue.endMs - selectedCue.startMs)
                            val ttsSec = String.format(Locale.US, "%.1fs", selectedCue.audioDurationMs / 1000f)
                            val slotSec = String.format(Locale.US, "%.1fs", slotMs / 1000f)
                            val fitMsg = when {
                                cueFit?.isHardTrimmed == true -> "TTS $ttsSec / Ô $slotSec • Tự tăng ${formatSpeedStr(cueFit.effectiveSpeed)}x & cắt nhẹ cuối"
                                cueFit?.isAutoAccelerated == true -> "TTS $ttsSec / Ô $slotSec • Tự khớp ${formatSpeedStr(cueFit.effectiveSpeed)}x (không đẩy câu sau)"
                                else -> "TTS $ttsSec / Ô $slotSec • Vừa khớp thời lượng"
                            }
                            Text(
                                text = fitMsg,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (cueFit?.isHardTrimmed == true) AmberLight else TextSecondary
                            )
                        }
                        val failed = selectedCue.dubbingState as? CueDubbingState.Failed
                        if (failed != null) {
                            Text(
                                text = "Lỗi: ${failed.message}",
                                style = MaterialTheme.typography.labelSmall,
                                color = RoseError,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    when (selectedCue.dubbingState) {
                        is CueDubbingState.Succeeded -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(
                                    onClick = { onPlayCueAudio(uiState.selectedCueIndex) },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = JadeContainer,
                                        contentColor = JadeSecondary
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Nghe")
                                }
                                IconButton(
                                    onClick = { onRetrySingleCue(uiState.selectedCueIndex) },
                                    enabled = !uiState.isSynthesizingBatch,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Lồng lại câu này", tint = AmberLight)
                                }
                            }
                        }

                        CueDubbingState.Processing, CueDubbingState.Queued -> {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = AmberPrimary)
                        }

                        is CueDubbingState.Failed -> {
                            FilledTonalButton(
                                onClick = { onRetrySingleCue(uiState.selectedCueIndex) },
                                enabled = !uiState.isSynthesizingBatch,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = RoseContainer,
                                    contentColor = RoseError
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("editor_retry_selected_cue_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Lồng lại")
                            }
                        }

                        else -> {
                            FilledTonalButton(
                                onClick = onSynthesizeSelectedCue,
                                enabled = !uiState.isSynthesizingBatch,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AmberContainer,
                                    contentColor = AmberLight
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("editor_synth_selected_cue_button")
                            ) {
                                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Đọc câu")
                            }
                        }
                    }
                }
            }
        }

        // Reading speed slider + presets + "Apply to all" button
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = StudioSurfaceElevated,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = JadeSecondary, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (activeScope == VoiceApplyScope.SELECTED_CUE && selectedCue != null) {
                                "Tốc độ đọc câu #${selectedCue.index}"
                            } else {
                                "Tốc độ đọc tất cả câu"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = "${formatSpeedStr(displayedSpeed)}x",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = JadeSecondary,
                        modifier = Modifier.testTag("editor_speed_value")
                    )
                }

                Slider(
                    value = displayedSpeed,
                    onValueChange = onAssignSpeed,
                    valueRange = 0.75f..1.6f,
                    colors = SliderDefaults.colors(
                        thumbColor = JadeSecondary,
                        activeTrackColor = JadeSecondary,
                        inactiveTrackColor = StudioSurfaceHighlight
                    ),
                    modifier = Modifier.testTag("editor_speed_slider")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(0.8f, 1.0f, 1.15f, 1.3f, 1.5f).forEach { preset ->
                        FilterChip(
                            selected = abs(displayedSpeed - preset) < 0.03f,
                            onClick = { onAssignSpeed(preset) },
                            label = { Text("${formatSpeedStr(preset)}x") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    if (activeScope == VoiceApplyScope.SELECTED_CUE && selectedCue != null) {
                        OutlinedButton(
                            onClick = onApplySpeedToAll,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("editor_apply_speed_all_button")
                        ) {
                            Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Áp dụng tất cả")
                        }
                    }
                }
            }
        }

        // Anti-cascade / auto-fit voice timing switch
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (uiState.autoFitVoiceToSlot) JadeContainer.copy(alpha = 0.45f) else StudioSurfaceElevated,
            border = BorderStroke(1.dp, if (uiState.autoFitVoiceToSlot) JadeSecondary.copy(alpha = 0.6f) else StudioOutline),
            modifier = Modifier.fillMaxWidth()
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
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Tự khớp giọng theo khung câu (chống trôi & tràn video)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (uiState.autoFitVoiceToSlot) JadeSecondary else TextPrimary
                    )
                    Text(
                        text = "Nếu câu tiếng Việt đọc dài hơn khung câu, tự tăng tốc vừa phải & chốt đúng giờ để không đẩy câu sau.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = uiState.autoFitVoiceToSlot,
                    onCheckedChange = onToggleAutoFitVoice,
                    colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = JadeSecondary),
                    modifier = Modifier.testTag("editor_auto_fit_voice_switch")
                )
            }
        }

        // Voice Catalog Selector (per-cue OR all)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (activeScope == VoiceApplyScope.SELECTED_CUE && selectedCue != null) {
                    "Chọn giọng cho câu #${selectedCue.index}"
                } else {
                    "Chọn giọng cho tất cả câu"
                },
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (activeScope == VoiceApplyScope.SELECTED_CUE && selectedCue != null) {
                    FilledTonalButton(
                        onClick = onApplyVoiceToAll,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = JadeContainer,
                            contentColor = JadeSecondary
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("editor_apply_voice_all_button")
                    ) {
                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Dùng cho tất cả")
                    }
                }
                IconButton(
                    onClick = onRefreshVoices,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Tải lại danh sách giọng", tint = AmberLight)
                }
            }
        }

        when (val vState = uiState.voicesState) {
            VoicesLoadState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = JadeSecondary)
                    Text("Đang tải danh sách giọng đọc...", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }

            is VoicesLoadState.Error -> {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = RoseContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = vState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = RoseError,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            is VoicesLoadState.Loaded -> {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_voices_list")
                ) {
                    items(vState.voices, key = { it.id }) { voice ->
                        val isSelected = voice.id == displayedVoiceId
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isSelected) JadeContainer else StudioSurfaceElevated,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) JadeSecondary else StudioOutline
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { onAssignVoice(voice) }
                                .testTag("editor_voice_chip_${voice.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = voice.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) JadeSecondary else TextPrimary
                                )
                                Text(
                                    text = voice.id,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Batch concurrency + Generate / Retry Failed actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Luồng:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            (1..5).forEach { count ->
                FilterChip(
                    selected = uiState.concurrencyThreads == count,
                    enabled = !uiState.isSynthesizingBatch,
                    onClick = { onConcurrencyChange(count) },
                    label = { Text("$count") },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        if (uiState.isSynthesizingBatch) {
            val pct = if (uiState.batchTotal > 0) {
                uiState.batchCompleted.toFloat() / uiState.batchTotal.toFloat()
            } else 0f
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { pct },
                    color = JadeSecondary,
                    trackColor = StudioSurfaceHighlight,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Đang tạo giọng ${uiState.batchCompleted}/${uiState.batchTotal} câu...",
                        style = MaterialTheme.typography.labelMedium,
                        color = JadeSecondary
                    )
                    OutlinedButton(
                        onClick = onCancelSynthesis,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Dừng")
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uiState.pendingOrFailedCueCount > 0 && uiState.synthesizedCueCount > 0) {
                    Button(
                        onClick = onRetryFailedCues,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JadeSecondary,
                            contentColor = ObsidianBg
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("editor_retry_failed_or_pending_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Lồng tiếng lại ${uiState.pendingOrFailedCueCount} câu chưa xong / lỗi",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Button(
                    onClick = onSynthesizeAllCues,
                    enabled = uiState.cues.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberPrimary,
                        contentColor = TextPrimary
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("editor_synth_all_cues_button")
                ) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tạo giọng AI cho toàn bộ (${uiState.cues.size} câu)")
                }
            }
        }
    }
}

@Composable
fun AudioAndExportPanel(
    uiState: VideoEditorUiState,
    onOriginalVolumeChange: (Float) -> Unit,
    onDubbingVolumeChange: (Float) -> Unit,
    onToggleVoiceSync: (Boolean) -> Unit,
    onToggleAutoFitVoice: (Boolean) -> Unit,
    onExportToMediaStore: () -> Unit,
    onExportToSaf: () -> Unit,
    onShareExportedVideo: () -> Unit,
    onCancelExport: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = StudioSurfaceElevated,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.VolumeUp, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                        Text("Âm thanh video gốc", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                    Text("${(uiState.originalAudioVolume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = AmberLight)
                }
                Slider(
                    value = uiState.originalAudioVolume,
                    onValueChange = onOriginalVolumeChange,
                    valueRange = 0f..1f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = JadeSecondary, modifier = Modifier.size(18.dp))
                        Text("Âm lượng lồng tiếng AI", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                    Text("${(uiState.dubbingAudioVolume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = JadeSecondary)
                }
                Slider(
                    value = uiState.dubbingAudioVolume,
                    onValueChange = onDubbingVolumeChange,
                    valueRange = 0f..1f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Đồng bộ giọng AI khi xem trước video",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = uiState.voiceoverSyncEnabled,
                        onCheckedChange = onToggleVoiceSync,
                        colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = JadeSecondary)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tự khớp giọng vào khung câu (không tràn cuối video)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Switch(
                        checked = uiState.autoFitVoiceToSlot,
                        onCheckedChange = onToggleAutoFitVoice,
                        colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = JadeSecondary)
                    )
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = StudioSurfaceElevated,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Xuất video thành phẩm (.MP4)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                val extrasSummary = buildList {
                    if (uiState.blurConfig.enabled) add("Mờ phụ đề gốc")
                    if (uiState.customTexts.isNotEmpty()) add("${uiState.customTexts.size} chữ+")
                    if (abs(uiState.videoSpeed - 1.0f) > 0.02f) add("Tốc độ ${formatSpeedStr(uiState.videoSpeed)}x")
                    if (uiState.isMirrored) add("Lật gương")
                }.joinToString(" • ")

                Text(
                    text = "Gắn cứng ${uiState.cues.size} phụ đề (${uiState.selectedFont.displayName}) & ${uiState.synthesizedCueCount}/${uiState.cues.size} câu lồng tiếng" +
                        if (extrasSummary.isNotBlank()) " • $extrasSummary" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                when (val export = uiState.exportState) {
                    VideoExportState.Idle, is VideoExportState.Completed, is VideoExportState.Error -> {
                        if (export is VideoExportState.Error) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = RoseContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = export.message,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = RoseError,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        } else if (export is VideoExportState.Completed) {
                            val mb = String.format(Locale.US, "%.1f MB", export.fileSizeBytes / (1024f * 1024f))
                            val loc = export.savedLocation ?: export.fileName
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = JadeContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Đã lưu: $loc ($mb)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = JadeSecondary
                                    )
                                    if (!export.shareUriString.isNullOrBlank()) {
                                        OutlinedButton(
                                            onClick = onShareExportedVideo,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("editor_share_mp4_button")
                                        ) {
                                            Icon(androidx.compose.material.icons.Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Chia sẻ / Gửi video MP4")
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = onExportToMediaStore,
                            enabled = uiState.videoUri != null,
                            colors = ButtonDefaults.buttonColors(containerColor = JadeSecondary, contentColor = ObsidianBg),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("editor_export_mp4_button")
                        ) {
                            Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Lưu MP4 vào Movies/HanSub", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onExportToSaf,
                            enabled = uiState.videoUri != null,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("editor_export_saf_mp4_button")
                        ) {
                            Icon(androidx.compose.material.icons.Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Chọn thư mục lưu riêng (.MP4)")
                        }
                    }

                    is VideoExportState.Preparing -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AmberPrimary)
                        Text(export.message, style = MaterialTheme.typography.labelMedium, color = AmberLight)
                    }

                    is VideoExportState.Exporting -> {
                        LinearProgressIndicator(
                            progress = { (export.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = JadeSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Đang render MP4: ${export.progressPercent}%", style = MaterialTheme.typography.labelMedium, color = JadeSecondary)
                            OutlinedButton(onClick = onCancelExport, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Hủy xuất")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CueNavigationHeader(
    cues: List<EditorCueItem>,
    selectedIndex: Int,
    videoSpeed: Float = 1.0f,
    onSelectCue: (Int) -> Unit
) {
    val current = cues.getOrNull(selectedIndex) ?: return
    val outStart = CueSlotFitCalculator.toOutputTimeMs(current.startMs, videoSpeed)
    val outEnd = CueSlotFitCalculator.toOutputTimeMs(current.endMs, videoSpeed)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = { onSelectCue((selectedIndex - 1).coerceAtLeast(0)) },
            enabled = selectedIndex > 0,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Câu trước", tint = TextPrimary)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Câu #${current.index} / ${cues.size}",
                style = MaterialTheme.typography.labelLarge,
                color = AmberLight
            )
            Text(
                text = "${SrtFormatter.formatCompactTime(outStart)} → ${SrtFormatter.formatCompactTime(outEnd)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = TextMuted
            )
        }

        IconButton(
            onClick = { onSelectCue((selectedIndex + 1).coerceAtMost(cues.lastIndex)) },
            enabled = selectedIndex < cues.lastIndex,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Câu tiếp theo", tint = TextPrimary)
        }
    }
}

@Composable
fun StyledSubtitlePreviewText(
    text: String,
    template: SubtitleStyleTemplate,
    textColorOverrideArgb: Int?,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Float,
    modifier: Modifier = Modifier
) {
    val displayText = if (template.isUppercase) text.uppercase() else text
    val textColor = Color(textColorOverrideArgb ?: template.textColorArgb)
    val bgColor = Color(template.backgroundColorArgb)
    val strokeColor = Color(template.strokeColorArgb)
    val shadowColor = Color(template.shadowColorArgb)
    val fontWeight = if (template.isBold) FontWeight.Bold else FontWeight.Medium
    val fontStyle = if (template.isItalic) FontStyle.Italic else FontStyle.Normal

    val baseStyle = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = fontFamily,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.25f).sp,
        fontWeight = fontWeight,
        fontStyle = fontStyle
    )

    Box(
        modifier = modifier
            .then(
                if (bgColor.alpha > 0.01f) {
                    Modifier
                        .clip(RoundedCornerShape(template.backgroundCornerRadiusDp.dp))
                        .background(bgColor)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                } else {
                    Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (strokeColor.alpha > 0.01f && template.strokeWidthDp > 0f) {
            Text(
                text = displayText,
                style = baseStyle.copy(
                    color = strokeColor,
                    drawStyle = Stroke(
                        width = template.strokeWidthDp * 2.2f,
                        join = StrokeJoin.Round
                    )
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        Text(
            text = displayText,
            style = baseStyle.copy(
                color = textColor,
                shadow = if (shadowColor.alpha > 0.01f && template.shadowRadiusDp > 0f) {
                    Shadow(
                        color = shadowColor,
                        blurRadius = template.shadowRadiusDp * 1.6f
                    )
                } else null
            ),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

private fun formatSpeedStr(speed: Float): String {
    val raw = String.format(Locale.US, "%.2f", speed)
    return raw.trimEnd('0').trimEnd('.')
}
