package com.zouhu.speedlimit.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.nav.NavTrace
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Pure JVM cache hygiene helper for temporary TTS WAV files. */
internal object TtsCacheCleaner {
    const val FILE_PREFIX = "velora-tts-"
    const val FILE_SUFFIX = ".wav"

    fun fileName(generation: Int, sequence: Long): String = "$FILE_PREFIX$generation-$sequence$FILE_SUFFIX"

    fun pruneOrphans(cacheDir: File, keepFile: File? = null): Int {
        val files = cacheDir.listFiles { file ->
            file.isFile &&
                file.name.startsWith(FILE_PREFIX) &&
                file.name.endsWith(FILE_SUFFIX)
        } ?: return 0
        var deleted = 0
        for (file in files) {
            if (keepFile != null && file.absolutePath == keepFile.absolutePath) continue
            if (runCatching { file.delete() }.getOrDefault(false)) deleted++
        }
        return deleted
    }
}

private const val BASE_TTS_STYLE = "请用自然、清晰的导航播报语气。"
private const val TURN_PRONUNCIATION_HINT = "注意转向词中的“转”字读第三声（zhuǎn）。"
private val TURN_ZHUAN_WORDS = listOf("左转", "右转", "转弯", "转向")

/**
 * Conservative exact-word lexicon for notorious polyphonic / rare Chinese place names (Plan 3A).
 * Strictly multi-character place names only so unrelated normal words are never affected.
 */
private val RARE_PLACE_PRONUNCIATION_HINTS: List<Pair<String, String>> = listOf(
    "甪直" to "“甪直”中的“甪”读第四声（lù）",
    "甪里" to "“甪里”中的“甪”读第四声（lù）",
    "浒墅关" to "“浒墅关”读作 xǔ shù guān",
    "六安" to "“六安”中的“六”读第四声（lù）",
    "六合" to "“六合”中的“六”读第四声（lù）",
    "番禺" to "“番禺”读作 pān yú",
    "莘庄" to "“莘庄”中的“莘”读第一声（xīn）",
    "台州" to "“台州”中的“台”读第一声（tāi）",
    "丽水" to "“丽水”中的“丽”读第二声（lí）",
    "亳州" to "“亳州”中的“亳”读第二声（bó）",
    "盱眙" to "“盱眙”读作 xū yí",
    "临沂" to "“临沂”中的“沂”读第二声（yí）",
    "蔚县" to "“蔚县”中的“蔚”读第四声（yù）",
    "大埔" to "“大埔”中的“埔”读第四声（bù）",
    "黄埔" to "“黄埔”中的“埔”读第三声（pǔ）",
    "洪洞" to "“洪洞”中的“洞”读第二声（tóng）",
    "曲阜" to "“曲阜”读作 qū fù",
    "蚌埠" to "“蚌埠”读作 bèng bù",
    "柘林" to "“柘林”中的“柘”读第四声（zhè）",
    "滆湖" to "“滆湖”中的“滆”读第二声（gé）",
)

private val TONE_MARKS: Map<Char, String> = mapOf(
    'a' to "āáǎà",
    'e' to "ēéěè",
    'i' to "īíǐì",
    'o' to "ōóǒò",
    'u' to "ūúǔù",
    'ü' to "ǖǘǚǜ",
)

/** Convert numbered pinyin (e.g. `lu4`, `chong2`, `lv4`) into tone-marked pinyin (`lù`, `chóng`, `lǜ`). */
internal fun formatNumberedPinyin(raw: String): String {
    val trimmed = raw.trim().lowercase()
    if (trimmed.isEmpty()) return ""
    val toneChar = trimmed.last()
    val tone = if (toneChar in '1'..'5') toneChar - '0' else 0
    val base = (if (tone > 0) trimmed.dropLast(1) else trimmed).replace('v', 'ü')
    if (tone !in 1..4) return base
    val markIdx = when {
        'a' in base -> base.indexOf('a')
        'e' in base -> base.indexOf('e')
        "ou" in base -> base.indexOf('o')
        else -> base.indexOfLast { it in TONE_MARKS }
    }
    if (markIdx < 0) return base
    val marked = TONE_MARKS[base[markIdx]]?.getOrNull(tone - 1) ?: return base
    return base.substring(0, markIdx) + marked + base.substring(markIdx + 1)
}

