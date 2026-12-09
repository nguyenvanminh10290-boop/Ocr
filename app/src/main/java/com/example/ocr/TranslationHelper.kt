package com.example.ocr

import android.net.Uri
import com.example.model.ShortGenrePreset
import com.example.model.SubtitleCue

data class TranslationApplyResult(
    val updatedCues: List<SubtitleCue>,
    val matchedCount: Int,
    val totalCount: Int
)

object MasterPromptBuilder {

    private const val MAX_DIRECT_QUERY_URL_LENGTH = 3400

    fun buildPrompt(
        cues: List<SubtitleCue>,
        genre: ShortGenrePreset,
        customNote: String = ""
    ): String {
        val noteBlock = if (customNote.isNotBlank()) {
            "\nGHI CHÚ NGỮ CẢNH RIÊNG CỦA NGƯỜI DÙNG:\n- ${customNote.trim()}\n"
        } else {
            ""
        }

        val linesBlock = cues.joinToString("\n") { cue ->
            "[${cue.index}] ${cue.text.replace("\n", " ").trim()}"
        }

        return buildString {
            appendLine("Bạn là chuyên gia Vietsub cho video ngắn (TikTok, Douyin, Reels, YouTube Shorts).")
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
            appendLine("3. CHỈ trả về danh sách kết quả theo đúng định dạng `[số] Bản dịch tiếng Việt` (mỗi dòng 1 câu), KHÔNG viết thêm lời chào, giải thích hay ghi chú nào khác.")
            appendLine()
            appendLine("PHỤ ĐỀ GỐC CẦN DỊCH:")
            append(linesBlock)
        }
    }

    /**
     * Builds a ChatGPT Web URL (`https://chatgpt.com/?q=...`) that works without login.
     * If the encoded URL fits safely in browser limits, it pre-fills the Master Prompt
     * directly in ChatGPT Web; otherwise falls back to base URL while clipboard holds the prompt.
     */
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

        // 1. Check if user pasted full SRT blocks back from ChatGPT
        if (srtTimestampRegex.containsMatchIn(cleaned)) {
            val srtMap = parseSrtBlocksToIndexMap(cleaned)
            if (srtMap.isNotEmpty()) {
                return applyIndexMap(cues, srtMap)
            }
        }

        // 2. Parse `[1] text`, `[#1] text`, `1. text`, `1: text`, `1) text`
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
                // Continuation of previous numbered line
                indexMap[lastMatchedIndex] = "${indexMap[lastMatchedIndex]} $line".trim()
            }
        }

        if (indexMap.isNotEmpty()) {
            return applyIndexMap(cues, indexMap)
        }

        // 3. Fallback: plain line-by-line mapping when ChatGPT omits numbers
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
