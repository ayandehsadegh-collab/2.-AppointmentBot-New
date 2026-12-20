package com.appointmentbot.profiles

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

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

class ProfileRepository(
    private val dao: ProfileDao,
    private val documentDao: DocumentDao,
    private val customFieldDao: CustomFieldDao,
    private val siteConfigDao: SiteConfigDao,
    private val fieldMappingDao: FieldMappingDao,
    private val importHistoryDao: ImportHistoryDao,
    private val cipher: SecretCipher,
    private val activeStore: ActiveProfileStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    val activeId: StateFlow<String?> get() = activeStore.activeId
    val categories: Flow<List<String>> get() = dao.observeCategories()

    fun observeProfiles(query: String, category: String): Flow<List<Profile>> =
        dao.observe(query.trim(), category).map { list -> list.map { toProfile(it) } }

    fun observeDocuments(profileId: String): Flow<List<ProfileDocument>> =
        documentDao.observeForProfile(profileId).map { list -> list.map { it.toDomain() } }

    fun observeSites(): Flow<List<SiteConfigEntity>> = siteConfigDao.observeAll()

    fun observeImportHistory(limit: Int = 30): Flow<List<ImportHistoryEntity>> =
        importHistoryDao.observeRecent(limit)

    suspend fun get(id: String): Profile? = dao.get(id)?.let { toProfile(it) }

    suspend fun getAll(): List<Profile> = dao.getAll().map { toProfile(it) }

    suspend fun save(draft: ProfileDraft): SaveResult {
        val errors = validate(draft)
        if (errors.isNotEmpty()) return SaveResult.Invalid(errors)
        val now = clock()
        val existing = draft.id?.let { dao.get(it) }
        val id = existing?.id ?: draft.id?.takeIf { it.isNotBlank() } ?: newId()
        val sensitive = SensitiveProfileData(
            firstName = draft.firstName.trim(),
            lastName = draft.lastName.trim(),
            fatherName = draft.fatherName.trim(),
            birthDate = draft.birthDate.trim(),
            idNumber = draft.idNumber.trim(),
            nationalId = draft.nationalId.trim(),
            passportNumber = draft.passportNumber.trim(),
            passportIssueDate = draft.passportIssueDate.trim(),
            passportExpiryDate = draft.passportExpiryDate.trim(),
            birthCountry = draft.birthCountry.trim(),
            issuingCountry = draft.issuingCountry.trim(),
            gender = draft.gender.trim(),
            maritalStatus = draft.maritalStatus.trim(),
            phone = draft.phone.trim(),
            email = draft.email.trim(),
            address = draft.address.trim(),
            city = draft.city.trim(),
            country = draft.country.trim(),
            postalCode = draft.postalCode.trim(),
            notes = draft.notes.trim(),
        )
        val entity = ProfileEntity(
            id = id,
            displayName = draft.displayName.trim(),
            category = draft.category.trim(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            sensitive = cipher.encrypt(json.encodeToString(SensitiveProfileData.serializer(), sensitive)),
        )
        dao.upsert(entity)
        // custom fields
        customFieldDao.deleteForProfile(id)
        if (draft.customFields.isNotEmpty()) {
            customFieldDao.upsertAll(
                draft.customFields.map { (k, v) ->
                    CustomFieldEntity(id = newId(), profileId = id, key = k.trim(), value = v)
                },
            )
        }
        return SaveResult.Saved(id)
    }

    suspend fun delete(id: String) {
        documentDao.deleteForProfile(id)
        customFieldDao.deleteForProfile(id)
        dao.delete(id)
        if (activeStore.activeId.value == id) activeStore.set(null)
    }

    fun setActive(id: String?) = activeStore.set(id)

    fun validate(d: ProfileDraft): List<String> = buildList {
        if (d.displayName.isBlank()) add("نام پروفایل الزامی است.")
        if (d.displayName.trim().length > 80) add("نام پروفایل حداکثر ۸۰ کاراکتر باشد.")
        if (d.category.trim().length > 40) add("دسته‌بندی حداکثر ۴۰ کاراکتر باشد.")
        if (d.email.isNotBlank() && !EMAIL.matches(d.email.trim())) add("ایمیل معتبر نیست.")
        if (d.phone.isNotBlank() && !PHONE.matches(d.phone.trim())) add("شمارهٔ تلفن فقط می‌تواند شامل رقم، + و فاصله باشد.")
        if (d.birthDate.isNotBlank() && !DATE.matches(d.birthDate.trim())) add("تاریخ تولد باید به فرمت YYYY-MM-DD باشد.")
        if (d.passportIssueDate.isNotBlank() && !DATE.matches(d.passportIssueDate.trim())) add("تاریخ صدور پاسپورت باید YYYY-MM-DD باشد.")
        if (d.passportExpiryDate.isNotBlank() && !DATE.matches(d.passportExpiryDate.trim())) add("تاریخ انقضای پاسپورت باید YYYY-MM-DD باشد.")
    }

    // ── Documents ────────────────────────────────────────────────────────────

    suspend fun addDocument(
        profileId: String,
        type: String,
        label: String,
        uriOrPath: String,
        mimeType: String,
    ): String {
        require(dao.exists(profileId) > 0) { "profile not found" }
        val id = newId()
        documentDao.upsert(
            ProfileDocumentEntity(
                id = id,
                profileId = profileId,
                type = type,
                label = label.ifBlank { type },
                uriOrPath = uriOrPath,
                mimeType = mimeType,
                createdAt = clock(),
            ),
        )
        return id
    }

    suspend fun deleteDocument(id: String) = documentDao.delete(id)

    suspend fun listDocuments(profileId: String): List<ProfileDocument> =
        documentDao.listForProfile(profileId).map { it.toDomain() }

    // ── JSON import / export ─────────────────────────────────────────────────

    suspend fun exportJson(): String {
        val profiles = getAll().filter { it.readable }.map { it.toJson() }
        return json.encodeToString(ProfilesExport.serializer(), ProfilesExport(version = 1, profiles = profiles))
    }

    fun parseImportJson(raw: String): Result<ImportPreview> = runCatching {
        val parsed = json.decodeFromString(ProfilesExport.serializer(), raw)
        require(parsed.version in 1..1) { "نسخهٔ فایل پشتیبانی نمی‌شود: ${parsed.version}" }
        require(parsed.profiles.isNotEmpty()) { "هیچ پروفایلی در فایل نیست." }
        parsed
    }.map { export ->
        // status is filled later with suspend existence checks in prepareImport
        ImportPreview(
            version = export.version,
            rows = export.profiles.mapIndexed { i, p ->
                val draft = p.toDraft()
                val errors = validate(draft.copy(displayName = draft.displayName.ifBlank { "پروفایل ${i + 1}" }))
                val isEmpty = listOf(
                    draft.firstName, draft.lastName, draft.nationalId, draft.passportNumber,
                    draft.email, draft.phone, draft.displayName,
                ).all { it.isBlank() }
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
            },
        )
    }

    /** Enriches preview with duplicate detection against current DB. */
    suspend fun prepareImport(preview: ImportPreview): ImportPreview {
        val rows = preview.rows.map { row ->
            if (row.status == ImportRowStatus.EMPTY || row.status == ImportRowStatus.INVALID) return@map row
            val candidateId = row.draft.id
            if (!candidateId.isNullOrBlank() && dao.exists(candidateId) > 0) {
                row.copy(status = ImportRowStatus.DUPLICATE, existingId = candidateId, message = "شناسه تکراری")
            } else {
                // also check by nationalId / passport if present
                val all = dao.getAll()
                val match = all.firstOrNull { e ->
                    val p = toProfile(e)
                    (row.draft.nationalId.isNotBlank() && p.nationalId == row.draft.nationalId) ||
                        (row.draft.passportNumber.isNotBlank() && p.passportNumber == row.draft.passportNumber)
                }
                if (match != null) {
                    row.copy(status = ImportRowStatus.DUPLICATE, existingId = match.id, message = "ملی/پاسپورت تکراری")
                } else {
                    row
                }
            }
        }
        return preview.copy(rows = rows)
    }

    suspend fun applyImport(
        preview: ImportPreview,
        policy: DuplicatePolicy,
        fileName: String = "import.json",
    ): Pair<Int, Int> {
        var ok = 0
        var err = 0
        for (row in preview.rows) {
            when (row.status) {
                ImportRowStatus.EMPTY, ImportRowStatus.INVALID -> {
                    err++
                    continue
                }
                ImportRowStatus.DUPLICATE -> {
                    when (policy) {
                        DuplicatePolicy.SKIP -> continue
                        DuplicatePolicy.REPLACE -> {
                            val draft = row.draft.copy(id = row.existingId)
                            when (save(draft)) {
                                is SaveResult.Saved -> ok++
                                is SaveResult.Invalid -> err++
                            }
                        }
                        DuplicatePolicy.MERGE -> {
                            val existing = row.existingId?.let { get(it) }
                            if (existing == null) {
                                err++
                                continue
                            }
                            val merged = mergeDraft(existing.toDraft(), row.draft).copy(id = existing.id)
                            when (save(merged)) {
                                is SaveResult.Saved -> ok++
                                is SaveResult.Invalid -> err++
                            }
                        }
                    }
                }
                ImportRowStatus.OK -> {
                    when (save(row.draft.copy(id = null))) {
                        is SaveResult.Saved -> ok++
                        is SaveResult.Invalid -> err++
                    }
                }
            }
        }
        importHistoryDao.insert(
            ImportHistoryEntity(
                id = newId(),
                source = "json",
                fileName = fileName,
                profileCount = preview.rows.size,
                successCount = ok,
                errorCount = err,
                createdAt = clock(),
                summary = "policy=$policy",
            ),
        )
        return ok to err
    }

    private fun mergeDraft(base: ProfileDraft, incoming: ProfileDraft): ProfileDraft = base.copy(
        displayName = incoming.displayName.ifBlank { base.displayName },
        category = incoming.category.ifBlank { base.category },
        firstName = incoming.firstName.ifBlank { base.firstName },
        lastName = incoming.lastName.ifBlank { base.lastName },
        fatherName = incoming.fatherName.ifBlank { base.fatherName },
        birthDate = incoming.birthDate.ifBlank { base.birthDate },
        idNumber = incoming.idNumber.ifBlank { base.idNumber },
        nationalId = incoming.nationalId.ifBlank { base.nationalId },
        passportNumber = incoming.passportNumber.ifBlank { base.passportNumber },
        passportIssueDate = incoming.passportIssueDate.ifBlank { base.passportIssueDate },
        passportExpiryDate = incoming.passportExpiryDate.ifBlank { base.passportExpiryDate },
        birthCountry = incoming.birthCountry.ifBlank { base.birthCountry },
        issuingCountry = incoming.issuingCountry.ifBlank { base.issuingCountry },
        gender = incoming.gender.ifBlank { base.gender },
        maritalStatus = incoming.maritalStatus.ifBlank { base.maritalStatus },
        phone = incoming.phone.ifBlank { base.phone },
        email = incoming.email.ifBlank { base.email },
        address = incoming.address.ifBlank { base.address },
        city = incoming.city.ifBlank { base.city },
        country = incoming.country.ifBlank { base.country },
        postalCode = incoming.postalCode.ifBlank { base.postalCode },
        notes = incoming.notes.ifBlank { base.notes },
        customFields = base.customFields + incoming.customFields,
    )

    // ── Site configs ─────────────────────────────────────────────────────────

    suspend fun getSite(siteId: String): SiteConfig? {
        val cfg = siteConfigDao.get(siteId) ?: return null
        val maps = fieldMappingDao.listForSite(siteId).map {
            FieldMapping(
                id = it.id,
                siteId = it.siteId,
                profileField = it.profileField,
                htmlName = it.htmlName,
                htmlId = it.htmlId,
                inputType = it.inputType,
                selector = it.selector,
                required = it.required,
                format = it.format,
                validationRule = it.validationRule,
            )
        }
        return SiteConfig(
            siteId = cfg.siteId,
            siteName = cfg.siteName,
            baseUrl = cfg.baseUrl,
            notes = cfg.notes,
            updatedAt = cfg.updatedAt,
            fieldMappings = maps,
        )
    }

    suspend fun saveSite(config: SiteConfig) {
        val now = clock()
        siteConfigDao.upsert(
            SiteConfigEntity(
                siteId = config.siteId,
                siteName = config.siteName,
                baseUrl = config.baseUrl,
                notes = config.notes,
                updatedAt = now,
            ),
        )
        fieldMappingDao.deleteForSite(config.siteId)
        if (config.fieldMappings.isNotEmpty()) {
            fieldMappingDao.upsertAll(
                config.fieldMappings.map {
                    FieldMappingEntity(
                        id = it.id.ifBlank { newId() },
                        siteId = config.siteId,
                        profileField = it.profileField,
                        htmlName = it.htmlName,
                        htmlId = it.htmlId,
                        inputType = it.inputType,
                        selector = it.selector,
                        required = it.required,
                        format = it.format,
                        validationRule = it.validationRule,
                    )
                },
            )
        }
    }

    suspend fun deleteSite(siteId: String) {
        fieldMappingDao.deleteForSite(siteId)
        siteConfigDao.delete(siteId)
    }

    fun exportSiteJson(config: SiteConfig): String {
        val exp = SiteConfigExport(
            version = 1,
            siteId = config.siteId,
            siteName = config.siteName,
            baseUrl = config.baseUrl,
            notes = config.notes,
            fieldMappings = config.fieldMappings.map {
                FieldMappingJson(
                    profileField = it.profileField,
                    htmlName = it.htmlName,
                    htmlId = it.htmlId,
                    inputType = it.inputType,
                    selector = it.selector,
                    required = it.required,
                    format = it.format,
                    validationRule = it.validationRule,
                )
            },
        )
        return json.encodeToString(SiteConfigExport.serializer(), exp)
    }

    suspend fun importSiteJson(raw: String): Result<SiteConfig> = runCatching {
        val exp = json.decodeFromString(SiteConfigExport.serializer(), raw)
        require(exp.siteId.isNotBlank()) { "siteId الزامی است" }
        val config = SiteConfig(
            siteId = exp.siteId,
            siteName = exp.siteName.ifBlank { exp.siteId },
            baseUrl = exp.baseUrl,
            notes = exp.notes,
            fieldMappings = exp.fieldMappings.map {
                FieldMapping(
                    profileField = it.profileField,
                    htmlName = it.htmlName,
                    htmlId = it.htmlId,
                    inputType = it.inputType,
                    selector = it.selector,
                    required = it.required,
                    format = it.format,
                    validationRule = it.validationRule,
                )
            },
        )
        saveSite(config)
        config
    }

    // ── mapping helpers ──────────────────────────────────────────────────────

    private fun toProfile(e: ProfileEntity): Profile {
        val s = try {
            json.decodeFromString(SensitiveProfileData.serializer(), cipher.decrypt(e.sensitive))
        } catch (_: Exception) {
            return Profile(
                id = e.id,
                displayName = e.displayName,
                category = e.category,
                createdAt = e.createdAt,
                updatedAt = e.updatedAt,
                readable = false,
            )
        }
        // custom fields loaded lazily in get; for list we skip heavy load
        return Profile(
            id = e.id,
            displayName = e.displayName,
            category = e.category,
            firstName = s.firstName,
            lastName = s.lastName,
            fatherName = s.fatherName,
            birthDate = s.birthDate,
            idNumber = s.idNumber,
            nationalId = s.nationalId,
            passportNumber = s.passportNumber,
            passportIssueDate = s.passportIssueDate,
            passportExpiryDate = s.passportExpiryDate,
            birthCountry = s.birthCountry,
            issuingCountry = s.issuingCountry,
            gender = s.gender,
            maritalStatus = s.maritalStatus,
            phone = s.phone,
            email = s.email,
            address = s.address,
            city = s.city,
            country = s.country,
            postalCode = s.postalCode,
            notes = s.notes,
            createdAt = e.createdAt,
            updatedAt = e.updatedAt,
        )
    }

    /** Full load including custom fields. */
    suspend fun getFull(id: String): Profile? {
        val base = get(id) ?: return null
        if (!base.readable) return base
        val customs = customFieldDao.listForProfile(id).associate { it.key to it.value }
        return base.copy(customFields = customs)
    }

    private fun ProfileDocumentEntity.toDomain() = ProfileDocument(
        id = id,
        profileId = profileId,
        type = type,
        label = label,
        uriOrPath = uriOrPath,
        mimeType = mimeType,
        createdAt = createdAt,
    )

    private companion object {
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
        val PHONE = Regex("^[0-9+\\s]{5,20}$")
        val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    }
}

object ProfilesGraph {
    @Volatile private var instance: ProfileRepository? = null

    fun repository(context: Context): ProfileRepository = instance ?: synchronized(this) {
        instance ?: run {
            val db = AppDatabase.get(context)
            ProfileRepository(
                dao = db.profileDao(),
                documentDao = db.documentDao(),
                customFieldDao = db.customFieldDao(),
                siteConfigDao = db.siteConfigDao(),
                fieldMappingDao = db.fieldMappingDao(),
                importHistoryDao = db.importHistoryDao(),
                cipher = KeystoreSecretCipher(),
                activeStore = SharedPrefsActiveProfileStore(context),
            ).also { instance = it }
        }
    }
}
