package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tts.AudioPlaybackUiState
import com.example.tts.BackendTtsRepository
import com.example.tts.BackendUrlValidator
import com.example.tts.DubbingJobState
import com.example.tts.Media3TtsAudioPlayer
import com.example.tts.TtsAudioPlayer
import com.example.tts.TtsJobStatus
import com.example.tts.TtsRepository
import com.example.tts.VoiceOption
import com.example.tts.VoicesLoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

data class TtsPollingConfig(
    val initialDelayMs: Long = 800L,
    val maxDelayMs: Long = 4500L,
    val backoffMultiplier: Double = 1.45,
    val maxAttempts: Int = 30,
    val maxTotalWaitMs: Long = 90_000L
)

data class DubbingUiState(
    val text: String = "",
    val maxCharacters: Int = 2000,
    val language: String = "vi-VN",
    val voicesState: VoicesLoadState = VoicesLoadState.Loading,
    val selectedVoiceId: String? = null,
    val textValidationError: String? = null,
    val jobState: DubbingJobState = DubbingJobState.Idle,
    val playbackState: AudioPlaybackUiState = AudioPlaybackUiState(),
    val isSavingAudio: Boolean = false,
    val snackbarMessage: String? = null
) {
    val selectedVoice: VoiceOption?
        get() = (voicesState as? VoicesLoadState.Loaded)
            ?.voices
            ?.firstOrNull { it.id == selectedVoiceId }

    val isBusy: Boolean
        get() = jobState is DubbingJobState.Submitting || jobState is DubbingJobState.Polling
}

