package com.zouhu.speedlimit.data.tts

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

class TtsFallbackPolicyTest {

    @Test
    fun `shouldRetryMimo retries once only on fast non-timeout io error`() {
        val fastIo = IOException("Connection reset by peer")
        assertTrue(TtsPlaybackPolicy.shouldRetryMimo(attempt = 1, elapsedMs = 400L, error = fastIo))
        assertFalse(TtsPlaybackPolicy.shouldRetryMimo(attempt = 2, elapsedMs = 400L, error = fastIo))
        assertFalse(TtsPlaybackPolicy.shouldRetryMimo(attempt = 1, elapsedMs = 2_000L, error = fastIo))

        assertFalse(
            TtsPlaybackPolicy.shouldRetryMimo(
                attempt = 1,
                elapsedMs = 400L,
                error = SocketTimeoutException("read timed out"),
            ),
        )
        assertFalse(
            TtsPlaybackPolicy.shouldRetryMimo(
                attempt = 1,
                elapsedMs = 400L,
                error = InterruptedIOException("timeout"),
            ),
        )
        assertFalse(
            TtsPlaybackPolicy.shouldRetryMimo(
                attempt = 1,
                elapsedMs = 200L,
                error = IOException("Canceled"),
            ),
        )
    }

    @Test
    fun `isStale enforces six second playback budget`() {
        assertFalse(TtsPlaybackPolicy.isStale(0L))
        assertFalse(TtsPlaybackPolicy.isStale(TtsPlaybackPolicy.MAX_PLAY_AGE_MS))
        assertTrue(TtsPlaybackPolicy.isStale(TtsPlaybackPolicy.MAX_PLAY_AGE_MS + 1L))
    }

    @Test
    fun `classifyFailure distinguishes timeout cancel and generic io`() {
        assertEquals("timeout", TtsPlaybackPolicy.classifyFailure(SocketTimeoutException("timed out")))
        assertEquals("timeout", TtsPlaybackPolicy.classifyFailure(InterruptedIOException("timeout")))
        assertEquals("canceled", TtsPlaybackPolicy.classifyFailure(IOException("Canceled")))
        assertEquals("IOException", TtsPlaybackPolicy.classifyFailure(IOException("broken pipe")))
    }

    @Test
    fun `fast MiMo synthesis plays MiMo audio without calling local fallback`() = runBlocking {
        var now = 10_000L
        var mimoPlayed = 0
        var localPlayed = 0

        val outcome = executeTtsWithFallback(
            text = "前方左转",
            awaitCompletion = true,
            clockMs = { now },
            isCanceled = { false },
            fetchMimo = {
                now += 1_200L
                MimoFetchResult(bytes = byteArrayOf(1, 2, 3))
            },
            playMimo = {
                mimoPlayed++
                true
            },
            fallbackLocal = { _, _ ->
                localPlayed++
                true
            },
        )

        assertEquals(TtsAttemptOutcome.PLAYED_MIMO, outcome)
        assertEquals(1, mimoPlayed)
        assertEquals(0, localPlayed)
    }

    @Test
    fun `MiMo timeout within freshness window falls back to local TTS immediately`() = runBlocking {
        var now = 10_000L
        var localText: String? = null
        val traces = mutableListOf<String>()

        val outcome = executeTtsWithFallback(
            text = "前方路口右转",
            awaitCompletion = true,
            clockMs = { now },
            isCanceled = { false },
            fetchMimo = {
                now += TtsPlaybackPolicy.MIMO_CALL_TIMEOUT_MS
                MimoFetchResult(failureReason = "timeout")
            },
            playMimo = { error("playMimo must not run when fetch failed") },
            fallbackLocal = { text, _ ->
                localText = text
                true
            },
            onTrace = { traces.add(it) },
        )

        assertEquals(TtsAttemptOutcome.PLAYED_LOCAL, outcome)
        assertEquals("前方路口右转", localText)
        assertTrue(traces.any { "mimo fallback reason=timeout" in it })
    }

