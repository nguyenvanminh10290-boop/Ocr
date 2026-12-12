package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.editor.BlurOverlayConfig
import com.example.editor.CapCutTemplates
import com.example.editor.CueSlotFitCalculator
import com.example.editor.CustomTextItem
import com.example.editor.EditorCueItem
import com.example.editor.SubtitlePosition
import com.example.model.SubtitleRoi
import com.example.ocr.SrtFormatter
import com.example.tts.CueDubbingState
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class BlurBoxDragMode {
    NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
}

@Composable
fun StageBlurOverlayBox(
    blurConfig: BlurOverlayConfig,
    editable: Boolean,
    onRegionChange: (SubtitleRoi) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!blurConfig.enabled) return
    val currentConfig by rememberUpdatedState(blurConfig)
    val currentOnChange by rememberUpdatedState(onRegionChange)
    var dragMode by remember { mutableStateOf(BlurBoxDragMode.NONE) }

    val dragMod = if (editable) {
        Modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val r = currentConfig.region.normalized()
                    val left = r.left * w
                    val top = r.top * h
                    val right = r.right * w
                    val bottom = r.bottom * h
                    val hit = 28.dp.toPx()

                    dragMode = when {
                        hypotDist(offset, Offset(left, top)) <= hit -> BlurBoxDragMode.TOP_LEFT
                        hypotDist(offset, Offset(right, top)) <= hit -> BlurBoxDragMode.TOP_RIGHT
                        hypotDist(offset, Offset(left, bottom)) <= hit -> BlurBoxDragMode.BOTTOM_LEFT
                        hypotDist(offset, Offset(right, bottom)) <= hit -> BlurBoxDragMode.BOTTOM_RIGHT
                        offset.x in left..right && offset.y in top..bottom -> BlurBoxDragMode.MOVE
                        else -> BlurBoxDragMode.NONE
                    }
                },
                onDragEnd = { dragMode = BlurBoxDragMode.NONE },
                onDragCancel = { dragMode = BlurBoxDragMode.NONE },
                onDrag = { change, dragAmount ->
                    if (dragMode == BlurBoxDragMode.NONE) return@detectDragGestures
                    change.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val dx = dragAmount.x / w
                    val dy = dragAmount.y / h
                    val r = currentConfig.region.normalized()
                    val minW = 0.14f
                    val minH = 0.05f

                    val updated = when (dragMode) {
                        BlurBoxDragMode.MOVE -> {
                            val bw = r.right - r.left
                            val bh = r.bottom - r.top
                            val nl = (r.left + dx).coerceIn(0f, 1f - bw)
                            val nt = (r.top + dy).coerceIn(0f, 1f - bh)
                            SubtitleRoi(nl, nt, nl + bw, nt + bh)
                        }
                        BlurBoxDragMode.TOP_LEFT -> SubtitleRoi(
                            left = (r.left + dx).coerceIn(0f, r.right - minW),
                            top = (r.top + dy).coerceIn(0f, r.bottom - minH),
                            right = r.right,
                            bottom = r.bottom
                        )
                        BlurBoxDragMode.TOP_RIGHT -> SubtitleRoi(
                            left = r.left,
                            top = (r.top + dy).coerceIn(0f, r.bottom - minH),
                            right = (r.right + dx).coerceIn(r.left + minW, 1f),
                            bottom = r.bottom
                        )
                        BlurBoxDragMode.BOTTOM_LEFT -> SubtitleRoi(
                            left = (r.left + dx).coerceIn(0f, r.right - minW),
                            top = r.top,
                            right = r.right,
                            bottom = (r.bottom + dy).coerceIn(r.top + minH, 1f)
                        )
                        BlurBoxDragMode.BOTTOM_RIGHT -> SubtitleRoi(
                            left = r.left,
                            top = r.top,
                            right = (r.right + dx).coerceIn(r.left + minW, 1f),
                            bottom = (r.bottom + dy).coerceIn(r.top + minH, 1f)
                        )
                        BlurBoxDragMode.NONE -> r
                    }
                    currentOnChange(updated.normalized())
                }
            )
        }
    } else {
        Modifier
    }

    Canvas(modifier = modifier.then(dragMod)) {
        val r = blurConfig.region.normalized()
        val rect = Rect(
            left = r.left * size.width,
            top = r.top * size.height,
            right = r.right * size.width,
            bottom = r.bottom * size.height
        )
        val frostAlpha = (0.38f + blurConfig.intensity * 0.44f).coerceIn(0.25f, 0.85f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF1A1E28).copy(alpha = frostAlpha * 0.92f),
                    Color(0xFF2B3140).copy(alpha = frostAlpha),
                    Color(0xFF161A24).copy(alpha = frostAlpha * 0.92f)
                ),
                startY = rect.top,
                endY = rect.bottom
            ),
            topLeft = rect.topLeft,
            size = Size(rect.width, rect.height),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
        if (editable) {
            drawRoundRect(
                color = IndigoTertiary,
                topLeft = rect.topLeft,
                size = Size(rect.width, rect.height),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )
            val handleRadius = 5.5.dp.toPx()
            listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight).forEach { pt ->
                drawCircle(color = IndigoTertiary, radius = handleRadius, center = pt)
                drawCircle(color = Color.White, radius = handleRadius * 0.45f, center = pt)
            }
        }
    }
}

