package com.zouhu.speedlimit.data.tts

/**
 * The speech sink used by the navigation voice path. Implemented by [TtsPlayer] in
 * production and by fakes in tests; kept separate so the voice trigger can live outside
 * the Activity (VA-F03).
 */
interface NavSpeaker {
    suspend fun speak(text: String, enabled: Boolean)

    /**
     * Synthesize and play [text], suspending until playback finishes or is stopped.
     * Used by navigation TTS queues so consecutive non-preempt prompts play in order.
     */
    suspend fun speakAndWait(
        text: String,
        enabled: Boolean,
        polyphonicHints: List<PolyphonicHint> = emptyList(),
    ): Boolean {
        speak(text, enabled)
        return enabled && text.isNotBlank()
    }

    fun stop()
}
