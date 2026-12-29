package com.zouhu.speedlimit.data.tts

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException

class TtsHttpTimingTest {

    @Test
    fun `records dns, tcp, tls, ttfb, body and request id on fresh connection`() {
        var nowNs = 1_000_000_000L
        var captured: TtsHttpTimingSummary? = null
        val listener = TtsHttpTimingListener(clockNanos = { nowNs }) { captured = it }

        val client = OkHttpClient()
        val req = Request.Builder().url("https://api.xiaomimimo.com/v1/chat/completions").build()
        val call = client.newCall(req)
        val addr = InetSocketAddress.createUnresolved("api.xiaomimimo.com", 443)
        val resp = Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("X-Model-Request-Id", "req-abc-12345")
            .build()

        listener.callStart(call)
        nowNs += 15_000_000L
        listener.dnsStart(call, "api.xiaomimimo.com")
        nowNs += 25_000_000L
        listener.dnsEnd(call, "api.xiaomimimo.com", listOf(InetAddress.getLoopbackAddress()))
        listener.connectStart(call, addr, Proxy.NO_PROXY)
        nowNs += 40_000_000L
        listener.secureConnectStart(call)
        nowNs += 110_000_000L
        listener.secureConnectEnd(call, null)
        listener.connectEnd(call, addr, Proxy.NO_PROXY, Protocol.HTTP_1_1)
        listener.requestHeadersEnd(call, req)
        listener.requestBodyEnd(call, 256L)
        nowNs += 1_850_000_000L
        listener.responseHeadersStart(call)
        nowNs += 5_000_000L
        listener.responseHeadersEnd(call, resp)
        listener.responseBodyStart(call)
        nowNs += 180_000_000L
        listener.responseBodyEnd(call, 165_000L)
        listener.callEnd(call)

        val summary = requireNotNull(captured)
        assertEquals(25L, summary.dnsMs)
        assertEquals(40L, summary.tcpMs)
        assertEquals(110L, summary.tlsMs)
        assertEquals(1_850L, summary.ttfbMs)
        assertEquals(180L, summary.bodyMs)
        assertEquals(2_225L, summary.totalMs)
        assertFalse(summary.reused)
        assertEquals(1, summary.connects)
        assertEquals("http/1.1", summary.protocol)
        assertEquals("200", summary.status)
        assertEquals(165_000L, summary.bodyBytes)
        assertEquals("req-abc-12345", summary.requestId)
        assertTrue(summary.formatLog().startsWith("http totalMs=2225 dnsMs=25 tcpMs=40 tlsMs=110 ttfbMs=1850 bodyMs=180 "))
    }

    @Test
    fun `records silent reconnect attempts and timeout failure status cleanly`() {
        var nowNs = 1_000_000_000L
        var captured: TtsHttpTimingSummary? = null
        val listener = TtsHttpTimingListener(clockNanos = { nowNs }) { captured = it }

        val client = OkHttpClient()
        val req = Request.Builder().url("https://api.xiaomimimo.com/v1/chat/completions").build()
        val call = client.newCall(req)
        val addr = InetSocketAddress.createUnresolved("api.xiaomimimo.com", 443)

        listener.callStart(call)
        listener.connectStart(call, addr, Proxy.NO_PROXY)
        nowNs += 500_000_000L
        listener.connectFailed(call, addr, Proxy.NO_PROXY, null, IOException("refused"))
        listener.connectStart(call, addr, Proxy.NO_PROXY)
        nowNs += 100_000_000L
        listener.connectEnd(call, addr, Proxy.NO_PROXY, Protocol.HTTP_1_1)
        listener.requestBodyEnd(call, 128L)
        nowNs += 3_900_000_000L
        listener.callFailed(call, SocketTimeoutException("timeout"))

        val summary = requireNotNull(captured)
        assertEquals(2, summary.connects)
        assertEquals(600L, summary.tcpMs)
        assertEquals(4_500L, summary.totalMs)
        assertEquals("err:timeout", summary.status)
        assertEquals("-", summary.requestId)
    }

    @Test
    fun `integration with OkHttp MockWebServer detects pooled connection reuse on second call`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).addHeader("X-Model-Request-Id", "mimo-1").setBody("hello"))
        server.enqueue(MockResponse().setResponseCode(200).addHeader("X-Model-Request-Id", "mimo-2").setBody("world!"))
        server.start()
        try {
            val summaries = mutableListOf<TtsHttpTimingSummary>()
            val client = OkHttpClient.Builder()
                .eventListenerFactory { TtsHttpTimingListener { summaries.add(it) } }
                .build()

            repeat(2) {
                val req = Request.Builder().url(server.url("/v1/chat/completions")).build()
                client.newCall(req).execute().use { resp -> resp.body?.string() }
            }

            assertEquals(2, summaries.size)
            assertFalse(summaries[0].reused)
            assertEquals(1, summaries[0].connects)
            assertEquals("mimo-1", summaries[0].requestId)
            assertTrue(summaries[1].reused)
            assertEquals(0, summaries[1].connects)
            assertEquals("mimo-2", summaries[1].requestId)
            assertEquals(6L, summaries[1].bodyBytes)
        } finally {
            server.shutdown()
        }
    }
}
