package com.appointmentbot.ivsf

import android.content.Context
import org.json.JSONObject

/**
 * Persists per-applicant send outcome so we never blindly resubmit.
 * Matches the previous app behaviour shown in the screenshot (ivsf_state).
 */
class AntiDuplicateStore(context: Context) {
    private val prefs = context.getSharedPreferences("ivsf_state", Context.MODE_PRIVATE)

    data class Record(
        val applicantId: String,
        val status: String, // SUCCESS | FAILED | UNKNOWN | PENDING
        val httpCode: Int? = null,
        val ticket: String? = null,
        val message: String = "",
        val updatedAt: Long = System.currentTimeMillis(),
    )

    fun get(id: String): Record? {
        val raw = prefs.getString(key(id), null) ?: return null
        return try {
            val o = JSONObject(raw)
            Record(
                applicantId = id,
                status = o.optString("status", "UNKNOWN"),
                httpCode = o.optInt("httpCode").takeIf { o.has("httpCode") && it != 0 },
                ticket = o.optString("ticket").ifBlank { null },
                message = o.optString("message"),
                updatedAt = o.optLong("updatedAt", 0L),
            )
        } catch (_: Exception) {
            null
        }
    }

    fun put(record: Record) {
        val o = JSONObject()
            .put("status", record.status)
            .put("message", record.message)
            .put("updatedAt", record.updatedAt)
        record.httpCode?.let { o.put("httpCode", it) }
        record.ticket?.let { o.put("ticket", it) }
        prefs.edit().putString(key(record.applicantId), o.toString()).apply()
    }

    fun clear(id: String) {
        prefs.edit().remove(key(id)).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    /**
     * Returns a human message if automatic resend must be blocked.
     */
    fun blockReason(id: String): String? {
        val r = get(id) ?: return null
        return when (r.status.uppercase()) {
            "SUCCESS" -> "قبلاً موفق ثبت شده${r.ticket?.let { " (تیکت $it)" } ?: ""}. برای ارسال مجدد وضعیت را از حافظه پاک کنید."
            "UNKNOWN" ->
                "نتیجه اجرای قبلی نامشخص بوده است؛ برای جلوگیری از ثبت تکراری ارسال خودکار متوقف شد. " +
                    "ابتدا وضعیت را در سرور بررسی کنید و در صورت نیاز فایل وضعیت این شناسه را پاک کنید. " +
                    (r.message.ifBlank { "HTTP ${r.httpCode ?: "?"}" })
            else -> null
        }
    }

    private fun key(id: String) = "state_$id"
}
