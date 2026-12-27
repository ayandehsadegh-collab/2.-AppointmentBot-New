package com.appointmentbot.automation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appointmentbot.capmonster.CapMonsterGraph
import com.appointmentbot.capmonster.data.CapMonsterRepository
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.ProfileRepository
import com.appointmentbot.profiles.ProfilesGraph
import com.appointmentbot.schedule.OutputStorage
import com.appointmentbot.schedule.ScheduleConfig
import com.appointmentbot.schedule.ScheduleStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class OpsUiState(
    val profiles: List<Profile> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val hour: Int = 9,
    val minute: Int = 0,
    val second: Int = 0,
    val scheduleStatus: ScheduleStatus = ScheduleStatus.IDLE,
    val remainingMs: Long = 0,
    val targetMs: Long? = null,
    val sharedTazkiraUri: String? = null,
    val sharedTazkiraName: String? = null,
    val folderOk: Boolean = false,
    val folderName: String? = null,
    val runtimes: List<ApplicantRuntime> = emptyList(),
    val running: Boolean = false,
    val message: String? = null,
    val capMonsterReady: Boolean = false,
)

class OpsViewModel(
    private val profileRepo: ProfileRepository,
    private val capMonster: CapMonsterRepository,
    private val output: OutputStorage,
    private val appContext: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(OpsUiState())
    val state: StateFlow<OpsUiState> = _state.asStateFlow()

    private var countdownJob: Job? = null
    private var runJob: Job? = null
    @Volatile private var stopFlag = false

    private val engine by lazy {
        BackgroundFormEngine(appContext, profileRepo, capMonster, output)
    }

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            profileRepo.ensureDefaultSiteMapping()
            val all = profileRepo.getAll().filter { it.readable }
            _state.update {
                it.copy(
                    profiles = all,
                    folderOk = output.hasValidAccess(),
                    folderName = output.getDisplayName(),
                    capMonsterReady = capMonster.settings.value.enabled && capMonster.hasApiKey(),
                )
            }
        }
    }

    fun toggleSelect(id: String) {
        _state.update { st ->
            val next = st.selectedIds.toMutableSet()
            if (!next.add(id)) next.remove(id)
            st.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        _state.update { it.copy(selectedIds = it.profiles.map { p -> p.id }.toSet()) }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedIds = emptySet()) }
    }

    fun setHour(h: Int) = _state.update { it.copy(hour = h.coerceIn(0, 23)) }
    fun setMinute(m: Int) = _state.update { it.copy(minute = m.coerceIn(0, 59)) }
    fun setSecond(s: Int) = _state.update { it.copy(second = s.coerceIn(0, 59)) }

    fun setSharedTazkira(uri: Uri, name: String?) {
        _state.update {
            it.copy(sharedTazkiraUri = uri.toString(), sharedTazkiraName = name ?: uri.lastPathSegment)
        }
    }

    fun onFolderPicked(uri: Uri, name: String?) {
        output.setTreeUri(uri, name)
        _state.update { it.copy(folderOk = output.hasValidAccess(), folderName = output.getDisplayName()) }
    }

    fun toggleExpand(profileId: String) {
        _state.update { st ->
            st.copy(
                runtimes = st.runtimes.map {
                    if (it.profileId == profileId) it.copy(expanded = !it.expanded) else it
                },
            )
        }
    }

    fun armSchedule() {
        if (_state.value.running) return
        val cfg = ScheduleConfig(_state.value.hour, _state.value.minute, _state.value.second)
        val target = cfg.targetEpochMs()
        _state.update {
            it.copy(
                scheduleStatus = ScheduleStatus.COUNTDOWN,
                targetMs = target,
                remainingMs = (target - System.currentTimeMillis()).coerceAtLeast(0),
                message = "زمان‌بندی ${cfg.label()}",
            )
        }
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (isActive) {
                val t = _state.value.targetMs ?: break
                val left = t - System.currentTimeMillis()
                if (left <= 0) {
                    _state.update { it.copy(remainingMs = 0, scheduleStatus = ScheduleStatus.RUNNING) }
                    startRun(scheduled = true)
                    break
                }
                _state.update { it.copy(remainingMs = left) }
                delay(if (left > 2000) 200 else 50)
            }
        }
    }

    fun cancelSchedule() {
        countdownJob?.cancel()
        _state.update { it.copy(scheduleStatus = ScheduleStatus.CANCELLED, remainingMs = 0, message = "لغو شد") }
    }

    fun stopRun() {
        stopFlag = true
        runJob?.cancel()
        _state.update { st ->
            st.copy(
                running = false,
                scheduleStatus = ScheduleStatus.CANCELLED,
                runtimes = st.runtimes.map {
                    if (it.status != ApplicantStatus.TICKET_RECEIVED &&
                        it.status != ApplicantStatus.BOOKED &&
                        it.status != ApplicantStatus.READY
                    ) it.withStatus(ApplicantStatus.STOPPED) else it
                },
                message = "توقف درخواست شد",
            )
        }
    }

    fun fillFormsOnly() {
        if (_state.value.running) return
        viewModelScope.launch {
            val ids = _state.value.selectedIds.ifEmpty { return@launch }
            val list = _state.value.profiles.filter { it.id in ids }
            val uri = _state.value.sharedTazkiraUri?.let { Uri.parse(it) }
            val rts = mutableListOf<ApplicantRuntime>()
            list.forEach { p ->
                val r = engine.prepareFormOnly(p, uri) { updated ->
                    // live update single
                    _state.update { st ->
                        val map = (st.runtimes.associateBy { it.profileId } + (updated.profileId to updated))
                        st.copy(runtimes = list.mapNotNull { map[it.id] })
                    }
                }
                rts += r
            }
            _state.update { it.copy(runtimes = rts, message = "تکمیل فرم (بدون ارسال) انجام شد") }
        }
    }

    fun startRunNow() = startRun(scheduled = false)

    private fun startRun(scheduled: Boolean) {
        if (_state.value.running) return
        stopFlag = false
        runJob?.cancel()
        runJob = viewModelScope.launch {
            val st0 = _state.value
            if (!st0.folderOk) {
                _state.update { it.copy(message = "پوشه ذخیره‌سازی انتخاب نشده") }
            }
            val ids = st0.selectedIds.ifEmpty {
                _state.update { it.copy(message = "هیچ متقاضی انتخاب نشده") }
                return@launch
            }
            val list = st0.profiles.filter { it.id in ids }
            val uri = st0.sharedTazkiraUri?.let { Uri.parse(it) }
            if (uri == null) {
                _state.update { it.copy(message = "هشدار: تصویر تذکره مشترک انتخاب نشده") }
            }
            _state.update {
                it.copy(
                    running = true,
                    scheduleStatus = ScheduleStatus.RUNNING,
                    runtimes = list.map { p -> ApplicantRuntime(p.id, p.displayName) },
                    message = if (scheduled) "شروع در ساعت هدف" else "شروع فوری",
                )
            }
            list.forEach { p ->
                if (stopFlag) return@forEach
                engine.runSubmit(
                    profile = p,
                    sharedTazkiraUri = uri,
                    onStatus = { updated ->
                        _state.update { st ->
                            st.copy(
                                runtimes = st.runtimes.map { if (it.profileId == updated.profileId) updated else it },
                            )
                        }
                    },
                    stopped = { stopFlag },
                )
            }
            _state.update {
                it.copy(
                    running = false,
                    scheduleStatus = ScheduleStatus.SUCCESS,
                    message = "پایان صف متقاضیان",
                )
            }
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer {
                val app = context.applicationContext
                OpsViewModel(
                    ProfilesGraph.repository(app),
                    CapMonsterGraph.repository(app),
                    OutputStorage(app),
                    app,
                )
            }
        }
    }
}