/**
 * Build the MiMo TTS `user` style instruction.
 *  - Appends explicit third-tone `zhuǎn` guidance for steering words (`左转/右转/转弯/转向`);
 *  - Appends exact-word pronunciation guidance for rare/polyphonic place names (e.g. `甪直`);
 *  - Appends pronunciation hints extracted from Baidu native `(pinyin)` annotations before stripping.
 */
internal fun ttsStyleInstruction(
    text: String,
    polyphonicHints: List<PolyphonicHint> = emptyList(),
): String {
    val sb = StringBuilder(BASE_TTS_STYLE)
    if (TURN_ZHUAN_WORDS.any { it in text }) {
        sb.append(TURN_PRONUNCIATION_HINT)
    }
    val coveredWords = HashSet<String>(2)
    for ((word, hint) in RARE_PLACE_PRONUNCIATION_HINTS) {
        if (word in text) {
            sb.append("注意").append(hint).append("。")
            coveredWords.add(word)
        }
    }
    for (hint in polyphonicHints) {
        if (hint.hanzi.isBlank() || hint.pinyin.isBlank()) continue
        if (coveredWords.any { hint.hanzi in it }) continue
        val marked = formatNumberedPinyin(hint.pinyin)
        if (marked.isNotEmpty()) {
            sb.append("注意“").append(hint.hanzi).append("”字读作").append(marked).append("。")
        }
    }
    return sb.toString()
}

/**
 * Navigation voice: phone talks directly to Xiaomi MiMo TTS (no gateway), with a strict
 * HTTP call timeout, post-synthesis staleness drop, and automatic fallback to Android's
 * offline [android.speech.tts.TextToSpeech] when MiMo times out, fails, or has no key.
 * An empty key never triggers a network request.
 */
