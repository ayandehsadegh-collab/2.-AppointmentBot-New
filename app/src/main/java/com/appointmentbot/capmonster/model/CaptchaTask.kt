package com.appointmentbot.capmonster.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URISyntaxException

/** Returns the lower-cased host of an http/https URL, or null when the URL is invalid. */
fun hostOf(url: String): String? = try {
    val uri = URI(url.trim())
    if (uri.scheme?.lowercase() in setOf("http", "https")) uri.host?.lowercase() else null
} catch (_: URISyntaxException) {
    null
}

private val HOST_REGEX =
    Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

/** Accepts either a bare host or a full URL and returns a normalized host, or null if invalid. */
fun normalizeHost(input: String): String? {
    val trimmed = input.trim().lowercase()
    if (trimmed.isEmpty()) return null
    val host = if ("://" in trimmed) hostOf(trimmed) else trimmed.trimEnd('/')
    return host?.takeIf { HOST_REGEX.matches(it) }
}

/** Optional customer proxy (docs: proxyType, proxyAddress, proxyPort, proxyLogin, proxyPassword). */
data class ProxyConfig(
    val type: String,
    val address: String,
    val port: Int,
    val login: String? = null,
    val password: String? = null,
) {
    fun validate(): List<String> = buildList {
        if (type.lowercase() !in ALLOWED_TYPES) add("نوع پراکسی نامعتبر است.")
        if (address.isBlank()) add("آدرس پراکسی خالی است.")
        if (isLocal(address.trim())) add("آدرس پراکسی نباید localhost باشد.")
        if (port !in 1..65535) add("پورت پراکسی باید بین ۱ تا ۶۵۵۳۵ باشد.")
        if ((login != null || password != null) && (login.orEmpty().contains('%') || password.orEmpty().contains('%'))) {
            add("نام کاربری یا رمز پراکسی نباید شامل کاراکتر % باشد.")
        }
    }

    override fun toString() = "ProxyConfig(type=$type, address=***, port=$port, credentials=***)"

    private fun isLocal(a: String): Boolean {
        val v = a.lowercase()
        return v == "localhost" || v == "::1" || v.startsWith("127.")
    }

    companion object {
        val ALLOWED_TYPES = setOf("http", "https", "socks4", "socks5")
    }
}

/** A captcha task that can be sent to createTask. */
sealed interface CaptchaTask {
    val typeName: String
    val websiteUrl: String
    val recommendedTimeoutMs: Long
    val websiteHost: String? get() = hostOf(websiteUrl)
    fun validate(): List<String>
    fun toJson(): JsonObject
}

/** Cloudflare Turnstile (docs recommended timeout ~80s). */
data class TurnstileTask(
    override val websiteUrl: String,
    val websiteKey: String,
    val userAgent: String? = null,
    val pageAction: String? = null,
    val data: String? = null,
    val proxy: ProxyConfig? = null,
) : CaptchaTask {
    override val typeName: String = if (proxy == null) "TurnstileTaskProxyless" else "TurnstileTask"
    override val recommendedTimeoutMs: Long = 80_000L

    override fun validate(): List<String> = buildList {
        if (hostOf(websiteUrl) == null) add("نشانی صفحه معتبر نیست (فقط http:// و https:// پشتیبانی می‌شود).")
        if (websiteKey.isBlank()) add("کلید سایت (websiteKey) خالی است.")
        proxy?.let { addAll(it.validate()) }
    }

    override fun toJson(): JsonObject = buildJsonObject {
        put("type", typeName)
        put("websiteURL", websiteUrl.trim())
        put("websiteKey", websiteKey.trim())
        userAgent?.takeIf { it.isNotBlank() }?.let { put("userAgent", it) }
        pageAction?.takeIf { it.isNotBlank() }?.let { put("pageAction", it) }
        data?.takeIf { it.isNotBlank() }?.let { put("data", it) }
        proxy?.let { p ->
            put("proxyType", p.type)
            put("proxyAddress", p.address.trim())
            put("proxyPort", p.port)
            p.login?.takeIf { it.isNotEmpty() }?.let { put("proxyLogin", it) }
            p.password?.takeIf { it.isNotEmpty() }?.let { put("proxyPassword", it) }
        }
    }

    override fun toString() =
        "TurnstileTask(websiteUrl=$websiteUrl, websiteKey=<hidden>, proxy=${proxy?.let { "set" }})"
}

/**
 * Google reCAPTCHA v2 (checkbox / invisible) — CapMonster type NoCaptchaTaskProxyless.
 * https://docs.capmonster.cloud/docs/captchas/recaptcha-v2-task/
 */
data class RecaptchaV2Task(
    override val websiteUrl: String,
    val websiteKey: String,
    val isInvisible: Boolean = false,
    val userAgent: String? = null,
    val proxy: ProxyConfig? = null,
) : CaptchaTask {
    override val typeName: String =
        if (proxy == null) "NoCaptchaTaskProxyless" else "NoCaptchaTask"
    override val recommendedTimeoutMs: Long = 120_000L

    override fun validate(): List<String> = buildList {
        if (hostOf(websiteUrl) == null) add("نشانی صفحه معتبر نیست.")
        if (websiteKey.isBlank()) add("کلید سایت (websiteKey) خالی است.")
        proxy?.let { addAll(it.validate()) }
    }

    override fun toJson(): JsonObject = buildJsonObject {
        put("type", typeName)
        put("websiteURL", websiteUrl.trim())
        put("websiteKey", websiteKey.trim())
        if (isInvisible) put("isInvisible", true)
        userAgent?.takeIf { it.isNotBlank() }?.let { put("userAgent", it) }
        proxy?.let { p ->
            put("proxyType", p.type)
            put("proxyAddress", p.address.trim())
            put("proxyPort", p.port)
            p.login?.takeIf { it.isNotEmpty() }?.let { put("proxyLogin", it) }
            p.password?.takeIf { it.isNotEmpty() }?.let { put("proxyPassword", it) }
        }
    }

    override fun toString() =
        "RecaptchaV2Task(websiteUrl=$websiteUrl, websiteKey=<hidden>, invisible=$isInvisible)"
}
