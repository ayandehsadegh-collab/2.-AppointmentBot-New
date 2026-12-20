# AppointmentBot

اپلیکیشن اندروید مدیریت پروفایل‌ها و پیگیری نوبت‌ها (رابط فارسی راست‌چین).

## فناوری‌ها
- Kotlin · Jetpack Compose · Material 3
- Room + Android Keystore
- Retrofit / CapMonster API
- حداقل Android 8.0 (API 26)

## مدل پروفایل (هم‌تراز فرم واقعی سایت)

فیلدها مطابق `name` / `id` فرم HTML سایت IVSF/GSIA هستند، از جمله:

`name`, `surname`, `fathers_name`, `grandfathers_name`, `mothers_name`, `date_of_birth`, `gender`, `occupation`, `religion`, `country`, `province`, `city`, `duration_of_residence_abroad`, `last_return_date_to_afghanistan`, `current_residenced`, `Number_of_children`, `Ch_names`, `marital_status`, `mother_tongue`, `thumbprint`, `phone_number`, `email_address`, `post_address`, `team`, `team2_detail`, `team3_detail`, `foreign_document_number`, `document_tazkira`

### JSON
- **نسخه 2** با `siteId: "ivsf_gsia"`
- Import نسخه 1 (فیلدهای قدیمی firstName/…) با مهاجرت خودکار پشتیبانی می‌شود
- پیش‌نمایش، تشخیص تکراری، سیاست رد / جایگزینی / ادغام

### نگاشت فرم
- نگاشت پیش‌فرض `ivsf_gsia` در اولین اجرا در دیتابیس ذخیره می‌شود
- قابل ویرایش / Export / Import از طریق مدل `SiteConfig` + `FieldMapping`
- پر کردن فرم فقط از طریق name/id تعریف‌شده؛ بدون selector مبهم

### UI پروفایل
بخش‌ها: شخصی · تولد · سکونت · خانواده · ارتباط · محل ثبت‌نام (team2 زاهدان / team3 مشهد) · سفارشی  
Dropdown برای جنسیت، شغل، تأهل، محل ثبت‌نام

### مدارک
نوع استاندارد `document_tazkira` به `profileId` متصل است (جدول `profile_documents`)

### CapMonster
حل CAPTCHA از طریق API (نه دستی)

## ساخت APK
Push به `main` یا **Actions → Build Debug APK → Run workflow** → Artifact `AppointmentBot-debug-apk`

## باقی‌مانده
- Import/Export کامل Excel (XLSX)
- UI انتخاب فایل مدرک + پیش‌نمایش
- WebView + اعمال نگاشت روی فرم + پیش‌نمایش قبل از ارسال
- زمان‌بندی

## امنیت
مخزن Public است. رمز، توکن و مدارک واقعی را commit نکنید. ارسال فقط در جریان مجاز سایت.
