package com.example.ocr

import com.example.model.OcrScanConfig
import com.example.model.SubtitleCue
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class FrameObservation(
    val timestampMs: Long,
    val rawText: String,
    val normalizedText: String
)

object ChineseTextPostProcessor {

    private val spaceBetweenCjkRegex = Regex(
        "(?<=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF\\u3000-\\u303F\\uFF00-\\uFFEF])\\s+(?=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF\\u3000-\\u303F\\uFF00-\\uFFEF])"
    )
    private val stripCompareRegex = Regex("[\\s，。！？、；：“”‘’（）《》【】,.!?;:\"'()\\-—…]")
    private val strayPunctuationOnlyRegex = Regex("^[|\\-_~·•.,:;'\"`^\\\\/!！?？’‘“”]+$")

    // Punctuation artifacts like !, ’, :, ;, ', | stuck between Chinese characters
    private val inlineNoisePunctuationRegex = Regex(
        "(?<=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF])\\s*[!！'’\"`´:;；：|·•~^\\\\/_]+\\s*(?=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF])"
    )
    private val leadingNoisePunctuationRegex = Regex("^[\\s'’\"`´:;；：|·•~^\\\\/_!！,，.。\\-]+")
    private val trailingNoisePunctuationRegex = Regex("[\\s'’\"`´:;；：|·•~^\\\\/_!,.\\-]+$")

    // Stray Latin artifacts misread from damaged Hanzi strokes
    private val gluedLatinBetweenHanziRegex = Regex(
        "(?<=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF])\\s*([A-Za-z]{1,3})\\s*(?=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF])"
    )
    private val leadingStrayLatinRegex = Regex("^[A-Za-z]{1,2}(?=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF])|^[a-z]{1,4}\\s+(?=[\\u4E00-\\u9FFF])")
    private val trailingStrayLatinRegex = Regex("(?<=[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF])[A-Za-z]{1,2}$|\\s+[a-z]{1,4}$")
    private val isolatedLowercaseTokenRegex = Regex("(?<=\\s|^)[a-z]{1,4}(?=\\s|$)")

    private val allowedUpperAcronyms = setOf(
        "AI", "TV", "MV", "VIP", "APP", "CEO", "CFO", "CTO", "OK", "PK",
        "DJ", "IQ", "EQ", "QQ", "PC", "CD", "DVD", "USB", "GPS", "KTV", "NBA", "CBD", "ATM"
    )

