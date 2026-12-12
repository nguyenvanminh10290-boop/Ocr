package com.example.editor

import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.example.tts.CueDubbingState

enum class SubtitleAlign(val label: String) {
    LEFT("Trái"),
    CENTER("Giữa"),
    RIGHT("Phải")
}

data class SubtitlePosition(
    val xFraction: Float = 0.50f,
    val yFraction: Float = 0.80f,
    val scaleFactor: Float = 1.0f,
    val align: SubtitleAlign = SubtitleAlign.CENTER
) {
    fun normalized(): SubtitlePosition = copy(
        xFraction = xFraction.coerceIn(0.08f, 0.92f),
        yFraction = yFraction.coerceIn(0.08f, 0.92f),
        scaleFactor = scaleFactor.coerceIn(0.60f, 1.80f)
    )

    companion object {
        val BottomStandard = SubtitlePosition(xFraction = 0.50f, yFraction = 0.80f, scaleFactor = 1.0f)
        val BottomLow = SubtitlePosition(xFraction = 0.50f, yFraction = 0.89f, scaleFactor = 0.95f)
        val CenterDrama = SubtitlePosition(xFraction = 0.50f, yFraction = 0.50f, scaleFactor = 1.15f)
        val TopCaption = SubtitlePosition(xFraction = 0.50f, yFraction = 0.16f, scaleFactor = 1.0f)
    }
}

data class BlurOverlayConfig(
    val enabled: Boolean = false,
    val region: SubtitleRoi = SubtitleRoi.BottomStandard,
    val intensity: Float = 0.72f
) {
    fun normalized(): BlurOverlayConfig = copy(
        region = region.normalized(),
        intensity = intensity.coerceIn(0.15f, 1.0f)
    )
}

data class CustomTextItem(
    val id: String,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val position: SubtitlePosition = SubtitlePosition.TopCaption,
    val templateId: String = CapCutTemplates.PRESETS.first().id,
    val customColorArgb: Int? = null
)

data class SubtitleStyleTemplate(
    val id: String,
    val name: String,
    val category: String,
    val textColorArgb: Int,
    val strokeColorArgb: Int,
    val strokeWidthDp: Float,
    val backgroundColorArgb: Int,
    val backgroundCornerRadiusDp: Float,
    val shadowColorArgb: Int,
    val shadowRadiusDp: Float,
    val isUppercase: Boolean = false,
    val isBold: Boolean = true,
    val isItalic: Boolean = false
)

object CapCutTemplates {
    val PRESETS: List<SubtitleStyleTemplate> = listOf(
        SubtitleStyleTemplate(
            id = "classic_white",
            name = "Trắng Viền Đen",
            category = "Thịnh hành",
            textColorArgb = 0xFFFFFFFF.toInt(),
            strokeColorArgb = 0xFF000000.toInt(),
            strokeWidthDp = 3.5f,
            backgroundColorArgb = 0x00000000,
            backgroundCornerRadiusDp = 0f,
            shadowColorArgb = 0xCC000000.toInt(),
            shadowRadiusDp = 4f
        ),
        SubtitleStyleTemplate(
            id = "cinema_gold",
            name = "Vàng Điện Ảnh",
            category = "Phim ảnh",
            textColorArgb = 0xFFFFD166.toInt(),
            strokeColorArgb = 0xFF1A1408.toInt(),
            strokeWidthDp = 2.8f,
            backgroundColorArgb = 0x00000000,
            backgroundCornerRadiusDp = 0f,
            shadowColorArgb = 0xE6000000.toInt(),
            shadowRadiusDp = 6f,
            isItalic = true
        ),
        SubtitleStyleTemplate(
            id = "jade_pill",
            name = "Hộp Đen Hiện Đại",
            category = "Thịnh hành",
            textColorArgb = 0xFFF4F5F8.toInt(),
            strokeColorArgb = 0x00000000,
            strokeWidthDp = 0f,
            backgroundColorArgb = 0xCC0D0F14.toInt(),
            backgroundCornerRadiusDp = 10f,
            shadowColorArgb = 0x80000000.toInt(),
            shadowRadiusDp = 3f
        ),
        SubtitleStyleTemplate(
            id = "amber_highlight",
            name = "Nổi Bật Cam",
            category = "Hài / Short",
            textColorArgb = 0xFFFFFFFF.toInt(),
            strokeColorArgb = 0xFF3D1F14.toInt(),
            strokeWidthDp = 1.5f,
            backgroundColorArgb = 0xEBFF6B35.toInt(),
            backgroundCornerRadiusDp = 12f,
            shadowColorArgb = 0x99000000.toInt(),
            shadowRadiusDp = 4f
        ),
        SubtitleStyleTemplate(
            id = "neon_cyber",
            name = "Neon Cyberpunk",
            category = "Hài / Short",
            textColorArgb = 0xFF72F2EB.toInt(),
            strokeColorArgb = 0xFF2B0938.toInt(),
            strokeWidthDp = 3.0f,
            backgroundColorArgb = 0x99120A24.toInt(),
            backgroundCornerRadiusDp = 10f,
            shadowColorArgb = 0xE6FF2E93.toInt(),
            shadowRadiusDp = 10f
        ),
        SubtitleStyleTemplate(
            id = "breaking_news",
            name = "Tin Nóng / Review",
            category = "Review",
            textColorArgb = 0xFFFFEB3B.toInt(),
            strokeColorArgb = 0xFF3B080C.toInt(),
            strokeWidthDp = 1.5f,
            backgroundColorArgb = 0xE0B71C1C.toInt(),
            backgroundCornerRadiusDp = 6f,
            shadowColorArgb = 0x99000000.toInt(),
            shadowRadiusDp = 3f,
            isUppercase = true
        ),
        SubtitleStyleTemplate(
            id = "minimal_shadow",
            name = "Tối Giản Thanh Mảnh",
            category = "Tối giản",
            textColorArgb = 0xFFF7F8FA.toInt(),
            strokeColorArgb = 0x88000000.toInt(),
            strokeWidthDp = 1.2f,
            backgroundColorArgb = 0x55000000,
            backgroundCornerRadiusDp = 8f,
            shadowColorArgb = 0xBB000000.toInt(),
            shadowRadiusDp = 5f,
            isBold = false
        ),
        SubtitleStyleTemplate(
            id = "comic_pop",
            name = "Comic Bắt Trend",
            category = "Hài / Short",
            textColorArgb = 0xFFFFEA00.toInt(),
            strokeColorArgb = 0xFF0B0B0F.toInt(),
            strokeWidthDp = 4.5f,
            backgroundColorArgb = 0x00000000,
            backgroundCornerRadiusDp = 0f,
            shadowColorArgb = 0xFFFF5252.toInt(),
            shadowRadiusDp = 5f,
            isUppercase = true
        )
    )

