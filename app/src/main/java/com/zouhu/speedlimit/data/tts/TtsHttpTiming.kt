package com.zouhu.speedlimit.data.tts

import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy

/**
 * Redacted per-call HTTP timing summary for MiMo TTS requests.
 * Splits total latency into DNS / TCP / TLS / TTFB / body download plus connection reuse
 * and silent OkHttp retry count (`connects`), without logging API keys or spoken text.
 */
internal data class TtsHttpTimingSummary(
    val totalMs: Long,
    val dnsMs: Long,
    val tcpMs: Long,
    val tlsMs: Long,
    val ttfbMs: Long,
    val bodyMs: Long,
    val reused: Boolean,
    val connects: Int,
    val protocol: String,
    val status: String,
    val bodyBytes: Long,
    val requestId: String,
) {
    fun formatLog(): String =
        "http totalMs=$totalMs dnsMs=$dnsMs tcpMs=$tcpMs tlsMs=$tlsMs ttfbMs=$ttfbMs " +
            "bodyMs=$bodyMs reused=$reused connects=$connects proto=$protocol " +
            "status=$status bodyB=$bodyBytes reqId=$requestId"
}

/**
 * Per-call OkHttp [EventListener] that records phased network timings using a monotonic
 * nanosecond clock and emits one redacted `[TTS] http ...` summary line on call completion
 * or failure.
 */