    fun isChineseChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x4E00..0x9FFF) ||
            (code in 0x3400..0x4DBF) ||
            (code in 0xF900..0xFAFF)
    }

    fun containsChinese(text: String): Boolean {
        return text.any(::isChineseChar)
    }

    fun countChineseChars(text: String): Int {
        return text.count(::isChineseChar)
    }

    fun normalizeSubtitleText(raw: String, chineseOnlyFilter: Boolean): String {
        if (raw.isBlank()) return ""

        val cleanedLines = raw
            .replace("\u200B", "")
            .replace("\uFEFF", "")
            .lines()
            .mapNotNull { rawLine ->
                var line = rawLine.trim()
                    .replace(Regex("\\s+"), " ")
                    .replace(spaceBetweenCjkRegex, "")

                if (line.isBlank() || strayPunctuationOnlyRegex.matches(line)) {
                    return@mapNotNull null
                }

                val hanziCount = countChineseChars(line)
                val latinCount = line.count { it in 'A'..'Z' || it in 'a'..'z' }

                if (chineseOnlyFilter) {
                    if (hanziCount == 0) return@mapNotNull null
                    // Drop mostly-English watermark/bilingual lines mixed into ROI
                    if (hanziCount <= 1 && latinCount >= 3) return@mapNotNull null
                    if (latinCount > hanziCount * 2 && latinCount >= 6) return@mapNotNull null

                    // Strip stray Latin letters glued to or mixed inside Chinese text
                    line = gluedLatinBetweenHanziRegex.replace(line) { match ->
                        val token = match.groupValues[1]
                        if (token in allowedUpperAcronyms) " $token " else ""
                    }
                    line = leadingStrayLatinRegex.replace(line, "")
                    line = trailingStrayLatinRegex.replace(line, "")
                    line = isolatedLowercaseTokenRegex.replace(line, "")
                    // Remove any remaining isolated 1-letter Latin tokens surrounded by spaces unless uppercase acronym
                    line = Regex("(?<=\\s|^)[A-Za-z](?=\\s|$)").replace(line, "")
                    // Remove remaining multi-letter non-acronym English words if surrounded by Chinese
                    line = Regex("(?<=[\\u4E00-\\u9FFF\\s])[A-Za-z]{2,}(?=[\\u4E00-\\u9FFF\\s]|$)").replace(line) { m ->
                        if (m.value in allowedUpperAcronyms) m.value else ""
                    }
                }

                // Clean misrecognized punctuation inside and on edges of Chinese text (!, ’, :, ;, etc.)
                if (hanziCount > 0) {
                    line = inlineNoisePunctuationRegex.replace(line, "")
                    line = leadingNoisePunctuationRegex.replace(line, "")
                    line = trailingNoisePunctuationRegex.replace(line, "")
                    line = line
                        .replace(Regex("\\s+"), " ")
                        .replace(spaceBetweenCjkRegex, "")
                        .trim()
                }

                if (line.isBlank() || strayPunctuationOnlyRegex.matches(line)) {
                    null
                } else if (chineseOnlyFilter && !containsChinese(line)) {
                    null
                } else {
                    line
                }
            }

        return cleanedLines.joinToString("\n").trim()
    }

    fun similarityRatio(a: String, b: String): Float {
        val cleanA = a.replace(stripCompareRegex, "")
        val cleanB = b.replace(stripCompareRegex, "")
        if (cleanA.isEmpty() && cleanB.isEmpty()) return 1f
        if (cleanA.isEmpty() || cleanB.isEmpty()) return 0f
        if (cleanA == cleanB) return 1f

        val dist = levenshteinDistance(cleanA, cleanB)
        val maxLen = max(cleanA.length, cleanB.length)
        return (1f - dist.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val len1 = s1.length
        val len2 = s2.length
        val prev = IntArray(len2 + 1) { it }
        val curr = IntArray(len2 + 1)

        for (i in 1..len1) {
            curr[0] = i
            for (j in 1..len2) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            for (j in 0..len2) {
                prev[j] = curr[j]
            }
        }
        return prev[len2]
    }

    fun consolidateFrameObservations(
        observations: List<FrameObservation>,
        config: OcrScanConfig
    ): List<SubtitleCue> {
        val nonEmpty = observations.filter { it.normalizedText.isNotBlank() }
        if (nonEmpty.isEmpty()) return emptyList()

        val clusters = mutableListOf<MutableList<FrameObservation>>()
        val maxGapMs = config.sampleIntervalMs * 2L + 120L

        for (obs in nonEmpty) {
            val currentCluster = clusters.lastOrNull()
            if (currentCluster == null) {
                clusters.add(mutableListOf(obs))
                continue
            }

            val lastObs = currentCluster.last()
            val gapMs = obs.timestampMs - lastObs.timestampMs
            val representative = selectRepresentativeText(currentCluster)
            val sim = similarityRatio(representative, obs.normalizedText)

            if (gapMs <= maxGapMs && (sim >= config.similarityThreshold || isPartialContainment(representative, obs.normalizedText))) {
                currentCluster.add(obs)
            } else {
                clusters.add(mutableListOf(obs))
            }
        }

        val rawCues = clusters.mapNotNull { cluster ->
            val bestText = selectRepresentativeText(cluster)
            if (bestText.isBlank()) return@mapNotNull null

            val startMs = cluster.first().timestampMs
            val endMs = cluster.last().timestampMs + config.sampleIntervalMs
            val durationMs = endMs - startMs
            if (durationMs < config.minCueDurationMs) {
                return@mapNotNull null
            }

            SubtitleCue(
                index = 0,
                startMs = startMs,
                endMs = endMs,
                text = bestText
            )
        }

        if (rawCues.isEmpty()) return emptyList()

        // Drop brief 1-frame OCR glitch bridges sandwiched between two matching cues
        val debridged = mutableListOf<SubtitleCue>()
        var idx = 0
        while (idx < rawCues.size) {
            val prev = debridged.lastOrNull()
            val curr = rawCues[idx]
            val next = rawCues.getOrNull(idx + 1)
            val currDuration = curr.endMs - curr.startMs
            val maxBridgeWindowMs = maxOf(config.sampleIntervalMs * 4L, 1000L)

            if (prev != null &&
                next != null &&
                currDuration <= config.sampleIntervalMs * 2L &&
                (next.startMs - prev.endMs) <= maxBridgeWindowMs &&
                areDuplicateOrEchoCues(prev.text, next.text, gapMs = next.startMs - prev.endMs, sampleIntervalMs = config.sampleIntervalMs) &&
                (countChineseChars(curr.text) <= 2 ||
                    isPartialContainment(prev.text, curr.text) ||
                    similarityRatio(prev.text, curr.text) >= 0.55f)
            ) {
                // Absorb noisy bridge into surrounding cue span
                val chosen = chooseRicherText(prev.text, next.text)
                debridged[debridged.lastIndex] = prev.copy(
                    endMs = max(prev.endMs, next.endMs),
                    text = chosen
                )
                idx += 2
                continue
            }
            debridged.add(curr)
            idx++
        }

        val merged = mutableListOf<SubtitleCue>()
        for (cue in debridged) {
            val prev = merged.lastOrNull()
            val gapMs = if (prev != null) cue.startMs - prev.endMs else Long.MAX_VALUE
            if (prev != null && areDuplicateOrEchoCues(prev.text, cue.text, gapMs, config.sampleIntervalMs)) {
                merged[merged.lastIndex] = prev.copy(
                    endMs = max(prev.endMs, cue.endMs),
                    text = chooseRicherText(prev.text, cue.text)
                )
            } else {
                val safeStart = if (prev != null && cue.startMs < prev.endMs) {
                    prev.endMs
                } else {
                    cue.startMs
                }
                if (cue.endMs > safeStart) {
                    merged.add(cue.copy(startMs = safeStart))
                }
            }
        }

        return merged.mapIndexed { i, cue -> cue.copy(index = i + 1) }
    }

    private fun stripForCompare(text: String): String {
        return text.replace(stripCompareRegex, "")
    }

    private fun chooseRicherText(a: String, b: String): String {
        val hanziA = countChineseChars(a)
        val hanziB = countChineseChars(b)
        return when {
            hanziB > hanziA -> b
            hanziA > hanziB -> a
            b.length > a.length -> b
            else -> a
        }
    }

    private fun isPartialContainment(a: String, b: String): Boolean {
        val ca = stripForCompare(a)
        val cb = stripForCompare(b)
        if (ca.isEmpty() || cb.isEmpty()) return false
        if (ca == cb) return true
        val (shorter, longer) = if (ca.length <= cb.length) ca to cb else cb to ca
        return shorter.length >= 2 &&
            longer.contains(shorter) &&
            (shorter.length.toFloat() / longer.length.toFloat()) >= 0.35f
    }

    private fun areDuplicateOrEchoCues(
        a: String,
        b: String,
        gapMs: Long,
        sampleIntervalMs: Long
    ): Boolean {
        val ca = stripForCompare(a)
        val cb = stripForCompare(b)
        if (ca.isEmpty() || cb.isEmpty()) return false

        // Exact normalized Chinese text split by brief OCR dropout / blank frame
        if (ca == cb && gapMs <= maxOf(sampleIntervalMs * 5L, 1250L)) {
            return true
        }

        // High Levenshtein similarity across adjacent / nearby clusters
        val sim = similarityRatio(ca, cb)
        if (sim >= 0.78f && gapMs <= maxOf(sampleIntervalMs * 3L, 850L)) {
            return true
        }

        // One cue is a partial fade-in/cut-off substring of the adjacent cue
        val (shorter, longer) = if (ca.length <= cb.length) ca to cb else cb to ca
        if (shorter.length >= 3 &&
            longer.contains(shorter) &&
            gapMs <= maxOf(sampleIntervalMs * 2L + 220L, 750L)
        ) {
            return true
        }

        // Shared ordered subsequence covers >= 76% of the shorter cue right next to it
        val minLen = min(ca.length, cb.length)
        if (minLen >= 4 && gapMs <= maxOf(sampleIntervalMs + 250L, 520L)) {
            val lcs = longestCommonSubsequenceLength(ca, cb)
            if (lcs.toFloat() / minLen.toFloat() >= 0.76f) {
                return true
            }
        }

        return false
    }

    private fun longestCommonSubsequenceLength(s1: String, s2: String): Int {
        val n = s1.length
        val m = s2.length
        val dp = IntArray(m + 1)
        for (i in 1..n) {
            var prevDiag = 0
            for (j in 1..m) {
                val temp = dp[j]
                dp[j] = if (s1[i - 1] == s2[j - 1]) {
                    prevDiag + 1
                } else {
                    max(dp[j], dp[j - 1])
                }
                prevDiag = temp
            }
        }
        return dp[m]
    }

    private fun selectRepresentativeText(cluster: List<FrameObservation>): String {
        val counts = linkedMapOf<String, Int>()
        for (obs in cluster) {
            counts[obs.normalizedText] = (counts[obs.normalizedText] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenByDescending { countChineseChars(it.key) }
                    .thenByDescending { it.key.length }
            )
            .firstOrNull()?.key.orEmpty()
    }
}

object SrtFormatter {

    fun formatTimecode(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val hours = safeMs / 3_600_000L
        val minutes = (safeMs % 3_600_000L) / 60_000L
        val seconds = (safeMs % 60_000L) / 1_000L
        val millis = safeMs % 1_000L
        return String.format(
            Locale.US,
            "%02d:%02d:%02d,%03d",
            hours,
            minutes,
            seconds,
            millis
        )
    }

    fun formatCompactTime(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        val tenths = (safeMs % 1_000L) / 100L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        }
    }

    fun toSrt(
        cues: List<SubtitleCue>,
        mode: com.example.model.SrtExportMode = com.example.model.SrtExportMode.CHINESE_ONLY
    ): String {
        if (cues.isEmpty()) return ""
        return cues
            .sortedBy { it.startMs }
            .mapIndexed { idx, cue ->
                val num = idx + 1
                val start = formatTimecode(cue.startMs)
                val end = formatTimecode(cue.endMs.coerceAtLeast(cue.startMs + 100L))
                val zh = cue.text.trim()
                val vi = cue.translatedText.trim()
                val body = when (mode) {
                    com.example.model.SrtExportMode.CHINESE_ONLY -> zh
                    com.example.model.SrtExportMode.VIETNAMESE_ONLY -> vi.ifBlank { zh }
                    com.example.model.SrtExportMode.BILINGUAL -> {
                        if (vi.isNotBlank()) "$vi\n$zh" else zh
                    }
                }
                "$num\n$start --> $end\n$body"
            }
            .joinToString("\n\n") + "\n"
    }
}
