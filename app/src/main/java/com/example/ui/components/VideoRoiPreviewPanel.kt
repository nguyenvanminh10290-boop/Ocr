package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.outlined.GridOff
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.example.R
import com.example.model.FrameTestResult
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.example.ocr.SrtFormatter
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class RoiDragMode {
    NONE,
    MOVE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT_EDGE,
    RIGHT_EDGE,
    TOP_EDGE,
    BOTTOM_EDGE
}

@Composable
fun VideoRoiPreviewPanel(
    player: Player,
    videoTitle: String,
    videoAspectRatio: Float,
    durationMs: Long,
    currentPositionMs: Long,
    isPlaying: Boolean,
    playbackError: String?,
    roi: SubtitleRoi,
    showAlignmentGrid: Boolean,
    activeCue: SubtitleCue?,
    isTestingFrame: Boolean,
    frameTestResult: FrameTestResult?,
    frameTestError: String?,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onStepBy: (Long) -> Unit,
    onRoiChange: (SubtitleRoi) -> Unit,
    onToggleGrid: () -> Unit,
    onTestFrameOcr: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = StudioSurface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row with filename & ROI size indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Subtitles,
                        contentDescription = null,
                        tint = AmberPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = videoTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AmberContainer
                ) {
                    Text(
                        text = "ROI ${(roi.widthFraction * 100).roundToInt()}%×${(roi.heightFraction * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberLight,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Exact aspect-ratio locked Video Preview + Interactive ROI Overlay
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 320.dp),
                contentAlignment = Alignment.Center
            ) {
                val safeAspect = videoAspectRatio.coerceIn(0.45f, 2.5f)
                val maxW = maxWidth
                val maxH = maxHeight
                val boxModifier = if (maxW / maxH > safeAspect) {
                    Modifier
                        .height(maxH)
                        .aspectRatio(safeAspect)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(safeAspect)
                }

                Box(
                    modifier = boxModifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .border(1.dp, StudioOutline, RoundedCornerShape(14.dp))
                ) {
                    if (playbackError == null) {
                        ContentFrame(
                            player = player,
                            modifier = Modifier.fillMaxSize(),
                            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = playbackError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    // Interactive draggable/resizable ROI overlay directly on the video frame
                    DraggableSubtitleRoiOverlay(
                        roi = roi,
                        showGrid = showAlignmentGrid,
                        onRoiChange = onRoiChange,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("roi_overlay")
                    )

                    // Live SRT playback preview pill when a cue is active
                    if (activeCue != null) {
                        val previewLine = activeCue.translatedText.ifBlank { activeCue.text }
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp, start = 12.dp, end = 12.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xCC0D0F14)
                        ) {
                            Text(
                                text = previewLine,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = JadeSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Playback Scrubber & Step Controls
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val safeDuration = durationMs.coerceAtLeast(1L)
                val sliderValue = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

                Slider(
                    value = sliderValue,
                    onValueChange = { fraction ->
                        onSeekTo((fraction * safeDuration).toLong())
                    },
                    enabled = durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = AmberPrimary,
                        activeTrackColor = AmberPrimary,
                        inactiveTrackColor = StudioOutline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_scrubber")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${SrtFormatter.formatCompactTime(currentPositionMs)} / ${SrtFormatter.formatCompactTime(durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { onStepBy(-1000L) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("step_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay5,
                                contentDescription = stringResource(R.string.cd_step_back),
                                tint = TextPrimary
                            )
                        }

                        FilledTonalIconButton(
                            onClick = onTogglePlayPause,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = AmberPrimary,
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause)
                            )
                        }

                        IconButton(
                            onClick = { onStepBy(1000L) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("step_forward_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward5,
                                contentDescription = stringResource(R.string.cd_step_forward),
                                tint = TextPrimary
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleGrid,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("toggle_grid_button")
                    ) {
                        Icon(
                            imageVector = if (showAlignmentGrid) Icons.Default.GridOn else Icons.Outlined.GridOff,
                            contentDescription = "Bật/tắt lưới căn chỉnh",
                            tint = if (showAlignmentGrid) AmberLight else TextMuted
                        )
                    }
                }
            }

            // ROI Alignment Quick Presets + "Quét thử khung này"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoiPresetChip(
                    label = stringResource(R.string.roi_preset_bottom),
                    selected = abs(roi.top - SubtitleRoi.BottomStandard.top) < 0.03f &&
                        abs(roi.bottom - SubtitleRoi.BottomStandard.bottom) < 0.03f,
                    onClick = { onRoiChange(SubtitleRoi.BottomStandard) },
                    testTag = "preset_bottom"
                )
                RoiPresetChip(
                    label = stringResource(R.string.roi_preset_low),
                    selected = abs(roi.top - SubtitleRoi.BottomLow.top) < 0.03f &&
                        abs(roi.bottom - SubtitleRoi.BottomLow.bottom) < 0.03f,
                    onClick = { onRoiChange(SubtitleRoi.BottomLow) },
                    testTag = "preset_low"
                )
                RoiPresetChip(
                    label = stringResource(R.string.roi_preset_top),
                    selected = abs(roi.top - SubtitleRoi.TopCaption.top) < 0.03f &&
                        abs(roi.bottom - SubtitleRoi.TopCaption.bottom) < 0.03f,
                    onClick = { onRoiChange(SubtitleRoi.TopCaption) },
                    testTag = "preset_top"
                )
                RoiPresetChip(
                    label = stringResource(R.string.roi_preset_full),
                    selected = roi.widthFraction > 0.96f && roi.heightFraction > 0.96f,
                    onClick = { onRoiChange(SubtitleRoi.FullFrame) },
                    testTag = "preset_full"
                )

                Spacer(modifier = Modifier.width(4.dp))

                FilledTonalButton(
                    onClick = onTestFrameOcr,
                    enabled = !isTestingFrame,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("test_frame_ocr_button")
                ) {
                    if (isTestingFrame) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AmberPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.CenterFocusStrong,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.test_frame_ocr))
                }
            }

            // Live Cropped ROI & Single-Frame OCR Inspection Strip
            if (frameTestResult != null || frameTestError != null) {
                FrameTestResultCard(
                    result = frameTestResult,
                    error = frameTestError
                )
            } else {
                Text(
                    text = stringResource(R.string.roi_align_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun RoiPresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = if (selected) AmberContainer else StudioSurfaceElevated,
            labelColor = if (selected) AmberLight else TextSecondary
        ),
        border = AssistChipDefaults.assistChipBorder(
            enabled = true,
            borderColor = if (selected) AmberPrimary else StudioOutline
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    )
}

@Composable
private fun FrameTestResultCard(
    result: FrameTestResult?,
    error: String?
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = StudioSurfaceElevated
    ) {
        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(12.dp)
            )
        } else if (result != null) {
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
                        text = "Kết quả quét thử @ ${SrtFormatter.formatCompactTime(result.timestampMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (result.hasChinese) JadeContainer else StudioSurface
                    ) {
                        Text(
                            text = if (result.hasChinese) "Khớp chữ Trung" else "Không thấy chữ Trung",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (result.hasChinese) JadeSecondary else TextMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (result.croppedBitmap != null && !result.croppedBitmap.isRecycled) {
                    Image(
                        bitmap = result.croppedBitmap.asImageBitmap(),
                        contentDescription = "Ảnh vùng phụ đề đã cắt để OCR",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp, max = 72.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black)
                    )
                }

                Text(
                    text = result.recognizedText.ifBlank { "(Không nhận diện được chữ trong vùng đã chọn)" },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (result.recognizedText.isNotBlank()) TextPrimary else TextMuted
                )
            }
        }
    }
}

