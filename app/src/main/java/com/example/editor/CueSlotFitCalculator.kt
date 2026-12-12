package com.example.editor

import kotlin.math.roundToLong

data class CueVoiceFitResult(
    val cueId: String,
    val cueIndex: Int,
    val targetStartOutputMs: Long,
    val availableSlotOutputMs: Long,
    val rawAudioDurationMs: Long,
    val baseSpeed: Float,
    val effectiveSpeed: Float,
    val expectedOutputDurationMs: Long,
    val clipEndSourceMs: Long?,
    val isAutoAccelerated: Boolean,
    val isHardTrimmed: Boolean,
    val shouldSkipPastVideoEnd: Boolean
)

data class VoiceSequenceFitSummary(
    val totalDubbedCount: Int,
    val naturalFitCount: Int,
    val autoAcceleratedCount: Int,
    val hardTrimmedCount: Int,
    val skippedPastEndCount: Int
) {
    val crowdedCount: Int
        get() = autoAcceleratedCount + hardTrimmedCount + skippedPastEndCount
}

/**
 * Computes non-overlapping dubbing playback speed and optional end-clipping so
 * Vietnamese TTS never cascades/pushes subsequent cues or overflows past video end.
 */
object CueSlotFitCalculator {

    const val MIN_GAP_BEFORE_NEXT_CUE_MS = 40L
    const val MAX_AUTO_FIT_SPEED = 1.85f
    const val MIN_CLIP_MS = 120L

    fun toOutputTimeMs(sourceMs: Long, videoSpeed: Float): Long {
        val safeSpeed = videoSpeed.coerceIn(0.5f, 2.0f)
        return (sourceMs.coerceAtLeast(0L).toDouble() / safeSpeed.toDouble()).roundToLong()
    }

    fun toSourceTimeMs(outputMs: Long, videoSpeed: Float): Long {
        val safeSpeed = videoSpeed.coerceIn(0.5f, 2.0f)
        return (outputMs.coerceAtLeast(0L).toDouble() * safeSpeed.toDouble()).roundToLong()
    }

    fun summarizeFits(fits: List<CueVoiceFitResult>): VoiceSequenceFitSummary {
        val withAudio = fits.filter { it.rawAudioDurationMs > 0L }
        val skipped = withAudio.count { it.shouldSkipPastVideoEnd }
        val trimmed = withAudio.count { !it.shouldSkipPastVideoEnd && it.isHardTrimmed }
        val accelerated = withAudio.count { !it.shouldSkipPastVideoEnd && !it.isHardTrimmed && it.isAutoAccelerated }
        val natural = withAudio.count { !it.shouldSkipPastVideoEnd && !it.isHardTrimmed && !it.isAutoAccelerated }
        return VoiceSequenceFitSummary(
            totalDubbedCount = withAudio.size,
            naturalFitCount = natural,
            autoAcceleratedCount = accelerated,
            hardTrimmedCount = trimmed,
            skippedPastEndCount = skipped
        )
    }

