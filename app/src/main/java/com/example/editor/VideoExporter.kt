package com.example.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.util.MediaSaveHelper
import com.example.util.SavedMediaOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Channel-count-agnostic audio gain processor supporting 16-bit and float PCM streams,
 * preventing UnhandledAudioFormatException on mono/5.1/device-specific audio tracks.
 */
@OptIn(UnstableApi::class)
private class UniversalGainAudioProcessor(
    private val gain: Float
) : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (abs(gain - 1.0f) < 0.02f) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val out = replaceOutputBuffer(remaining)
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 2) {
                    val sample = inputBuffer.short.toInt()
                    val scaled = (sample * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    out.putShort(scaled.toShort())
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 4) {
                    val sample = inputBuffer.float
                    val scaled = (sample * gain).coerceIn(-1.0f, 1.0f)
                    out.putFloat(scaled)
                }
            }
        }
        out.flip()
    }
}

@OptIn(UnstableApi::class)
class TimedSubtitleBitmapOverlay(
    private val cues: List<EditorCueItem>,
    private val customTexts: List<CustomTextItem>,
    private val template: SubtitleStyleTemplate,
    private val position: SubtitlePosition,
    private val typeface: Typeface,
    private val textColorOverrideArgb: Int?,
    private val videoSpeed: Float
) : BitmapOverlay() {

    private var frameWidth = 1080
    private var frameHeight = 1920
    private var lastCacheKey: String? = "__init__"
    private var cachedBitmap: Bitmap? = null
    private var emptyBitmap: Bitmap? = null

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        val rawW = videoSize.width.coerceAtLeast(64)
        val rawH = videoSize.height.coerceAtLeast(64)
        val maxEdge = maxOf(rawW, rawH)
        val scale = if (maxEdge > 1280) 1280f / maxEdge.toFloat() else 1f
        frameWidth = ((rawW * scale).toInt().coerceAtLeast(64) / 2) * 2
        frameHeight = ((rawH * scale).toInt().coerceAtLeast(64) / 2) * 2
        lastCacheKey = "__reconfigured__"
        cachedBitmap = null
        emptyBitmap = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        // Because EditedMediaItem.setSpeed transforms timestamps BEFORE effects,
        // convert output timeline time back to source timeline ms to match cue timings.
        val outputTimeMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
        val sourceTimeMs = (outputTimeMs * videoSpeed.coerceIn(0.5f, 2.0f)).roundToLong()

        val activeCue = cues.firstOrNull { cue ->
            sourceTimeMs in cue.startMs..cue.endMs && cue.subtitleText.isNotBlank()
        }
        val activeCustoms = customTexts.filter { item ->
            sourceTimeMs in item.startMs..item.endMs && item.text.isNotBlank()
        }

        if (activeCue == null && activeCustoms.isEmpty()) {
            lastCacheKey = null
            // Keep uniform (frameWidth x frameHeight) bitmap dimensions to prevent GL texture resize stalls
            return emptyBitmap ?: Bitmap.createBitmap(frameWidth, frameHeight, Bitmap.Config.ARGB_8888).also {
                emptyBitmap = it
            }
        }

        val key = buildString {
            append(activeCue?.id ?: "none")
            append('|')
            append(activeCue?.subtitleText ?: "")
            activeCustoms.forEach {
                append('|').append(it.id).append(':').append(it.text)
            }
        }
        if (key == lastCacheKey && cachedBitmap != null) {
            return cachedBitmap!!
        }

        val layers = buildList {
            if (activeCue != null) {
                add(
                    OverlayTextLayer(
                        text = activeCue.subtitleText,
                        template = template,
                        position = position,
                        textColorOverrideArgb = textColorOverrideArgb
                    )
                )
            }
            activeCustoms.forEach { custom ->
                add(
                    OverlayTextLayer(
                        text = custom.text,
                        template = CapCutTemplates.findById(custom.templateId),
                        position = custom.position,
                        textColorOverrideArgb = custom.customColorArgb
                    )
                )
            }
        }

        val rendered = SubtitleOverlayRenderer.renderCompositeOverlay(
            width = frameWidth,
            height = frameHeight,
            layers = layers,
            typeface = typeface
        )
        lastCacheKey = key
        cachedBitmap = rendered
        return rendered
    }

    override fun release() {
        super.release()
        cachedBitmap = null
        emptyBitmap = null
    }
}

