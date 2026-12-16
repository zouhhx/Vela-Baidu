package com.zouhu.speedlimit.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactionTest {
    private val newAk = "5QQB" + "tTestAndroidAk9999"
    private val newServerAk = "ONEH" + "10TestServerAk9999"
    private val newSk = "sk-" + "testMimoSecret1234567890"
    private val newServerSk = "NEW_SERVER_SK_VALUE"

    @Test
    fun `query json bearer and known prefixes are redacted`() {
        val text = """
            https://api.map.baidu.com/x?ak=$newServerAk&sk=$newServerSk&token=TOKEN
            {"ak":"$newAk","sk":"$newServerSk"}
            Authorization: Bearer $newSk
        """.trimIndent()

        val safe = SecretRedaction.redact(text)

        assertFalse(safe.contains(newAk))
        assertFalse(safe.contains(newServerAk))
        assertFalse(safe.contains(newSk))
        assertFalse(safe.contains(newServerSk))
        assertFalse(safe.contains("TOKEN"))
        assertTrue(safe.contains("ak=***"))
        assertTrue(safe.contains("\"ak\":\"***\""))
        assertTrue(safe.contains("Bearer ***"))
    }

    @Test
    fun `mask never returns the full key`() {
        val masked = SecretRedaction.mask(newServerAk)
        assertFalse(masked.contains(newServerAk))
        assertTrue(masked.startsWith("ONEH"))
        assertTrue(masked.endsWith("99"))
        assertEquals("", SecretRedaction.mask(""))
        assertEquals("***", SecretRedaction.mask("short"))
    }

    @Test
    fun `blank messages stay blank`() {
        assertEquals("", SecretRedaction.redact(null))
        assertEquals("", SecretRedaction.redact("   "))
    }

    @Test
    fun `password secret fields and exact runtime secrets are scrubbed`() {
        val customAk = "ArbitraryRuntimeAkValue12345"
        val raw = """
            {"password":"p1","api_key":"k1","secret":"s1"}
            password=p2&api_key=k2
            raw echo: $customAk
        """.trimIndent()

        val safe = SecretRedaction.redactWithKnownSecrets(raw, listOf(customAk))
        assertFalse(safe.contains("p1"))
        assertFalse(safe.contains("p2"))
        assertFalse(safe.contains("k1"))
        assertFalse(safe.contains("k2"))
        assertFalse(safe.contains("s1"))
        assertFalse(safe.contains(customAk))
    }

    @Test
    fun `registered runtime secrets are scrubbed automatically by redact for persisted logs`() {
        val arbitraryAk = "RuntimePersistedSecret98765"
        try {
            SecretRedaction.registerKnownSecrets(listOf(arbitraryAk))
            val persisted = SecretRedaction.redact("upstream echoed $arbitraryAk without key label")
            assertFalse(persisted.contains(arbitraryAk))
            assertTrue(persisted.contains("***"))
        } finally {
            SecretRedaction.clearKnownSecretsForTest()
        }
    }
}
