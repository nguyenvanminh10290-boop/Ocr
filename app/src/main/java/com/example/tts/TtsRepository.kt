package com.example.tts

import android.content.Context
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

interface TtsRepository {
    suspend fun fetchVoices(language: String): Result<List<VoiceOption>>
    suspend fun createTtsJob(text: String, voiceId: String, language: String): Result<TtsCreateResponseDto>
    suspend fun getTtsJobStatus(jobId: String): Result<TtsJobStatusResponseDto>
    suspend fun saveAudioToUri(context: Context, audioUrl: String, destinationUri: Uri): Result<Long>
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
        language: String
    ): Result<TtsCreateResponseDto> = withContext(ioDispatcher) {
        val api = resolveApi().getOrElse { return@withContext Result.failure(it) }
        runNetworkCall {
            val response = api.createTtsJob(
                TtsCreateRequestDto(
                    text = text.trim(),
                    voice_id = voiceId.trim(),
                    language = language.trim()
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
    ): Result<Long> = withContext(ioDispatcher) {
        if (!BackendUrlValidator.isValidAudioHttpsUrl(audioUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("Liên kết audio không hợp lệ hoặc không sử dụng HTTPS.")
            )
        }
        runNetworkCall {
            val request = Request.Builder().url(audioUrl).get().build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw TtsHttpException(resp.code, "Không thể tải tệp âm thanh (HTTP ${resp.code}).")
                }
                val body = resp.body ?: throw IOException("Nội dung tệp âm thanh rỗng.")
                var totalBytes = 0L
                context.contentResolver.openOutputStream(destinationUri, "w")?.use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            totalBytes += read
                        }
                        output.flush()
                    }
                } ?: throw IOException("Không thể mở tệp đích để lưu audio.")
                if (totalBytes <= 0L) {
                    throw IOException("Tệp âm thanh tải về có dung lượng 0 byte.")
                }
                totalBytes
            }
        }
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