object VideoExporter {

    @OptIn(UnstableApi::class)
    suspend fun exportVideoToMediaStore(
        context: Context,
        videoUri: Uri,
        fileName: String,
        cues: List<EditorCueItem>,
        customTexts: List<CustomTextItem>,
        blurConfig: BlurOverlayConfig,
        template: SubtitleStyleTemplate,
        position: SubtitlePosition,
        fontItem: EditorFontItem,
        textColorOverrideArgb: Int?,
        originalAudioVolume: Float,
        dubbingAudioVolume: Float,
        videoSpeed: Float,
        isMirrored: Boolean,
        autoFitVoiceToSlot: Boolean = true,
        onProgress: (Int) -> Unit
    ): Result<SavedMediaOutput> {
        val tempOutFile = File(context.cacheDir, "hansub_export_${System.currentTimeMillis()}.mp4")
        return try {
            renderEditedMp4ToFile(
                context = context,
                videoUri = videoUri,
                outputFile = tempOutFile,
                cues = cues,
                customTexts = customTexts,
                blurConfig = blurConfig,
                template = template,
                position = position,
                fontItem = fontItem,
                textColorOverrideArgb = textColorOverrideArgb,
                originalAudioVolume = originalAudioVolume,
                dubbingAudioVolume = dubbingAudioVolume,
                videoSpeed = videoSpeed,
                isMirrored = isMirrored,
                autoFitVoiceToSlot = autoFitVoiceToSlot,
                onProgress = onProgress
            )
            MediaSaveHelper.saveVideoFileToMediaStore(context, fileName, tempOutFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tempOutFile.delete() }
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun exportVideoToUri(
        context: Context,
        videoUri: Uri,
        destinationUri: Uri,
        outputFileName: String,
        cues: List<EditorCueItem>,
        customTexts: List<CustomTextItem>,
        blurConfig: BlurOverlayConfig,
        template: SubtitleStyleTemplate,
        position: SubtitlePosition,
        fontItem: EditorFontItem,
        textColorOverrideArgb: Int?,
        originalAudioVolume: Float,
        dubbingAudioVolume: Float,
        videoSpeed: Float,
        isMirrored: Boolean,
        autoFitVoiceToSlot: Boolean = true,
        onProgress: (Int) -> Unit
    ): Result<SavedMediaOutput> {
        val tempOutFile = File(context.cacheDir, "hansub_export_${System.currentTimeMillis()}.mp4")
        return try {
            renderEditedMp4ToFile(
                context = context,
                videoUri = videoUri,
                outputFile = tempOutFile,
                cues = cues,
                customTexts = customTexts,
                blurConfig = blurConfig,
                template = template,
                position = position,
                fontItem = fontItem,
                textColorOverrideArgb = textColorOverrideArgb,
                originalAudioVolume = originalAudioVolume,
                dubbingAudioVolume = dubbingAudioVolume,
                videoSpeed = videoSpeed,
                isMirrored = isMirrored,
                autoFitVoiceToSlot = autoFitVoiceToSlot,
                onProgress = onProgress
            )
            val shareUri = withContext(Dispatchers.IO) {
                MediaSaveHelper.copyFileToSafUri(context, destinationUri, tempOutFile)
                MediaSaveHelper.copyFileToShareCache(context, outputFileName, tempOutFile)
            }
            Result.success(
                SavedMediaOutput(
                    uri = destinationUri,
                    displayLocation = outputFileName,
                    fileSizeBytes = tempOutFile.length(),
                    shareUri = shareUri
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tempOutFile.delete() }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun renderEditedMp4ToFile(
        context: Context,
        videoUri: Uri,
        outputFile: File,
        cues: List<EditorCueItem>,
        customTexts: List<CustomTextItem>,
        blurConfig: BlurOverlayConfig,
        template: SubtitleStyleTemplate,
        position: SubtitlePosition,
        fontItem: EditorFontItem,
        textColorOverrideArgb: Int?,
        originalAudioVolume: Float,
        dubbingAudioVolume: Float,
        videoSpeed: Float,
        isMirrored: Boolean,
        autoFitVoiceToSlot: Boolean,
        onProgress: (Int) -> Unit
    ) {
        val safeSpeed = videoSpeed.coerceIn(0.5f, 2.0f)
        val typeface = FontLibraryManager.resolveAndroidTypeface(context, fontItem)
        val (sourceHasAudio, sourceVideoDurationMs) = withContext(Dispatchers.IO) {
            probeVideoAudioAndDuration(context, videoUri)
        }
        val keepVideoAudio = sourceHasAudio && originalAudioVolume > 0.02f

        val videoEffects = mutableListOf<Effect>()
        if (isMirrored) {
            videoEffects.add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(-1f, 1f)
                    .build()
            )
        }
        val cleanBlur = blurConfig.normalized()
        if (cleanBlur.enabled) {
            videoEffects.add(BlurRegionGlEffect(cleanBlur.region, cleanBlur.intensity))
        }
        val overlay = TimedSubtitleBitmapOverlay(
            cues = cues,
            customTexts = customTexts,
            template = template,
            position = position,
            typeface = typeface,
            textColorOverrideArgb = textColorOverrideArgb,
            videoSpeed = safeSpeed
        )
        videoEffects.add(OverlayEffect(listOf(overlay)))

        val videoAudioProcessors = if (keepVideoAudio) {
            buildGainProcessors(originalAudioVolume)
        } else {
            emptyList()
        }

        val itemBuilder = EditedMediaItem.Builder(MediaItem.fromUri(videoUri))
            .setRemoveAudio(!keepVideoAudio)
            .setEffects(Effects(videoAudioProcessors, videoEffects))

        if (abs(safeSpeed - 1.0f) > 0.02f) {
            itemBuilder.setSpeed(
                object : SpeedProvider {
                    override fun getSpeed(presentationTimeUs: Long): Float = safeSpeed
                    override fun getNextSpeedChangeTimeUs(presentationTimeUs: Long): Long = C.TIME_UNSET
                }
            )
        }

        val videoSequence = EditedMediaItemSequence.Builder(
            if (keepVideoAudio) {
                setOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO)
            } else {
                setOf(C.TRACK_TYPE_VIDEO)
            }
        )
            .addItem(itemBuilder.build())
            .build()

        val sequences = mutableListOf(videoSequence)

        val dubbedCues = cues
            .filter { !it.localAudioPath.isNullOrBlank() && File(it.localAudioPath).exists() && File(it.localAudioPath).length() > 0L }
            .sortedBy { it.startMs }

        if (dubbedCues.isNotEmpty() && dubbingAudioVolume > 0.02f) {
            val audioSeq = buildDubbingAudioSequence(
                dubbedCues = dubbedCues,
                dubbingVolume = dubbingAudioVolume,
                videoSpeed = safeSpeed,
                videoDurationMs = sourceVideoDurationMs,
                autoFitVoiceToSlot = autoFitVoiceToSlot
            )
            if (audioSeq != null) {
                sequences.add(audioSeq)
            }
        }

        val composition = Composition.Builder(sequences)
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()

        runTransformerOnMain(
            context = context,
            composition = composition,
            outputPath = outputFile.absolutePath,
            onProgress = onProgress
        )

        if (!outputFile.exists() || outputFile.length() == 0L) {
            throw IOException("Tệp video render ra bị trống.")
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildDubbingAudioSequence(
        dubbedCues: List<EditorCueItem>,
        dubbingVolume: Float,
        videoSpeed: Float,
        videoDurationMs: Long,
        autoFitVoiceToSlot: Boolean
    ): EditedMediaItemSequence? {
        val validEntries = dubbedCues.mapNotNull { cue ->
            val filePath = cue.localAudioPath ?: return@mapNotNull null
            val file = File(filePath)
            if (!file.exists() || file.length() == 0L) return@mapNotNull null
            val rawMs = readAudioDurationUs(file) / 1000L
            if (rawMs <= 0L) return@mapNotNull null
            Triple(cue, file, rawMs)
        }
        if (validEntries.isEmpty()) return null

        val rawDurationsMs = validEntries.associate { (cue, _, rawMs) -> cue.id to rawMs }
        val fitsById = CueSlotFitCalculator.computeSequenceFits(
            dubbedCues = validEntries.map { it.first },
            rawDurationsMs = rawDurationsMs,
            videoDurationMs = videoDurationMs,
            videoSpeed = videoSpeed,
            autoFitVoiceToSlot = autoFitVoiceToSlot
        ).associateBy { it.cueId }

        val seqBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        var timelineCursorUs = 0L
        var addedCount = 0

        for ((cue, file, _) in validEntries) {
            val fit = fitsById[cue.id] ?: continue
            if (fit.shouldSkipPastVideoEnd) continue

            val targetStartUs = (fit.targetStartOutputMs * 1000L).coerceAtLeast(0L)
            if (targetStartUs > timelineCursorUs) {
                seqBuilder.addGap(targetStartUs - timelineCursorUs)
                timelineCursorUs = targetStartUs
            }

            val mediaItemBuilder = MediaItem.Builder().setUri(Uri.fromFile(file))
            if (fit.clipEndSourceMs != null && fit.clipEndSourceMs > 0L) {
                mediaItemBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setEndPositionMs(fit.clipEndSourceMs)
                        .build()
                )
            }

            val effectiveSpeed = fit.effectiveSpeed
            val audioProcessors = mutableListOf<AudioProcessor>()
            if (abs(effectiveSpeed - 1.0f) > 0.02f) {
                audioProcessors.add(SonicAudioProcessor().apply { setSpeed(effectiveSpeed) })
            }
            audioProcessors.addAll(buildGainProcessors(dubbingVolume))

            val audioItem = EditedMediaItem.Builder(mediaItemBuilder.build())
                .setRemoveVideo(true)
                .setEffects(Effects(audioProcessors, emptyList()))
                .build()

            seqBuilder.addItem(audioItem)
            val addedDurationUs = (fit.expectedOutputDurationMs * 1000L).coerceAtLeast(50_000L)
            timelineCursorUs += addedDurationUs
            addedCount++
        }

        return if (addedCount > 0) seqBuilder.build() else null
    }

    private fun probeVideoAudioAndDuration(context: Context, videoUri: Uri): Pair<Boolean, Long> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, videoUri)
            val hasAudioStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            val hasAudio = hasAudioStr.equals("yes", ignoreCase = true) || hasAudioStr == "1"
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            hasAudio to durMs
        } catch (_: Exception) {
            true to 0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun readAudioDurationUs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            ms * 1000L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildGainProcessors(volume: Float): List<AudioProcessor> {
        val safeVol = volume.coerceIn(0f, 1.5f)
        if (abs(safeVol - 1.0f) < 0.02f) return emptyList()
        return listOf(UniversalGainAudioProcessor(safeVol))
    }

    @OptIn(UnstableApi::class)
    private suspend fun runTransformerOnMain(
        context: Context,
        composition: Composition,
        outputPath: String,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var transformerRef: Transformer? = null

            val pollRunnable = object : Runnable {
                override fun run() {
                    val t = transformerRef ?: return
                    val state = t.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 99))
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                        handler.postDelayed(this, 250L)
                    }
                }
            }

            val listener = object : Transformer.Listener {
                override fun onCompleted(comp: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(pollRunnable)
                    onProgress(100)
                    if (continuation.isActive) {
                        continuation.resume(Unit)
                    }
                }

                override fun onError(
                    comp: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    handler.removeCallbacks(pollRunnable)
                    if (continuation.isActive) {
                        val codeName = exportException.errorCodeName
                        val detail = exportException.cause?.localizedMessage
                            ?: exportException.localizedMessage
                            ?: "Không thể xuất video MP4."
                        continuation.resumeWithException(
                            IOException("Lỗi xuất video [$codeName]: $detail", exportException)
                        )
                    }
                }
            }

            val transformer = Transformer.Builder(context)
                .addListener(listener)
                .build()
            transformerRef = transformer

            continuation.invokeOnCancellation {
                handler.removeCallbacks(pollRunnable)
                runCatching { transformer.cancel() }
            }

            transformer.start(composition, outputPath)
            handler.postDelayed(pollRunnable, 200L)
        }
    }
}
