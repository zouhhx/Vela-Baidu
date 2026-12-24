package com.zouhu.speedlimit.data.tts

import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** VA-F03 / Q-27 / Plan 1A: compact cues use 4 spacious bands with rounded actual distances. */
class NavVoiceTextTest {

    @Test
    fun `arrival wins over a stale turn with critical priority`() {
        val nav = NavUiState().copy(
            arrived = true,
            turn = NavTurn(120, "仙林大道", NavManeuver.RIGHT),
        )
        val cue = navVoiceCue(nav)
        assertEquals("已到达目的地", cue?.text)
        assertEquals(NavCuePriority.CRITICAL, cue?.priority)
        assertNull(cue?.turnId)
    }

    @Test
    fun `arrive turn uses fixed destination copy and key`() {
        val near = navVoiceCue(
            NavUiState().copy(turn = NavTurn(90, "目的地", NavManeuver.ARRIVE)),
        )
        assertEquals("前方90米，到达目的地", near?.text)
        assertEquals("turn|ARRIVE|目的地|200", near?.key)

        val closing = navVoiceCue(
            NavUiState().copy(turn = NavTurn(40, "", NavManeuver.ARRIVE)),
        )
        assertEquals("前方50米，到达目的地", closing?.text)
        assertEquals("turn|ARRIVE|目的地|50", closing?.key)

        val rounded = navVoiceCue(
            NavUiState().copy(turn = NavTurn(620, "任意终点名", NavManeuver.ARRIVE)),
        )
        assertEquals("前方600米，到达目的地", rounded?.text)
        assertEquals("turn|ARRIVE|目的地|1000", rounded?.key)
    }

    @Test
    fun `arrived wins over a stale arrive turn`() {
        val nav = NavUiState().copy(
            arrived = true,
            turn = NavTurn(90, "目的地", NavManeuver.ARRIVE),
        )
        assertEquals("已到达目的地", navVoiceCue(nav)?.text)
    }

    @Test
    fun `reroute is spoken without distances with critical priority`() {
        val cue = navVoiceCue(NavUiState().copy(reroute = true))
        assertEquals("偏航，正在重新规划路线", cue?.text)
        assertEquals(NavCuePriority.CRITICAL, cue?.priority)
    }

    @Test
    fun `continuous approach fires four spacious bands 1000 500 200 50`() {
        val c1000 = navVoiceCue(NavUiState().copy(turn = NavTurn(1000, "仙林大道", NavManeuver.RIGHT)))
        val c500 = navVoiceCue(NavUiState().copy(turn = NavTurn(500, "仙林大道", NavManeuver.RIGHT)))
        val c200 = navVoiceCue(NavUiState().copy(turn = NavTurn(200, "仙林大道", NavManeuver.RIGHT)))
        val c50 = navVoiceCue(NavUiState().copy(turn = NavTurn(50, "仙林大道", NavManeuver.RIGHT)))

        assertEquals("前方1000米，右转进入仙林大道", c1000?.text)
        assertEquals("turn|RIGHT|仙林大道|1000", c1000?.key)
        assertEquals("前方500米，右转进入仙林大道", c500?.text)
        assertEquals("turn|RIGHT|仙林大道|500", c500?.key)
        assertEquals("前方200米，右转进入仙林大道", c200?.text)
        assertEquals("turn|RIGHT|仙林大道|200", c200?.key)
        assertEquals("前方50米，右转进入仙林大道", c50?.text)
        assertEquals("turn|RIGHT|仙林大道|50", c50?.key)
    }

