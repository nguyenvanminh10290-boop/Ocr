package com.example.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class SavedMediaOutput(
    val uri: Uri,
    val displayLocation: String,
    val fileSizeBytes: Long,
    val shareUri: Uri? = null
)

object MediaSaveHelper {

    suspend fun saveAudioToMediaStore(
        context: Context,
        fileName: String,
        audioBytes: ByteArray
    ): Result<SavedMediaOutput> = withContext(Dispatchers.IO) {
        runCatching {
            if (audioBytes.isEmpty()) {
                throw IOException("Dữ liệu âm thanh bị rỗng.")
            }
            val safeName = sanitizeFileName(fileName, defaultName = "hansub_dubbing", ext = "mp3")
            val shareUri = writeTempShareFile(context, safeName, audioBytes)

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                throw UnsupportedOperationException("Android dưới 10 cần dùng trình chọn thư mục để lưu tệp.")
            }

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/HanSub")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }

            val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Không thể tạo tệp MP3 trong thư viện Music/HanSub.")

            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    out.write(audioBytes)
                    out.flush()
                } ?: throw IOException("Không thể mở luồng ghi tệp MP3 vào MediaStore.")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw e
            }

            SavedMediaOutput(
                uri = itemUri,
                displayLocation = "Music/HanSub/$safeName",
                fileSizeBytes = audioBytes.size.toLong(),
                shareUri = shareUri
            )
        }
    }

    suspend fun saveVideoFileToMediaStore(
        context: Context,
        fileName: String,
        sourceFile: File
    ): Result<SavedMediaOutput> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                throw IOException("Tệp video render ra bị trống.")
            }
            val safeName = sanitizeFileName(fileName, defaultName = "hansub_edit", ext = "mp4")
            val shareUri = copyFileToShareCache(context, safeName, sourceFile)

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                throw UnsupportedOperationException("Android dưới 10 cần dùng trình chọn thư mục để lưu tệp.")
            }

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/HanSub")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }

            val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Không thể tạo tệp MP4 trong thư viện Movies/HanSub.")

            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                } ?: throw IOException("Không thể mở luồng ghi tệp MP4 vào MediaStore.")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw e
            }

            SavedMediaOutput(
                uri = itemUri,
                displayLocation = "Movies/HanSub/$safeName",
                fileSizeBytes = sourceFile.length(),
                shareUri = shareUri
            )
        }
    }

    fun writeBytesToSafUri(
        context: Context,
        destinationUri: Uri,
        bytes: ByteArray
    ) {
        val out = runCatching { context.contentResolver.openOutputStream(destinationUri) }.getOrNull()
            ?: runCatching { context.contentResolver.openOutputStream(destinationUri, "wt") }.getOrNull()
            ?: context.contentResolver.openOutputStream(destinationUri, "w")
            ?: throw IOException("Không thể mở tệp đích để lưu dữ liệu.")
        out.use { stream ->
            stream.write(bytes)
            stream.flush()
        }
    }

    fun copyFileToSafUri(
        context: Context,
        destinationUri: Uri,
        sourceFile: File
    ) {
        val out = runCatching { context.contentResolver.openOutputStream(destinationUri) }.getOrNull()
            ?: runCatching { context.contentResolver.openOutputStream(destinationUri, "wt") }.getOrNull()
            ?: context.contentResolver.openOutputStream(destinationUri, "w")
            ?: throw IOException("Không thể mở tệp MP4 đích để ghi dữ liệu.")
        out.use { stream ->
            sourceFile.inputStream().use { input ->
                input.copyTo(stream)
            }
            stream.flush()
        }
    }

    fun writeTempShareFile(context: Context, fileName: String, bytes: ByteArray): Uri? {
        return runCatching {
            val dir = File(context.cacheDir, "media_exports").apply { mkdirs() }
            cleanupOldExports(dir)
            val target = File(dir, fileName)
            target.writeBytes(bytes)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrNull()
    }

    fun copyFileToShareCache(context: Context, fileName: String, sourceFile: File): Uri? {
        return runCatching {
            val dir = File(context.cacheDir, "media_exports").apply { mkdirs() }
            cleanupOldExports(dir)
            val target = File(dir, fileName)
            sourceFile.copyTo(target, overwrite = true)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrNull()
    }

    private fun cleanupOldExports(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(4).forEach { runCatching { it.delete() } }
    }

    private fun sanitizeFileName(rawName: String, defaultName: String, ext: String): String {
        val stem = rawName
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_\\-\\p{L}]"), "_")
            .ifBlank { defaultName }
        return "$stem.$ext"
    }
}
