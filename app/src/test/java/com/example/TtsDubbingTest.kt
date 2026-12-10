package com.example

import android.content.Context
import android.net.Uri
import com.example.model.SubtitleCue
import com.example.tts.AudioPlaybackUiState
import com.example.tts.BackendTtsRepository
import com.example.tts.BackendUrlValidator
import com.example.tts.CueDubbingState
import com.example.tts.DubbingJobState
import com.example.tts.DubbingSourceMode
import com.example.tts.Mp3Concatenator
import com.example.tts.SrtDubbingParser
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.util.concurrent.atomic.AtomicInteger

private class FakeTtsAudioPlayer : TtsAudioPlayer {
    private val _state = MutableStateFlow(AudioPlaybackUiState())
    override val playbackState: StateFlow<AudioPlaybackUiState> = _state.asStateFlow()

    val loadedPlaylists = mutableListOf<List<String>>()
    val loadedUrls = mutableListOf<String>()
    val speedUpdates = mutableListOf<Float>()
    val jumpedTracks = mutableListOf<Int>()
    var stopCount = 0

    override fun loadPlaylistAndPlay(audioUrls: List<String>, playbackSpeed: Float) {
        loadedPlaylists += audioUrls
        loadedUrls += audioUrls
        speedUpdates += playbackSpeed
        _state.value = AudioPlaybackUiState(
            isLoaded = true,
            isPlaying = true,
            durationMs = 4500L,
            speed = playbackSpeed,
            currentTrackIndex = 0,
            trackCount = audioUrls.size
        )
    }

    override fun setPlaybackSpeed(speed: Float) {
        speedUpdates += speed
        _state.update { it.copy(speed = speed) }
    }

    override fun jumpToTrack(trackIndex: Int) {
        jumpedTracks += trackIndex
        _state.update { it.copy(currentTrackIndex = trackIndex, isPlaying = true, hasEnded = false) }
    }

    override fun togglePlayPause() {
        _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
    }

    override fun seekTo(positionMs: Long) {
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    override fun replay() {
        _state.value = _state.value.copy(currentTrackIndex = 0, positionMs = 0L, isPlaying = true, hasEnded = false)
    }

    override fun stop() {
        stopCount++
        _state.value = AudioPlaybackUiState(speed = _state.value.speed)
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
    private val pollSequence: List<Result<TtsJobStatusResponseDto>> = emptyList(),
    private val onCustomJob: (suspend (text: String, voiceId: String, language: String, speed: Float, callIndex: Int) -> Result<TtsCreateResponseDto>)? = null,
    private val onCustomPoll: (suspend (jobId: String) -> Result<TtsJobStatusResponseDto>)? = null
) : TtsRepository {
    var createCalls = 0
    val recordedSpeeds = mutableListOf<Float>()
    val recordedTexts = mutableListOf<String>()
    private var pollIndex = 0

    override suspend fun fetchVoices(language: String): Result<List<VoiceOption>> = voicesResult

    override suspend fun createTtsJob(
        text: String,
        voiceId: String,
        language: String,
        speed: Float
    ): Result<TtsCreateResponseDto> {
        val currentIdx = createCalls
        createCalls++
        recordedSpeeds += speed
        recordedTexts += text
        if (onCustomJob != null) {
            return onCustomJob.invoke(text, voiceId, language, speed, currentIdx)
        }
        return createResult
    }

    override suspend fun getTtsJobStatus(jobId: String): Result<TtsJobStatusResponseDto> {
        if (onCustomPoll != null) {
            return onCustomPoll.invoke(jobId)
        }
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

    @Test
    fun srtParserStripsBomHtmlTagsAndConvertsStudioCues() {
        val rawSrt = """
            |${'\uFEFF'}1
            |00:00:01,250 --> 00:00:03,500
            |<i>Xin chào</i> các bạn
            |đang xem video!
            |
            |2
            |00:00:04.100 --> 00:00:06.900
            |<b>Hôm nay</b> chúng ta thử xe mới.
        """.trimMargin()

        val parsed = SrtDubbingParser.parseSrt(rawSrt)
        assertEquals(2, parsed.size)
        assertEquals(1, parsed[0].index)
        assertEquals(1250L, parsed[0].startMs)
        assertEquals(3500L, parsed[0].endMs)
        assertEquals("Xin chào các bạn đang xem video!", parsed[0].text)
        assertEquals("Hôm nay chúng ta thử xe mới.", parsed[1].text)

        val studioCues = listOf(
            SubtitleCue(index = 1, startMs = 0L, endMs = 1500L, text = "你好", translatedText = "Xin chào"),
            SubtitleCue(index = 2, startMs = 1500L, endMs = 3000L, text = "   ", translatedText = "   "),
            SubtitleCue(index = 3, startMs = 3000L, endMs = 4500L, text = "谢谢", translatedText = "")
        )
        val fromStudio = SrtDubbingParser.fromStudioCues(studioCues)
        assertEquals(2, fromStudio.size)
        assertEquals("Xin chào", fromStudio[0].text)
        assertEquals("谢谢", fromStudio[1].text)
    }

    @Test
    fun mp3ConcatenatorStripsIntermediateId3Tags() {
        val id3v2 = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            3, 0, 0, 0, 0, 0, 4,
            1, 2, 3, 4
        )
        val id3v1Trailer = ByteArray(128).apply {
            this[0] = 'T'.code.toByte()
            this[1] = 'A'.code.toByte()
            this[2] = 'G'.code.toByte()
        }
        val frame1 = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x10)
        val frame2 = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x20)

        val chunk1 = id3v2 + frame1 + id3v1Trailer
        val chunk2 = id3v2 + frame2

        val combined = Mp3Concatenator.combineStreams(listOf(chunk1, chunk2))
        val expected = id3v2 + frame1 + frame2
        assertArrayEquals(expected, combined)
    }

