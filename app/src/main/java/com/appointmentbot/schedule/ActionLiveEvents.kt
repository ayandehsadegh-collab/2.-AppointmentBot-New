package com.appointmentbot.schedule

enum class RunMode { IMMEDIATE, SCHEDULED }

enum class ApplicantOutcome {
    SUCCESS,
    FAILED,
    PARTIAL,
    NO_HTML,
}

data class ActionLiveEvent(
    val atMs: Long = System.currentTimeMillis(),
    val profileId: String = "-",
    val profileName: String = "-",
    val stage: String,
    val detail: String = "",
    val isError: Boolean = false,
) {
    fun clock(): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = atMs }
        return "%02d:%02d:%02d".format(
            c.get(java.util.Calendar.HOUR_OF_DAY),
            c.get(java.util.Calendar.MINUTE),
            c.get(java.util.Calendar.SECOND),
        )
    }
}

data class ActionRunContext(
    val mode: RunMode,
    val scheduledLabel: String? = null,
    val eventSink: (ActionLiveEvent) -> Unit = {},
    val output: OutputStorage? = null,
)

/** Stage labels used by executor and UI (Persian, consistent). */
object ActionStages {
    const val WAITING_TIME = "در انتظار زمان اجرای Action"
    const val TIME_REACHED = "زمان اجرای Action فرا رسیده است"
    const val PREPARE = "در حال آماده‌سازی اطلاعات متقاضی"
    const val FILL_FORM = "در حال تکمیل فرم"
    const val CHECK_FORM = "در حال بررسی اطلاعات فرم"
    const val CLICK_SUBMIT = "در حال کلیک روی SUBMIT"
    const val CLICK_DONE = "کلیک روی SUBMIT انجام شد"
    const val WAIT_SITE = "در حال انتظار برای پاسخ سایت"
    const val DETECT_CAPTCHA = "در حال تشخیص نوع کپچا"
    const val WAIT_CAPTCHA = "در حال انتظار برای تکمیل مرحله کپچا"
    const val CHECK_RESULT = "در حال بررسی نتیجه ارسال"
    const val GET_HTML = "در حال دریافت خروجی HTML"
    const val SAVE_HTML = "در حال ذخیره فایل HTML"
    const val HTML_SAVED = "فایل HTML با موفقیت ذخیره شد"
    const val DONE_OK = "اجرای Action با موفقیت پایان یافت"
    const val DONE_ERR = "اجرای Action با خطا مواجه شد"
}
