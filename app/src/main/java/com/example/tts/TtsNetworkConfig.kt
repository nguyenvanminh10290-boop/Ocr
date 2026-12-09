package com.example.tts

import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object BackendUrlValidator {

    private const val PLACEHOLDER_HOST = "BACKEND_BASE_URL"
    private const val EXAMPLE_PLACEHOLDER_HOST = "your-fastapi-backend.example.com"

    fun validateHttpsBaseUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim().trim('"', '\'').trim()
        if (trimmed.isEmpty()) {
            return Result.failure(
                IllegalStateException("Chưa cấu hình BACKEND_BASE_URL trong gradle.properties.")
            )
        }
        if (trimmed.contains(PLACEHOLDER_HOST, ignoreCase = true) ||
            trimmed.contains(EXAMPLE_PLACEHOLDER_HOST, ignoreCase = true)
        ) {
            return Result.failure(
                IllegalStateException(
                    "Chưa thiết lập địa chỉ backend thật (đang dùng placeholder BACKEND_BASE_URL). Hãy cấu hình BACKEND_BASE_URL=https://... trong gradle.properties."
                )
            )
        }

        val parsed = trimmed.toHttpUrlOrNull()
            ?: return Result.failure(
                IllegalArgumentException("BACKEND_BASE_URL không hợp lệ: $trimmed")
            )

        if (!parsed.isHttps) {
            return Result.failure(
                IllegalArgumentException("Kết nối tới backend bắt buộc sử dụng HTTPS (https://...).")
            )
        }

        val normalized = trimmed.trimEnd('/') + "/"
        return Result.success(normalized)
    }

    fun isValidAudioHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
        return parsed.isHttps
    }
}

object TtsNetworkFactory {

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    fun createOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun createApi(
        baseUrl: String = BuildConfig.BACKEND_BASE_URL,
        okHttpClient: OkHttpClient = createOkHttpClient()
    ): Result<TtsBackendApi> {
        return BackendUrlValidator.validateHttpsBaseUrl(baseUrl).map { validBaseUrl ->
            Retrofit.Builder()
                .baseUrl(validBaseUrl)
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(TtsBackendApi::class.java)
        }
    }
}
