package com.example.tts

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface TtsBackendApi {

    @GET("api/v1/voices")
    suspend fun getVoices(
        @Query("language") language: String = "vi-VN"
    ): Response<VoicesResponseDto>

    @POST("api/v1/tts")
    suspend fun createTtsJob(
        @Body request: TtsCreateRequestDto
    ): Response<TtsCreateResponseDto>

    @GET("api/v1/tts/{jobId}")
    suspend fun getTtsJobStatus(
        @Path("jobId") jobId: String
    ): Response<TtsJobStatusResponseDto>
}
