package com.appointmentbot.schedule

import android.content.Context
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

/**
 * Precise wall-clock schedule for SUBMIT.
 * Actual click is performed by [SubmitExecutor] registered from Browser (has WebView).
 */
class ScheduleViewModel(
    private val profileRepo: ProfileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ScheduleUiState())
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    private var countdownJob: Job? = null
    private var runJob: Job? = null

    @Volatile
    var executor: SubmitExecutor? = null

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
                    executeNow()
                    break
                }
                _state.update { it.copy(remainingMs = left) }
                // sleep in small slices near the end for better precision
                val sleep = when {
                    left > 5_000 -> 500L
                    left > 1_000 -> 100L
                    else -> 20L
                }
                delay(sleep)
            }
        }
    }

    /** Busy-wait the last few ms for tighter accuracy, then run. */
    private fun executeNow() {
        runJob?.cancel()
        runJob = viewModelScope.launch {
            val target = _state.value.targetMs ?: System.currentTimeMillis()
            // spin until target (cap 2s to avoid ANR on main — we are on Default dispatcher via scope)
            var guard = 0
            while (System.currentTimeMillis() < target && guard < 2000) {
                delay(1)
                guard++
            }
            val startedAt = System.currentTimeMillis()
            _state.update {
                it.copy(
                    status = ScheduleStatus.RUNNING,
                    message = "اجرا در ${formatClock(startedAt)}",
                    lastRunAtMs = startedAt,
                )
            }
            val ex = executor
            if (ex == null) {
                appendLog(
                    ActionLogEntry(
                        atMs = startedAt,
                        profileId = "-",
                        profileName = "-",
                        action = "SUBMIT",
                        ok = false,
                        detail = "اجراکننده مرورگر ثبت نشده — به تب مرورگر بروید و صفحه فرم را باز کنید",
                    ),
                )
                _state.update {
                    it.copy(status = ScheduleStatus.FAILED, message = "اجراکننده WebView موجود نیست")
                }
                return@launch
            }
            val results = try {
                ex.runScheduledSubmit(startedAt)
            } catch (e: Exception) {
                listOf(
                    ActionLogEntry(
                        atMs = System.currentTimeMillis(),
                        profileId = "-",
                        profileName = "-",
                        action = "SUBMIT",
                        ok = false,
                        detail = e.message ?: e.javaClass.simpleName,
                    ),
                )
            }
            results.forEach { appendLog(it) }
            val allOk = results.isNotEmpty() && results.all { it.ok }
            _state.update {
                it.copy(
                    status = if (allOk) ScheduleStatus.SUCCESS else ScheduleStatus.FAILED,
                    message = if (allOk) "همه Submitها انجام شد" else "برخی عملیات ناموفق بودند — خروجی را ببینید",
                )
            }
        }
    }

    fun runActionNow() {
        if (_state.value.status == ScheduleStatus.RUNNING) return
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            _state.update {
                it.copy(status = ScheduleStatus.RUNNING, message = "اجرای فوری Action…", lastRunAtMs = startedAt)
            }
            val ex = executor
            if (ex == null) {
                appendLog(
                    ActionLogEntry(
                        atMs = startedAt,
                        profileId = "-",
                        profileName = "-",
                        action = "ACTION",
                        ok = false,
                        detail = "WebView ثبت نشده — تب مرورگر را باز کنید",
                    ),
                )
                _state.update { it.copy(status = ScheduleStatus.FAILED, message = "اجراکننده موجود نیست") }
                return@launch
            }
            val results = try {
                ex.runScheduledSubmit(startedAt)
            } catch (e: Exception) {
                listOf(
                    ActionLogEntry(
                        atMs = System.currentTimeMillis(),
                        profileId = "-",
                        profileName = "-",
                        action = "ACTION",
                        ok = false,
                        detail = e.message ?: e.javaClass.simpleName,
                    ),
                )
            }
            results.forEach { appendLog(it) }
            val allOk = results.isNotEmpty() && results.all { it.ok }
            _state.update {
                it.copy(
                    status = if (allOk) ScheduleStatus.SUCCESS else ScheduleStatus.FAILED,
                    message = if (allOk) "Action موفق" else "Action ناموفق — جزئیات در خروجی",
                )
            }
        }
    }

    private fun appendLog(entry: ActionLogEntry) {
        _state.update { it.copy(logs = (listOf(entry) + it.logs).take(100)) }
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
            initializer { ScheduleViewModel(ProfilesGraph.repository(context)) }
        }
    }
}

/** Implemented by Browser layer that owns the WebView. */
interface SubmitExecutor {
    suspend fun runScheduledSubmit(startedAtMs: Long): List<ActionLogEntry>
}
