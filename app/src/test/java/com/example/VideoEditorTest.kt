package com.example

import android.content.Context
import android.net.Uri
import com.example.editor.CapCutTemplates
import com.example.editor.CueSlotFitCalculator
import com.example.editor.EditorCueItem
import com.example.editor.EditorFontItem
import com.example.editor.FontLibraryManager
import com.example.editor.SubtitleAlign
import com.example.editor.SubtitlePosition
import com.example.editor.VoiceApplyScope
import com.example.model.SubtitleCue
import com.example.tts.CueDubbingState
import com.example.tts.TtsCreateResponseDto
import com.example.tts.TtsJobStatusResponseDto
import com.example.tts.TtsRepository
import com.example.tts.VoiceOption
import com.example.ui.TtsPollingConfig
import com.example.ui.VideoEditorCoordinator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class EditorRecordingTtsRepository : TtsRepository {
    val recordedCalls = mutableListOf<Triple<String, String, Float>>()
    private var jobCounter = 0

    override suspend fun fetchVoices(language: String): Result<List<VoiceOption>> {
        return Result.success(
            listOf(
                VoiceOption("voice_a", "Giọng Nữ Miền Nam", "vi-VN"),
                VoiceOption("voice_b", "Giọng Nam Trầm Ấm", "vi-VN")
            )
        )
    }

    override suspend fun createTtsJob(
        text: String,
        voiceId: String,
        language: String,
        speed: Float
    ): Result<TtsCreateResponseDto> {
        recordedCalls += Triple(text, voiceId, speed)
        val id = "ed-job-${++jobCounter}"
        return Result.success(TtsCreateResponseDto(job_id = id, status = "queued"))
    }

    override suspend fun getTtsJobStatus(jobId: String): Result<TtsJobStatusResponseDto> {
        return Result.success(
            TtsJobStatusResponseDto(
                job_id = jobId,
                status = "succeeded",
                audio_url = "https://tts.hansub.app/api/v1/tts/$jobId/audio?expires=9999&sig=sig"
            )
        )
    }

    override suspend fun saveAudioToUri(
        context: Context,
        audioUrl: String,
        destinationUri: Uri
    ): Result<Long> = Result.success(1024L)
}

@OptIn(ExperimentalCoroutinesApi::class)
class VideoEditorTest {

