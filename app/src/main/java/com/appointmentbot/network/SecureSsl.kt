package com.appointmentbot.network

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
 * Builds OkHttp clients that keep full HTTPS validation (system roots + hostname checks)
 * while repairing **incomplete certificate chains** that many government servers send
 * (leaf only, missing intermediate). Browsers often auto-fetch intermediates via AIA;
 * plain OkHttp/Android does not — that yields:
 *   CertPathValidatorException: Trust anchor for certification path not found
 *
 * Security rules:
 * - Does NOT trust all certificates
 * - Does NOT skip hostname verification
 * - Still validates the completed path against the system trust store
 */
object SecureSsl {

    private const val TAG = "SecureSsl"

    fun systemTrustManager(): X509TrustManager {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /** TrustManager that retries validation after completing the chain via AIA CA Issuers. */
    fun chainRepairTrustManager(system: X509TrustManager = systemTrustManager()): X509TrustManager =
        object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                system.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                try {
                    system.checkServerTrusted(chain, authType)
                } catch (first: CertificateException) {
                    if (!isMissingTrustAnchor(first) || chain.isEmpty()) throw first
                    Log.w(TAG, "Incomplete chain / missing trust anchor — trying AIA intermediate fetch")
                    val completed = completeChainViaAia(chain)
                    if (completed.contentEquals(chain)) throw first
                    try {
                        system.checkServerTrusted(completed, authType)
                        Log.i(TAG, "Chain validated after AIA repair (${completed.size} certs)")
                    } catch (second: CertificateException) {
                        Log.e(TAG, "Still untrusted after AIA repair: ${second.message}")
                        throw CertificateException(
                            "SSL: گواهی سایت پس از تکمیل زنجیره هم معتبر نیست. ${second.message}",
                            second,
                        )
                    }
                }
            }
        }

    fun sslContext(trustManager: X509TrustManager = chainRepairTrustManager()): SSLContext {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf(trustManager), SecureRandom())
        return ctx
    }

    /** OkHttp client with secure chain-repair TLS. Hostname verification stays default. */
    fun okHttpBuilder(): OkHttpClient.Builder {
        val tm = chainRepairTrustManager()
        val ctx = sslContext(tm)
        return OkHttpClient.Builder()
            .sslSocketFactory(ctx.socketFactory, tm)
            // hostnameVerifier intentionally omitted → OkHttp default (strict)
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
    }

    fun describeSslError(t: Throwable): String {
        val root = generateSequence(t) { it.cause }.toList()
        val msg = root.joinToString(" → ") { it.javaClass.simpleName + ": " + (it.message ?: "") }
        return when {
            msg.contains("Trust anchor", ignoreCase = true) ||
                msg.contains("CertPathValidator", ignoreCase = true) ->
                "SSL Trust anchor: زنجیره گواهی ناقص یا ریشه اعتماد یافت نشد. $msg"
            msg.contains("SSLHandshake", ignoreCase = true) ->
                "SSL Handshake ناموفق: $msg"
            msg.contains("CertificateException", ignoreCase = true) ->
                "گواهی SSL نامعتبر: $msg"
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

    /**
     * Append intermediate certificates discovered via Authority Information Access
     * (CA Issuers), the same mechanism browsers use when the server omits intermediates.
     */
    private fun completeChainViaAia(chain: Array<X509Certificate>): Array<X509Certificate> {
        val out = chain.toMutableList()
        var current = out.last()
        repeat(4) {
            if (current.subjectX500Principal == current.issuerX500Principal) return@repeat
            // already have issuer in list?
            if (out.any { it.subjectX500Principal == current.issuerX500Principal }) return@repeat
            val url = aiaCaIssuersUrl(current) ?: return@repeat
            val next = downloadCertificate(url) ?: return@repeat
            // avoid loops
            if (out.any { it.encoded.contentEquals(next.encoded) }) return@repeat
            out.add(next)
            current = next
        }
        return out.toTypedArray()
    }

    private fun aiaCaIssuersUrl(cert: X509Certificate): String? {
        return try {
            // OID 1.3.6.1.5.5.7.1.1 = Authority Information Access
            val bytes = cert.getExtensionValue("1.3.6.1.5.5.7.1.1") ?: return null
            // extension is OCTET STRING wrapping the AIA sequence — crude scan for URI
            val asString = bytes.toString(Charsets.ISO_8859_1)
            // Prefer http CA Issuers links
            val http = Regex("https?://[^\\s\\x00-\\x1f\"<>]+" , RegexOption.IGNORE_CASE)
                .findAll(asString)
                .map { it.value.trimEnd('.', ',', ';') }
                .firstOrNull {
                    it.contains("ca", ignoreCase = true) ||
                        it.endsWith(".crt", ignoreCase = true) ||
                        it.endsWith(".cer", ignoreCase = true) ||
                        it.endsWith(".p7c", ignoreCase = true) ||
                        it.contains("certs", ignoreCase = true) ||
                        it.contains("aia", ignoreCase = true)
                }
            http ?: Regex("https?://[^\\s\\x00-\\x1f\"<>]+", RegexOption.IGNORE_CASE)
                .find(asString)?.value?.trimEnd('.', ',', ';')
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
                // try DER then PEM
                try {
                    cf.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
                } catch (_: Exception) {
                    cf.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
                }
            }.also { conn.disconnect() }
        } catch (e: Exception) {
            Log.w(TAG, "AIA download failed for $url: ${e.message}")
            null
        }
    }
}
