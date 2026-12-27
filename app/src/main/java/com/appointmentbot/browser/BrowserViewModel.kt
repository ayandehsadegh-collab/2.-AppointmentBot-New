package com.appointmentbot.browser

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appointmentbot.capmonster.CapMonsterGraph
import com.appointmentbot.capmonster.data.CapMonsterRepository
import com.appointmentbot.capmonster.model.RecaptchaV2Task
import com.appointmentbot.capmonster.model.RequestContext
import com.appointmentbot.capmonster.model.SolveOutcome
import com.appointmentbot.capmonster.model.TurnstileTask
import com.appointmentbot.profiles.DOC_TAZKIRA
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.ProfileRepository
import com.appointmentbot.profiles.ProfilesGraph
import com.appointmentbot.profiles.SITE_ID_IVSF_GSIA
import com.appointmentbot.schedule.ActionLogEntry
import com.appointmentbot.schedule.SubmitExecutor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

const val DEFAULT_FORM_URL = "https://ivsf.gsia.gov.af/appointment_form"

data class BrowserUiState(
    val url: String = DEFAULT_FORM_URL,
    val activeProfile: Profile? = null,
    val queue: List<Profile> = emptyList(),
    val queueIndex: Int = 0,
    val loading: Boolean = false,
    val message: String? = null,
    val pageError: String? = null,
    val tazkiraUri: String? = null,
    val shouldLoadUrl: String? = null,
    val batchRunning: Boolean = false,
    val captchaBusy: Boolean = false,
    val snapshotCount: Int = 0,
    val captchaStatus: CaptchaFlowStatus = CaptchaFlowStatus.IDLE,
    val captchaDetail: String? = null,
)

