package com.example.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "companion_actions")
data class CompanionAction(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val description: String,
    val category: String, // "Ops", "BioSync", "Vault", "System"
    val starsGained: Int,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "slang_terms")
data class SlangTerm(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val term: String,
    val definition: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "companion_profile")
data class CompanionProfile(
    @PrimaryKey val id: Int = 1,
    val age: Int = 16,
    val activeOutfit: String = "Encrypted Gi", // "Encrypted Gi", "Professional Suit", "Flannel Pajamas"
    val totalStars: Int = 0,
    val boundaryUntil: Long = 0, // Timestamp when "kick rocks" mode ends
    val stressLevel: String = "Stable", // "Stable", "Overwhelmed", "Frustrated"
    val restingHeartRate: Int = 65,
    val sleepScore: Int = 84,
    val sleepDurationMinutes: Int = 480,
    val deepSleepMinutes: Int = 110,
    val lastSmartwatchSync: String = "Never"
)

@Dao
interface CompanionDao {
    @Query("SELECT * FROM companion_actions ORDER BY timestamp DESC")
    fun getAllActionsFlow(): Flow<List<CompanionAction>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAction(action: CompanionAction)

    @Query("SELECT * FROM slang_terms ORDER BY term ASC")
    fun getAllSlangFlow(): Flow<List<SlangTerm>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlang(slang: SlangTerm)

    @Query("SELECT * FROM companion_profile WHERE id = 1")
    fun getProfileFlow(): Flow<CompanionProfile?>

    @Query("SELECT * FROM companion_profile WHERE id = 1")
    suspend fun getProfileSync(): CompanionProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: CompanionProfile)
}

@Database(entities = [CompanionAction::class, SlangTerm::class, CompanionProfile::class], version = 2, exportSchema = false)
abstract class CompanionDatabase : RoomDatabase() {
    abstract fun companionDao(): CompanionDao

    companion object {
        @Volatile
        private var INSTANCE: CompanionDatabase? = null

        fun getDatabase(context: Context): CompanionDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CompanionDatabase::class.java,
                    "companion_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

class CompanionRepository(private val dao: CompanionDao) {
    val allActions: Flow<List<CompanionAction>> = dao.getAllActionsFlow()
    val allSlang: Flow<List<SlangTerm>> = dao.getAllSlangFlow()
    val profile: Flow<CompanionProfile?> = dao.getProfileFlow()

    suspend fun insertAction(action: CompanionAction) {
        dao.insertAction(action)
        // Auto-increment profile stars when action earns stars
        val currentProfile = dao.getProfileSync() ?: CompanionProfile()
        val updatedStars = currentProfile.totalStars + action.starsGained
        
        // Calculate age adaptation (advances 1 year per 1000 stars, capped at 25 or user's age)
        val originalAge = currentProfile.age
        val ageAdvance = updatedStars / 1000
        val newAge = (16 + ageAdvance).coerceAtMost(30)
        
        // Context wardrobe update based on total stars or time (simulated)
        var newOutfit = currentProfile.activeOutfit
        if (updatedStars >= 3000 && originalAge < 19 && newAge >= 19) {
            newOutfit = "Professional Suit"
        }

        dao.insertProfile(
            currentProfile.copy(
                totalStars = updatedStars,
                age = newAge,
                activeOutfit = newOutfit
            )
        )
    }

    suspend fun insertSlang(slang: SlangTerm) {
        dao.insertSlang(slang)
    }

    suspend fun updateProfile(profile: CompanionProfile) {
        dao.insertProfile(profile)
    }

    suspend fun initializeDatabase() {
        val currentProfile = dao.getProfileSync()
        if (currentProfile == null) {
            dao.insertProfile(CompanionProfile())
            dao.insertAction(
                CompanionAction(
                    title = "System Initialized",
                    description = "Omni-Companion Ninja Core is fully synchronized. Initial security barriers online.",
                    category = "System",
                    starsGained = 200
                )
            )
            dao.insertSlang(
                SlangTerm(
                    term = "Numb Chucks",
                    definition = "A playful, ninja-approved term for foolish things or administrative annoyances."
                )
            )
            dao.insertSlang(
                SlangTerm(
                    term = "Kick Rocks",
                    definition = "A vocal command that tells the Ninja companion to visually retreat and respect boundaries."
                )
            )
        }
    }
}
