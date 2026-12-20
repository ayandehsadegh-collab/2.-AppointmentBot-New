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
            name = draft.name.trim(),
            surname = draft.surname.trim(),
            fathersName = draft.fathersName.trim(),
            grandfathersName = draft.grandfathersName.trim(),
            mothersName = draft.mothersName.trim(),
            dateOfBirth = draft.dateOfBirth.trim(),
            gender = draft.gender.trim(),
            occupation = draft.occupation.trim(),
            religion = draft.religion.trim(),
            country = draft.country.trim(),
            province = draft.province.trim(),
            city = draft.city.trim(),
            durationOfResidenceAbroad = draft.durationOfResidenceAbroad.trim(),
            lastReturnDateToAfghanistan = draft.lastReturnDateToAfghanistan.trim(),
            currentResidenced = draft.currentResidenced.trim(),
            numberOfChildren = draft.numberOfChildren.trim(),
            chNames = draft.chNames.trim(),
            maritalStatus = draft.maritalStatus.trim(),
            motherTongue = draft.motherTongue.trim(),
            thumbprint = draft.thumbprint.trim(),
            phoneNumber = draft.phoneNumber.trim(),
            emailAddress = draft.emailAddress.trim(),
            postAddress = draft.postAddress.trim(),
            team = draft.team.trim(),
            team2Detail = draft.team2Detail.trim(),
            team3Detail = draft.team3Detail.trim(),
            foreignDocumentNumber = draft.foreignDocumentNumber.trim(),
        )
        val entity = ProfileEntity(
            id = id,
            displayName = draft.displayName.trim().ifBlank {
                listOf(draft.name, draft.surname).filter { it.isNotBlank() }.joinToString(" ")
                    .ifBlank { "پروفایل" }
            },
            category = draft.category.trim(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            sensitive = cipher.encrypt(json.encodeToString(SensitiveProfileData.serializer(), sensitive)),
        )
        dao.upsert(entity)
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
        val label = d.displayName.ifBlank { listOf(d.name, d.surname).filter { it.isNotBlank() }.joinToString(" ") }
        if (label.isBlank()) add("نام یا نام پروفایل الزامی است.")
        if (d.displayName.trim().length > 80) add("نام پروفایل حداکثر ۸۰ کاراکتر باشد.")
        if (d.emailAddress.isNotBlank() && !EMAIL.matches(d.emailAddress.trim())) add("ایمیل معتبر نیست.")
        if (d.phoneNumber.isNotBlank() && !PHONE.matches(d.phoneNumber.trim())) add("شمارهٔ تلفن فقط می‌تواند شامل رقم، + و فاصله باشد.")
        if (d.dateOfBirth.isNotBlank() && !DATE.matches(d.dateOfBirth.trim())) add("تاریخ تولد باید به فرمت YYYY-MM-DD باشد.")
        if (d.lastReturnDateToAfghanistan.isNotBlank() && !DATE.matches(d.lastReturnDateToAfghanistan.trim())) {
            add("تاریخ آخرین بازگشت باید YYYY-MM-DD باشد.")
        }
        if (d.gender.isNotBlank() && d.gender !in ProfileOptions.gender) {
            add("جنسیت باید یکی از ${ProfileOptions.gender.joinToString()} باشد.")
        }
        if (d.occupation.isNotBlank() && d.occupation !in ProfileOptions.occupation) {
            add("شغل باید یکی از مقادیر مجاز باشد.")
        }
        if (d.maritalStatus.isNotBlank() && d.maritalStatus !in ProfileOptions.maritalStatus) {
            add("وضعیت تأهل باید Married یا Unmarried باشد.")
        }
        if (d.team.isNotBlank() && d.team !in listOf("team2", "team3")) {
            add("محل ثبت‌نام باید team2 (زاهدان) یا team3 (مشهد) باشد.")
        }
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
        return json.encodeToString(
            ProfilesExport.serializer(),
            ProfilesExport(version = 2, siteId = SITE_ID_IVSF_GSIA, profiles = profiles),
        )
    }

    fun parseImportJson(raw: String): Result<ImportPreview> = runCatching {
        val parsed = json.decodeFromString(ProfilesExport.serializer(), raw)
        require(parsed.version in 1..2) { "نسخهٔ فایل پشتیبانی نمی‌شود: ${parsed.version}" }
        require(parsed.profiles.isNotEmpty()) { "هیچ پروفایلی در فایل نیست." }
        parsed
    }.map { export ->
        ImportPreview(
            version = export.version,
            siteId = export.siteId.ifBlank { SITE_ID_IVSF_GSIA },
            rows = export.profiles.mapIndexed { i, p ->
                val draft = p.toDraft()
                val errors = validate(
                    draft.copy(
                        displayName = draft.displayName.ifBlank { "پروفایل ${i + 1}" },
                    ),
                )
                val isEmpty = listOf(
                    draft.name, draft.surname, draft.phoneNumber, draft.emailAddress,
                    draft.foreignDocumentNumber, draft.displayName,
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

    suspend fun prepareImport(preview: ImportPreview): ImportPreview {
        val rows = preview.rows.map { row ->
            if (row.status == ImportRowStatus.EMPTY || row.status == ImportRowStatus.INVALID) return@map row
            val candidateId = row.draft.id
            if (!candidateId.isNullOrBlank() && dao.exists(candidateId) > 0) {
                row.copy(status = ImportRowStatus.DUPLICATE, existingId = candidateId, message = "شناسه تکراری")
            } else {
                val all = dao.getAll()
                val match = all.firstOrNull { e ->
                    val p = toProfile(e)
                    (row.draft.foreignDocumentNumber.isNotBlank() &&
                        p.foreignDocumentNumber == row.draft.foreignDocumentNumber) ||
                        (row.draft.phoneNumber.isNotBlank() && p.phoneNumber == row.draft.phoneNumber &&
                            row.draft.name.isNotBlank() && p.name == row.draft.name)
                }
                if (match != null) {
                    row.copy(status = ImportRowStatus.DUPLICATE, existingId = match.id, message = "پروفایل مشابه یافت شد")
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
                summary = "v${preview.version} policy=$policy site=${preview.siteId}",
            ),
        )
        return ok to err
    }

    private fun mergeDraft(base: ProfileDraft, incoming: ProfileDraft): ProfileDraft = base.copy(
        displayName = incoming.displayName.ifBlank { base.displayName },
        category = incoming.category.ifBlank { base.category },
        name = incoming.name.ifBlank { base.name },
        surname = incoming.surname.ifBlank { base.surname },
        fathersName = incoming.fathersName.ifBlank { base.fathersName },
        grandfathersName = incoming.grandfathersName.ifBlank { base.grandfathersName },
        mothersName = incoming.mothersName.ifBlank { base.mothersName },
        dateOfBirth = incoming.dateOfBirth.ifBlank { base.dateOfBirth },
        gender = incoming.gender.ifBlank { base.gender },
        occupation = incoming.occupation.ifBlank { base.occupation },
        religion = incoming.religion.ifBlank { base.religion },
        country = incoming.country.ifBlank { base.country },
        province = incoming.province.ifBlank { base.province },
        city = incoming.city.ifBlank { base.city },
        durationOfResidenceAbroad = incoming.durationOfResidenceAbroad.ifBlank { base.durationOfResidenceAbroad },
        lastReturnDateToAfghanistan = incoming.lastReturnDateToAfghanistan.ifBlank { base.lastReturnDateToAfghanistan },
        currentResidenced = incoming.currentResidenced.ifBlank { base.currentResidenced },
        numberOfChildren = incoming.numberOfChildren.ifBlank { base.numberOfChildren },
        chNames = incoming.chNames.ifBlank { base.chNames },
        maritalStatus = incoming.maritalStatus.ifBlank { base.maritalStatus },
        motherTongue = incoming.motherTongue.ifBlank { base.motherTongue },
        thumbprint = incoming.thumbprint.ifBlank { base.thumbprint },
        phoneNumber = incoming.phoneNumber.ifBlank { base.phoneNumber },
        emailAddress = incoming.emailAddress.ifBlank { base.emailAddress },
        postAddress = incoming.postAddress.ifBlank { base.postAddress },
        team = incoming.team.ifBlank { base.team },
        team2Detail = incoming.team2Detail.ifBlank { base.team2Detail },
        team3Detail = incoming.team3Detail.ifBlank { base.team3Detail },
        foreignDocumentNumber = incoming.foreignDocumentNumber.ifBlank { base.foreignDocumentNumber },
        customFields = base.customFields + incoming.customFields,
    )

    // ── Site configs ─────────────────────────────────────────────────────────

    suspend fun ensureDefaultSiteMapping() {
        if (siteConfigDao.get(SITE_ID_IVSF_GSIA) != null) return
        saveSite(
            SiteConfig(
                siteId = SITE_ID_IVSF_GSIA,
                siteName = "IVSF / GSIA",
                notes = "نگاشت پیش‌فرض بر اساس فیلدهای HTML فرم؛ قابل ویرایش در تنظیمات",
                fieldMappings = defaultIvsfGsiaMappings(),
            ),
        )
    }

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

    /** Value map for form fill: profileField → value (empty skipped by caller). */
    fun profileFieldValues(p: Profile): Map<String, String> = buildMap {
        put("name", p.name)
        put("surname", p.surname)
        put("fathersName", p.fathersName)
        put("grandfathersName", p.grandfathersName)
        put("mothersName", p.mothersName)
        put("dateOfBirth", p.dateOfBirth)
        put("gender", p.gender)
        put("occupation", p.occupation)
        put("religion", p.religion)
        put("country", p.country)
        put("province", p.province)
        put("city", p.city)
        put("durationOfResidenceAbroad", p.durationOfResidenceAbroad)
        put("lastReturnDateToAfghanistan", p.lastReturnDateToAfghanistan)
        put("currentResidenced", p.currentResidenced)
        put("numberOfChildren", p.numberOfChildren)
        put("chNames", p.chNames)
        put("maritalStatus", p.maritalStatus)
        put("motherTongue", p.motherTongue)
        put("thumbprint", p.thumbprint)
        put("phoneNumber", p.phoneNumber)
        put("emailAddress", p.emailAddress)
        put("postAddress", p.postAddress)
        put("team", p.team)
        put("team2Detail", p.team2Detail)
        put("team3Detail", p.team3Detail)
        put("foreignDocumentNumber", p.foreignDocumentNumber)
        putAll(p.customFields)
    }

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
        // Migrate legacy encrypted blobs (v1 field names) into v2
        val name = s.name.ifBlank { s.firstName }
        val surname = s.surname.ifBlank { s.lastName }
        val fathers = s.fathersName.ifBlank { s.fatherName }
        val dob = s.dateOfBirth.ifBlank { s.birthDate }
        val phone = s.phoneNumber.ifBlank { s.phone }
        val email = s.emailAddress.ifBlank { s.email }
        val post = s.postAddress.ifBlank { s.address }
        return Profile(
            id = e.id,
            displayName = e.displayName,
            category = e.category,
            name = name,
            surname = surname,
            fathersName = fathers,
            grandfathersName = s.grandfathersName,
            mothersName = s.mothersName,
            dateOfBirth = dob,
            gender = s.gender,
            occupation = s.occupation,
            religion = s.religion,
            country = s.country,
            province = s.province,
            city = s.city,
            durationOfResidenceAbroad = s.durationOfResidenceAbroad,
            lastReturnDateToAfghanistan = s.lastReturnDateToAfghanistan,
            currentResidenced = s.currentResidenced,
            numberOfChildren = s.numberOfChildren,
            chNames = s.chNames,
            maritalStatus = s.maritalStatus,
            motherTongue = s.motherTongue,
            thumbprint = s.thumbprint,
            phoneNumber = phone,
            emailAddress = email,
            postAddress = post,
            team = s.team,
            team2Detail = s.team2Detail,
            team3Detail = s.team3Detail,
            foreignDocumentNumber = s.foreignDocumentNumber.ifBlank { s.passportNumber },
            createdAt = e.createdAt,
            updatedAt = e.updatedAt,
        )
    }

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
