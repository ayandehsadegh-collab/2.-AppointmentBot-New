package com.appointmentbot.schedule

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appointmentbot.profiles.ProfileRepository
import com.appointmentbot.profiles.ProfilesGraph
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ScheduleViewModel(
    private val profileRepo: ProfileRepository,
    private val output: OutputStorage,
) : ViewModel() {

    private val _state = MutableStateFlow(ScheduleUiState())
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    private var countdownJob: Job? = null
    private var runJob: Job? = null

    @Volatile
    var executor: SubmitExecutor? = null

    init {
        refreshFolderState()
    }

    fun refreshFolderState() {
        _state.update {
            it.copy(
                folderDisplayName = output.getDisplayName(),
                folderOk = output.hasValidAccess(),
            )
        }
    }

    fun onFolderPicked(uri: Uri, displayName: String?) {
        output.setTreeUri(uri, displayName)
        refreshFolderState()
        emitLive(
            ActionLiveEvent(
                stage = "انتخاب پوشه",
                detail = displayName ?: uri.toString(),
            ),
        )
    }

    fun clearFolder() {
        output.clearTreeUri()
        refreshFolderState()
    }

    fun setHour(h: Int) = _state.update { it.copy(hour = h.coerceIn(0, 23)) }
    fun setMinute(m: Int) = _state.update { it.copy(minute = m.coerceIn(0, 59)) }
    fun setSecond(s: Int) = _state.update { it.copy(second = s.coerceIn(0, 59)) }

    fun arm() {
        if (_state.value.status == ScheduleStatus.COUNTDOWN || _state.value.status == ScheduleStatus.RUNNING) return
        val cfg = ScheduleConfig(_state.value.hour, _state.value.minute, _state.value.second)
        val target = cfg.targetEpochMs()
        _state.update {
            it.copy(
                status = ScheduleStatus.ARMED,
                targetMs = target,
                remainingMs = (target - System.currentTimeMillis()).coerceAtLeast(0),
                message = "زمان‌بندی برای ${cfg.label()} ثبت شد",
            )
        }
        emitLive(ActionLiveEvent(stage = ActionStages.WAITING_TIME, detail = cfg.label()))
        startCountdown()
    }

    fun cancel() {
        countdownJob?.cancel()
        runJob?.cancel()
        countdownJob = null
        runJob = null
        _state.update {
            it.copy(
                status = ScheduleStatus.CANCELLED,
                remainingMs = 0,
                message = "زمان‌بندی لغو شد",
            )
        }
        emitLive(ActionLiveEvent(stage = "لغو زمان‌بندی"))
    }

    fun resetToIdle() {
        cancel()
        _state.update { it.copy(status = ScheduleStatus.IDLE, message = null, targetMs = null) }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            _state.update { it.copy(status = ScheduleStatus.COUNTDOWN) }
            while (isActive) {
                val target = _state.value.targetMs ?: break
                val now = System.currentTimeMillis()
                val left = target - now
                if (left <= 0) {
                    _state.update { it.copy(remainingMs = 0) }
                    executeNow(RunMode.SCHEDULED)
                    break
                }
                _state.update { it.copy(remainingMs = left) }
                val sleep = when {
                    left > 5_000 -> 500L
                    left > 1_000 -> 100L
                    else -> 20L
                }
                delay(sleep)
            }
        }
    }

    fun runActionNow() {
        if (_state.value.status == ScheduleStatus.RUNNING) return
        executeNow(RunMode.IMMEDIATE)
    }

    private fun executeNow(mode: RunMode) {
        runJob?.cancel()
        runJob = viewModelScope.launch {
            val cfg = ScheduleConfig(_state.value.hour, _state.value.minute, _state.value.second)
            val target = _state.value.targetMs
            if (mode == RunMode.SCHEDULED && target != null) {
                var guard = 0
                while (System.currentTimeMillis() < target && guard < 2000) {
                    delay(1)
                    guard++
                }
            }
            val startedAt = System.currentTimeMillis()
            emitLive(ActionLiveEvent(stage = ActionStages.TIME_REACHED, detail = mode.name))
            _state.update {
                it.copy(
                    status = ScheduleStatus.RUNNING,
                    message = "اجرا در ${formatClock(startedAt)}",
                    lastRunAtMs = startedAt,
                )
            }

            if (!output.hasValidAccess()) {
                emitLive(
                    ActionLiveEvent(
                        stage = "هشدار پوشه",
                        detail = "پوشه ذخیره‌سازی انتخاب نشده یا دسترسی از بین رفته — HTML/لاگ ذخیره نمی‌شود",
                        isError = true,
                    ),
                )
            }

            val ex = executor
            if (ex == null) {
                val entry = ActionLogEntry(
                    startedAt, "-", "-", "SUBMIT", false,
                    "اجراکننده مرورگر ثبت نشده — تب مرورگر را باز کنید",
                )
                appendSummaryLog(entry)
                emitLive(ActionLiveEvent(stage = ActionStages.DONE_ERR, detail = entry.detail, isError = true))
                _state.update { it.copy(status = ScheduleStatus.FAILED, message = entry.detail) }
                return@launch
            }

            val ctx = ActionRunContext(
                mode = mode,
                scheduledLabel = if (mode == RunMode.SCHEDULED) cfg.label() else null,
                eventSink = { ev -> emitLive(ev) },
                output = if (output.hasValidAccess()) output else null,
            )

            val results = try {
                ex.runScheduledSubmit(startedAt, ctx)
            } catch (e: Exception) {
                emitLive(
                    ActionLiveEvent(
                        stage = ActionStages.DONE_ERR,
                        detail = e.message ?: e.javaClass.simpleName,
                        isError = true,
                    ),
                )
                listOf(
                    ActionLogEntry(
                        System.currentTimeMillis(), "-", "-", "SUBMIT", false,
                        e.message ?: e.javaClass.simpleName,
                    ),
                )
            }

            results.forEach { appendSummaryLog(it) }
            val allOk = results.isNotEmpty() && results.all { it.ok }
            _state.update {
                it.copy(
                    status = if (allOk) ScheduleStatus.SUCCESS else ScheduleStatus.FAILED,
                    message = if (allOk) "همه Actionها انجام شد" else "برخی عملیات ناموفق — گزارش زنده و خروجی را ببینید",
                )
            }
        }
    }

    private fun emitLive(event: ActionLiveEvent) {
        _state.update { st ->
            st.copy(liveEvents = (listOf(event) + st.liveEvents).take(300))
        }
    }

    private fun appendSummaryLog(entry: ActionLogEntry) {
        _state.update { it.copy(logs = (listOf(entry) + it.logs).take(100)) }
    }

    fun clearLiveEvents() {
        _state.update { it.copy(liveEvents = emptyList()) }
    }

    fun clearLogs() = _state.update { it.copy(logs = emptyList()) }

    private fun formatClock(ms: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return "%02d:%02d:%02d.%03d".format(
            c.get(java.util.Calendar.HOUR_OF_DAY),
            c.get(java.util.Calendar.MINUTE),
            c.get(java.util.Calendar.SECOND),
            c.get(java.util.Calendar.MILLISECOND),
        )
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer {
                ScheduleViewModel(
                    ProfilesGraph.repository(context),
                    OutputStorage(context.applicationContext),
                )
            }
        }
    }
}
