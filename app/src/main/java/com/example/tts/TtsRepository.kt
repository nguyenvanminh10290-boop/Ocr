package com.example.tts

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.BuildConfig
import com.example.util.MediaSaveHelper
import com.example.util.SavedMediaOutput
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Response
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

interface TtsRepository {
    suspend fun fetchVoices(language: String): Result<List<VoiceOption>>
    suspend fun createTtsJob(
        text: String,
        voiceId: String,
        language: String,
        speed: Float = 1.0f
    ): Result<TtsCreateResponseDto>

    suspend fun getTtsJobStatus(jobId: String): Result<TtsJobStatusResponseDto>
    suspend fun saveAudioToUri(context: Context, audioUrl: String, destinationUri: Uri): Result<Long>
    suspend fun saveAudioPlaylistToUri(
        context: Context,
        audioUrls: List<String>,
        destinationUri: Uri
    ): Result<Long> {
        val first = audioUrls.firstOrNull()
            ?: return Result.failure(IllegalArgumentException("Danh sách audio trống."))
        return saveAudioToUri(context, first, destinationUri)
    }

    suspend fun saveAudioPlaylistToMediaStore(
        context: Context,
        audioSources: List<String>,
        fileName: String
    ): Result<SavedMediaOutput> {
        return Result.failure(UnsupportedOperationException("Chưa hỗ trợ lưu trực tiếp vào thư viện nhạc."))
    }

    suspend fun createShareableAudioUri(
        context: Context,
        audioSources: List<String>,
        fileName: String
    ): Result<Uri> {
        return Result.failure(UnsupportedOperationException("Chưa hỗ trợ chia sẻ tệp audio."))
    }

    suspend fun readSrtFileFromUri(context: Context, sourceUri: Uri): Result<Pair<String, String>> {
        return Result.failure(UnsupportedOperationException("Không hỗ trợ đọc tệp SRT."))
    }

    suspend fun downloadAudioToFile(audioUrl: String, destinationFile: File): Result<File> {
        return Result.failure(UnsupportedOperationException("Không hỗ trợ tải tệp audio cục bộ."))
    }
}

