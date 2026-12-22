package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM scripts ORDER BY createdAt DESC")
    fun observeScripts(): Flow<List<ScriptEntity>>

    @Query("SELECT COUNT(*) FROM scripts")
    suspend fun countScripts(): Int

    @Query("SELECT * FROM scripts")
    suspend fun getAllScripts(): List<ScriptEntity>

    @Query("SELECT name FROM scripts")
    suspend fun getAllScriptNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScript(script: ScriptEntity): Long

    @Update
    suspend fun updateScript(script: ScriptEntity)

    @Query("DELETE FROM scripts WHERE id = :id")
    suspend fun deleteScriptById(id: Long)

    @Query("UPDATE scripts SET lastRunAt = :timestamp, lastStatus = :status WHERE id = :id")
    suspend fun updateScriptRunMeta(id: Long, timestamp: Long, status: String)

    @Query("SELECT * FROM execution_logs ORDER BY timestamp DESC, id DESC LIMIT 300")
    fun observeLogs(): Flow<List<ExecutionLogEntity>>

    @Insert
    suspend fun insertLog(log: ExecutionLogEntity)

    @Query("DELETE FROM execution_logs")
    suspend fun clearLogs()
}
