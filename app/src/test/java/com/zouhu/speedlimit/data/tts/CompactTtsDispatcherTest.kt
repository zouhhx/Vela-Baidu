package com.zouhu.speedlimit.data.tts

import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class CompactTtsDispatcherTest {

    private fun turnCue(distM: Int, road: String, maneuver: NavManeuver = NavManeuver.RIGHT): NavVoiceCue =
        navVoiceCue(NavUiState().copy(turn = NavTurn(distM, road, maneuver)))!!

    @Test
    fun sameTurnProgressionNeverInterruptsAndOverwritesSinglePendingSlot() = runBlocking {
        var now = 10_000L
        val spoken = CopyOnWriteArrayList<String>()
        val stops = AtomicInteger(0)
        val firstGate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { text ->
                spoken.add(text)
                if (spoken.size == 1) firstGate.await()
                true
            },
            onStopCurrent = { stops.incrementAndGet() },
        )
        try {
            assertTrue(dispatcher.submit(turnCue(500, "淞甫路")))
            // 7 s later at 200 m: accepted into pending slot without interrupting 500 m speech.
            now += 7_000L
            assertTrue(dispatcher.submit(turnCue(200, "淞甫路")))
            assertEquals(0, stops.get())
            // 5.5 s later at 50 m while first is still finishing: replaces pending 200 m so no backlog.
            now += 5_500L
            assertTrue(dispatcher.submit(turnCue(50, "淞甫路")))
            assertEquals(0, stops.get())

            firstGate.complete(Unit)
            assertEquals(
                listOf("前方500米，右转进入淞甫路", "前方50米，右转进入淞甫路"),
                spoken,
            )
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun suppressesRapidSameTurnBoundaryDoubleFireButAllowsLaterClosingCue() = runBlocking {
        var now = 1_000L
        val spoken = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { text -> spoken.add(text); true },
            onStopCurrent = {},
        )
        try {
            // Real 12-24 log case: turn starts at 244 m -> speaks 250 m.
            assertTrue(dispatcher.submit(turnCue(244, "无名路", NavManeuver.LEFT)))
            // 2 s later crosses 224 m (bucket 200, only 20 m progress): suppressed by cooldown.
            now += 2_000L
            assertFalse(dispatcher.submit(turnCue(224, "无名路", NavManeuver.LEFT)))
            // Repeated ticks inside suppressed bucket stay silent.
            now += 8_000L
            assertFalse(dispatcher.submit(turnCue(150, "无名路", NavManeuver.LEFT)))
            // 16 s after start reaches 60 m (final 50 m bucket): speaks closing cue cleanly.
            now += 6_000L
            assertTrue(dispatcher.submit(turnCue(60, "无名路", NavManeuver.LEFT)))

            assertEquals(
                listOf("前方250米，左转进入无名路", "前方50米，左转进入无名路"),
                spoken,
            )
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun distantNewJunctionWaitsForActiveSentenceWhileImminentNewJunctionPreempts() = runBlocking {
        var now = 20_000L
        val spoken = CopyOnWriteArrayList<String>()
        val stops = AtomicInteger(0)
        var gate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { text ->
                spoken.add(text)
                if (text.contains("无名路") || text.contains("富江路")) {
                    gate.await()
                }
                true
            },
            onStopCurrent = {
                stops.incrementAndGet()
                gate.complete(Unit)
            },
        )
        try {
            // Active cue: 35 m right onto 无名路
            assertTrue(dispatcher.submit(turnCue(35, "无名路", NavManeuver.RIGHT)))
            // 2 s later switches to 791 m 富江路 (>100 m): must NOT cut off 无名路's road name.
            now += 2_000L
            assertTrue(dispatcher.submit(turnCue(791, "富江路", NavManeuver.SLIGHT_LEFT)))
            assertEquals(0, stops.get())

            // Finish 无名路 -> 富江路 begins playing.
            val prevGate = gate
            gate = CompletableDeferred()
            prevGate.complete(Unit)
            assertEquals(listOf("前方50米，右转进入无名路", "前方800米，稍向左转进入富江路"), spoken)

            // Now an imminent different junction (45 m <= 100 m) arrives: MUST preempt.
            now += 1_000L
            assertTrue(dispatcher.submit(turnCue(45, "长虹北路", NavManeuver.LEFT)))
            assertEquals(1, stops.get())
            assertEquals(
                listOf(
                    "前方50米，右转进入无名路",
                    "前方800米，稍向左转进入富江路",
                    "前方50米，左转进入长虹北路",
                ),
                spoken,
            )
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun criticalCuePreemptsAndStaleRoutinePendingCueIsDropped() = runBlocking {
        var now = 30_000L
        val spoken = CopyOnWriteArrayList<String>()
        val stops = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { text ->
                spoken.add(text)
                if (spoken.size == 1) gate.await()
                true
            },
            onStopCurrent = {
                stops.incrementAndGet()
                gate.complete(Unit)
            },
            staleAfterMs = 6_000L,
        )
        try {
            assertTrue(dispatcher.submit(turnCue(500, "长虹北路", NavManeuver.LEFT)))
            now += 7_000L
            assertTrue(dispatcher.submit(turnCue(200, "长虹北路", NavManeuver.LEFT)))
            // Age pending cue past staleAfterMs before first finishes -> dropped on dequeue.
            now += 7_000L
            gate.complete(Unit)
            assertEquals(listOf("前方500米，左转进入长虹北路"), spoken)

            // Critical reroute always plays and resets after stopAll().
            val reroute = navVoiceCue(NavUiState().copy(reroute = true))!!
            assertTrue(dispatcher.submit(reroute))
            assertEquals(listOf("前方500米，左转进入长虹北路", "偏航，正在重新规划路线"), spoken)

            dispatcher.stopAll()
            // Same turn key is accepted again in a new session after stopAll().
            assertTrue(dispatcher.submit(turnCue(500, "长虹北路", NavManeuver.LEFT)))
            assertEquals(3, spoken.size)
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }
}
