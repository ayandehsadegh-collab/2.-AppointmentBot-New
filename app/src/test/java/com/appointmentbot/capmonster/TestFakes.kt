package com.appointmentbot.capmonster

import com.appointmentbot.capmonster.api.CapMonsterApi
import com.appointmentbot.capmonster.api.CreateTaskRequest
import com.appointmentbot.capmonster.api.CreateTaskResponse
import com.appointmentbot.capmonster.api.GetBalanceRequest
import com.appointmentbot.capmonster.api.GetBalanceResponse
import com.appointmentbot.capmonster.api.GetTaskResultRequest
import com.appointmentbot.capmonster.api.GetTaskResultResponse
import com.appointmentbot.capmonster.data.CapMonsterSettings
import com.appointmentbot.capmonster.data.CapMonsterSettingsStore
import com.appointmentbot.capmonster.data.RequestHistoryStore
import com.appointmentbot.capmonster.model.CaptchaRequestRecord
import com.appointmentbot.capmonster.security.ApiKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeApi : CapMonsterApi {
    val createCalls = mutableListOf<CreateTaskRequest>()
    var resultCalls = 0
    var onCreate: suspend (CreateTaskRequest) -> CreateTaskResponse = { CreateTaskResponse(errorId = 0, taskId = 123) }
    var onResult: suspend (GetTaskResultRequest) -> GetTaskResultResponse = { GetTaskResultResponse(errorId = 0, status = "processing") }
    var onBalance: suspend (GetBalanceRequest) -> GetBalanceResponse = { GetBalanceResponse(errorId = 0, balance = 5.5) }

    override suspend fun createTask(body: CreateTaskRequest): CreateTaskResponse {
        createCalls += body
        return onCreate(body)
    }

    override suspend fun getTaskResult(body: GetTaskResultRequest): GetTaskResultResponse {
        resultCalls++
        return onResult(body)
    }

    override suspend fun getBalance(body: GetBalanceRequest): GetBalanceResponse = onBalance(body)
}

class InMemoryKeyStore(private var key: String? = null) : ApiKeyStore {
    override fun save(key: String) { this.key = key }
    override fun load(): String? = key
    override fun delete() { key = null }
    override fun exists(): Boolean = key != null
}

class InMemorySettings(initial: CapMonsterSettings = CapMonsterSettings()) : CapMonsterSettingsStore {
    private val state = MutableStateFlow(initial)
    override val settings: StateFlow<CapMonsterSettings> = state
    override fun update(transform: (CapMonsterSettings) -> CapMonsterSettings) { state.value = transform(state.value) }
}

class InMemoryHistory : RequestHistoryStore {
    private val state = MutableStateFlow<List<CaptchaRequestRecord>>(emptyList())
    override val records: Flow<List<CaptchaRequestRecord>> = state
    val snapshot: List<CaptchaRequestRecord> get() = state.value
    override suspend fun save(record: CaptchaRequestRecord) {
        val list = state.value.toMutableList()
        val i = list.indexOfFirst { it.id == record.id }
        if (i >= 0) list[i] = record else list.add(0, record)
        state.value = list
    }
    override suspend fun clear() { state.value = emptyList() }
}
