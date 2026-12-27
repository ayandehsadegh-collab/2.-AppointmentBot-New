package com.appointmentbot.ivsf

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.appointmentbot.automation.ApplicantStatus
import com.appointmentbot.automation.BackgroundFormEngine
import com.appointmentbot.capmonster.CapMonsterGraph
import com.appointmentbot.network.SecureSsl
import com.appointmentbot.schedule.OutputStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class ApplicantUiRow(
    val index: Int, // 1-based in full list
    val applicant: JsonApplicant,
    val liveStatus: String = "آماده",
    val detail: String = "",
    val color: StatusColor = StatusColor.GRAY,
    val expanded: Boolean = false,
)

enum class StatusColor { GREEN, RED, YELLOW, BLUE, GRAY }

data class IvsfUiState(
    val jsonName: String = "",
    val jsonValid: Boolean = false,
    val jsonError: String = "",
    val applicants: List<ApplicantUiRow> = emptyList(),
    val total: Int = 0,
    val rangeFrom: Int = 1,
    val rangeTo: Int = 0,
    val scheduleH: Int = 3,
    val scheduleM: Int = 30,
    val scheduleS: Int = 0,
    val gapSeconds: Int = 7,
    val htmlFolderLabel: String = "انتخاب نشده",
    val siteTest: String = "",
    val running: Boolean = false,
    val scheduleArmed: Boolean = false,
    val summary: String = "",
    val search: String = "",
)

class IvsfViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = IvsfPrefs(app)
    private val anti = AntiDuplicateStore(app)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val capMonster by lazy { CapMonsterGraph.get(app).repository }

    private val _state = MutableStateFlow(
        IvsfUiState(
            jsonName = prefs.jsonDisplayName,
            rangeFrom = prefs.rangeFrom,
            rangeTo = prefs.rangeTo,
            scheduleH = prefs.scheduleHour,
            scheduleM = prefs.scheduleMinute,
            scheduleS = prefs.scheduleSecond,
            gapSeconds = prefs.gapSeconds,
            htmlFolderLabel = prefs.htmlFolderUri?.let { "پوشه انتخاب شده" } ?: "انتخاب نشده",
            scheduleArmed = prefs.scheduleEnabled,
        ),
    )
    val state: StateFlow<IvsfUiState> = _state.asStateFlow()

    private var runJob: Job? = null
    private var scheduleJob: Job? = null
    @Volatile private var stopFlag = false

    private var sharedTazkira: Uri? = null

    init {
        prefs.jsonUri?.let { uri ->
            viewModelScope.launch { loadJson(Uri.parse(uri), prefs.jsonDisplayName.ifBlank { "JSON" }) }
        }
        if (prefs.scheduleEnabled) armSchedule(true)
    }

    fun setSearch(q: String) = _state.update { it.copy(search = q) }

    fun toggleExpand(index: Int) = _state.update { s ->
        s.copy(applicants = s.applicants.map {
            if (it.index == index) it.copy(expanded = !it.expanded) else it
        })
    }

    fun setRange(from: Int, to: Int) {
        prefs.rangeFrom = from.coerceAtLeast(1)
        prefs.rangeTo = to.coerceAtLeast(0)
        _state.update { it.copy(rangeFrom = prefs.rangeFrom, rangeTo = prefs.rangeTo) }
    }

    fun setSchedule(h: Int, m: Int, s: Int) {
        prefs.scheduleHour = h.coerceIn(0, 23)
        prefs.scheduleMinute = m.coerceIn(0, 59)
        prefs.scheduleSecond = s.coerceIn(0, 59)
        _state.update {
            it.copy(scheduleH = prefs.scheduleHour, scheduleM = prefs.scheduleMinute, scheduleS = prefs.scheduleSecond)
        }
    }

    fun setGap(sec: Int) {
        prefs.gapSeconds = sec.coerceIn(0, 600)
        _state.update { it.copy(gapSeconds = prefs.gapSeconds) }
    }

    fun setHtmlFolder(uri: Uri, takePersistable: (Uri) -> Unit) {
        takePersistable(uri)
        prefs.htmlFolderUri = uri.toString()
        _state.update { it.copy(htmlFolderLabel = uri.lastPathSegment ?: "پوشه انتخاب شده") }
    }

    fun setTazkira(uri: Uri?) {
        sharedTazkira = uri
    }

    fun clearStateFor(id: String) {
        anti.clear(id)
        updateRowById(id, "وضعیت پاک شد — آماده ارسال مجدد", StatusColor.GRAY)
    }

    fun clearAllStates() {
        anti.clearAll()
        _state.update { s ->
            s.copy(applicants = s.applicants.map {
                it.copy(liveStatus = "آماده", detail = "وضعیت تکراری پاک شد", color = StatusColor.GRAY)
            })
        }
    }

    suspend fun loadJson(uri: Uri, displayName: String) = withContext(Dispatchers.IO) {
        try {
            val text = getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            } ?: error("خواندن فایل ممکن نیست")
            val list = json.decodeFromString<List<JsonApplicant>>(text)
            if (list.isEmpty()) error("آرایه JSON خالی است")
            val ids = list.map { it.id }
            val dup = ids.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
            prefs.jsonUri = uri.toString()
            prefs.jsonDisplayName = displayName
            val rows = list.mapIndexed { i, a ->
                val blocked = anti.blockReason(a.id)
                ApplicantUiRow(
                    index = i + 1,
                    applicant = a,
                    liveStatus = when {
                        blocked != null -> "ارسال نشد؛ جلوگیری از ثبت تکراری"
                        a.missingRequired().isNotEmpty() -> "ناقص"
                        else -> "آماده"
                    },
                    detail = blocked ?: a.missingRequired().joinToString().ifBlank { "" },
                    color = when {
                        blocked != null -> StatusColor.YELLOW
                        a.missingRequired().isNotEmpty() -> StatusColor.RED
                        else -> StatusColor.GRAY
                    },
                )
            }
            val to = if (prefs.rangeTo <= 0) list.size else prefs.rangeTo
            _state.update {
                it.copy(
                    jsonName = displayName,
                    jsonValid = true,
                    jsonError = if (dup.isEmpty()) "" else "شناسه تکراری: ${dup.joinToString()}",
                    applicants = rows,
                    total = list.size,
                    rangeFrom = 1,
                    rangeTo = list.size.coerceAtLeast(to),
                    summary = "بارگذاری ${list.size} متقاضی",
                )
            }
            prefs.rangeFrom = 1
            prefs.rangeTo = list.size
        } catch (e: Exception) {
            _state.update {
                it.copy(jsonValid = false, jsonError = e.message ?: "خطای JSON", applicants = emptyList(), total = 0)
            }
        }
    }

    fun testSite() {
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(siteTest = "در حال تست…") }
            try {
                val client = SecureSsl.okHttpBuilder().build()
                val req = Request.Builder()
                    .url(BackgroundFormEngine.FORM_URL)
                    .header("User-Agent", "Mozilla/5.0")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    val ok = resp.isSuccessful && body.contains("appointment", ignoreCase = true)
                    _state.update {
                        it.copy(
                            siteTest = if (ok) "اتصال موفق — HTTP ${resp.code} (${body.length} بایت)"
                            else "پاسخ نامعتبر HTTP ${resp.code}",
                        )
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(siteTest = SecureSsl.describeSslError(e)) }
            }
        }
    }

    fun stop() {
        stopFlag = true
        runJob?.cancel()
        _state.update { it.copy(running = false, summary = "متوقف شد") }
    }

    fun runManual() {
        if (_state.value.running) return
        stopFlag = false
        runJob = viewModelScope.launch { processRange() }
    }

    fun armSchedule(on: Boolean) {
        prefs.scheduleEnabled = on
        scheduleJob?.cancel()
        _state.update { it.copy(scheduleArmed = on) }
        if (!on) return
        scheduleJob = viewModelScope.launch {
            while (isActive && prefs.scheduleEnabled) {
                val target = LocalTime.of(prefs.scheduleHour, prefs.scheduleMinute, prefs.scheduleSecond)
                val now = LocalTime.now()
                var waitMs = java.time.Duration.between(now, target).toMillis()
                if (waitMs <= 0) waitMs += 24 * 60 * 60 * 1000L
                _state.update {
                    it.copy(summary = "زمان‌بندی فعال — اجرای بعدی ${prefs.scheduleHour.toString().padStart(2,'0')}:${prefs.scheduleMinute.toString().padStart(2,'0')}:${prefs.scheduleSecond.toString().padStart(2,'0')}")
                }
                delay(waitMs)
                if (!prefs.scheduleEnabled) break
                stopFlag = false
                processRange()
            }
        }
    }

    private suspend fun processRange() {
        val s = _state.value
        if (!s.jsonValid || s.applicants.isEmpty()) {
            _state.update { it.copy(summary = "ابتدا JSON معتبر بارگذاری کنید") }
            return
        }
        val from = s.rangeFrom.coerceAtLeast(1)
        val to = (if (s.rangeTo <= 0) s.total else s.rangeTo).coerceAtMost(s.total)
        _state.update { it.copy(running = true, summary = "اجرا از $from تا $to") }

        val out = prefs.htmlFolderAsUri()?.let { OutputStorage(getApplication(), it) }
        // ProfileRepository is required by engine — use a lightweight in-memory adapter via graph if available
        val engine = try {
            val profiles = com.appointmentbot.profiles.ProfileRepository.create(getApplication())
            BackgroundFormEngine(getApplication(), profiles, capMonster, out)
        } catch (e: Exception) {
            _state.update { it.copy(running = false, summary = "خطای آماده‌سازی موتور: ${e.message}") }
            return
        }

        var ok = 0
        var fail = 0
        var skip = 0
        for (row in s.applicants) {
            if (stopFlag) break
            if (row.index < from || row.index > to) continue

            val block = anti.blockReason(row.applicant.id)
            if (block != null) {
                skip++
                updateRow(row.index, "ارسال نشد؛ جلوگیری از ثبت تکراری", block, StatusColor.YELLOW)
                continue
            }
            val miss = row.applicant.missingRequired()
            if (miss.isNotEmpty()) {
                fail++
                updateRow(row.index, "ناقص", miss.joinToString(), StatusColor.RED)
                continue
            }

            updateRow(row.index, "در حال پردازش", "ارسال به سایت…", StatusColor.BLUE)
            val profile = row.applicant.toProfile()
            try {
                // Ensure profile exists in repo for field value lookup
                try {
                    val repo = com.appointmentbot.profiles.ProfileRepository.create(getApplication())
                    // best-effort upsert if API exists
                    runCatching {
                        val m = repo.javaClass.methods.firstOrNull { it.name.contains("upsert", true) || it.name == "save" }
                        m?.invoke(repo, profile)
                    }
                } catch (_: Exception) {
                }

                val result = engine.runSubmit(
                    profile = profile,
                    sharedTazkiraUri = sharedTazkira,
                    onStatus = { rt ->
                        val col = when (rt.status) {
                            ApplicantStatus.TICKET_RECEIVED, ApplicantStatus.BOOKED, ApplicantStatus.SUCCESS_PAGE -> StatusColor.GREEN
                            ApplicantStatus.ERROR_NETWORK, ApplicantStatus.ERROR_SERVER, ApplicantStatus.ERROR_FORM,
                            ApplicantStatus.ERROR_CAPTCHA, ApplicantStatus.CAPTCHA_SITE_REJECTED -> StatusColor.RED
                            ApplicantStatus.CAPTCHA_WAITING, ApplicantStatus.CAPTCHA_NEEDED,
                            ApplicantStatus.SUBMITTING, ApplicantStatus.FILLING_FORM, ApplicantStatus.WAITING_SITE -> StatusColor.BLUE
                            else -> StatusColor.YELLOW
                        }
                        updateRow(row.index, rt.status.name, rt.message, col)
                    },
                    stopped = { stopFlag },
                )
                val rt = result.runtime
                val ticket = rt.ticketNumber
                when {
                    rt.status == ApplicantStatus.TICKET_RECEIVED || rt.status == ApplicantStatus.BOOKED -> {
                        ok++
                        anti.put(
                            AntiDuplicateStore.Record(
                                row.applicant.id, "SUCCESS", result.httpCode, ticket,
                                rt.message,
                            ),
                        )
                        updateRow(row.index, "موفق", ticket ?: rt.message, StatusColor.GREEN)
                        writeHtmlReport(out, row, "SUCCESS", result.responseBody, result.httpCode, ticket)
                    }
                    result.httpCode != null && result.httpCode in 200..299 && ticket.isNullOrBlank() -> {
                        // HTTP 200 without ticket → UNKNOWN to prevent blind retry
                        fail++
                        anti.put(
                            AntiDuplicateStore.Record(
                                row.applicant.id, "UNKNOWN", result.httpCode, null,
                                "HTTP ${result.httpCode} بدون شماره تیکت | ${rt.message}",
                            ),
                        )
                        updateRow(
                            row.index,
                            "نامشخص",
                            "HTTP ${result.httpCode} دریافت شد اما شماره تیکت پیدا نشد؛ ارسال مجدد خودکار نشد.",
                            StatusColor.YELLOW,
                        )
                        writeHtmlReport(out, row, "UNKNOWN", result.responseBody, result.httpCode, null)
                    }
                    else -> {
                        fail++
                        anti.put(
                            AntiDuplicateStore.Record(
                                row.applicant.id, "FAILED", result.httpCode, null, rt.message,
                            ),
                        )
                        updateRow(row.index, "ناموفق", rt.message, StatusColor.RED)
                        writeHtmlReport(out, row, "FAILED", result.responseBody, result.httpCode, null)
                    }
                }
            } catch (e: Exception) {
                fail++
                val msg = SecureSsl.describeSslError(e)
                anti.put(AntiDuplicateStore.Record(row.applicant.id, "FAILED", null, null, msg))
                updateRow(row.index, "خطا", msg, StatusColor.RED)
                writeHtmlReport(out, row, "FAILED", null, null, null, extra = msg)
            }

            if (!stopFlag && prefs.gapSeconds > 0) delay(prefs.gapSeconds * 1000L)
        }

        _state.update {
            it.copy(
                running = false,
                summary = "پایان: موفق $ok، ناموفق $fail، ردشده/تکراری $skip",
            )
        }
    }

    private fun writeHtmlReport(
        out: OutputStorage?,
        row: ApplicantUiRow,
        status: String,
        body: String?,
        code: Int?,
        ticket: String?,
        extra: String? = null,
    ) {
        if (out == null) return
        val a = row.applicant
        val now = ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        val html = buildString {
            append("<!DOCTYPE html><html lang=fa dir=rtl><head><meta charset=utf-8><title>")
            append(a.displayName)
            append("</title></head><body>")
            append("<h1>"); append(a.displayName); append("</h1>")
            append("<p>id: "); append(a.id); append("</p>")
            append("<p>status: "); append(status); append("</p>")
            append("<p>time: "); append(now); append("</p>")
            append("<p>HTTP: "); append(code ?: "-"); append("</p>")
            append("<p>ticket: "); append(ticket ?: "-"); append("</p>")
            if (!extra.isNullOrBlank()) {
                append("<p>note: "); append(extra); append("</p>")
            }
            // Do not embed captcha tokens / cookies
            if (!body.isNullOrBlank()) {
                append("<hr><h2>پاسخ سایت (بدون داده حساس نشست)</h2><pre>")
                append(body.take(200_000).replace("<", "&lt;"))
                append("</pre>")
            }
            append("</body></html>")
        }
        try {
            // fire-and-forget in coroutine context already IO
            kotlinx.coroutines.runBlocking {
                out.savePageSnapshot(a.id, a.displayName, "result_$status.html", html)
            }
        } catch (_: Exception) {
        }
    }

    private fun updateRow(index: Int, status: String, detail: String, color: StatusColor) {
        _state.update { s ->
            s.copy(applicants = s.applicants.map {
                if (it.index == index) it.copy(liveStatus = status, detail = detail, color = color) else it
            })
        }
    }

    private fun updateRowById(id: String, status: String, color: StatusColor) {
        _state.update { s ->
            s.copy(applicants = s.applicants.map {
                if (it.applicant.id == id) it.copy(liveStatus = status, color = color) else it
            })
        }
    }
}
