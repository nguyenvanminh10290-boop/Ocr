package com.example.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.example.ocr.SrtFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class VideoMetadata(
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.45f, 2.6f)
        } else {
            16f / 9f
        }
}

class SubtitleProjectRepository(
    private val dao: SubtitleProjectDao
) {
    val projects: Flow<List<SubtitleProjectEntity>> = dao.observeAll()

    suspend fun saveProject(
        projectId: String,
        videoTitle: String,
        videoUriString: String,
        durationMs: Long,
        roi: SubtitleRoi,
        cues: List<SubtitleCue>
    ) {
        val safeRoi = roi.normalized()
        val entity = SubtitleProjectEntity(
            id = projectId,
            videoTitle = videoTitle.ifBlank { "Video tiếng Trung" },
            videoUriString = videoUriString,
            durationMs = durationMs,
            roiLeft = safeRoi.left,
            roiTop = safeRoi.top,
            roiRight = safeRoi.right,
            roiBottom = safeRoi.bottom,
            cuesJson = SubtitleCuesJsonCodec.encode(cues),
            cueCount = cues.size,
            updatedAtMs = System.currentTimeMillis()
        )
        dao.upsert(entity)
    }

    suspend fun deleteProject(projectId: String) {
        dao.deleteById(projectId)
    }

    suspend fun readVideoMetadata(context: Context, uri: Uri): VideoMetadata = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(context, uri)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val rawW = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1280
            val rawH = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 720
            val rotation = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0

            val (w, h) = if (rotation == 90 || rotation == 270) rawH to rawW else rawW to rawH
            VideoMetadata(
                displayName = displayName,
                durationMs = durationMs,
                width = w,
                height = h
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "video_tieng_trung.mp4"
    }

    suspend fun writeSrtToUri(
        context: Context,
        destinationUri: Uri,
        cues: List<SubtitleCue>,
        mode: com.example.model.SrtExportMode = com.example.model.SrtExportMode.CHINESE_ONLY
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val content = SrtFormatter.toSrt(cues, mode)
            context.contentResolver.openOutputStream(destinationUri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Không thể mở tệp để ghi SRT.")
            cues.size
        }
    }

    suspend fun createShareableSrtUri(
        context: Context,
        baseFileName: String,
        cues: List<SubtitleCue>,
        mode: com.example.model.SrtExportMode = com.example.model.SrtExportMode.CHINESE_ONLY
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = baseFileName
                .substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9_\\-\\p{L}]"), "_")
                .ifBlank { "phude_tieng_trung" }
            val file = File(exportDir, "${safeName}${mode.fileSuffix}.srt")
            file.writeText(SrtFormatter.toSrt(cues, mode), Charsets.UTF_8)
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }
    }
}
