package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ShortGenrePreset
import com.example.ocr.MasterPromptBuilder
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslateMasterPromptSheet(
    cueCount: Int,
    selectedGenre: ShortGenrePreset,
    customNote: String,
    optimizeForTts: Boolean,
    generatedPrompt: String,
    onSelectGenre: (ShortGenrePreset) -> Unit,
    onCustomNoteChange: (String) -> Unit,
    onToggleOptimizeForTts: (Boolean) -> Unit,
    onLaunchInAppChatGpt: (String) -> Unit,
    onApplyTranslation: (String) -> Boolean,
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    var editablePrompt by remember(generatedPrompt) { mutableStateOf(generatedPrompt) }
    var showPromptPreview by remember { mutableStateOf(false) }
    var pastedResponse by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurfaceElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AmberContainer
                ) {
                    Icon(
                        imageVector = Icons.Default.Translate,
                        contentDescription = null,
                        tint = AmberPrimary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "Dịch phụ đề Short sang Tiếng Việt",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "ChatGPT Web trong App (không cần đăng nhập) • $cueCount dòng",
                        style = MaterialTheme.typography.labelSmall,
                        color = JadeSecondary
                    )
                }
            }

            // Step 1: Genre Master Prompt Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1. Chọn thể loại Short của bạn",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ShortGenrePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedGenre == preset,
                            onClick = { onSelectGenre(preset) },
                            label = { Text(preset.title) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberContainer,
                                selectedLabelColor = AmberLight
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("genre_chip_${preset.name.lowercase()}")
                        )
                    }
                }

                Text(
                    text = selectedGenre.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = customNote,
                    onValueChange = onCustomNoteChange,
                    label = { Text("Ghi chú xưng hô / ngữ cảnh (tùy chọn)") },
                    placeholder = { Text("VD: Nhân vật nam xưng tao - mày, giọng hài hước") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_translate_note_input")
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (optimizeForTts) JadeContainer.copy(alpha = 0.45f) else StudioSurface,
                    border = BorderStroke(1.dp, if (optimizeForTts) JadeSecondary.copy(alpha = 0.6f) else StudioOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleOptimizeForTts(!optimizeForTts) }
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Tối ưu lời dịch cho Lồng tiếng AI (TTS)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (optimizeForTts) JadeSecondary else TextPrimary
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (optimizeForTts) JadeSecondary else StudioSurfaceElevated
                                ) {
                                    Text(
                                        text = if (optimizeForTts) "BẬT" else "TẮT",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (optimizeForTts) ObsidianBg else TextMuted,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Gửi kèm giới hạn giây & chữ từng câu để tiếng Việt ngắn gọn, không bị giãn đẩy câu sau.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = optimizeForTts,
                            onCheckedChange = onToggleOptimizeForTts,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = JadeSecondary
                            ),
                            modifier = Modifier.testTag("toggle_tts_optimize_prompt")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showPromptPreview = !showPromptPreview },
                        modifier = Modifier.testTag("toggle_prompt_preview")
                    ) {
                        Icon(
                            imageVector = if (showPromptPreview) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (showPromptPreview) "Ẩn Master Prompt" else "Xem / Sửa Master Prompt")
                    }

                    Text(
                        text = "${editablePrompt.length} ký tự",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                AnimatedVisibility(visible = showPromptPreview) {
                    OutlinedTextField(
                        value = editablePrompt,
                        onValueChange = { editablePrompt = it },
                        label = { Text("Nội dung Master Prompt + $cueCount dòng phụ đề") },
                        minLines = 6,
                        maxLines = 12,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("master_prompt_preview_input")
                    )
                }
            }

            // Step 2: Automated In-App ChatGPT WebView (No Login)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = StudioSurface,
                border = BorderStroke(1.dp, AmberPrimary.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "2. Tự động gửi & nhận qua ChatGPT WebView",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "App sẽ mở ChatGPT Web ngay bên trong, tự động điền Master Prompt, bấm Gửi và tự lấy kết quả Tiếng Việt ghép vào video.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(editablePrompt))
                            onLaunchInAppChatGpt(editablePrompt)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberPrimary,
                            contentColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("launch_inapp_chatgpt_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tự động dịch bằng ChatGPT Web (Trong App)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(editablePrompt))
                                val (url, _) = MasterPromptBuilder.buildChatGptWebUrl(editablePrompt)
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }.onFailure {
                                    onNotify("Đã sao chép Master Prompt!")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("open_chatgpt_web_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInBrowser,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Trình duyệt ngoài")
                        }

                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(editablePrompt))
                                onNotify("Đã sao chép Master Prompt ($cueCount dòng)!")
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("copy_master_prompt_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Sao chép Master Prompt",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Chép")
                        }
                    }
                }
            }

            // Step 3: Paste Result Back from ChatGPT Web
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = StudioSurface,
                border = BorderStroke(1.dp, JadeSecondary.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "3. Dán kết quả dịch từ ChatGPT",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )

                    FilledTonalButton(
                        onClick = {
                            val clipText = clipboardManager.getText()?.text.orEmpty()
                            if (clipText.isBlank()) {
                                onNotify("Khay nhớ tạm đang trống. Hãy Copy câu trả lời từ ChatGPT Web trước.")
                            } else {
                                pastedResponse = clipText
                                if (onApplyTranslation(clipText)) {
                                    onDismiss()
                                }
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = JadeContainer,
                            contentColor = JadeSecondary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("paste_clipboard_apply_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPasteGo,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Dán từ Clipboard & Áp dụng ngay",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    OutlinedTextField(
                        value = pastedResponse,
                        onValueChange = { pastedResponse = it },
                        label = { Text("Hoặc dán trực tiếp kết quả [1]... tại đây") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_translation_field")
                    )

                    if (pastedResponse.isNotBlank()) {
                        Button(
                            onClick = {
                                if (onApplyTranslation(pastedResponse)) {
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = JadeSecondary,
                                contentColor = ObsidianBg
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("apply_pasted_translation_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Ghép bản dịch vào phụ đề")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.heightIn(min = 10.dp))
        }
    }
}
