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
        rows.removeAll { it.id == entity.id }
        rows.add(entity)
    }
    override suspend fun delete(id: String) { rows.removeAll { it.id == id } }
    override suspend fun deleteForProfile(profileId: String) { rows.removeAll { it.profileId == profileId } }
}

private class FakeCustomFieldDao : CustomFieldDao {
    private val rows = mutableListOf<CustomFieldEntity>()
    override suspend fun listForProfile(profileId: String) = rows.filter { it.profileId == profileId }
    override suspend fun upsertAll(entities: List<CustomFieldEntity>) {
        entities.forEach { e ->
            rows.removeAll { it.profileId == e.profileId && it.key == e.key }
            rows.add(e)
        }
    }
    override suspend fun deleteForProfile(profileId: String) { rows.removeAll { it.profileId == profileId } }
}

private class FakeSiteConfigDao : SiteConfigDao {
    private val rows = mutableListOf<SiteConfigEntity>()
    override fun observeAll() = MutableStateFlow(rows.toList())
    override suspend fun get(siteId: String) = rows.firstOrNull { it.siteId == siteId }
    override suspend fun upsert(entity: SiteConfigEntity) {
        rows.removeAll { it.siteId == entity.siteId }
        rows.add(entity)
    }
    override suspend fun delete(siteId: String) { rows.removeAll { it.siteId == siteId } }
}

private class FakeFieldMappingDao : FieldMappingDao {
    private val rows = mutableListOf<FieldMappingEntity>()
    override suspend fun listForSite(siteId: String) = rows.filter { it.siteId == siteId }
    override fun observeForSite(siteId: String) = MutableStateFlow(rows.filter { it.siteId == siteId })
    override suspend fun upsertAll(entities: List<FieldMappingEntity>) {
        entities.forEach { e ->
            rows.removeAll { it.id == e.id }
            rows.add(e)
        }
    }
    override suspend fun deleteForSite(siteId: String) { rows.removeAll { it.siteId == siteId } }
    override suspend fun delete(id: String) { rows.removeAll { it.id == id } }
}

private class FakeImportHistoryDao : ImportHistoryDao {
    private val rows = mutableListOf<ImportHistoryEntity>()
    override fun observeRecent(limit: Int) = MutableStateFlow(rows.take(limit))
    override suspend fun insert(entity: ImportHistoryEntity) { rows.add(0, entity) }
}

/** Reversible stand-in; marks output so tests can prove plaintext never reaches the DAO. */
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
    override val activeId = s
    override fun set(id: String?) { s.value = id }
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
        displayName = "علی",
        category = "خانواده",
        nationalId = "0012345678",
        phone = "+98 912 000 0000",
        email = "a@b.com",
        birthDate = "1995-05-20",
    )

    @Test fun savedProfileKeepsPersonalDataOnlyEncrypted() = runBlocking {
        val r = repo.save(draft) as SaveResult.Saved
        val entity = dao.get(r.id)!!
        assertFalse(entity.sensitive.contains("0012345678"))
        assertFalse(entity.sensitive.contains("a@b.com"))
        assertTrue(entity.sensitive.startsWith("ENC:"))
        val loaded = repo.get(r.id)!!
        assertEquals("0012345678", loaded.nationalId)
        assertEquals("a@b.com", loaded.email)
        assertEquals("علی", loaded.displayName)
        assertEquals("1995-05-20", loaded.birthDate)
        assertFalse(loaded.toString().contains("0012345678"))
    }

    @Test fun editKeepsIdAndCreatedAtButUpdatesTime() = runBlocking {
        val id = (repo.save(draft) as SaveResult.Saved).id
        val created = dao.get(id)!!.createdAt
        repo.save(draft.copy(id = id, displayName = "علی ۲", notes = "n", passportNumber = "A123"))
        val e = dao.get(id)!!
        assertEquals(1, dao.rows.value.size)
        assertEquals(created, e.createdAt)
        assertTrue(e.updatedAt > created)
        assertEquals("n", repo.get(id)!!.notes)
        assertEquals("A123", repo.get(id)!!.passportNumber)
    }

    @Test fun validationRejectsBadInput() = runBlocking {
        val bad = repo.save(
            ProfileDraft(displayName = " ", email = "nope", phone = "abc", birthDate = "20-05-1995"),
        ) as SaveResult.Invalid
        assertTrue(bad.errors.size >= 3)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test fun profilesAreIsolatedFromEachOther() = runBlocking {
        val a = (repo.save(draft) as SaveResult.Saved).id
        val b = (repo.save(draft.copy(displayName = "مریم", nationalId = "999")) as SaveResult.Saved).id
        assertEquals("0012345678", repo.get(a)!!.nationalId)
        assertEquals("999", repo.get(b)!!.nationalId)
        repo.delete(a)
        assertNull(repo.get(a))
        assertEquals("999", repo.get(b)!!.nationalId)
    }

    @Test fun searchAndCategoryFilter() = runBlocking {
        repo.save(draft)
        repo.save(draft.copy(displayName = "مریم", category = "دوستان"))
        assertEquals(1, repo.observeProfiles("مری", "").first().size)
        assertEquals(1, repo.observeProfiles("", "خانواده").first().size)
        assertEquals(2, repo.observeProfiles("", "").first().size)
        assertEquals(listOf("خانواده", "دوستان").sorted(), repo.categories.first())
    }

    @Test fun deletingActiveProfileClearsActive() = runBlocking {
        val id = (repo.save(draft) as SaveResult.Saved).id
        repo.setActive(id)
        assertEquals(id, repo.activeId.value)
        repo.delete(id)
        assertNull(repo.activeId.value)
    }

    @Test fun undecryptableProfileIsFlaggedNotLost() = runBlocking {
        val id = (repo.save(draft) as SaveResult.Saved).id
        cipher.broken = true
        val p = repo.get(id)!!
        assertFalse(p.readable)
        assertEquals("علی", p.displayName)
        assertEquals("", p.nationalId)
    }

    @Test fun jsonRoundTrip() = runBlocking {
        repo.save(draft)
        repo.save(draft.copy(displayName = "مریم", passportNumber = "P1"))
        val exported = repo.exportJson()
        assertTrue(exported.contains(""version"": 1") || exported.contains("\"version\": 1"))
        val preview = repo.parseImportJson(exported).getOrThrow()
        assertEquals(2, preview.rows.size)
        val prepared = repo.prepareImport(preview)
        assertTrue(prepared.rows.any { it.status == ImportRowStatus.DUPLICATE })
    }

    @Test fun importCreatesNewWhenNoDuplicate() = runBlocking {
        val raw = """
        {"version":1,"profiles":[{"profileId":"","displayName":"تست","firstName":"Test","lastName":"User","birthDate":"1990-01-01","email":"t@e.com"}]}
        """.trimIndent()
        val preview = repo.prepareImport(repo.parseImportJson(raw).getOrThrow())
        assertEquals(ImportRowStatus.OK, preview.rows.first().status)
        val (ok, err) = repo.applyImport(preview, DuplicatePolicy.SKIP)
        assertEquals(1, ok)
        assertEquals(0, err)
        assertEquals(1, dao.rows.value.size)
    }
}
