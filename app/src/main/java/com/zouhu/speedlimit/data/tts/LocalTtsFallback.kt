package com.zouhu.speedlimit.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * Pure JVM policy for navigation TTS latency bounds, retry gating, and staleness drops.
 */
internal object TtsPlaybackPolicy {
    const val MIMO_CONNECT_TIMEOUT_MS = 3_000L
    const val MIMO_WRITE_TIMEOUT_MS = 3_000L
    const val MIMO_READ_TIMEOUT_MS = 4_500L
    const val MIMO_CALL_TIMEOUT_MS = 4_500L
    const val FAST_RETRY_MAX_ELAPSED_MS = 1_500L
    const val MAX_PLAY_AGE_MS = 6_000L
    const val LOCAL_TTS_INIT_WAIT_MS = 1_200L
    const val LOCAL_TTS_SPEAK_TIMEOUT_MS = 12_000L

    fun isTimeoutOrCancel(error: Throwable): Boolean {
        if (error is SocketTimeoutException || error is InterruptedIOException) return true
        val msg = error.message?.lowercase(Locale.ROOT).orEmpty()
        return "timeout" in msg || "timed out" in msg || "cancel" in msg
    }

    /**
     * Retry at most once on a fast transient I/O error; never retry after a timeout,
     * cancellation, or slow failure so total latency stays within [MAX_PLAY_AGE_MS].
     */
    fun shouldRetryMimo(attempt: Int, elapsedMs: Long, error: Throwable): Boolean =
        attempt == 1 && elapsedMs <= FAST_RETRY_MAX_ELAPSED_MS && !isTimeoutOrCancel(error)

    fun isStale(ageMs: Long): Boolean = ageMs > MAX_PLAY_AGE_MS

    fun classifyFailure(error: Throwable): String {
        val msg = error.message?.lowercase(Locale.ROOT).orEmpty()
        return when {
            error is SocketTimeoutException || "timeout" in msg || "timed out" in msg -> "timeout"
            "cancel" in msg -> "canceled"
            error is InterruptedIOException -> "timeout"
            else -> error.javaClass.simpleName
        }
    }
}

internal data class MimoFetchResult(
    val bytes: ByteArray? = null,
    val failureReason: String? = null,
)

internal enum class TtsAttemptOutcome {
    PLAYED_MIMO,
    PLAYED_LOCAL,
    DROPPED_STALE,
    CANCELED,
    FAILED,
}

/**
 * Pure JVM orchestration for MiMo-first TTS with post-synthesis staleness drop
 * and automatic local offline TTS fallback (Option 2A).
 */
internal suspend fun executeTtsWithFallback(
    text: String,
    awaitCompletion: Boolean,
    clockMs: () -> Long,
    isCanceled: () -> Boolean,
    fetchMimo: suspend () -> MimoFetchResult,
    playMimo: suspend (ByteArray) -> Boolean,
    fallbackLocal: suspend (String, Boolean) -> Boolean,
    onTrace: (String) -> Unit = {},
): TtsAttemptOutcome {
    val startedAtMs = clockMs()
    val mimo = fetchMimo()
    if (isCanceled()) return TtsAttemptOutcome.CANCELED

    var fallbackReason = mimo.failureReason ?: "mimo_failed"
    val bytes = mimo.bytes
    if (bytes != null) {
        val synthAgeMs = (clockMs() - startedAtMs).coerceAtLeast(0L)
        if (TtsPlaybackPolicy.isStale(synthAgeMs)) {
            onTrace("drop stale after=synth ageMs=$synthAgeMs len=${text.length}")
            return TtsAttemptOutcome.DROPPED_STALE
        }
        val played = playMimo(bytes)
        if (played) return TtsAttemptOutcome.PLAYED_MIMO
        if (isCanceled()) return TtsAttemptOutcome.CANCELED
        fallbackReason = "play_failed"
    }

    val failAgeMs = (clockMs() - startedAtMs).coerceAtLeast(0L)
    if (TtsPlaybackPolicy.isStale(failAgeMs)) {
        onTrace("drop stale after=mimo_fail ageMs=$failAgeMs reason=$fallbackReason len=${text.length}")
        return TtsAttemptOutcome.DROPPED_STALE
    }

    onTrace("mimo fallback reason=$fallbackReason ageMs=$failAgeMs len=${text.length}")
    val localPlayed = fallbackLocal(text, awaitCompletion)
    if (isCanceled()) return TtsAttemptOutcome.CANCELED
    return if (localPlayed) TtsAttemptOutcome.PLAYED_LOCAL else TtsAttemptOutcome.FAILED
}

