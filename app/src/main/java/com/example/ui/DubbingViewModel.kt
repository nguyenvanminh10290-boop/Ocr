package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.SubtitleCue
import com.example.tts.AudioPlaybackUiState
import com.example.tts.BackendTtsRepository
import com.example.tts.BackendUrlValidator
import com.example.tts.CueDubbingState
import com.example.tts.DubbingCueItem
import com.example.tts.DubbingJobState
import com.example.tts.DubbingSourceMode
import com.example.tts.Media3TtsAudioPlayer
import com.example.tts.SrtDubbingParser
import com.example.tts.TtsAudioPlayer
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class TtsPollingConfig(
    val initialDelayMs: Long = 800L,
    val maxDelayMs: Long = 4500L,
    val backoffMultiplier: Double = 1.45,
    val maxAttempts: Int = 30,
    val maxTotalWaitMs: Long = 90_000L
)

data class DubbingUiState(
    val sourceMode: DubbingSourceMode = DubbingSourceMode.MANUAL_TEXT,
    val text: String = "",
    val maxCharacters: Int = 2000,
    val language: String = "vi-VN",
    val speechSpeed: Float = 1.0f,
    val concurrencyThreads: Int = 2,
    val srtSourceLabel: String = "",
    val srtCues: List<DubbingCueItem> = emptyList(),
    val voicesState: VoicesLoadState = VoicesLoadState.Loading,
    val selectedVoiceId: String? = null,
    val textValidationError: String? = null,
    val jobState: DubbingJobState = DubbingJobState.Idle,
    val playbackState: AudioPlaybackUiState = AudioPlaybackUiState(),
    val isSavingAudio: Boolean = false,
    val lastSavedSummary: String? = null,
    val lastSaveError: String? = null,
    val snackbarMessage: String? = null
) {
    val selectedVoice: VoiceOption?
        get() = (voicesState as? VoicesLoadState.Loaded)
            ?.voices
            ?.firstOrNull { it.id == selectedVoiceId }

    val isBusy: Boolean
        get() = jobState is DubbingJobState.Submitting ||
            jobState is DubbingJobState.Polling ||
            jobState is DubbingJobState.BatchRunning

    val succeededSrtUrls: List<String>
        get() = srtCues.mapNotNull { (it.state as? CueDubbingState.Succeeded)?.audioUrl }

    val activeDownloadableUrls: List<String>
        get() = when (sourceMode) {
            DubbingSourceMode.MANUAL_TEXT -> {
                listOfNotNull((jobState as? DubbingJobState.Succeeded)?.audioUrl)
            }
            DubbingSourceMode.SUBTITLE_SRT -> succeededSrtUrls
        }

    /**
     * Prefers cached local MP3 file paths when available so saving/exporting never fails
     * even if backend temporary HTTPS links expire or network drops.
     */
    val activeAudioSources: List<String>
        get() = when (sourceMode) {
            DubbingSourceMode.MANUAL_TEXT -> {
                val ok = jobState as? DubbingJobState.Succeeded ?: return emptyList()
                val local = ok.localAudioPath?.takeIf { File(it).exists() && File(it).length() > 0L }
                listOf(local ?: ok.audioUrl)
            }
            DubbingSourceMode.SUBTITLE_SRT -> {
                srtCues.mapNotNull { cue ->
                    val ok = cue.state as? CueDubbingState.Succeeded ?: return@mapNotNull null
                    val local = ok.localAudioPath?.takeIf { File(it).exists() && File(it).length() > 0L }
                    local ?: ok.audioUrl
                }
            }
        }

    val failedSrtCount: Int
        get() = srtCues.count { it.state is CueDubbingState.Failed }
}

private sealed interface SingleSynthesisOutcome {
    data class Success(
        val jobId: String,
        val audioUrl: String,
        val localAudioPath: String? = null
    ) : SingleSynthesisOutcome
    data class Failure(val message: String) : SingleSynthesisOutcome
}

