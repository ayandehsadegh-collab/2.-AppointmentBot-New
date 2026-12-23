package com.appointmentbot.browser

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appointmentbot.profiles.DOC_TAZKIRA
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.ProfileRepository
import com.appointmentbot.profiles.ProfilesGraph
import com.appointmentbot.profiles.SITE_ID_IVSF_GSIA
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val DEFAULT_FORM_URL = "https://ivsf.gsia.gov.af/appointment_form"

data class BrowserUiState(
    val url: String = DEFAULT_FORM_URL,
    val activeProfile: Profile? = null,
    val queue: List<Profile> = emptyList(),
    val queueIndex: Int = 0,
    val fillPlan: FillPlan? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val pageError: String? = null,
    val tazkiraUri: String? = null,
    val showPreview: Boolean = false,
    val shouldLoadUrl: String? = null,
    val batchRunning: Boolean = false,
)

class BrowserViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val url = MutableStateFlow(DEFAULT_FORM_URL)
    private val activeProfile = MutableStateFlow<Profile?>(null)
    private val queue = MutableStateFlow<List<Profile>>(emptyList())
    private val queueIndex = MutableStateFlow(0)
    private val fillPlan = MutableStateFlow<FillPlan?>(null)
    private val loading = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val pageError = MutableStateFlow<String?>(null)
    private val tazkiraUri = MutableStateFlow<String?>(null)
    private val showPreview = MutableStateFlow(false)
    private val shouldLoadUrl = MutableStateFlow<String?>(DEFAULT_FORM_URL)
    private val batchRunning = MutableStateFlow(false)

    private var hideMessageJob: Job? = null

    private val core = combine(url, activeProfile, fillPlan) { u, p, f -> Triple(u, p, f) }
    private val flags = combine(loading, message, pageError) { l, m, e -> Triple(l, m, e) }
    private val extra = combine(tazkiraUri, showPreview, shouldLoadUrl) { t, s, load -> Triple(t, s, load) }
    private val batch = combine(queue, queueIndex, batchRunning) { q, i, b -> Triple(q, i, b) }

    val uiState: StateFlow<BrowserUiState> = combine(core, flags, extra, batch) { c, f, e, b ->
        BrowserUiState(
            url = c.first,
            activeProfile = c.second,
            fillPlan = c.third,
            loading = f.first,
            message = f.second,
            pageError = f.third,
            tazkiraUri = e.first,
            showPreview = e.second,
            shouldLoadUrl = e.third,
            queue = b.first,
            queueIndex = b.second,
            batchRunning = b.third,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    fun bootstrap() {
        viewModelScope.launch {
            repo.ensureDefaultSiteMapping()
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
        shouldLoadUrl.value = u
    }

    fun consumeLoadRequest() { shouldLoadUrl.value = null }
    fun setLoading(v: Boolean) { loading.value = v }
    fun onPageError(err: String?) {
        pageError.value = err
        loading.value = false
    }

    fun refreshQueueAndActive() {
        viewModelScope.launch {
            val ids = repo.queueIds.value
            val all = if (ids.isEmpty()) emptyList() else ids.mapNotNull { repo.getFull(it) }
            queue.value = all
            val idx = queueIndex.value.coerceIn(0, (all.size - 1).coerceAtLeast(0))
            queueIndex.value = if (all.isEmpty()) 0 else idx
            val currentId = repo.activeId.value ?: all.getOrNull(idx)?.id
            val p = currentId?.let { repo.getFull(it) } ?: all.getOrNull(idx)
            activeProfile.value = p
            if (p != null) {
                repo.setActive(p.id)
                val docs = repo.listDocuments(p.id)
                tazkiraUri.value = docs.firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
            } else {
                tazkiraUri.value = null
            }
        }
    }

    /** همه پروفایل‌های موجود را در صف فعال می‌کند. */
    fun activateAllProfiles() {
        viewModelScope.launch {
            val all = repo.getAll().filter { it.readable }
            repo.setQueue(all.map { it.id })
            queueIndex.value = 0
            refreshQueueAndActive()
            flashMessage("همه فعال شدند: ${all.size} نفر")
        }
    }

    fun selectQueueIndex(index: Int) {
        viewModelScope.launch {
            val q = queue.value
            if (index !in q.indices) return@launch
            queueIndex.value = index
            val p = q[index]
            repo.setActive(p.id)
            activeProfile.value = p
            val docs = repo.listDocuments(p.id)
            tazkiraUri.value = docs.firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
            fillPlan.value = null
            showPreview.value = false
        }
    }

    fun buildPreviewSilent(): FillPlan? {
        val p = activeProfile.value ?: return null
        // called from coroutine in applyFill
        return null
    }

    suspend fun preparePlanFor(profile: Profile): FillPlan {
        val site = repo.getSite(SITE_ID_IVSF_GSIA)
        val mappings = site?.fieldMappings.orEmpty()
        val values = repo.profileFieldValues(profile)
        val docs = repo.listDocuments(profile.id)
        val hasDoc = docs.any { it.type == DOC_TAZKIRA && it.uriOrPath.isNotBlank() }
        return FormFillPlanner.plan(profile, mappings, values, hasDoc)
    }

    fun buildPreview() {
        viewModelScope.launch {
            refreshQueueAndActive()
            val p = activeProfile.value
            if (p == null) {
                flashMessage("پروفایل فعال نیست")
                return@launch
            }
            fillPlan.value = preparePlanFor(p)
            showPreview.value = true
        }
    }

    fun hidePreview() {
        showPreview.value = false
        fillPlan.value = null
    }

    /**
     * پر کردن فرم برای پروفایل فعلی؛ بعد از اعمال، پیش‌نمایش بسته و فقط «OK» کوتاه نشان داده می‌شود.
     * [onJs] باید JS را روی WebView اجرا کند و نتیجه را برگرداند.
     */
    fun applyFill(onJs: (String, (String?) -> Unit) -> Unit) {
        viewModelScope.launch {
            val p = activeProfile.value
            if (p == null) {
                flashMessage("پروفایل فعال نیست")
                return@launch
            }
            val plan = preparePlanFor(p)
            fillPlan.value = plan
            if (plan.okCount == 0) {
                flashMessage("فیلدی برای پر کردن نبود")
                showPreview.value = false
                return@launch
            }
            val js = FormFillPlanner.buildFillJavaScript(plan)
            onJs(js) { _ ->
                viewModelScope.launch {
                    showPreview.value = false
                    fillPlan.value = null
                    flashMessage("OK · ${p.displayName}")
                }
            }
        }
    }

    /**
     * پر کردن همه نفرات صف به نوبت:
     * برای هر نفر: فعال‌سازی → آماده‌سازی plan → JS → OK کوتاه → نفر بعد + بارگذاری مجدد فرم.
     */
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
                    queueIndex.value = i
                    val p = q[i]
                    repo.setActive(p.id)
                    activeProfile.value = p
                    val docs = repo.listDocuments(p.id)
                    tazkiraUri.value = docs.firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath

                    if (i > 0) {
                        onNeedReload()
                        delay(1800) // فرصت لود فرم برای نفر بعد
                    }

                    val plan = preparePlanFor(p)
                    if (plan.okCount == 0) {
                        flashMessage("رد شد: ${p.displayName}")
                        delay(600)
                        continue
                    }
                    val js = FormFillPlanner.buildFillJavaScript(plan)
                    var done = false
                    onJs(js) { done = true }
                    // صبر کوتاه برای اتمام evaluateJavascript
                    var wait = 0
                    while (!done && wait < 40) {
                        delay(50)
                        wait++
                    }
                    showPreview.value = false
                    fillPlan.value = null
                    flashMessage("OK · ${i + 1}/${q.size} · ${p.displayName}")
                    delay(900)
                }
                flashMessage("تمام شد · ${q.size} نفر")
            } finally {
                batchRunning.value = false
            }
        }
    }

    fun onFillResult(@Suppress("UNUSED_PARAMETER") raw: String?) {
        // نتیجهٔ جزئی فیلدها را نشان نمی‌دهیم؛ فقط OK کوتاه
        showPreview.value = false
        fillPlan.value = null
        val name = activeProfile.value?.displayName.orEmpty()
        flashMessage(if (name.isBlank()) "OK" else "OK · $name")
    }

    private fun flashMessage(text: String, millis: Long = 1600) {
        hideMessageJob?.cancel()
        message.value = text
        hideMessageJob = viewModelScope.launch {
            delay(millis)
            if (message.value == text) message.value = null
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { BrowserViewModel(ProfilesGraph.repository(context)) }
        }
    }
}
