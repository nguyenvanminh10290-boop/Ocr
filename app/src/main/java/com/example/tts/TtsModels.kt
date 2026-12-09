package com.example.tts

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class VoiceDto(
    val id: String,
    val name: String,
    val language: String
)

@JsonClass(generateAdapter = true)
data class VoicesResponseDto(
    val voices: List<VoiceDto>
)

@JsonClass(generateAdapter = true)
data class TtsCreateRequestDto(
    val text: String,
    val voice_id: String,
    val language: String
)

@JsonClass(generateAdapter = true)
data class TtsCreateResponseDto(
    val job_id: String,
    val status: String
)

@JsonClass(generateAdapter = true)
data class TtsJobStatusResponseDto(
    val job_id: String,
    val status: String,
    val audio_url: String? = null,
    val error: String? = null
)

@JsonClass(generateAdapter = true)
data class ApiErrorEnvelopeDto(
    val detail: String? = null,
    val error: String? = null
)

data class VoiceOption(
    val id: String,
    val name: String,
    val language: String
)

enum class TtsJobStatus(val wireValue: String, val displayLabel: String) {
    QUEUED("queued", "Đang xếp hàng"),
    PROCESSING("processing", "Đang tổng hợp giọng nói"),
    SUCCEEDED("succeeded", "Hoàn tất"),
    FAILED("failed", "Thất bại");

    companion object {
        fun fromWire(value: String?): TtsJobStatus? {
            val normalized = value?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.wireValue == normalized }
        }
    }
}

sealed interface VoicesLoadState {
    data object Loading : VoicesLoadState
    data class Loaded(val voices: List<VoiceOption>) : VoicesLoadState
    data class Error(val message: String) : VoicesLoadState
}

sealed interface DubbingJobState {
    data object Idle : DubbingJobState
    data object Submitting : DubbingJobState
    data class Polling(
        val jobId: String,
        val status: TtsJobStatus,
        val attempt: Int,
        val elapsedMs: Long
    ) : DubbingJobState

    data class Succeeded(
        val jobId: String,
        val audioUrl: String
    ) : DubbingJobState

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : DubbingJobState
}

data class AudioPlaybackUiState(
    val isLoaded: Boolean = false,
    val isPreparing: Boolean = false,
    val isPlaying: Boolean = false,
    val hasEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackError: String? = null
)
