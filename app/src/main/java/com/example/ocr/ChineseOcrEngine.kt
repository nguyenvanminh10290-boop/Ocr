package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.model.FrameTestResult
import com.example.model.OcrScanConfig
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class OcrScanEvent {
    data class Progress(
        val processedFrames: Int,
        val totalFrames: Int,
        val currentTimestampMs: Long,
        val partialCues: List<SubtitleCue>
    ) : OcrScanEvent()

    data class Completed(
        val cues: List<SubtitleCue>
    ) : OcrScanEvent()
}

class ChineseOcrEngine {

    private fun createRecognizer(): TextRecognizer {
        return TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun analyzeSingleFrame(
        context: Context,
        videoUri: Uri,
        timestampMs: Long,
        roi: SubtitleRoi,
        config: OcrScanConfig
    ): FrameTestResult = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        val recognizer = createRecognizer()
        try {
            retriever.setDataSource(context, videoUri)
            val option = if (config.exactFrameSeeking) {
                MediaMetadataRetriever.OPTION_CLOSEST
            } else {
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            }
            val rawFrame = retriever.getFrameAtTime(timestampMs.coerceAtLeast(0L) * 1000L, option)
                ?: throw IllegalStateException("Không thể đọc khung hình tại thời điểm này.")

            val cropped = BitmapSubtitleProcessor.cropToRoi(rawFrame, roi)
            if (cropped !== rawFrame) {
                rawFrame.recycle()
            }

            val scaled = BitmapSubtitleProcessor.scaleForOcr(cropped)
            val previewBitmap = if (config.enhanceContrast) {
                BitmapSubtitleProcessor.enhanceContrastForSubtitles(scaled)
            } else {
                scaled.copy(Bitmap.Config.ARGB_8888, false)
            }

            var visionText = recognizer.recognizeBitmap(previewBitmap)
            var normalized = ChineseTextPostProcessor.normalizeSubtitleText(
                raw = visionText.text,
                chineseOnlyFilter = config.chineseOnlyFilter
            )

            // Fallback to unenhanced scaled crop if high-contrast filtering stripped dark-on-light text
            if (normalized.isBlank() && config.enhanceContrast) {
                val fallbackText = recognizer.recognizeBitmap(scaled)
                val fallbackNorm = ChineseTextPostProcessor.normalizeSubtitleText(
                    raw = fallbackText.text,
                    chineseOnlyFilter = config.chineseOnlyFilter
                )
                if (fallbackNorm.isNotBlank()) {
                    visionText = fallbackText
                    normalized = fallbackNorm
                }
            }

            if (scaled !== cropped && !scaled.isRecycled) {
                scaled.recycle()
            }
            if (!cropped.isRecycled) {
                cropped.recycle()
            }

            FrameTestResult(
                timestampMs = timestampMs,
                recognizedText = normalized,
                rawText = visionText.text.trim(),
                croppedBitmap = previewBitmap,
                boxCount = visionText.textBlocks.size,
                hasChinese = ChineseTextPostProcessor.containsChinese(normalized)
            )
        } finally {
            runCatching { recognizer.close() }
            runCatching { retriever.release() }
        }
    }

    fun scanVideo(
        context: Context,
        videoUri: Uri,
        durationMs: Long,
        roi: SubtitleRoi,
        config: OcrScanConfig
    ): Flow<OcrScanEvent> = flow {
        val retriever = MediaMetadataRetriever()
        val recognizer = createRecognizer()
        try {
            retriever.setDataSource(context, videoUri)
            val detectedDuration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: durationMs
            val effectiveDuration = detectedDuration.coerceAtLeast(config.sampleIntervalMs)
            val stepMs = config.sampleIntervalMs.coerceAtLeast(150L)

            val timestamps = buildList {
                var t = 0L
                while (t < effectiveDuration) {
                    add(t)
                    t += stepMs
                }
            }

            val total = timestamps.size.coerceAtLeast(1)
            val observations = mutableListOf<FrameObservation>()
            var lastSignature: ByteArray? = null
            var lastObservationText = ""
            var lastRawText = ""
            var consecutiveSkipped = 0

            val seekOption = if (config.exactFrameSeeking) {
                MediaMetadataRetriever.OPTION_CLOSEST
            } else {
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            }

            for ((idx, timestampMs) in timestamps.withIndex()) {
                currentCoroutineContext().ensureActive()

                val frame = retriever.getFrameAtTime(timestampMs * 1000L, seekOption)
                if (frame != null) {
                    val cropped = BitmapSubtitleProcessor.cropToRoi(frame, roi)
                    if (cropped !== frame) {
                        frame.recycle()
                    }

                    val signature = BitmapSubtitleProcessor.computeLumaSignature(cropped)
                    val diff = lastSignature?.let { BitmapSubtitleProcessor.meanAbsoluteDiff(it, signature) }
                        ?: 255f

                    val shouldReusePrevious = lastSignature != null && diff < 4.2f && consecutiveSkipped < 4

                    if (shouldReusePrevious) {
                        consecutiveSkipped++
                        observations.add(
                            FrameObservation(
                                timestampMs = timestampMs,
                                rawText = lastRawText,
                                normalizedText = lastObservationText
                            )
                        )
                    } else {
                        consecutiveSkipped = 0
                        lastSignature = signature

                        val scaled = BitmapSubtitleProcessor.scaleForOcr(cropped)
                        val inputBitmap = if (config.enhanceContrast) {
                            BitmapSubtitleProcessor.enhanceContrastForSubtitles(scaled)
                        } else {
                            scaled
                        }

                        var visionText = recognizer.recognizeBitmap(inputBitmap)
                        var normalized = ChineseTextPostProcessor.normalizeSubtitleText(
                            raw = visionText.text,
                            chineseOnlyFilter = config.chineseOnlyFilter
                        )

                        if (normalized.isBlank() && config.enhanceContrast) {
                            val fallbackText = recognizer.recognizeBitmap(scaled)
                            val fallbackNorm = ChineseTextPostProcessor.normalizeSubtitleText(
                                raw = fallbackText.text,
                                chineseOnlyFilter = config.chineseOnlyFilter
                            )
                            if (fallbackNorm.isNotBlank()) {
                                visionText = fallbackText
                                normalized = fallbackNorm
                            }
                        }

                        lastRawText = visionText.text
                        lastObservationText = normalized
                        observations.add(
                            FrameObservation(
                                timestampMs = timestampMs,
                                rawText = visionText.text,
                                normalizedText = normalized
                            )
                        )

                        if (inputBitmap !== scaled && !inputBitmap.isRecycled) {
                            inputBitmap.recycle()
                        }
                        if (scaled !== cropped && !scaled.isRecycled) {
                            scaled.recycle()
                        }
                    }

                    if (!cropped.isRecycled) {
                        cropped.recycle()
                    }
                }

                val processed = idx + 1
                if (processed % 6 == 0 || processed == total) {
                    val partial = ChineseTextPostProcessor.consolidateFrameObservations(observations, config)
                    emit(
                        OcrScanEvent.Progress(
                            processedFrames = processed,
                            totalFrames = total,
                            currentTimestampMs = timestampMs,
                            partialCues = partial
                        )
                    )
                }
            }

            val finalCues = ChineseTextPostProcessor.consolidateFrameObservations(observations, config)
            emit(OcrScanEvent.Completed(finalCues))
        } finally {
            runCatching { recognizer.close() }
            runCatching { retriever.release() }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun TextRecognizer.recognizeBitmap(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) cont.resumeWithException(error)
                }
        }
}