    @Test
    fun `empty MiMo key skips network and uses local TTS fallback`() = runBlocking {
        var now = 10_000L
        var localCalls = 0
        val traces = mutableListOf<String>()

        val outcome = executeTtsWithFallback(
            text = "开始导航",
            awaitCompletion = true,
            clockMs = { now },
            isCanceled = { false },
            fetchMimo = { MimoFetchResult(failureReason = "empty_key") },
            playMimo = { false },
            fallbackLocal = { _, _ ->
                localCalls++
                true
            },
            onTrace = { traces.add(it) },
        )

        assertEquals(TtsAttemptOutcome.PLAYED_LOCAL, outcome)
        assertEquals(1, localCalls)
        assertTrue(traces.any { "reason=empty_key" in it })
    }

    @Test
    fun `post-synthesis staleness drops late MiMo WAV without playing or falling back`() = runBlocking {
        var now = 10_000L
        var mimoPlayed = 0
        var localPlayed = 0
        val traces = mutableListOf<String>()

        val outcome = executeTtsWithFallback(
            text = "前方三百米左转",
            awaitCompletion = true,
            clockMs = { now },
            isCanceled = { false },
            fetchMimo = {
                now += TtsPlaybackPolicy.MAX_PLAY_AGE_MS + 500L
                MimoFetchResult(bytes = byteArrayOf(9, 8, 7))
            },
            playMimo = {
                mimoPlayed++
                true
            },
            fallbackLocal = { _, _ ->
                localPlayed++
                true
            },
            onTrace = { traces.add(it) },
        )

        assertEquals(TtsAttemptOutcome.DROPPED_STALE, outcome)
        assertEquals(0, mimoPlayed)
        assertEquals(0, localPlayed)
        assertTrue(traces.any { "drop stale after=synth" in it })
    }

    @Test
    fun `stale MiMo failure past budget is dropped instead of speaking late via local TTS`() = runBlocking {
        var now = 10_000L
        var localPlayed = 0
        val traces = mutableListOf<String>()

        val outcome = executeTtsWithFallback(
            text = "前方右转",
            awaitCompletion = true,
            clockMs = { now },
            isCanceled = { false },
            fetchMimo = {
                now += TtsPlaybackPolicy.MAX_PLAY_AGE_MS + 100L
                MimoFetchResult(failureReason = "timeout")
            },
            playMimo = { false },
            fallbackLocal = { _, _ ->
                localPlayed++
                true
            },
            onTrace = { traces.add(it) },
        )

        assertEquals(TtsAttemptOutcome.DROPPED_STALE, outcome)
        assertEquals(0, localPlayed)
        assertTrue(traces.any { "drop stale after=mimo_fail" in it })
    }

    @Test
    fun `canceled utterance during MiMo fetch never triggers local fallback`() = runBlocking {
        var now = 10_000L
        var canceled = false
        var localPlayed = 0

        val outcome = executeTtsWithFallback(
            text = "准备出发",
            awaitCompletion = true,
            clockMs = { now },
            isCanceled = { canceled },
            fetchMimo = {
                now += 1_000L
                canceled = true
                MimoFetchResult(failureReason = "canceled")
            },
            playMimo = { error("playMimo must not run after cancel") },
            fallbackLocal = { _, _ ->
                localPlayed++
                true
            },
        )

        assertEquals(TtsAttemptOutcome.CANCELED, outcome)
        assertEquals(0, localPlayed)
    }

    @Test
    fun `MiMo playback preparation failure falls back to local TTS if still fresh`() = runBlocking {
        var now = 10_000L
        var localPlayed = 0
        val traces = mutableListOf<String>()

        val outcome = executeTtsWithFallback(
            text = "已偏航，重新规划路线",
            awaitCompletion = true,
            clockMs = { now },
            isCanceled = { false },
            fetchMimo = {
                now += 1_500L
                MimoFetchResult(bytes = byteArrayOf(1, 2))
            },
            playMimo = {
                now += 200L
                false
            },
            fallbackLocal = { _, _ ->
                localPlayed++
                true
            },
            onTrace = { traces.add(it) },
        )

        assertEquals(TtsAttemptOutcome.PLAYED_LOCAL, outcome)
        assertEquals(1, localPlayed)
        assertTrue(traces.any { "reason=play_failed" in it })
    }
}
