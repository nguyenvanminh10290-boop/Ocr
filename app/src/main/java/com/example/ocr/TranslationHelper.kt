package com.example.ocr

import android.net.Uri
import com.example.model.ShortGenrePreset
import com.example.model.SubtitleCue
import java.util.Locale
import kotlin.math.roundToInt

data class TranslationApplyResult(
    val updatedCues: List<SubtitleCue>,
    val matchedCount: Int,
    val totalCount: Int
)

object MasterPromptBuilder {

    private const val MAX_DIRECT_QUERY_URL_LENGTH = 3400
    private const val VIETNAMESE_TTS_SYLLABLES_PER_SEC = 3.6

    fun recommendedSyllableBudget(durationMs: Long): Int {
        val sec = (durationMs.coerceAtLeast(400L) / 1000.0)
        return (sec * VIETNAMESE_TTS_SYLLABLES_PER_SEC).roundToInt().coerceIn(3, 28)
    }

    fun buildPrompt(
        cues: List<SubtitleCue>,
        genre: ShortGenrePreset,
        customNote: String = "",
        optimizeForTts: Boolean = true
    ): String {
        val noteBlock = if (customNote.isNotBlank()) {
            "\nGHI CHÚ NGỮ CẢNH RIÊNG CỦA NGƯỜI DÙNG:\n- ${customNote.trim()}\n"
        } else {
            ""
        }

        val linesBlock = cues.joinToString("\n") { cue ->
            "[${cue.index}] ${cue.text.replace("\n", " ").trim()}"
        }

        val timingBudgetBlock = if (optimizeForTts && cues.isNotEmpty()) {
            cues.joinToString(" | ") { cue ->
                val durMs = (cue.endMs - cue.startMs).coerceAtLeast(400L)
                val secStr = String.format(Locale.US, "%.1f", durMs / 1000.0)
                val maxSyllables = recommendedSyllableBudget(durMs)
                "[${cue.index}] ${secStr}s (≤${maxSyllables} chữ)"
            }
        } else {
            ""
        }

        return buildString {
            appendLine("Bạn là chuyên gia Vietsub & biên tập lời thoại lồng tiếng AI cho video ngắn (TikTok, Douyin, Reels, YouTube Shorts).")
            appendLine("Hãy dịch toàn bộ ${cues.size} dòng phụ đề tiếng Trung dưới đây sang tiếng Việt tự nhiên, chuẩn ngữ cảnh liền mạch của cả video.")
            appendLine()
            appendLine("PHONG CÁCH THỂ LOẠI (${genre.title}):")
            appendLine(genre.styleRules)
            if (noteBlock.isNotBlank()) {
                append(noteBlock)
            }
            appendLine()
            appendLine("QUY TẮC BẮT BUỘC:")
            appendLine("1. Dịch ĐẦY ĐỦ và ĐÚNG THỨ TỰ từ [1] đến [${cues.size}]. Tuyệt đối KHÔNG gộp dòng, KHÔNG tách dòng, KHÔNG bỏ sót bất kỳ số nào.")
            appendLine("2. Tự động suy luận và sửa ngầm các lỗi chính tả nhỏ do OCR tiếng Trung dựa vào ngữ cảnh câu trước và câu sau.")
            appendLine("3. Mỗi dòng kết quả BẮT BUỘC xuống dòng riêng theo định dạng `[số] Bản dịch tiếng Việt`, KHÔNG gộp nhiều số vào cùng một đoạn và KHÔNG viết lời chào/giải thích.")
            if (optimizeForTts) {
                appendLine("4. TỐI ƯU LỒNG TIẾNG AI (TTS): Tiếng Việt phát âm dài hơn tiếng Trung, hãy dịch THOÁT Ý, SÚC TÍCH, văn nói gãy gọn (cắt bỏ hư từ rườm rà như 'thì, là, mà, những, cái việc, thực sự là...') sao cho độ dài mỗi câu KHÔNG VƯỢT QUÁ số chữ/giây trong bảng giới hạn bên dưới để giọng AI không bị giãn hay đè lên câu sau.")
                appendLine("5. KHÔNG chèn chú thích trong ngoặc (...), emoji hoặc số giây vào câu dịch để AI đọc trôi chảy.")
            }
            if (timingBudgetBlock.isNotBlank()) {
                appendLine()
                appendLine("GIỚI HẠN THỜI LƯỢNG ĐỌC AI TỪNG CÂU (CHỈ ĐỂ CÂN ĐỘ DÀI, TUYỆT ĐỐI KHÔNG IN LẠI):")
                appendLine(timingBudgetBlock)
            }
            appendLine()
            appendLine("PHỤ ĐỀ GỐC CẦN DỊCH:")
            append(linesBlock)
        }
    }

    fun buildChatGptWebUrl(fullPrompt: String): Pair<String, Boolean> {
        val encoded = Uri.encode(fullPrompt)
        val candidate = "https://chatgpt.com/?q=$encoded"
        return if (candidate.length <= MAX_DIRECT_QUERY_URL_LENGTH) {
            candidate to true
        } else {
            "https://chatgpt.com/" to false
        }
    }
}

