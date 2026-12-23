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

    @Query("SELECT * FROM scripts ORDER BY isPinned DESC, updatedAt DESC")
    fun getAllScripts(): Flow<List<ScriptEntity>>

    @Query("SELECT * FROM scripts ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getAllScriptsOnce(): List<ScriptEntity>

    @Query(
        """
        SELECT scripts.* FROM scripts
        JOIN scripts_fts ON scripts.id = scripts_fts.rowid
        WHERE scripts_fts MATCH :query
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
}
