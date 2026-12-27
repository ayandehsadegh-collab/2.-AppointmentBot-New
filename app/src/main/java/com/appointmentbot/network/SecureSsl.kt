package com.appointmentbot.network

import android.net.http.X509TrustManagerExtensions
import android.util.Log
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * HTTPS client that keeps system certificate validation and hostname checks.
 *
 * Android Network Security Config requires custom TrustManagers to expose the
 * hostname-aware method:
 *   checkServerTrusted(X509Certificate[], String, String)
 * Without it you get:
 *   "Domain specific configurations require that hostname aware
 *    checkServerTrusted(X509Certificate[], String, String) is used"
 *
 * Also repairs incomplete server chains via AIA (no TrustAll).
 */
object SecureSsl {

    private const val TAG = "SecureSsl"

    fun systemTrustManager(): X509TrustManager {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    fun chainRepairTrustManager(system: X509TrustManager = systemTrustManager()): X509TrustManager {
        val extensions = X509TrustManagerExtensions(system)
        return object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                system.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                try {
                    system.checkServerTrusted(chain, authType)
                } catch (first: CertificateException) {
                    if (!isMissingTrustAnchor(first) || chain.isEmpty()) throw first
                    val completed = completeChainViaAia(chain)
                    if (completed.contentEquals(chain)) throw first
                    system.checkServerTrusted(completed, authType)
                }
            }

            /**
             * Required by Android when Network Security Config is present.
             * Discovered via reflection by the platform; return type must be List.
             */
            @Suppress("unused")
            fun checkServerTrusted(
                chain: Array<X509Certificate>,
                authType: String,
                host: String,
            ): List<X509Certificate> {
                return try {
                    extensions.checkServerTrusted(chain, authType, host)
                } catch (first: CertificateException) {
                    if (!isMissingTrustAnchor(first) || chain.isEmpty()) throw first
                    Log.w(TAG, "AIA chain repair for host=$host")
                    val completed = completeChainViaAia(chain)
                    if (completed.contentEquals(chain)) throw first
                    extensions.checkServerTrusted(completed, authType, host)
                }
            }
        }
    }

    fun sslContext(trustManager: X509TrustManager = chainRepairTrustManager()): SSLContext {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf(trustManager), SecureRandom())
        return ctx
    }

    fun okHttpBuilder(): OkHttpClient.Builder {
        val tm = chainRepairTrustManager()
        val ctx = sslContext(tm)
        return OkHttpClient.Builder()
            .sslSocketFactory(ctx.socketFactory, tm)
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
    }

    /** Platform-default TLS (no custom TrustManager). Prefer when custom TM is not needed. */
    fun defaultOkHttpBuilder(): OkHttpClient.Builder =
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)

    fun describeSslError(t: Throwable): String {
        val root = generateSequence(t) { it.cause }.toList()
        val msg = root.joinToString(" → ") { it.javaClass.simpleName + ": " + (it.message ?: "") }
        return when {
            msg.contains("hostname aware", ignoreCase = true) ->
                "SSL: TrustManager بدون hostname — اصلاح شده در نسخه جدید. $msg"
            msg.contains("Trust anchor", ignoreCase = true) ||
                msg.contains("CertPathValidator", ignoreCase = true) ->
                "SSL Trust anchor: زنجیره گواهی ناقص. $msg"
            msg.contains("SSLHandshake", ignoreCase = true) ->
                "SSL Handshake ناموفق: $msg"
            else -> msg
        }
    }

    private fun isMissingTrustAnchor(e: CertificateException): Boolean {
        var c: Throwable? = e
        while (c != null) {
            if (c is CertPathValidatorException) return true
            val m = c.message.orEmpty()
            if (m.contains("Trust anchor", ignoreCase = true)) return true
            if (m.contains("Certification path", ignoreCase = true)) return true
            c = c.cause
        }
        return false
    }

    private fun completeChainViaAia(chain: Array<X509Certificate>): Array<X509Certificate> {
        val out = chain.toMutableList()
        var current = out.last()
        repeat(4) {
            if (current.subjectX500Principal == current.issuerX500Principal) return@repeat
            if (out.any { it.subjectX500Principal == current.issuerX500Principal }) return@repeat
            val url = aiaCaIssuersUrl(current) ?: return@repeat
            val next = downloadCertificate(url) ?: return@repeat
            if (out.any { it.encoded.contentEquals(next.encoded) }) return@repeat
            out.add(next)
            current = next
        }
        return out.toTypedArray()
    }

    private fun aiaCaIssuersUrl(cert: X509Certificate): String? {
        return try {
            val bytes = cert.getExtensionValue("1.3.6.1.5.5.7.1.1") ?: return null
            val asString = bytes.toString(Charsets.ISO_8859_1)
            Regex("https?://[^\\s\\x00-\\x1f\"<>]+", RegexOption.IGNORE_CASE)
                .findAll(asString)
                .map { it.value.trimEnd('.', ',', ';') }
                .firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadCertificate(url: String): X509Certificate? {
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AppointmentBot-AIA/1.0")
            }
            conn.inputStream.use { input ->
                val bytes = input.readBytes()
                val cf = CertificateFactory.getInstance("X.509")
                cf.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
            }.also { conn.disconnect() }
        } catch (e: Exception) {
            Log.w(TAG, "AIA download failed for $url: ${e.message}")
            null
        }
    }
}