class DubbingCoordinator(
    private val scope: CoroutineScope,
    private val repository: TtsRepository,
    private val audioPlayer: TtsAudioPlayer,
    private val pollingConfig: TtsPollingConfig = TtsPollingConfig(),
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

            val created = repository.createTtsJob(
                text = trimmedText,
                voiceId = voice.id,
                language = state.language
            ).getOrElse { err ->
                _uiState.update {
                    it.copy(
                        jobState = DubbingJobState.Error(
                            message = err.message ?: "Không thể gửi yêu cầu tạo lồng tiếng tới máy chủ.",
                            canRetry = true
                        )
                    )
                }
                return@launch
            }

            val jobId = created.job_id
            val initialStatus = TtsJobStatus.fromWire(created.status) ?: TtsJobStatus.QUEUED
            val startedAtMs = clockMs()
            var nextDelayMs = pollingConfig.initialDelayMs
            var attempt = 0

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

            try {
                while (attempt < pollingConfig.maxAttempts) {
                    val elapsedBeforeWait = (clockMs() - startedAtMs).coerceAtLeast(0L)
                    if (elapsedBeforeWait >= pollingConfig.maxTotalWaitMs) {
                        _uiState.update {
                            it.copy(
                                jobState = DubbingJobState.Error(
                                    message = "Quá thời gian chờ hoàn tất tác vụ lồng tiếng trên máy chủ. Vui lòng thử lại.",
                                    canRetry = true
                                )
                            )
                        }
                        return@launch
                    }

                    delay(nextDelayMs)
                    attempt++
                    nextDelayMs = (nextDelayMs * pollingConfig.backoffMultiplier)
                        .roundToLong()
                        .coerceAtMost(pollingConfig.maxDelayMs)

                    val statusDto = repository.getTtsJobStatus(jobId).getOrElse { err ->
                        _uiState.update {
                            it.copy(
                                jobState = DubbingJobState.Error(
                                    message = err.message ?: "Mất kết nối khi theo dõi trạng thái lồng tiếng.",
                                    canRetry = true
                                )
                            )
                        }
                        return@launch
                    }

                    val elapsedNow = (clockMs() - startedAtMs).coerceAtLeast(0L)
                    when (val parsedStatus = TtsJobStatus.fromWire(statusDto.status)) {
                        TtsJobStatus.QUEUED, TtsJobStatus.PROCESSING -> {
                            _uiState.update {
                                it.copy(
                                    jobState = DubbingJobState.Polling(
                                        jobId = jobId,
                                        status = parsedStatus,
                                        attempt = attempt,
                                        elapsedMs = elapsedNow
                                    )
                                )
                            }
                        }

                        TtsJobStatus.SUCCEEDED -> {
                            val audioUrl = statusDto.audio_url?.trim().orEmpty()
                            if (!BackendUrlValidator.isValidAudioHttpsUrl(audioUrl)) {
                                _uiState.update {
                                    it.copy(
                                        jobState = DubbingJobState.Error(
                                            message = "Máy chủ báo hoàn tất nhưng không trả về URL âm thanh HTTPS hợp lệ.",
                                            canRetry = true
                                        )
                                    )
                                }
                                return@launch
                            }
                            _uiState.update {
                                it.copy(
                                    jobState = DubbingJobState.Succeeded(
                                        jobId = jobId,
                                        audioUrl = audioUrl
                                    ),
                                    snackbarMessage = "Đã tạo xong giọng đọc AI!"
                                )
                            }
                            audioPlayer.loadAndPlay(audioUrl)
                            return@launch
                        }

                        TtsJobStatus.FAILED -> {
                            val safeError = statusDto.error
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?: "Tác vụ tạo lồng tiếng thất bại trên máy chủ."
                            _uiState.update {
                                it.copy(
                                    jobState = DubbingJobState.Error(
                                        message = safeError,
                                        canRetry = true
                                    )
                                )
                            }
                            return@launch
                        }

                        null -> {
                            _uiState.update {
                                it.copy(
                                    jobState = DubbingJobState.Error(
                                        message = "Máy chủ trả về trạng thái không hợp lệ: '${statusDto.status}'.",
                                        canRetry = true
                                    )
                                )
                            }
                            return@launch
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        jobState = DubbingJobState.Error(
                            message = "Đã vượt quá số lần kiểm tra trạng thái (${pollingConfig.maxAttempts} lần). Vui lòng thử lại.",
                            canRetry = true
                        )
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            }
        }
    }

    fun cancelGeneration() {
        activeJob?.cancel()
        activeJob = null
        _uiState.update { state ->
            if (state.isBusy) {
                state.copy(
                    jobState = DubbingJobState.Idle,
                    snackbarMessage = "Đã hủy yêu cầu tạo lồng tiếng."
                )
            } else {
                state
            }
        }
    }

    fun togglePlayPause() = audioPlayer.togglePlayPause()

    fun seekAudio(positionMs: Long) = audioPlayer.seekTo(positionMs)

    fun replayAudio() = audioPlayer.replay()

    fun saveAudioToUri(context: Context, destinationUri: Uri) {
        val succeeded = _uiState.value.jobState as? DubbingJobState.Succeeded ?: return
        if (_uiState.value.isSavingAudio) return

        scope.launch {
            _uiState.update { it.copy(isSavingAudio = true) }
            repository.saveAudioToUri(context, succeeded.audioUrl, destinationUri)
                .onSuccess { bytes ->
                    val kb = (bytes / 1024L).coerceAtLeast(1L)
                    _uiState.update {
                        it.copy(
                            isSavingAudio = false,
                            snackbarMessage = "Đã lưu tệp âm thanh lồng tiếng ($kb KB)!"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSavingAudio = false,
                            snackbarMessage = err.message ?: "Không thể lưu tệp âm thanh."
                        )
                    }
                }
        }
    }

    fun suggestedAudioFileName(): String {
        val jobIdPrefix = (_uiState.value.jobState as? DubbingJobState.Succeeded)
            ?.jobId
            ?.take(8)
            ?: "ai"
        return "hansub_dubbing_${jobIdPrefix}.mp3"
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
        audioPlayer = Media3TtsAudioPlayer(appContext)
    )

    val uiState: StateFlow<DubbingUiState> = coordinator.uiState

    init {
        coordinator.loadVoices()
    }

    fun updateText(newText: String) = coordinator.updateText(newText)

    fun importScript(scriptText: String) = coordinator.importScript(scriptText)

    fun selectVoice(voiceId: String) = coordinator.selectVoice(voiceId)

    fun refreshVoices() = coordinator.loadVoices(forceRefresh = true)

    fun generateDubbing() = coordinator.generateDubbing()

    fun cancelGeneration() = coordinator.cancelGeneration()

    fun togglePlayPause() = coordinator.togglePlayPause()

    fun seekAudio(positionMs: Long) = coordinator.seekAudio(positionMs)

    fun replayAudio() = coordinator.replayAudio()

    fun saveAudioToUri(destinationUri: Uri) = coordinator.saveAudioToUri(appContext, destinationUri)

    fun suggestedAudioFileName(): String = coordinator.suggestedAudioFileName()

    fun consumeSnackbar() = coordinator.consumeSnackbar()

    override fun onCleared() {
        super.onCleared()
        coordinator.release()
    }
}
