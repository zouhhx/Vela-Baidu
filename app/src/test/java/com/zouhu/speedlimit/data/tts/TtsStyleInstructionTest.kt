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
        )) {
            val prompt = ttsStyleInstruction(sample)
            assertEquals(base, prompt)
            assertFalse(prompt.contains("zhuǎn"))
        }
    }
}
