package com.zouhu.speedlimit.data.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsStyleInstructionTest {

    @Test
    fun `steering words append third-tone pronunciation hint`() {
        for (sample in listOf(
            "前方300米，左转进入仙林大道",
            "前方500米，右转",
            "前方100米，稍向左转进入内部路",
            "前方200米，稍向右转",
            "前方连续转弯，请减速慢行",
            "请注意前方转向",
        )) {
            val prompt = ttsStyleInstruction(sample)
            assertTrue("Expected zhuǎn hint for: $sample", prompt.contains("zhuǎn"))
            assertTrue(prompt.startsWith("请用自然、清晰的导航播报语气。"))
        }
    }

    @Test
    fun `non-steering cues keep base style without forcing zhuǎn on unrelated words`() {
        val base = "请用自然、清晰的导航播报语气。"
        for (sample in listOf(
            "前方500米，直行进入仙林大道",
            "前方300米，掉头",
            "已到达目的地",
            "偏航，正在重新规划路线",
            "前方进入环岛转盘",
            "前方200米，直行进入淞甫路",
        )) {
            val prompt = ttsStyleInstruction(sample)
            assertEquals(base, prompt)
            assertFalse(prompt.contains("zhuǎn"))
        }
    }

    @Test
    fun `rare place names append exact-word pronunciation guidance without touching normal roads`() {
        val luzhi = ttsStyleInstruction("前方250米，左转进入甪直大道")
        assertTrue(luzhi.contains("zhuǎn"))
        assertTrue(luzhi.contains("“甪直”中的“甪”读第四声（lù）"))

        val xushuguan = ttsStyleInstruction("前方500米，直行进入浒墅关北路")
        assertFalse(xushuguan.contains("zhuǎn"))
        assertTrue(xushuguan.contains("xǔ shù guān"))

        val normal = ttsStyleInstruction("前方200米，直行进入富江路")
        assertEquals("请用自然、清晰的导航播报语气。", normal)
    }

    @Test
    fun `numbered pinyin formatting converts tone numbers to diacritics`() {
        assertEquals("lù", formatNumberedPinyin("lu4"))
        assertEquals("chóng", formatNumberedPinyin("chong2"))
        assertEquals("háng", formatNumberedPinyin("hang2"))
        assertEquals("zhuǎn", formatNumberedPinyin("zhuan3"))
        assertEquals("lǜ", formatNumberedPinyin("lv4"))
        assertEquals("xiè", formatNumberedPinyin("xie4"))
        assertEquals("de", formatNumberedPinyin("de5"))
    }

    @Test
    fun `extracted Baidu polyphonic hints are appended and deduplicated against lexicon`() {
        val fromBaidu = ttsStyleInstruction(
            text = "前方300米，经过银行",
            polyphonicHints = listOf(PolyphonicHint("行", "hang2")),
        )
        assertTrue(fromBaidu.contains("注意“行”字读作háng。"))

        // When already covered by exact-word lexicon (甪直), do not duplicate "甪".
        val deduped = ttsStyleInstruction(
            text = "前方300米，进入甪直大道",
            polyphonicHints = listOf(PolyphonicHint("甪", "lu4")),
        )
        assertTrue(deduped.contains("“甪直”中的“甪”读第四声（lù）"))
        assertFalse(deduped.contains("注意“甪”字读作lù。"))
    }
}
