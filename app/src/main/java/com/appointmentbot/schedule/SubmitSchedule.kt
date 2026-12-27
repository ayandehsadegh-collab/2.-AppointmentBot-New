package com.appointmentbot.schedule

import java.util.Calendar

enum class ScheduleStatus {
    IDLE,
    ARMED,
    COUNTDOWN,
    RUNNING,
    SUCCESS,
    FAILED,
    CANCELLED,
}

data class ScheduleConfig(
    val hour: Int = 0,
    val minute: Int = 0,
    val second: Int = 0,
    /** If true, target is next occurrence of H:M:S today or tomorrow. */
    val useTodayOrNext: Boolean = true,
) {
    fun targetEpochMs(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, second.coerceIn(0, 59))
            set(Calendar.MILLISECOND, 0)
        }
        var target = cal.timeInMillis
        if (target <= nowMs) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            target = cal.timeInMillis
        }
        return target
    }

    fun label(): String =
        "%02d:%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59), second.coerceIn(0, 59))
}

data class ActionLogEntry(
    val atMs: Long,
    val profileId: String,
    val profileName: String,
    val action: String,
    val ok: Boolean,
    val detail: String,
)

data class ScheduleUiState(
    val hour: Int = 9,
    val minute: Int = 0,
    val second: Int = 0,
    val status: ScheduleStatus = ScheduleStatus.IDLE,
    val targetMs: Long? = null,
    val remainingMs: Long = 0,
    val message: String? = null,
    val logs: List<ActionLogEntry> = emptyList(),
    val lastRunAtMs: Long? = null,
)
