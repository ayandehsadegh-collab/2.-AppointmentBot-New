package com.appointmentbot.profiles.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appointmentbot.profiles.DOC_TAZKIRA
import com.appointmentbot.profiles.DuplicatePolicy
import com.appointmentbot.profiles.ExcelCsvSupport
import com.appointmentbot.profiles.ImportPreview
import com.appointmentbot.profiles.ImportPreviewRow
import com.appointmentbot.profiles.ImportRowStatus
import com.appointmentbot.profiles.Profile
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
    val queueIds: List<String> = emptyList(),
    val query: String = "",
    val category: String = "",
    val exportJson: String? = null,
    val exportCsv: String? = null,
    val importPreview: ImportPreview? = null,
    val importMessage: String? = null,
    val busy: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow("")
    private val exportJson = MutableStateFlow<String?>(null)
    private val exportCsv = MutableStateFlow<String?>(null)
    private val importPreview = MutableStateFlow<ImportPreview?>(null)
    private val importMessage = MutableStateFlow<String?>(null)
    private val busy = MutableStateFlow(false)

    private val profiles = combine(query, category) { q, c -> q to c }
        .flatMapLatest { (q, c) -> repo.observeProfiles(q, c) }

    private val listState = combine(
        profiles, repo.categories, repo.activeId, repo.queueIds, query, category,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ProfilesUiState(
            profiles = values[0] as List<Profile>,
            categories = values[1] as List<String>,
            activeId = values[2] as String?,
            queueIds = values[3] as List<String>,
            query = values[4] as String,
            category = values[5] as String,
        )
    }

    // safer nested combine for 6 flows
    private val listCore = combine(profiles, repo.categories, repo.activeId) { p, c, a -> Triple(p, c, a) }
    private val listMeta = combine(repo.queueIds, query, category) { q, qq, cat -> Triple(q, qq, cat) }
    private val listMerged = combine(listCore, listMeta) { core, meta ->
        ProfilesUiState(
            profiles = core.first,
            categories = core.second,
            activeId = core.third,
            queueIds = meta.first,
            query = meta.second,
            category = meta.third,
        )
    }

    private val exportState = combine(exportJson, exportCsv) { j, c -> j to c }

    val uiState: StateFlow<ProfilesUiState> =
        combine(listMerged, exportState, importPreview, importMessage, busy) { base, exp, prev, msg, b ->
            base.copy(
                exportJson = exp.first,
                exportCsv = exp.second,
                importPreview = prev,
                importMessage = msg,
                busy = b,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun ensureDefaultMapping() {
        viewModelScope.launch { repo.ensureDefaultSiteMapping() }
    }

    fun setQuery(q: String) { query.value = q }
    fun setCategory(c: String) { category.value = if (category.value == c) "" else c }
    fun setActive(id: String?) = repo.setActive(id)
    fun delete(id: String) { viewModelScope.launch { repo.delete(id) } }
    fun clearExport() { exportJson.value = null; exportCsv.value = null }
    fun clearImport() { importPreview.value = null; importMessage.value = null }

    fun activateAll() {
        viewModelScope.launch {
            repo.activateAll()
            importMessage.value = "همه پروفایل‌ها در صف فعال شدند."
        }
    }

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
                exportCsv.value = ExcelCsvSupport.exportCsv(repo.getAll().filter { it.readable })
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

    fun loadImportCsv(raw: String, fileName: String = "import.csv") {
        viewModelScope.launch {
            busy.value = true
            importMessage.value = null
            try {
                val drafts = ExcelCsvSupport.parseCsv(raw)
                if (drafts.isEmpty()) {
                    importMessage.value = "هیچ ردیفی در CSV نبود."
                    importPreview.value = null
                    return@launch
                }
                val rows = drafts.mapIndexed { i, draft ->
                    val errors = repo.validate(draft.copy(displayName = draft.displayName.ifBlank { "پروفایل ${i + 1}" }))
                    val isEmpty = listOf(draft.name, draft.surname, draft.phoneNumber, draft.emailAddress).all { it.isBlank() }
                    ImportPreviewRow(
                        index = i,
                        draft = draft.copy(displayName = draft.displayName.ifBlank { "پروفایل ${i + 1}" }),
                        status = when {
                            isEmpty -> ImportRowStatus.EMPTY
                            errors.isNotEmpty() -> ImportRowStatus.INVALID
                            else -> ImportRowStatus.OK
                        },
                        message = errors.joinToString("؛ "),
                    )
                }
                importPreview.value = repo.prepareImport(ImportPreview(rows = rows, version = 2))
            } catch (e: Exception) {
                importMessage.value = e.message ?: "خطا در خواندن CSV"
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

    fun attachTazkira(profileId: String, uri: String, mime: String) {
        addDocument(profileId, DOC_TAZKIRA, "تذکره", uri, mime) {
            importMessage.value = "مدرک تذکره به پروفایل متصل شد."
        }
    }

    fun deleteDocument(id: String) {
        viewModelScope.launch { repo.deleteDocument(id) }
    }

    fun observeDocuments(profileId: String) = repo.observeDocuments(profileId)

    fun templateCsv(): String = ExcelCsvSupport.templateCsv()

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { ProfilesViewModel(ProfilesGraph.repository(context)) }
        }
    }
}
