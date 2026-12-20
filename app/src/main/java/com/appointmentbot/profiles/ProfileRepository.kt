package com.appointmentbot.profiles

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

data class Profile(
    val id: String,
    val displayName: String,
    val category: String,
    val firstName: String = "",
    val lastName: String = "",
    val nationalId: String = "",
    val phone: String = "",
    val email: String = "",
    val birthDate: String = "",
    val notes: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** False when the encrypted part could not be decrypted (e.g. keystore key lost). */
    val readable: Boolean = true,
) {
    override fun toString() = "Profile(id=$id, displayName=$displayName, category=$category, sensitive=<hidden>)"
}

/** Input for create/edit. [id] == null creates a new profile. */
data class ProfileDraft(
    val id: String? = null,
    val displayName: String = "",
    val category: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val nationalId: String = "",
    val phone: String = "",
    val email: String = "",
    val birthDate: String = "",
    val notes: String = "",
)

sealed interface SaveResult {
    data class Saved(val id: String) : SaveResult
    data class Invalid(val errors: List<String>) : SaveResult
}

interface ActiveProfileStore {
    val activeId: StateFlow<String?>
    fun set(id: String?)
}

class SharedPrefsActiveProfileStore(context: Context) : ActiveProfileStore {
    private val prefs = context.applicationContext.getSharedPreferences("profiles_state", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(prefs.getString("active", null))
    override val activeId: StateFlow<String?> = state

    @Synchronized
    override fun set(id: String?) {
        prefs.edit().apply { if (id == null) remove("active") else putString("active", id) }.apply()
        state.value = id
    }
}

@Serializable
private data class Sensitive(
    val firstName: String = "",
    val lastName: String = "",
    val nationalId: String = "",
    val phone: String = "",
    val email: String = "",
    val birthDate: String = "",
    val notes: String = "",
)

class ProfileRepository(
    private val dao: ProfileDao,
    private val cipher: SecretCipher,
    private val activeStore: ActiveProfileStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val json = Json { ignoreUnknownKeys = true }

    val activeId: StateFlow<String?> get() = activeStore.activeId
    val categories: Flow<List<String>> get() = dao.observeCategories()

    fun observeProfiles(query: String, category: String): Flow<List<Profile>> =
        dao.observe(query.trim(), category).map { list -> list.map(::toProfile) }

    suspend fun get(id: String): Profile? = dao.get(id)?.let(::toProfile)

    suspend fun save(draft: ProfileDraft): SaveResult {
        val errors = validate(draft)
        if (errors.isNotEmpty()) return SaveResult.Invalid(errors)
        val now = clock()
        val existing = draft.id?.let { dao.get(it) }
        val sensitive = Sensitive(
            draft.firstName.trim(), draft.lastName.trim(), draft.nationalId.trim(),
            draft.phone.trim(), draft.email.trim(), draft.birthDate.trim(), draft.notes.trim(),
        )
        val entity = ProfileEntity(
            id = existing?.id ?: draft.id ?: newId(),
            displayName = draft.displayName.trim(),
            category = draft.category.trim(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            sensitive = cipher.encrypt(json.encodeToString(Sensitive.serializer(), sensitive)),
        )
        dao.upsert(entity)
        return SaveResult.Saved(entity.id)
    }

    suspend fun delete(id: String) {
        dao.delete(id)
        if (activeStore.activeId.value == id) activeStore.set(null)
    }

    fun setActive(id: String?) = activeStore.set(id)

    fun validate(d: ProfileDraft): List<String> = buildList {
        if (d.displayName.isBlank()) add("نام پروفایل الزامی است.")
        if (d.displayName.trim().length > 60) add("نام پروفایل حداکثر ۶۰ کاراکتر باشد.")
        if (d.category.trim().length > 40) add("دسته‌بندی حداکثر ۴۰ کاراکتر باشد.")
        if (d.email.isNotBlank() && !EMAIL.matches(d.email.trim())) add("ایمیل معتبر نیست.")
        if (d.phone.isNotBlank() && !PHONE.matches(d.phone.trim())) add("شمارهٔ تلفن فقط می‌تواند شامل رقم، + و فاصله باشد.")
    }

    private fun toProfile(e: ProfileEntity): Profile {
        val s = try {
            json.decodeFromString(Sensitive.serializer(), cipher.decrypt(e.sensitive))
        } catch (ex: Exception) {
            return Profile(e.id, e.displayName, e.category, createdAt = e.createdAt, updatedAt = e.updatedAt, readable = false)
        }
        return Profile(
            e.id, e.displayName, e.category, s.firstName, s.lastName, s.nationalId,
            s.phone, s.email, s.birthDate, s.notes, e.createdAt, e.updatedAt,
        )
    }

    private companion object {
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
        val PHONE = Regex("^[0-9+\\s]{5,20}$")
    }
}

object ProfilesGraph {
    @Volatile private var instance: ProfileRepository? = null

    fun repository(context: Context): ProfileRepository = instance ?: synchronized(this) {
        instance ?: ProfileRepository(
            AppDatabase.get(context).profileDao(),
            KeystoreSecretCipher(),
            SharedPrefsActiveProfileStore(context),
        ).also { instance = it }
    }
}