class DubbingCoordinator(
    private val scope: CoroutineScope,
    private val repository: TtsRepository,
    private val audioPlayer: TtsAudioPlayer,
    private val pollingConfig: TtsPollingConfig = TtsPollingConfig(),
    private val cacheDirProvider: () -> File? = { null },
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val _uiState = MutableStateFlow(DubbingUiState())
    val uiState: StateFlow<DubbingUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var voicesJob: Job? = null
    private var playbackCollectJob: Job? = null

    init {
        playbackCollectJob = scope.launch {
            audioPlayer.playbackState.collect { playback ->
                _uiState.update { it.copy(playbackState = playback) }
            }
        }
    }

    fun setSourceMode(mode: DubbingSourceMode) {
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                sourceMode = mode,
                textValidationError = null
            )
        }
    }

    fun setSpeechSpeed(speed: Float) {
        val snapped = ((speed.coerceIn(0.75f, 1.6f) * 20f).roundToInt() / 20f)
        _uiState.update { it.copy(speechSpeed = snapped) }
        audioPlayer.setPlaybackSpeed(snapped)
    }

    fun setConcurrencyThreads(threads: Int) {
        if (_uiState.value.isBusy) return
        val safe = threads.coerceIn(1, 5)
        _uiState.update { it.copy(concurrencyThreads = safe) }
    }

    fun updateText(newText: String) {
        val clipped = if (newText.length > _uiState.value.maxCharacters) {
            newText.take(_uiState.value.maxCharacters)
        } else {
            newText
        }
        _uiState.update {
            it.copy(
                text = clipped,
                textValidationError = null
            )
        }
    }

    fun importScript(scriptText: String) {
        val cleaned = scriptText.trim()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Chưa có lời phụ đề nào để nạp sang Lồng tiếng AI.") }
            return
        }
        val maxLen = _uiState.value.maxCharacters
        val truncated = cleaned.length > maxLen
        val value = if (truncated) cleaned.take(maxLen) else cleaned
        _uiState.update {
            it.copy(
                sourceMode = DubbingSourceMode.MANUAL_TEXT,
                text = value,
                textValidationError = null,
                snackbarMessage = if (truncated) {
                    "Đã nạp lời phụ đề (cắt gọn ở mức $maxLen ký tự)."
                } else {
                    "Đã nạp lời phụ đề từ Studio sang Lồng tiếng AI."
                }
            )
        }
    }

    fun loadSrtFromStudio(cues: List<SubtitleCue>) {
        if (_uiState.value.isBusy) return
        val items = SrtDubbingParser.fromStudioCues(cues)
        if (items.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = "Tab Trích xuất chưa có phụ đề hợp lệ để tạo giọng đọc.")
            }
            return
        }
        audioPlayer.stop()
        _uiState.update {
            it.copy(
                sourceMode = DubbingSourceMode.SUBTITLE_SRT,
                srtSourceLabel = "Phụ đề từ tab Trích xuất (${items.size} câu)",
                srtCues = items,
                textValidationError = null,
                jobState = DubbingJobState.Idle,
                snackbarMessage = "Đã nạp ${items.size} câu phụ đề vào hàng đợi Lồng tiếng SRT."
            )
        }
    }

    fun loadSrtFromUri(context: Context, uri: Uri) {
        if (_uiState.value.isBusy) return
        scope.launch {
            repository.readSrtFileFromUri(context, uri)
                .onSuccess { (fileName, content) ->
                    val parsed = SrtDubbingParser.parseSrt(content)
                    if (parsed.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                snackbarMessage = "Không tìm thấy câu phụ đề hợp lệ trong tệp '$fileName'."
                            )
                        }
                        return@onSuccess
                    }
                    audioPlayer.stop()
                    _uiState.update {
                        it.copy(
                            sourceMode = DubbingSourceMode.SUBTITLE_SRT,
                            srtSourceLabel = "$fileName (${parsed.size} câu)",
                            srtCues = parsed,
                            textValidationError = null,
                            jobState = DubbingJobState.Idle,
                            snackbarMessage = "Đã đọc ${parsed.size} câu phụ đề từ $fileName!"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = err.message ?: "Không thể đọc tệp phụ đề .SRT."
                        )
                    }
                }
        }
    }

    fun selectVoice(voiceId: String) {
        _uiState.update { it.copy(selectedVoiceId = voiceId) }
    }

    fun loadVoices(forceRefresh: Boolean = false) {
        if (!forceRefresh && _uiState.value.voicesState is VoicesLoadState.Loaded) {
            return
        }
        voicesJob?.cancel()
        voicesJob = scope.launch {
            _uiState.update { it.copy(voicesState = VoicesLoadState.Loading) }
            val result = repository.fetchVoices(_uiState.value.language)
            result.onSuccess { voices ->
                _uiState.update { state ->
                    val currentValid = voices.any { it.id == state.selectedVoiceId }
                    val nextSelected = if (currentValid) {
                        state.selectedVoiceId
                    } else {
                        voices.firstOrNull()?.id
                    }
                    state.copy(
                        voicesState = VoicesLoadState.Loaded(voices),
                        selectedVoiceId = nextSelected
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        voicesState = VoicesLoadState.Error(
                            err.message ?: "Không thể tải danh sách giọng đọc từ máy chủ."
                        )
                    )
                }
            }
        }
    }

    fun generateDubbing() {
        val state = _uiState.value
        when (state.sourceMode) {
            DubbingSourceMode.MANUAL_TEXT -> generateSingleTextDubbing(state)
            DubbingSourceMode.SUBTITLE_SRT -> generateSrtBatch(retryFailedOnly = false)
        }
    }

    fun retryFailedSrtCues() {
        if (_uiState.value.isBusy) return
        generateSrtBatch(retryFailedOnly = true)
    }

    fun retrySingleSrtCue(cuePosition: Int) {
        val state = _uiState.value
        if (state.isBusy) return
        val voice = state.selectedVoice ?: return
        val targetCue = state.srtCues.getOrNull(cuePosition) ?: return

        activeJob?.cancel()
        activeJob = scope.launch {
            updateCueState(cuePosition, CueDubbingState.Queued)
            _uiState.update {
                it.copy(
                    jobState = DubbingJobState.BatchRunning(
                        totalCues = 1,
                        completedCues = 0,
                        failedCues = 0,
                        activeThreads = 1
                    )
                )
            }
            val outcome = synthesizeAndPollSingle(
                text = targetCue.text,
                voiceId = voice.id,
                language = state.language,
                speed = state.speechSpeed,
                cachePrefix = "cue_${cuePosition}",
                onStatusPoll = { status, _, _ ->
                    val cueState = if (status == TtsJobStatus.PROCESSING) {
                        CueDubbingState.Processing
                    } else {
                        CueDubbingState.Queued
                    }
                    updateCueState(cuePosition, cueState)
                }
            )
            when (outcome) {
                is SingleSynthesisOutcome.Success -> {
                    updateCueState(
                        cuePosition,
                        CueDubbingState.Succeeded(outcome.audioUrl, outcome.localAudioPath)
                    )
                    finalizeBatchStateAndLoadPlayer(autoPlay = false)
                }
                is SingleSynthesisOutcome.Failure -> {
                    updateCueState(cuePosition, CueDubbingState.Failed(outcome.message))
                    finalizeBatchStateAndLoadPlayer(autoPlay = false)
                }
            }
        }
    }

    private fun generateSingleTextDubbing(state: DubbingUiState) {
        val trimmedText = state.text.trim()
        if (trimmedText.isEmpty()) {
            _uiState.update {
                it.copy(textValidationError = "Vui lòng nhập văn bản cần đọc trước khi tạo lồng tiếng.")
            }
            return
        }
        val voice = state.selectedVoice
        if (voice == null) {
            _uiState.update {
                it.copy(
                    jobState = DubbingJobState.Error(
                        message = "Chưa chọn giọng đọc hợp lệ. Hãy tải lại danh sách giọng và chọn một giọng đọc.",
                        canRetry = true
                    )
                )
            }
            return
        }

        activeJob?.cancel()
        audioPlayer.stop()

        activeJob = scope.launch {
            _uiState.update {
                it.copy(
                    textValidationError = null,
                    jobState = DubbingJobState.Submitting
                )
            }

            val outcome = synthesizeAndPollSingle(
                text = trimmedText,
                voiceId = voice.id,
                language = state.language,
                speed = state.speechSpeed,
                cachePrefix = "single",
                onCreated = { jobId, initialStatus ->
                    _uiState.update {
                        it.copy(
                            jobState = DubbingJobState.Polling(
                                jobId = jobId,
                                status = initialStatus,
                                attempt = 0,
                                elapsedMs = 0L
                            )
                        )
                    }
                },
                onStatusPoll = { status, attempt, elapsedMs ->
                    _uiState.update { current ->
                        val prevJobId = (current.jobState as? DubbingJobState.Polling)?.jobId.orEmpty()
                        current.copy(
                            jobState = DubbingJobState.Polling(
                                jobId = prevJobId,
                                status = status,
                                attempt = attempt,
                                elapsedMs = elapsedMs
                            )
                        )
                    }
                }
            )

            when (outcome) {
                is SingleSynthesisOutcome.Success -> {
                    _uiState.update {
                        it.copy(
                            jobState = DubbingJobState.Succeeded(
                                jobId = outcome.jobId,
                                audioUrl = outcome.audioUrl,
                                localAudioPath = outcome.localAudioPath
                            ),
                            lastSavedSummary = null,
                            lastSaveError = null,
                            snackbarMessage = "Đã tạo xong giọng đọc AI!"
                        )
                    }
                    audioPlayer.loadAndPlay(
                        outcome.localAudioPath ?: outcome.audioUrl,
                        _uiState.value.speechSpeed
                    )
                }

                is SingleSynthesisOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            jobState = DubbingJobState.Error(
                                message = outcome.message,
                                canRetry = true
                            )
                        )
                    }
                }
            }
        }
    }

    private fun generateSrtBatch(retryFailedOnly: Boolean) {
        val state = _uiState.value
        if (state.srtCues.isEmpty()) {
            _uiState.update {
                it.copy(
                    jobState = DubbingJobState.Error(
                        message = "Chưa có phụ đề nào. Hãy chọn tệp .SRT hoặc nạp từ tab Trích xuất.",
                        canRetry = false
                    )
                )
            }
            return
        }
        val voice = state.selectedVoice
        if (voice == null) {
            _uiState.update {
                it.copy(
                    jobState = DubbingJobState.Error(
                        message = "Chưa chọn giọng đọc hợp lệ. Hãy tải lại danh sách giọng và chọn một giọng đọc.",
                        canRetry = true
                    )
                )
            }
            return
        }

        val targetPositions = if (retryFailedOnly) {
            state.srtCues.mapIndexedNotNull { idx, cue ->
                if (cue.state is CueDubbingState.Failed || cue.state is CueDubbingState.Idle) idx else null
            }
        } else {
            state.srtCues.indices.toList()
        }

        if (targetPositions.isEmpty()) {
            finalizeBatchStateAndLoadPlayer(autoPlay = true)
            return
        }

        activeJob?.cancel()
        audioPlayer.stop()

        val initialCues = if (retryFailedOnly) {
            state.srtCues.mapIndexed { idx, cue ->
                if (idx in targetPositions) cue.copy(state = CueDubbingState.Queued) else cue
            }
        } else {
            state.srtCues.map { it.copy(state = CueDubbingState.Queued) }
        }

        val threads = state.concurrencyThreads.coerceIn(1, 5)
        val totalToProcess = targetPositions.size

        _uiState.update {
            it.copy(
                textValidationError = null,
                srtCues = initialCues,
                jobState = DubbingJobState.BatchRunning(
                    totalCues = totalToProcess,
                    completedCues = 0,
                    failedCues = 0,
                    activeThreads = threads
                )
            )
        }

        activeJob = scope.launch {
            val semaphore = Semaphore(permits = threads)
            val progressLock = Any()
            var finishedCount = 0
            var failedCount = 0

            coroutineScope {
                targetPositions.map { pos ->
                    async {
                        semaphore.withPermit {
                            val cueText = _uiState.value.srtCues.getOrNull(pos)?.text.orEmpty()
                            val outcome = synthesizeAndPollSingle(
                                text = cueText,
                                voiceId = voice.id,
                                language = _uiState.value.language,
                                speed = _uiState.value.speechSpeed,
                                cachePrefix = "cue_$pos",
                                onStatusPoll = { status, _, _ ->
                                    val nextCueState = if (status == TtsJobStatus.PROCESSING) {
                                        CueDubbingState.Processing
                                    } else {
                                        CueDubbingState.Queued
                                    }
                                    updateCueState(pos, nextCueState)
                                }
                            )
                            when (outcome) {
                                is SingleSynthesisOutcome.Success -> {
                                    updateCueState(
                                        pos,
                                        CueDubbingState.Succeeded(outcome.audioUrl, outcome.localAudioPath)
                                    )
                                }
                                is SingleSynthesisOutcome.Failure -> {
                                    updateCueState(pos, CueDubbingState.Failed(outcome.message))
                                }
                            }
                            synchronized(progressLock) {
                                finishedCount++
                                if (outcome is SingleSynthesisOutcome.Failure) {
                                    failedCount++
                                }
                                val doneSnapshot = finishedCount
                                val failSnapshot = failedCount
                                _uiState.update { current ->
                                    current.copy(
                                        jobState = DubbingJobState.BatchRunning(
                                            totalCues = totalToProcess,
                                            completedCues = doneSnapshot,
                                            failedCues = failSnapshot,
                                            activeThreads = threads
                                        )
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            finalizeBatchStateAndLoadPlayer(autoPlay = true)
        }
    }

    private fun finalizeBatchStateAndLoadPlayer(autoPlay: Boolean) {
        val currentState = _uiState.value
        val cues = currentState.srtCues
        val succeededStates = cues.mapNotNull { it.state as? CueDubbingState.Succeeded }
        val succeededUrls = succeededStates.map { it.audioUrl }
        val playSources = succeededStates.map { s ->
            val local = s.localAudioPath?.takeIf { File(it).exists() && File(it).length() > 0L }
            local ?: s.audioUrl
        }
        val failedCount = cues.count { it.state is CueDubbingState.Failed }

        if (succeededUrls.isEmpty()) {
            val firstError = cues.firstNotNullOfOrNull { (it.state as? CueDubbingState.Failed)?.message }
                ?: "Không thể tạo audio cho phụ đề đã chọn."
            _uiState.update {
                it.copy(
                    jobState = DubbingJobState.Error(
                        message = firstError,
                        canRetry = true
                    )
                )
            }
            return
        }

        val summaryMessage = if (failedCount == 0) {
            "Đã tạo xong giọng đọc cho toàn bộ ${succeededUrls.size} câu phụ đề!"
        } else {
            "Hoàn tất ${succeededUrls.size}/${cues.size} câu ($failedCount câu lỗi, bạn có thể bấm Thử lại câu lỗi)."
        }

        _uiState.update {
            it.copy(
                jobState = DubbingJobState.BatchCompleted(
                    totalCues = cues.size,
                    succeededUrls = succeededUrls,
                    failedCues = failedCount
                ),
                lastSavedSummary = null,
                lastSaveError = null,
                snackbarMessage = summaryMessage
            )
        }
        if (autoPlay) {
            audioPlayer.loadPlaylistAndPlay(playSources, _uiState.value.speechSpeed)
        }
    }

    private fun updateCueState(position: Int, newState: CueDubbingState) {
        _uiState.update { current ->
            if (position !in current.srtCues.indices) return@update current
            val mutable = current.srtCues.toMutableList()
            mutable[position] = mutable[position].copy(state = newState)
            current.copy(srtCues = mutable)
        }
    }

    private suspend fun synthesizeAndPollSingle(
        text: String,
        voiceId: String,
        language: String,
        speed: Float,
        cachePrefix: String = "tts",
        onCreated: (jobId: String, initialStatus: TtsJobStatus) -> Unit = { _, _ -> },
        onStatusPoll: (status: TtsJobStatus, attempt: Int, elapsedMs: Long) -> Unit = { _, _, _ -> }
    ): SingleSynthesisOutcome {
        val created = repository.createTtsJob(
            text = text,
            voiceId = voiceId,
            language = language,
            speed = speed
        ).getOrElse { err ->
            return SingleSynthesisOutcome.Failure(
                err.message ?: "Không thể gửi yêu cầu tạo lồng tiếng tới máy chủ."
            )
        }

        val jobId = created.job_id
        val initialStatus = TtsJobStatus.fromWire(created.status) ?: TtsJobStatus.QUEUED
        onCreated(jobId, initialStatus)

        val startedAtMs = clockMs()
        var nextDelayMs = pollingConfig.initialDelayMs
        var attempt = 0

        try {
            while (attempt < pollingConfig.maxAttempts) {
                val elapsedBeforeWait = (clockMs() - startedAtMs).coerceAtLeast(0L)
                if (elapsedBeforeWait >= pollingConfig.maxTotalWaitMs) {
                    return SingleSynthesisOutcome.Failure(
                        "Quá thời gian chờ hoàn tất tác vụ lồng tiếng trên máy chủ. Vui lòng thử lại."
                    )
                }

                delay(nextDelayMs)
                attempt++
                nextDelayMs = (nextDelayMs * pollingConfig.backoffMultiplier)
                    .roundToLong()
                    .coerceAtMost(pollingConfig.maxDelayMs)

                val statusDto = repository.getTtsJobStatus(jobId).getOrElse { err ->
                    return SingleSynthesisOutcome.Failure(
                        err.message ?: "Mất kết nối khi theo dõi trạng thái lồng tiếng."
                    )
                }

                val elapsedNow = (clockMs() - startedAtMs).coerceAtLeast(0L)
                when (val parsedStatus = TtsJobStatus.fromWire(statusDto.status)) {
                    TtsJobStatus.QUEUED, TtsJobStatus.PROCESSING -> {
                        onStatusPoll(parsedStatus, attempt, elapsedNow)
                    }

                    TtsJobStatus.SUCCEEDED -> {
                        val audioUrl = statusDto.audio_url?.trim().orEmpty()
                        if (!BackendUrlValidator.isValidAudioHttpsUrl(audioUrl)) {
                            return SingleSynthesisOutcome.Failure(
                                "Máy chủ báo hoàn tất nhưng không trả về URL âm thanh HTTPS hợp lệ."
                            )
                        }
                        val cachedFile = cacheDirProvider()?.let { baseDir ->
                            val outFile = File(File(baseDir, "dubbing_tts"), "${cachePrefix}_$jobId.mp3")
                            repository.downloadAudioToFile(audioUrl, outFile).getOrNull()
                        }
                        return SingleSynthesisOutcome.Success(
                            jobId = jobId,
                            audioUrl = audioUrl,
                            localAudioPath = cachedFile?.absolutePath
                        )
                    }

                    TtsJobStatus.FAILED -> {
                        val safeError = statusDto.error
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?: "Tác vụ tạo lồng tiếng thất bại trên máy chủ."
                        return SingleSynthesisOutcome.Failure(safeError)
                    }

                    null -> {
                        return SingleSynthesisOutcome.Failure(
                            "Máy chủ trả về trạng thái không hợp lệ: '${statusDto.status}'."
                        )
                    }
                }
            }

            return SingleSynthesisOutcome.Failure(
                "Đã vượt quá số lần kiểm tra trạng thái (${pollingConfig.maxAttempts} lần). Vui lòng thử lại."
            )
        } catch (cancel: CancellationException) {
            throw cancel
        }
    }

    fun playCueAtPosition(cuePosition: Int) {
        val cues = _uiState.value.srtCues
        if (cuePosition !in cues.indices) return
        val targetCue = cues[cuePosition]
        if (targetCue.state !is CueDubbingState.Succeeded) return

        val succeededSources = cues.mapNotNull { cue ->
            val ok = cue.state as? CueDubbingState.Succeeded ?: return@mapNotNull null
            val local = ok.localAudioPath?.takeIf { File(it).exists() && File(it).length() > 0L }
            local ?: ok.audioUrl
        }
        val trackOffset = cues.take(cuePosition).count { it.state is CueDubbingState.Succeeded }

        val playback = _uiState.value.playbackState
        if (!playback.isLoaded || playback.trackCount != succeededSources.size) {
            audioPlayer.loadPlaylistAndPlay(succeededSources, _uiState.value.speechSpeed)
        }
        audioPlayer.jumpToTrack(trackOffset)
    }

    fun playAllSucceededSrtCues() {
        val sources = _uiState.value.activeAudioSources
        if (sources.isNotEmpty()) {
            audioPlayer.loadPlaylistAndPlay(sources, _uiState.value.speechSpeed)
        }
    }

    fun cancelGeneration() {
        activeJob?.cancel()
        activeJob = null
        _uiState.update { state ->
            if (!state.isBusy) return@update state
            val resetCues = state.srtCues.map { cue ->
                if (cue.state is CueDubbingState.Queued || cue.state is CueDubbingState.Processing) {
                    cue.copy(state = CueDubbingState.Idle)
                } else {
                    cue
                }
            }
            state.copy(
                srtCues = resetCues,
                jobState = DubbingJobState.Idle,
                snackbarMessage = "Đã hủy yêu cầu tạo lồng tiếng."
            )
        }
    }

    fun togglePlayPause() = audioPlayer.togglePlayPause()

    fun seekAudio(positionMs: Long) = audioPlayer.seekTo(positionMs)

    fun replayAudio() = audioPlayer.replay()

    fun saveAudioToMediaStore(context: Context, onFallbackSafRequired: () -> Unit = {}) {
        val sources = _uiState.value.activeAudioSources
        if (sources.isEmpty() || _uiState.value.isSavingAudio) return

        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            onFallbackSafRequired()
            return
        }

        scope.launch {
            _uiState.update { it.copy(isSavingAudio = true, lastSaveError = null) }
            val fileName = suggestedAudioFileName()
            repository.saveAudioPlaylistToMediaStore(context, sources, fileName)
                .onSuccess { saved ->
                    val kb = (saved.fileSizeBytes / 1024L).coerceAtLeast(1L)
                    val msg = "Đã lưu vào ${saved.displayLocation} ($kb KB)!"
                    _uiState.update {
                        it.copy(
                            isSavingAudio = false,
                            lastSavedSummary = msg,
                            lastSaveError = null,
                            snackbarMessage = msg
                        )
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Không thể lưu tệp âm thanh vào bộ nhớ máy."
                    _uiState.update {
                        it.copy(
                            isSavingAudio = false,
                            lastSaveError = msg,
                            snackbarMessage = msg
                        )
                    }
                }
        }
    }

    fun saveAudioToUri(context: Context, destinationUri: Uri) {
        val sources = _uiState.value.activeAudioSources
        if (sources.isEmpty() || _uiState.value.isSavingAudio) return

        scope.launch {
            _uiState.update { it.copy(isSavingAudio = true, lastSaveError = null) }
            repository.saveAudioPlaylistToUri(context, sources, destinationUri)
                .onSuccess { bytes ->
                    val kb = (bytes / 1024L).coerceAtLeast(1L)
                    val msg = if (sources.size > 1) {
                        "Đã ghép & lưu ${sources.size} đoạn audio ($kb KB)!"
                    } else {
                        "Đã lưu tệp âm thanh lồng tiếng ($kb KB)!"
                    }
                    _uiState.update {
                        it.copy(
                            isSavingAudio = false,
                            lastSavedSummary = msg,
                            lastSaveError = null,
                            snackbarMessage = msg
                        )
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Không thể lưu tệp âm thanh."
                    _uiState.update {
                        it.copy(
                            isSavingAudio = false,
                            lastSaveError = msg,
                            snackbarMessage = msg
                        )
                    }
                }
        }
    }

    fun prepareShareAudio(context: Context, onReady: (Uri) -> Unit) {
        val sources = _uiState.value.activeAudioSources
        if (sources.isEmpty() || _uiState.value.isSavingAudio) return

        scope.launch {
            _uiState.update { it.copy(isSavingAudio = true, lastSaveError = null) }
            repository.createShareableAudioUri(context, sources, suggestedAudioFileName())
                .onSuccess { uri ->
                    _uiState.update { it.copy(isSavingAudio = false) }
                    onReady(uri)
                }
                .onFailure { err ->
                    val msg = err.message ?: "Không thể tạo tệp MP3 để chia sẻ."
                    _uiState.update {
                        it.copy(
                            isSavingAudio = false,
                            lastSaveError = msg,
                            snackbarMessage = msg
                        )
                    }
                }
        }
    }

    fun suggestedAudioFileName(): String {
        val state = _uiState.value
        return when (state.sourceMode) {
            DubbingSourceMode.SUBTITLE_SRT -> "hansub_srt_dubbing_${state.srtCues.size}cau.mp3"
            DubbingSourceMode.MANUAL_TEXT -> {
                val jobIdPrefix = (state.jobState as? DubbingJobState.Succeeded)
                    ?.jobId
                    ?.take(8)
                    ?: "ai"
                "hansub_dubbing_${jobIdPrefix}.mp3"
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun release() {
        activeJob?.cancel()
        voicesJob?.cancel()
        playbackCollectJob?.cancel()
        audioPlayer.release()
    }
}

class DubbingViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val coordinator = DubbingCoordinator(
        scope = viewModelScope,
        repository = BackendTtsRepository(),
        audioPlayer = Media3TtsAudioPlayer(appContext),
        cacheDirProvider = { appContext.cacheDir }
    )

    val uiState: StateFlow<DubbingUiState> = coordinator.uiState

    init {
        coordinator.loadVoices()
    }

    fun setSourceMode(mode: DubbingSourceMode) = coordinator.setSourceMode(mode)

    fun setSpeechSpeed(speed: Float) = coordinator.setSpeechSpeed(speed)

    fun setConcurrencyThreads(threads: Int) = coordinator.setConcurrencyThreads(threads)

    fun updateText(newText: String) = coordinator.updateText(newText)

    fun importScript(scriptText: String) = coordinator.importScript(scriptText)

    fun loadSrtFromStudio(cues: List<SubtitleCue>) = coordinator.loadSrtFromStudio(cues)

    fun loadSrtFromUri(uri: Uri) = coordinator.loadSrtFromUri(appContext, uri)

    fun selectVoice(voiceId: String) = coordinator.selectVoice(voiceId)

    fun refreshVoices() = coordinator.loadVoices(forceRefresh = true)

    fun generateDubbing() = coordinator.generateDubbing()

    fun retryFailedSrtCues() = coordinator.retryFailedSrtCues()

    fun retrySingleSrtCue(cuePosition: Int) = coordinator.retrySingleSrtCue(cuePosition)

    fun playCueAtPosition(cuePosition: Int) = coordinator.playCueAtPosition(cuePosition)

    fun cancelGeneration() = coordinator.cancelGeneration()

    fun togglePlayPause() = coordinator.togglePlayPause()

    fun seekAudio(positionMs: Long) = coordinator.seekAudio(positionMs)

    fun replayAudio() = coordinator.replayAudio()

    fun saveAudioToMediaStore(onFallbackSafRequired: () -> Unit = {}) =
        coordinator.saveAudioToMediaStore(appContext, onFallbackSafRequired)

    fun saveAudioToUri(destinationUri: Uri) = coordinator.saveAudioToUri(appContext, destinationUri)

    fun prepareShareAudio(onReady: (Uri) -> Unit) = coordinator.prepareShareAudio(appContext, onReady)

    fun suggestedAudioFileName(): String = coordinator.suggestedAudioFileName()

    fun consumeSnackbar() = coordinator.consumeSnackbar()

    override fun onCleared() {
        super.onCleared()
        coordinator.release()
    }
}