    @Test
    fun coordinatorRespectsConcurrencyLimitSpeedAndPartialRetryInSrtMode() = runTest {
        val activeCreates = AtomicInteger(0)
        val maxConcurrentSeen = AtomicInteger(0)
        var failSecondCueOnce = true

        val repo = ScriptedTtsRepository(
            onCustomJob = { text, _, _, _, callIdx ->
                val nowActive = activeCreates.incrementAndGet()
                maxConcurrentSeen.updateAndGet { prev -> maxOf(prev, nowActive) }
                delay(20L)
                activeCreates.decrementAndGet()
                if (failSecondCueOnce && text.contains("câu 2")) {
                    failSecondCueOnce = false
                    Result.failure(IllegalStateException("Lỗi tạm thời ở câu 2"))
                } else {
                    Result.success(TtsCreateResponseDto(job_id = "srt-job-$callIdx", status = "queued"))
                }
            },
            onCustomPoll = { jobId ->
                val activeNow = activeCreates.get()
                maxConcurrentSeen.updateAndGet { prev -> maxOf(prev, activeNow) }
                delay(10L)
                Result.success(
                    TtsJobStatusResponseDto(
                        job_id = jobId,
                        status = "succeeded",
                        audio_url = "https://tts.hansub.app/api/v1/tts/$jobId/audio?expires=9999&sig=sig"
                    )
                )
            }
        )
        val player = FakeTtsAudioPlayer()
        val coordinator = DubbingCoordinator(
            scope = this,
            repository = repo,
            audioPlayer = player,
            pollingConfig = TtsPollingConfig(initialDelayMs = 5L, maxDelayMs = 10L, maxAttempts = 5),
            clockMs = { testScheduler.currentTime }
        )
        try {
            coordinator.loadVoices()
            advanceUntilIdle()

            coordinator.setSpeechSpeed(1.25f)
            coordinator.setConcurrencyThreads(2)
            coordinator.loadSrtFromStudio(
                listOf(
                    SubtitleCue(index = 1, startMs = 0L, endMs = 1000L, text = "一", translatedText = "Đây là câu 1"),
                    SubtitleCue(index = 2, startMs = 1000L, endMs = 2000L, text = "二", translatedText = "Đây là câu 2"),
                    SubtitleCue(index = 3, startMs = 2000L, endMs = 3000L, text = "三", translatedText = "Đây là câu 3"),
                    SubtitleCue(index = 4, startMs = 3000L, endMs = 4000L, text = "四", translatedText = "Đây là câu 4")
                )
            )
            assertEquals(DubbingSourceMode.SUBTITLE_SRT, coordinator.uiState.value.sourceMode)
            assertEquals(4, coordinator.uiState.value.srtCues.size)

            coordinator.generateDubbing()
            advanceUntilIdle()

            // Verify concurrency never exceeded 2 threads and speed 1.25f was propagated
            assertTrue("Expected maxConcurrentSeen <= 2 but was ${maxConcurrentSeen.get()}", maxConcurrentSeen.get() <= 2)
            assertTrue(repo.recordedSpeeds.all { it == 1.25f })
            assertTrue(player.speedUpdates.contains(1.25f))

            val partialBatch = coordinator.uiState.value.jobState as DubbingJobState.BatchCompleted
            assertEquals(4, partialBatch.totalCues)
            assertEquals(3, partialBatch.succeededUrls.size)
            assertEquals(1, partialBatch.failedCues)
            assertTrue(coordinator.uiState.value.srtCues[1].state is CueDubbingState.Failed)

            // Retry only failed cues
            coordinator.retryFailedSrtCues()
            advanceUntilIdle()

            val completedBatch = coordinator.uiState.value.jobState as DubbingJobState.BatchCompleted
            assertEquals(4, completedBatch.succeededUrls.size)
            assertEquals(0, completedBatch.failedCues)
            assertEquals(5, repo.createCalls)

            // Play specific cue in playlist
            coordinator.playCueAtPosition(2)
            assertEquals(2, player.jumpedTracks.lastOrNull())
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun coordinatorCachesSynthesizedMp3LocallyAndPrefersCachedPathForExport() = runTest {
        val tempRoot = java.nio.file.Files.createTempDirectory("hansub_tts_cache_test").toFile()
        val fakeRepo = object : TtsRepository {
            override suspend fun fetchVoices(language: String) = Result.success(
                listOf(VoiceOption("v1", "Giọng Test", "vi-VN"))
            )

            override suspend fun createTtsJob(text: String, voiceId: String, language: String, speed: Float) =
                Result.success(TtsCreateResponseDto("cache-job-1", "queued"))

            override suspend fun getTtsJobStatus(jobId: String) = Result.success(
                TtsJobStatusResponseDto(
                    job_id = jobId,
                    status = "succeeded",
                    audio_url = "https://tts.hansub.app/api/v1/tts/$jobId/audio"
                )
            )

            override suspend fun saveAudioToUri(context: Context, audioUrl: String, destinationUri: Uri) =
                Result.success(128L)

            override suspend fun downloadAudioToFile(audioUrl: String, destinationFile: java.io.File): Result<java.io.File> {
                destinationFile.parentFile?.mkdirs()
                destinationFile.writeBytes(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x10, 0x00))
                return Result.success(destinationFile)
            }
        }
        val player = FakeTtsAudioPlayer()
        val coordinator = DubbingCoordinator(
            scope = this,
            repository = fakeRepo,
            audioPlayer = player,
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L),
            cacheDirProvider = { tempRoot },
            clockMs = { testScheduler.currentTime }
        )
        try {
            coordinator.loadVoices()
            advanceUntilIdle()
            coordinator.updateText("Lưu file âm thanh cục bộ")
            coordinator.generateDubbing()
            advanceUntilIdle()

            val succeeded = coordinator.uiState.value.jobState as DubbingJobState.Succeeded
            assertTrue(!succeeded.localAudioPath.isNullOrBlank())
            assertTrue(java.io.File(succeeded.localAudioPath!!).exists())
            assertEquals(listOf(succeeded.localAudioPath), coordinator.uiState.value.activeAudioSources)
        } finally {
            coordinator.release()
            tempRoot.deleteRecursively()
        }
    }
}

