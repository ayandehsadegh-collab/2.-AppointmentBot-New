package com.appointmentbot.browser

enum class CaptchaFlowStatus {
    IDLE,
    SUBMITTING,
    WAITING_CAPTCHA,
    DETECTED,
    CONTACTING_SERVICE,
    WAITING_VALIDATION,
    CAPTCHA_OK,
    CAPTCHA_INVALID,
    NETWORK_ERROR,
    SEND_FAIL,
    SEND_OK,
}

fun CaptchaFlowStatus.labelFa(): String = when (this) {
    CaptchaFlowStatus.IDLE -> "آماده"
    CaptchaFlowStatus.SUBMITTING -> "SUBMIT در حال اجرا"
    CaptchaFlowStatus.WAITING_CAPTCHA -> "در انتظار ظاهر شدن CAPTCHA"
    CaptchaFlowStatus.DETECTED -> "CAPTCHA شناسایی شد"
    CaptchaFlowStatus.CONTACTING_SERVICE -> "در حال ارتباط با CapMonster"
    CaptchaFlowStatus.WAITING_VALIDATION -> "در انتظار اعتبارسنجی سرویس"
    CaptchaFlowStatus.CAPTCHA_OK -> "CAPTCHA تأیید شد (توکن دریافت شد)"
    CaptchaFlowStatus.CAPTCHA_INVALID -> "CAPTCHA نامعتبر / توکن خالی"
    CaptchaFlowStatus.NETWORK_ERROR -> "خطای ارتباط"
    CaptchaFlowStatus.SEND_FAIL -> "ارسال ناموفق"
    CaptchaFlowStatus.SEND_OK -> "ارسال موفق (کلیک Submit انجام شد)"
}