class TtsPlayer(
    private val context: Context,
    private val apiKeyProvider: () -> String = { BuildConfig.MIMO_API_KEY },
    private val voiceProvider: () -> String = { VoiceConfig.MIMO_VOICE_DEFAULT },
) : NavSpeaker {
    private val client = OkHttpClient.Builder()
        .connectTimeout(TtsPlaybackPolicy.MIMO_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(TtsPlaybackPolicy.MIMO_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(TtsPlaybackPolicy.MIMO_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(TtsPlaybackPolicy.MIMO_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .eventListenerFactory {
            TtsHttpTimingListener { summary ->
                NavTrace.log("TTS", summary.formatLog())
            }
        }
        .build()
    private val playerLock = Any()
    private var player: MediaPlayer? = null
    private var activeFile: File? = null
    private val fileSeq = AtomicLong(0L)
    private val cacheCleaned = AtomicBoolean(false)
    @Volatile
    private var lastText: String? = null
    private var activeCompletion: CancellableContinuation<Boolean>? = null
    private var focusHeld: Boolean = false
    private val powerManager =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val audioAttrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
    )
        .setAudioAttributes(audioAttrs)
        .build()
    private val localFallback: LocalTtsFallback = AndroidLocalTtsFallback(
        context = context,
        audioAttrs = audioAttrs,
        audioManager = audioManager,
        focusRequest = focusRequest,
        onTrace = { NavTrace.log("TTS", it) },
    )

    private val callLock = Any()

    @Volatile
    private var activeCall: Call? = null

    /** Incremented by [stop]; a response from an older navigation must not play. */
    @Volatile
    private var generation = 0

    override suspend fun speak(text: String, enabled: Boolean) {
        if (!enabled || text.isBlank() || text == lastText) return
        withWakeLock {
            speakInternal(
                text = text,
                awaitCompletion = false,
                dedupeLastText = true,
                polyphonicHints = emptyList(),
            )
        }
    }

    override suspend fun speakAndWait(
        text: String,
        enabled: Boolean,
        polyphonicHints: List<PolyphonicHint>,
    ): Boolean {
        if (!enabled || text.isBlank()) return false
        return withWakeLock {
            speakInternal(
                text = text,
                awaitCompletion = true,
                dedupeLastText = false,
                polyphonicHints = polyphonicHints,
            )
        }
    }

    private suspend fun <T> withWakeLock(block: suspend () -> T): T {
        // Screen-off playback needs the CPU to finish the request and start audio.
        // MediaPlayer's wake mode then covers the playback tail (VA-F03).
        val wakeLock = powerManager
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Velora:nav-tts")
            ?.apply {
                setReferenceCounted(false)
                runCatching { acquire(30_000L) }
            }
        return try {
            block()
        } finally {
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
        }
    }

    private suspend fun speakInternal(
        text: String,
        awaitCompletion: Boolean,
        dedupeLastText: Boolean,
        polyphonicHints: List<PolyphonicHint>,
    ): Boolean {
        val gen = generation
        // Prewarm Android offline TTS in parallel so a MiMo timeout can fall back immediately.
        localFallback.prewarm()
        val startedAtMs = SystemClock.elapsedRealtime()
        val outcome = executeTtsWithFallback(
            text = text,
            awaitCompletion = awaitCompletion,
            clockMs = { SystemClock.elapsedRealtime() },
            isCanceled = { gen != generation },
            fetchMimo = {
                withContext(Dispatchers.IO) {
                    if (cacheCleaned.compareAndSet(false, true)) {
                        val keep = synchronized(playerLock) { activeFile }
                        TtsCacheCleaner.pruneOrphans(context.cacheDir, keepFile = keep)
                    }
                    if (gen != generation) return@withContext MimoFetchResult(failureReason = "canceled")
                    val result = fetchWavWithSingleRetry(text, gen, polyphonicHints, startedAtMs)
                    if (result.bytes != null) {
                        val rttMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                        NavTrace.log("TTS", "synth ok rttMs=$rttMs bytes=${result.bytes.size} len=${text.length}")
                    }
                    result
                }
            },
            playMimo = { bytes ->
                playMimoWav(
                    bytes = bytes,
                    text = text,
                    gen = gen,
                    startedAtMs = startedAtMs,
                    awaitCompletion = awaitCompletion,
                    dedupeLastText = dedupeLastText,
                )
            },
            fallbackLocal = { fallbackText, wait ->
                if (gen != generation) {
                    false
                } else {
                    val ok = localFallback.speakAndWait(fallbackText, awaitCompletion = wait)
                    if (ok && dedupeLastText) lastText = fallbackText
                    ok
                }
            },
            onTrace = { NavTrace.log("TTS", it) },
        )
        return outcome == TtsAttemptOutcome.PLAYED_MIMO || outcome == TtsAttemptOutcome.PLAYED_LOCAL
    }

    private suspend fun playMimoWav(
        bytes: ByteArray,
        text: String,
        gen: Int,
        startedAtMs: Long,
        awaitCompletion: Boolean,
        dedupeLastText: Boolean,
    ): Boolean {
        if (gen != generation) return false
        val seq = fileSeq.incrementAndGet()
        val file = File(context.cacheDir, TtsCacheCleaner.fileName(gen, seq))
        val prepared = withContext(Dispatchers.IO) {
            val written = runCatching {
                file.writeBytes(bytes)
                true
            }.onFailure {
                Log.w(TAG, "tts cache write failed: ${it.javaClass.simpleName}")
            }.getOrDefault(false)
            if (!written || gen != generation) {
                runCatching { file.delete() }
                return@withContext null
            }
            prepareMediaPlayerOffMain(file, gen)
        } ?: return false
        var handedOff = false
        return try {
            if (gen != generation) return false
            val ageMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
            if (TtsPlaybackPolicy.isStale(ageMs)) {
                NavTrace.log("TTS", "drop stale after=prepare ageMs=$ageMs len=${text.length}")
                return false
            }
            withContext(Dispatchers.Main) {
                if (gen != generation) return@withContext false
                if (!awaitCompletion) {
                    handedOff = true
                    val played = startPreparedPlayer(prepared, file, gen, onFinished = null)
                    if (played && dedupeLastText) lastText = text
                    return@withContext played
                }
                suspendCancellableCoroutine { cont ->
                    val prev = synchronized(playerLock) {
                        activeCompletion.also { activeCompletion = cont }
                    }
                    if (prev != null && prev.isActive) prev.resume(false)
                    handedOff = true
                    val started = startPreparedPlayer(prepared, file, gen) { ok ->
                        val target = synchronized(playerLock) {
                            if (activeCompletion === cont) {
                                activeCompletion = null
                                cont
                            } else null
                        }
                        if (target != null && target.isActive) target.resume(ok)
                    }
                    if (!started) {
                        val target = synchronized(playerLock) {
                            if (activeCompletion === cont) {
                                activeCompletion = null
                                cont
                            } else null
                        }
                        if (target != null && target.isActive) target.resume(false)
                    } else {
                        if (dedupeLastText) lastText = text
                        cont.invokeOnCancellation {
                            val (mpToRelease, fileToDelete, shouldAbandonFocus) = synchronized(playerLock) {
                                if (activeCompletion === cont) activeCompletion = null
                                if (player === prepared) {
                                    val mp = player.also { player = null }
                                    val f = activeFile.also { activeFile = null }
                                    val abandon = focusHeld.also { focusHeld = false }
                                    Triple(mp, f, abandon)
                                } else {
                                    Triple(null, null, false)
                                }
                            }
                            runCatching { mpToRelease?.stop() }
                            runCatching { mpToRelease?.release() }
                            runCatching { (fileToDelete ?: file).delete() }
                            if (shouldAbandonFocus) abandonNavAudioFocus()
                        }
                    }
                }
            }
        } finally {
            if (!handedOff) {
                releasePrepared(prepared, file)
            }
        }
    }

    /**
     * Construct and synchronously prepare MediaPlayer on Dispatchers.IO so file I/O and
     * MediaServer binder IPC never stall Compose frames on the Main thread.
     */
    private fun prepareMediaPlayerOffMain(file: File, gen: Int): MediaPlayer? {
        var mp: MediaPlayer? = null
        return runCatching {
            val created = MediaPlayer()
            mp = created
            created.setAudioAttributes(audioAttrs)
            created.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            created.setDataSource(file.absolutePath)
            created.prepare()
            if (gen != generation) {
                releasePrepared(created, file)
                null
            } else {
                created
            }
        }.getOrElse {
            releasePrepared(mp, file)
            Log.w(TAG, "tts prepare failed: ${it.message}")
            null
        }
    }

    private fun startPreparedPlayer(
        created: MediaPlayer,
        file: File,
        gen: Int,
        onFinished: ((Boolean) -> Unit)?,
    ): Boolean {
        return runCatching {
            val (oldPlayer, oldFile) = synchronized(playerLock) {
                if (gen != generation) {
                    releasePrepared(created, file)
                    return false
                }
                val mp = player.also { player = null }
                val f = activeFile.also { activeFile = null }
                mp to f
            }
            runCatching { oldPlayer?.stop() }
            runCatching { oldPlayer?.release() }
            if (oldFile != null && oldFile.absolutePath != file.absolutePath) {
                runCatching { oldFile.delete() }
            }
            created.setOnCompletionListener { finished ->
                val shouldAbandonFocus = synchronized(playerLock) {
                    if (player === finished) {
                        player = null
                        if (activeFile?.absolutePath == file.absolutePath) activeFile = null
                        focusHeld.also { focusHeld = false }
                    } else {
                        false
                    }
                }
                runCatching { finished.release() }
                runCatching { file.delete() }
                if (shouldAbandonFocus) abandonNavAudioFocus()
                NavTrace.log("TTS", "play done")
                onFinished?.invoke(true)
            }
            created.setOnErrorListener { failed, what, extra ->
                val shouldAbandonFocus = synchronized(playerLock) {
                    if (player === failed) {
                        player = null
                        if (activeFile?.absolutePath == file.absolutePath) activeFile = null
                        focusHeld.also { focusHeld = false }
                    } else {
                        false
                    }
                }
                runCatching { failed.release() }
                runCatching { file.delete() }
                if (shouldAbandonFocus) abandonNavAudioFocus()
                NavTrace.log("TTS", "play err what=$what extra=$extra")
                onFinished?.invoke(false)
                true
            }
            val (staleAfterRegister, needFocus) = synchronized(playerLock) {
                if (gen != generation) {
                    true to false
                } else {
                    player = created
                    activeFile = file
                    val acquireFocus = !focusHeld
                    focusHeld = true
                    false to acquireFocus
                }
            }
            if (staleAfterRegister) {
                releasePrepared(created, file)
                return false
            }
            if (needFocus) requestNavAudioFocus()
            created.start()
            NavTrace.log("TTS", "play start")
            true
        }.getOrElse {
            val shouldAbandonFocus = synchronized(playerLock) {
                if (player === created) {
                    player = null
                    if (activeFile?.absolutePath == file.absolutePath) activeFile = null
                    focusHeld.also { focusHeld = false }
                } else {
                    false
                }
            }
            if (shouldAbandonFocus) abandonNavAudioFocus()
            releasePrepared(created, file)
            Log.w(TAG, "tts playback failed: ${it.message}")
            NavTrace.log("TTS", "play failed=${it.javaClass.simpleName}: ${it.message}")
            false
        }
    }

    private fun requestNavAudioFocus() {
        runCatching { audioManager?.requestAudioFocus(focusRequest) }
    }

    private fun abandonNavAudioFocus() {
        runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
    }

    private fun releasePrepared(mp: MediaPlayer?, file: File?) {
        runCatching { mp?.release() }
        runCatching { file?.delete() }
    }

    /**
     * Bound to navigation end (VA-N08): cancel the in-flight HTTP call, stop and release
     * the player, clean up its temporary WAV file, and let the next session speak again.
     * Coroutine cancellation alone does not interrupt OkHttp's blocking execute().
     */
    override fun stop() {
        generation++
        val call = synchronized(callLock) {
            activeCall.also { activeCall = null }
        }
        runCatching { call?.cancel() }
        localFallback.stop()
        val (mpToRelease, fileToDelete, contToCancel, shouldAbandonFocus) = synchronized(playerLock) {
            val mp = player.also { player = null }
            val f = activeFile.also { activeFile = null }
            val cont = activeCompletion.also { activeCompletion = null }
            val abandon = focusHeld.also { focusHeld = false }
            StopReleaseState(mp, f, cont, abandon)
        }
        runCatching { mpToRelease?.stop() }
        runCatching { mpToRelease?.release() }
        runCatching { fileToDelete?.delete() }
        if (shouldAbandonFocus) abandonNavAudioFocus()
        lastText = null
        if (contToCancel != null && contToCancel.isActive) {
            contToCancel.resume(false)
        }
    }

    private data class StopReleaseState(
        val mp: MediaPlayer?,
        val file: File?,
        val cont: CancellableContinuation<Boolean>?,
        val abandonFocus: Boolean,
    )

    private fun fetchWavWithSingleRetry(
        text: String,
        gen: Int,
        polyphonicHints: List<PolyphonicHint>,
        startedAtMs: Long,
    ): MimoFetchResult {
        var lastReason = "mimo_failed"
        for (attempt in 1..2) {
            if (gen != generation) return MimoFetchResult(failureReason = "canceled")
            try {
                return directWav(text, gen, polyphonicHints)
            } catch (e: IOException) {
                if (gen != generation) return MimoFetchResult(failureReason = "canceled")
                val elapsedMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                lastReason = TtsPlaybackPolicy.classifyFailure(e)
                Log.w(TAG, "tts io failed attempt=$attempt elapsedMs=$elapsedMs: ${e.javaClass.simpleName}")
                NavTrace.log(
                    "TTS",
                    "request failed attempt=$attempt elapsedMs=$elapsedMs=${e.javaClass.simpleName}: ${e.message}",
                )
                if (TtsPlaybackPolicy.shouldRetryMimo(attempt, elapsedMs, e)) {
                    runCatching { Thread.sleep(IO_RETRY_DELAY_MS) }
                } else {
                    return MimoFetchResult(failureReason = lastReason)
                }
            } catch (t: Throwable) {
                lastReason = TtsPlaybackPolicy.classifyFailure(t)
                Log.w(TAG, "tts failed: ${t.javaClass.simpleName}")
                NavTrace.log("TTS", "request failed=${t.javaClass.simpleName}: ${t.message}")
                return MimoFetchResult(failureReason = lastReason)
            }
        }
        return MimoFetchResult(failureReason = lastReason)
    }

    private fun directWav(
        text: String,
        gen: Int,
        polyphonicHints: List<PolyphonicHint> = emptyList(),
    ): MimoFetchResult {
        val key = apiKeyProvider().trim()
        if (key.isBlank()) return MimoFetchResult(failureReason = "empty_key")
        if (text.length > 500) return MimoFetchResult(failureReason = "too_long")
        val voice = VoiceConfig.normalizeMimoVoice(voiceProvider())
        val body = JSONObject()
            .put("model", "mimo-v2.5-tts")
            .put(
                "messages",
                JSONArray()
                    // MiMo TTS: user = style instruction, assistant = text to speak.
                    .put(JSONObject().put("role", "user").put("content", ttsStyleInstruction(text, polyphonicHints)))
                    .put(JSONObject().put("role", "assistant").put("content", text)),
            )
            .put("audio", JSONObject().put("format", "wav").put("voice", voice))
            .toString()
            .toRequestBody(JSON)
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $key")
            .post(body)
            .build()
        val call = client.newCall(request)
        synchronized(callLock) {
            if (gen != generation) return MimoFetchResult(failureReason = "canceled")
            activeCall = call
        }
        try {
            return call.execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "tts upstream status=${response.code}")
                    NavTrace.log("TTS", "upstream status=${response.code}")
                    return MimoFetchResult(failureReason = "http_${response.code}")
                }
                val bodyText = response.body?.string()
                    ?: return MimoFetchResult(failureReason = "empty_body")
                val json = JSONObject(bodyText)
                val base64 = json.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optJSONObject("audio")
                    ?.optString("data")
                    .orEmpty()
                if (base64.isBlank()) return MimoFetchResult(failureReason = "empty_body")
                val decoded = Base64.decode(base64, Base64.DEFAULT)
                    .takeIf { it.isNotEmpty() && it.size <= 2_000_000 }
                    ?: return MimoFetchResult(failureReason = "invalid_wav")
                MimoFetchResult(bytes = decoded)
            }
        } finally {
            synchronized(callLock) {
                if (activeCall === call) activeCall = null
            }
        }
    }

    fun release() {
        stop()
        localFallback.release()
    }

    private companion object {
        const val TAG = "VeloraTts"
        const val ENDPOINT = "https://api.xiaomimimo.com/v1/chat/completions"
        const val IO_RETRY_DELAY_MS = 250L
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
