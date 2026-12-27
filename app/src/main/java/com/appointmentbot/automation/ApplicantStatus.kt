package com.appointmentbot.automation

/**
 * Real-event-driven status for each applicant.
 * Success is never inferred from token receipt alone.
 */
enum class ApplicantStatus(val labelFa: String) {
    READY("آماده شروع"),
    FILLING_FORM("در حال پر کردن فرم"),
    FORM_FILLED("فرم تکمیل شد"),
    WAITING_TARGET_TIME("منتظر ساعت هدف"),
    TARGET_TIME_REACHED("ساعت هدف فرا رسید"),
    SUBMITTING("در حال ارسال فرم"),
    WAITING_SITE("در انتظار پاسخ سایت"),
    CAPTCHA_NEEDED("در حال حل کپچا از طریق CapMonster"),
    CAPTCHA_WAITING("منتظر پاسخ CapMonster"),
    CAPTCHA_TOKEN_RECEIVED("توکن CAPTCHA دریافت شد"),
    CAPTCHA_SUBMITTED("توکن به سازوکار مجاز سایت ارائه شد"),
    CAPTCHA_SITE_PENDING("در انتظار تأیید CAPTCHA توسط سایت"),
    CAPTCHA_SITE_OK("CAPTCHA توسط سایت تأیید شد"),
    CAPTCHA_SITE_REJECTED("CAPTCHA توسط سایت رد شد"),
    SUCCESS_PAGE("صفحه موفقیت دریافت شد"),
    BOOKED("نوبت ثبت شد"),
    TICKET_RECEIVED("شماره تیکت دریافت شد"),
    ERROR_FORM("خطا در تکمیل فرم"),
    ERROR_UPLOAD("خطا در آپلود فایل"),
    ERROR_CAPTCHA("خطا در CAPTCHA"),
    ERROR_NETWORK("خطای ارتباط با سایت"),
    ERROR_SERVER("خطای سرور سایت"),
    SESSION_EXPIRED("نشست منقضی شده"),
    UNKNOWN_RESULT("نتیجه ارسال نامشخص"),
    STOPPED("عملیات متوقف شد"),
}

data class StatusEvent(
    val atMs: Long = System.currentTimeMillis(),
    val status: ApplicantStatus,
    val detail: String = "",
    val httpCode: Int? = null,
    val url: String? = null,
)

data class ApplicantRuntime(
    val profileId: String,
    val displayName: String,
    val status: ApplicantStatus = ApplicantStatus.READY,
    val events: List<StatusEvent> = emptyList(),
    val startedAtMs: Long? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val ticketNumber: String? = null,
    val lastHttpCode: Int? = null,
    val lastHtmlPath: String? = null,
    val expanded: Boolean = false,
) {
    fun withStatus(s: ApplicantStatus, detail: String = "", http: Int? = null, url: String? = null): ApplicantRuntime {
        val ev = StatusEvent(status = s, detail = detail, httpCode = http, url = url)
        return copy(
            status = s,
            events = events + ev,
            updatedAtMs = ev.atMs,
            startedAtMs = startedAtMs ?: ev.atMs,
            lastHttpCode = http ?: lastHttpCode,
        )
    }
}
