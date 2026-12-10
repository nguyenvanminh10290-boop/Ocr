package com.example

import android.content.Context
import android.net.Uri
import com.example.editor.CapCutTemplates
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
}
