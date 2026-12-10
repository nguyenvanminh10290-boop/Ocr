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
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@OptIn(UnstableApi::class)
class TimedSubtitleBitmapOverlay(
    private val cues: List<EditorCueItem>,
    private val template: SubtitleStyleTemplate,
    private val position: SubtitlePosition,
    private val typeface: Typeface,
    private val textColorOverrideArgb: Int?
) : BitmapOverlay() {

    private var frameWidth = 1080
    private var frameHeight = 1920
    private var lastCueId: String? = "__init__"
    private var cachedBitmap: Bitmap? = null
    private var emptyBitmap: Bitmap? = null

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        val rawW = videoSize.width.coerceAtLeast(64)
        val rawH = videoSize.height.coerceAtLeast(64)
        // Cap overlay canvas to <=1280px max edge for fast GPU upload while keeping aspect ratio
        val maxEdge = maxOf(rawW, rawH)
        val scale = if (maxEdge > 1280) 1280f / maxEdge.toFloat() else 1f
        frameWidth = (rawW * scale).toInt().coerceAtLeast(64)
        frameHeight = (rawH * scale).toInt().coerceAtLeast(64)
        lastCueId = "__reconfigured__"
        cachedBitmap = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val timeMs = presentationTimeUs / 1000L
        val activeCue = cues.firstOrNull { cue ->
            timeMs in cue.startMs..cue.endMs && cue.subtitleText.isNotBlank()
        }

        if (activeCue == null) {
            lastCueId = null
            return emptyBitmap ?: Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).also {
                emptyBitmap = it
            }
        }

        if (activeCue.id == lastCueId && cachedBitmap != null) {
            return cachedBitmap!!
        }

        val rendered = SubtitleOverlayRenderer.renderFrameOverlay(
            width = frameWidth,
            height = frameHeight,
            text = activeCue.subtitleText,
            template = template,
            position = position,
            typeface = typeface,
            textColorOverrideArgb = textColorOverrideArgb
        )
        lastCueId = activeCue.id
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
    suspend fun exportVideoToUri(
        context: Context,
        videoUri: Uri,
        destinationUri: Uri,
        cues: List<EditorCueItem>,
        template: SubtitleStyleTemplate,
        position: SubtitlePosition,
        fontItem: EditorFontItem,
        textColorOverrideArgb: Int?,
        originalAudioVolume: Float,
        dubbingAudioVolume: Float,
        onProgress: (Int) -> Unit
    ): Result<Long> {
        val tempOutFile = File(context.cacheDir, "hansub_export_${System.currentTimeMillis()}.mp4")
        return try {
            val typeface = FontLibraryManager.resolveAndroidTypeface(context, fontItem)
            val overlay = TimedSubtitleBitmapOverlay(
                cues = cues,
                template = template,
                position = position,
                typeface = typeface,
                textColorOverrideArgb = textColorOverrideArgb
            )
            val overlayEffect = OverlayEffect(listOf(overlay))

            val videoAudioProcessors = buildGainProcessors(originalAudioVolume)
            val mainVideoItem = EditedMediaItem.Builder(MediaItem.fromUri(videoUri))
                .setRemoveAudio(originalAudioVolume <= 0.02f)
                .setEffects(Effects(videoAudioProcessors, listOf(overlayEffect)))
                .build()

            val videoSequence = EditedMediaItemSequence.Builder(
                if (originalAudioVolume <= 0.02f) {
                    setOf(C.TRACK_TYPE_VIDEO)
                } else {
                    setOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO)
                }
            )
                .addItem(mainVideoItem)
                .build()

            val sequences = mutableListOf(videoSequence)

            // Build timed dubbing audio sequence if synthesized MP3 clips exist and volume > 0
            val dubbedCues = cues
                .filter { !it.localAudioPath.isNullOrBlank() && File(it.localAudioPath).exists() }
                .sortedBy { it.startMs }

            if (dubbedCues.isNotEmpty() && dubbingAudioVolume > 0.02f) {
                val audioSeq = buildDubbingAudioSequence(dubbedCues, dubbingAudioVolume)
                if (audioSeq != null) {
                    sequences.add(audioSeq)
                }
            }

            val composition = Composition.Builder(sequences).build()

            runTransformerOnMain(
                context = context,
                composition = composition,
                outputPath = tempOutFile.absolutePath,
                onProgress = onProgress
            )

            val writtenBytes = withContext(Dispatchers.IO) {
                if (!tempOutFile.exists() || tempOutFile.length() == 0L) {
                    throw IOException("Tệp video xuất ra bị trống.")
                }
                context.contentResolver.openOutputStream(destinationUri, "w")?.use { out ->
                    tempOutFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                } ?: throw IOException("Không thể ghi tệp MP4 vào bộ nhớ đích.")
                tempOutFile.length()
            }
            Result.success(writtenBytes)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tempOutFile.delete() }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildDubbingAudioSequence(
        dubbedCues: List<EditorCueItem>,
        dubbingVolume: Float
    ): EditedMediaItemSequence? {
        val seqBuilder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        var timelineCursorUs = 0L
        var addedCount = 0

        for (cue in dubbedCues) {
            val filePath = cue.localAudioPath ?: continue
            val file = File(filePath)
            if (!file.exists()) continue

            val rawDurationUs = readAudioDurationUs(file)
            if (rawDurationUs <= 0L) continue

            val targetStartUs = (cue.startMs * 1000L).coerceAtLeast(0L)
            if (targetStartUs > timelineCursorUs) {
                seqBuilder.addGap(targetStartUs - timelineCursorUs)
                timelineCursorUs = targetStartUs
            }

            val speed = cue.speechSpeed.coerceIn(0.75f, 1.6f)
            val sonic = SonicAudioProcessor().apply {
                setSpeed(speed)
            }
            val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>(sonic)
            audioProcessors.addAll(buildGainProcessors(dubbingVolume))

            val audioItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(file)))
                .setRemoveVideo(true)
                .setEffects(Effects(audioProcessors, emptyList()))
                .build()

            seqBuilder.addItem(audioItem)
            val scaledDurationUs = (rawDurationUs / speed).toLong().coerceAtLeast(50_000L)
            timelineCursorUs += scaledDurationUs
            addedCount++
        }

        return if (addedCount > 0) seqBuilder.build() else null
    }

    private fun readAudioDurationUs(file: File): Long {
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
    private fun buildGainProcessors(volume: Float): List<androidx.media3.common.audio.AudioProcessor> {
        val safeVol = volume.coerceIn(0f, 1.5f)
        if (kotlin.math.abs(safeVol - 1.0f) < 0.03f) return emptyList()
        val gainProcessor = ChannelMixingAudioProcessor()
        // Support mono (1->1) and stereo (2->2) gain matrices cleanly
        gainProcessor.putChannelMixingMatrix(
            ChannelMixingMatrix(1, 1, floatArrayOf(safeVol))
        )
        gainProcessor.putChannelMixingMatrix(
            ChannelMixingMatrix(2, 2, floatArrayOf(safeVol, 0f, 0f, safeVol))
        )
        return listOf(gainProcessor)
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
                        continuation.resumeWithException(
                            IOException(
                                exportException.localizedMessage ?: "Không thể xuất video MP4.",
                                exportException
                            )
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
