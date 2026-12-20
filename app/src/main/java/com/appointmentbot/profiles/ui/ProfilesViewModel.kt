package com.appointmentbot.profiles.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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
    val query: String = "",
    val category: String = "",
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow("")

    private val profiles = combine(query, category) { q, c -> q to c }
        .flatMapLatest { (q, c) -> repo.observeProfiles(q, c) }

    val uiState: StateFlow<ProfilesUiState> =
        combine(profiles, repo.categories, repo.activeId, query, category) { p, cats, active, q, c ->
            ProfilesUiState(p, cats, active, q, c)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun setQuery(q: String) { query.value = q }
    fun setCategory(c: String) { category.value = if (category.value == c) "" else c }
    fun setActive(id: String?) = repo.setActive(id)
    fun delete(id: String) { viewModelScope.launch { repo.delete(id) } }

    /** Calls [onDone] with the validation errors (empty list = saved). */
    fun save(draft: ProfileDraft, onDone: (List<String>) -> Unit) {
        viewModelScope.launch {
            when (val r = repo.save(draft)) {
                is SaveResult.Saved -> onDone(emptyList())
                is SaveResult.Invalid -> onDone(r.errors)
            }
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { ProfilesViewModel(ProfilesGraph.repository(context)) }
        }
    }
}