@Composable
fun StageCustomTextOverlayLayer(
    activeItems: List<CustomTextItem>,
    selectedCustomTextId: String?,
    fontFamily: FontFamily,
    editable: Boolean,
    onSelectCustomText: (String) -> Unit,
    onUpdateCustomTextPosition: (String, SubtitlePosition) -> Unit,
    modifier: Modifier = Modifier
) {
    if (activeItems.isEmpty()) return
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier.onSizeChanged { containerSize = it }
    ) {
        if (containerSize.width > 0 && containerSize.height > 0) {
            activeItems.forEach { item ->
                val isSelected = item.id == selectedCustomTextId
                val pos = item.position.normalized()
                var boxSize by remember(item.id) { mutableStateOf(IntSize.Zero) }
                val currentPos by rememberUpdatedState(pos)
                val currentOnUpdate by rememberUpdatedState(onUpdateCustomTextPosition)
                val template = remember(item.templateId) { CapCutTemplates.findById(item.templateId) }

                val scaledSp = (16f * pos.scaleFactor).coerceIn(10f, 34f)
                val anchorX = (pos.xFraction * containerSize.width).roundToInt()
                val anchorY = (pos.yFraction * containerSize.height).roundToInt()
                val maxX = (containerSize.width - boxSize.width).coerceAtLeast(0)
                val maxY = (containerSize.height - boxSize.height).coerceAtLeast(0)
                val offsetX = (anchorX - boxSize.width / 2).coerceIn(0, maxX)
                val offsetY = (anchorY - boxSize.height / 2).coerceIn(0, maxY)

                Box(
                    modifier = Modifier
                        .offset { IntOffset(offsetX, offsetY) }
                        .onSizeChanged { boxSize = it }
                        .then(
                            if (editable) {
                                Modifier
                                    .clickable { onSelectCustomText(item.id) }
                                    .pointerInput(item.id) {
                                        detectDragGestures(
                                            onDragStart = { onSelectCustomText(item.id) },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val w = containerSize.width.toFloat().coerceAtLeast(1f)
                                                val h = containerSize.height.toFloat().coerceAtLeast(1f)
                                                var nx = (currentPos.xFraction + dragAmount.x / w).coerceIn(0.08f, 0.92f)
                                                val ny = (currentPos.yFraction + dragAmount.y / h).coerceIn(0.08f, 0.92f)
                                                if (abs(nx - 0.5f) < 0.025f) nx = 0.5f
                                                currentOnUpdate(item.id, currentPos.copy(xFraction = nx, yFraction = ny))
                                            }
                                        )
                                    }
                            } else {
                                Modifier
                            }
                        )
                        .border(
                            width = if (isSelected && editable) 1.5.dp else 1.dp,
                            color = if (isSelected && editable) JadeSecondary else Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("stage_custom_text_${item.id}")
                ) {
                    StyledSubtitlePreviewText(
                        text = item.text,
                        template = template,
                        textColorOverrideArgb = item.customColorArgb,
                        fontFamily = fontFamily,
                        fontSizeSp = scaledSp
                    )
                }
            }
        }
    }
}

