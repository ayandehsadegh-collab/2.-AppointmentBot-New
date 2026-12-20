package com.appointmentbot.profiles.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appointmentbot.profiles.DuplicatePolicy
import com.appointmentbot.profiles.ImportPreview
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.ProfileDocument
import com.appointmentbot.profiles.ProfileDraft
import com.appointmentbot.profiles.ProfileRepository
import com.appointmentbot.profiles.ProfilesGraph
import com.appointmentbot.profiles.SaveResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfilesUiState(
    val profiles: List<Profile> = emptyList(),
    val categories: List<String> = emptyList(),
    val activeId: String? = null,
    val query: String = "",
    val category: String = "",
    val exportJson: String? = null,
    val importPreview: ImportPreview? = null,
    val importMessage: String? = null,
    val busy: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow("")
    private val exportJson = MutableStateFlow<String?>(null)
    private val importPreview = MutableStateFlow<ImportPreview?>(null)
    private val importMessage = MutableStateFlow<String?>(null)
    private val busy = MutableStateFlow(false)

    private val profiles = combine(query, category) { q, c -> q to c }
        .flatMapLatest { (q, c) -> repo.observeProfiles(q, c) }

    val uiState: StateFlow<ProfilesUiState> =
        combine(
            profiles, repo.categories, repo.activeId, query, category,
            exportJson, importPreview, importMessage, busy,
        ) { values ->
            @Suppress("UNCHECKED_CAST")
            ProfilesUiState(
                profiles = values[0] as List<Profile>,
                categories = values[1] as List<String>,
                activeId = values[2] as String?,
                query = values[3] as String,
                category = values[4] as String,
                exportJson = values[5] as String?,
                importPreview = values[6] as ImportPreview?,
                importMessage = values[7] as String?,
                busy = values[8] as Boolean,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun setQuery(q: String) { query.value = q }
    fun setCategory(c: String) { category.value = if (category.value == c) "" else c }
    fun setActive(id: String?) = repo.setActive(id)
    fun delete(id: String) { viewModelScope.launch { repo.delete(id) } }
    fun clearExport() { exportJson.value = null }
    fun clearImport() { importPreview.value = null; importMessage.value = null }

    fun save(draft: ProfileDraft, onDone: (List<String>) -> Unit) {
        viewModelScope.launch {
            when (val r = repo.save(draft)) {
                is SaveResult.Saved -> onDone(emptyList())
                is SaveResult.Invalid -> onDone(r.errors)
            }
        }
    }

    fun exportAll() {
        viewModelScope.launch {
            busy.value = true
            try {
                exportJson.value = repo.exportJson()
            } finally {
                busy.value = false
            }
        }
    }

    fun loadImportJson(raw: String, fileName: String = "import.json") {
        viewModelScope.launch {
            busy.value = true
            importMessage.value = null
            try {
                val parsed = repo.parseImportJson(raw)
                if (parsed.isFailure) {
                    importMessage.value = parsed.exceptionOrNull()?.message ?: "خطا در خواندن JSON"
                    importPreview.value = null
                } else {
                    importPreview.value = repo.prepareImport(parsed.getOrThrow())
                }
            } finally {
                busy.value = false
            }
        }
    }

    fun applyImport(policy: DuplicatePolicy) {
        val preview = importPreview.value ?: return
        viewModelScope.launch {
            busy.value = true
            try {
                val (ok, err) = repo.applyImport(preview, policy)
                importMessage.value = "وارد شد: $ok موفق، $err ناموفق"
                importPreview.value = null
            } finally {
                busy.value = false
            }
        }
    }

    fun addDocument(profileId: String, type: String, label: String, uri: String, mime: String, onDone: () -> Unit) {
        viewModelScope.launch {
            repo.addDocument(profileId, type, label, uri, mime)
            onDone()
        }
    }

    fun deleteDocument(id: String) {
        viewModelScope.launch { repo.deleteDocument(id) }
    }

    fun observeDocuments(profileId: String) = repo.observeDocuments(profileId)

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { ProfilesViewModel(ProfilesGraph.repository(context)) }
        }
    }
}
