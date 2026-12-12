package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.HanSubDatabase
import com.example.data.SubtitleProjectEntity
import com.example.data.SubtitleProjectRepository
import com.example.model.FrameTestResult
import com.example.model.OcrScanConfig
import com.example.model.ScanProgress
import com.example.model.ShortGenrePreset
import com.example.model.SrtExportMode
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.example.ocr.ChineseOcrEngine
import com.example.ocr.MasterPromptBuilder
import com.example.ocr.OcrScanEvent
import com.example.ocr.SrtFormatter
import com.example.ocr.TranslationParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class AppTab {
    STUDIO,
    EDITOR,
    DUBBING,
    HISTORY
}

data class HanSubUiState(
    val activeTab: AppTab = AppTab.STUDIO,
    val currentProjectId: String = UUID.randomUUID().toString(),
    val videoUri: Uri? = null,
    val videoTitle: String = "",
    val durationMs: Long = 0L,
    val videoAspectRatio: Float = 16f / 9f,
    val currentPositionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val playbackError: String? = null,
    val roi: SubtitleRoi = SubtitleRoi.BottomStandard,
    val showAlignmentGrid: Boolean = true,
    val scanConfig: OcrScanConfig = OcrScanConfig(),
    val scanProgress: ScanProgress = ScanProgress(),
    val cues: List<SubtitleCue> = emptyList(),
    val isTestingFrame: Boolean = false,
    val frameTestResult: FrameTestResult? = null,
    val frameTestError: String? = null,
    val selectedGenre: ShortGenrePreset = ShortGenrePreset.UNIVERSAL,
    val customTranslateNote: String = "",
    val optimizeTranslateForTts: Boolean = true,
    val exportMode: SrtExportMode = SrtExportMode.CHINESE_ONLY,
    val snackbarMessage: String? = null,
    val savedProjects: List<SubtitleProjectEntity> = emptyList()
) {
    val hasVietnameseTranslation: Boolean
        get() = cues.any { it.translatedText.isNotBlank() }
}

class HanSubViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val database = HanSubDatabase.getInstance(appContext)
    private val repository = SubtitleProjectRepository(database.projectDao())
    private val ocrEngine = ChineseOcrEngine()

    private val _uiState = MutableStateFlow(
        HanSubUiState(
            optimizeTranslateForTts = prefs.getBoolean(KEY_OPTIMIZE_TRANSLATE_TTS, true)
        )
    )
    val uiState: StateFlow<HanSubUiState> = _uiState.asStateFlow()

    val player: ExoPlayer = ExoPlayer.Builder(appContext).build()

    private var scanJob: Job? = null
    private var positionSyncJob: Job? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && player.duration > 0L) {
                    _uiState.update { state ->
                        if (state.durationMs <= 0L) {
                            state.copy(durationMs = player.duration, playbackError = null)
                        } else {
                            state.copy(playbackError = null)
                        }
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                _uiState.update {
                    it.copy(
                        isPlaying = false,
                        playbackError = "Không thể phát lại tệp video gốc (quyền truy cập hoặc định dạng không hỗ trợ). Bạn vẫn có thể chỉnh sửa và xuất phụ đề đã lưu."
                    )
                }
            }
        })

        positionSyncJob = viewModelScope.launch {
            while (isActive) {
                if (_uiState.value.videoUri != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    if (pos != _uiState.value.currentPositionMs) {
                        _uiState.update { it.copy(currentPositionMs = pos) }
                    }
                }
                delay(80L)
            }
        }

        viewModelScope.launch {
            repository.projects.collect { list ->
                _uiState.update { it.copy(savedProjects = list) }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun onVideoPicked(uri: Uri, takePersistablePermission: Boolean = false) {
        if (takePersistablePermission) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }

        scanJob?.cancel()
        val newProjectId = UUID.randomUUID().toString()
        _uiState.update {
            it.copy(
                activeTab = AppTab.STUDIO,
                currentProjectId = newProjectId,
                videoUri = uri,
                videoTitle = "Đang tải video...",
                cues = emptyList(),
                frameTestResult = null,
                frameTestError = null,
                playbackError = null,
                scanProgress = ScanProgress()
            )
        }

        viewModelScope.launch {
            val meta = runCatching { repository.readVideoMetadata(appContext, uri) }.getOrNull()
            val title = meta?.displayName ?: "video_tieng_trung.mp4"
            val duration = meta?.durationMs ?: 0L
            val ratio = meta?.aspectRatio ?: (16f / 9f)

            _uiState.update {
                it.copy(
                    videoTitle = title,
                    durationMs = duration,
                    videoAspectRatio = ratio
                )
            }

            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = false
            if (duration > 2000L) {
                player.seekTo(1200L)
            }
        }
    }

    fun openSavedProject(project: SubtitleProjectEntity) {
        scanJob?.cancel()
        val uri = Uri.parse(project.videoUriString)
        val loadedCues = project.toCues()
        val hasVi = loadedCues.any { it.translatedText.isNotBlank() }
        _uiState.update {
            it.copy(
                activeTab = AppTab.STUDIO,
                currentProjectId = project.id,
                videoUri = uri,
                videoTitle = project.videoTitle,
                durationMs = project.durationMs,
                roi = project.toRoi(),
                cues = loadedCues,
                exportMode = if (hasVi) SrtExportMode.VIETNAMESE_ONLY else SrtExportMode.CHINESE_ONLY,
                frameTestResult = null,
                frameTestError = null,
                playbackError = null,
                scanProgress = ScanProgress()
            )
        }

        viewModelScope.launch {
            val meta = runCatching { repository.readVideoMetadata(appContext, uri) }.getOrNull()
            if (meta != null) {
                _uiState.update {
                    it.copy(
                        durationMs = if (meta.durationMs > 0L) meta.durationMs else it.durationMs,
                        videoAspectRatio = meta.aspectRatio
                    )
                }
            }
            runCatching {
                player.setMediaItem(MediaItem.fromUri(uri))
                player.prepare()
                player.playWhenReady = false
            }.onFailure {
                _uiState.update {
                    it.copy(playbackError = "Tệp video gốc không còn quyền truy cập, nhưng toàn bộ phụ đề đã tách vẫn sẵn sàng chỉnh sửa và xuất SRT.")
                }
            }
        }
    }

    fun deleteSavedProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            _uiState.update { it.copy(snackbarMessage = "Đã xóa dự án khỏi danh sách.") }
        }
    }

    fun togglePlayPause() {
        if (_uiState.value.videoUri == null) return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val maxDuration = _uiState.value.durationMs.coerceAtLeast(player.duration.coerceAtLeast(0L))
        val clamped = if (maxDuration > 0L) positionMs.coerceIn(0L, maxDuration) else positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        _uiState.update { it.copy(currentPositionMs = clamped) }
    }

    fun stepBy(deltaMs: Long) {
        player.pause()
        seekTo(player.currentPosition + deltaMs)
    }

    fun updateRoi(newRoi: SubtitleRoi) {
        _uiState.update { it.copy(roi = newRoi.normalized()) }
    }

    fun toggleAlignmentGrid() {
        _uiState.update { it.copy(showAlignmentGrid = !it.showAlignmentGrid) }
    }

    fun updateScanConfig(transform: (OcrScanConfig) -> OcrScanConfig) {
        _uiState.update { it.copy(scanConfig = transform(it.scanConfig)) }
    }

    fun testCurrentFrame() {
        val state = _uiState.value
        val uri = state.videoUri ?: return
        if (state.isTestingFrame || state.scanProgress.isScanning) return

        player.pause()
        val timestamp = player.currentPosition.coerceAtLeast(0L)

        _uiState.update {
            it.copy(
                isTestingFrame = true,
                frameTestError = null
            )
        }

        viewModelScope.launch {
            runCatching {
                ocrEngine.analyzeSingleFrame(
                    context = appContext,
                    videoUri = uri,
                    timestampMs = timestamp,
                    roi = _uiState.value.roi,
                    config = _uiState.value.scanConfig
                )
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isTestingFrame = false,
                        frameTestResult = result,
                        frameTestError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTestingFrame = false,
                        frameTestError = err.message ?: "Không thể quét OCR khung hình này."
                    )
                }
            }
        }
    }

    fun startFullScan() {
        val state = _uiState.value
        val uri = state.videoUri ?: return
        if (state.scanProgress.isScanning) return

        player.pause()
        scanJob?.cancel()

        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    cues = emptyList(),
                    scanProgress = ScanProgress(
                        isScanning = true,
                        processedFrames = 0,
                        totalFrames = 0,
                        currentTimestampMs = 0L,
                        detectedCueCount = 0
                    )
                )
            }

            try {
                ocrEngine.scanVideo(
                    context = appContext,
                    videoUri = uri,
                    durationMs = state.durationMs,
                    roi = _uiState.value.roi,
                    config = _uiState.value.scanConfig
                ).collect { event ->
                    when (event) {
                        is OcrScanEvent.Progress -> {
                            _uiState.update {
                                val nextCues = if (event.partialCues.isNotEmpty()) event.partialCues else it.cues
                                it.copy(
                                    cues = nextCues,
                                    scanProgress = ScanProgress(
                                        isScanning = true,
                                        processedFrames = event.processedFrames,
                                        totalFrames = event.totalFrames,
                                        currentTimestampMs = event.currentTimestampMs,
                                        detectedCueCount = nextCues.size
                                    )
                                )
                            }
                        }

                        is OcrScanEvent.Completed -> {
                            _uiState.update {
                                it.copy(
                                    cues = event.cues,
                                    scanProgress = ScanProgress(
                                        isScanning = false,
                                        processedFrames = it.scanProgress.totalFrames,
                                        totalFrames = it.scanProgress.totalFrames,
                                        detectedCueCount = event.cues.size
                                    ),
                                    snackbarMessage = if (event.cues.isEmpty()) {
                                        "Không tìm thấy chữ Trung trong vùng đã chọn. Hãy thử căn chỉnh lại khung cam."
                                    } else {
                                        "Hoàn tất! Đã tách ${event.cues.size} dòng phụ đề tiếng Trung."
                                    }
                                )
                            }
                            persistCurrentProject()
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(isScanning = false),
                        snackbarMessage = "Đã dừng quét. Giữ lại ${it.cues.size} dòng phụ đề đã nhận diện."
                    )
                }
                persistCurrentProject()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(
                            isScanning = false,
                            errorMessage = e.message ?: "Lỗi khi đọc video."
                        ),
                        snackbarMessage = e.message ?: "Lỗi khi quét OCR video."
                    )
                }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
    }

    fun updateCue(
        cueId: String,
        newText: String,
        newTranslatedText: String,
        newStartMs: Long,
        newEndMs: Long
    ) {
        _uiState.update { state ->
            val updated = state.cues
                .map { cue ->
                    if (cue.id == cueId) {
                        val safeStart = newStartMs.coerceAtLeast(0L)
                        val safeEnd = newEndMs.coerceAtLeast(safeStart + 150L)
                        cue.copy(
                            text = newText.trim(),
                            translatedText = newTranslatedText.trim(),
                            startMs = safeStart,
                            endMs = safeEnd
                        )
                    } else {
                        cue
                    }
                }
                .filter { it.text.isNotBlank() || it.translatedText.isNotBlank() }
                .sortedBy { it.startMs }
                .mapIndexed { idx, cue -> cue.copy(index = idx + 1) }
            state.copy(cues = updated)
        }
        persistCurrentProjectAsync()
    }

    fun selectGenre(genre: ShortGenrePreset) {
        _uiState.update { it.copy(selectedGenre = genre) }
    }

    fun updateCustomTranslateNote(note: String) {
        _uiState.update { it.copy(customTranslateNote = note) }
    }

    fun toggleOptimizeTranslateForTts(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OPTIMIZE_TRANSLATE_TTS, enabled).apply()
        _uiState.update { it.copy(optimizeTranslateForTts = enabled) }
    }

    fun selectExportMode(mode: SrtExportMode) {
        _uiState.update { it.copy(exportMode = mode) }
    }

    fun buildMasterPrompt(): String {
        val state = _uiState.value
        return MasterPromptBuilder.buildPrompt(
            cues = state.cues,
            genre = state.selectedGenre,
            customNote = state.customTranslateNote,
            optimizeForTts = state.optimizeTranslateForTts
        )
    }

    fun applyTranslationResult(rawResponse: String): Boolean {
        val state = _uiState.value
        if (state.cues.isEmpty()) return false
        val result = TranslationParser.parseAndApply(rawResponse, state.cues)
        if (result.matchedCount == 0) {
            _uiState.update {
                it.copy(snackbarMessage = "Không nhận dạng được dòng dịch nào. Hãy kiểm tra lại nội dung đã dán từ ChatGPT.")
            }
            return false
        }
        _uiState.update {
            it.copy(
                cues = result.updatedCues,
                exportMode = SrtExportMode.VIETNAMESE_ONLY,
                snackbarMessage = "Đã ghép thành công ${result.matchedCount}/${result.totalCount} dòng tiếng Việt!"
            )
        }
        persistCurrentProjectAsync()
        return true
    }

    fun mergeCueWithNext(cueId: String) {
        _uiState.update { state ->
            val list = state.cues.toMutableList()
            val idx = list.indexOfFirst { it.id == cueId }
            if (idx >= 0 && idx < list.lastIndex) {
                val current = list[idx]
                val next = list[idx + 1]
                val mergedText = if (current.text == next.text) {
                    current.text
                } else {
                    "${current.text}\n${next.text}"
                }
                val mergedVi = when {
                    current.translatedText.isBlank() -> next.translatedText
                    next.translatedText.isBlank() -> current.translatedText
                    current.translatedText == next.translatedText -> current.translatedText
                    else -> "${current.translatedText}\n${next.translatedText}"
                }
                list[idx] = current.copy(
                    endMs = maxOf(current.endMs, next.endMs),
                    text = mergedText,
                    translatedText = mergedVi
                )
                list.removeAt(idx + 1)
            }
            val reindexed = list.mapIndexed { i, cue -> cue.copy(index = i + 1) }
            state.copy(cues = reindexed)
        }
        persistCurrentProjectAsync()
    }

    fun deleteCue(cueId: String) {
        _uiState.update { state ->
            val updated = state.cues
                .filterNot { it.id == cueId }
                .mapIndexed { idx, cue -> cue.copy(index = idx + 1) }
            state.copy(cues = updated)
        }
        persistCurrentProjectAsync()
    }

    fun exportSrtToUri(destinationUri: Uri) {
        val state = _uiState.value
        val cues = state.cues
        if (cues.isEmpty()) return
        viewModelScope.launch {
            repository.writeSrtToUri(appContext, destinationUri, cues, state.exportMode)
                .onSuccess { count ->
                    _uiState.update {
                        it.copy(snackbarMessage = "Đã xuất thành công $count dòng (${state.exportMode.label}) ra tệp .SRT!")
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(snackbarMessage = "Xuất SRT thất bại: ${err.message}")
                    }
                }
        }
    }

    fun prepareShareSrt(onReady: (Uri) -> Unit) {
        val state = _uiState.value
        if (state.cues.isEmpty()) return
        viewModelScope.launch {
            repository.createShareableSrtUri(appContext, state.videoTitle, state.cues, state.exportMode)
                .onSuccess(onReady)
                .onFailure { err ->
                    _uiState.update {
                        it.copy(snackbarMessage = "Không thể chia sẻ SRT: ${err.message}")
                    }
                }
        }
    }

    fun buildFullSrtText(): String {
        val state = _uiState.value
        return SrtFormatter.toSrt(state.cues, state.exportMode)
    }

    fun buildDubbingScript(): String {
        val cues = _uiState.value.cues
        if (cues.isEmpty()) return ""
        return cues.joinToString("\n") { cue ->
            cue.translatedText.ifBlank { cue.text }.replace("\n", " ").trim()
        }.trim()
    }

    fun suggestedSrtFileName(): String {
        val state = _uiState.value
        val base = state.videoTitle
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_\\-\\p{L}]"), "_")
            .ifBlank { "phude_tieng_trung" }
        return "${base}${state.exportMode.fileSuffix}.srt"
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun persistCurrentProjectAsync() {
        viewModelScope.launch { persistCurrentProject() }
    }

    private suspend fun persistCurrentProject() {
        val state = _uiState.value
        val uri = state.videoUri ?: return
        if (state.cues.isEmpty()) return
        repository.saveProject(
            projectId = state.currentProjectId,
            videoTitle = state.videoTitle,
            videoUriString = uri.toString(),
            durationMs = state.durationMs,
            roi = state.roi,
            cues = state.cues
        )
    }

    override fun onCleared() {
        super.onCleared()
        scanJob?.cancel()
        positionSyncJob?.cancel()
        player.release()
    }

    private companion object {
        const val PREFS_NAME = "hansub_prefs"
        const val KEY_OPTIMIZE_TRANSLATE_TTS = "optimize_translate_for_tts"
    }
}
