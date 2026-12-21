package com.example.data

import kotlinx.coroutines.flow.Flow

class ScriptRepository(private val dao: AppDao) {
    val scripts: Flow<List<ScriptEntity>> = dao.observeScripts()
    val logs: Flow<List<ExecutionLogEntity>> = dao.observeLogs()

    suspend fun saveScript(script: ScriptEntity): Long {
        return if (script.id == 0L) {
            dao.insertScript(script)
        } else {
            dao.updateScript(script)
            script.id
        }
    }

    suspend fun deleteScript(id: Long) = dao.deleteScriptById(id)

    suspend fun markScriptExecuted(id: Long, status: String) {
        dao.updateScriptRunMeta(id, System.currentTimeMillis(), status)
    }

    suspend fun addLog(level: String, source: String, site: String, message: String) {
        dao.insertLog(
            ExecutionLogEntity(
                level = level,
                source = source,
                site = site,
                message = message,
            )
        )
    }

    suspend fun clearLogs() = dao.clearLogs()
}