    fun computeSequenceFits(
        dubbedCues: List<EditorCueItem>,
        rawDurationsMs: Map<String, Long>,
        videoDurationMs: Long,
        videoSpeed: Float,
        autoFitVoiceToSlot: Boolean
    ): List<CueVoiceFitResult> {
        if (dubbedCues.isEmpty()) return emptyList()
        val sorted = dubbedCues.sortedBy { it.startMs }
        val safeVideoSpeed = videoSpeed.coerceIn(0.5f, 2.0f)
        val outputVideoEndMs = if (videoDurationMs > 0L) {
            (videoDurationMs.toDouble() / safeVideoSpeed.toDouble()).roundToLong().coerceAtLeast(300L)
        } else {
            Long.MAX_VALUE
        }

        return sorted.mapIndexed { idx, cue ->
            val targetStartOutputMs = (cue.startMs.toDouble() / safeVideoSpeed.toDouble())
                .roundToLong()
                .coerceAtLeast(0L)

            if (outputVideoEndMs != Long.MAX_VALUE && targetStartOutputMs >= outputVideoEndMs - 80L) {
                return@mapIndexed CueVoiceFitResult(
                    cueId = cue.id,
                    cueIndex = cue.index,
                    targetStartOutputMs = targetStartOutputMs,
                    availableSlotOutputMs = 0L,
                    rawAudioDurationMs = rawDurationsMs[cue.id] ?: cue.audioDurationMs,
                    baseSpeed = cue.speechSpeed.coerceIn(0.75f, 1.6f),
                    effectiveSpeed = cue.speechSpeed.coerceIn(0.75f, 1.6f),
                    expectedOutputDurationMs = 0L,
                    clipEndSourceMs = null,
                    isAutoAccelerated = false,
                    isHardTrimmed = false,
                    shouldSkipPastVideoEnd = true
                )
            }

            val nextStartOutputMs = if (idx < sorted.lastIndex) {
                (sorted[idx + 1].startMs.toDouble() / safeVideoSpeed.toDouble()).roundToLong()
            } else {
                Long.MAX_VALUE
            }

            val nextDeadlineMs = if (nextStartOutputMs < Long.MAX_VALUE) {
                (nextStartOutputMs - MIN_GAP_BEFORE_NEXT_CUE_MS).coerceAtLeast(targetStartOutputMs + MIN_CLIP_MS)
            } else {
                Long.MAX_VALUE
            }

            val hardDeadlineMs = minOf(outputVideoEndMs, nextDeadlineMs)
            val availableSlotOutputMs = if (hardDeadlineMs == Long.MAX_VALUE) {
                ((cue.endMs - cue.startMs).coerceAtLeast(MIN_CLIP_MS).toDouble() / safeVideoSpeed.toDouble())
                    .roundToLong()
                    .coerceAtLeast(MIN_CLIP_MS)
            } else {
                (hardDeadlineMs - targetStartOutputMs).coerceAtLeast(MIN_CLIP_MS)
            }

            val rawDurationMs = (rawDurationsMs[cue.id] ?: cue.audioDurationMs).coerceAtLeast(0L)
            val baseSpeed = cue.speechSpeed.coerceIn(0.75f, 1.6f)

            if (rawDurationMs <= 0L) {
                return@mapIndexed CueVoiceFitResult(
                    cueId = cue.id,
                    cueIndex = cue.index,
                    targetStartOutputMs = targetStartOutputMs,
                    availableSlotOutputMs = availableSlotOutputMs,
                    rawAudioDurationMs = 0L,
                    baseSpeed = baseSpeed,
                    effectiveSpeed = baseSpeed,
                    expectedOutputDurationMs = availableSlotOutputMs,
                    clipEndSourceMs = null,
                    isAutoAccelerated = false,
                    isHardTrimmed = false,
                    shouldSkipPastVideoEnd = false
                )
            }

            val expectedAtBaseMs = (rawDurationMs.toDouble() / baseSpeed.toDouble()).roundToLong()

            if (!autoFitVoiceToSlot) {
                val maxUntilVideoEndMs = if (outputVideoEndMs != Long.MAX_VALUE) {
                    (outputVideoEndMs - targetStartOutputMs).coerceAtLeast(MIN_CLIP_MS)
                } else {
                    Long.MAX_VALUE
                }
                val isTrimmedAtVideoEnd = expectedAtBaseMs > maxUntilVideoEndMs
                val clipSourceMs = if (isTrimmedAtVideoEnd) {
                    (maxUntilVideoEndMs.toDouble() * baseSpeed.toDouble()).roundToLong()
                        .coerceIn(MIN_CLIP_MS, rawDurationMs)
                } else {
                    null
                }
                return@mapIndexed CueVoiceFitResult(
                    cueId = cue.id,
                    cueIndex = cue.index,
                    targetStartOutputMs = targetStartOutputMs,
                    availableSlotOutputMs = availableSlotOutputMs,
                    rawAudioDurationMs = rawDurationMs,
                    baseSpeed = baseSpeed,
                    effectiveSpeed = baseSpeed,
                    expectedOutputDurationMs = expectedAtBaseMs.coerceAtMost(maxUntilVideoEndMs),
                    clipEndSourceMs = clipSourceMs,
                    isAutoAccelerated = false,
                    isHardTrimmed = isTrimmedAtVideoEnd,
                    shouldSkipPastVideoEnd = false
                )
            }

            if (expectedAtBaseMs <= availableSlotOutputMs) {
                return@mapIndexed CueVoiceFitResult(
                    cueId = cue.id,
                    cueIndex = cue.index,
                    targetStartOutputMs = targetStartOutputMs,
                    availableSlotOutputMs = availableSlotOutputMs,
                    rawAudioDurationMs = rawDurationMs,
                    baseSpeed = baseSpeed,
                    effectiveSpeed = baseSpeed,
                    expectedOutputDurationMs = expectedAtBaseMs,
                    clipEndSourceMs = null,
                    isAutoAccelerated = false,
                    isHardTrimmed = false,
                    shouldSkipPastVideoEnd = false
                )
            }

            val neededSpeed = rawDurationMs.toFloat() / availableSlotOutputMs.toFloat()
            val effectiveSpeed = maxOf(baseSpeed, neededSpeed).coerceIn(0.75f, MAX_AUTO_FIT_SPEED)
            val durationAfterSpeedMs = (rawDurationMs.toDouble() / effectiveSpeed.toDouble()).roundToLong()

            if (durationAfterSpeedMs <= availableSlotOutputMs) {
                CueVoiceFitResult(
                    cueId = cue.id,
                    cueIndex = cue.index,
                    targetStartOutputMs = targetStartOutputMs,
                    availableSlotOutputMs = availableSlotOutputMs,
                    rawAudioDurationMs = rawDurationMs,
                    baseSpeed = baseSpeed,
                    effectiveSpeed = effectiveSpeed,
                    expectedOutputDurationMs = durationAfterSpeedMs,
                    clipEndSourceMs = null,
                    isAutoAccelerated = effectiveSpeed > baseSpeed + 0.02f,
                    isHardTrimmed = false,
                    shouldSkipPastVideoEnd = false
                )
            } else {
                val clipSourceMs = (availableSlotOutputMs.toDouble() * effectiveSpeed.toDouble())
                    .roundToLong()
                    .coerceIn(MIN_CLIP_MS, rawDurationMs)
                CueVoiceFitResult(
                    cueId = cue.id,
                    cueIndex = cue.index,
                    targetStartOutputMs = targetStartOutputMs,
                    availableSlotOutputMs = availableSlotOutputMs,
                    rawAudioDurationMs = rawDurationMs,
                    baseSpeed = baseSpeed,
                    effectiveSpeed = effectiveSpeed,
                    expectedOutputDurationMs = availableSlotOutputMs,
                    clipEndSourceMs = clipSourceMs,
                    isAutoAccelerated = effectiveSpeed > baseSpeed + 0.02f,
                    isHardTrimmed = true,
                    shouldSkipPastVideoEnd = false
                )
            }
        }
    }

    fun computeFitForCue(
        cues: List<EditorCueItem>,
        cueId: String,
        videoDurationMs: Long,
        videoSpeed: Float,
        autoFitVoiceToSlot: Boolean
    ): CueVoiceFitResult? {
        val sorted = cues.sortedBy { it.startMs }
        val durations = sorted.associate { it.id to it.audioDurationMs }
        return computeSequenceFits(
            dubbedCues = sorted,
            rawDurationsMs = durations,
            videoDurationMs = videoDurationMs,
            videoSpeed = videoSpeed,
            autoFitVoiceToSlot = autoFitVoiceToSlot
        ).firstOrNull { it.cueId == cueId }
    }
}
