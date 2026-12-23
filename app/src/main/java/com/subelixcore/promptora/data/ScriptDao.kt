package com.subelixcore.promptora.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ScriptDao {

    @Query("SELECT * FROM scripts WHERE deletedAt IS NULL ORDER BY isPinned DESC, updatedAt DESC")
    fun getAllScripts(): Flow<List<ScriptEntity>>

    @Query("SELECT * FROM scripts WHERE deletedAt IS NULL ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getAllScriptsOnce(): List<ScriptEntity>

    @Query("SELECT * FROM scripts WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedScripts(): Flow<List<ScriptEntity>>

    @Query(
        """
        SELECT scripts.* FROM scripts
        JOIN scripts_fts ON scripts.id = scripts_fts.rowid
        WHERE scripts_fts MATCH :query AND scripts.deletedAt IS NULL
        ORDER BY scripts.isPinned DESC, scripts.updatedAt DESC
        """
    )
    fun searchScripts(query: String): Flow<List<ScriptEntity>>

    @Query("SELECT * FROM scripts WHERE id = :id LIMIT 1")
    suspend fun getScriptById(id: Long): ScriptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(script: ScriptEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(scripts: List<ScriptEntity>)

    @Update
    suspend fun update(script: ScriptEntity)

    @Delete
    suspend fun delete(script: ScriptEntity)

    @Query("UPDATE scripts SET deletedAt = :timestamp, isPinned = 0 WHERE id IN (:ids)")
    suspend fun moveToRecycleBin(ids: List<Long>, timestamp: Long)

    @Query("UPDATE scripts SET deletedAt = NULL WHERE id IN (:ids)")
    suspend fun restoreFromRecycleBin(ids: List<Long>)

    @Query("DELETE FROM scripts WHERE id IN (:ids)")
    suspend fun deletePermanentlyByIds(ids: List<Long>)

    @Query("DELETE FROM scripts WHERE deletedAt IS NOT NULL")
    suspend fun emptyRecycleBin()

    @Query("DELETE FROM scripts WHERE deletedAt IS NOT NULL AND deletedAt < :cutoffTimestamp")
    suspend fun purgeExpiredDeleted(cutoffTimestamp: Long)
}
