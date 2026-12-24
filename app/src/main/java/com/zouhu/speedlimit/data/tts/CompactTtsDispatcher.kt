package com.zouhu.speedlimit.data.tts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Pure bounded, non-interrupting coordinator for self-built compact navigation cues (Plans 1A + 2A).
 *
 * Solves two coupled real-driving issues without affecting Baidu native TTS:
 *  1. **No mid-sentence road-name cut-offs**: plays each cue to completion via [onSpeakAndWait].
 *     While playing, newer routine cues replace a single [pendingCue] slot instead of killing the
 *     active MediaPlayer (zero queue backlog, never chops off the trailing road name).
 *  2. **Urgent-only preemption**: only [NavCuePriority.CRITICAL] (`arrived`/`reroute`) or an
 *     imminent switch to a *different* junction (`<= urgentTurnPreemptDistanceM`) interrupts
 *     ongoing speech.
 *  3. **Same-turn cooldown & stale drop**: suppresses rapid-fire follow-ups on the same junction
 *     (e.g., turning onto a 244 m street and crossing 224 m two seconds later) and drops any
 *     queued routine turn cue that aged past [staleAfterMs] while waiting.
 */
class CompactTtsDispatcher(
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onSpeakAndWait: suspend (String) -> Boolean,
    private val onStopCurrent: () -> Unit,
    private val onTrace: (String) -> Unit = {},
    private val sameTurnCooldownMs: Long = DEFAULT_SAME_TURN_COOLDOWN_MS,
    private val finalNodeCooldownMs: Long = DEFAULT_FINAL_NODE_COOLDOWN_MS,
    private val sameTurnMinProgressM: Int = DEFAULT_SAME_TURN_MIN_PROGRESS_M,
    private val urgentTurnPreemptDistanceM: Int = DEFAULT_URGENT_PREEMPT_DIST_M,
    private val staleAfterMs: Long = DEFAULT_STALE_AFTER_MS,
) {
    private data class PendingCue(
        val cue: NavVoiceCue,
        val enqueuedAtMs: Long,
    )

    private val lock = Any()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private var activeCue: NavVoiceCue? = null
    private var pending: PendingCue? = null
    private var activePlayJob: Job? = null
    private var workerJob: Job? = null
    private var closed = false

    private var lastAcceptedKey: String? = null
    private var lastAcceptedTurnId: String? = null
    private var lastAcceptedAtMs: Long = 0L
    private var lastAcceptedRawDistM: Int? = null

    @Volatile
    var isPlaying: Boolean = false
        private set

    init {
        workerJob = scope.launch { drainLoop() }
    }

    /**
     * Submit one compact navigation cue. Returns `true` if accepted for playback/pending,
     * `false` if deduplicated or suppressed by same-turn cooldown.
     */
    fun submit(cue: NavVoiceCue): Boolean {
        val now = clockMs()
        if (cue.text.isBlank()) return false

        val shouldPreempt: Boolean
        synchronized(lock) {
            if (closed) return false
            if (cue.key == lastAcceptedKey) return false

            if (cue.priority != NavCuePriority.CRITICAL &&
                cue.turnId != null &&
                cue.turnId == lastAcceptedTurnId
            ) {
                val elapsed = now - lastAcceptedAtMs
                val prevDist = lastAcceptedRawDistM
                val curDist = cue.rawDistanceM
                val progressM = if (prevDist != null && curDist != null) prevDist - curDist else Int.MAX_VALUE
                val isFinalNode = cue.nodeM == FINAL_NODE_M
                val suppressed = if (isFinalNode) {
                    elapsed < finalNodeCooldownMs
                } else {
                    elapsed < sameTurnCooldownMs || progressM < sameTurnMinProgressM
                }
                if (suppressed) {
                    // Advance key dedupe so repeated ticks inside the same suppressed bucket
                    // do not re-evaluate every second until the next bucket arrives.
                    lastAcceptedKey = cue.key
                    onTrace(
                        "compact skip cooldown key=${cue.key} elapsed=${elapsed}ms " +
                            "deltaM=$progressM text=${cue.text}",
                    )
                    return false
                }
            }

            lastAcceptedKey = cue.key
            lastAcceptedTurnId = cue.turnId
            lastAcceptedAtMs = now
            lastAcceptedRawDistM = cue.rawDistanceM

            val current = activeCue
            shouldPreempt = current != null && shouldInterrupt(current, cue)
            if (pending != null) {
                onTrace("compact replace pending old=${pending?.cue?.key} new=${cue.key}")
            }
            pending = PendingCue(cue, now)
            onTrace(
                "compact accept key=${cue.key} preempt=$shouldPreempt " +
                    "dist=${cue.rawDistanceM} text=${cue.text}",
            )
        }

        if (shouldPreempt) {
            cancelActivePlayback()
        }
        wake.trySend(Unit)
        return true
    }

    /** Stop playback, discard any pending cue, and reset turn dedupe/cooldown state. */
    fun stopAll() {
        synchronized(lock) {
            pending = null
            activeCue = null
            lastAcceptedKey = null
            lastAcceptedTurnId = null
            lastAcceptedAtMs = 0L
            lastAcceptedRawDistM = null
        }
        cancelActivePlayback()
        isPlaying = false
    }

    fun close() {
        synchronized(lock) {
            closed = true
            pending = null
            activeCue = null
        }
        cancelActivePlayback()
        workerJob?.cancel()
        workerJob = null
        wake.close()
        isPlaying = false
    }

    private fun shouldInterrupt(current: NavVoiceCue, incoming: NavVoiceCue): Boolean {
        if (incoming.priority == NavCuePriority.CRITICAL) return true
        // Never interrupt an ongoing arrival/reroute alert for a routine turn cue.
        if (current.priority == NavCuePriority.CRITICAL) return false
        // Same-turn distance progression (e.g. 500 -> 200 -> 50) must never cut off the active sentence.
        if (incoming.turnId == null || current.turnId == incoming.turnId) return false
        // Switched to a NEW junction: only interrupt if that new turn is already imminent;
        // otherwise let the active sentence finish its last words and play the new one right after.
        val incomingDist = incoming.rawDistanceM ?: Int.MAX_VALUE
        return incomingDist <= urgentTurnPreemptDistanceM
    }

    private fun cancelActivePlayback() {
        val job = synchronized(lock) { activePlayJob.also { activePlayJob = null } }
        job?.cancel()
        runCatching { onStopCurrent() }
    }

    private suspend fun drainLoop() {
        for (signal in wake) {
            while (true) {
                val next = synchronized(lock) {
                    if (closed) {
                        null
                    } else {
                        pending.also {
                            pending = null
                            if (it != null) activeCue = it.cue
                        }
                    }
                } ?: break

                val ageMs = clockMs() - next.enqueuedAtMs
                if (next.cue.priority != NavCuePriority.CRITICAL && ageMs > staleAfterMs) {
                    synchronized(lock) {
                        if (activeCue === next.cue) activeCue = null
                    }
                    onTrace("compact drop stale ageMs=$ageMs key=${next.cue.key}")
                    continue
                }

                isPlaying = true
                val job = scope.launch {
                    runCatching { onSpeakAndWait(next.cue.text) }
                }
                synchronized(lock) { activePlayJob = job }
                try {
                    job.join()
                } finally {
                    synchronized(lock) {
                        if (activePlayJob === job) activePlayJob = null
                        if (activeCue === next.cue) activeCue = null
                    }
                    isPlaying = false
                }
            }
        }
    }

    companion object {
        private const val FINAL_NODE_M = 50
        const val DEFAULT_SAME_TURN_COOLDOWN_MS = 6_000L
        const val DEFAULT_FINAL_NODE_COOLDOWN_MS = 5_000L
        const val DEFAULT_SAME_TURN_MIN_PROGRESS_M = 80
        const val DEFAULT_URGENT_PREEMPT_DIST_M = 100
        const val DEFAULT_STALE_AFTER_MS = 6_000L
    }
}