internal class TtsHttpTimingListener(
    private val clockNanos: () -> Long = { System.nanoTime() },
    private val onSummary: (TtsHttpTimingSummary) -> Unit,
) : EventListener() {
    private var callStartNs: Long = 0L
    private var dnsStartNs: Long = 0L
    private var connectStartNs: Long = 0L
    private var tlsStartNs: Long = 0L
    private var requestDoneNs: Long = 0L
    private var responseHeadersStartNs: Long = 0L
    private var responseHeadersEndNs: Long = 0L
    private var responseBodyStartNs: Long = 0L

    private var dnsNs: Long = 0L
    private var tcpNs: Long = 0L
    private var tlsNs: Long = 0L
    private var ttfbNs: Long = 0L
    private var bodyNs: Long = 0L

    private var connects: Int = 0
    private var acquiredConnection: Boolean = false
    private var protocol: String = "-"
    private var status: String = "-"
    private var bodyBytes: Long = 0L
    private var requestId: String = "-"
    private var emitted: Boolean = false

    override fun callStart(call: Call) {
        callStartNs = clockNanos()
    }

    override fun dnsStart(call: Call, domainName: String) {
        dnsStartNs = clockNanos()
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
        if (dnsStartNs > 0L) {
            dnsNs += (clockNanos() - dnsStartNs).coerceAtLeast(0L)
            dnsStartNs = 0L
        }
    }

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        connects++
        connectStartNs = clockNanos()
        tlsStartNs = 0L
    }

    override fun secureConnectStart(call: Call) {
        val now = clockNanos()
        if (connectStartNs > 0L) {
            tcpNs += (now - connectStartNs).coerceAtLeast(0L)
            connectStartNs = 0L
        }
        tlsStartNs = now
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        if (tlsStartNs > 0L) {
            tlsNs += (clockNanos() - tlsStartNs).coerceAtLeast(0L)
            tlsStartNs = 0L
        }
    }

    override fun connectEnd(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
    ) {
        val now = clockNanos()
        if (connectStartNs > 0L) {
            tcpNs += (now - connectStartNs).coerceAtLeast(0L)
            connectStartNs = 0L
        }
        if (protocol != null) {
            this.protocol = protocol.toString()
        }
    }

    override fun connectFailed(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
        ioe: IOException,
    ) {
        val now = clockNanos()
        if (connectStartNs > 0L) {
            tcpNs += (now - connectStartNs).coerceAtLeast(0L)
            connectStartNs = 0L
        }
        if (tlsStartNs > 0L) {
            tlsNs += (now - tlsStartNs).coerceAtLeast(0L)
            tlsStartNs = 0L
        }
    }

    override fun connectionAcquired(call: Call, connection: Connection) {
        acquiredConnection = true
        if (protocol == "-") {
            protocol = connection.protocol().toString()
        }
    }

    override fun requestHeadersEnd(call: Call, request: okhttp3.Request) {
        requestDoneNs = clockNanos()
    }

    override fun requestBodyEnd(call: Call, byteCount: Long) {
        requestDoneNs = clockNanos()
    }

    override fun responseHeadersStart(call: Call) {
        val now = clockNanos()
        responseHeadersStartNs = now
        if (requestDoneNs > 0L) {
            ttfbNs = (now - requestDoneNs).coerceAtLeast(0L)
        }
    }

    override fun responseHeadersEnd(call: Call, response: Response) {
        val now = clockNanos()
        responseHeadersEndNs = now
        if (responseHeadersStartNs == 0L && requestDoneNs > 0L) {
            ttfbNs = (now - requestDoneNs).coerceAtLeast(0L)
        }
        status = response.code.toString()
        protocol = response.protocol.toString()
        requestId = sanitizeRequestId(response.header("X-Model-Request-Id"))
    }

    override fun responseBodyStart(call: Call) {
        responseBodyStartNs = clockNanos()
    }

    override fun responseBodyEnd(call: Call, byteCount: Long) {
        val now = clockNanos()
        bodyBytes = byteCount.coerceAtLeast(0L)
        val anchor = when {
            responseBodyStartNs > 0L -> responseBodyStartNs
            responseHeadersEndNs > 0L -> responseHeadersEndNs
            responseHeadersStartNs > 0L -> responseHeadersStartNs
            else -> 0L
        }
        if (anchor > 0L) {
            bodyNs = (now - anchor).coerceAtLeast(0L)
        }
    }

    override fun callEnd(call: Call) {
        emit(finalStatus = null)
    }

    override fun callFailed(call: Call, ioe: IOException) {
        emit(finalStatus = "err:${TtsPlaybackPolicy.classifyFailure(ioe)}")
    }

    override fun canceled(call: Call) {
        // callFailed will follow when execute() unwinds; keep status informative if emitted early.
        if (status == "-") status = "canceled"
    }

    private fun emit(finalStatus: String?) {
        if (emitted) return
        emitted = true
        val now = clockNanos()
        val totalNs = if (callStartNs > 0L) (now - callStartNs).coerceAtLeast(0L) else 0L
        if (dnsStartNs > 0L) dnsNs += (now - dnsStartNs).coerceAtLeast(0L)
        if (connectStartNs > 0L) tcpNs += (now - connectStartNs).coerceAtLeast(0L)
        if (tlsStartNs > 0L) tlsNs += (now - tlsStartNs).coerceAtLeast(0L)
        val resolvedStatus = when {
            finalStatus != null && status == "-" -> finalStatus
            finalStatus != null -> "$status/$finalStatus"
            else -> status
        }
        onSummary(
            TtsHttpTimingSummary(
                totalMs = totalNs / 1_000_000L,
                dnsMs = dnsNs / 1_000_000L,
                tcpMs = tcpNs / 1_000_000L,
                tlsMs = tlsNs / 1_000_000L,
                ttfbMs = ttfbNs / 1_000_000L,
                bodyMs = bodyNs / 1_000_000L,
                reused = connects == 0 && acquiredConnection,
                connects = connects,
                protocol = protocol,
                status = resolvedStatus,
                bodyBytes = bodyBytes,
                requestId = requestId,
            ),
        )
    }

    internal companion object {
        private val SAFE_REQ_ID = Regex("[^A-Za-z0-9._-]")

        fun sanitizeRequestId(raw: String?): String {
            val cleaned = raw?.trim()?.replace(SAFE_REQ_ID, "")?.take(40).orEmpty()
            return cleaned.ifEmpty { "-" }
        }
    }
}
