package com.appointmentbot.automation

import android.content.Context
import android.net.Uri
import com.appointmentbot.capmonster.data.CapMonsterRepository
import com.appointmentbot.capmonster.model.RecaptchaV2Task
import com.appointmentbot.capmonster.model.RequestContext
import com.appointmentbot.capmonster.model.SolveOutcome
import com.appointmentbot.capmonster.model.TurnstileTask
import com.appointmentbot.network.SecureSsl
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.ProfileRepository
import com.appointmentbot.schedule.OutputStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap

data class EngineResult(
    val runtime: ApplicantRuntime,
    val responseBody: String?,
    val contentType: String?,
    val finalUrl: String?,
    val httpCode: Int?,
)

/**
 * Headless HTTP automation for the appointment form.
 * HTTPS via SecureSsl (system trust + AIA intermediate repair; no TrustAll).
 */
class BackgroundFormEngine(
    private val context: Context,
    private val profiles: ProfileRepository,
    private val capMonster: CapMonsterRepository,
    private val output: OutputStorage?,
) {
    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

    private val client = SecureSsl.okHttpBuilder()
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val key = url.host
                val list = cookieStore.getOrPut(key) { mutableListOf() }
                synchronized(list) {
                    cookies.forEach { c ->
                        list.removeAll { it.name == c.name }
                        list.add(c)
                    }
                }
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val list = cookieStore[url.host] ?: return emptyList()
                synchronized(list) { return list.toList() }
            }
        })
        .build()

    companion object {
        const val FORM_URL = "https://ivsf.gsia.gov.af/appointment_form"
        private val UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }

    suspend fun prepareFormOnly(
        profile: Profile,
        sharedTazkiraUri: Uri?,
        onStatus: (ApplicantRuntime) -> Unit,
    ): ApplicantRuntime = withContext(Dispatchers.IO) {
        var rt = ApplicantRuntime(profile.id, profile.displayName)
            .withStatus(ApplicantStatus.FILLING_FORM, "آماده‌سازی فیلدها")
        onStatus(rt)
        val values = buildFormValues(profile)
        val dob = values["date_of_birth"]
        if (dob.isNullOrBlank() || BirthDateFormat.toSiteFormat(dob) == null) {
            rt = rt.withStatus(ApplicantStatus.ERROR_FORM, "تاریخ تولد نامعتبر؛ قالب لازم: yy/mm/dd")
            onStatus(rt)
            return@withContext rt
        }
        rt = rt.withStatus(ApplicantStatus.FORM_FILLED, "فیلدها آماده ارسال (بدون Submit)")
        onStatus(rt)
        rt
    }

    suspend fun runSubmit(
        profile: Profile,
        sharedTazkiraUri: Uri?,
        onStatus: (ApplicantRuntime) -> Unit,
        stopped: () -> Boolean,
    ): EngineResult = withContext(Dispatchers.IO) {
        var rt = ApplicantRuntime(profile.id, profile.displayName)
            .withStatus(ApplicantStatus.FILLING_FORM)
        onStatus(rt)
        if (stopped()) {
            rt = rt.withStatus(ApplicantStatus.STOPPED)
            onStatus(rt)
            return@withContext EngineResult(rt, null, null, null, null)
        }

        val values = buildFormValues(profile)
        val dobSite = BirthDateFormat.toSiteFormat(values["date_of_birth"])
        if (dobSite == null) {
            rt = rt.withStatus(ApplicantStatus.ERROR_FORM, "تاریخ تولد باید yy/mm/dd باشد")
            onStatus(rt)
            return@withContext EngineResult(rt, null, null, null, null)
        }
        val mutable = values.toMutableMap()
        mutable["date_of_birth"] = dobSite

        rt = rt.withStatus(ApplicantStatus.WAITING_SITE, "دریافت صفحه فرم")
        onStatus(rt)
        val getReq = Request.Builder()
            .url(FORM_URL)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "fa-AF,fa;q=0.9,en;q=0.8")
            .get()
            .build()
        val getResp = try {
            client.newCall(getReq).execute()
        } catch (e: Exception) {
            rt = rt.withStatus(ApplicantStatus.ERROR_NETWORK, SecureSsl.describeSslError(e))
            onStatus(rt)
            return@withContext EngineResult(rt, null, null, null, null)
        }
        val getBody = getResp.body?.string().orEmpty()
        val getCode = getResp.code
        saveResponseHtml(profile, "01_form_page", getBody, getCode, getResp.header("Content-Type"))
        if (!getResp.isSuccessful) {
            rt = rt.withStatus(ApplicantStatus.ERROR_SERVER, "GET HTTP $getCode", getCode, FORM_URL)
            onStatus(rt)
            return@withContext EngineResult(rt, getBody, getResp.header("Content-Type"), FORM_URL, getCode)
        }

        extractHiddenInputs(getBody).forEach { (k, v) ->
            if (!mutable.containsKey(k) || mutable[k].isNullOrBlank()) mutable[k] = v
        }

        rt = rt.withStatus(ApplicantStatus.FORM_FILLED, "فیلدها + کوکی نشست")
        onStatus(rt)
        if (stopped()) {
            rt = rt.withStatus(ApplicantStatus.STOPPED)
            onStatus(rt)
            return@withContext EngineResult(rt, getBody, null, FORM_URL, getCode)
        }

        rt = rt.withStatus(ApplicantStatus.SUBMITTING, "ارسال multipart")
        onStatus(rt)

        val postResult = try {
            postMultipart(mutable, sharedTazkiraUri)
        } catch (e: Exception) {
            rt = rt.withStatus(ApplicantStatus.ERROR_NETWORK, SecureSsl.describeSslError(e))
            onStatus(rt)
            return@withContext EngineResult(rt, null, null, null, null)
        }
        var body = postResult.body
        var code = postResult.code
        var finalUrl = postResult.url
        var ctype = postResult.contentType

        saveResponseHtml(profile, "02_after_submit", body, code, ctype)
        rt = rt.withStatus(ApplicantStatus.WAITING_SITE, "پاسخ HTTP $code", code, finalUrl)
        onStatus(rt)

        val sitekey = extractSiteKey(body)
        if (sitekey != null && capMonster.settings.value.enabled && capMonster.hasApiKey()) {
            rt = rt.withStatus(ApplicantStatus.CAPTCHA_NEEDED, "sitekey یافت شد")
            onStatus(rt)
            capMonster.authorizeHost("ivsf.gsia.gov.af")
            rt = rt.withStatus(ApplicantStatus.CAPTCHA_WAITING)
            onStatus(rt)
            val pageUrl = finalUrl?.takeIf { it.startsWith("http") } ?: FORM_URL
            val isTurnstile = body.contains("turnstile", ignoreCase = true) ||
                body.contains("challenges.cloudflare.com", ignoreCase = true)
            val task = if (isTurnstile) TurnstileTask(pageUrl, sitekey)
            else RecaptchaV2Task(pageUrl, sitekey, isInvisible = body.contains("invisible", ignoreCase = true))
            val ctx = RequestContext(profile.id, "bg-${profile.id}-${System.currentTimeMillis()}")
            when (val out = capMonster.solve(ctx, task)) {
                is SolveOutcome.Success -> {
                    val token = out.token
                    if (token.isNullOrBlank()) {
                        rt = rt.withStatus(ApplicantStatus.ERROR_CAPTCHA, "توکن خالی از CapMonster")
                        onStatus(rt)
                    } else {
                        rt = rt.withStatus(ApplicantStatus.CAPTCHA_TOKEN_RECEIVED, "len=${token.length}")
                        onStatus(rt)
                        mutable["g-recaptcha-response"] = token
                        mutable["cf-turnstile-response"] = token
                        rt = rt.withStatus(ApplicantStatus.CAPTCHA_SUBMITTED, "ارسال مجدد با توکن")
                        onStatus(rt)
                        try {
                            val again = postMultipart(mutable, sharedTazkiraUri)
                            body = again.body
                            code = again.code
                            finalUrl = again.url
                            ctype = again.contentType
                            saveResponseHtml(profile, "03_after_captcha", body, code, ctype)
                            rt = rt.withStatus(ApplicantStatus.CAPTCHA_SITE_PENDING, "HTTP $code", code, finalUrl)
                            onStatus(rt)
                            if (looksLikeCaptchaReject(body)) {
                                rt = rt.withStatus(ApplicantStatus.CAPTCHA_SITE_REJECTED, "پاسخ سایت")
                                onStatus(rt)
                            } else if (looksLikeSuccess(body, finalUrl)) {
                                rt = rt.withStatus(ApplicantStatus.CAPTCHA_SITE_OK)
                                onStatus(rt)
                            }
                        } catch (e: Exception) {
                            rt = rt.withStatus(ApplicantStatus.ERROR_NETWORK, SecureSsl.describeSslError(e))
                            onStatus(rt)
                        }
                    }
                }
                is SolveOutcome.Failure -> {
                    rt = rt.withStatus(ApplicantStatus.ERROR_CAPTCHA, out.message)
                    onStatus(rt)
                }
            }
        }

        val ticket = extractTicket(body)
        rt = when {
            code != null && code >= 500 -> rt.withStatus(ApplicantStatus.ERROR_SERVER, "HTTP $code", code, finalUrl)
            code == 401 || code == 403 -> rt.withStatus(ApplicantStatus.SESSION_EXPIRED, "HTTP $code", code, finalUrl)
            looksLikeSuccess(body, finalUrl) && !ticket.isNullOrBlank() ->
                rt.withStatus(ApplicantStatus.TICKET_RECEIVED, "تیکت=$ticket", code, finalUrl)
                    .copy(ticketNumber = ticket)
            looksLikeSuccess(body, finalUrl) ->
                rt.withStatus(ApplicantStatus.BOOKED, "صفحه موفقیت بدون شماره تیکت صریح", code, finalUrl)
            looksLikeValidationError(body) ->
                rt.withStatus(ApplicantStatus.ERROR_FORM, "خطای اعتبارسنجی در پاسخ سایت", code, finalUrl)
            code != null && code in 200..399 ->
                rt.withStatus(ApplicantStatus.UNKNOWN_RESULT, "پاسخ مبهم HTTP $code", code, finalUrl)
            else ->
                rt.withStatus(ApplicantStatus.ERROR_NETWORK, "بدون پاسخ معتبر", code, finalUrl)
        }
        if (rt.status == ApplicantStatus.TICKET_RECEIVED || rt.status == ApplicantStatus.BOOKED) {
            if (finalUrl?.contains("success", ignoreCase = true) == true) {
                rt = rt.withStatus(ApplicantStatus.SUCCESS_PAGE, finalUrl ?: "", code, finalUrl)
                rt = if (!ticket.isNullOrBlank())
                    rt.withStatus(ApplicantStatus.TICKET_RECEIVED, ticket, code, finalUrl).copy(ticketNumber = ticket)
                else rt.withStatus(ApplicantStatus.BOOKED, "success بدون تیکت", code, finalUrl)
            }
        }
        onStatus(rt)
        EngineResult(rt, body, ctype, finalUrl, code)
    }

    private fun buildFormValues(profile: Profile): Map<String, String> {
        val profileKeyed = profiles.profileFieldValues(profile)
        val base = linkedMapOf<String, String>()
        val keyToHtml = mapOf(
            "name" to "name",
            "surname" to "surname",
            "fathersName" to "fathers_name",
            "grandfathersName" to "grandfathers_name",
            "mothersName" to "mothers_name",
            "dateOfBirth" to "date_of_birth",
            "gender" to "gender",
            "occupation" to "occupation",
            "religion" to "religion",
            "country" to "country",
            "province" to "province",
            "city" to "city",
            "durationOfResidenceAbroad" to "duration_of_residence_abroad",
            "lastReturnDateToAfghanistan" to "last_return_date_to_afghanistan",
            "currentResidenced" to "current_residenced",
            "numberOfChildren" to "Number_of_children",
            "chNames" to "Ch_names",
            "maritalStatus" to "marital_status",
            "motherTongue" to "mother_tongue",
            "thumbprint" to "thumbprint",
            "phoneNumber" to "phone_number",
            "emailAddress" to "email_address",
            "postAddress" to "post_address",
            "team" to "team",
            "team2Detail" to "team2_detail",
            "team3Detail" to "team3_detail",
            "foreignDocumentNumber" to "foreign_document_number",
        )
        profileKeyed.forEach { (k, v) ->
            val html = keyToHtml[k] ?: k
            if (v.isNotBlank()) base[html] = v
        }
        BirthDateFormat.toSiteFormat(base["date_of_birth"] ?: profile.dateOfBirth)?.let {
            base["date_of_birth"] = it
        }
        return base
    }

    private data class PostResult(val body: String, val code: Int, val url: String?, val contentType: String?)

    private fun postMultipart(
        fields: Map<String, String>,
        tazkira: Uri?,
    ): PostResult {
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
        fields.forEach { (k, v) ->
            if (k == "document_tazkira") return@forEach
            mb.addFormDataPart(k, v)
        }
        if (tazkira != null) {
            try {
                val bytes = context.contentResolver.openInputStream(tazkira)?.use { it.readBytes() }
                val name = tazkira.lastPathSegment?.substringAfterLast('/') ?: "tazkira.jpg"
                val mime = context.contentResolver.getType(tazkira) ?: "image/jpeg"
                if (bytes != null) {
                    mb.addFormDataPart(
                        "document_tazkira",
                        name,
                        bytes.toRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
            } catch (_: Exception) {
            }
        }
        val req = Request.Builder()
            .url(FORM_URL)
            .header("User-Agent", UA)
            .header("Referer", FORM_URL)
            .header("Origin", "https://ivsf.gsia.gov.af")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .post(mb.build())
            .build()
        client.newCall(req).execute().use { resp ->
            return PostResult(
                body = resp.body?.string().orEmpty(),
                code = resp.code,
                url = resp.request.url.toString(),
                contentType = resp.header("Content-Type"),
            )
        }
    }

    private fun saveResponseHtml(
        profile: Profile,
        stage: String,
        body: String,
        code: Int?,
        contentType: String?,
    ) {
        val out = output ?: return
        if (body.isBlank()) return
        val isJson = contentType?.contains("json", true) == true || body.trimStart().startsWith("{")
        val name = if (isJson) "${stage}.json" else "${stage}.html"
        try {
            runBlocking {
                out.savePageSnapshot(profile.id, profile.displayName, name, body)
                out.appendLogLine(
                    profile.id,
                    profile.displayName,
                    "HTTP $code ذخیره پاسخ: $name (${body.length} chars)",
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun extractHiddenInputs(html: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val re = Regex(
            """<input[^>]*type\\s*=\\s*[\"']hidden[\"'][^>]*>""",
            RegexOption.IGNORE_CASE,
        )
        val nameRe = Regex("""name\\s*=\\s*[\"']([^\"']+)[\"']""", RegexOption.IGNORE_CASE)
        val valRe = Regex("""value\\s*=\\s*[\"']([^\"']*)[\"']""", RegexOption.IGNORE_CASE)
        re.findAll(html).forEach { m ->
            val tag = m.value
            val n = nameRe.find(tag)?.groupValues?.getOrNull(1) ?: return@forEach
            val v = valRe.find(tag)?.groupValues?.getOrNull(1) ?: ""
            map[n] = v
        }
        return map
    }

    private fun extractSiteKey(html: String): String? {
        Regex("""data-sitekey\\s*=\\s*[\"']([^\"']+)[\"']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { return it }
        Regex("""[?&]k=(6L[\\w-]{20,})""").find(html)?.groupValues?.getOrNull(1)?.let { return it }
        Regex("""(0x4[A-Za-z0-9_-]{20,})""").find(html)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    private fun extractTicket(html: String): String? {
        val patterns = listOf(
            Regex("""(?:ticket|تیکت|شماره\\s*پیگیری|tracking)[^\\d]{0,40}(\\d{5,})""", RegexOption.IGNORE_CASE),
            Regex("""(?:ticket[_-]?no|ticketNumber)[\"'\\s:=]+(\\d{5,})""", RegexOption.IGNORE_CASE),
        )
        patterns.forEach { re ->
            re.find(html)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    private fun looksLikeSuccess(body: String, url: String?): Boolean {
        if (url?.contains("success", true) == true) return true
        val b = body.lowercase()
        return listOf("success", "موفق", "ثبت شد", "appointment confirmed", "ticket").any { b.contains(it) } &&
            !looksLikeValidationError(body) && !looksLikeCaptchaReject(body)
    }

    private fun looksLikeValidationError(body: String): Boolean {
        val b = body.lowercase()
        return listOf("required", "invalid", "خطا", "اجباری", "validation").count { b.contains(it) } >= 2
    }

    private fun looksLikeCaptchaReject(body: String): Boolean {
        val b = body.lowercase()
        return b.contains("captcha") && (b.contains("invalid") || b.contains("failed") || b.contains("نادرست"))
    }
}
