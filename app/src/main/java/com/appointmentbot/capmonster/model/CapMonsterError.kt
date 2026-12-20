package com.appointmentbot.capmonster.model

/**
 * API codes come from https://docs.capmonster.cloud/docs/api/api-errors/ (read on 2026-12-20).
 * Entries without apiCodes are local (app-side) conditions.
 */
enum class CapMonsterError(
    val message: String,
    val apiCodes: List<String> = emptyList(),
    /** App-side pause before the next request after this error (0 = none). */
    val cooldownMs: Long = 0,
) {
    KEY_DOES_NOT_EXIST("کلید API نامعتبر است یا یافت نشد.", listOf("ERROR_KEY_DOES_NOT_EXIST")),
    PROXY_CREDENTIALS_INVALID_CHARACTER("نام کاربری یا رمز پراکسی کاراکتر نامعتبر (%) دارد.", listOf("ERROR_PROXY_CREDENTIALS_INVALID_CHARACTER")),
    ZERO_BALANCE("اعتبار حساب CapMonster کافی نیست.", listOf("ERROR_ZERO_BALANCE")),
    TOO_BIG_CAPTCHA_FILESIZE("حجم تصویر بیش از حد مجاز است.", listOf("ERROR_TOO_BIG_CAPTCHA_FILESIZE")),
    ZERO_CAPTCHA_FILESIZE("تصویر ارسالی بسیار کوچک یا نامعتبر است.", listOf("ERROR_ZERO_CAPTCHA_FILESIZE")),
    NO_SUCH_CAPTCHA_ID("شناسهٔ درخواست در سرور یافت نشد یا منقضی شده است.", listOf("ERROR_NO_SUCH_CAPCHA_ID", "WRONG_CAPTCHA_ID")),
    CAPTCHA_UNSOLVABLE("کپچا حل نشد. می‌توانید دوباره تلاش کنید.", listOf("ERROR_CAPTCHA_UNSOLVABLE")),
    CAPTCHA_NOT_READY("نتیجه هنوز آماده نیست.", listOf("CAPTCHA_NOT_READY")),
    IP_NOT_ALLOWED("درخواست از این IP با این کلید مجاز نیست؛ IP را در تنظیمات داشبورد CapMonster اضافه کنید.", listOf("ERROR_IP_NOT_ALLOWED")),
    IP_BANNED("IP موقتاً مسدود شده است؛ بعداً تلاش کنید.", listOf("ERROR_IP_BANNED"), cooldownMs = 10 * 60_000L),
    NO_SUCH_METHOD("نوع وظیفه (type) نامعتبر است.", listOf("ERROR_NO_SUCH_METHOD")),
    TOO_MUCH_REQUESTS("تعداد درخواست‌ها از حد مجاز گذشته است؛ کمی صبر کنید.", listOf("ERROR_TOO_MUCH_REQUESTS"), cooldownMs = 30_000L),
    DOMAIN_NOT_ALLOWED("حل کپچا برای این دامنه در CapMonster ممنوع است.", listOf("ERROR_DOMAIN_NOT_ALLOWED")),
    TOKEN_EXPIRED("توکن یا چالش منقضی شده است؛ مقدار جدید بگیرید.", listOf("ERROR_TOKEN_EXPIRED")),
    RECAPTCHA_INVALID_SITEKEY("کلید سایت (websiteKey) نامعتبر است.", listOf("ERROR_RECAPTCHA_INVALID_SITEKEY")),
    RECAPTCHA_INVALID_DOMAIN("دامنه با کلید سایت هم‌خوانی ندارد یا نشانی صفحه نامعتبر است.", listOf("ERROR_RECAPTCHA_INVALID_DOMAIN")),
    RECAPTCHA_TIMEOUT("زمان حل کپچا به پایان رسید؛ وظیفهٔ جدید بسازید.", listOf("ERROR_RECAPTCHA_TIMEOUT")),
    IP_BLOCKED("IP به دلیل درخواست‌های ناموفق زیاد مسدود شده است.", listOf("ERROR_IP_BLOCKED"), cooldownMs = 10 * 60_000L),
    PROXY_CONNECT_REFUSED("سرور پراکسی اتصال را رد کرد.", listOf("ERROR_PROXY_CONNECT_REFUSED")),
    PROXY_BANNED("پراکسی توسط سایت مقصد مسدود شده است.", listOf("ERROR_PROXY_BANNED")),
    PROXY_MISSING("پارامترهای پراکسی ناقص است.", listOf("ERROR_PROXY_MISSING")),
    PROXY_NOT_AUTHORISED("نام کاربری یا رمز پراکسی اشتباه است.", listOf("ERROR_PROXY_NOT_AUTHORISED")),
    PROXY_READ_TIMEOUT("پراکسی در زمان مقرر پاسخ نداد.", listOf("ERROR_PROXY_READ_TIMEOUT")),
    TASK_NOT_SUPPORTED("نوع وظیفه پشتیبانی نمی‌شود.", listOf("ERROR_TASK_NOT_SUPPORTED")),
    TASK_ABSENT("ساختار درخواست نامعتبر است (task وجود ندارد).", listOf("ERROR_TASK_ABSENT")),
    WRONG_USERAGENT("User-Agent منقضی یا نامعتبر است.", listOf("ERROR_WRONG_USERAGENT")),
    SERVICE_NOT_AVAILABLE("سرویس موقتاً در دسترس نیست؛ بعداً تلاش کنید.", listOf("ERROR_SERVICE_NOT_AVAILABLE")),
    INVALID_TASK("اطلاعات وظیفه نامعتبر یا منقضی است.", listOf("ERROR_INVALID_TASK")),

    // ---- app-side conditions ----
    UNKNOWN_API_ERROR("خطای ناشناخته از سرور CapMonster."),
    HTTP_ERROR("پاسخ HTTP نامعتبر از سرور."),
    NETWORK("خطای شبکه؛ اتصال اینترنت را بررسی کنید."),
    NETWORK_TIMEOUT("پاسخ از سرور در زمان مقرر دریافت نشد."),
    MALFORMED_RESPONSE("پاسخ سرور قابل خواندن نبود."),
    TIMEOUT("زمان انتظار برای نتیجه به پایان رسید."),
    NO_API_KEY("کلید API ذخیره نشده است."),
    DISABLED("اتصال CapMonster غیرفعال است."),
    SITE_NOT_AUTHORIZED("این سایت در فهرست «سایت‌های مجاز» نیست."),
    DUPLICATE_REQUEST("درخواست مشابهی برای همین پروفایل و سایت هم‌اکنون در حال اجراست."),
    COOLDOWN("به‌دلیل خطای قبلی، ارسال درخواست موقتاً متوقف شده است."),
    INVALID_PARAMS("پارامترهای درخواست نامعتبر است."),
    CANCELLED("درخواست لغو شد.");

    companion object {
        fun fromApiCode(code: String?): CapMonsterError =
            entries.firstOrNull { e -> code != null && code in e.apiCodes } ?: UNKNOWN_API_ERROR
    }
}