@Composable
fun CapCutMultiTrackTimeline(
    cues: List<EditorCueItem>,
    customTexts: List<CustomTextItem>,
    selectedCueIndex: Int,
    selectedCustomTextId: String?,
    playheadMsFlow: StateFlow<Long>,
    durationMs: Long,
    videoSpeed: Float,
    isMirrored: Boolean,
    autoFitVoiceToSlot: Boolean,
    timelineZoomScale: Float,
    failedCueCount: Int,
    isSynthesizingBatch: Boolean,
    onTimelineZoomChange: (Float) -> Unit,
    onSeekTo: (Long) -> Unit,
    onSelectCue: (Int) -> Unit,
    onUpdateCueTiming: (Int, Long, Long) -> Unit,
    onShiftCueTiming: (Int, Long) -> Unit,
    onSelectCustomText: (String) -> Unit,
    onRetryFailedCues: () -> Unit,
    onRetrySingleCue: (Int) -> Unit
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val textMeasurer = rememberTextMeasurer()

    val safeZoom = timelineZoomScale.coerceIn(0.75f, 4.0f)
    val safeVideoSpeed = videoSpeed.coerceIn(0.5f, 2.0f)
    val dpPerSecond = 56f * safeZoom
    val pxPerMs = with(density) { dpPerSecond.dp.toPx() / 1000f }
    // Stretch or compress every track in real output time so slowing video stretches subtitle slots visually
    val effectivePxPerMs = pxPerMs / safeVideoSpeed

    val effectiveDurationMs = remember(durationMs, cues, customTexts) {
        maxOf(
            durationMs,
            cues.maxOfOrNull { it.endMs } ?: 0L,
            customTexts.maxOfOrNull { it.endMs } ?: 0L,
            5_000L
        )
    }
    val effectiveOutputDurationMs = remember(effectiveDurationMs, safeVideoSpeed) {
        CueSlotFitCalculator.toOutputTimeMs(effectiveDurationMs, safeVideoSpeed).coerceAtLeast(5_000L)
    }
    val outputVideoDurationMs = remember(durationMs, safeVideoSpeed) {
        CueSlotFitCalculator.toOutputTimeMs(durationMs.coerceAtLeast(0L), safeVideoSpeed)
    }

    val fitResultsById = remember(cues, durationMs, safeVideoSpeed, autoFitVoiceToSlot) {
        CueSlotFitCalculator.computeSequenceFits(
            dubbedCues = cues,
            rawDurationsMs = cues.associate { it.id to it.audioDurationMs },
            videoDurationMs = durationMs,
            videoSpeed = safeVideoSpeed,
            autoFitVoiceToSlot = autoFitVoiceToSlot
        ).associateBy { it.cueId }
    }

    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var isActiveCueDragging by remember { mutableStateOf(false) }

    // Scroll playhead smoothly WITHOUT recomposing CapCutMultiTrackTimeline on every frame
    LaunchedEffect(playheadMsFlow, effectivePxPerMs, effectiveDurationMs) {
        playheadMsFlow.collect { posMs ->
            if (!scrollState.isScrollInProgress && !isActiveCueDragging) {
                val targetPx = (posMs.coerceIn(0L, effectiveDurationMs) * effectivePxPerMs).roundToInt()
                if (abs(scrollState.value - targetPx) > 2) {
                    isProgrammaticScroll = true
                    scrollState.scrollTo(targetPx)
                    isProgrammaticScroll = false
                }
            }
        }
    }

    // Scrub video playhead when user swipes the timeline
    LaunchedEffect(scrollState, effectivePxPerMs, effectiveDurationMs) {
        snapshotFlow { scrollState.value to scrollState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (scrollPx, inProgress) ->
                if (inProgress && !isProgrammaticScroll && !isActiveCueDragging && effectivePxPerMs > 0f) {
                    val targetMs = (scrollPx / effectivePxPerMs).roundToLong().coerceIn(0L, effectiveDurationMs)
                    onSeekTo(targetMs)
                }
            }
    }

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
            // Header + Zoom Controls + Failed Retry Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (abs(safeVideoSpeed - 1.0f) > 0.02f) {
                            "Timeline CapCut • Giãn ${formatTrackSpeed(safeVideoSpeed)}x"
                        } else {
                            "Timeline CapCut (Kéo mép trắng hoặc thu phóng)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val selectedCue = cues.getOrNull(selectedCueIndex)
                    val selectedFit = selectedCue?.let { fitResultsById[it.id] }
                    val cueMetaText = if (selectedCue != null) {
                        val outStartMs = CueSlotFitCalculator.toOutputTimeMs(selectedCue.startMs, safeVideoSpeed)
                        val outEndMs = CueSlotFitCalculator.toOutputTimeMs(selectedCue.endMs, safeVideoSpeed)
                        val slotSec = String.format(Locale.US, "%.1fs", (outEndMs - outStartMs) / 1000f)
                        val ttsSuffix = when {
                            selectedCue.audioDurationMs <= 0L -> ""
                            selectedFit?.shouldSkipPastVideoEnd == true -> " • Vượt cuối video"
                            selectedFit?.isHardTrimmed == true -> " • TTS ${formatSec(selectedCue.audioDurationMs)} -> nén & cắt nhẹ"
                            selectedFit?.isAutoAccelerated == true -> " • TTS ${formatSec(selectedCue.audioDurationMs)} -> khớp ${formatTrackSpeed(selectedFit.effectiveSpeed)}x"
                            else -> " • TTS ${formatSec(selectedCue.audioDurationMs)} (Vừa)"
                        }
                        "Câu #${selectedCue.index} ($slotSec): ${SrtFormatter.formatCompactTime(outStartMs)} → ${SrtFormatter.formatCompactTime(outEndMs)}$ttsSuffix"
                    } else {
                        "Vuốt thanh timeline để tua từng khung"
                    }
                    Text(
                        text = cueMetaText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (selectedFit?.isHardTrimmed == true || selectedFit?.shouldSkipPastVideoEnd == true) AmberLight else TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Zoom Controls (- / % / +)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioSurfaceElevated,
                        border = BorderStroke(1.dp, StudioOutline)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(width = 40.dp, height = 40.dp)
                                    .clickable { onTimelineZoomChange(safeZoom - 0.45f) }
                                    .testTag("timeline_zoom_out_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ZoomOut, contentDescription = "Thu nhỏ timeline", tint = TextPrimary, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "${(safeZoom * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = AmberLight,
                                modifier = Modifier
                                    .clickable {
                                        val next = when {
                                            safeZoom < 1.5f -> 1.75f
                                            safeZoom < 2.5f -> 2.8f
                                            else -> 1.0f
                                        }
                                        onTimelineZoomChange(next)
                                    }
                                    .padding(horizontal = 6.dp)
                                    .testTag("timeline_zoom_preset_chip")
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 40.dp, height = 40.dp)
                                    .clickable { onTimelineZoomChange(safeZoom + 0.45f) }
                                    .testTag("timeline_zoom_in_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ZoomIn, contentDescription = "Phóng to timeline", tint = TextPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (failedCueCount > 0) {
                        FilledTonalButton(
                            onClick = onRetryFailedCues,
                            enabled = !isSynthesizingBatch,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = RoseContainer,
                                contentColor = RoseError
                            ),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("timeline_retry_failed_cues_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Lồng lại $failedCueCount", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Proportional Scrollable Timeline with Centered White Playhead Needle
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBg)
                    .border(1.dp, StudioOutline, RoundedCornerShape(10.dp))
            ) {
                val halfViewportDp = maxWidth / 2
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val timelineWidthDp = with(density) { (effectiveDurationMs * effectivePxPerMs).toDp() }.coerceAtLeast(180.dp)
                val trackHeightTotal = if (customTexts.isNotEmpty()) 158.dp else 124.dp

                // Only compose cues visible in current scroll viewport (+/- 2s buffer) + selected cue
                val visibleWindowMs by remember(effectivePxPerMs, viewportWidthPx, effectiveDurationMs) {
                    derivedStateOf {
                        val halfPx = viewportWidthPx / 2f
                        val scrollPx = scrollState.value.toFloat()
                        val minMs = (((scrollPx - halfPx) / effectivePxPerMs).toLong() - 2_000L).coerceAtLeast(0L)
                        val maxMs = (((scrollPx + halfPx) / effectivePxPerMs).toLong() + 2_000L).coerceAtMost(effectiveDurationMs)
                        minMs..maxMs
                    }
                }
                val visibleOutputWindowMs by remember(pxPerMs, viewportWidthPx, effectiveOutputDurationMs) {
                    derivedStateOf {
                        val halfPx = viewportWidthPx / 2f
                        val scrollPx = scrollState.value.toFloat()
                        val minOut = (((scrollPx - halfPx) / pxPerMs).toLong() - 2_000L).coerceAtLeast(0L)
                        val maxOut = (((scrollPx + halfPx) / pxPerMs).toLong() + 2_000L).coerceAtMost(effectiveOutputDurationMs)
                        minOut..maxOut
                    }
                }

                val rulerLabelStyle = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = TextMuted
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeightTotal)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(scrollState, enabled = !isActiveCueDragging)
                            .testTag("capcut_proportional_timeline")
                    ) {
                        Spacer(modifier = Modifier.width(halfViewportDp))

                        Box(
                            modifier = Modifier
                                .width(timelineWidthDp)
                                .fillMaxHeight()
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Fast Canvas Time Ruler in output-playback seconds
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(24.dp)
                                        .pointerInput(effectiveDurationMs, effectivePxPerMs) {
                                            detectTapGestures { offset ->
                                                val clickedMs = (offset.x / effectivePxPerMs).roundToLong().coerceIn(0L, effectiveDurationMs)
                                                onSeekTo(clickedMs)
                                            }
                                        }
                                ) {
                                    val majorStepMs = when {
                                        dpPerSecond >= 150f -> 1_000L
                                        dpPerSecond >= 85f -> 2_000L
                                        else -> 4_000L
                                    }
                                    val minorStepMs = if (majorStepMs >= 2_000L) 1_000L else 500L

                                    val startTick = ((visibleOutputWindowMs.first / minorStepMs) * minorStepMs).coerceAtLeast(0L)
                                    val endTick = visibleOutputWindowMs.last.coerceAtMost(effectiveOutputDurationMs)
                                    var tOut = startTick
                                    while (tOut <= endTick) {
                                        val x = tOut * pxPerMs
                                        val isMajor = tOut % majorStepMs == 0L
                                        drawLine(
                                            color = if (isMajor) Color(0x99FFFFFF) else Color(0x44FFFFFF),
                                            start = Offset(x, size.height - if (isMajor) 10.dp.toPx() else 5.dp.toPx()),
                                            end = Offset(x, size.height),
                                            strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx()
                                        )
                                        if (isMajor) {
                                            val layout = textMeasurer.measure(
                                                text = SrtFormatter.formatCompactTime(tOut),
                                                style = rulerLabelStyle
                                            )
                                            drawText(
                                                textLayoutResult = layout,
                                                topLeft = Offset(x + 2.dp.toPx(), 1.dp.toPx())
                                            )
                                        }
                                        tOut += minorStepMs
                                    }
                                }

                                // Track V: Video Filmstrip Bar
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .padding(vertical = 2.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = listOf(Color(0xFF212636), Color(0xFF2B3246), Color(0xFF212636))
                                            )
                                        )
                                        .border(1.dp, StudioOutline, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val videoDurationSuffix = if (outputVideoDurationMs > 0L) {
                                            " (${SrtFormatter.formatCompactTime(outputVideoDurationMs)})"
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "V • Video gốc ${formatTrackSpeed(safeVideoSpeed)}x$videoDurationSuffix",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = TextSecondary
                                        )
                                        if (isMirrored) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = JadeContainer
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(Icons.Default.Flip, contentDescription = null, tint = JadeSecondary, modifier = Modifier.size(11.dp))
                                                    Text("Lật gương", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = JadeSecondary)
                                                }
                                            }
                                        }
                                    }
                                }

                                // Track T: Large 58dp Subtitle + Voiceover Blocks stretched with video speed
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(58.dp)
                                        .padding(vertical = 2.dp)
                                ) {
                                    cues.forEachIndexed { idx, cue ->
                                        val isSelected = idx == selectedCueIndex
                                        val intersects = cue.endMs >= visibleWindowMs.first && cue.startMs <= visibleWindowMs.last
                                        if (!isSelected && !intersects) return@forEachIndexed

                                        key(cue.id) {
                                            TimelineCueBlock(
                                                cue = cue,
                                                cueListIndex = idx,
                                                isSelected = isSelected,
                                                pxPerMs = effectivePxPerMs,
                                                fitResult = fitResultsById[cue.id],
                                                onSelectCue = onSelectCue,
                                                onUpdateCueTiming = onUpdateCueTiming,
                                                onShiftCueTiming = onShiftCueTiming,
                                                onDragActiveChanged = { active -> isActiveCueDragging = active }
                                            )
                                        }
                                    }
                                }

                                // Optional Track Chữ+: Custom Free-Form Text Overlays
                                if (customTexts.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(34.dp)
                                            .padding(vertical = 2.dp)
                                    ) {
                                        customTexts.forEach { custom ->
                                            val isCustomSelected = custom.id == selectedCustomTextId
                                            val intersects = custom.endMs >= visibleWindowMs.first && custom.startMs <= visibleWindowMs.last
                                            if (!isCustomSelected && !intersects) return@forEach

                                            key(custom.id) {
                                                val startDp = with(density) { (custom.startMs * effectivePxPerMs).toDp() }
                                                val widthDp = with(density) {
                                                    ((custom.endMs - custom.startMs).coerceAtLeast(300L) * effectivePxPerMs).toDp()
                                                }.coerceAtLeast(44.dp)

                                                Box(
                                                    modifier = Modifier
                                                        .offset(x = startDp)
                                                        .width(widthDp)
                                                        .fillMaxHeight()
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(if (isCustomSelected) JadeContainer else Color(0xFF28223D))
                                                        .border(
                                                            width = if (isCustomSelected) 1.5.dp else 1.dp,
                                                            color = if (isCustomSelected) JadeSecondary else IndigoTertiary,
                                                            shape = RoundedCornerShape(6.dp)
                                                        )
                                                        .clickable {
                                                            onSelectCustomText(custom.id)
                                                            onSeekTo(custom.startMs + 40L)
                                                        }
                                                        .padding(horizontal = 6.dp),
                                                    contentAlignment = Alignment.CenterStart
                                                ) {
                                                    Text(
                                                        text = "Aa ${custom.text}",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                        color = TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(halfViewportDp))
                    }

                    // Centered Fixed White Vertical Playhead Needle
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .size(width = 10.dp, height = 6.dp)
                            .background(Color.White, RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                    )
                }
            }

            // Quick Nudge Controls + Single Failed Retry Bar for Selected Cue (displays output times)
            val selectedCue = cues.getOrNull(selectedCueIndex)
            if (selectedCue != null) {
                val nudgeSourceStepMs = CueSlotFitCalculator.toSourceTimeMs(100L, safeVideoSpeed).coerceAtLeast(50L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CueTimingNudgePill(
                        label = "Đầu",
                        timeMs = CueSlotFitCalculator.toOutputTimeMs(selectedCue.startMs, safeVideoSpeed),
                        onMinus = { onUpdateCueTiming(selectedCueIndex, selectedCue.startMs - nudgeSourceStepMs, selectedCue.endMs) },
                        onPlus = { onUpdateCueTiming(selectedCueIndex, selectedCue.startMs + nudgeSourceStepMs, selectedCue.endMs) }
                    )
                    CueTimingNudgePill(
                        label = "Cuối",
                        timeMs = CueSlotFitCalculator.toOutputTimeMs(selectedCue.endMs, safeVideoSpeed),
                        onMinus = { onUpdateCueTiming(selectedCueIndex, selectedCue.startMs, selectedCue.endMs - nudgeSourceStepMs) },
                        onPlus = { onUpdateCueTiming(selectedCueIndex, selectedCue.startMs, selectedCue.endMs + nudgeSourceStepMs) }
                    )

                    if (selectedCue.dubbingState is CueDubbingState.Failed) {
                        FilledTonalButton(
                            onClick = { onRetrySingleCue(selectedCueIndex) },
                            enabled = !isSynthesizingBatch,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = RoseContainer,
                                contentColor = RoseError
                            ),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .testTag("timeline_retry_single_cue_button")
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Lồng lại câu #${selectedCue.index}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineCueBlock(
    cue: EditorCueItem,
    cueListIndex: Int,
    isSelected: Boolean,
    pxPerMs: Float,
    fitResult: com.example.editor.CueVoiceFitResult?,
    onSelectCue: (Int) -> Unit,
    onUpdateCueTiming: (Int, Long, Long) -> Unit,
    onShiftCueTiming: (Int, Long) -> Unit,
    onDragActiveChanged: (Boolean) -> Unit
) {
    val density = LocalDensity.current
    val currentCue by rememberUpdatedState(cue)
    val currentUpdateTiming by rememberUpdatedState(onUpdateCueTiming)
    val currentShiftTiming by rememberUpdatedState(onShiftCueTiming)
    val currentOnDragActive by rememberUpdatedState(onDragActiveChanged)

    // Stationary anchor while actively dragging so pointerInput never suffers local-coordinate bounce
    var isDraggingHandle by remember { mutableStateOf(false) }
    var anchorStartMs by remember { mutableLongStateOf(cue.startMs) }
    var anchorEndMs by remember { mutableLongStateOf(cue.endMs) }
    if (!isDraggingHandle) {
        anchorStartMs = cue.startMs
        anchorEndMs = cue.endMs
    }

    var dragOriginStartMs by remember { mutableLongStateOf(cue.startMs) }
    var dragOriginEndMs by remember { mutableLongStateOf(cue.endMs) }
    var dragTotalPx by remember { mutableFloatStateOf(0f) }

    val blockStartDp = with(density) { (cue.startMs * pxPerMs).toDp() }
    val blockWidthDp = with(density) {
        ((cue.endMs - cue.startMs).coerceAtLeast(250L) * pxPerMs).toDp()
    }.coerceAtLeast(48.dp)

    val anchorStartDp = with(density) { (anchorStartMs * pxPerMs).toDp() }
    val anchorWidthDp = with(density) {
        ((anchorEndMs - anchorStartMs).coerceAtLeast(250L) * pxPerMs).toDp()
    }.coerceAtLeast(48.dp)

    val bgColor = when {
        cue.dubbingState is CueDubbingState.Failed -> Color(0xFF9E2A38)
        fitResult?.isHardTrimmed == true -> Color(0xFFB55D06)
        isSelected -> Color(0xFFD48806)
        else -> Color(0xFF9B6407)
    }

    // 1. Visual Block (resizes smoothly at 60fps during drag)
    Box(
        modifier = Modifier
            .offset(x = blockStartDp)
            .width(blockWidthDp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) Color.White else Color(0x44FFFFFF),
                shape = RoundedCornerShape(8.dp)
            )
            .testTag("timeline_subtitle_block_${cue.index}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isSelected) 20.dp else 6.dp, vertical = 4.dp)
                .then(if (!isSelected) Modifier.clickable { onSelectCue(cueListIndex) } else Modifier),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val dotColor = when (cue.dubbingState) {
                    is CueDubbingState.Succeeded -> JadeSecondary
                    CueDubbingState.Processing, CueDubbingState.Queued -> AmberLight
                    is CueDubbingState.Failed -> Color(0xFFFFB3BC)
                    CueDubbingState.Idle -> Color(0x99FFFFFF)
                }
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = "#${cue.index}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    ),
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1
                )
                if (fitResult != null && cue.audioDurationMs > 0L) {
                    val statusBadge = when {
                        fitResult.shouldSkipPastVideoEnd -> "Hết"
                        fitResult.isHardTrimmed -> "Cắt"
                        fitResult.isAutoAccelerated -> "${formatTrackSpeed(fitResult.effectiveSpeed)}x"
                        else -> "Vừa"
                    }
                    val statusColor = when {
                        fitResult.shouldSkipPastVideoEnd || fitResult.isHardTrimmed -> Color(0xFFFFCDD2)
                        fitResult.isAutoAccelerated -> Color(0xFFFFF3CD)
                        else -> JadeSecondary
                    }
                    Text(
                        text = statusBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = statusColor,
                        maxLines = 1
                    )
                }
            }

            Text(
                text = cue.subtitleText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Visual TTS audio duration fill meter relative to slot capacity
            if (fitResult != null && cue.audioDurationMs > 0L && fitResult.availableSlotOutputMs > 0L) {
                val rawAtBaseMs = (cue.audioDurationMs.toFloat() / fitResult.baseSpeed.coerceAtLeast(0.5f))
                val fillRatio = (rawAtBaseMs / fitResult.availableSlotOutputMs.toFloat()).coerceIn(0.12f, 1.0f)
                val barColor = when {
                    fitResult.shouldSkipPastVideoEnd || fitResult.isHardTrimmed -> RoseError
                    fitResult.isAutoAccelerated -> AmberLight
                    else -> JadeSecondary
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fillRatio)
                            .fillMaxHeight()
                            .background(barColor)
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(3.5.dp))
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(16.dp)
                    .fillMaxHeight()
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(18.dp)
                        .background(Color(0xFF3A3D45), RoundedCornerShape(1.5.dp))
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(16.dp)
                    .fillMaxHeight()
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(18.dp)
                        .background(Color(0xFF3A3D45), RoundedCornerShape(1.5.dp))
                )
            }
        }
    }

    // 2. Stationary Hit-Box Overlay for Selected Cue (eliminates coordinate bounce while dragging)
    if (isSelected) {
        Box(
            modifier = Modifier
                .offset(x = anchorStartDp - 8.dp)
                .width(anchorWidthDp + 16.dp)
                .fillMaxHeight()
        ) {
            // Left handle hit box
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(28.dp)
                    .fillMaxHeight()
                    .pointerInput(cue.id, pxPerMs) {
                        detectDragGestures(
                            onDragStart = {
                                isDraggingHandle = true
                                currentOnDragActive(true)
                                dragOriginStartMs = currentCue.startMs
                                dragOriginEndMs = currentCue.endMs
                                dragTotalPx = 0f
                            },
                            onDragEnd = {
                                isDraggingHandle = false
                                currentOnDragActive(false)
                            },
                            onDragCancel = {
                                isDraggingHandle = false
                                currentOnDragActive(false)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragTotalPx += dragAmount.x
                                val deltaMs = (dragTotalPx / pxPerMs).roundToLong()
                                currentUpdateTiming(cueListIndex, dragOriginStartMs + deltaMs, dragOriginEndMs)
                            }
                        )
                    }
                    .testTag("timeline_left_trim_${cue.index}")
            )

            // Center body move hit box
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width((anchorWidthDp - 24.dp).coerceAtLeast(12.dp))
                    .fillMaxHeight()
                    .clickable { onSelectCue(cueListIndex) }
                    .pointerInput(cue.id, pxPerMs) {
                        var lastAppliedDeltaMs = 0L
                        detectDragGestures(
                            onDragStart = {
                                isDraggingHandle = true
                                currentOnDragActive(true)
                                dragTotalPx = 0f
                                lastAppliedDeltaMs = 0L
                            },
                            onDragEnd = {
                                isDraggingHandle = false
                                currentOnDragActive(false)
                            },
                            onDragCancel = {
                                isDraggingHandle = false
                                currentOnDragActive(false)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragTotalPx += dragAmount.x
                                val totalDeltaMs = (dragTotalPx / pxPerMs).roundToLong()
                                val stepDelta = totalDeltaMs - lastAppliedDeltaMs
                                if (abs(stepDelta) >= 20L) {
                                    lastAppliedDeltaMs = totalDeltaMs
                                    currentShiftTiming(cueListIndex, stepDelta)
                                }
                            }
                        )
                    }
            )

            // Right handle hit box
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(28.dp)
                    .fillMaxHeight()
                    .pointerInput(cue.id, pxPerMs) {
                        detectDragGestures(
                            onDragStart = {
                                isDraggingHandle = true
                                currentOnDragActive(true)
                                dragOriginStartMs = currentCue.startMs
                                dragOriginEndMs = currentCue.endMs
                                dragTotalPx = 0f
                            },
                            onDragEnd = {
                                isDraggingHandle = false
                                currentOnDragActive(false)
                            },
                            onDragCancel = {
                                isDraggingHandle = false
                                currentOnDragActive(false)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragTotalPx += dragAmount.x
                                val deltaMs = (dragTotalPx / pxPerMs).roundToLong()
                                currentUpdateTiming(cueListIndex, dragOriginStartMs, dragOriginEndMs + deltaMs)
                            }
                        )
                    }
                    .testTag("timeline_right_trim_${cue.index}")
            )
        }
    }
}

@Composable
private fun CueTimingNudgePill(
    label: String,
    timeMs: Long,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioOutline)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = "$label ${SrtFormatter.formatCompactTime(timeMs)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = AmberLight,
                modifier = Modifier.padding(end = 4.dp)
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioSurfaceHighlight)
                    .clickable(onClick = onMinus),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Giảm 0.1s", tint = TextPrimary, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioSurfaceHighlight)
                    .clickable(onClick = onPlus),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Add, contentDescription = "Tăng 0.1s", tint = TextPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private fun hypotDist(a: Offset, b: Offset): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    return kotlin.math.sqrt(dx * dx + dy * dy)
}

private fun formatTrackSpeed(speed: Float): String {
    val raw = String.format(Locale.US, "%.2f", speed)
    return raw.trimEnd('0').trimEnd('.')
}

private fun formatSec(ms: Long): String {
    return String.format(Locale.US, "%.1fs", ms / 1000f)
}
