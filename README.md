# AppointmentBot

اپلیکیشن اندروید مدیریت پروفایل‌ها و تکمیل فرم نوبت (رابط فارسی راست‌چین).

## فناوری‌ها
Kotlin · Jetpack Compose · Material 3 · Room + Keystore · WebView · CapMonster API · minSdk 26

## قابلیت‌های فعال

### پروفایل (هم‌تراز فرم واقعی سایت)
فیلدها مطابق name/id فرم HTML: name, surname, fathers_name, …, team, team2/3_detail, document_tazkira و …

- ساخت/ویرایش بخش‌بندی‌شده + Dropdown
- JSON v2 (+ مهاجرت v1)
- CSV سازگار با Excel (ورود/خروج)
- پیوست تذکره به profileId

### نگاشت فرم `ivsf_gsia`
نگاشت پیش‌فرض در اولین اجرا؛ قابل ویرایش در مدل SiteConfig

### مرورگر داخلی
- بارگذاری URL سایت
- پیش‌نمایش مقادیر پروفایل فعال (ماسک داده حساس)
- اعمال فیلدها روی فرم با name/id دقیق از نگاشت
- انتخاب فایل آپلود از مدرک پروفایل یا SAF
- CAPTCHA از طریق CapMonster (نه تأیید دستی)

### ارسال
پر کردن فیلدها در WebView؛ ارسال نهایی با دکمهٔ خود سایت و نشست/کوکی همان صفحه. جعل درخواست HTTP جداگانه انجام نمی‌شود.

## ساخت APK
Push به main یا Actions → Build Debug APK → Artifact `AppointmentBot-debug-apk`

## باقی‌مانده
- زمان‌بندی یادآوری
- XLSX باینری کامل (الان CSV معادل Excel است)
- UI ویرایش دستی تک‌تک نگاشت‌ها در تنظیمات

## امنیت
مخزن Public — رمز و مدرک واقعی commit نکنید.
