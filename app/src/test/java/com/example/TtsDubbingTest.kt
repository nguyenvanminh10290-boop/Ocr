package com.example

import android.content.Context
import android.net.Uri
import com.example.tts.AudioPlaybackUiState
import com.example.tts.BackendTtsRepository
import com.example.tts.BackendUrlValidator
import com.example.tts.DubbingJobState
import com.example.tts.TtsAudioPlayer
import com.example.tts.TtsBackendApi
import com.example.tts.TtsCreateRequestDto
import com.example.tts.TtsCreateResponseDto
import com.example.tts.TtsJobStatus
import com.example.tts.TtsJobStatusResponseDto
import com.example.tts.TtsRepository
import com.example.tts.VoiceDto
import com.example.tts.VoiceOption
import com.example.tts.VoicesLoadState
import com.example.tts.VoicesResponseDto
import com.example.ui.DubbingCoordinator
import com.example.ui.TtsPollingConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

private class FakeTtsAudioPlayer : TtsAudioPlayer {
    private val _state = MutableStateFlow(AudioPlaybackUiState())
    override val playbackState: StateFlow<AudioPlaybackUiState> = _state.asStateFlow()

    val loadedUrls = mutableListOf<String>()
    var stopCount = 0

    override fun loadAndPlay(audioUrl: String) {
        loadedUrls += audioUrl
        _state.value = AudioPlaybackUiState(
            isLoaded = true,
            isPlaying = true,
            durationMs = 4500L
        )
    }

    override fun togglePlayPause() {
        _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
    }

    override fun seekTo(positionMs: Long) {
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    override fun replay() {
        _state.value = _state.value.copy(positionMs = 0L, isPlaying = true, hasEnded = false)
    }

    override fun stop() {
        stopCount++
        _state.value = AudioPlaybackUiState()
    }

    override fun release() = Unit
}

private class ScriptedTtsRepository(
    private val voicesResult: Result<List<VoiceOption>> = Result.success(
        listOf(VoiceOption("BV421_vivn_streaming", "Nhỏ Ngọt Ngào", "vi-VN"))
    ),
    private val createResult: Result<TtsCreateResponseDto> = Result.success(
        TtsCreateResponseDto(job_id = "job-123", status = "queued")
    ),
    private val pollSequence: List<Result<TtsJobStatusResponseDto>> = emptyList()
) : TtsRepository {
    var createCalls = 0
    private var pollIndex = 0

    override suspend fun fetchVoices(language: String): Result<List<VoiceOption>> = voicesResult

    override suspend fun createTtsJob(
        text: String,
        voiceId: String,
        language: String
    ): Result<TtsCreateResponseDto> {
        createCalls++
        return createResult
    }

    override suspend fun getTtsJobStatus(jobId: String): Result<TtsJobStatusResponseDto> {
        val next = if (pollSequence.isEmpty()) {
            Result.success(TtsJobStatusResponseDto(jobId, "failed", error = "No mock status"))
        } else {
            val idx = pollIndex.coerceAtMost(pollSequence.lastIndex)
            pollIndex++
            pollSequence[idx]
        }
        return next
    }

    override suspend fun saveAudioToUri(
        context: Context,
        audioUrl: String,
        destinationUri: Uri
    ): Result<Long> = Result.success(1024L)
}

@OptIn(ExperimentalCoroutinesApi::class)
class TtsDubbingTest {

    @Test
    fun backendUrlValidatorEnforcesRealHttpsUrl() {
        assertTrue(BackendUrlValidator.validateHttpsBaseUrl("").isFailure)
        assertTrue(BackendUrlValidator.validateHttpsBaseUrl("https://BACKEND_BASE_URL").isFailure)
        assertTrue(BackendUrlValidator.validateHttpsBaseUrl("https://your-fastapi-backend.example.com").isFailure)
        assertTrue(BackendUrlValidator.validateHttpsBaseUrl("http://example.com").isFailure)

        val valid = BackendUrlValidator.validateHttpsBaseUrl("https://tts.hansub.app")
        assertTrue(valid.isSuccess)
        assertEquals("https://tts.hansub.app/", valid.getOrNull())

        val quotedValid = BackendUrlValidator.validateHttpsBaseUrl("\"https://tts.hansub.app/\"")
        assertTrue(quotedValid.isSuccess)
        assertEquals("https://tts.hansub.app/", quotedValid.getOrNull())
    }

    @Test
    fun repositoryParsesVoicesAndHttpErrorEnvelope() = runTest {
        val fakeApi = object : TtsBackendApi {
            override suspend fun getVoices(language: String): Response<VoicesResponseDto> {
                return Response.success(
                    VoicesResponseDto(
                        listOf(VoiceDto("BV074_streaming", "Thanh Niên Tự Tin", "vi-VN"))
                    )
                )
            }

            override suspend fun createTtsJob(request: TtsCreateRequestDto): Response<TtsCreateResponseDto> {
                val errBody = """{"detail":"Văn bản không được để trống."}"""
                    .toResponseBody("application/json".toMediaType())
                return Response.error(422, errBody)
            }

            override suspend fun getTtsJobStatus(jobId: String): Response<TtsJobStatusResponseDto> {
                return Response.success(TtsJobStatusResponseDto(jobId, "queued"))
            }
        }

        val repo = BackendTtsRepository(apiOverride = fakeApi)
        val voices = repo.fetchVoices("vi-VN").getOrThrow()
        assertEquals(1, voices.size)
        assertEquals("BV074_streaming", voices[0].id)

        val failedCreate = repo.createTtsJob("test", "BV074_streaming", "vi-VN")
        assertTrue(failedCreate.isFailure)
        assertEquals("Văn bản không được để trống.", failedCreate.exceptionOrNull()?.message)
    }

