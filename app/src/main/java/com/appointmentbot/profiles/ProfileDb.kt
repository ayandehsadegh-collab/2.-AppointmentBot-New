package com.appointmentbot.profiles

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Searchable fields (name, category) are plain; everything personal is inside [sensitive],
 * a single Keystore-encrypted blob. Profiles are independent rows: nothing is shared between them.
 */
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sensitive: String,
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun delete(id: String)
}

@Database(entities = [ProfileEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "appointmentbot.db")
                .build().also { instance = it }
        }
    }
}