object TranslationParser {

    private val codeFenceRegex = Regex("^```[a-zA-Z]*\\s*|\\s*```$", RegexOption.MULTILINE)
    private val inlineBracketRegex = Regex("\\[#?(\\d+)]")
    private val indexedLineRegex = Regex("^\\s*(?:\\[?#?(\\d+)]?|(\\d+)[.):：\\-])\\s+(.+?)\\s*$")
    private val srtTimestampRegex = Regex("^\\d{2}:\\d{2}:\\d{2},\\d{3}\\s*-->\\s*\\d{2}:\\d{2}:\\d{2},\\d{3}.*$")

    fun parseAndApply(
        rawResponse: String,
        cues: List<SubtitleCue>
    ): TranslationApplyResult {
        if (cues.isEmpty() || rawResponse.isBlank()) {
            return TranslationApplyResult(cues, 0, cues.size)
        }

        val cleaned = rawResponse
            .replace("\r\n", "\n")
            .replace(codeFenceRegex, "")
            .trim()

        // 1. Full SRT blocks if present
        if (srtTimestampRegex.containsMatchIn(cleaned)) {
            val srtMap = parseSrtBlocksToIndexMap(cleaned)
            if (srtMap.isNotEmpty()) {
                return applyIndexMap(cues, srtMap)
            }
        }

        // 2. Inline or line-based `[N]` markers (handles ChatGPT flowing `[116] ... [117] ... [118] ...` in one paragraph)
        val bracketMatches = inlineBracketRegex.findAll(cleaned).toList()
        if (bracketMatches.isNotEmpty()) {
            val validIndices = cues.map { it.index }.toHashSet()
            val relevantMatches = bracketMatches.filter {
                val n = it.groupValues[1].toIntOrNull()
                n != null && n in validIndices
            }
            if (relevantMatches.isNotEmpty()) {
                val inlineMap = linkedMapOf<Int, String>()
                for (i in relevantMatches.indices) {
                    val match = relevantMatches[i]
                    val num = match.groupValues[1].toIntOrNull() ?: continue
                    val start = match.range.last + 1
                    val end = if (i < relevantMatches.lastIndex) {
                        relevantMatches[i + 1].range.first
                    } else {
                        cleaned.length
                    }
                    if (end > start) {
                        val body = cleaned.substring(start, end)
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        if (body.isNotBlank()) {
                            inlineMap[num] = body
                        }
                    }
                }
                if (inlineMap.isNotEmpty()) {
                    return applyIndexMap(cues, inlineMap)
                }
            }
        }

        // 3. Numbered lines like `1. text`, `1: text`, `1) text`
        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotBlank() }
        val indexMap = linkedMapOf<Int, String>()
        var lastMatchedIndex: Int? = null

        for (line in lines) {
            val match = indexedLineRegex.matchEntire(line)
            if (match != null) {
                val num = (match.groupValues[1].ifBlank { match.groupValues[2] }).toIntOrNull()
                val body = match.groupValues[3].trim()
                if (num != null && body.isNotBlank()) {
                    indexMap[num] = body
                    lastMatchedIndex = num
                }
            } else if (lastMatchedIndex != null && indexMap.containsKey(lastMatchedIndex)) {
                indexMap[lastMatchedIndex] = "${indexMap[lastMatchedIndex]} $line".trim()
            }
        }

        if (indexMap.isNotEmpty()) {
            return applyIndexMap(cues, indexMap)
        }

        // 4. Plain line-by-line fallback
        val fallbackMap = linkedMapOf<Int, String>()
        lines.take(cues.size).forEachIndexed { idx, line ->
            fallbackMap[cues[idx].index] = line
        }
        return applyIndexMap(cues, fallbackMap)
    }

    private fun parseSrtBlocksToIndexMap(srtText: String): Map<Int, String> {
        val map = linkedMapOf<Int, String>()
        val blocks = srtText.split(Regex("\\n\\s*\\n"))
        for ((blockPos, block) in blocks.withIndex()) {
            val blockLines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (blockLines.size < 2) continue
            val tsIdx = blockLines.indexOfFirst { srtTimestampRegex.matches(it) }
            if (tsIdx < 0 || tsIdx >= blockLines.lastIndex) continue
            val cueIndex = if (tsIdx > 0) {
                blockLines[tsIdx - 1].toIntOrNull() ?: (blockPos + 1)
            } else {
                blockPos + 1
            }
            val body = blockLines.drop(tsIdx + 1).joinToString("\n").trim()
            if (body.isNotBlank()) {
                map[cueIndex] = body
            }
        }
        return map
    }

    private fun applyIndexMap(
        cues: List<SubtitleCue>,
        map: Map<Int, String>
    ): TranslationApplyResult {
        var matched = 0
        val updated = cues.map { cue ->
            val translated = map[cue.index]?.trim()
            if (!translated.isNullOrBlank()) {
                matched++
                cue.copy(translatedText = translated)
            } else {
                cue
            }
        }
        return TranslationApplyResult(
            updatedCues = updated,
            matchedCount = matched,
            totalCount = cues.size
        )
    }
}
