package com.example

import com.example.model.OcrScanConfig
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.example.ocr.BitmapSubtitleProcessor
import com.example.ocr.ChineseTextPostProcessor
import com.example.ocr.FrameObservation
import com.example.ocr.SrtFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseSubtitleProcessorTest {

    @Test
    fun normalizeRemovesSpacesBetweenChineseCharacters() {
        val raw = "  今 天 天 气   真 好 ！ \n  channel_watermark_123 "
        val cleaned = ChineseTextPostProcessor.normalizeSubtitleText(raw, chineseOnlyFilter = true)
        assertEquals("今天天气真好！", cleaned)
    }

    @Test
    fun normalizeStripsStrayPunctuationAndEnglishMixedInsideChinese() {
        val raw = ":我’们!今l天a去;吃:饭'! \n hello world"
        val cleaned = ChineseTextPostProcessor.normalizeSubtitleText(raw, chineseOnlyFilter = true)
        assertEquals("我们今天去吃饭", cleaned)
    }

    @Test
    fun normalizePreservesKnownUppercaseAcronymsWithChinese() {
        val raw = "我 喜 欢 AI 和 VIP"
        val cleaned = ChineseTextPostProcessor.normalizeSubtitleText(raw, chineseOnlyFilter = true)
        assertEquals("我喜欢 AI 和 VIP", cleaned)
    }

    @Test
    fun containsChineseDetectsHanziAccurately() {
        assertTrue(ChineseTextPostProcessor.containsChinese("你好世界"))
        assertFalse(ChineseTextPostProcessor.containsChinese("12:34:56 HD"))
    }

    @Test
    fun consolidateUsesMajorityVoteToFixSingleFrameGlitch() {
        val config = OcrScanConfig(sampleIntervalMs = 250L, minCueDurationMs = 150L)
        val observations = listOf(
            FrameObservation(1000L, "今天天气很好", "今天天气很好"),
            FrameObservation(1250L, "今天天气很好", "今天天气很好"),
            FrameObservation(1500L, "今天天气很妤", "今天天气很妤"), // 1-char OCR glitch
            FrameObservation(1750L, "今天天气很好", "今天天气很好"),
            FrameObservation(2500L, "我们走吧", "我们走吧"),
            FrameObservation(2750L, "我们走吧", "我们走吧")
        )

        val cues = ChineseTextPostProcessor.consolidateFrameObservations(observations, config)
        assertEquals(2, cues.size)
        assertEquals(1, cues[0].index)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(2000L, cues[0].endMs)
        assertEquals("今天天气很好", cues[0].text)

        assertEquals(2, cues[1].index)
        assertEquals(2500L, cues[1].startMs)
        assertEquals(3000L, cues[1].endMs)
        assertEquals("我们走吧", cues[1].text)
    }

    @Test
    fun srtFormatterFormatsValidSubRipOutput() {
        val cues = listOf(
            SubtitleCue(id = "1", index = 1, startMs = 2350L, endMs = 4800L, text = "你好，世界！"),
            SubtitleCue(id = "2", index = 2, startMs = 3661005L, endMs = 3665500L, text = "下一句")
        )
        val srt = SrtFormatter.toSrt(cues)
        val expected = """
            1
            00:00:02,350 --> 00:00:04,800
            你好，世界！

            2
            01:01:01,005 --> 01:01:05,500
            下一句
            
        """.trimIndent()
        assertEquals(expected, srt)
    }

    @Test
    fun subtitleRoiRotationMappingMapsDisplayBottomToCodedEdge() {
        val bottom = SubtitleRoi(left = 0.1f, top = 0.8f, right = 0.9f, bottom = 0.95f)
        val coded90 = BitmapSubtitleProcessor.mapDisplayRoiToCoded(bottom, 90)
        assertEquals(0.8f, coded90.left, 0.001f)
        assertEquals(0.95f, coded90.right, 0.001f)
        assertEquals(0.1f, coded90.top, 0.001f)
        assertEquals(0.9f, coded90.bottom, 0.001f)
    }
}
