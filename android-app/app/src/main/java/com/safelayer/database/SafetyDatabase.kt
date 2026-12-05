package com.safelayer.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

const val EVIDENCE_TTL = 7 * 24 * 60 * 60 * 1000L

@Entity(primaryKeys = ["scope", "id"])
data class EvidenceRow(val scope: String, val id: String, val createdAt: Long, val payload: ByteArray)

@Entity(primaryKeys = ["scope", "numberKey"])
data class CallerFlag(val scope: String, val numberKey: String, val category: String, val expiresAt: Long)

@Dao
interface SafetyDao {
    @Query("SELECT * FROM EvidenceRow WHERE scope = :scope ORDER BY createdAt DESC LIMIT 100")
    fun observe(scope: String): Flow<List<EvidenceRow>>

    @Query("SELECT * FROM EvidenceRow WHERE scope = :scope AND id = :id")
    suspend fun find(scope: String, id: String): EvidenceRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(row: EvidenceRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveFlag(flag: CallerFlag)

    @Query("SELECT category FROM CallerFlag WHERE scope = :scope AND numberKey = :key AND expiresAt > :now")
    suspend fun flag(scope: String, key: String, now: Long): String?

    @Query("DELETE FROM CallerFlag WHERE scope = :scope AND category = 'GUARDIAN'")
    suspend fun clearGuardianFlags(scope: String)

    @Query("DELETE FROM EvidenceRow WHERE scope = :scope AND id = :id")
    suspend fun delete(scope: String, id: String)

    @Query("DELETE FROM EvidenceRow WHERE createdAt <= :cutoff")
    suspend fun expire(cutoff: Long)

    @Query("DELETE FROM CallerFlag WHERE expiresAt <= :now")
    suspend fun expireFlags(now: Long)
}

@Database(entities = [EvidenceRow::class, CallerFlag::class], version = 1, exportSchema = false)
abstract class SafetyDatabase : RoomDatabase() {
    abstract fun safety(): SafetyDao
}