    @Test
    fun `mid and near starts speak rounded actual distance instead of inflating to upper bucket`() {
        // Real road cases from 2026-12-24 afternoon drive log:
        // 314 m must say 300 m (not 500 m)
        val at314 = navVoiceCue(NavUiState().copy(turn = NavTurn(314, "淞甫路", NavManeuver.LEFT)))
        assertEquals("前方300米，左转进入淞甫路", at314?.text)
        assertEquals(500, at314?.nodeM)

        // 244 m must say 250 m (not 300 m)
        val at244 = navVoiceCue(NavUiState().copy(turn = NavTurn(244, "无名路", NavManeuver.LEFT)))
        assertEquals("前方250米，左转进入无名路", at244?.text)
        assertEquals(500, at244?.nodeM)

        // 133 m must say 150 m (not 300 m) and stay in the 200 bucket across 100 m
        val at133 = navVoiceCue(NavUiState().copy(turn = NavTurn(133, "淞甫路", NavManeuver.RIGHT)))
        val at100 = navVoiceCue(NavUiState().copy(turn = NavTurn(100, "淞甫路", NavManeuver.RIGHT)))
        assertEquals("前方150米，右转进入淞甫路", at133?.text)
        assertEquals(at133?.key, at100?.key)

        // 72 m speaks nearest 10 m (70 m) instead of 100 m
        val at72 = navVoiceCue(NavUiState().copy(turn = NavTurn(72, "Y908", NavManeuver.SLIGHT_LEFT)))
        assertEquals("前方70米，稍向左转进入Y908", at72?.text)
        assertEquals(200, at72?.nodeM)

        // 51 m folds directly into 50 m bucket so 51 m -> 50 m never double-triggers
        val at51 = navVoiceCue(NavUiState().copy(turn = NavTurn(51, "富江路", NavManeuver.RIGHT)))
        val at45 = navVoiceCue(NavUiState().copy(turn = NavTurn(45, "富江路", NavManeuver.RIGHT)))
        assertEquals("前方50米，右转进入富江路", at51?.text)
        assertEquals(at51?.key, at45?.key)
    }

    @Test
    fun `starting above 500m announces rounded true distance and dedupes within band`() {
        val at620 = navVoiceCue(NavUiState().copy(turn = NavTurn(620, "鸿雁路", NavManeuver.RIGHT)))
        val at680 = navVoiceCue(NavUiState().copy(turn = NavTurn(680, "鸿雁路", NavManeuver.RIGHT)))
        val at840 = navVoiceCue(NavUiState().copy(turn = NavTurn(840, "鸿雁路", NavManeuver.RIGHT)))
        val at520 = navVoiceCue(NavUiState().copy(turn = NavTurn(520, "鸿雁路", NavManeuver.RIGHT)))
        val at495 = navVoiceCue(NavUiState().copy(turn = NavTurn(495, "鸿雁路", NavManeuver.RIGHT)))

        assertEquals("前方600米，右转进入鸿雁路", at620?.text)
        assertEquals("前方700米，右转进入鸿雁路", at680?.text)
        assertEquals("前方800米，右转进入鸿雁路", at840?.text)
        assertEquals(at680?.key, at620?.key)
        assertEquals(at840?.key, at620?.key)
        // 501..549 m folds into the 500 m node so 520 m -> 495 m never double-announces.
        assertEquals("前方500米，右转进入鸿雁路", at520?.text)
        assertEquals(at495?.key, at520?.key)
    }

    @Test
    fun `turn without road name keeps comma pause after meters`() {
        val cue = navVoiceCue(NavUiState().copy(turn = NavTurn(280, "", NavManeuver.LEFT)))
        assertEquals("前方300米，左转", cue?.text)
    }

    @Test
    fun `distance changes inside one node keep identical dedupe key`() {
        val a = navVoiceCue(NavUiState().copy(turn = NavTurn(480, "仙林大道", NavManeuver.RIGHT)))
        val b = navVoiceCue(NavUiState().copy(turn = NavTurn(430, "仙林大道", NavManeuver.RIGHT)))
        assertEquals(a?.key, b?.key)
    }

    @Test
    fun `far turn is silent until the first node`() {
        assertNull(navVoiceCue(NavUiState().copy(turn = NavTurn(5_000, "仙林大道", NavManeuver.RIGHT))))
    }

    @Test
    fun `idle state has nothing to say`() {
        assertNull(navVoiceCue(NavUiState()))
    }

    @Test
    fun `maneuver words match the existing UI wording`() {
        assertEquals("左转", maneuverText(NavManeuver.LEFT))
        assertEquals("稍向右转", maneuverText(NavManeuver.SLIGHT_RIGHT))
        assertEquals("进入环岛", maneuverText(NavManeuver.ROUNDABOUT))
        assertEquals("到达", maneuverText(NavManeuver.ARRIVE))
        assertEquals("直行", maneuverText(NavManeuver.STRAIGHT))
    }
}