class BackendTtsRepository(
    private val baseUrlProvider: () -> String = { BuildConfig.BACKEND_BASE_URL },
    private val okHttpClient: OkHttpClient = TtsNetworkFactory.createOkHttpClient(),
    private val apiOverride: TtsBackendApi? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : TtsRepository {

    private val moshi = TtsNetworkFactory.moshi
    private var cachedBaseUrl: String? = null
    private var cachedApi: TtsBackendApi? = null

    private fun resolveApi(): Result<TtsBackendApi> {
        apiOverride?.let { return Result.success(it) }
        val rawUrl = baseUrlProvider().trim()
        if (rawUrl == cachedBaseUrl && cachedApi != null) {
            return Result.success(cachedApi!!)
        }
        return TtsNetworkFactory.createApi(rawUrl, okHttpClient).onSuccess { created ->
            cachedBaseUrl = rawUrl
            cachedApi = created
        }
    }

    override suspend fun fetchVoices(language: String): Result<List<VoiceOption>> = withContext(ioDispatcher) {
        val api = resolveApi().getOrElse { return@withContext Result.failure(it) }
        runNetworkCall {
            val response = api.getVoices(language = language)
            if (!response.isSuccessful) {
                throw TtsHttpException(response.code(), extractErrorMessage(response))
            }
            val body = response.body() ?: throw IOException("Máy chủ trả về danh sách giọng đọc rỗng.")
            body.voices
                .filter { it.id.isNotBlank() }
                .map { dto ->
                    VoiceOption(
                        id = dto.id.trim(),
                        name = dto.name.trim().ifBlank { dto.id.trim() },
                        language = dto.language.trim().ifBlank { language }
                    )
                }
        }
    }

    override suspend fun createTtsJob(
        text: String,
        voiceId: String,
        language: String,
        speed: Float
    ): Result<TtsCreateResponseDto> = withContext(ioDispatcher) {
        val api = resolveApi().getOrElse { return@withContext Result.failure(it) }
        runNetworkCall {
            val response = api.createTtsJob(
                TtsCreateRequestDto(
                    text = text.trim(),
                    voice_id = voiceId.trim(),
                    language = language.trim(),
                    speed = speed.coerceIn(0.5f, 2.0f)
                )
            )
            if (!response.isSuccessful) {
                throw TtsHttpException(response.code(), extractErrorMessage(response))
            }
            val body = response.body() ?: throw IOException("Máy chủ không trả về thông tin job_id.")
            if (body.job_id.isBlank()) {
                throw IOException("Phản hồi thiếu mã tác vụ job_id.")
            }
            body
        }
    }

    override suspend fun getTtsJobStatus(jobId: String): Result<TtsJobStatusResponseDto> = withContext(ioDispatcher) {
        val api = resolveApi().getOrElse { return@withContext Result.failure(it) }
        runNetworkCall {
            val response = api.getTtsJobStatus(jobId = jobId)
            if (!response.isSuccessful) {
                throw TtsHttpException(response.code(), extractErrorMessage(response))
            }
            response.body() ?: throw IOException("Máy chủ không trả về trạng thái tác vụ.")
        }
    }

    override suspend fun saveAudioToUri(
        context: Context,
        audioUrl: String,
        destinationUri: Uri
    ): Result<Long> = saveAudioPlaylistToUri(context, listOf(audioUrl), destinationUri)

    override suspend fun saveAudioPlaylistToUri(
        context: Context,
        audioUrls: List<String>,
        destinationUri: Uri
    ): Result<Long> = withContext(ioDispatcher) {
        val combined = loadAndCombineAudioSources(audioUrls).getOrElse {
            return@withContext Result.failure(it)
        }
        runNetworkCall {
            MediaSaveHelper.writeBytesToSafUri(context, destinationUri, combined)
            combined.size.toLong()
        }
    }

    override suspend fun saveAudioPlaylistToMediaStore(
        context: Context,
        audioSources: List<String>,
        fileName: String
    ): Result<SavedMediaOutput> = withContext(ioDispatcher) {
        val combined = loadAndCombineAudioSources(audioSources).getOrElse {
            return@withContext Result.failure(it)
        }
        MediaSaveHelper.saveAudioToMediaStore(context, fileName, combined)
    }

    override suspend fun createShareableAudioUri(
        context: Context,
        audioSources: List<String>,
        fileName: String
    ): Result<Uri> = withContext(ioDispatcher) {
        val combined = loadAndCombineAudioSources(audioSources).getOrElse {
            return@withContext Result.failure(it)
        }
        val uri = MediaSaveHelper.writeTempShareFile(context, fileName, combined)
            ?: return@withContext Result.failure(IOException("Không thể tạo tệp MP3 tạm để chia sẻ."))
        Result.success(uri)
    }

    private fun loadAndCombineAudioSources(audioSources: List<String>): Result<ByteArray> {
        if (audioSources.isEmpty()) {
            return Result.failure(IllegalArgumentException("Chưa có audio nào để lưu."))
        }
        return runNetworkCall {
            val chunks = ArrayList<ByteArray>(audioSources.size)
            for (src in audioSources) {
                val localFile = if (src.startsWith("/")) File(src) else null
                val bytes = if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                    localFile.readBytes()
                } else {
                    if (!BackendUrlValidator.isValidAudioHttpsUrl(src)) {
                        throw IllegalArgumentException("Liên kết audio không hợp lệ hoặc tệp đệm đã bị xóa.")
                    }
                    val request = Request.Builder().url(src).get().build()
                    okHttpClient.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw TtsHttpException(
                                resp.code,
                                "Không thể tải tệp âm thanh từ máy chủ (HTTP ${resp.code}). Hãy thử tạo lại giọng."
                            )
                        }
                        val fetched = resp.body?.bytes() ?: ByteArray(0)
                        if (fetched.isEmpty()) {
                            throw IOException("Một đoạn âm thanh tải về bị rỗng.")
                        }
                        fetched
                    }
                }
                if (bytes.isEmpty()) {
                    throw IOException("Một đoạn âm thanh bị rỗng.")
                }
                chunks.add(bytes)
            }
            val combined = Mp3Concatenator.combineStreams(chunks)
            if (combined.isEmpty()) {
                throw IOException("Dữ liệu tệp âm thanh sau khi ghép bị rỗng.")
            }
            combined
        }
    }

    override suspend fun readSrtFileFromUri(
        context: Context,
        sourceUri: Uri
    ): Result<Pair<String, String>> = withContext(ioDispatcher) {
        runCatching {
            val name = resolveDisplayName(context, sourceUri)
            val content = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: throw IOException("Không thể mở tệp phụ đề đã chọn.")
            if (content.isBlank()) {
                throw IOException("Tệp phụ đề được chọn đang trống.")
            }
            name to content
        }
    }

    override suspend fun downloadAudioToFile(
        audioUrl: String,
        destinationFile: java.io.File
    ): Result<java.io.File> = withContext(ioDispatcher) {
        if (!BackendUrlValidator.isValidAudioHttpsUrl(audioUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("Liên kết audio không hợp lệ hoặc không sử dụng HTTPS.")
            )
        }
        runNetworkCall {
            destinationFile.parentFile?.mkdirs()
            val request = Request.Builder().url(audioUrl).get().build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw TtsHttpException(resp.code, "Không thể tải tệp âm thanh (HTTP ${resp.code}).")
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (bytes.isEmpty()) {
                    throw IOException("Tệp âm thanh tải về bị rỗng.")
                }
                destinationFile.writeBytes(bytes)
            }
            destinationFile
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
        return uri.lastPathSegment?.substringAfterLast('/') ?: "phu_de_da_dich.srt"
    }

    private inline fun <T> runNetworkCall(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (http: TtsHttpException) {
            Result.failure(http)
        } catch (timeout: SocketTimeoutException) {
            Result.failure(
                IOException("Quá thời gian chờ kết nối tới máy chủ lồng tiếng.", timeout)
            )
        } catch (host: UnknownHostException) {
            Result.failure(
                IOException("Không tìm thấy máy chủ backend. Hãy kiểm tra mạng hoặc BACKEND_BASE_URL.", host)
            )
        } catch (conn: ConnectException) {
            Result.failure(
                IOException("Không thể kết nối tới máy chủ backend.", conn)
            )
        } catch (ssl: SSLException) {
            Result.failure(
                IOException("Lỗi chứng chỉ HTTPS khi kết nối tới máy chủ backend.", ssl)
            )
        } catch (io: IOException) {
            Result.failure(
                IOException("Mất kết nối mạng hoặc phản hồi không hợp lệ: ${io.message ?: "lỗi mạng"}", io)
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(e.message ?: "Đã xảy ra lỗi không xác định khi gọi API TTS.", e)
            )
        }
    }

    private fun extractErrorMessage(response: Response<*>): String {
        val code = response.code()
        val rawErr = runCatching { response.errorBody()?.string() }.getOrNull()
        val parsedDetail = if (!rawErr.isNullOrBlank()) {
            runCatching {
                moshi.adapter(ApiErrorEnvelopeDto::class.java).fromJson(rawErr)
            }.getOrNull()?.let { it.error ?: it.detail }
        } else {
            null
        }
        return parsedDetail?.takeIf { it.isNotBlank() } ?: when (code) {
            400, 422 -> "Dữ liệu gửi lên không hợp lệ (HTTP $code)."
            403 -> "Không có quyền truy cập hoặc liên kết đã hết hạn (HTTP 403)."
            404 -> "Không tìm thấy tài nguyên hoặc tác vụ TTS trên máy chủ (HTTP 404)."
            429 -> "Bạn thao tác quá nhanh, máy chủ đang giới hạn tạm thời (HTTP 429)."
            in 500..599 -> "Máy chủ lồng tiếng đang gặp sự cố hoặc chưa sẵn sàng (HTTP $code)."
            else -> "Yêu cầu máy chủ thất bại (HTTP $code)."
        }
    }
}

class TtsHttpException(
    val httpCode: Int,
    override val message: String
) : IOException(message)
