package com.appointmentbot.capmonster

import com.appointmentbot.capmonster.model.ProxyConfig
import com.appointmentbot.capmonster.model.TurnstileTask
import com.appointmentbot.capmonster.model.hostOf
import com.appointmentbot.capmonster.model.normalizeHost
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnstileTaskTest {
    private val valid = TurnstileTask("https://Example.com/page", "0x4AAAAAAABUYP0XeMJF0xoy")

    @Test fun validTaskHasNoProblems() = assertTrue(valid.validate().isEmpty())

    @Test fun jsonMatchesDocumentedShape() {
        val json = valid.toJson()
        assertEquals("TurnstileTaskProxyless", json["type"]!!.jsonPrimitive.content)
        assertEquals("https://Example.com/page", json["websiteURL"]!!.jsonPrimitive.content)
        assertEquals("0x4AAAAAAABUYP0XeMJF0xoy", json["websiteKey"]!!.jsonPrimitive.content)
        assertFalse(json.containsKey("proxyType"))
        assertFalse(json.containsKey("userAgent"))
    }

    @Test fun proxyFieldsAreSerializedWithDocumentedNames() {
        val t = valid.copy(proxy = ProxyConfig("socks5", "203.0.113.5", 1080, "u", "p"))
        assertTrue(t.validate().isEmpty())
        val json = t.toJson()
        assertEquals("TurnstileTask", json["type"]!!.jsonPrimitive.content)
        assertEquals("socks5", json["proxyType"]!!.jsonPrimitive.content)
        assertEquals("203.0.113.5", json["proxyAddress"]!!.jsonPrimitive.content)
        assertEquals(1080, json["proxyPort"]!!.jsonPrimitive.int)
        assertEquals("u", json["proxyLogin"]!!.jsonPrimitive.content)
        assertEquals("p", json["proxyPassword"]!!.jsonPrimitive.content)
    }

    @Test fun rejectsBadUrlAndBlankKey() {
        assertEquals(2, TurnstileTask("ftp://x.com", " ").validate().size)
        assertEquals(1, TurnstileTask("not a url", "key").validate().size)
    }

    @Test fun rejectsBadProxy() {
        assertEquals(1, valid.copy(proxy = ProxyConfig("ftp", "1.2.3.4", 80)).validate().size)
        assertEquals(1, valid.copy(proxy = ProxyConfig("http", "127.0.0.1", 80)).validate().size)
        assertEquals(1, valid.copy(proxy = ProxyConfig("http", "1.2.3.4", 0)).validate().size)
        assertEquals(1, valid.copy(proxy = ProxyConfig("http", "1.2.3.4", 80, "us%er", "p")).validate().size)
    }

    @Test fun toStringDoesNotLeakSecrets() {
        val t = valid.copy(proxy = ProxyConfig("http", "203.0.113.5", 80, "login", "pass"))
        val text = t.toString() + t.proxy.toString()
        assertFalse(text.contains("0x4AAAAAAABUYP0XeMJF0xoy"))
        assertFalse(text.contains("pass"))
        assertFalse(text.contains("203.0.113.5"))
    }

    @Test fun hostHelpers() {
        assertEquals("example.com", hostOf("https://Example.com/a?b=1"))
        assertNull(hostOf("ftp://example.com"))
        assertEquals("example.com", normalizeHost(" HTTPS://Example.com/path "))
        assertEquals("sub.example.com", normalizeHost("sub.example.com/"))
        assertNull(normalizeHost("localhost"))
        assertNull(normalizeHost("exa mple.com"))
        assertNull(normalizeHost(""))
    }
}