    @Test
    fun perCueVoiceAndSpeedOverrideVsApplyAllWorksAndSynthesizesPerCueSettings() = runTest {
        val repo = EditorRecordingTtsRepository()
        val coordinator = VideoEditorCoordinator(
            scope = this,
            ttsRepository = repo,
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L)
        )
        try {
            coordinator.loadVoices()
            advanceUntilIdle()

            coordinator.syncFromStudio(
                videoUri = null,
                videoTitle = "demo.mp4",
                durationMs = 6000L,
                aspectRatio = 9f / 16f,
                studioCues = listOf(
                    SubtitleCue(id = "c1", index = 1, startMs = 0L, endMs = 2000L, text = "一", translatedText = "Câu một"),
                    SubtitleCue(id = "c2", index = 2, startMs = 2000L, endMs = 4000L, text = "二", translatedText = "Câu hai")
                )
            )

            // Default inherited voice_a & speed 1.0
            assertEquals("voice_a", coordinator.uiState.value.cues[0].voiceId)
            assertEquals("voice_a", coordinator.uiState.value.cues[1].voiceId)
            assertEquals(1.0f, coordinator.uiState.value.cues[0].speechSpeed, 0.01f)

            // Customize ONLY cue #2 (index = 1) with voice_b and speed 1.35x
            coordinator.setVoiceApplyScope(VoiceApplyScope.SELECTED_CUE)
            coordinator.selectCueIndex(1)
            coordinator.assignVoice(VoiceOption("voice_b", "Giọng Nam Trầm Ấm", "vi-VN"))
            coordinator.assignSpeed(1.35f)

            assertEquals("voice_a", coordinator.uiState.value.cues[0].voiceId)
            assertEquals(1.0f, coordinator.uiState.value.cues[0].speechSpeed, 0.01f)
            assertEquals("voice_b", coordinator.uiState.value.cues[1].voiceId)
            assertEquals(1.35f, coordinator.uiState.value.cues[1].speechSpeed, 0.01f)

            // Synthesize all cues -> backend must receive per-cue voice_id and speed
            coordinator.synthesizeAllCues()
            advanceUntilIdle()

            assertEquals(2, repo.recordedCalls.size)
            val callForCue1 = repo.recordedCalls.first { it.first == "Câu một" }
            val callForCue2 = repo.recordedCalls.first { it.first == "Câu hai" }
            assertEquals("voice_a", callForCue1.second)
            assertEquals(1.0f, callForCue1.third, 0.01f)
            assertEquals("voice_b", callForCue2.second)
            assertEquals(1.35f, callForCue2.third, 0.01f)
            assertTrue(coordinator.uiState.value.cues.all { it.dubbingState is CueDubbingState.Succeeded })

            // Now apply voice_b and speed 1.25x to ALL cues
            coordinator.setVoiceApplyScope(VoiceApplyScope.ALL_CUES)
            coordinator.assignVoice(VoiceOption("voice_b", "Giọng Nam Trầm Ấm", "vi-VN"))
            coordinator.assignSpeed(1.25f)
            assertTrue(coordinator.uiState.value.cues.all { it.voiceId == "voice_b" })
            assertTrue(coordinator.uiState.value.cues.all { it.speechSpeed == 1.25f })
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun subtitlePositionTemplatesAndSfntValidationAreWellFormed() {
        val clamped = SubtitlePosition(xFraction = 1.5f, yFraction = -0.2f, scaleFactor = 3.0f, align = SubtitleAlign.LEFT)
            .normalized()
        assertEquals(0.92f, clamped.xFraction, 0.001f)
        assertEquals(0.08f, clamped.yFraction, 0.001f)
        assertEquals(1.80f, clamped.scaleFactor, 0.001f)

        assertTrue(CapCutTemplates.PRESETS.size >= 8)
        assertTrue(FontLibraryManager.builtInFonts.size >= 10)

        // SFNT font magic header checks (TTF 0x00010000 and OTF 'OTTO')
        assertTrue(FontLibraryManager.isValidSfntSignature(byteArrayOf(0x00, 0x01, 0x00, 0x00)))
        assertTrue(FontLibraryManager.isValidSfntSignature("OTTO".toByteArray()))
        assertFalse(FontLibraryManager.isValidSfntSignature("PK\u0003\u0004".toByteArray()))
    }

    @Test
    fun customFontRegistrationAndRemovalUpdatesSelectionCleanly() = runTest {
        val repo = EditorRecordingTtsRepository()
        val coordinator = VideoEditorCoordinator(scope = this, ttsRepository = repo)
        try {
            val custom = EditorFontItem(
                id = "custom_utm_avo.ttf",
                displayName = "UTM Avo",
                category = "Font .TTF đã nhập",
                customFilePath = "/tmp/custom_utm_avo.ttf",
                isCustom = true
            )
            coordinator.registerImportedFont(custom)
            assertEquals("custom_utm_avo.ttf", coordinator.uiState.value.selectedFontId)
            assertEquals(custom, coordinator.uiState.value.fonts.first())

            coordinator.removeCustomFont(custom)
            assertFalse(coordinator.uiState.value.fonts.any { it.id == custom.id })
            assertEquals(FontLibraryManager.builtInFonts.first().id, coordinator.uiState.value.selectedFontId)
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun retryFailedCuesAndRetrySingleCueRecoverWithoutClearingSucceededCues() = runTest {
        var shouldFailCue2 = true
        val repo = object : TtsRepository {
            val synthesizedTexts = mutableListOf<String>()
            var counter = 0

            override suspend fun fetchVoices(language: String): Result<List<VoiceOption>> = Result.success(
                listOf(VoiceOption("voice_a", "Giọng Nữ", "vi-VN"))
            )

            override suspend fun createTtsJob(
                text: String,
                voiceId: String,
                language: String,
                speed: Float
            ): Result<TtsCreateResponseDto> {
                synthesizedTexts += text
                if (shouldFailCue2 && text == "Câu lỗi") {
                    return Result.failure(IllegalStateException("Máy chủ bận ở câu 2"))
                }
                return Result.success(TtsCreateResponseDto("job_${++counter}", "queued"))
            }

            override suspend fun getTtsJobStatus(jobId: String): Result<TtsJobStatusResponseDto> {
                return Result.success(
                    TtsJobStatusResponseDto(
                        job_id = jobId,
                        status = "succeeded",
                        audio_url = "https://tts.hansub.app/api/v1/tts/$jobId/audio"
                    )
                )
            }

            override suspend fun saveAudioToUri(
                context: Context,
                audioUrl: String,
                destinationUri: Uri
            ): Result<Long> = Result.success(512L)
        }

        val coordinator = VideoEditorCoordinator(
            scope = this,
            ttsRepository = repo,
            pollingConfig = TtsPollingConfig(initialDelayMs = 1L, maxDelayMs = 2L)
        )
        try {
            coordinator.loadVoices()
            advanceUntilIdle()

            coordinator.syncFromStudio(
                videoUri = null,
                videoTitle = "retry.mp4",
                durationMs = 5000L,
                aspectRatio = 9f / 16f,
                studioCues = listOf(
                    SubtitleCue(id = "c1", index = 1, startMs = 0L, endMs = 2000L, text = "一", translatedText = "Câu ổn"),
                    SubtitleCue(id = "c2", index = 2, startMs = 2000L, endMs = 4000L, text = "二", translatedText = "Câu lỗi")
                )
            )

            coordinator.synthesizeAllCues()
            advanceUntilIdle()

            assertEquals(1, coordinator.uiState.value.synthesizedCueCount)
            assertEquals(1, coordinator.uiState.value.failedCueCount)
            assertTrue(coordinator.uiState.value.cues[0].dubbingState is CueDubbingState.Succeeded)
            assertTrue(coordinator.uiState.value.cues[1].dubbingState is CueDubbingState.Failed)

            // Retry only failed cues -> should only call TTS for "Câu lỗi"
            shouldFailCue2 = false
            repo.synthesizedTexts.clear()
            coordinator.retryFailedCues()
            advanceUntilIdle()

            assertEquals(listOf("Câu lỗi"), repo.synthesizedTexts)
            assertEquals(2, coordinator.uiState.value.synthesizedCueCount)
            assertEquals(0, coordinator.uiState.value.failedCueCount)

            // Single-cue re-dub preserves other cues
            repo.synthesizedTexts.clear()
            coordinator.retrySingleCue(0)
            advanceUntilIdle()
            assertEquals(listOf("Câu ổn"), repo.synthesizedTexts)
            assertEquals(2, coordinator.uiState.value.synthesizedCueCount)
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun timelineCueTimingUpdateAndShiftRespectBoundsAndPreventOverlap() = runTest {
        val coordinator = VideoEditorCoordinator(
            scope = this,
            ttsRepository = EditorRecordingTtsRepository()
        )
        try {
            coordinator.syncFromStudio(
                videoUri = null,
                videoTitle = "timing.mp4",
                durationMs = 6000L,
                aspectRatio = 9f / 16f,
                studioCues = listOf(
                    SubtitleCue(id = "c1", index = 1, startMs = 0L, endMs = 2000L, text = "一", translatedText = "A"),
                    SubtitleCue(id = "c2", index = 2, startMs = 2400L, endMs = 4000L, text = "二", translatedText = "B")
                )
            )

            // Drag cue #2 left edge past cue #1 end -> clamped at 2000ms
            coordinator.updateCueTiming(1, newStartMs = 1500L, newEndMs = 4500L)
            assertEquals(2000L, coordinator.uiState.value.cues[1].startMs)
            assertEquals(4500L, coordinator.uiState.value.cues[1].endMs)

            // Shift cue #1 right past cue #2 start -> capped cleanly so cue #1 stays 2000ms long?
            // Since cue #2 starts at 2000ms, shifting cue #1 keeps it within [0..2000]
            coordinator.shiftCueTiming(0, 400L)
            assertEquals(0L, coordinator.uiState.value.cues[0].startMs)
            assertEquals(2000L, coordinator.uiState.value.cues[0].endMs)

            // Enforce minimum 250ms cue duration
            coordinator.updateCueTiming(1, newStartMs = 4450L, newEndMs = 4500L)
            assertTrue(
                coordinator.uiState.value.cues[1].endMs - coordinator.uiState.value.cues[1].startMs >= 250L
            )
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun blurConfigCustomTextVideoSpeedAndMirrorStateUpdatesWorkCorrectly() = runTest {
        val speedCalls = mutableListOf<Float>()
        val coordinator = VideoEditorCoordinator(
            scope = this,
            ttsRepository = EditorRecordingTtsRepository(),
            onUpdateVideoPlaybackSpeed = { speedCalls += it }
        )
        try {
            coordinator.syncFromStudio(
                videoUri = null,
                videoTitle = "fx.mp4",
                durationMs = 10_000L,
                aspectRatio = 9f / 16f,
                studioCues = emptyList(),
                studioRoi = com.example.model.SubtitleRoi(0.1f, 0.75f, 0.9f, 0.90f)
            )
            // Initial blur region adopts Studio OCR ROI
            assertEquals(0.75f, coordinator.uiState.value.blurConfig.region.top, 0.001f)

            coordinator.setBlurEnabled(true)
            coordinator.setBlurIntensity(2.5f)
            assertTrue(coordinator.uiState.value.blurConfig.enabled)
            assertEquals(1.0f, coordinator.uiState.value.blurConfig.intensity, 0.001f)

            coordinator.addCustomText("Review xe", startMs = 500L, endMs = 4000L)
            assertEquals(1, coordinator.uiState.value.customTexts.size)
            val textId = coordinator.uiState.value.customTexts.first().id
            assertEquals(textId, coordinator.uiState.value.selectedCustomTextId)

            coordinator.updateCustomText(id = textId, text = "Xe sang 2026")
            assertEquals("Xe sang 2026", coordinator.uiState.value.customTexts.first().text)

            coordinator.deleteCustomText(textId)
            assertTrue(coordinator.uiState.value.customTexts.isEmpty())

            coordinator.setVideoSpeed(2.5f)
            assertEquals(2.0f, coordinator.uiState.value.videoSpeed, 0.001f)
            assertEquals(2.0f, speedCalls.last(), 0.001f)

            coordinator.setVideoSpeed(0.2f)
            assertEquals(0.5f, coordinator.uiState.value.videoSpeed, 0.001f)

            assertFalse(coordinator.uiState.value.isMirrored)
            coordinator.toggleMirror()
            assertTrue(coordinator.uiState.value.isMirrored)
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun cueSlotFitCalculatorAcceleratesLongAudioAndClampsAtVideoEnd() {
        val cues = listOf(
            EditorCueItem(id = "c1", index = 1, startMs = 0L, endMs = 2000L, sourceText = "一", subtitleText = "Dài vừa", speechSpeed = 1.0f),
            EditorCueItem(id = "c2", index = 2, startMs = 2000L, endMs = 3000L, sourceText = "二", subtitleText = "Quá dài", speechSpeed = 1.0f),
            EditorCueItem(id = "c3", index = 3, startMs = 4960L, endMs = 6000L, sourceText = "三", subtitleText = "Cuối video", speechSpeed = 1.0f)
        )
        val rawDurations = mapOf(
            "c1" to 2800L, // needs ~1.42x to fit into [0..1975ms]
            "c2" to 6000L, // even 1.85x (~3243ms) > 2935ms slot -> must be hard trimmed!
            "c3" to 1200L  // starts at 4960ms on a 5000ms video -> shouldSkipPastVideoEnd
        )

        val fits = CueSlotFitCalculator.computeSequenceFits(
            dubbedCues = cues,
            rawDurationsMs = rawDurations,
            videoDurationMs = 5000L,
            videoSpeed = 1.0f,
            autoFitVoiceToSlot = true
        )

        assertEquals(3, fits.size)

        // Cue 1: auto-accelerated inside 1.0f..1.85f and NOT trimmed
        val fit1 = fits[0]
        assertTrue(fit1.isAutoAccelerated)
        assertTrue(fit1.effectiveSpeed > 1.35f && fit1.effectiveSpeed <= CueSlotFitCalculator.MAX_AUTO_FIT_SPEED)
        assertFalse(fit1.isHardTrimmed)
        assertNull(fit1.clipEndSourceMs)
        assertEquals(0L, fit1.targetStartOutputMs)

        // Cue 2: capped at MAX_AUTO_FIT_SPEED (1.85x) and clipped so it never spills past Cue 3
        val fit2 = fits[1]
        assertEquals(CueSlotFitCalculator.MAX_AUTO_FIT_SPEED, fit2.effectiveSpeed, 0.01f)
        assertTrue(fit2.isHardTrimmed)
        assertNotNull(fit2.clipEndSourceMs)
        assertTrue(fit2.targetStartOutputMs + fit2.expectedOutputDurationMs <= fits[2].targetStartOutputMs)

        // Cue 3: starts at 4960ms on 5000ms video -> skipped so audio doesn't run past video end
        assertTrue(fits[2].shouldSkipPastVideoEnd)
    }

    @Test
    fun cueSlotFitCalculatorRespectsAutoFitDisabledWhileStillClampingPastVideoEnd() {
        val cues = listOf(
            EditorCueItem(id = "c1", index = 1, startMs = 0L, endMs = 2000L, sourceText = "一", subtitleText = "Câu 1", speechSpeed = 1.0f),
            EditorCueItem(id = "c2", index = 2, startMs = 2000L, endMs = 5000L, sourceText = "二", subtitleText = "Câu 2", speechSpeed = 1.1f)
        )
        val rawDurations = mapOf(
            "c1" to 3000L,
            "c2" to 5000L // at 1.1f = ~4545ms -> overflows 3000ms remaining before 5000ms video end
        )

        val fits = CueSlotFitCalculator.computeSequenceFits(
            dubbedCues = cues,
            rawDurationsMs = rawDurations,
            videoDurationMs = 5000L,
            videoSpeed = 1.0f,
            autoFitVoiceToSlot = false
        )

        assertEquals(1.0f, fits[0].effectiveSpeed, 0.001f)
        assertFalse(fits[0].isAutoAccelerated)

        assertEquals(1.1f, fits[1].effectiveSpeed, 0.001f)
        assertTrue(fits[1].isHardTrimmed)
        assertNotNull(fits[1].clipEndSourceMs)
        assertTrue(fits[1].targetStartOutputMs + fits[1].expectedOutputDurationMs <= 5000L)
    }

    @Test
    fun coordinatorAutoFitAndTimelineZoomUpdatesRespectBounds() = runTest {
        val coordinator = VideoEditorCoordinator(
            scope = this,
            ttsRepository = EditorRecordingTtsRepository(),
            audioDurationProvider = { 2400L }
        )
        try {
            assertTrue(coordinator.uiState.value.autoFitVoiceToSlot)
            coordinator.setAutoFitVoiceToSlot(false)
            assertFalse(coordinator.uiState.value.autoFitVoiceToSlot)
            coordinator.setAutoFitVoiceToSlot(true)
            assertTrue(coordinator.uiState.value.autoFitVoiceToSlot)

            coordinator.setTimelineZoomScale(10f)
            assertEquals(4.0f, coordinator.uiState.value.timelineZoomScale, 0.001f)
            coordinator.setTimelineZoomScale(0.1f)
            assertEquals(0.75f, coordinator.uiState.value.timelineZoomScale, 0.001f)
        } finally {
            coordinator.release()
        }
    }

    @Test
    fun slowingVideoSpeedStretchesOutputTimelineAndEliminatesVoiceCrowding() {
        assertEquals(20_000L, CueSlotFitCalculator.toOutputTimeMs(10_000L, 0.5f))
        assertEquals(13_333L, CueSlotFitCalculator.toOutputTimeMs(10_000L, 0.75f))
        assertEquals(10_000L, CueSlotFitCalculator.toSourceTimeMs(20_000L, 0.5f))

        val cues = listOf(
            EditorCueItem(id = "c1", index = 1, startMs = 0L, endMs = 1500L, sourceText = "一", subtitleText = "Câu một", speechSpeed = 1.0f),
            EditorCueItem(id = "c2", index = 2, startMs = 1500L, endMs = 3000L, sourceText = "二", subtitleText = "Câu hai", speechSpeed = 1.0f)
        )
        val rawDurations = mapOf(
            "c1" to 2600L, // Overflows 1500ms at 1.0x, but fits comfortably in 3000ms at 0.5x!
            "c2" to 2800L
        )

        val normalSummary = CueSlotFitCalculator.summarizeFits(
            CueSlotFitCalculator.computeSequenceFits(
                dubbedCues = cues,
                rawDurationsMs = rawDurations,
                videoDurationMs = 3000L,
                videoSpeed = 1.0f,
                autoFitVoiceToSlot = true
            )
        )
        assertEquals(2, normalSummary.totalDubbedCount)
        assertEquals(2, normalSummary.crowdedCount)
        assertEquals(0, normalSummary.naturalFitCount)

        val slowedSummary = CueSlotFitCalculator.summarizeFits(
            CueSlotFitCalculator.computeSequenceFits(
                dubbedCues = cues,
                rawDurationsMs = rawDurations,
                videoDurationMs = 3000L,
                videoSpeed = 0.5f,
                autoFitVoiceToSlot = true
            )
        )
        assertEquals(2, slowedSummary.totalDubbedCount)
        assertEquals(0, slowedSummary.crowdedCount)
        assertEquals(2, slowedSummary.naturalFitCount)
    }
}
