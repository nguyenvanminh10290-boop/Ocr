package com.example.model

import java.util.UUID

enum class SrtExportMode(val label: String, val fileSuffix: String) {
    VIETNAMESE_ONLY("Tiếng Việt", "_vi"),
    BILINGUAL("Song ngữ", "_zh_vi"),
    CHINESE_ONLY("Tiếng Trung", "_zh")
}

enum class ShortGenrePreset(
    val title: String,
    val description: String,
    val styleRules: String
) {
    UNIVERSAL(
        title = "Đa năng Short",
        description = "Tự động nhận diện ngữ cảnh mọi thể loại video ngắn",
        styleRules = """
            - Tự động nhận diện thể loại video ngắn (hài, drama, review, mẹo vặt hay tâm sự) từ mạch thoại để chọn giọng văn phù hợp nhất.
            - Câu dịch cực gọn (ưu tiên 4–12 từ/dòng) để người xem kịp đọc trên màn hình dọc 9:16.
            - Dịch tự nhiên như lời nói đời thường của người Việt, tuyệt đối không dịch word-by-word cứng nhắc.
        """.trimIndent()
    ),
    DRAMA(
        title = "Phim ngắn / Drama",
        description = "Cảm xúc, kịch tính, xưng hô nhất quán theo nhân vật",
        styleRules = """
            - Văn phong phim ngắn kịch tính / ngôn tình lôi cuốn, giữ đúng cao trào và cú twist.
            - Xưng hô nhất quán xuyên suốt cả đoạn (anh - em, tôi - cô, tao - mày, sư phụ - đồ đệ...) dựa trên ngữ cảnh quan hệ nhân vật.
            - Lời thoại giàu cảm xúc như sub phim chuyên nghiệp.
        """.trimIndent()
    ),
    COMEDY(
        title = "Hài / Bắt trend",
        description = "Dí dỏm, bắt nhịp TikTok/Reels, nhấn mạnh punchline",
        styleRules = """
            - Ngôn ngữ trẻ trung, lầy lội, dí dỏm, hợp gu người xem TikTok/Shorts/Reels Việt Nam.
            - Nhấn mạnh yếu tố gây cười ở câu chốt (punchline), dùng từ ngữ tự nhiên bắt trend nhưng dễ hiểu.
            - Ngắn gọn tối đa, tránh dài dòng làm trôi nhịp hài.
        """.trimIndent()
    ),
    REVIEW_KNOWLEDGE(
        title = "Review / Kiến thức",
        description = "Rõ ràng, súc tích, giữ đúng thuật ngữ và thông số",
        styleRules = """
            - Giọng văn mạch lạc, sắc nét, thuyết phục theo phong cách reviewer / chia sẻ kiến thức.
            - Giữ chính xác tên sản phẩm, con số, công dụng hoặc thuật ngữ chuyên môn dễ hiểu.
            - Ngắt câu dứt khoát, phù hợp đọc thuyết minh hoặc chạy chữ nhanh.
        """.trimIndent()
    ),
    MOTIVATIONAL(
        title = "Tâm sự / Triết lý",
        description = "Sâu sắc, truyền cảm hứng, câu chữ mượt mà",
        styleRules = """
            - Giọng văn sâu lắng, tinh tế, chạm cảm xúc người nghe.
            - Giữ nhịp điệu câu văn cân đối, giàu tính chiêm nghiệm và tự nhiên.
            - Tránh dùng từ sáo rỗng, ưu tiên từ Việt gợi hình và có chiều sâu.
        """.trimIndent()
    )
}

data class SubtitleCue(
    val id: String = UUID.randomUUID().toString(),
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translatedText: String = ""
)

data class OcrScanConfig(
    val sampleIntervalMs: Long = 250L,
    val enhanceContrast: Boolean = true,
    val chineseOnlyFilter: Boolean = true,
    val exactFrameSeeking: Boolean = true,
    val minCueDurationMs: Long = 150L,
    val similarityThreshold: Float = 0.62f
)

data class ScanProgress(
    val isScanning: Boolean = false,
    val processedFrames: Int = 0,
    val totalFrames: Int = 0,
    val currentTimestampMs: Long = 0L,
    val detectedCueCount: Int = 0,
    val errorMessage: String? = null
) {
    val fraction: Float
        get() = if (totalFrames > 0) (processedFrames.toFloat() / totalFrames).coerceIn(0f, 1f) else 0f
}

data class FrameTestResult(
    val timestampMs: Long,
    val recognizedText: String,
    val rawText: String,
    val croppedBitmap: android.graphics.Bitmap?,
    val boxCount: Int,
    val hasChinese: Boolean
)