internal interface LocalTtsFallback {
    fun prewarm()
    suspend fun speakAndWait(text: String, awaitCompletion: Boolean): Boolean
    fun stop()
    fun release()
}

/**
 * Android system offline [TextToSpeech] fallback used only when MiMo times out, fails,
 * or has no API key configured. Shares the same navigation audio attributes and ducking
 * focus policy as MiMo WAV playback.
 */
internal class AndroidLocalTtsFallback(
    context: Context,
    private val audioAttrs: AudioAttributes,
    private val audioManager: AudioManager?,
    private val focusRequest: AudioFocusRequest,
    private val onTrace: (String) -> Unit = {},
) : LocalTtsFallback {
    private val appContext = context.applicationContext
    private val lock = Any()
    private val utteranceSeq = AtomicLong(0L)

    private var engine: TextToSpeech? = null
    private var initDeferred: CompletableDeferred<Boolean>? = null
    private var initialized = false
    private var released = false
    private var activeUtteranceId: String? = null
    private var activeCont: CancellableContinuation<Boolean>? = null
    private var focusHeld = false

    override fun prewarm() {
        ensureInitDeferred()
    }

    private fun ensureInitDeferred(): CompletableDeferred<Boolean> {
        val deferred: CompletableDeferred<Boolean>
        val shouldCreate: Boolean
        synchronized(lock) {
            if (released) {
                return CompletableDeferred(false)
            }
            val existing = initDeferred
            if (existing != null) return existing
            deferred = CompletableDeferred()
            initDeferred = deferred
            shouldCreate = true
        }
        if (shouldCreate) {
            runCatching {
                var createdRef: TextToSpeech? = null
                val created = TextToSpeech(appContext) { status ->
                    onEngineInitialized(createdRef, deferred, status)
                }
                createdRef = created
                val shouldShutdown = synchronized(lock) {
                    if (released || (deferred.isCompleted && !initialized)) {
                        if (initDeferred === deferred) initDeferred = null
                        true
                    } else {
                        engine = created
                        false
                    }
                }
                if (shouldShutdown) {
                    runCatching { created.shutdown() }
                    deferred.complete(false)
                }
            }.onFailure { err ->
                Log.w(TAG, "local tts init error: ${err.javaClass.simpleName}")
                onTrace("local init err=${err.javaClass.simpleName}")
                synchronized(lock) {
                    if (initDeferred === deferred) initDeferred = null
                }
                deferred.complete(false)
            }
        }
        return deferred
    }

    private fun onEngineInitialized(
        created: TextToSpeech?,
        deferred: CompletableDeferred<Boolean>,
        status: Int,
    ) {
        val target = synchronized(lock) {
            if (released) return@synchronized null
            created ?: engine
        }
        if (target == null) {
            runCatching { created?.shutdown() }
            deferred.complete(false)
            return
        }
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "local tts init failed status=$status")
            onTrace("local init failed status=$status")
            synchronized(lock) {
                if (initDeferred === deferred) initDeferred = null
            }
            deferred.complete(false)
            return
        }
        runCatching {
            target.setAudioAttributes(audioAttrs)
            val zhCn = target.setLanguage(Locale.SIMPLIFIED_CHINESE)
            if (zhCn == TextToSpeech.LANG_MISSING_DATA || zhCn == TextToSpeech.LANG_NOT_SUPPORTED) {
                target.setLanguage(Locale.CHINESE)
            }
            target.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    onTrace("local start")
                }

                override fun onDone(utteranceId: String?) {
                    finishUtterance(utteranceId, ok = true, traceMsg = "local done")
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    finishUtterance(utteranceId, ok = false, traceMsg = "local err")
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    finishUtterance(utteranceId, ok = false, traceMsg = "local err code=$errorCode")
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    finishUtterance(utteranceId, ok = false, traceMsg = "local stop")
                }
            })
        }.onFailure { err ->
            Log.w(TAG, "local tts config error: ${err.javaClass.simpleName}")
            onTrace("local config err=${err.javaClass.simpleName}")
            deferred.complete(false)
            return
        }
        synchronized(lock) {
            if (released) {
                runCatching { target.shutdown() }
                deferred.complete(false)
                return
            }
            initialized = true
        }
        deferred.complete(true)
    }

    override suspend fun speakAndWait(text: String, awaitCompletion: Boolean): Boolean {
        val ready = withTimeoutOrNull(TtsPlaybackPolicy.LOCAL_TTS_INIT_WAIT_MS) {
            ensureInitDeferred().await()
        } == true
        if (!ready) {
            onTrace("local unavailable len=${text.length}")
            return false
        }
        val target = synchronized(lock) {
            if (released || !initialized) null else engine
        } ?: return false

        if (!awaitCompletion) {
            val utteranceId = nextUtteranceId()
            val prevCont = synchronized(lock) {
                if (released) return false
                activeUtteranceId = utteranceId
                val prev = activeCont.also { activeCont = null }
                prev
            }
            if (prevCont != null && prevCont.isActive) prevCont.resume(false)
            val started = speakOnEngine(target, text, utteranceId)
            if (!started) {
                finishUtterance(utteranceId, ok = false, traceMsg = "local queue failed")
            }
            return started
        }

        val completed = withTimeoutOrNull(TtsPlaybackPolicy.LOCAL_TTS_SPEAK_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val utteranceId = nextUtteranceId()
                val prevCont = synchronized(lock) {
                    if (released) {
                        null
                    } else {
                        activeUtteranceId = utteranceId
                        activeCont.also { activeCont = cont }
                    }
                }
                if (prevCont != null && prevCont.isActive) prevCont.resume(false)
                if (released) {
                    if (cont.isActive) cont.resume(false)
                    return@suspendCancellableCoroutine
                }
                val started = speakOnEngine(target, text, utteranceId)
                if (!started) {
                    finishUtterance(utteranceId, ok = false, traceMsg = "local queue failed")
                } else {
                    cont.invokeOnCancellation {
                        val (shouldStop, shouldAbandon) = synchronized(lock) {
                            if (activeUtteranceId == utteranceId) {
                                activeUtteranceId = null
                                if (activeCont === cont) activeCont = null
                                true to focusHeld.also { focusHeld = false }
                            } else {
                                false to false
                            }
                        }
                        if (shouldStop) runCatching { target.stop() }
                        if (shouldAbandon) abandonAudioFocus()
                    }
                }
            }
        }
        if (completed == null) {
            onTrace("local speak timeout len=${text.length}")
            stop()
            return false
        }
        return completed
    }

    private fun speakOnEngine(target: TextToSpeech, text: String, utteranceId: String): Boolean {
        val needFocus = synchronized(lock) {
            val acquire = !focusHeld
            focusHeld = true
            acquire
        }
        if (needFocus) requestAudioFocus()
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        val res = runCatching {
            target.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        }.getOrElse {
            Log.w(TAG, "local tts speak threw: ${it.javaClass.simpleName}")
            TextToSpeech.ERROR
        }
        return res == TextToSpeech.SUCCESS
    }

    private fun finishUtterance(utteranceId: String?, ok: Boolean, traceMsg: String) {
        val (cont, shouldAbandon) = synchronized(lock) {
            if (utteranceId == null || activeUtteranceId == utteranceId) {
                activeUtteranceId = null
                val c = activeCont.also { activeCont = null }
                val abandon = focusHeld.also { focusHeld = false }
                c to abandon
            } else {
                null to false
            }
        }
        if (shouldAbandon) abandonAudioFocus()
        onTrace(traceMsg)
        if (cont != null && cont.isActive) {
            cont.resume(ok)
        }
    }

    override fun stop() {
        val (target, cont, shouldAbandon) = synchronized(lock) {
            activeUtteranceId = null
            val c = activeCont.also { activeCont = null }
            val abandon = focusHeld.also { focusHeld = false }
            Triple(engine, c, abandon)
        }
        runCatching { target?.stop() }
        if (shouldAbandon) abandonAudioFocus()
        if (cont != null && cont.isActive) {
            cont.resume(false)
        }
    }

    override fun release() {
        val (target, cont, deferred, shouldAbandon) = synchronized(lock) {
            released = true
            initialized = false
            activeUtteranceId = null
            val c = activeCont.also { activeCont = null }
            val d = initDeferred.also { initDeferred = null }
            val e = engine.also { engine = null }
            val abandon = focusHeld.also { focusHeld = false }
            ReleaseState(e, c, d, abandon)
        }
        runCatching { target?.stop() }
        runCatching { target?.shutdown() }
        if (shouldAbandon) abandonAudioFocus()
        deferred?.complete(false)
        if (cont != null && cont.isActive) {
            cont.resume(false)
        }
    }

    private fun nextUtteranceId(): String = "velora-local-${utteranceSeq.incrementAndGet()}"

    private fun requestAudioFocus() {
        runCatching { audioManager?.requestAudioFocus(focusRequest) }
    }

    private fun abandonAudioFocus() {
        runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
    }

    private data class ReleaseState(
        val engine: TextToSpeech?,
        val cont: CancellableContinuation<Boolean>?,
        val deferred: CompletableDeferred<Boolean>?,
        val abandonFocus: Boolean,
    )

    private companion object {
        const val TAG = "VeloraLocalTts"
    }
}
