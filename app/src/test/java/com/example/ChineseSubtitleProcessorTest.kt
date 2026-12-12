package com.example

import com.example.model.OcrScanConfig
import com.example.model.ShortGenrePreset
import com.example.model.SrtExportMode
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import com.example.ocr.BitmapSubtitleProcessor
import com.example.ocr.ChineseTextPostProcessor
import com.example.ocr.FrameObservation
import com.example.ocr.MasterPromptBuilder
import com.example.ocr.SrtFormatter
import com.example.ocr.TranslationParser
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
            FrameObservation(1500L, "今天天气很妤", "今天天气很妤"),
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
    fun srtFormatterSupportsChineseVietnameseAndBilingualModes() {
        val cues = listOf(
            SubtitleCue(
                id = "1",
                index = 1,
                startMs = 2350L,
                endMs = 4800L,
                text = "你好，世界！",
                translatedText = "Xin chào thế giới!"
            )
        )
        val viSrt = SrtFormatter.toSrt(cues, SrtExportMode.VIETNAMESE_ONLY)
        assertTrue(viSrt.contains("Xin chào thế giới!"))
        assertFalse(viSrt.contains("你好"))

        val biSrt = SrtFormatter.toSrt(cues, SrtExportMode.BILINGUAL)
        assertTrue(biSrt.contains("Xin chào thế giới!\n你好，世界！"))
    }

    @Test
    fun masterPromptAndParserSupportChatGptNumberedAndSrtResponses() {
        val cues = listOf(
            SubtitleCue(id = "1", index = 1, startMs = 0L, endMs = 1000L, text = "今天天气很好"),
            SubtitleCue(id = "2", index = 2, startMs = 1000L, endMs = 2000L, text = "我们走吧")
        )
        val prompt = MasterPromptBuilder.buildPrompt(cues, ShortGenrePreset.COMEDY, "Xưng tao - mày")
        assertTrue(prompt.contains("[1] 今天天气很好"))
        assertTrue(prompt.contains("Xưng tao - mày"))

        val chatGptReply = """
            ```text
            [1] Hôm nay trời đẹp quá trời
            [2] Tụi mình lượn thôi nào
            ```
        """.trimIndent()
        val applied = TranslationParser.parseAndApply(chatGptReply, cues)
        assertEquals(2, applied.matchedCount)
        assertEquals("Hôm nay trời đẹp quá trời", applied.updatedCues[0].translatedText)
        assertEquals("Tụi mình lượn thôi nào", applied.updatedCues[1].translatedText)
    }

    @Test
    fun parserExtractsInlineParagraphMarkersFromChatGptMobile() {
        val cues = (116..119).map { idx ->
            SubtitleCue(id = "$idx", index = idx, startMs = idx * 1000L, endMs = (idx + 1) * 1000L, text = "中文$idx")
        }
        val inlineReply = "[116] ngay giữa có [117] ngọc bạch ngọc Hòa Điền. [118] Ngoài ra, phía sau còn có [119] núm xoay pha lê."
        val applied = TranslationParser.parseAndApply(inlineReply, cues)
        assertEquals(4, applied.matchedCount)
        assertEquals("ngay giữa có", applied.updatedCues[0].translatedText)
        assertEquals("ngọc bạch ngọc Hòa Điền.", applied.updatedCues[1].translatedText)
        assertEquals("Ngoài ra, phía sau còn có", applied.updatedCues[2].translatedText)
        assertEquals("núm xoay pha lê.", applied.updatedCues[3].translatedText)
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

    @Test
    fun consolidateCollapsesRepeatedIdenticalCuesSplitByBlankFrames() {
        val config = OcrScanConfig(sampleIntervalMs = 250L, minCueDurationMs = 150L)
        val observations = listOf(
            FrameObservation(1000L, "国产豪车的天花板", "国产豪车的天花板"),
            FrameObservation(1250L, "国产豪车的天花板", "国产豪车的天花板"),
            // Brief blank / occluded frame gap (~600ms) followed by same subtitle
            FrameObservation(2000L, "国产豪车的天花板", "国产豪车的天花板"),
            FrameObservation(2250L, "国产豪车的天花板", "国产豪车的天花板"),
            // Distinct cue well separated in time
            FrameObservation(4500L, "这才是真正的奢华", "这才是真正的奢华"),
            FrameObservation(4750L, "这才是真正的奢华", "这才是真正的奢华")
        )

        val cues = ChineseTextPostProcessor.consolidateFrameObservations(observations, config)
        assertEquals(2, cues.size)
        assertEquals("国产豪车的天花板", cues[0].text)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(2500L, cues[0].endMs)
        assertEquals("这才是真正的奢华", cues[1].text)
    }

    @Test
    fun consolidateMergesProgressiveRevealAndAbsorbsOneFrameNoiseBridge() {
        val config = OcrScanConfig(sampleIntervalMs = 250L, minCueDurationMs = 150L)
        val observations = listOf(
            // Progressive animation: partial text then full text
            FrameObservation(0L, "国产豪车", "国产豪车"),
            FrameObservation(250L, "国产豪车的天花板", "国产豪车的天花板"),
            // Single-frame OCR noise bridge
            FrameObservation(500L, "的", "的"),
            // Echo of full text right after
            FrameObservation(750L, "国产豪车的天花板", "国产豪车的天花板"),
            FrameObservation(1000L, "国产豪车的天花板", "国产豪车的天花板")
        )

        val cues = ChineseTextPostProcessor.consolidateFrameObservations(observations, config)
        assertEquals(1, cues.size)
        assertEquals("国产豪车的天花板", cues[0].text)
        assertEquals(0L, cues[0].startMs)
        assertEquals(1250L, cues[0].endMs)
    }

    @Test
    fun masterPromptSupportsTtsOptimizationBudgetToggle() {
        val cues = listOf(
            SubtitleCue(id = "1", index = 1, startMs = 0L, endMs = 1000L, text = "今天天气很好"),
            SubtitleCue(id = "2", index = 2, startMs = 1000L, endMs = 3500L, text = "国产豪车的天花板")
        )
        val ttsPrompt = MasterPromptBuilder.buildPrompt(
            cues = cues,
            genre = ShortGenrePreset.REVIEW_KNOWLEDGE,
            customNote = "",
            optimizeForTts = true
        )
        assertTrue(ttsPrompt.contains("TỐI ƯU LỒNG TIẾNG AI"))
        assertTrue(ttsPrompt.contains("GIỚI HẠN THỜI LƯỢNG ĐỌC AI TỪNG CÂU"))
        assertTrue(ttsPrompt.contains("[1] 1.0s"))
        assertTrue(ttsPrompt.contains("[2] 2.5s"))
        assertTrue(ttsPrompt.contains("[1] 今天天气很好"))

        val standardPrompt = MasterPromptBuilder.buildPrompt(
            cues = cues,
            genre = ShortGenrePreset.REVIEW_KNOWLEDGE,
            customNote = "",
            optimizeForTts = false
        )
        assertFalse(standardPrompt.contains("GIỚI HẠN THỜI LƯỢNG ĐỌC AI TỪNG CÂU"))
        assertTrue(standardPrompt.contains("[1] 今天天气很好"))
    }
}

