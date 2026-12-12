package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.HanSubDatabase
import com.example.data.SubtitleProjectRepository
import com.example.editor.BlurOverlayConfig
import com.example.editor.CapCutTemplates
import com.example.editor.CueSlotFitCalculator
import com.example.editor.CustomTextItem
import com.example.editor.EditorCueItem
import com.example.editor.EditorFontItem
import com.example.editor.EditorToolTab
import com.example.editor.FontLibraryManager
import com.example.editor.SubtitleAlign
import com.example.editor.SubtitlePosition
import com.example.editor.SubtitleStyleTemplate
import com.example.editor.VideoExportState
import com.example.editor.VideoExporter
import com.example.editor.VoiceApplyScope
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.example.tts.BackendTtsRepository
import com.example.tts.BackendUrlValidator
import com.example.tts.CueDubbingState
import com.example.tts.SrtDubbingParser
import com.example.tts.TtsJobStatus
import com.example.tts.TtsRepository
import com.example.tts.VoiceOption
import com.example.tts.VoicesLoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class VideoEditorUiState(
    val videoUri: Uri? = null,
    val videoTitle: String = "",
    val durationMs: Long = 0L,
    val videoAspectRatio: Float = 9f / 16f,
    val currentPositionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val playbackError: String? = null,
    val cues: List<EditorCueItem> = emptyList(),
    val selectedCueIndex: Int = 0,
    val activeToolTab: EditorToolTab = EditorToolTab.SUBTITLE_POSITION,
    val subtitlePosition: SubtitlePosition = SubtitlePosition.BottomStandard,
    val selectedTemplate: SubtitleStyleTemplate = CapCutTemplates.DEFAULT,
    val customTextColorArgb: Int? = null,
    val fonts: List<EditorFontItem> = FontLibraryManager.builtInFonts,
    val selectedFontId: String = FontLibraryManager.builtInFonts.first().id,
    val blurConfig: BlurOverlayConfig = BlurOverlayConfig(),
    val hasCustomBlurRegion: Boolean = false,
    val customTexts: List<CustomTextItem> = emptyList(),
    val selectedCustomTextId: String? = null,
    val videoSpeed: Float = 1.0f,
    val isMirrored: Boolean = false,
    val autoFitVoiceToSlot: Boolean = true,
    val timelineZoomScale: Float = 1.75f,
    val voicesState: VoicesLoadState = VoicesLoadState.Loading,
    val globalVoiceId: String? = null,
    val voiceApplyScope: VoiceApplyScope = VoiceApplyScope.SELECTED_CUE,
    val globalSpeechSpeed: Float = 1.0f,
    val concurrencyThreads: Int = 2,
    val isSynthesizingBatch: Boolean = false,
    val batchCompleted: Int = 0,
    val batchTotal: Int = 0,
    val originalAudioVolume: Float = 0.0f,
    val dubbingAudioVolume: Float = 1.0f,
    val voiceoverSyncEnabled: Boolean = true,
    val exportState: VideoExportState = VideoExportState.Idle,
    val snackbarMessage: String? = null
) {
    val selectedCue: EditorCueItem?
        get() = cues.getOrNull(selectedCueIndex)

    val activeTimelineCue: EditorCueItem?
        get() = cues.firstOrNull { cue ->
            currentPositionMs in cue.startMs..cue.endMs
        }

    val selectedFont: EditorFontItem
        get() = fonts.firstOrNull { it.id == selectedFontId }
            ?: fonts.firstOrNull()
            ?: FontLibraryManager.builtInFonts.first()

    val availableVoices: List<VoiceOption>
        get() = (voicesState as? VoicesLoadState.Loaded)?.voices.orEmpty()

    val globalVoiceName: String?
        get() = availableVoices.firstOrNull { it.id == globalVoiceId }?.name

    val synthesizedCueCount: Int
        get() = cues.count { it.dubbingState is CueDubbingState.Succeeded }

    val failedCueCount: Int
        get() = cues.count { it.dubbingState is CueDubbingState.Failed }

    val pendingOrFailedCueCount: Int
        get() = cues.count { it.dubbingState is CueDubbingState.Failed || it.dubbingState is CueDubbingState.Idle }

    val selectedCustomText: CustomTextItem?
        get() = customTexts.firstOrNull { it.id == selectedCustomTextId } ?: customTexts.firstOrNull()

    val activeCustomTextsAtPlayhead: List<CustomTextItem>
        get() = customTexts.filter { currentPositionMs in it.startMs..it.endMs && it.text.isNotBlank() }

    val isExporting: Boolean
        get() = exportState is VideoExportState.Preparing || exportState is VideoExportState.Exporting
}

