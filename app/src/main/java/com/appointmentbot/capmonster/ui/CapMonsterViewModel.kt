package com.appointmentbot.capmonster.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appointmentbot.capmonster.CapMonsterGraph
import com.appointmentbot.capmonster.data.CapMonsterRepository
import com.appointmentbot.capmonster.model.CaptchaRequestRecord
import com.appointmentbot.capmonster.model.ConnectionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ConnectionUiState {
    data object Idle : ConnectionUiState
    data object Checking : ConnectionUiState
    data class Connected(val balance: Double) : ConnectionUiState
    data class Failed(val message: String) : ConnectionUiState
}

data class CapMonsterUiState(
    val hasKey: Boolean = false,
    val enabled: Boolean = false,
    val authorizedHosts: List<String> = emptyList(),
    val connection: ConnectionUiState = ConnectionUiState.Idle,
    val history: List<CaptchaRequestRecord> = emptyList(),
    val notice: String? = null,
)

/** The API key is only ever passed in (saveKey); it is never held in or emitted via UI state. */
class CapMonsterViewModel(private val repo: CapMonsterRepository) : ViewModel() {

    private data class Local(
        val hasKey: Boolean,
        val connection: ConnectionUiState = ConnectionUiState.Idle,
        val notice: String? = null,
    )

    private val local = MutableStateFlow(Local(hasKey = repo.hasApiKey()))

    val uiState: StateFlow<CapMonsterUiState> =
        combine(repo.settings, repo.history, local) { settings, history, l ->
            CapMonsterUiState(
                hasKey = l.hasKey,
                enabled = settings.enabled,
                authorizedHosts = settings.authorizedHosts.sorted(),
                connection = l.connection,
                history = history,
                notice = l.notice,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CapMonsterUiState(hasKey = repo.hasApiKey()))

    fun saveKey(raw: String) {
        if (repo.saveApiKey(raw)) {
            local.update { it.copy(hasKey = true, connection = ConnectionUiState.Idle, notice = "کلید API به‌صورت امن ذخیره شد.") }
        } else {
            local.update { it.copy(notice = "کلید نامعتبر است یا ذخیرهٔ امن انجام نشد.") }
        }
    }

    fun deleteKey() {
        repo.deleteApiKey()
        local.update { it.copy(hasKey = false, connection = ConnectionUiState.Idle, notice = "کلید API حذف و اتصال غیرفعال شد.") }
    }

    fun checkConnection() {
        local.update { it.copy(connection = ConnectionUiState.Checking, notice = null) }
        viewModelScope.launch {
            val state = when (val r = repo.checkConnection()) {
                is ConnectionResult.Connected -> ConnectionUiState.Connected(r.balance)
                is ConnectionResult.Failed -> ConnectionUiState.Failed(r.message)
            }
            local.update { it.copy(connection = state) }
        }
    }

    fun setEnabled(enabled: Boolean) = repo.setEnabled(enabled)

    fun addHost(raw: String) {
        if (!repo.authorizeHost(raw)) {
            local.update { it.copy(notice = "نشانی سایت نامعتبر است (مثلاً example.com).") }
        } else {
            local.update { it.copy(notice = null) }
        }
    }

    fun removeHost(host: String) = repo.revokeHost(host)

    fun clearHistory() {
        viewModelScope.launch { repo.clearHistory() }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { CapMonsterViewModel(CapMonsterGraph.repository(context)) }
        }
    }
}
