package com.example.tts

import com.example.model.SubtitleCue
import java.io.ByteArrayOutputStream

object SrtDubbingParser {

    private val timestampLineRegex = Regex(
        """^\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3}).*$"""
    )
    private val htmlTagRegex = Regex("<[^>]+>")

    fun parseSrt(rawContent: String): List<DubbingCueItem> {
        if (rawContent.isBlank()) return emptyList()

        val normalized = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()

        if (normalized.isEmpty()) return emptyList()

        val rawBlocks = normalized.split(Regex("\\n\\s*\\n+"))
        val parsed = mutableListOf<DubbingCueItem>()

        for (block in rawBlocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            val tsIdx = lines.indexOfFirst { timestampLineRegex.matches(it) }
            if (tsIdx < 0 || tsIdx >= lines.lastIndex) continue

            val tsMatch = timestampLineRegex.matchEntire(lines[tsIdx]) ?: continue
            val startMs = parseTimestampMs(tsMatch.groupValues, offset = 1)
            val endMs = parseTimestampMs(tsMatch.groupValues, offset = 5).coerceAtLeast(startMs)

            val explicitIndex = if (tsIdx > 0) {
                lines[tsIdx - 1].trim().toIntOrNull()
            } else {
                null
            }

            val spokenText = lines.drop(tsIdx + 1)
                .joinToString(" ") { line ->
                    line.replace(htmlTagRegex, "").trim()
                }
                .replace(Regex("\\s+"), " ")
                .trim()

            if (spokenText.isNotEmpty()) {
                parsed.add(
                    DubbingCueItem(
                        index = explicitIndex ?: (parsed.size + 1),
                        startMs = startMs,
                        endMs = endMs,
                        text = spokenText
                    )
                )
            }
        }

        return parsed.mapIndexed { idx, cue ->
            if (cue.index <= 0) cue.copy(index = idx + 1) else cue
        }
    }

    fun fromStudioCues(cues: List<SubtitleCue>): List<DubbingCueItem> {
        return cues.mapNotNull { cue ->
            val spoken = cue.translatedText.ifBlank { cue.text }
                .replace("\n", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (spoken.isEmpty()) {
                null
            } else {
                DubbingCueItem(
                    index = cue.index,
                    startMs = cue.startMs,
                    endMs = cue.endMs,
                    text = spoken
                )
            }
        }
    }

    private fun parseTimestampMs(groups: List<String>, offset: Int): Long {
        val h = groups[offset].toLongOrNull() ?: 0L
        val m = groups[offset + 1].toLongOrNull() ?: 0L
        val s = groups[offset + 2].toLongOrNull() ?: 0L
        val msRaw = groups[offset + 3]
        val ms = when (msRaw.length) {
            1 -> (msRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (msRaw.toLongOrNull() ?: 0L) * 10L
            else -> msRaw.take(3).toLongOrNull() ?: 0L
        }
        return ((h * 3600L + m * 60L + s) * 1000L) + ms
    }
}

object Mp3Concatenator {

    fun combineStreams(chunks: List<ByteArray>): ByteArray {
        val valid = chunks.filter { it.isNotEmpty() }
        if (valid.isEmpty()) return ByteArray(0)
        if (valid.size == 1) return valid[0]

        val out = ByteArrayOutputStream()
        valid.forEachIndexed { index, bytes ->
            var start = 0
            var end = bytes.size

            // Keep leading ID3v2 tag only on the very first segment
            if (index > 0) {
                start = detectId3v2Size(bytes)
            }
            // Strip trailing ID3v1 tag from non-final segments
            if (index < valid.lastIndex && end - start > 128 && hasId3v1Trailer(bytes, end)) {
                end -= 128
            }

            if (end > start) {
                out.write(bytes, start, end - start)
            }
        }
        return out.toByteArray()
    }

    private fun detectId3v2Size(bytes: ByteArray): Int {
        if (bytes.size < 10) return 0
        if (bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) {
            return 0
        }
        val b6 = bytes[6].toInt() and 0x7F
        val b7 = bytes[7].toInt() and 0x7F
        val b8 = bytes[8].toInt() and 0x7F
        val b9 = bytes[9].toInt() and 0x7F
        val tagBodySize = (b6 shl 21) or (b7 shl 14) or (b8 shl 7) or b9
        val total = 10 + tagBodySize
        return if (total in 10 until bytes.size) total else 0
    }

    private fun hasId3v1Trailer(bytes: ByteArray, length: Int): Boolean {
        val offset = length - 128
        return offset >= 0 &&
            bytes[offset] == 'T'.code.toByte() &&
            bytes[offset + 1] == 'A'.code.toByte() &&
            bytes[offset + 2] == 'G'.code.toByte()
    }
}
