package com.zouhu.speedlimit.data.settings

/**
 * Single place for secret masking/redaction. Never log a raw AK, SK, Bearer token
 * or a URL query parameter that carries one.
 */
object SecretRedaction {
    private val jsonField = Regex(
        "(\"(?:ak|sk|token|uid|key|api_?key|secret|password|passwd|authorization|mimo_?api_?key|horizon_?ak|horizon_?sk|baidu_?map_?ak)\"\\s*:\\s*\")[^\"]*(\")",
        RegexOption.IGNORE_CASE,
    )
    private val queryParam = Regex(
        "(?i)(\\b(?:ak|sk|key|api_?key|token|secret|password|passwd|authorization)=)[^&\\s,;\"']+",
    )
    private val bearer = Regex(
        "(?i)(\\bBearer\\s+)[A-Za-z0-9._~+/=-]+",
    )
    private val prefixedKey = Regex("(?:5QQB" + "t|ONEH" + "10)[A-Za-z0-9]+")
    private val mimoKey = Regex("\\bsk-[A-Za-z0-9_-]{8,}\\b")

    @Volatile
    private var registeredSecrets: Set<String> = emptySet()

    /**
     * Registers active runtime credentials (AK/SK/MiMo key) so every persisted or logged
     * [redact] call (including `NavTrace`, `CameraTrace`, and crash logs) scrubs exact secret
     * echoes in addition to pattern matching.
     */
    fun registerKnownSecrets(secrets: Collection<String>) {
        val cleaned = secrets.asSequence()
            .map { it.trim() }
            .filter { it.length >= 6 }
            .toSet()
        if (cleaned.isEmpty()) return
        synchronized(this) {
            registeredSecrets = registeredSecrets + cleaned
        }
    }

    internal fun clearKnownSecretsForTest() {
        synchronized(this) {
            registeredSecrets = emptySet()
        }
    }

    fun redact(text: String?): String {
        if (text.isNullOrBlank()) return ""
        var safe = jsonField.replace(text, "$1***$2")
        safe = queryParam.replace(safe, "$1***")
        safe = bearer.replace(safe, "$1***")
        safe = prefixedKey.replace(safe, "***")
        safe = mimoKey.replace(safe, "***")
        val known = registeredSecrets
        if (known.isNotEmpty()) {
            for (secret in known) {
                if (safe.contains(secret)) {
                    safe = safe.replace(secret, "***")
                }
            }
        }
        return safe
    }

    /**
     * Applies pattern redaction plus registered runtime secrets and any explicit [knownSecrets]
     * so an unexpected upstream error body echoing a raw key can never leak into exported logs.
     */
    fun redactWithKnownSecrets(text: String?, knownSecrets: Collection<String>): String {
        var safe = redact(text)
        if (safe.isEmpty()) return safe
        for (secret in knownSecrets) {
            val trimmed = secret.trim()
            if (trimmed.length >= 6 && safe.contains(trimmed)) {
                safe = safe.replace(trimmed, "***")
            }
        }
        return safe
    }

    /** UI-only display, e.g. ONE••••V4; empty means not configured. */
    fun mask(value: String?): String {
        val v = value.orEmpty()
        if (v.isBlank()) return ""
        if (v.length <= 8) return "***"
        return v.take(4) + "••••" + v.takeLast(2)
    }
}