    val DEFAULT: SubtitleStyleTemplate = PRESETS.first()

    fun findById(id: String?): SubtitleStyleTemplate {
        return PRESETS.firstOrNull { it.id == id } ?: DEFAULT
    }
}

data class EditorFontItem(
    val id: String,
    val displayName: String,
    val category: String,
    val resId: Int? = null,
    val customFilePath: String? = null,
    val isCustom: Boolean = false
)

data class EditorCueItem(
    val id: String,
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val sourceText: String,
    val subtitleText: String,
    val voiceId: String? = null,
    val voiceName: String? = null,
    val speechSpeed: Float = 1.0f,
    val dubbingState: CueDubbingState = CueDubbingState.Idle,
    val audioUrl: String? = null,
    val localAudioPath: String? = null,
    val audioDurationMs: Long = 0L
) {
    val effectiveVoiceLabel: String
        get() = voiceName?.takeIf { it.isNotBlank() } ?: voiceId ?: "Theo giọng chung"

    companion object {
        fun fromSubtitleCue(
            cue: SubtitleCue,
            defaultVoiceId: String?,
            defaultVoiceName: String?,
            defaultSpeed: Float
        ): EditorCueItem {
            return EditorCueItem(
                id = cue.id,
                index = cue.index,
                startMs = cue.startMs,
                endMs = cue.endMs,
                sourceText = cue.text,
                subtitleText = cue.translatedText.ifBlank { cue.text },
                voiceId = defaultVoiceId,
                voiceName = defaultVoiceName,
                speechSpeed = defaultSpeed.coerceIn(0.75f, 1.6f)
            )
        }
    }
}

enum class EditorToolTab(val label: String) {
    SUBTITLE_POSITION("Phụ đề & Thời gian"),
    BLUR_AND_TEXT("Mờ gốc & Chữ+"),
    VIDEO_TRANSFORM("Video & Lật gương"),
    FONT_LIBRARY("Font & .TTF"),
    STYLE_TEMPLATES("Mẫu chữ"),
    VOICE_SPEED("Giọng & Lồng lại"),
    AUDIO_EXPORT("Âm thanh & Xuất")
}

enum class VoiceApplyScope(val label: String) {
    SELECTED_CUE("Câu đang chọn"),
    ALL_CUES("Tất cả các câu")
}

sealed interface VideoExportState {
    data object Idle : VideoExportState
    data class Preparing(val message: String) : VideoExportState
    data class Exporting(val progressPercent: Int) : VideoExportState
    data class Completed(
        val fileName: String,
        val fileSizeBytes: Long,
        val savedLocation: String? = null,
        val shareUriString: String? = null
    ) : VideoExportState
    data class Error(val message: String) : VideoExportState
}
