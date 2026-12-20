package com.appointmentbot.profiles

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Searchable fields stay plain. Personal / identity data lives in [sensitive]
 * (Keystore-encrypted JSON blob). Each profile is an independent row.
 */
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Keystore-encrypted JSON of [SensitiveProfileData]. */
    val sensitive: String,
)

@Entity(
    tableName = "profile_documents",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId")],
)
data class ProfileDocumentEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    /** passport | national_id | supplementary | photo | pdf | custom */
    val type: String,
    val label: String,
    /** Content URI or app-private path; never cross-profile. */
    val uriOrPath: String,
    val mimeType: String,
    val createdAt: Long,
)

@Entity(
    tableName = "custom_fields",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId")],
)
data class CustomFieldEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val key: String,
    val value: String,
)

@Entity(tableName = "site_configs")
data class SiteConfigEntity(
    @PrimaryKey val siteId: String,
    val siteName: String,
    val baseUrl: String = "",
    val notes: String = "",
    val updatedAt: Long,
)

@Entity(
    tableName = "field_mappings",
    foreignKeys = [
        ForeignKey(
            entity = SiteConfigEntity::class,
            parentColumns = ["siteId"],
            childColumns = ["siteId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("siteId")],
)
data class FieldMappingEntity(
    @PrimaryKey val id: String,
    val siteId: String,
    val profileField: String,
    val htmlName: String = "",
    val htmlId: String = "",
    val inputType: String = "text",
    val selector: String = "",
    val required: Boolean = false,
    val format: String = "",
    val validationRule: String = "",
)

@Entity(tableName = "import_history")
data class ImportHistoryEntity(
    @PrimaryKey val id: String,
    val source: String,
    val fileName: String,
    val profileCount: Int,
    val successCount: Int,
    val errorCount: Int,
    val createdAt: Long,
    val summary: String = "",
)

@Entity(tableName = "form_submissions")
data class FormSubmissionEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val siteId: String,
    val status: String,
    val detailsJson: String = "",
    val createdAt: Long,
)

@Dao
interface ProfileDao {
    @Query(
        "SELECT * FROM profiles WHERE (:category = '' OR category = :category) " +
            "AND displayName LIKE '%' || :query || '%' ORDER BY updatedAt DESC",
    )
    fun observe(query: String, category: String): Flow<List<ProfileEntity>>

    @Query("SELECT DISTINCT category FROM profiles WHERE category != '' ORDER BY category")
    fun observeCategories(): Flow<List<String>>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun get(id: String): ProfileEntity?

    @Query("SELECT * FROM profiles")
    suspend fun getAll(): List<ProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM profiles WHERE id = :id")
    suspend fun exists(id: String): Int
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM profile_documents WHERE profileId = :profileId ORDER BY createdAt DESC")
    fun observeForProfile(profileId: String): Flow<List<ProfileDocumentEntity>>

    @Query("SELECT * FROM profile_documents WHERE profileId = :profileId")
    suspend fun listForProfile(profileId: String): List<ProfileDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProfileDocumentEntity)

    @Query("DELETE FROM profile_documents WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM profile_documents WHERE profileId = :profileId")
    suspend fun deleteForProfile(profileId: String)
}

@Dao
interface CustomFieldDao {
    @Query("SELECT * FROM custom_fields WHERE profileId = :profileId")
    suspend fun listForProfile(profileId: String): List<CustomFieldEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CustomFieldEntity>)

    @Query("DELETE FROM custom_fields WHERE profileId = :profileId")
    suspend fun deleteForProfile(profileId: String)
}

@Dao
interface SiteConfigDao {
    @Query("SELECT * FROM site_configs ORDER BY siteName")
    fun observeAll(): Flow<List<SiteConfigEntity>>

    @Query("SELECT * FROM site_configs WHERE siteId = :siteId")
    suspend fun get(siteId: String): SiteConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SiteConfigEntity)

    @Query("DELETE FROM site_configs WHERE siteId = :siteId")
    suspend fun delete(siteId: String)
}

@Dao
interface FieldMappingDao {
    @Query("SELECT * FROM field_mappings WHERE siteId = :siteId")
    suspend fun listForSite(siteId: String): List<FieldMappingEntity>

    @Query("SELECT * FROM field_mappings WHERE siteId = :siteId")
    fun observeForSite(siteId: String): Flow<List<FieldMappingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<FieldMappingEntity>)

    @Query("DELETE FROM field_mappings WHERE siteId = :siteId")
    suspend fun deleteForSite(siteId: String)

    @Query("DELETE FROM field_mappings WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ImportHistoryDao {
    @Query("SELECT * FROM import_history ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<ImportHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ImportHistoryEntity)
}

@Dao
interface FormSubmissionDao {
    @Query("SELECT * FROM form_submissions WHERE profileId = :profileId ORDER BY createdAt DESC")
    fun observeForProfile(profileId: String): Flow<List<FormSubmissionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FormSubmissionEntity)
}

@Database(
    entities = [
        ProfileEntity::class,
        ProfileDocumentEntity::class,
        CustomFieldEntity::class,
        SiteConfigEntity::class,
        FieldMappingEntity::class,
        ImportHistoryEntity::class,
        FormSubmissionEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun documentDao(): DocumentDao
    abstract fun customFieldDao(): CustomFieldDao
    abstract fun siteConfigDao(): SiteConfigDao
    abstract fun fieldMappingDao(): FieldMappingDao
    abstract fun importHistoryDao(): ImportHistoryDao
    abstract fun formSubmissionDao(): FormSubmissionDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "appointmentbot.db",
            )
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}
