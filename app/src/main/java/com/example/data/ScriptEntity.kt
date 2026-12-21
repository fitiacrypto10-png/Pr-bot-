package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scripts")
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetSite: String, // PR_SOCIAL, INSTAGRAM, BOTH
    val code: String,
    val isEnabled: Boolean = true,
    val runOnPageLoad: Boolean = false,
    val delayMs: Long = 0L,
    val lastRunAt: Long? = null,
    val lastStatus: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "execution_logs")
data class ExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val level: String, // INFO, LOG, WARN, ERROR, BLOCKED
    val source: String, // Script name or "Garde-fou" / "Session"
    val site: String, // PR.SOCIAL, Instagram, Système
    val message: String,
)