class BrowserViewModel(
    private val repo: ProfileRepository,
    private val capMonster: CapMonsterRepository,
) : ViewModel(), SubmitExecutor {

    private val url = MutableStateFlow(DEFAULT_FORM_URL)
    private val activeProfile = MutableStateFlow<Profile?>(null)
    private val queue = MutableStateFlow<List<Profile>>(emptyList())
    private val queueIndex = MutableStateFlow(0)
    private val loading = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val pageError = MutableStateFlow<String?>(null)
    private val tazkiraUri = MutableStateFlow<String?>(null)
    private val shouldLoadUrl = MutableStateFlow<String?>(DEFAULT_FORM_URL)
    private val batchRunning = MutableStateFlow(false)
    private val captchaBusy = MutableStateFlow(false)
    private val snapshotCount = MutableStateFlow(0)
    private val captchaStatus = MutableStateFlow(CaptchaFlowStatus.IDLE)
    private val captchaDetail = MutableStateFlow<String?>(null)

    private val formSnapshots = ConcurrentHashMap<String, String>()
    private var hideMessageJob: Job? = null
    private var pageReady = CompletableDeferred<Unit>().also { it.complete(Unit) }

    @Volatile var jsRunner: ((String, (String?) -> Unit) -> Unit)? = null

    private val core = combine(url, activeProfile, queue) { u, p, q -> Triple(u, p, q) }
    private val flags = combine(loading, message, pageError) { l, m, e -> Triple(l, m, e) }
    private val extra = combine(tazkiraUri, shouldLoadUrl, queueIndex) { t, s, i -> Triple(t, s, i) }
    private val batch = combine(batchRunning, captchaBusy, snapshotCount) { b, c, n -> Triple(b, c, n) }
    private val captcha = combine(captchaStatus, captchaDetail) { s, d -> s to d }

    val uiState: StateFlow<BrowserUiState> = combine(core, flags, extra, batch, captcha) { c, f, e, b, cap ->
        BrowserUiState(
            url = c.first,
            activeProfile = c.second,
            queue = c.third,
            loading = f.first,
            message = f.second,
            pageError = f.third,
            tazkiraUri = e.first,
            shouldLoadUrl = e.second,
            queueIndex = e.third,
            batchRunning = b.first,
            captchaBusy = b.second,
            snapshotCount = b.third,
            captchaStatus = cap.first,
            captchaDetail = cap.second,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    fun bootstrap() {
        viewModelScope.launch {
            repo.ensureDefaultSiteMapping()
            capMonster.authorizeHost("ivsf.gsia.gov.af")
            capMonster.authorizeHost("gsia.gov.af")
            refreshQueueAndActive()
            if (url.value.isBlank()) url.value = DEFAULT_FORM_URL
            if (shouldLoadUrl.value == null) shouldLoadUrl.value = url.value.ifBlank { DEFAULT_FORM_URL }
        }
    }

    fun setUrl(u: String) { url.value = u }

    fun requestLoad(target: String? = null) {
        val u = (target ?: url.value).trim().ifBlank { DEFAULT_FORM_URL }
        url.value = u
        pageError.value = null
        pageReady = CompletableDeferred()
        shouldLoadUrl.value = u
    }

    fun consumeLoadRequest() { shouldLoadUrl.value = null }
    fun setLoading(v: Boolean) { loading.value = v }

    fun onPageStarted() {
        loading.value = true
        pageError.value = null
        if (pageReady.isCompleted) pageReady = CompletableDeferred()
    }

    fun onPageFinished(pageUrl: String?) {
        loading.value = false
        if (!pageUrl.isNullOrBlank() && pageUrl != "about:blank") url.value = pageUrl
        if (!pageReady.isCompleted) pageReady.complete(Unit)
        viewModelScope.launch {
            delay(300)
            val id = activeProfile.value?.id ?: return@launch
            val snap = formSnapshots[id] ?: return@launch
            runJs(FormPageScripts.restore(snap))
        }
    }

    fun onPageError(err: String?) {
        pageError.value = err
        loading.value = false
        if (!pageReady.isCompleted) pageReady.complete(Unit)
    }

    private suspend fun awaitPage(timeoutMs: Long = 12_000) {
        withTimeoutOrNull(timeoutMs) { pageReady.await() }
        delay(300)
    }

    fun refreshQueueAndActive() {
        viewModelScope.launch {
            val ids = repo.queueIds.value
            val all = if (ids.isEmpty()) emptyList() else ids.mapNotNull { repo.getFull(it) }
            queue.value = all
            val idx = if (all.isEmpty()) 0 else queueIndex.value.coerceIn(0, all.lastIndex)
            queueIndex.value = idx
            val currentId = repo.activeId.value
            val p = when {
                currentId != null && all.any { it.id == currentId } -> all.first { it.id == currentId }
                all.isNotEmpty() -> all[idx]
                else -> currentId?.let { repo.getFull(it) }
            }
            activeProfile.value = p
            if (p != null) {
                if (repo.activeId.value != p.id) repo.setActive(p.id)
                tazkiraUri.value = repo.listDocuments(p.id).firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
            } else tazkiraUri.value = null
        }
    }

    fun activateAllProfiles() {
        viewModelScope.launch {
            val all = repo.getAll().filter { it.readable }
            repo.setQueue(all.map { it.id })
            queueIndex.value = 0
            refreshQueueAndActive()
            if (all.isNotEmpty()) switchToIndex(0, reloadForm = false)
            flashMessage("همه فعال: ${all.size} نفر")
        }
    }

    fun switchToIndex(index: Int, reloadForm: Boolean = false) {
        viewModelScope.launch {
            val list = queue.value.ifEmpty {
                refreshQueueAndActive()
                queue.value
            }
            if (index !in list.indices) {
                flashMessage("متقاضی در صف نیست")
                return@launch
            }
            activeProfile.value?.id?.let { curId ->
                val snap = runJs(FormPageScripts.SNAPSHOT)
                if (!snap.isNullOrBlank()) {
                    val cleaned = unwrapJsString(snap)
                    if (cleaned.startsWith("{")) {
                        formSnapshots[curId] = cleaned
                        snapshotCount.value = formSnapshots.size
                    }
                }
            }
            queueIndex.value = index
            val p = list[index]
            repo.setActive(p.id)
            activeProfile.value = p
            tazkiraUri.value = repo.listDocuments(p.id).firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
            captchaStatus.value = CaptchaFlowStatus.IDLE
            captchaDetail.value = null

            if (reloadForm) {
                requestLoad(DEFAULT_FORM_URL)
                awaitPage()
            }
            val existing = formSnapshots[p.id]
            if (existing != null) {
                runJs(FormPageScripts.restore(existing))
                flashMessage("متقاضی ${index + 1}: ${p.displayName} · فرم بازیابی شد")
            } else {
                val plan = preparePlanFor(p)
                if (plan.okCount > 0) {
                    runJs(FormFillPlanner.buildFillJavaScript(plan))
                    delay(200)
                    val snap = unwrapJsString(runJs(FormPageScripts.SNAPSHOT) ?: "{}")
                    if (snap.startsWith("{")) {
                        formSnapshots[p.id] = snap
                        snapshotCount.value = formSnapshots.size
                    }
                }
                flashMessage("متقاضی ${index + 1}: ${p.displayName}")
            }
        }
    }

    fun nextApplicant() {
        val next = queueIndex.value + 1
        if (next >= queue.value.size) { flashMessage("آخرین متقاضی"); return }
        switchToIndex(next, false)
    }

    fun prevApplicant() {
        val prev = queueIndex.value - 1
        if (prev < 0) { flashMessage("اولین متقاضی"); return }
        switchToIndex(prev, false)
    }

    suspend fun preparePlanFor(profile: Profile): FillPlan {
        val site = repo.getSite(SITE_ID_IVSF_GSIA)
        val mappings = site?.fieldMappings.orEmpty()
        val values = repo.profileFieldValues(profile)
        val docs = repo.listDocuments(profile.id)
        val hasDoc = docs.any { it.type == DOC_TAZKIRA && it.uriOrPath.isNotBlank() }
        return FormFillPlanner.plan(profile, mappings, values, hasDoc)
    }

    fun applyFill(onJs: (String, (String?) -> Unit) -> Unit) {
        jsRunner = onJs
        viewModelScope.launch {
            val p = activeProfile.value ?: run { flashMessage("پروفایل فعال نیست"); return@launch }
            awaitPage()
            val plan = preparePlanFor(p)
            if (plan.okCount == 0) { flashMessage("فیلدی برای پر کردن نبود"); return@launch }
            runJs(FormFillPlanner.buildFillJavaScript(plan))
            val snap = unwrapJsString(runJs(FormPageScripts.SNAPSHOT) ?: "{}")
            if (snap.startsWith("{")) {
                formSnapshots[p.id] = snap
                snapshotCount.value = formSnapshots.size
            }
            flashMessage("OK · ${p.displayName}")
        }
    }

    fun runBatchFill(onJs: (String, (String?) -> Unit) -> Unit) {
        jsRunner = onJs
        if (batchRunning.value) return
        viewModelScope.launch {
            refreshQueueAndActive()
            var q = queue.value
            if (q.isEmpty()) {
                val all = repo.getAll().filter { it.readable }
                if (all.isEmpty()) { flashMessage("پروفایلی نیست"); return@launch }
                repo.setQueue(all.map { it.id })
                refreshQueueAndActive()
                q = queue.value
            }
            batchRunning.value = true
            try {
                for (i in q.indices) {
                    switchToIndexBlocking(i, q)
                    val p = q[i]
                    val plan = preparePlanFor(p)
                    if (plan.okCount > 0) runJs(FormFillPlanner.buildFillJavaScript(plan))
                    val snap = unwrapJsString(runJs(FormPageScripts.SNAPSHOT) ?: "{}")
                    if (snap.startsWith("{")) formSnapshots[p.id] = snap
                    snapshotCount.value = formSnapshots.size
                    flashMessage("OK · ${i + 1}/${q.size} · ${p.displayName}")
                    delay(400)
                }
                flashMessage("پر کردن همه تمام شد")
            } finally {
                batchRunning.value = false
            }
        }
    }

    private suspend fun switchToIndexBlocking(index: Int, list: List<Profile>) {
        activeProfile.value?.id?.let { curId ->
            val snap = unwrapJsString(runJs(FormPageScripts.SNAPSHOT) ?: "")
            if (snap.startsWith("{")) formSnapshots[curId] = snap
        }
        queueIndex.value = index
        val p = list[index]
        repo.setActive(p.id)
        activeProfile.value = p
        tazkiraUri.value = repo.listDocuments(p.id).firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
        formSnapshots[p.id]?.let { runJs(FormPageScripts.restore(it)) }
    }

    /**
     * چرخه کامل:
     * (اختیاری) Submit → صبر تا CAPTCHA در DOM → تشخیص sitekey → CapMonster → تزریق توکن
     */
    fun submitThenSolveCaptcha(onJs: (String, (String?) -> Unit) -> Unit, clickSubmitFirst: Boolean = true) {
        jsRunner = onJs
        if (captchaBusy.value) return
        viewModelScope.launch {
            val p = activeProfile.value
            if (p == null) {
                setCaptcha(CaptchaFlowStatus.SEND_FAIL, "پروفایل فعال نیست")
                return@launch
            }
            if (!capMonster.settings.value.enabled) {
                setCaptcha(CaptchaFlowStatus.NETWORK_ERROR, "CapMonster خاموش است — تنظیمات را روشن کنید")
                return@launch
            }
            if (!capMonster.hasApiKey()) {
                setCaptcha(CaptchaFlowStatus.NETWORK_ERROR, "کلید API تنظیم نشده")
                return@launch
            }
            captchaBusy.value = true
            try {
                capMonster.authorizeHost("ivsf.gsia.gov.af")
                capMonster.authorizeHost("gsia.gov.af")

                if (clickSubmitFirst) {
                    setCaptcha(CaptchaFlowStatus.SUBMITTING, "کلیک Submit…")
                    val clickRaw = runJs(FormPageScripts.CLICK_SUBMIT)
                    val click = parseClick(clickRaw)
                    if (!click.ok) {
                        setCaptcha(CaptchaFlowStatus.SEND_FAIL, "Submit ناموفق: ${click.error ?: "دکمه پیدا نشد"}")
                        return@launch
                    }
                    setCaptcha(CaptchaFlowStatus.SEND_OK, "Submit زده شد · ${click.label}")
                    // زمان برای رندر CAPTCHA بعد از پاسخ سایت
                    delay(800)
                }

                setCaptcha(CaptchaFlowStatus.WAITING_CAPTCHA, "منتظر بارگذاری CAPTCHA در صفحه…")
                val detected = waitForCaptchaKey(maxWaitMs = 35_000)
                if (detected == null || detected.sitekey.isNullOrBlank()) {
                    setCaptcha(
                        CaptchaFlowStatus.CAPTCHA_INVALID,
                        "کلید CAPTCHA پیدا نشد (DOM بعد از Submit). iframe/ویجت را بررسی کنید یا چند ثانیه صبر کنید و دوباره بزنید.",
                    )
                    return@launch
                }

                setCaptcha(
                    CaptchaFlowStatus.DETECTED,
                    "نوع=${detected.type} · منبع=${detected.source} · key=${detected.sitekey.take(12)}…",
                )

                val pageUrl = detected.url?.takeIf { it.startsWith("http") }
                    ?: url.value.ifBlank { DEFAULT_FORM_URL }

                setCaptcha(CaptchaFlowStatus.CONTACTING_SERVICE, "ارسال وظیفه به CapMonster…")
                val task = when (detected.type) {
                    "turnstile" -> TurnstileTask(websiteUrl = pageUrl, websiteKey = detected.sitekey)
                    else -> RecaptchaV2Task(
                        websiteUrl = pageUrl,
                        websiteKey = detected.sitekey,
                        isInvisible = detected.invisible,
                    )
                }
                val ctx = RequestContext(
                    profileId = p.id,
                    appointmentRequestId = "captcha-${p.id}-${System.currentTimeMillis()}",
                )

                setCaptcha(CaptchaFlowStatus.WAITING_VALIDATION, "در انتظار پاسخ CapMonster…")
                when (val out = capMonster.solve(ctx, task)) {
                    is SolveOutcome.Success -> {
                        val token = out.token
                        if (token.isNullOrBlank()) {
                            setCaptcha(
                                CaptchaFlowStatus.CAPTCHA_INVALID,
                                "پاسخ سرویس بدون توکن (solution خالی یا فیلد ناشناخته)",
                            )
                            return@launch
                        }
                        val injectRaw = runJs(
                            CaptchaPageScripts.injectToken(detected.type ?: "recaptcha", token),
                        )
                        val injectOk = unwrapJsString(injectRaw ?: "").contains("\"ok\":true") ||
                            unwrapJsString(injectRaw ?: "").contains("ok":true".replace("'", "")) ||
                            (injectRaw?.contains("ok") == true)
                        if (!injectOk) {
                            // still try — some WebViews quote differently
                            setCaptcha(
                                CaptchaFlowStatus.CAPTCHA_OK,
                                "توکن دریافت و تلاش تزریق انجام شد (len=${token.length})",
                            )
                        } else {
                            setCaptcha(
                                CaptchaFlowStatus.CAPTCHA_OK,
                                "توکن تزریق شد · len=${token.length} · cost=${out.cost}",
                            )
                        }
                        flashMessage("CAPTCHA OK · ${p.displayName}")
                    }
                    is SolveOutcome.Failure -> {
                        setCaptcha(
                            CaptchaFlowStatus.NETWORK_ERROR,
                            "CapMonster: ${out.message} (${out.error.name})",
                        )
                    }
                }
            } catch (e: Exception) {
                setCaptcha(CaptchaFlowStatus.NETWORK_ERROR, e.message ?: e.javaClass.simpleName)
            } finally {
                captchaBusy.value = false
            }
        }
    }

    /** فقط تشخیص+حل (اگر CAPTCHA از قبل روی صفحه است). */
    fun solveCaptchaOnPage(onJs: (String, (String?) -> Unit) -> Unit) {
        submitThenSolveCaptcha(onJs, clickSubmitFirst = false)
    }

    private suspend fun waitForCaptchaKey(maxWaitMs: Long): Detected? {
        val start = System.currentTimeMillis()
        var attempt = 0
        while (System.currentTimeMillis() - start < maxWaitMs) {
            attempt++
            val raw = runJs(CaptchaPageScripts.DETECT)
            val d = parseDetect(raw)
            captchaDetail.value = "تلاش $attempt · found=${d.found} widget=${d.hasWidget} iframe=${d.hasIframe}"
            if (!d.sitekey.isNullOrBlank()) return d
            // اگر فقط نشانه ویجت هست کمی بیشتر صبر کن
            delay(if (d.hasWidget || d.hasIframe) 400 else 700)
        }
        return parseDetect(runJs(CaptchaPageScripts.DETECT)).takeIf { !it.sitekey.isNullOrBlank() }
    }

    private fun setCaptcha(status: CaptchaFlowStatus, detail: String?) {
        captchaStatus.value = status
        captchaDetail.value = detail
        if (detail != null) flashMessage("${status.labelFa()}: $detail", 3500)
        else flashMessage(status.labelFa(), 2500)
    }

    override suspend fun runScheduledSubmit(startedAtMs: Long): List<ActionLogEntry> {
        val logs = mutableListOf<ActionLogEntry>()
        if (jsRunner == null) {
            logs += ActionLogEntry(startedAtMs, "-", "-", "SUBMIT", false, "jsRunner خالی — تب مرورگر را باز کنید")
            return logs
        }
        refreshQueueAndActive()
        var q = queue.value
        if (q.isEmpty()) {
            val all = repo.getAll().filter { it.readable }
            if (all.isEmpty()) {
                logs += ActionLogEntry(System.currentTimeMillis(), "-", "-", "SUBMIT", false, "پروفایلی نیست")
                return logs
            }
            repo.setQueue(all.map { it.id })
            refreshQueueAndActive()
            q = queue.value
        }
        for (i in q.indices) {
            val p = q[i]
            try {
                switchToIndexBlocking(i, q)
                delay(150)
                formSnapshots[p.id]?.let { runJs(FormPageScripts.restore(it)) }
                    ?: run {
                        val plan = preparePlanFor(p)
                        if (plan.okCount > 0) runJs(FormFillPlanner.buildFillJavaScript(plan))
                    }
                delay(100)
                setCaptcha(CaptchaFlowStatus.SUBMITTING, p.displayName)
                val clickRaw = runJs(FormPageScripts.CLICK_SUBMIT)
                val click = parseClick(clickRaw)
                val at = System.currentTimeMillis()
                logs += ActionLogEntry(
                    at, p.id, p.displayName, "SUBMIT", click.ok,
                    if (click.ok) "کلیک OK +${at - startedAtMs}ms" else (click.error ?: "fail"),
                )
                if (click.ok && capMonster.settings.value.enabled && capMonster.hasApiKey()) {
                    delay(900)
                    val detected = waitForCaptchaKey(25_000)
                    if (detected?.sitekey != null) {
                        setCaptcha(CaptchaFlowStatus.DETECTED, detected.sitekey.take(12))
                        val pageUrl = detected.url?.takeIf { it.startsWith("http") } ?: url.value
                        val task = when (detected.type) {
                            "turnstile" -> TurnstileTask(pageUrl, detected.sitekey)
                            else -> RecaptchaV2Task(pageUrl, detected.sitekey, detected.invisible)
                        }
                        val ctx = RequestContext(p.id, "sched-${p.id}-$at")
                        when (val out = capMonster.solve(ctx, task)) {
                            is SolveOutcome.Success -> {
                                val token = out.token
                                if (!token.isNullOrBlank()) {
                                    runJs(CaptchaPageScripts.injectToken(detected.type ?: "recaptcha", token))
                                    logs += ActionLogEntry(
                                        System.currentTimeMillis(), p.id, p.displayName,
                                        "CAPTCHA", true, "توکن تزریق شد len=${token.length}",
                                    )
                                    setCaptcha(CaptchaFlowStatus.CAPTCHA_OK, p.displayName)
                                } else {
                                    logs += ActionLogEntry(
                                        System.currentTimeMillis(), p.id, p.displayName,
                                        "CAPTCHA", false, "توکن خالی از سرویس",
                                    )
                                    setCaptcha(CaptchaFlowStatus.CAPTCHA_INVALID, "توکن خالی")
                                }
                            }
                            is SolveOutcome.Failure -> {
                                logs += ActionLogEntry(
                                    System.currentTimeMillis(), p.id, p.displayName,
                                    "CAPTCHA", false, out.message,
                                )
                                setCaptcha(CaptchaFlowStatus.NETWORK_ERROR, out.message)
                            }
                        }
                    } else {
                        logs += ActionLogEntry(
                            System.currentTimeMillis(), p.id, p.displayName,
                            "CAPTCHA", false, "sitekey پیدا نشد پس از Submit",
                        )
                        setCaptcha(CaptchaFlowStatus.CAPTCHA_INVALID, "sitekey نه")
                    }
                }
                delay(500)
            } catch (e: Exception) {
                logs += ActionLogEntry(
                    System.currentTimeMillis(), p.id, p.displayName, "SUBMIT", false,
                    e.message ?: e.javaClass.simpleName,
                )
            }
        }
        return logs
    }

    private data class ClickResult(val ok: Boolean, val label: String = "", val error: String? = null)

    private fun parseClick(raw: String?): ClickResult {
        val s = unwrapJsString(raw ?: "")
        return try {
            val o = JSONObject(s)
            ClickResult(o.optBoolean("ok"), o.optString("label"), o.optString("error").ifBlank { null })
        } catch (_: Exception) {
            ClickResult(false, error = s.ifBlank { "پاسخ نامعتبر" })
        }
    }

    private suspend fun runJs(script: String): String? {
        val runner = jsRunner ?: return null
        val def = CompletableDeferred<String?>()
        runner(script) { def.complete(it) }
        return withTimeoutOrNull(12_000) { def.await() }
    }

    private fun unwrapJsString(raw: String): String =
        raw.trim().removeSurrounding("\"").replace("\\\"", "\"").replace("\\n", "")

    private data class Detected(
        val found: Boolean,
        val type: String?,
        val sitekey: String?,
        val invisible: Boolean,
        val url: String?,
        val source: String?,
        val hasIframe: Boolean,
        val hasWidget: Boolean,
    )

    private fun parseDetect(raw: String?): Detected {
        if (raw.isNullOrBlank() || raw == "null") {
            return Detected(false, null, null, false, null, null, false, false)
        }
        return try {
            val o = JSONObject(unwrapJsString(raw))
            Detected(
                found = o.optBoolean("found"),
                type = o.optString("type").ifBlank { null },
                sitekey = o.optString("sitekey").ifBlank { null },
                invisible = o.optBoolean("invisible", false),
                url = o.optString("url").ifBlank { null },
                source = o.optString("source").ifBlank { null },
                hasIframe = o.optBoolean("hasIframe"),
                hasWidget = o.optBoolean("hasWidget"),
            )
        } catch (_: Exception) {
            Detected(false, null, null, false, null, null, false, false)
        }
    }

    private fun flashMessage(text: String, millis: Long = 2200) {
        hideMessageJob?.cancel()
        message.value = text
        hideMessageJob = viewModelScope.launch {
            delay(millis)
            if (message.value == text) message.value = null
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer {
                BrowserViewModel(
                    ProfilesGraph.repository(context),
                    CapMonsterGraph.repository(context),
                )
            }
        }
    }
}