@Composable
private fun DraggableSubtitleRoiOverlay(
    roi: SubtitleRoi,
    showGrid: Boolean,
    onRoiChange: (SubtitleRoi) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentRoi by rememberUpdatedState(roi)
    val currentOnChange by rememberUpdatedState(onRoiChange)
    var dragMode by remember { mutableStateOf(RoiDragMode.NONE) }

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val safe = currentRoi.normalized()
                    val leftPx = safe.left * w
                    val topPx = safe.top * h
                    val rightPx = safe.right * w
                    val bottomPx = safe.bottom * h
                    val hitRadius = 38.dp.toPx()

                    dragMode = when {
                        offset.distTo(Offset(leftPx, topPx)) <= hitRadius -> RoiDragMode.TOP_LEFT
                        offset.distTo(Offset(rightPx, topPx)) <= hitRadius -> RoiDragMode.TOP_RIGHT
                        offset.distTo(Offset(leftPx, bottomPx)) <= hitRadius -> RoiDragMode.BOTTOM_LEFT
                        offset.distTo(Offset(rightPx, bottomPx)) <= hitRadius -> RoiDragMode.BOTTOM_RIGHT
                        abs(offset.x - leftPx) <= hitRadius * 0.8f && offset.y in topPx..bottomPx -> RoiDragMode.LEFT_EDGE
                        abs(offset.x - rightPx) <= hitRadius * 0.8f && offset.y in topPx..bottomPx -> RoiDragMode.RIGHT_EDGE
                        abs(offset.y - topPx) <= hitRadius * 0.8f && offset.x in leftPx..rightPx -> RoiDragMode.TOP_EDGE
                        abs(offset.y - bottomPx) <= hitRadius * 0.8f && offset.x in leftPx..rightPx -> RoiDragMode.BOTTOM_EDGE
                        offset.x in leftPx..rightPx && offset.y in topPx..bottomPx -> RoiDragMode.MOVE
                        else -> RoiDragMode.MOVE
                    }
                },
                onDragEnd = { dragMode = RoiDragMode.NONE },
                onDragCancel = { dragMode = RoiDragMode.NONE },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val dx = dragAmount.x / w
                    val dy = dragAmount.y / h
                    val r = currentRoi.normalized()
                    val minW = 0.14f
                    val minH = 0.06f

                    val updated = when (dragMode) {
                        RoiDragMode.MOVE -> {
                            val boxW = r.right - r.left
                            val boxH = r.bottom - r.top
                            val newL = (r.left + dx).coerceIn(0f, 1f - boxW)
                            val newT = (r.top + dy).coerceIn(0f, 1f - boxH)
                            SubtitleRoi(newL, newT, newL + boxW, newT + boxH)
                        }
                        RoiDragMode.TOP_LEFT -> SubtitleRoi(
                            left = (r.left + dx).coerceIn(0f, r.right - minW),
                            top = (r.top + dy).coerceIn(0f, r.bottom - minH),
                            right = r.right,
                            bottom = r.bottom
                        )
                        RoiDragMode.TOP_RIGHT -> SubtitleRoi(
                            left = r.left,
                            top = (r.top + dy).coerceIn(0f, r.bottom - minH),
                            right = (r.right + dx).coerceIn(r.left + minW, 1f),
                            bottom = r.bottom
                        )
                        RoiDragMode.BOTTOM_LEFT -> SubtitleRoi(
                            left = (r.left + dx).coerceIn(0f, r.right - minW),
                            top = r.top,
                            right = r.right,
                            bottom = (r.bottom + dy).coerceIn(r.top + minH, 1f)
                        )
                        RoiDragMode.BOTTOM_RIGHT -> SubtitleRoi(
                            left = r.left,
                            top = r.top,
                            right = (r.right + dx).coerceIn(r.left + minW, 1f),
                            bottom = (r.bottom + dy).coerceIn(r.top + minH, 1f)
                        )
                        RoiDragMode.LEFT_EDGE -> r.copy(
                            left = (r.left + dx).coerceIn(0f, r.right - minW)
                        )
                        RoiDragMode.RIGHT_EDGE -> r.copy(
                            right = (r.right + dx).coerceIn(r.left + minW, 1f)
                        )
                        RoiDragMode.TOP_EDGE -> r.copy(
                            top = (r.top + dy).coerceIn(0f, r.bottom - minH)
                        )
                        RoiDragMode.BOTTOM_EDGE -> r.copy(
                            bottom = (r.bottom + dy).coerceIn(r.top + minH, 1f)
                        )
                        RoiDragMode.NONE -> r
                    }
                    currentOnChange(updated.normalized())
                }
            )
        }
    ) {
        val safe = roi.normalized()
        val rect = Rect(
            left = safe.left * size.width,
            top = safe.top * size.height,
            right = safe.right * size.width,
            bottom = safe.bottom * size.height
        )

        // Darken outside ROI so user sees exact crop zone
        val roiPath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    rect = rect,
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            )
        }
        clipPath(roiPath, clipOp = ClipOp.Difference) {
            drawRect(Color(0x8A080A0F))
        }

        // Optional precision alignment grid inside ROI
        if (showGrid) {
            val midY = (rect.top + rect.bottom) / 2f
            val midX = (rect.left + rect.right) / 2f
            drawLine(
                color = Color(0x66FFFFFF),
                start = Offset(rect.left, midY),
                end = Offset(rect.right, midY),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = Color(0x44FFFFFF),
                start = Offset(midX, rect.top),
                end = Offset(midX, rect.bottom),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Main amber bounding border
        drawRoundRect(
            color = AmberPrimary,
            topLeft = rect.topLeft,
            size = Size(rect.width, rect.height),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )

        // Crisp L-brackets & corner drag handles
        val handleRadius = 6.dp.toPx()
        val bracketLen = 14.dp.toPx().coerceAtMost(rect.width * 0.28f).coerceAtMost(rect.height * 0.4f)
        val stroke = 3.5.dp.toPx()

        val corners = listOf(
            rect.topLeft to Pair(1f, 1f),
            rect.topRight to Pair(-1f, 1f),
            rect.bottomLeft to Pair(1f, -1f),
            rect.bottomRight to Pair(-1f, -1f)
        )
        for ((pt, dir) in corners) {
            drawLine(
                color = AmberLight,
                start = pt,
                end = Offset(pt.x + dir.first * bracketLen, pt.y),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = AmberLight,
                start = pt,
                end = Offset(pt.x, pt.y + dir.second * bracketLen),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = AmberPrimary,
                radius = handleRadius,
                center = pt
            )
            drawCircle(
                color = Color.White,
                radius = handleRadius * 0.45f,
                center = pt
            )
        }
    }
}

private fun Offset.distTo(other: Offset): Float {
    val dx = x - other.x
    val dy = y - other.y
    return kotlin.math.sqrt(dx * dx + dy * dy)
}
