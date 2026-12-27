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
)

class BrowserViewModel(
    private val repo: ProfileRepository,
    private val capMonster: CapMonsterRepository,
) : ViewModel() {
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

    private var hideMessageJob: Job? = null
    private var pageReady = CompletableDeferred<Unit>().also { it.complete(Unit) }

    private val core = combine(url, activeProfile, queue) { u, p, q -> Triple(u, p, q) }
    private val flags = combine(loading, message, pageError) { l, m, e -> Triple(l, m, e) }
    private val extra = combine(tazkiraUri, shouldLoadUrl, queueIndex) { t, s, i -> Triple(t, s, i) }
    private val batch = combine(batchRunning, captchaBusy) { b, c -> b to c }

    val uiState: StateFlow<BrowserUiState> = combine(core, flags, extra, batch) { c, f, e, b ->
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
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    fun bootstrap() {
        viewModelScope.launch {
            repo.ensureDefaultSiteMapping()
            // دامنهٔ رسمی فرم را برای CapMonster مجاز کن تا حل CAPTCHA گیر نکند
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
        // صفحه هنوز آماده نیست تا onPageFinished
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
    }

    fun onPageError(err: String?) {
        pageError.value = err
        loading.value = false
        if (!pageReady.isCompleted) pageReady.complete(Unit)
    }

    private suspend fun awaitPage(timeoutMs: Long = 12_000) {
        withTimeoutOrNull(timeoutMs) { pageReady.await() }
        delay(400) // کمی برای رندر ویجت CAPTCHA/فرم
    }

    fun refreshQueueAndActive() {
        viewModelScope.launch {
            val ids = repo.queueIds.value
            val all = if (ids.isEmpty()) emptyList() else ids.mapNotNull { repo.getFull(it) }
            queue.value = all
            val idx = when {
                all.isEmpty() -> 0
                else -> queueIndex.value.coerceIn(0, all.lastIndex)
            }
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
                val docs = repo.listDocuments(p.id)
                tazkiraUri.value = docs.firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
            } else {
                tazkiraUri.value = null
            }
        }
    }

    fun activateAllProfiles() {
        viewModelScope.launch {
            val all = repo.getAll().filter { it.readable }
            repo.setQueue(all.map { it.id })
            queueIndex.value = 0
            refreshQueueAndActive()
            // نفر اول + فرم تمیز
            if (all.isNotEmpty()) {
                switchToIndex(0, reloadForm = true)
            }
            flashMessage("همه فعال: ${all.size} نفر")
        }
    }

    /** جابه‌جایی صحیح: پروفایل + مدرک + بارگذاری مجدد فرم خالی */
    fun switchToIndex(index: Int, reloadForm: Boolean = true) {
        viewModelScope.launch {
            val q = queue.value
            if (q.isEmpty()) {
                refreshQueueAndActive()
            }
            val list = queue.value
            if (index !in list.indices) {
                flashMessage("متقاضی در صف نیست")
                return@launch
            }
            queueIndex.value = index
            val p = list[index]
            repo.setActive(p.id)
            activeProfile.value = p
            val docs = repo.listDocuments(p.id)
            tazkiraUri.value = docs.firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
            if (reloadForm) {
                requestLoad(DEFAULT_FORM_URL)
                flashMessage("متقاضی ${index + 1}/${list.size}: ${p.displayName}")
            }
        }
    }

    fun nextApplicant() {
        val next = queueIndex.value + 1
        if (next >= queue.value.size) {
            flashMessage("آخرین متقاضی")
            return
        }
        switchToIndex(next, reloadForm = true)
    }

    fun prevApplicant() {
        val prev = queueIndex.value - 1
        if (prev < 0) {
            flashMessage("اولین متقاضی")
            return
        }
        switchToIndex(prev, reloadForm = true)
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
        viewModelScope.launch {
            val p = activeProfile.value
            if (p == null) {
                flashMessage("پروفایل فعال نیست")
                return@launch
            }
            awaitPage()
            val plan = preparePlanFor(p)
            if (plan.okCount == 0) {
                flashMessage("فیلدی برای پر کردن نبود")
                return@launch
            }
            val js = FormFillPlanner.buildFillJavaScript(plan)
            onJs(js) {
                viewModelScope.launch { flashMessage("OK · ${p.displayName}") }
            }
        }
    }

    fun runBatchFill(
        onJs: (String, (String?) -> Unit) -> Unit,
        onNeedReload: () -> Unit,
    ) {
        if (batchRunning.value) return
        viewModelScope.launch {
            refreshQueueAndActive()
            var q = queue.value
            if (q.isEmpty()) {
                val all = repo.getAll().filter { it.readable }
                if (all.isEmpty()) {
                    flashMessage("پروفایلی نیست")
                    return@launch
                }
                repo.setQueue(all.map { it.id })
                refreshQueueAndActive()
                q = queue.value
            }
            batchRunning.value = true
            try {
                for (i in q.indices) {
                    // جابه‌جایی کامل + فرم تازه
                    queueIndex.value = i
                    val p = q[i]
                    repo.setActive(p.id)
                    activeProfile.value = p
                    val docs = repo.listDocuments(p.id)
                    tazkiraUri.value = docs.firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath

                    requestLoad(DEFAULT_FORM_URL)
                    onNeedReload()
                    awaitPage(15_000)

                    val plan = preparePlanFor(p)
                    if (plan.okCount == 0) {
                        flashMessage("رد شد: ${p.displayName}")
                        delay(500)
                        continue
                    }
                    val js = FormFillPlanner.buildFillJavaScript(plan)
                    var done = false
                    onJs(js) { done = true }
                    var wait = 0
                    while (!done && wait < 50) {
                        delay(40)
                        wait++
                    }
                    flashMessage("OK · ${i + 1}/${q.size} · ${p.displayName}")
                    delay(800)
                }
                flashMessage("پر کردن تمام شد · ${q.size} نفر — Submit و CAPTCHA را بزنید")
            } finally {
                batchRunning.value = false
            }
        }
    }

    /**
     * تشخیص CAPTCHA روی صفحه، حل با CapMonster، تزریق توکن.
     * [onJs] اسکریپت را اجرا می‌کند و نتیجهٔ رشته‌ای برمی‌گرداند.
     */
    fun solveCaptchaOnPage(onJs: (String, (String?) -> Unit) -> Unit) {
        if (captchaBusy.value) return
        viewModelScope.launch {
            val p = activeProfile.value
            if (p == null) {
                flashMessage("پروفایل فعال نیست")
                return@launch
            }
            if (!capMonster.settings.value.enabled) {
                flashMessage("CapMonster خاموش است — از تنظیمات روشن کنید")
                return@launch
            }
            if (!capMonster.hasApiKey()) {
                flashMessage("کلید API کپ‌مانستر تنظیم نشده")
                return@launch
            }
            captchaBusy.value = true
            flashMessage("در حال تشخیص CAPTCHA…")
            try {
                capMonster.authorizeHost("ivsf.gsia.gov.af")
                val detectRaw = runJs(onJs, CaptchaPageScripts.DETECT)
                val detect = parseDetect(detectRaw)
                val sitekey = detect.sitekey
                val type = detect.type
                if (sitekey.isNullOrBlank()) {
                    flashMessage("کلید CAPTCHA روی صفحه پیدا نشد — صفحه را بعد از Submit باز کنید")
                    return@launch
                }
                val pageUrl = detect.url?.takeIf { it.startsWith("http") } ?: url.value.ifBlank { DEFAULT_FORM_URL }
                flashMessage("حل با CapMonster ($type)…")
                val task = when (type) {
                    "turnstile" -> TurnstileTask(websiteUrl = pageUrl, websiteKey = sitekey)
                    else -> RecaptchaV2Task(
                        websiteUrl = pageUrl,
                        websiteKey = sitekey,
                        isInvisible = detect.invisible,
                    )
                }
                val ctx = RequestContext(
                    profileId = p.id,
                    appointmentRequestId = "form-${p.id}-${System.currentTimeMillis()}",
                )
                when (val out = capMonster.solve(ctx, task)) {
                    is SolveOutcome.Success -> {
                        val token = out.token
                        if (token.isNullOrBlank()) {
                            flashMessage("توکن خالی از CapMonster")
                            return@launch
                        }
                        val injectType = type ?: "recaptcha"
                        runJs(onJs, CaptchaPageScripts.injectToken(injectType, token))
                        flashMessage("OK · CAPTCHA حل شد")
                    }
                    is SolveOutcome.Failure -> {
                        flashMessage("خطای CAPTCHA: ${out.message}")
                    }
                }
            } catch (e: Exception) {
                flashMessage("خطا: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                captchaBusy.value = false
            }
        }
    }

    private suspend fun runJs(onJs: (String, (String?) -> Unit) -> Unit, script: String): String? {
        val def = CompletableDeferred<String?>()
        onJs(script) { def.complete(it) }
        return withTimeoutOrNull(8_000) { def.await() }
    }

    private data class Detected(
        val type: String?,
        val sitekey: String?,
        val invisible: Boolean,
        val url: String?,
    )

    private fun parseDetect(raw: String?): Detected {
        if (raw.isNullOrBlank() || raw == "null") {
            return Detected(null, null, false, null)
        }
        val cleaned = raw.trim()
            .removeSurrounding("\"")
            .replace("\\\"", "\"")
            .replace("\\n", "")
        return try {
            val o = JSONObject(cleaned)
            Detected(
                type = o.optString("type").ifBlank { null },
                sitekey = o.optString("sitekey").ifBlank { null },
                invisible = o.optBoolean("invisible", false),
                url = o.optString("url").ifBlank { null },
            )
        } catch (_: Exception) {
            Detected(null, null, false, null)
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
                    repo = ProfilesGraph.repository(context),
                    capMonster = CapMonsterGraph.repository(context),
                )
            }
        }
    }
}
