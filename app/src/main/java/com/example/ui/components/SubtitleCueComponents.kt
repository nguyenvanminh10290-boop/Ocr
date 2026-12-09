package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.SubtitleCue
import com.example.ocr.SrtFormatter
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.RoseError
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SubtitleCueCard(
    cue: SubtitleCue,
    isActive: Boolean,
    canMergeNext: Boolean,
    onSeekToCue: () -> Unit,
    onEditClick: () -> Unit,
    onMergeNextClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (isActive) JadeSecondary else StudioOutline,
        label = "cueBorder"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isActive) JadeContainer.copy(alpha = 0.45f) else StudioSurface,
        label = "cueBg"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSeekToCue)
            .testTag("subtitle_cue_card_${cue.index}"),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isActive) JadeSecondary else AmberContainer
                    ) {
                        Text(
                            text = "#${cue.index}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isActive) StudioSurface else AmberLight,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleOutline,
                            contentDescription = stringResource(R.string.cd_seek_cue),
                            tint = if (isActive) JadeSecondary else TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${SrtFormatter.formatTimecode(cue.startMs)} → ${SrtFormatter.formatTimecode(cue.endMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isActive) JadeSecondary else TextSecondary
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canMergeNext) {
                        IconButton(
                            onClick = onMergeNextClick,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("merge_cue_${cue.index}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MergeType,
                                contentDescription = stringResource(R.string.cd_merge_cue),
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("edit_cue_${cue.index}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.cd_edit_cue),
                            tint = AmberLight,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("delete_cue_${cue.index}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_cue),
                            tint = RoseError,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (cue.translatedText.isNotBlank()) {
                Text(
                    text = cue.translatedText,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary
                )
                Text(
                    text = cue.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            } else {
                Text(
                    text = cue.text,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
fun CueEditDialog(
    cue: SubtitleCue,
    onDismiss: () -> Unit,
    onSave: (newText: String, newTranslatedText: String, newStartMs: Long, newEndMs: Long) -> Unit
) {
    var text by remember(cue.id) { mutableStateOf(cue.text) }
    var translatedText by remember(cue.id) { mutableStateOf(cue.translatedText) }
    var startMs by remember(cue.id) { mutableLongStateOf(cue.startMs) }
    var endMs by remember(cue.id) { mutableLongStateOf(cue.endMs) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurfaceElevated,
        title = {
            Text(
                text = "Chỉnh sửa dòng #${cue.index}",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = translatedText,
                    onValueChange = { translatedText = it },
                    label = { Text("Bản dịch tiếng Việt") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_cue_vi_text_field")
                )

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Nội dung gốc tiếng Trung") },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_cue_text_field")
                )

                TimeNudgeRow(
                    label = "Bắt đầu",
                    timeMs = startMs,
                    onNudge = { delta ->
                        startMs = (startMs + delta).coerceIn(0L, (endMs - 150L).coerceAtLeast(0L))
                    }
                )

                TimeNudgeRow(
                    label = "Kết thúc",
                    timeMs = endMs,
                    onNudge = { delta ->
                        endMs = (endMs + delta).coerceAtLeast(startMs + 150L)
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(text, translatedText, startMs, endMs) },
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary),
                modifier = Modifier.testTag("save_cue_edit_button")
            ) {
                Text("Lưu thay đổi")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}

@Composable
private fun TimeNudgeRow(
    label: String,
    timeMs: Long,
    onNudge: (Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Text(
                text = SrtFormatter.formatTimecode(timeMs),
                style = MaterialTheme.typography.labelMedium,
                color = JadeSecondary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onNudge(-250L) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("-0.25s")
            }
            OutlinedButton(
                onClick = { onNudge(250L) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("+0.25s")
            }
        }
    }
}
