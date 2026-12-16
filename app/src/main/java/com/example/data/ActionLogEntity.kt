package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "action_logs")
data class ActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val sessionId: String,
    val goal: String,
    val stepNumber: Int,
    val toolName: String,
    val targetSummary: String,
    val safetyStatus: String,
    val executionStatus: String,
    val details: String,
)
