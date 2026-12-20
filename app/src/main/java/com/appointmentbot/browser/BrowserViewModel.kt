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

data class BrowserUiState(
    val url: String = "",
    val activeProfile: Profile? = null,
    val fillPlan: FillPlan? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val tazkiraUri: String? = null,
)

class BrowserViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val url = MutableStateFlow("")
    private val activeProfile = MutableStateFlow<Profile?>(null)
    private val fillPlan = MutableStateFlow<FillPlan?>(null)
    private val loading = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val tazkiraUri = MutableStateFlow<String?>(null)

    private val core = combine(url, activeProfile, fillPlan) { u, p, f -> Triple(u, p, f) }
    private val flags = combine(loading, message, tazkiraUri) { l, m, t -> Triple(l, m, t) }

    val uiState: StateFlow<BrowserUiState> = combine(core, flags) { c, f ->
        BrowserUiState(
            url = c.first,
            activeProfile = c.second,
            fillPlan = c.third,
            loading = f.first,
            message = f.second,
            tazkiraUri = f.third,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    fun bootstrap() {
        viewModelScope.launch {
            repo.ensureDefaultSiteMapping()
            refreshActive()
        }
    }

    fun setUrl(u: String) { url.value = u }
    fun setLoading(v: Boolean) { loading.value = v }
    fun onNavigating() { message.value = null }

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

    fun buildPreview() {
        viewModelScope.launch {
            refreshActive()
            val p = activeProfile.value
            if (p == null) {
                message.value = "پروفایل فعال انتخاب نشده است."
                fillPlan.value = null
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
            message.value = "پیش‌نمایش آماده است. پس از بررسی، «اعمال روی فرم» را بزنید."
        }
    }

    fun onFillResult(raw: String?) {
        val cleaned = raw?.trim()?.removeSurrounding("\"")?.replace("\\\"", "\"")
        message.value = if (cleaned.isNullOrBlank() || cleaned == "null") {
            "اعمال انجام شد."
        } else {
            "نتیجه پر کردن فرم: $cleaned"
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { BrowserViewModel(ProfilesGraph.repository(context)) }
        }
    }
}