    @Test
    fun coordinatorRejectsBlankTextWithoutCallingBackend() = runTest {
        val repo = ScriptedTtsRepository()
        val player = FakeTtsAudioPlayer()
        val coordinator = DubbingCoordinator(
            scope = this,
            repository = repo,
            audioPlayer = player,
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L)
        )
        try {
            coordinator.loadVoices()
            advanceUntilIdle()

            coordinator.updateText("   ")
            coordinator.generateDubbing()
            advanceUntilIdle()

            assertEquals(0, repo.createCalls)
            assertTrue(coordinator.uiState.value.textValidationError != null)
            assertEquals(DubbingJobState.Idle, coordinator.uiState.value.jobState)
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun coordinatorHandlesQueuedProcessingSucceededAndAutoPlaysAudio() = runTest {
        val repo = ScriptedTtsRepository(
            pollSequence = listOf(
                Result.success(TtsJobStatusResponseDto("job-123", "queued")),
                Result.success(TtsJobStatusResponseDto("job-123", "processing")),
                Result.success(
                    TtsJobStatusResponseDto(
                        job_id = "job-123",
                        status = "succeeded",
                        audio_url = "https://tts.hansub.app/api/v1/tts/job-123/audio?expires=9999&sig=abc"
                    )
                )
            )
        )
        val player = FakeTtsAudioPlayer()
        val coordinator = DubbingCoordinator(
            scope = this,
            repository = repo,
            audioPlayer = player,
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L, maxAttempts = 10),
            clockMs = { testScheduler.currentTime }
        )
        try {
            coordinator.loadVoices()
            advanceUntilIdle()
            assertTrue(coordinator.uiState.value.voicesState is VoicesLoadState.Loaded)
            assertEquals("BV421_vivn_streaming", coordinator.uiState.value.selectedVoiceId)

            coordinator.updateText("Xin chào các bạn đã quay lại kênh.")
            coordinator.generateDubbing()
            advanceUntilIdle()

            val state = coordinator.uiState.value
            assertNull(state.textValidationError)
            assertTrue(state.jobState is DubbingJobState.Succeeded)
            assertEquals(1, player.loadedUrls.size)
            assertTrue(player.loadedUrls[0].startsWith("https://tts.hansub.app/api/v1/tts/job-123/audio"))
            assertTrue(state.playbackState.isPlaying)
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun coordinatorSurfacesFailedJobAndMissingAudioUrlErrorsSafely() = runTest {
        val failedRepo = ScriptedTtsRepository(
            pollSequence = listOf(
                Result.success(TtsJobStatusResponseDto("job-123", "processing")),
                Result.success(
                    TtsJobStatusResponseDto(
                        job_id = "job-123",
                        status = "failed",
                        error = "Giọng đọc không khả dụng."
                    )
                )
            )
        )
        val player = FakeTtsAudioPlayer()
        val failedCoordinator = DubbingCoordinator(
            scope = this,
            repository = failedRepo,
            audioPlayer = player,
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L),
            clockMs = { testScheduler.currentTime }
        )
        try {
            failedCoordinator.loadVoices()
            advanceUntilIdle()
            failedCoordinator.updateText("Kiểm tra lỗi backend")
            failedCoordinator.generateDubbing()
            advanceUntilIdle()

            val failedState = failedCoordinator.uiState.value.jobState as DubbingJobState.Error
            assertEquals("Giọng đọc không khả dụng.", failedState.message)
            assertTrue(failedState.canRetry)
            assertTrue(player.loadedUrls.isEmpty())
        } finally {
            failedCoordinator.release()
        }

        val missingUrlRepo = ScriptedTtsRepository(
            pollSequence = listOf(
                Result.success(TtsJobStatusResponseDto("job-123", "succeeded", audio_url = null))
            )
        )
        val missingUrlCoordinator = DubbingCoordinator(
            scope = this,
            repository = missingUrlRepo,
            audioPlayer = player,
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L),
            clockMs = { testScheduler.currentTime }
        )
        try {
            missingUrlCoordinator.loadVoices()
            advanceUntilIdle()
            missingUrlCoordinator.updateText("Kiểm tra thiếu URL")
            missingUrlCoordinator.generateDubbing()
            advanceUntilIdle()

            val missingErr = missingUrlCoordinator.uiState.value.jobState as DubbingJobState.Error
            assertTrue(missingErr.message.contains("URL"))
            assertTrue(missingErr.canRetry)
        } finally {
            missingUrlCoordinator.release()
        }
    }

    @Test
    fun coordinatorStopsAfterMaxPollingAttempts() = runTest {
        val stuckQueuedRepo = ScriptedTtsRepository(
            pollSequence = listOf(Result.success(TtsJobStatusResponseDto("job-123", "queued")))
        )
        val coordinator = DubbingCoordinator(
            scope = this,
            repository = stuckQueuedRepo,
            audioPlayer = FakeTtsAudioPlayer(),
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L, maxAttempts = 3),
            clockMs = { testScheduler.currentTime }
        )
        try {
            coordinator.loadVoices()
            advanceUntilIdle()
            coordinator.updateText("Kiểm tra giới hạn poll")
            coordinator.generateDubbing()
            advanceUntilIdle()

            val err = coordinator.uiState.value.jobState as DubbingJobState.Error
            assertTrue(err.message.contains("3"))
            assertFalse(coordinator.uiState.value.isBusy)
            assertEquals(TtsJobStatus.QUEUED, TtsJobStatus.fromWire("queued"))
        } finally {
            coordinator.release()
        }
    }
}
