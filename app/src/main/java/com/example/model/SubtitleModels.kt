package com.example.model

import java.util.UUID

data class SubtitleCue(
    val id: String = UUID.randomUUID().toString(),
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class OcrScanConfig(
    val sampleIntervalMs: Long = 250L,
    val enhanceContrast: Boolean = true,
    val chineseOnlyFilter: Boolean = true,
    val exactFrameSeeking: Boolean = true,
    val minCueDurationMs: Long = 150L,
    val similarityThreshold: Float = 0.62f
)

data class ScanProgress(
    val isScanning: Boolean = false,
    val processedFrames: Int = 0,
    val totalFrames: Int = 0,
    val currentTimestampMs: Long = 0L,
    val detectedCueCount: Int = 0,
    val errorMessage: String? = null
) {
    val fraction: Float
        get() = if (totalFrames > 0) (processedFrames.toFloat() / totalFrames).coerceIn(0f, 1f) else 0f
}

data class FrameTestResult(
    val timestampMs: Long,
    val recognizedText: String,
    val rawText: String,
    val croppedBitmap: android.graphics.Bitmap?,
    val boxCount: Int,
    val hasChinese: Boolean
)
