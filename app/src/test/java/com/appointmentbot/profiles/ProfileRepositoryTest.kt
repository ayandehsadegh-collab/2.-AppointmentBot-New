package com.appointmentbot.profiles

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeDao : ProfileDao {
    val rows = MutableStateFlow<List<ProfileEntity>>(emptyList())
    override fun observe(query: String, category: String): Flow<List<ProfileEntity>> =
        rows.map { l -> l.filter { (category.isEmpty() || it.category == category) && it.displayName.contains(query) } }
    override fun observeCategories(): Flow<List<String>> =
        rows.map { l -> l.map { it.category }.filter { it.isNotEmpty() }.distinct().sorted() }
    override suspend fun get(id: String) = rows.value.firstOrNull { it.id == id }
    override suspend fun getAll() = rows.value
    override suspend fun upsert(entity: ProfileEntity) {
        rows.value = rows.value.filter { it.id != entity.id } + entity
    }
    override suspend fun delete(id: String) { rows.value = rows.value.filter { it.id != id } }
    override suspend fun exists(id: String) = if (rows.value.any { it.id == id }) 1 else 0
}

private class FakeDocumentDao : DocumentDao {
    private val rows = mutableListOf<ProfileDocumentEntity>()
    override fun observeForProfile(profileId: String) =
        MutableStateFlow(rows.filter { it.profileId == profileId })
    override suspend fun listForProfile(profileId: String) = rows.filter { it.profileId == profileId }
    override suspend fun upsert(entity: ProfileDocumentEntity) {
        rows.removeAll { it.id == entity.id }; rows.add(entity)
    }
    override suspend fun delete(id: String) { rows.removeAll { it.id == id } }
    override suspend fun deleteForProfile(profileId: String) { rows.removeAll { it.profileId == profileId } }
}

private class FakeCustomFieldDao : CustomFieldDao {
    private val rows = mutableListOf<CustomFieldEntity>()
    override suspend fun listForProfile(profileId: String) = rows.filter { it.profileId == profileId }
    override suspend fun upsertAll(entities: List<CustomFieldEntity>) {
        entities.forEach { e -> rows.removeAll { it.profileId == e.profileId && it.key == e.key }; rows.add(e) }
    }
    override suspend fun deleteForProfile(profileId: String) { rows.removeAll { it.profileId == profileId } }
}

private class FakeSiteConfigDao : SiteConfigDao {
    private val rows = mutableListOf<SiteConfigEntity>()
    override fun observeAll() = MutableStateFlow(rows.toList())
    override suspend fun get(siteId: String) = rows.firstOrNull { it.siteId == siteId }
    override suspend fun upsert(entity: SiteConfigEntity) {
        rows.removeAll { it.siteId == entity.siteId }; rows.add(entity)
    }
    override suspend fun delete(siteId: String) { rows.removeAll { it.siteId == siteId } }
}

private class FakeFieldMappingDao : FieldMappingDao {
    private val rows = mutableListOf<FieldMappingEntity>()
    override suspend fun listForSite(siteId: String) = rows.filter { it.siteId == siteId }
    override fun observeForSite(siteId: String) = MutableStateFlow(rows.filter { it.siteId == siteId })
    override suspend fun upsertAll(entities: List<FieldMappingEntity>) {
        entities.forEach { e -> rows.removeAll { it.id == e.id }; rows.add(e) }
    }
    override suspend fun deleteForSite(siteId: String) { rows.removeAll { it.siteId == siteId } }
    override suspend fun delete(id: String) { rows.removeAll { it.id == id } }
}

private class FakeImportHistoryDao : ImportHistoryDao {
    private val rows = mutableListOf<ImportHistoryEntity>()
    override fun observeRecent(limit: Int) = MutableStateFlow(rows.take(limit))
    override suspend fun insert(entity: ImportHistoryEntity) { rows.add(0, entity) }
}

private class FakeCipher : SecretCipher {
    var broken = false
    override fun encrypt(plain: String) = "ENC:" + plain.reversed()
    override fun decrypt(encoded: String): String {
        if (broken) error("key lost")
        return encoded.removePrefix("ENC:").reversed()
    }
}

