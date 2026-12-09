package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Collections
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

private data class SampledRoiFrame(
    val index: Int,
    val timestampMs: Long,
    val croppedBitmap: Bitmap
)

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

            val naturalPadded = BitmapSubtitleProcessor.prepareNaturalOcrBitmap(cropped)
            if (!cropped.isRecycled) {
                cropped.recycle()
            }

            val ocrOutcome = runDualPassOcr(recognizer, naturalPadded, config)

            FrameTestResult(
                timestampMs = timestampMs,
                recognizedText = ocrOutcome.normalizedText,
                rawText = ocrOutcome.rawText,
                croppedBitmap = ocrOutcome.previewBitmap,
                boxCount = ocrOutcome.boxCount,
                hasChinese = ChineseTextPostProcessor.containsChinese(ocrOutcome.normalizedText)
            )
        } finally {
            runCatching { recognizer.close() }
            runCatching { retriever.release() }
        }
    }

    /**
     * High-speed single-pass MediaCodec video decoder feeding a bounded Channel of
     * cropped ROI bitmaps to concurrent ML Kit OCR inference, with automatic fallback
     * to MediaMetadataRetriever if the device/codec cannot yield YUV_420_888 images.
     */
    fun scanVideo(
        context: Context,
        videoUri: Uri,
        durationMs: Long,
        roi: SubtitleRoi,
        config: OcrScanConfig
    ): Flow<OcrScanEvent> = flow {
        val stepMs = config.sampleIntervalMs.coerceAtLeast(150L)
        val effectiveDuration = resolveDurationMs(context, videoUri, durationMs).coerceAtLeast(stepMs)
        val estimatedTotalFrames = ((effectiveDuration / stepMs).toInt() + 1).coerceAtLeast(1)

        val observations = Collections.synchronizedList(mutableListOf<FrameObservation>())
        val frameChannel = Channel<SampledRoiFrame>(capacity = 6)
        val recognizer = createRecognizer()

        try {
            coroutineScope {
                val producerJob = launch(Dispatchers.IO) {
                    try {
                        val decodedCount = decodeSequentiallyWithMediaCodec(
                            context = context,
                            videoUri = videoUri,
                            roi = roi,
                            stepMs = stepMs,
                            channel = frameChannel
                        )
                        if (decodedCount == 0) {
                            decodeWithRetrieverFallback(
                                context = context,
                                videoUri = videoUri,
                                durationMs = effectiveDuration,
                                roi = roi,
                                stepMs = stepMs,
                                exactSeeking = config.exactFrameSeeking,
                                channel = frameChannel
                            )
                        }
                    } catch (_: UnsupportedOperationException) {
                        decodeWithRetrieverFallback(
                            context = context,
                            videoUri = videoUri,
                            durationMs = effectiveDuration,
                            roi = roi,
                            stepMs = stepMs,
                            exactSeeking = config.exactFrameSeeking,
                            channel = frameChannel
                        )
                    } finally {
                        frameChannel.close()
                    }
                }

                var processed = 0
                var lastSignature: ByteArray? = null
                var lastNormText = ""
                var lastRawText = ""
                var sameCount = 0

                for (sampled in frameChannel) {
                    currentCoroutineContext().ensureActive()

                    val cropped = sampled.croppedBitmap
                    try {
                        val sig = BitmapSubtitleProcessor.computeLumaSignature(cropped)
                        val diff = lastSignature?.let { BitmapSubtitleProcessor.meanAbsoluteDiff(it, sig) }
                            ?: 255f

                        // Only reuse previous frame if pixels are virtually identical (static pause)
                        val virtuallyIdentical = lastSignature != null && diff < 1.1f && sameCount < 2
                        if (virtuallyIdentical) {
                            sameCount++
                            observations.add(
                                FrameObservation(
                                    timestampMs = sampled.timestampMs,
                                    rawText = lastRawText,
                                    normalizedText = lastNormText
                                )
                            )
                        } else {
                            sameCount = 0
                            lastSignature = sig
                            val prepared = BitmapSubtitleProcessor.prepareNaturalOcrBitmap(cropped)
                            try {
                                val outcome = runDualPassOcr(
                                    recognizer = recognizer,
                                    naturalPadded = prepared,
                                    config = config,
                                    keepPreviewBitmap = false
                                )
                                lastRawText = outcome.rawText
                                lastNormText = outcome.normalizedText
                                observations.add(
                                    FrameObservation(
                                        timestampMs = sampled.timestampMs,
                                        rawText = outcome.rawText,
                                        normalizedText = outcome.normalizedText
                                    )
                                )
                            } finally {
                                if (!prepared.isRecycled) {
                                    prepared.recycle()
                                }
                            }
                        }
                    } finally {
                        if (!cropped.isRecycled) {
                            cropped.recycle()
                        }
                    }

                    processed++
                    if (processed % 8 == 0 || processed >= estimatedTotalFrames) {
                        val partial = if (processed % 24 == 0 || processed >= estimatedTotalFrames) {
                            val snapshot = observations.sortedBy { it.timestampMs }
                            ChineseTextPostProcessor.consolidateFrameObservations(snapshot, config)
                        } else {
                            emptyList()
                        }
                        emit(
                            OcrScanEvent.Progress(
                                processedFrames = processed,
                                totalFrames = maxOf(estimatedTotalFrames, processed),
                                currentTimestampMs = sampled.timestampMs,
                                partialCues = partial
                            )
                        )
                    }
                }

                producerJob.join()
            }

            val finalObservations = observations.sortedBy { it.timestampMs }
            val finalCues = ChineseTextPostProcessor.consolidateFrameObservations(finalObservations, config)
            emit(OcrScanEvent.Completed(finalCues))
        } finally {
            runCatching { recognizer.close() }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun decodeSequentiallyWithMediaCodec(
        context: Context,
        videoUri: Uri,
        roi: SubtitleRoi,
        stepMs: Long,
        channel: Channel<SampledRoiFrame>
    ): Int {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, videoUri, null)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (trackIndex < 0 || trackFormat == null) return 0

            extractor.selectTrack(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return 0
            val rotationDegrees = if (trackFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                trackFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else {
                0
            }

            trackFormat.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )

            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(trackFormat, null, null, 0)
                start()
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var nextTargetUs = 0L
            val stepUs = stepMs * 1000L
            var emittedCount = 0
            var eosWaitRetries = 0

            while (!outputDone) {
                currentCoroutineContext().ensureActive()

                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(8_000L)
                    if (inIndex >= 0) {
                        val inBuf = decoder.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val ptsUs = extractor.sampleTime
                                decoder.queueInputBuffer(inIndex, 0, sampleSize, ptsUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIndex = decoder.dequeueOutputBuffer(bufferInfo, 8_000L)
                if (outIndex >= 0) {
                    eosWaitRetries = 0
                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    val ptsUs = bufferInfo.presentationTimeUs

                    if (!isEos && bufferInfo.size > 0 && ptsUs >= nextTargetUs) {
                        val image = runCatching { decoder.getOutputImage(outIndex) }.getOrNull()
                        if (image == null) {
                            decoder.releaseOutputBuffer(outIndex, false)
                            if (emittedCount == 0) {
                                throw UnsupportedOperationException("Codec did not expose YUV output Image")
                            }
                        } else {
                            try {
                                val roiBitmap = BitmapSubtitleProcessor.extractRoiBitmapFromYuvImage(
                                    image = image,
                                    displayRoi = roi,
                                    rotationDegrees = rotationDegrees
                                )
                                val frameIdx = emittedCount++
                                while (nextTargetUs <= ptsUs) {
                                    nextTargetUs += stepUs
                                }
                                channel.send(
                                    SampledRoiFrame(
                                        index = frameIdx,
                                        timestampMs = (ptsUs / 1000L).coerceAtLeast(0L),
                                        croppedBitmap = roiBitmap
                                    )
                                )
                            } finally {
                                image.close()
                            }
                            decoder.releaseOutputBuffer(outIndex, false)
                        }
                    } else {
                        decoder.releaseOutputBuffer(outIndex, false)
                    }

                    if (isEos) {
                        outputDone = true
                    }
                } else if (inputDone) {
                    eosWaitRetries++
                    if (eosWaitRetries > 160) {
                        outputDone = true
                    }
                }
            }

            return emittedCount
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private suspend fun decodeWithRetrieverFallback(
        context: Context,
        videoUri: Uri,
        durationMs: Long,
        roi: SubtitleRoi,
        stepMs: Long,
        exactSeeking: Boolean,
        channel: Channel<SampledRoiFrame>
    ) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, videoUri)
            val option = if (exactSeeking) {
                MediaMetadataRetriever.OPTION_CLOSEST
            } else {
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            }
            var t = 0L
            var idx = 0
            while (t < durationMs) {
                currentCoroutineContext().ensureActive()
                val raw = retriever.getFrameAtTime(t * 1000L, option)
                if (raw != null) {
                    val cropped = BitmapSubtitleProcessor.cropToRoi(raw, roi)
                    if (cropped !== raw) {
                        raw.recycle()
                    }
                    channel.send(SampledRoiFrame(idx++, t, cropped))
                }
                t += stepMs
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    private data class OcrPassOutcome(
        val rawText: String,
        val normalizedText: String,
        val boxCount: Int,
        val previewBitmap: Bitmap?
    )

    private suspend fun runDualPassOcr(
        recognizer: TextRecognizer,
        naturalPadded: Bitmap,
        config: OcrScanConfig,
        keepPreviewBitmap: Boolean = true
    ): OcrPassOutcome {
        // Pass 1: Natural upscaled + padded crop preserves delicate Chinese strokes without breaking into ! or ;
        val pass1Vision = recognizer.recognizeBitmap(naturalPadded)
        val pass1Norm = ChineseTextPostProcessor.normalizeSubtitleText(
            raw = pass1Vision.text,
            chineseOnlyFilter = config.chineseOnlyFilter
        )

        if (!config.enhanceContrast) {
            return OcrPassOutcome(
                rawText = pass1Vision.text.trim(),
                normalizedText = pass1Norm,
                boxCount = pass1Vision.textBlocks.size,
                previewBitmap = if (keepPreviewBitmap) naturalPadded else null
            )
        }

        // If natural pass already gave a solid Chinese result (>= 3 Hanzi) and has clean strokes,
        // still optionally verify contrast pass ONLY when natural pass missed text or looks short/weak.
        val pass1Hanzi = ChineseTextPostProcessor.countChineseChars(pass1Norm)
        if (pass1Hanzi >= 4) {
            return OcrPassOutcome(
                rawText = pass1Vision.text.trim(),
                normalizedText = pass1Norm,
                boxCount = pass1Vision.textBlocks.size,
                previewBitmap = if (keepPreviewBitmap) naturalPadded else null
            )
        }

        val enhanced = BitmapSubtitleProcessor.enhanceContrastForSubtitles(naturalPadded)
        val pass2Vision = recognizer.recognizeBitmap(enhanced)
        val pass2Norm = ChineseTextPostProcessor.normalizeSubtitleText(
            raw = pass2Vision.text,
            chineseOnlyFilter = config.chineseOnlyFilter
        )
        val pass2Hanzi = ChineseTextPostProcessor.countChineseChars(pass2Norm)

        return if (pass2Hanzi > pass1Hanzi || (pass1Norm.isBlank() && pass2Norm.isNotBlank())) {
            if (keepPreviewBitmap && !naturalPadded.isRecycled) {
                naturalPadded.recycle()
            } else if (!keepPreviewBitmap && !enhanced.isRecycled) {
                enhanced.recycle()
            }
            OcrPassOutcome(
                rawText = pass2Vision.text.trim(),
                normalizedText = pass2Norm,
                boxCount = pass2Vision.textBlocks.size,
                previewBitmap = if (keepPreviewBitmap) enhanced else null
            )
        } else {
            if (!enhanced.isRecycled) {
                enhanced.recycle()
            }
            OcrPassOutcome(
                rawText = pass1Vision.text.trim(),
                normalizedText = pass1Norm,
                boxCount = pass1Vision.textBlocks.size,
                previewBitmap = if (keepPreviewBitmap) naturalPadded else null
            )
        }
    }

    private fun resolveDurationMs(context: Context, videoUri: Uri, fallbackMs: Long): Long {
        if (fallbackMs > 0L) return fallbackMs
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, videoUri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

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