class VideoEditorCoordinator(
    private val scope: CoroutineScope,
    private val ttsRepository: TtsRepository,
    private val pollingConfig: TtsPollingConfig = TtsPollingConfig(),
    private val cacheDirProvider: () -> File? = { null },
    private val audioDurationProvider: suspend (File) -> Long = { 0L },
    private val onPlayCueClip: (audioSource: String, speed: Float) -> Unit = { _, _ -> },
    private val onUpdateDubbingPlaybackSpeed: (speed: Float) -> Unit = {},
    private val onUpdateVideoPlaybackSpeed: (speed: Float) -> Unit = {}
) {
    private val _uiState = MutableStateFlow(VideoEditorUiState())
    val uiState: StateFlow<VideoEditorUiState> = _uiState.asStateFlow()

    private var voicesJob: Job? = null
    private var batchJob: Job? = null

    fun setInitialFonts(allFonts: List<EditorFontItem>) {
        if (allFonts.isEmpty()) return
        _uiState.update { state ->
            val currentStillExists = allFonts.any { it.id == state.selectedFontId }
            state.copy(
                fonts = allFonts,
                selectedFontId = if (currentStillExists) state.selectedFontId else allFonts.first().id
            )
        }
    }

    fun registerImportedFont(newFont: EditorFontItem) {
        _uiState.update { state ->
            val updatedList = listOf(newFont) + state.fonts.filterNot { it.id == newFont.id }
            state.copy(
                fonts = updatedList,
                selectedFontId = newFont.id,
                snackbarMessage = "Đã thêm font '${newFont.displayName}' vào thư viện!"
            )
        }
    }

    fun removeCustomFont(font: EditorFontItem) {
        _uiState.update { state ->
            val updatedList = state.fonts.filterNot { it.id == font.id }
            val nextFontId = if (state.selectedFontId == font.id) {
                updatedList.firstOrNull()?.id ?: FontLibraryManager.builtInFonts.first().id
            } else {
                state.selectedFontId
            }
            state.copy(
                fonts = updatedList.ifEmpty { FontLibraryManager.builtInFonts },
                selectedFontId = nextFontId,
                snackbarMessage = "Đã xóa font '${font.displayName}'."
            )
        }
    }

    fun syncFromStudio(
        videoUri: Uri?,
        videoTitle: String,
        durationMs: Long,
        aspectRatio: Float,
        studioCues: List<SubtitleCue>,
        studioRoi: SubtitleRoi? = null
    ) {
        val currentState = _uiState.value
        val existingById = currentState.cues.associateBy { it.id }
        val defaultVoiceId = currentState.globalVoiceId
        val defaultVoiceName = currentState.globalVoiceName
        val defaultSpeed = currentState.globalSpeechSpeed

        val mappedCues = studioCues.mapIndexed { idx, cue ->
            val prev = existingById[cue.id]
            val subtitleText = cue.translatedText.ifBlank { cue.text }
            if (prev != null) {
                val textChanged = prev.subtitleText != subtitleText
                prev.copy(
                    index = idx + 1,
                    startMs = cue.startMs,
                    endMs = cue.endMs,
                    sourceText = cue.text,
                    subtitleText = subtitleText,
                    dubbingState = if (textChanged) CueDubbingState.Idle else prev.dubbingState,
                    audioUrl = if (textChanged) null else prev.audioUrl,
                    localAudioPath = if (textChanged) null else prev.localAudioPath,
                    audioDurationMs = if (textChanged) 0L else prev.audioDurationMs
                )
            } else {
                EditorCueItem.fromSubtitleCue(
                    cue = cue.copy(index = idx + 1),
                    defaultVoiceId = defaultVoiceId,
                    defaultVoiceName = defaultVoiceName,
                    defaultSpeed = defaultSpeed
                )
            }
        }

        _uiState.update { state ->
            val safeIdx = if (mappedCues.isEmpty()) 0 else state.selectedCueIndex.coerceIn(0, mappedCues.lastIndex)
            val nextBlurConfig = if (studioRoi != null && !state.hasCustomBlurRegion) {
                state.blurConfig.copy(region = studioRoi.normalized())
            } else {
                state.blurConfig
            }
            state.copy(
                videoUri = videoUri ?: state.videoUri,
                videoTitle = videoTitle.ifBlank { state.videoTitle },
                durationMs = if (durationMs > 0L) durationMs else state.durationMs,
                videoAspectRatio = if (aspectRatio > 0f) aspectRatio else state.videoAspectRatio,
                cues = mappedCues,
                selectedCueIndex = safeIdx,
                blurConfig = nextBlurConfig
            )
        }
    }

    fun loadSrtCues(cues: List<EditorCueItem>, sourceLabel: String) {
        if (_uiState.value.isSynthesizingBatch) return
        val defaultVoiceId = _uiState.value.globalVoiceId
        val defaultVoiceName = _uiState.value.globalVoiceName
        val defaultSpeed = _uiState.value.globalSpeechSpeed

        val normalized = cues.mapIndexed { idx, item ->
            item.copy(
                index = idx + 1,
                voiceId = item.voiceId ?: defaultVoiceId,
                voiceName = item.voiceName ?: defaultVoiceName,
                speechSpeed = defaultSpeed
            )
        }
        _uiState.update {
            it.copy(
                cues = normalized,
                selectedCueIndex = 0,
                snackbarMessage = "Đã nạp ${normalized.size} câu phụ đề từ $sourceLabel."
            )
        }
    }

    fun selectToolTab(tab: EditorToolTab) {
        _uiState.update { it.copy(activeToolTab = tab) }
    }

    fun selectCueIndex(index: Int) {
        _uiState.update { state ->
            if (index !in state.cues.indices) return@update state
            state.copy(selectedCueIndex = index)
        }
    }

    fun updateCueText(cueIndex: Int, newText: String) {
        _uiState.update { state ->
            if (cueIndex !in state.cues.indices) return@update state
            val mutable = state.cues.toMutableList()
            val prev = mutable[cueIndex]
            mutable[cueIndex] = prev.copy(
                subtitleText = newText,
                dubbingState = if (newText.trim() != prev.subtitleText.trim()) CueDubbingState.Idle else prev.dubbingState,
                audioUrl = if (newText.trim() != prev.subtitleText.trim()) null else prev.audioUrl,
                localAudioPath = if (newText.trim() != prev.subtitleText.trim()) null else prev.localAudioPath,
                audioDurationMs = if (newText.trim() != prev.subtitleText.trim()) 0L else prev.audioDurationMs
            )
            state.copy(cues = mutable)
        }
    }

    fun updateCueTiming(cueIndex: Int, newStartMs: Long, newEndMs: Long) {
        _uiState.update { state ->
            val target = state.cues.getOrNull(cueIndex) ?: return@update state
            val minDurationMs = 250L
            val timelineMaxMs = if (state.durationMs > 0L) {
                state.durationMs.coerceAtLeast(minDurationMs)
            } else {
                maxOf(newEndMs, state.cues.maxOfOrNull { it.endMs } ?: 60_000L, 60_000L)
            }

            val prevEnd = if (cueIndex > 0 && state.cues[cueIndex - 1].endMs <= target.startMs) {
                state.cues[cueIndex - 1].endMs
            } else {
                0L
            }
            val nextStart = if (cueIndex < state.cues.lastIndex && state.cues[cueIndex + 1].startMs >= target.endMs) {
                state.cues[cueIndex + 1].startMs.coerceAtMost(timelineMaxMs)
            } else {
                timelineMaxMs
            }

            val boundMin = prevEnd.coerceIn(0L, timelineMaxMs)
            val boundMax = nextStart.coerceAtLeast(boundMin + minDurationMs)

            var clampedStart = newStartMs.coerceIn(boundMin, (boundMax - minDurationMs).coerceAtLeast(boundMin))
            var clampedEnd = newEndMs.coerceIn((clampedStart + minDurationMs).coerceAtMost(boundMax), boundMax)
            if (clampedEnd - clampedStart < minDurationMs) {
                clampedStart = (clampedEnd - minDurationMs).coerceAtLeast(boundMin)
                clampedEnd = (clampedStart + minDurationMs).coerceAtMost(boundMax)
            }

            val mutable = state.cues.toMutableList()
            mutable[cueIndex] = target.copy(startMs = clampedStart, endMs = clampedEnd)
            state.copy(cues = mutable)
        }
    }

    fun shiftCueTiming(cueIndex: Int, deltaMs: Long) {
        val state = _uiState.value
        val target = state.cues.getOrNull(cueIndex) ?: return
        val cueDuration = (target.endMs - target.startMs).coerceAtLeast(250L)
        val timelineMaxMs = if (state.durationMs > 0L) {
            state.durationMs.coerceAtLeast(cueDuration)
        } else {
            maxOf(target.endMs + deltaMs, state.cues.maxOfOrNull { it.endMs } ?: 60_000L, 60_000L)
        }
        val boundMin = if (cueIndex > 0 && state.cues[cueIndex - 1].endMs <= target.startMs) {
            state.cues[cueIndex - 1].endMs
        } else {
            0L
        }
        val boundMax = if (cueIndex < state.cues.lastIndex && state.cues[cueIndex + 1].startMs >= target.endMs) {
            state.cues[cueIndex + 1].startMs.coerceAtMost(timelineMaxMs)
        } else {
            timelineMaxMs
        }
        val maxStart = (boundMax - cueDuration).coerceAtLeast(boundMin)
        val nextStart = (target.startMs + deltaMs).coerceIn(boundMin, maxStart)
        val nextEnd = (nextStart + cueDuration).coerceAtMost(boundMax)
        updateCueTiming(cueIndex, nextStart, nextEnd)
    }

    fun updateSubtitlePosition(position: SubtitlePosition) {
        _uiState.update { it.copy(subtitlePosition = position.normalized()) }
    }

    fun updateSubtitleScale(scale: Float) {
        _uiState.update {
            it.copy(subtitlePosition = it.subtitlePosition.copy(scaleFactor = scale).normalized())
        }
    }

    fun updateSubtitleAlign(align: SubtitleAlign) {
        _uiState.update {
            it.copy(subtitlePosition = it.subtitlePosition.copy(align = align))
        }
    }

    fun setBlurEnabled(enabled: Boolean) {
        _uiState.update {
            it.copy(blurConfig = it.blurConfig.copy(enabled = enabled).normalized())
        }
    }

    fun updateBlurRegion(region: SubtitleRoi) {
        _uiState.update {
            it.copy(
                blurConfig = it.blurConfig.copy(region = region).normalized(),
                hasCustomBlurRegion = true
            )
        }
    }

    fun setBlurIntensity(intensity: Float) {
        _uiState.update {
            it.copy(blurConfig = it.blurConfig.copy(intensity = intensity).normalized())
        }
    }

    fun resetBlurRegionToStudio(studioRoi: SubtitleRoi?) {
        val targetRoi = (studioRoi ?: SubtitleRoi.BottomStandard).normalized()
        _uiState.update {
            it.copy(
                blurConfig = it.blurConfig.copy(region = targetRoi).normalized(),
                hasCustomBlurRegion = false,
                snackbarMessage = "Đã đặt khung làm mờ khớp với vùng OCR gốc."
            )
        }
    }

    fun addCustomText(
        text: String,
        startMs: Long,
        endMs: Long,
        position: SubtitlePosition = SubtitlePosition.TopCaption,
        templateId: String = _uiState.value.selectedTemplate.id,
        customColorArgb: Int? = null
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Hãy nhập nội dung chữ trước khi thêm.") }
            return
        }
        val state = _uiState.value
        val maxDur = state.durationMs.takeIf { it > 0L } ?: maxOf(endMs, 60_000L)
        val safeStart = startMs.coerceIn(0L, (maxDur - 300L).coerceAtLeast(0L))
        val safeEnd = endMs.coerceIn(safeStart + 300L, maxDur.coerceAtLeast(safeStart + 300L))
        val item = CustomTextItem(
            id = "txt_${UUID.randomUUID().toString().take(8)}",
            text = cleaned,
            startMs = safeStart,
            endMs = safeEnd,
            position = position.normalized(),
            templateId = templateId,
            customColorArgb = customColorArgb
        )
        _uiState.update {
            it.copy(
                customTexts = it.customTexts + item,
                selectedCustomTextId = item.id,
                snackbarMessage = "Đã thêm chữ tùy ý lên video!"
            )
        }
    }

    fun updateCustomText(
        id: String,
        text: String? = null,
        startMs: Long? = null,
        endMs: Long? = null,
        position: SubtitlePosition? = null,
        templateId: String? = null,
        customColorArgb: Int? = null,
        clearCustomColor: Boolean = false
    ) {
        _uiState.update { state ->
            val maxDur = state.durationMs.takeIf { it > 0L } ?: 3_600_000L
            val updated = state.customTexts.map { item ->
                if (item.id != id) {
                    item
                } else {
                    val nextStart = (startMs ?: item.startMs).coerceIn(0L, (maxDur - 300L).coerceAtLeast(0L))
                    val nextEnd = (endMs ?: item.endMs).coerceIn(nextStart + 300L, maxDur.coerceAtLeast(nextStart + 300L))
                    item.copy(
                        text = text ?: item.text,
                        startMs = nextStart,
                        endMs = nextEnd,
                        position = (position ?: item.position).normalized(),
                        templateId = templateId ?: item.templateId,
                        customColorArgb = if (clearCustomColor) null else (customColorArgb ?: item.customColorArgb)
                    )
                }
            }
            state.copy(customTexts = updated)
        }
    }

    fun updateSelectedCustomTextPosition(position: SubtitlePosition) {
        val targetId = _uiState.value.selectedCustomText?.id ?: return
        updateCustomText(id = targetId, position = position)
    }

    fun selectCustomText(id: String?) {
        _uiState.update { it.copy(selectedCustomTextId = id) }
    }

    fun deleteCustomText(id: String) {
        _uiState.update { state ->
            val remaining = state.customTexts.filterNot { it.id == id }
            val nextSel = if (state.selectedCustomTextId == id) remaining.firstOrNull()?.id else state.selectedCustomTextId
            state.copy(
                customTexts = remaining,
                selectedCustomTextId = nextSel,
                snackbarMessage = "Đã xóa lớp chữ tùy ý."
            )
        }
    }

    fun setVideoSpeed(speed: Float) {
        val snapped = ((speed.coerceIn(0.5f, 2.0f) * 20f).roundToInt() / 20f)
        _uiState.update { it.copy(videoSpeed = snapped) }
        onUpdateVideoPlaybackSpeed(snapped)
    }

    fun setMirrored(mirrored: Boolean) {
        _uiState.update { it.copy(isMirrored = mirrored) }
    }

    fun toggleMirror() {
        _uiState.update { it.copy(isMirrored = !it.isMirrored) }
    }

    fun setAutoFitVoiceToSlot(enabled: Boolean) {
        _uiState.update { it.copy(autoFitVoiceToSlot = enabled) }
    }

    fun setTimelineZoomScale(scale: Float) {
        val clamped = ((scale.coerceIn(0.75f, 4.0f) * 20f).roundToInt() / 20f)
        _uiState.update { it.copy(timelineZoomScale = clamped) }
    }

    fun selectFont(fontId: String) {
        _uiState.update { it.copy(selectedFontId = fontId) }
    }

    fun selectTemplate(template: SubtitleStyleTemplate) {
        _uiState.update {
            it.copy(
                selectedTemplate = template,
                customTextColorArgb = null
            )
        }
    }

    fun setCustomTextColor(colorArgb: Int?) {
        _uiState.update { it.copy(customTextColorArgb = colorArgb) }
    }

    fun setVoiceApplyScope(scopeMode: VoiceApplyScope) {
        _uiState.update { it.copy(voiceApplyScope = scopeMode) }
    }

    fun setConcurrencyThreads(threads: Int) {
        if (_uiState.value.isSynthesizingBatch) return
        _uiState.update { it.copy(concurrencyThreads = threads.coerceIn(1, 5)) }
    }

    fun loadVoices(forceRefresh: Boolean = false) {
        if (!forceRefresh && _uiState.value.voicesState is VoicesLoadState.Loaded) return
        voicesJob?.cancel()
        voicesJob = scope.launch {
            _uiState.update { it.copy(voicesState = VoicesLoadState.Loading) }
            ttsRepository.fetchVoices("vi-VN")
                .onSuccess { voices ->
                    _uiState.update { state ->
                        val nextGlobalId = state.globalVoiceId
                            ?.takeIf { id -> voices.any { it.id == id } }
                            ?: voices.firstOrNull()?.id
                        val nextGlobalName = voices.firstOrNull { it.id == nextGlobalId }?.name
                        val updatedCues = state.cues.map { cue ->
                            if (cue.voiceId.isNullOrBlank()) {
                                cue.copy(voiceId = nextGlobalId, voiceName = nextGlobalName)
                            } else {
                                cue
                            }
                        }
                        state.copy(
                            voicesState = VoicesLoadState.Loaded(voices),
                            globalVoiceId = nextGlobalId,
                            cues = updatedCues
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            voicesState = VoicesLoadState.Error(
                                err.message ?: "Không thể tải danh sách giọng đọc."
                            )
                        )
                    }
                }
        }
    }

    fun assignVoice(voice: VoiceOption, scopeOverride: VoiceApplyScope? = null) {
        val state = _uiState.value
        val activeScope = scopeOverride ?: state.voiceApplyScope
        when (activeScope) {
            VoiceApplyScope.ALL_CUES -> {
                _uiState.update { current ->
                    val updatedCues = current.cues.map { cue ->
                        val voiceChanged = cue.voiceId != voice.id
                        cue.copy(
                            voiceId = voice.id,
                            voiceName = voice.name,
                            dubbingState = if (voiceChanged) CueDubbingState.Idle else cue.dubbingState,
                            audioUrl = if (voiceChanged) null else cue.audioUrl,
                            localAudioPath = if (voiceChanged) null else cue.localAudioPath,
                            audioDurationMs = if (voiceChanged) 0L else cue.audioDurationMs
                        )
                    }
                    current.copy(
                        globalVoiceId = voice.id,
                        cues = updatedCues,
                        snackbarMessage = "Đã đặt giọng '${voice.name}' cho tất cả ${updatedCues.size} câu."
                    )
                }
            }

            VoiceApplyScope.SELECTED_CUE -> {
                _uiState.update { current ->
                    val idx = current.selectedCueIndex
                    if (idx !in current.cues.indices) {
                        return@update current.copy(globalVoiceId = voice.id)
                    }
                    val mutable = current.cues.toMutableList()
                    val prev = mutable[idx]
                    val voiceChanged = prev.voiceId != voice.id
                    mutable[idx] = prev.copy(
                        voiceId = voice.id,
                        voiceName = voice.name,
                        dubbingState = if (voiceChanged) CueDubbingState.Idle else prev.dubbingState,
                        audioUrl = if (voiceChanged) null else prev.audioUrl,
                        localAudioPath = if (voiceChanged) null else prev.localAudioPath,
                        audioDurationMs = if (voiceChanged) 0L else prev.audioDurationMs
                    )
                    current.copy(
                        cues = mutable,
                        snackbarMessage = "Đã chọn giọng '${voice.name}' cho câu #${prev.index}."
                    )
                }
            }
        }
    }

    fun applySelectedCueVoiceToAll() {
        val state = _uiState.value
        val cue = state.selectedCue ?: return
        val voiceId = cue.voiceId ?: state.globalVoiceId ?: return
        val voiceName = cue.voiceName ?: state.globalVoiceName ?: voiceId
        assignVoice(
            VoiceOption(id = voiceId, name = voiceName, language = "vi-VN"),
            scopeOverride = VoiceApplyScope.ALL_CUES
        )
    }

    fun assignSpeed(speed: Float, scopeOverride: VoiceApplyScope? = null) {
        val snapped = ((speed.coerceIn(0.75f, 1.6f) * 20f).roundToInt() / 20f)
        val state = _uiState.value
        val activeScope = scopeOverride ?: state.voiceApplyScope
        when (activeScope) {
            VoiceApplyScope.ALL_CUES -> {
                _uiState.update { current ->
                    val updatedCues = current.cues.map { it.copy(speechSpeed = snapped) }
                    current.copy(
                        globalSpeechSpeed = snapped,
                        cues = updatedCues
                    )
                }
                onUpdateDubbingPlaybackSpeed(snapped)
            }

            VoiceApplyScope.SELECTED_CUE -> {
                _uiState.update { current ->
                    val idx = current.selectedCueIndex
                    if (idx !in current.cues.indices) {
                        return@update current.copy(globalSpeechSpeed = snapped)
                    }
                    val mutable = current.cues.toMutableList()
                    mutable[idx] = mutable[idx].copy(speechSpeed = snapped)
                    current.copy(cues = mutable)
                }
                val activeCue = _uiState.value.activeTimelineCue
                val selected = _uiState.value.selectedCue
                if (activeCue != null && selected != null && activeCue.id == selected.id) {
                    onUpdateDubbingPlaybackSpeed(snapped)
                }
            }
        }
    }

    fun applySelectedCueSpeedToAll() {
        val selected = _uiState.value.selectedCue ?: return
        assignSpeed(selected.speechSpeed, scopeOverride = VoiceApplyScope.ALL_CUES)
        _uiState.update {
            it.copy(snackbarMessage = "Đã đặt tốc độ ${formatSpeed(selected.speechSpeed)}x cho tất cả các câu.")
        }
    }

    fun synthesizeSelectedCue() {
        retrySingleCue(_uiState.value.selectedCueIndex, autoPlayOnSuccess = true)
    }

    fun retrySingleCue(cueIndex: Int, autoPlayOnSuccess: Boolean = true) {
        val state = _uiState.value
        if (state.isSynthesizingBatch) return
        val cue = state.cues.getOrNull(cueIndex) ?: return
        val voiceId = cue.voiceId ?: state.globalVoiceId ?: state.availableVoices.firstOrNull()?.id
        if (voiceId.isNullOrBlank()) {
            _uiState.update {
                it.copy(snackbarMessage = "Vui lòng chọn giọng đọc trước khi tạo audio.")
            }
            return
        }
        if (cue.subtitleText.isBlank()) {
            _uiState.update {
                it.copy(snackbarMessage = "Câu #${cue.index} đang trống nội dung.")
            }
            return
        }

        batchJob?.cancel()
        batchJob = scope.launch {
            _uiState.update {
                it.copy(
                    selectedCueIndex = cueIndex,
                    isSynthesizingBatch = true,
                    batchCompleted = 0,
                    batchTotal = 1
                )
            }
            synthesizeCueInternal(cueIndex, voiceId, cue.speechSpeed)
            val refreshed = _uiState.value.cues.getOrNull(cueIndex)
            val succeeded = refreshed?.dubbingState is CueDubbingState.Succeeded
            _uiState.update {
                it.copy(
                    isSynthesizingBatch = false,
                    batchCompleted = 1,
                    batchTotal = 1,
                    snackbarMessage = if (succeeded) {
                        "Đã lồng tiếng lại xong câu #${cue.index}!"
                    } else {
                        val err = (refreshed?.dubbingState as? CueDubbingState.Failed)?.message
                        err ?: "Lồng tiếng lại câu #${cue.index} thất bại."
                    }
                )
            }
            val src = refreshed?.localAudioPath ?: refreshed?.audioUrl
            if (autoPlayOnSuccess && succeeded && src != null) {
                onPlayCueClip(src, refreshed.speechSpeed)
            }
        }
    }

    fun retryFailedCues() {
        synthesizeAllCues(onlyPendingOrFailed = true)
    }

    fun synthesizeAllCues(onlyPendingOrFailed: Boolean = false) {
        val state = _uiState.value
        if (state.isSynthesizingBatch) return
        if (state.cues.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = "Chưa có câu phụ đề nào để tạo giọng đọc.")
            }
            return
        }
        val fallbackVoiceId = state.globalVoiceId ?: state.availableVoices.firstOrNull()?.id
        val targetIndices = state.cues.mapIndexedNotNull { idx, cue ->
            val needsSynthesis = !onlyPendingOrFailed ||
                cue.dubbingState is CueDubbingState.Idle ||
                cue.dubbingState is CueDubbingState.Failed
            if (needsSynthesis && cue.subtitleText.isNotBlank()) idx else null
        }
        if (targetIndices.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = "Tất cả các câu đều đã có giọng đọc sẵn sàng!")
            }
            return
        }

        val anyMissingVoice = targetIndices.any { idx ->
            val cue = state.cues[idx]
            (cue.voiceId ?: fallbackVoiceId).isNullOrBlank()
        }
        if (anyMissingVoice) {
            _uiState.update {
                it.copy(snackbarMessage = "Chưa tải được giọng đọc. Hãy bấm tải lại danh sách giọng.")
            }
            return
        }

        val threads = state.concurrencyThreads.coerceIn(1, 5)
        batchJob?.cancel()

        _uiState.update { current ->
            val updated = current.cues.mapIndexed { idx, cue ->
                if (idx in targetIndices) cue.copy(dubbingState = CueDubbingState.Queued) else cue
            }
            current.copy(
                cues = updated,
                isSynthesizingBatch = true,
                batchCompleted = 0,
                batchTotal = targetIndices.size
            )
        }

        batchJob = scope.launch {
            val semaphore = Semaphore(threads)
            val lock = Any()
            var completed = 0

            coroutineScope {
                targetIndices.map { idx ->
                    async {
                        semaphore.withPermit {
                            val snapshot = _uiState.value.cues.getOrNull(idx) ?: return@withPermit
                            val vId = snapshot.voiceId ?: fallbackVoiceId ?: return@withPermit
                            synthesizeCueInternal(idx, vId, snapshot.speechSpeed)
                            synchronized(lock) {
                                completed++
                                val doneNow = completed
                                _uiState.update { it.copy(batchCompleted = doneNow) }
                            }
                        }
                    }
                }.awaitAll()
            }

            val finalState = _uiState.value
            val failedCount = finalState.cues.count { it.dubbingState is CueDubbingState.Failed }
            val readyCount = finalState.cues.count { it.dubbingState is CueDubbingState.Succeeded }
            _uiState.update {
                it.copy(
                    isSynthesizingBatch = false,
                    snackbarMessage = if (failedCount == 0) {
                        "Đã tạo xong giọng đọc cho $readyCount/${finalState.cues.size} câu!"
                    } else {
                        "Hoàn tất $readyCount câu, còn $failedCount câu lỗi."
                    }
                )
            }
        }
    }

    fun cancelSynthesis() {
        batchJob?.cancel()
        batchJob = null
        _uiState.update { current ->
            val reset = current.cues.map { cue ->
                if (cue.dubbingState is CueDubbingState.Queued || cue.dubbingState is CueDubbingState.Processing) {
                    cue.copy(dubbingState = CueDubbingState.Idle)
                } else {
                    cue
                }
            }
            current.copy(
                cues = reset,
                isSynthesizingBatch = false,
                snackbarMessage = "Đã dừng tiến trình tạo giọng đọc."
            )
        }
    }

    fun playCueAudio(cueIndex: Int) {
        val cue = _uiState.value.cues.getOrNull(cueIndex) ?: return
        val source = cue.localAudioPath ?: cue.audioUrl
        if (source == null) {
            _uiState.update {
                it.copy(snackbarMessage = "Câu #${cue.index} chưa có file âm thanh. Hãy bấm Tạo giọng câu này.")
            }
            return
        }
        onPlayCueClip(source, cue.speechSpeed)
    }

    private suspend fun synthesizeCueInternal(
        cueIndex: Int,
        voiceId: String,
        speed: Float
    ) {
        val cue = _uiState.value.cues.getOrNull(cueIndex) ?: return
        updateCueDubbing(cueIndex, CueDubbingState.Processing, audioUrl = null, localPath = null)

        val created = ttsRepository.createTtsJob(
            text = cue.subtitleText,
            voiceId = voiceId,
            language = "vi-VN",
            speed = speed
        ).getOrElse { err ->
            updateCueDubbing(
                cueIndex,
                CueDubbingState.Failed(err.message ?: "Không gửi được yêu cầu TTS."),
                null,
                null
            )
            return
        }

        val jobId = created.job_id
        var delayMs = pollingConfig.initialDelayMs
        var attempt = 0

        try {
            while (attempt < pollingConfig.maxAttempts) {
                delay(delayMs)
                attempt++
                delayMs = (delayMs * pollingConfig.backoffMultiplier)
                    .roundToLong()
                    .coerceAtMost(pollingConfig.maxDelayMs)

                val status = ttsRepository.getTtsJobStatus(jobId).getOrElse { err ->
                    updateCueDubbing(
                        cueIndex,
                        CueDubbingState.Failed(err.message ?: "Mất kết nối khi kiểm tra trạng thái."),
                        null,
                        null
                    )
                    return
                }

                when (TtsJobStatus.fromWire(status.status)) {
                    TtsJobStatus.QUEUED, TtsJobStatus.PROCESSING -> Unit
                    TtsJobStatus.SUCCEEDED -> {
                        val url = status.audio_url?.trim().orEmpty()
                        if (!BackendUrlValidator.isValidAudioHttpsUrl(url)) {
                            updateCueDubbing(
                                cueIndex,
                                CueDubbingState.Failed("URL audio không hợp lệ."),
                                null,
                                null
                            )
                            return
                        }
                        val cachedFile = cacheDirProvider()?.let { baseDir ->
                            val outFile = File(File(baseDir, "editor_tts"), "cue_${cue.index}_$jobId.mp3")
                            ttsRepository.downloadAudioToFile(url, outFile).getOrNull()
                        }
                        val measuredDurationMs = if (cachedFile != null) {
                            runCatching { audioDurationProvider(cachedFile) }.getOrDefault(0L)
                        } else {
                            0L
                        }
                        updateCueDubbing(
                            cueIndex,
                            CueDubbingState.Succeeded(url, cachedFile?.absolutePath),
                            audioUrl = url,
                            localPath = cachedFile?.absolutePath,
                            audioDurationMs = measuredDurationMs
                        )
                        return
                    }

                    TtsJobStatus.FAILED -> {
                        updateCueDubbing(
                            cueIndex,
                            CueDubbingState.Failed(status.error ?: "Tổng hợp giọng thất bại."),
                            null,
                            null
                        )
                        return
                    }

                    null -> {
                        updateCueDubbing(
                            cueIndex,
                            CueDubbingState.Failed("Trạng thái máy chủ không hợp lệ."),
                            null,
                            null
                        )
                        return
                    }
                }
            }
            updateCueDubbing(
                cueIndex,
                CueDubbingState.Failed("Quá thời gian chờ tạo giọng đọc."),
                null,
                null
            )
        } catch (cancel: CancellationException) {
            throw cancel
        }
    }

    private fun updateCueDubbing(
        cueIndex: Int,
        state: CueDubbingState,
        audioUrl: String?,
        localPath: String?,
        audioDurationMs: Long = 0L
    ) {
        _uiState.update { current ->
            if (cueIndex !in current.cues.indices) return@update current
            val mutable = current.cues.toMutableList()
            mutable[cueIndex] = mutable[cueIndex].copy(
                dubbingState = state,
                audioUrl = audioUrl,
                localAudioPath = localPath,
                audioDurationMs = audioDurationMs
            )
            current.copy(cues = mutable)
        }
    }

    fun setOriginalAudioVolume(vol: Float) {
        _uiState.update { it.copy(originalAudioVolume = vol.coerceIn(0f, 1f)) }
    }

    fun setDubbingAudioVolume(vol: Float) {
        _uiState.update { it.copy(dubbingAudioVolume = vol.coerceIn(0f, 1f)) }
    }

    fun setVoiceoverSyncEnabled(enabled: Boolean) {
        _uiState.update { it.copy(voiceoverSyncEnabled = enabled) }
    }

    fun updateVideoPlaybackState(positionMs: Long? = null, isPlaying: Boolean? = null, durationMs: Long? = null) {
        _uiState.update { state ->
            state.copy(
                currentPositionMs = positionMs ?: state.currentPositionMs,
                isPlaying = isPlaying ?: state.isPlaying,
                durationMs = if (durationMs != null && durationMs > 0L) durationMs else state.durationMs
            )
        }
    }

    fun setVideoSource(uri: Uri, title: String, durationMs: Long, aspectRatio: Float) {
        _uiState.update {
            it.copy(
                videoUri = uri,
                videoTitle = title,
                durationMs = durationMs,
                videoAspectRatio = aspectRatio,
                playbackError = null
            )
        }
    }

    fun setPlaybackError(error: String?) {
        _uiState.update { it.copy(playbackError = error, isPlaying = false) }
    }

    fun setExportState(exportState: VideoExportState, snackbar: String? = null) {
        _uiState.update {
            it.copy(
                exportState = exportState,
                snackbarMessage = snackbar ?: it.snackbarMessage
            )
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun release() {
        voicesJob?.cancel()
        batchJob?.cancel()
    }

    private fun formatSpeed(speed: Float): String {
        val s = String.format(java.util.Locale.US, "%.2f", speed)
        return s.trimEnd('0').trimEnd('.')
    }
}

class VideoEditorViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val ttsRepository = BackendTtsRepository()
    private val projectRepo = SubtitleProjectRepository(HanSubDatabase.getInstance(appContext).projectDao())

    val videoPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()
    private val dubbingPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()

    private val coordinator = VideoEditorCoordinator(
        scope = viewModelScope,
        ttsRepository = ttsRepository,
        cacheDirProvider = { appContext.cacheDir },
        audioDurationProvider = { file ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                VideoExporter.readAudioDurationUs(file) / 1000L
            }
        },
        onPlayCueClip = { source, speed -> playDubbingClipInternal(source, speed) },
        onUpdateDubbingPlaybackSpeed = { speed ->
            dubbingPlayer.playbackParameters = PlaybackParameters(speed.coerceIn(0.6f, 2.0f))
        },
        onUpdateVideoPlaybackSpeed = { speed ->
            videoPlayer.playbackParameters = PlaybackParameters(speed.coerceIn(0.5f, 2.0f))
            lastSyncedCueId = null
            lastSyncedDeadlineSourceMs = Long.MAX_VALUE
        }
    )

    val uiState: StateFlow<VideoEditorUiState> = coordinator.uiState

    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private var positionSyncJob: Job? = null
    private var exportJob: Job? = null
    private var lastSyncedCueId: String? = null
    private var lastSyncedDeadlineSourceMs: Long = Long.MAX_VALUE

    init {
        coordinator.setInitialFonts(FontLibraryManager.loadAllFonts(appContext))
        coordinator.loadVoices()

        videoPlayer.volume = 0f
        videoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                coordinator.updateVideoPlaybackState(isPlaying = isPlaying)
                if (!isPlaying) {
                    val pos = videoPlayer.currentPosition.coerceAtLeast(0L)
                    _playheadMs.value = pos
                    coordinator.updateVideoPlaybackState(positionMs = pos)
                    dubbingPlayer.pause()
                    lastSyncedCueId = null
                    lastSyncedDeadlineSourceMs = Long.MAX_VALUE
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && videoPlayer.duration > 0L) {
                    coordinator.updateVideoPlaybackState(durationMs = videoPlayer.duration)
                } else if (playbackState == Player.STATE_ENDED) {
                    dubbingPlayer.pause()
                    lastSyncedCueId = null
                    lastSyncedDeadlineSourceMs = Long.MAX_VALUE
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                coordinator.setPlaybackError("Không thể phát video trong trình chỉnh sửa.")
            }
        })

        positionSyncJob = viewModelScope.launch {
            while (isActive) {
                val state = coordinator.uiState.value
                if (state.videoUri != null && videoPlayer.isPlaying) {
                    val pos = videoPlayer.currentPosition.coerceAtLeast(0L)
                    if (pos != _playheadMs.value) {
                        _playheadMs.value = pos
                    }
                    if (state.voiceoverSyncEnabled) {
                        if (state.durationMs > 0L && pos >= state.durationMs - 40L) {
                            if (dubbingPlayer.isPlaying) dubbingPlayer.pause()
                            lastSyncedCueId = null
                            lastSyncedDeadlineSourceMs = Long.MAX_VALUE
                        } else {
                            val activeCue = state.cues.firstOrNull { pos in it.startMs..it.endMs }
                            if (activeCue != null && activeCue.id != lastSyncedCueId) {
                                lastSyncedCueId = activeCue.id
                                val fit = CueSlotFitCalculator.computeFitForCue(
                                    cues = state.cues,
                                    cueId = activeCue.id,
                                    videoDurationMs = state.durationMs,
                                    videoSpeed = state.videoSpeed,
                                    autoFitVoiceToSlot = state.autoFitVoiceToSlot
                                )
                                if (fit != null && fit.shouldSkipPastVideoEnd) {
                                    dubbingPlayer.pause()
                                    lastSyncedDeadlineSourceMs = Long.MAX_VALUE
                                } else {
                                    val audioSrc = activeCue.localAudioPath ?: activeCue.audioUrl
                                    if (audioSrc != null) {
                                        // Dubbing ExoPlayer plays in real wall-clock output time, matching CueSlotFitCalculator.effectiveSpeed
                                        val previewSpeed = (fit?.effectiveSpeed ?: activeCue.speechSpeed).coerceIn(0.6f, 2.0f)
                                        val slotOutputMs = fit?.availableSlotOutputMs ?: CueSlotFitCalculator.toOutputTimeMs(
                                            (activeCue.endMs - activeCue.startMs).coerceAtLeast(CueSlotFitCalculator.MIN_CLIP_MS),
                                            state.videoSpeed
                                        )
                                        val deadlineSourceMs = activeCue.startMs + CueSlotFitCalculator.toSourceTimeMs(slotOutputMs, state.videoSpeed)
                                        lastSyncedDeadlineSourceMs = if (state.autoFitVoiceToSlot) {
                                            minOf(deadlineSourceMs, state.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)
                                        } else {
                                            state.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                        }
                                        playDubbingClipInternal(audioSrc, previewSpeed)
                                    }
                                }
                            } else {
                                if (activeCue == null) {
                                    lastSyncedCueId = null
                                }
                                if (dubbingPlayer.isPlaying && pos >= lastSyncedDeadlineSourceMs) {
                                    dubbingPlayer.pause()
                                }
                            }
                        }
                    }
                }
                delay(50L)
            }
        }
    }

    private fun playDubbingClipInternal(source: String, speed: Float) {
        val uri = if (source.startsWith("/")) Uri.fromFile(File(source)) else Uri.parse(source)
        dubbingPlayer.volume = coordinator.uiState.value.dubbingAudioVolume
        dubbingPlayer.playbackParameters = PlaybackParameters(speed.coerceIn(0.6f, 2.0f))
        dubbingPlayer.setMediaItem(MediaItem.fromUri(uri))
        dubbingPlayer.prepare()
        dubbingPlayer.playWhenReady = true
    }

    fun syncFromStudio(
        videoUri: Uri?,
        videoTitle: String,
        durationMs: Long,
        aspectRatio: Float,
        studioCues: List<SubtitleCue>,
        studioRoi: SubtitleRoi? = null
    ) {
        val prevUri = coordinator.uiState.value.videoUri
        coordinator.syncFromStudio(videoUri, videoTitle, durationMs, aspectRatio, studioCues, studioRoi)
        if (videoUri != null && videoUri != prevUri) {
            prepareVideoPlayer(videoUri)
        }
    }

    fun onPickVideoUri(uri: Uri) {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            val meta = runCatching { projectRepo.readVideoMetadata(appContext, uri) }.getOrNull()
            val title = meta?.displayName ?: "video_editor.mp4"
            val duration = meta?.durationMs ?: 0L
            val aspect = meta?.aspectRatio ?: (9f / 16f)
            coordinator.setVideoSource(uri, title, duration, aspect)
            prepareVideoPlayer(uri)
        }
    }

    private fun prepareVideoPlayer(uri: Uri) {
        lastSyncedCueId = null
        dubbingPlayer.stop()
        videoPlayer.volume = coordinator.uiState.value.originalAudioVolume
        videoPlayer.playbackParameters = PlaybackParameters(coordinator.uiState.value.videoSpeed.coerceIn(0.5f, 2.0f))
        videoPlayer.setMediaItem(MediaItem.fromUri(uri))
        videoPlayer.prepare()
        videoPlayer.playWhenReady = false
    }

    fun loadSrtFromUri(uri: Uri) {
        viewModelScope.launch {
            ttsRepository.readSrtFileFromUri(appContext, uri)
                .onSuccess { (fileName, content) ->
                    val parsed = SrtDubbingParser.parseSrt(content)
                    if (parsed.isEmpty()) {
                        coordinator.showMessage("Không tìm thấy phụ đề hợp lệ trong '$fileName'.")
                        return@onSuccess
                    }
                    val items = parsed.mapIndexed { idx, cue ->
                        EditorCueItem(
                            id = "srt_${cue.index}_$idx",
                            index = idx + 1,
                            startMs = cue.startMs,
                            endMs = cue.endMs,
                            sourceText = cue.text,
                            subtitleText = cue.text
                        )
                    }
                    coordinator.loadSrtCues(items, fileName)
                }
                .onFailure { err ->
                    coordinator.showMessage(err.message ?: "Không thể đọc tệp .SRT.")
                }
        }
    }

    fun importCustomFontUri(uri: Uri) {
        viewModelScope.launch {
            FontLibraryManager.importCustomFont(appContext, uri)
                .onSuccess { fontItem ->
                    coordinator.registerImportedFont(fontItem)
                }
                .onFailure { err ->
                    coordinator.showMessage(err.message ?: "Không thể nhập tệp font .TTF.")
                }
        }
    }

    fun deleteCustomFont(fontItem: EditorFontItem) {
        FontLibraryManager.deleteCustomFont(fontItem)
        coordinator.removeCustomFont(fontItem)
    }

    fun togglePlayPause() {
        if (coordinator.uiState.value.videoUri == null) return
        if (videoPlayer.isPlaying) {
            videoPlayer.pause()
            dubbingPlayer.pause()
        } else {
            if (videoPlayer.playbackState == Player.STATE_ENDED) {
                videoPlayer.seekTo(0L)
            }
            lastSyncedCueId = null
            videoPlayer.playbackParameters = PlaybackParameters(coordinator.uiState.value.videoSpeed.coerceIn(0.5f, 2.0f))
            videoPlayer.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val maxDur = coordinator.uiState.value.durationMs.coerceAtLeast(videoPlayer.duration.coerceAtLeast(0L))
        val target = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        lastSyncedCueId = null
        lastSyncedDeadlineSourceMs = Long.MAX_VALUE
        dubbingPlayer.pause()
        videoPlayer.seekTo(target)
        _playheadMs.value = target
        coordinator.updateVideoPlaybackState(positionMs = target)
    }

    fun stepTimeline(deltaMs: Long) {
        videoPlayer.pause()
        seekTo(videoPlayer.currentPosition + deltaMs)
    }

    fun selectAndSeekToCue(index: Int) {
        coordinator.selectCueIndex(index)
        val cue = coordinator.uiState.value.cues.getOrNull(index) ?: return
        seekTo(cue.startMs + 40L)
    }

    fun setOriginalAudioVolume(vol: Float) {
        coordinator.setOriginalAudioVolume(vol)
        videoPlayer.volume = vol.coerceIn(0f, 1f)
    }

    fun setDubbingAudioVolume(vol: Float) {
        coordinator.setDubbingAudioVolume(vol)
        dubbingPlayer.volume = vol.coerceIn(0f, 1f)
    }

    fun setVoiceoverSyncEnabled(enabled: Boolean) {
        coordinator.setVoiceoverSyncEnabled(enabled)
        if (!enabled) dubbingPlayer.pause()
    }

    fun selectToolTab(tab: EditorToolTab) = coordinator.selectToolTab(tab)
    fun updateCueText(cueIndex: Int, text: String) = coordinator.updateCueText(cueIndex, text)
    fun updateCueTiming(cueIndex: Int, newStartMs: Long, newEndMs: Long) =
        coordinator.updateCueTiming(cueIndex, newStartMs, newEndMs)
    fun shiftCueTiming(cueIndex: Int, deltaMs: Long) = coordinator.shiftCueTiming(cueIndex, deltaMs)
    fun updateSubtitlePosition(position: SubtitlePosition) = coordinator.updateSubtitlePosition(position)
    fun updateSubtitleScale(scale: Float) = coordinator.updateSubtitleScale(scale)
    fun updateSubtitleAlign(align: SubtitleAlign) = coordinator.updateSubtitleAlign(align)
    fun setBlurEnabled(enabled: Boolean) = coordinator.setBlurEnabled(enabled)
    fun updateBlurRegion(region: SubtitleRoi) = coordinator.updateBlurRegion(region)
    fun setBlurIntensity(intensity: Float) = coordinator.setBlurIntensity(intensity)
    fun resetBlurRegionToStudio(studioRoi: SubtitleRoi?) = coordinator.resetBlurRegionToStudio(studioRoi)
    fun addCustomText(
        text: String,
        startMs: Long,
        endMs: Long,
        position: SubtitlePosition = SubtitlePosition.TopCaption,
        templateId: String = coordinator.uiState.value.selectedTemplate.id,
        customColorArgb: Int? = null
    ) = coordinator.addCustomText(text, startMs, endMs, position, templateId, customColorArgb)
    fun updateCustomText(
        id: String,
        text: String? = null,
        startMs: Long? = null,
        endMs: Long? = null,
        position: SubtitlePosition? = null,
        templateId: String? = null,
        customColorArgb: Int? = null,
        clearCustomColor: Boolean = false
    ) = coordinator.updateCustomText(id, text, startMs, endMs, position, templateId, customColorArgb, clearCustomColor)
    fun updateSelectedCustomTextPosition(position: SubtitlePosition) =
        coordinator.updateSelectedCustomTextPosition(position)
    fun selectCustomText(id: String?) = coordinator.selectCustomText(id)
    fun deleteCustomText(id: String) = coordinator.deleteCustomText(id)
    fun setVideoSpeed(speed: Float) = coordinator.setVideoSpeed(speed)
    fun toggleMirror() = coordinator.toggleMirror()
    fun setMirrored(mirrored: Boolean) = coordinator.setMirrored(mirrored)
    fun setAutoFitVoiceToSlot(enabled: Boolean) = coordinator.setAutoFitVoiceToSlot(enabled)
    fun setTimelineZoomScale(scale: Float) = coordinator.setTimelineZoomScale(scale)
    fun selectFont(fontId: String) = coordinator.selectFont(fontId)
    fun selectTemplate(template: SubtitleStyleTemplate) = coordinator.selectTemplate(template)
    fun setCustomTextColor(colorArgb: Int?) = coordinator.setCustomTextColor(colorArgb)
    fun setVoiceApplyScope(scope: VoiceApplyScope) = coordinator.setVoiceApplyScope(scope)
    fun setConcurrencyThreads(threads: Int) = coordinator.setConcurrencyThreads(threads)
    fun refreshVoices() = coordinator.loadVoices(forceRefresh = true)
    fun assignVoice(voice: VoiceOption) = coordinator.assignVoice(voice)
    fun applySelectedCueVoiceToAll() = coordinator.applySelectedCueVoiceToAll()
    fun assignSpeed(speed: Float) = coordinator.assignSpeed(speed)
    fun applySelectedCueSpeedToAll() = coordinator.applySelectedCueSpeedToAll()
    fun synthesizeSelectedCue() = coordinator.synthesizeSelectedCue()
    fun retrySingleCue(cueIndex: Int) = coordinator.retrySingleCue(cueIndex)
    fun retryFailedCues() = coordinator.retryFailedCues()
    fun synthesizeAllCues() = coordinator.synthesizeAllCues(onlyPendingOrFailed = false)
    fun synthesizeRemainingCues() = coordinator.synthesizeAllCues(onlyPendingOrFailed = true)
    fun cancelSynthesis() = coordinator.cancelSynthesis()
    fun playCueAudio(cueIndex: Int) = coordinator.playCueAudio(cueIndex)

    fun suggestedExportVideoName(): String {
        val base = coordinator.uiState.value.videoTitle
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_\\-\\p{L}]"), "_")
            .ifBlank { "hansub_capcut" }
        return "${base}_edit.mp4"
    }

    fun exportEditedVideoToMediaStore(onFallbackSafRequired: () -> Unit = {}) {
        val state = coordinator.uiState.value
        val videoUri = state.videoUri
        if (videoUri == null) {
            coordinator.showMessage("Chưa có video để xuất MP4.")
            return
        }
        if (state.isExporting) return

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            onFallbackSafRequired()
            return
        }

        videoPlayer.pause()
        dubbingPlayer.pause()
        exportJob?.cancel()

        val exportName = suggestedExportVideoName()
        exportJob = viewModelScope.launch {
            coordinator.setExportState(VideoExportState.Preparing("Đang chuẩn bị render phụ đề, hiệu ứng & âm thanh..."))
            VideoExporter.exportVideoToMediaStore(
                context = appContext,
                videoUri = videoUri,
                fileName = exportName,
                cues = state.cues,
                customTexts = state.customTexts,
                blurConfig = state.blurConfig,
                template = state.selectedTemplate,
                position = state.subtitlePosition,
                fontItem = state.selectedFont,
                textColorOverrideArgb = state.customTextColorArgb,
                originalAudioVolume = state.originalAudioVolume,
                dubbingAudioVolume = state.dubbingAudioVolume,
                videoSpeed = state.videoSpeed,
                isMirrored = state.isMirrored,
                autoFitVoiceToSlot = state.autoFitVoiceToSlot,
                onProgress = { pct ->
                    coordinator.setExportState(VideoExportState.Exporting(pct))
                }
            ).onSuccess { saved ->
                val mbText = String.format(java.util.Locale.US, "%.1f MB", saved.fileSizeBytes / (1024f * 1024f))
                coordinator.setExportState(
                    VideoExportState.Completed(
                        fileName = exportName,
                        fileSizeBytes = saved.fileSizeBytes,
                        savedLocation = saved.displayLocation,
                        shareUriString = saved.shareUri?.toString()
                    ),
                    snackbar = "Đã lưu video vào ${saved.displayLocation} ($mbText)!"
                )
            }.onFailure { err ->
                coordinator.setExportState(
                    VideoExportState.Error(err.message ?: "Xuất video MP4 thất bại."),
                    snackbar = err.message ?: "Xuất video MP4 thất bại."
                )
            }
        }
    }

    fun exportEditedVideo(destinationUri: Uri) {
        val state = coordinator.uiState.value
        val videoUri = state.videoUri
        if (videoUri == null) {
            coordinator.showMessage("Chưa có video để xuất MP4.")
            return
        }
        if (state.isExporting) return

        videoPlayer.pause()
        dubbingPlayer.pause()
        exportJob?.cancel()

        val exportName = resolveOutputDisplayName(destinationUri)
        exportJob = viewModelScope.launch {
            coordinator.setExportState(VideoExportState.Preparing("Đang chuẩn bị render phụ đề, hiệu ứng & âm thanh..."))
            VideoExporter.exportVideoToUri(
                context = appContext,
                videoUri = videoUri,
                destinationUri = destinationUri,
                outputFileName = exportName,
                cues = state.cues,
                customTexts = state.customTexts,
                blurConfig = state.blurConfig,
                template = state.selectedTemplate,
                position = state.subtitlePosition,
                fontItem = state.selectedFont,
                textColorOverrideArgb = state.customTextColorArgb,
                originalAudioVolume = state.originalAudioVolume,
                dubbingAudioVolume = state.dubbingAudioVolume,
                videoSpeed = state.videoSpeed,
                isMirrored = state.isMirrored,
                autoFitVoiceToSlot = state.autoFitVoiceToSlot,
                onProgress = { pct ->
                    coordinator.setExportState(VideoExportState.Exporting(pct))
                }
            ).onSuccess { saved ->
                val mbText = String.format(java.util.Locale.US, "%.1f MB", saved.fileSizeBytes / (1024f * 1024f))
                coordinator.setExportState(
                    VideoExportState.Completed(
                        fileName = exportName,
                        fileSizeBytes = saved.fileSizeBytes,
                        savedLocation = saved.displayLocation,
                        shareUriString = saved.shareUri?.toString()
                    ),
                    snackbar = "Đã xuất xong video MP4 ($mbText)!"
                )
            }.onFailure { err ->
                coordinator.setExportState(
                    VideoExportState.Error(err.message ?: "Xuất video MP4 thất bại."),
                    snackbar = err.message ?: "Xuất video MP4 thất bại."
                )
            }
        }
    }

    fun prepareShareExportedVideo(onReady: (Uri) -> Unit) {
        val completed = coordinator.uiState.value.exportState as? VideoExportState.Completed
        val uriStr = completed?.shareUriString
        if (uriStr.isNullOrBlank()) {
            coordinator.showMessage("Hãy xuất video MP4 trước khi chia sẻ.")
            return
        }
        onReady(Uri.parse(uriStr))
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        coordinator.setExportState(VideoExportState.Idle, "Đã hủy xuất video.")
    }

    fun resetExportState() {
        coordinator.setExportState(VideoExportState.Idle)
    }

    private fun resolveOutputDisplayName(uri: Uri): String {
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
        }
        return "video_hansub.mp4"
    }

    fun consumeSnackbar() = coordinator.consumeSnackbar()

    override fun onCleared() {
        super.onCleared()
        positionSyncJob?.cancel()
        exportJob?.cancel()
        coordinator.release()
        videoPlayer.release()
        dubbingPlayer.release()
    }
}