private class FakeActive : ActiveProfileStore {
    private val s = MutableStateFlow<String?>(null)
    private val q = MutableStateFlow<List<String>>(emptyList())
    override val activeId = s
    override val queueIds = q
    override fun set(id: String?) { s.value = id }
    override fun setQueue(ids: List<String>) {
        val unique = ids.filter { it.isNotBlank() }.distinct()
        q.value = unique
        if (unique.isNotEmpty()) s.value = unique.first()
    }
    override fun clearQueue() { q.value = emptyList() }
}

class ProfileRepositoryTest {
    private val dao = FakeDao()
    private val cipher = FakeCipher()
    private val active = FakeActive()
    private var n = 0
    private var t = 100L
    private val repo = ProfileRepository(
        dao = dao,
        documentDao = FakeDocumentDao(),
        customFieldDao = FakeCustomFieldDao(),
        siteConfigDao = FakeSiteConfigDao(),
        fieldMappingDao = FakeFieldMappingDao(),
        importHistoryDao = FakeImportHistoryDao(),
        cipher = cipher,
        activeStore = active,
        clock = { t++ },
        newId = { "id-${++n}" },
    )

    private val draft = ProfileDraft(
        displayName = "علی رضایی",
        category = "خانواده",
        name = "علی",
        surname = "رضایی",
        fathersName = "محمد",
        dateOfBirth = "1995-05-20",
        gender = "Male",
        phoneNumber = "+98 912 000 0000",
        emailAddress = "a@b.com",
        team = "team3",
        team3Detail = "passport",
    )

    @Test fun savedProfileKeepsPersonalDataOnlyEncrypted() = runBlocking {
        val r = repo.save(draft) as SaveResult.Saved
        val entity = dao.get(r.id)!!
        assertFalse(entity.sensitive.contains("علی"))
        assertFalse(entity.sensitive.contains("a@b.com"))
        assertTrue(entity.sensitive.startsWith("ENC:"))
        val loaded = repo.get(r.id)!!
        assertEquals("علی", loaded.name)
        assertEquals("رضایی", loaded.surname)
        assertEquals("a@b.com", loaded.emailAddress)
        assertEquals("team3", loaded.team)
        assertFalse(loaded.toString().contains("a@b.com"))
    }

    @Test fun editKeepsIdAndCreatedAt() = runBlocking {
        val id = (repo.save(draft) as SaveResult.Saved).id
        val created = dao.get(id)!!.createdAt
        repo.save(draft.copy(id = id, displayName = "علی ۲", foreignDocumentNumber = "F123"))
        val e = dao.get(id)!!
        assertEquals(created, e.createdAt)
        assertTrue(e.updatedAt > created)
        assertEquals("F123", repo.get(id)!!.foreignDocumentNumber)
    }

