package com.appointmentbot.capmonster.data

import android.content.Context
import com.appointmentbot.capmonster.api.CapMonsterApiFactory
import com.appointmentbot.capmonster.model.CaptchaRequestRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** Non-secret settings. [authorizedHosts] = sites the user confirmed allow automated captcha solving. */
data class CapMonsterSettings(
    val enabled: Boolean = false,
    val authorizedHosts: Set<String> = emptySet(),
)

interface CapMonsterSettingsStore {
    val settings: StateFlow<CapMonsterSettings>
    fun update(transform: (CapMonsterSettings) -> CapMonsterSettings)
}

class SharedPrefsCapMonsterSettingsStore(context: Context) : CapMonsterSettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences("capmonster_settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        CapMonsterSettings(
            enabled = prefs.getBoolean("enabled", false),
            authorizedHosts = prefs.getStringSet("hosts", emptySet())?.toSet() ?: emptySet(),
        ),
    )
    override val settings: StateFlow<CapMonsterSettings> = state

    @Synchronized
    override fun update(transform: (CapMonsterSettings) -> CapMonsterSettings) {
        val next = transform(state.value)
        prefs.edit()
            .putBoolean("enabled", next.enabled)
            .putStringSet("hosts", HashSet(next.authorizedHosts))
            .apply()
        state.value = next
    }
}

/** Request report. Holds no secrets (see [CaptchaRequestRecord]). Will move to Room in stage 1. */
interface RequestHistoryStore {
    val records: Flow<List<CaptchaRequestRecord>>
    suspend fun save(record: CaptchaRequestRecord)
    suspend fun clear()
}

class FileRequestHistoryStore(
    private val file: File,
    private val maxRecords: Int = 200,
) : RequestHistoryStore {
    private val mutex = Mutex()
    private val serializer = ListSerializer(CaptchaRequestRecord.serializer())
    private val state = MutableStateFlow(load())
    override val records: Flow<List<CaptchaRequestRecord>> = state

    override suspend fun save(record: CaptchaRequestRecord) = mutex.withLock {
        val list = state.value.toMutableList()
        val index = list.indexOfFirst { it.id == record.id }
        if (index >= 0) list[index] = record else list.add(0, record)
        val trimmed = list.take(maxRecords)
        state.value = trimmed
        persist(trimmed)
    }

    override suspend fun clear() = mutex.withLock {
        state.value = emptyList()
        persist(emptyList())
    }

    private suspend fun persist(list: List<CaptchaRequestRecord>) = withContext(Dispatchers.IO) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(CapMonsterApiFactory.json.encodeToString(serializer, list))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun load(): List<CaptchaRequestRecord> = try {
        if (file.exists()) CapMonsterApiFactory.json.decodeFromString(serializer, file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }
}
