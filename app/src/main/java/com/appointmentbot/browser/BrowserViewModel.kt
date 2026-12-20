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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** آدرس رسمی فرم نوبت IVSF/GSIA */
const val DEFAULT_FORM_URL = "https://ivsf.gsia.gov.af/appointment_form"

data class BrowserUiState(
    val url: String = DEFAULT_FORM_URL,
    val activeProfile: Profile? = null,
    val fillPlan: FillPlan? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val pageError: String? = null,
    val tazkiraUri: String? = null,
    val showPreview: Boolean = false,
    val shouldLoadUrl: String? = null,
)

class BrowserViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val url = MutableStateFlow(DEFAULT_FORM_URL)
    private val activeProfile = MutableStateFlow<Profile?>(null)
    private val fillPlan = MutableStateFlow<FillPlan?>(null)
    private val loading = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val pageError = MutableStateFlow<String?>(null)
    private val tazkiraUri = MutableStateFlow<String?>(null)
    private val showPreview = MutableStateFlow(false)
    private val shouldLoadUrl = MutableStateFlow<String?>(DEFAULT_FORM_URL)

    private val core = combine(url, activeProfile, fillPlan) { u, p, f -> Triple(u, p, f) }
    private val flags = combine(loading, message, pageError) { l, m, e -> Triple(l, m, e) }
    private val extra = combine(tazkiraUri, showPreview, shouldLoadUrl) { t, s, load -> Triple(t, s, load) }

    val uiState: StateFlow<BrowserUiState> = combine(core, flags, extra) { c, f, e ->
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
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    fun bootstrap() {
        viewModelScope.launch {
            repo.ensureDefaultSiteMapping()
            refreshActive()
            // ensure default form URL is queued for first load
            if (url.value.isBlank()) url.value = DEFAULT_FORM_URL
            if (shouldLoadUrl.value == null) shouldLoadUrl.value = url.value.ifBlank { DEFAULT_FORM_URL }
        }
    }

    fun setUrl(u: String) { url.value = u }

    fun requestLoad(target: String? = null) {
        val u = (target ?: url.value).trim().ifBlank { DEFAULT_FORM_URL }
        url.value = u
        pageError.value = null
        message.value = null
        shouldLoadUrl.value = u
    }

    fun consumeLoadRequest() {
        shouldLoadUrl.value = null
    }

    fun setLoading(v: Boolean) { loading.value = v }

    fun onPageError(err: String?) {
        pageError.value = err
        loading.value = false
    }

    fun refreshActive() {
        viewModelScope.launch {
            val id = repo.activeId.value
            val p = id?.let { repo.getFull(it) }
            activeProfile.value = p
            if (p != null) {
                val docs = repo.listDocuments(p.id)
                tazkiraUri.value = docs.firstOrNull { it.type == DOC_TAZKIRA }?.uriOrPath
            } else {
                tazkiraUri.value = null
            }
        }
    }

    fun togglePreview() {
        if (!showPreview.value) buildPreview() else showPreview.value = false
    }

    fun buildPreview() {
        viewModelScope.launch {
            refreshActive()
            val p = activeProfile.value
            if (p == null) {
                message.value = "پروفایل فعال انتخاب نشده. از بخش پروفایل‌ها یکی را فعال کنید."
                fillPlan.value = null
                showPreview.value = false
                return@launch
            }
            val site = repo.getSite(SITE_ID_IVSF_GSIA)
            val mappings = site?.fieldMappings.orEmpty()
            if (mappings.isEmpty()) {
                message.value = "نگاشت سایت یافت نشد."
                return@launch
            }
            val values = repo.profileFieldValues(p)
            val hasDoc = !tazkiraUri.value.isNullOrBlank()
            fillPlan.value = FormFillPlanner.plan(
                profile = p,
                mappings = mappings,
                fieldValues = values,
                hasTazkiraDocument = hasDoc,
            )
            showPreview.value = true
            message.value = "پیش‌نمایش آماده. «اعمال روی فرم» را بزنید؛ CAPTCHA بعد از Submit با CapMonster حل می‌شود."
        }
    }

    fun onFillResult(raw: String?) {
        val cleaned = raw?.trim()?.removeSurrounding("\"")?.replace("\\\"", "\"")
        message.value = if (cleaned.isNullOrBlank() || cleaned == "null") {
            "فیلدها اعمال شد. Submit را در صفحه بزنید؛ CAPTCHA بعد از ارسال ظاهر می‌شود."
        } else {
            "نتیجه پر کردن: $cleaned"
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { BrowserViewModel(ProfilesGraph.repository(context)) }
        }
    }
}