    @Test fun validationRejectsBadInput() = runBlocking {
        val bad = repo.save(
            ProfileDraft(displayName = " ", emailAddress = "nope", phoneNumber = "abc", dateOfBirth = "20-05-1995", gender = "X"),
        ) as SaveResult.Invalid
        assertTrue(bad.errors.size >= 3)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test fun profilesAreIsolated() = runBlocking {
        val a = (repo.save(draft) as SaveResult.Saved).id
        val b = (repo.save(draft.copy(displayName = "مریم", name = "مریم", phoneNumber = "+98 911 111 1111")) as SaveResult.Saved).id
        assertEquals("علی", repo.get(a)!!.name)
        assertEquals("مریم", repo.get(b)!!.name)
        repo.delete(a)
        assertNull(repo.get(a))
        assertEquals("مریم", repo.get(b)!!.name)
    }

    @Test fun teamOptionsValidated() = runBlocking {
        val bad = repo.save(draft.copy(team = "team9")) as SaveResult.Invalid
        assertTrue(bad.errors.any { it.contains("ثبت‌نام") })
    }

    @Test fun jsonV2RoundTrip() = runBlocking {
        repo.save(draft)
        val exported = repo.exportJson()
        assertTrue(exported.contains("version"))
        assertTrue(exported.contains("ivsf_gsia") || exported.contains("siteId"))
        val preview = repo.parseImportJson(exported).getOrThrow()
        assertEquals(2, preview.version)
        assertEquals(1, preview.rows.size)
        val prepared = repo.prepareImport(preview)
        assertTrue(prepared.rows.any { it.status == ImportRowStatus.DUPLICATE })
    }

    @Test fun importV1LegacyFields() = runBlocking {
        val raw = """
        {"version":1,"profiles":[{"profileId":"","displayName":"تست","firstName":"Test","lastName":"User","birthDate":"1990-01-01","email":"t@e.com","phone":"+989120000000"}]}
        """.trimIndent()
        val preview = repo.prepareImport(repo.parseImportJson(raw).getOrThrow())
        assertEquals(ImportRowStatus.OK, preview.rows.first().status)
        assertEquals("Test", preview.rows.first().draft.name)
        assertEquals("User", preview.rows.first().draft.surname)
        assertEquals("1990-01-01", preview.rows.first().draft.dateOfBirth)
        val (ok, err) = repo.applyImport(preview, DuplicatePolicy.SKIP)
        assertEquals(1, ok)
        assertEquals(0, err)
    }

    @Test fun importV2CreatesNew() = runBlocking {
        val raw = """
        {"version":2,"siteId":"ivsf_gsia","profiles":[{"profileId":"","name":"Ahmad","surname":"Karimi","date_of_birth":"1988-03-15","gender":"Male","phone_number":"+989121111111","email_address":"a@k.com","team":"team2","team2_detail":"idcard"}]}
        """.trimIndent()
        val preview = repo.prepareImport(repo.parseImportJson(raw).getOrThrow())
        assertEquals(ImportRowStatus.OK, preview.rows.first().status)
        assertEquals("Ahmad", preview.rows.first().draft.name)
        assertEquals("team2", preview.rows.first().draft.team)
        val (ok, _) = repo.applyImport(preview, DuplicatePolicy.SKIP)
        assertEquals(1, ok)
    }

    @Test fun defaultSiteMappingSeeded() = runBlocking {
        repo.ensureDefaultSiteMapping()
        val site = repo.getSite(SITE_ID_IVSF_GSIA)!!
        assertEquals("IVSF / GSIA", site.siteName)
        assertTrue(site.fieldMappings.any { it.htmlName == "name" && it.htmlId == "fullName" })
        assertTrue(site.fieldMappings.any { it.htmlName == "document_tazkira" && it.htmlId == "documentType" })
        assertTrue(site.fieldMappings.any { it.profileField == "team" && it.htmlId == "appointmentPlace" })
    }

    @Test fun documentBoundToProfile() = runBlocking {
        val id = (repo.save(draft) as SaveResult.Saved).id
        val docId = repo.addDocument(id, DOC_TAZKIRA, "تذکره", "content://test/tazkira.jpg", "image/jpeg")
        val docs = repo.listDocuments(id)
        assertEquals(1, docs.size)
        assertEquals(id, docs.first().profileId)
        assertEquals(DOC_TAZKIRA, docs.first().type)
        repo.deleteDocument(docId)
        assertTrue(repo.listDocuments(id).isEmpty())
    }

    @Test fun undecryptableFlagged() = runBlocking {
        val id = (repo.save(draft) as SaveResult.Saved).id
        cipher.broken = true
        val p = repo.get(id)!!
        assertFalse(p.readable)
        assertEquals("علی رضایی", p.displayName)
        assertEquals("", p.name)
    }

    @Test fun activateAllPutsEveryoneInQueue() = runBlocking {
        val a = (repo.save(draft) as SaveResult.Saved).id
        val b = (repo.save(draft.copy(displayName = "مریم", name = "مریم", phoneNumber = "+98 911 111 1111")) as SaveResult.Saved).id
        repo.activateAll()
        assertEquals(listOf(a, b), active.queueIds.value)
        assertEquals(a, active.activeId.value)
    }
}
