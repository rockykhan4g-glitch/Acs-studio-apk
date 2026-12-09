package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "build_history")
data class BuildHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appName: String,
    val packageName: String,
    val projectType: String,
    val versionName: String,
    val versionCode: Int,
    val buildMode: String,
    val status: String, // "SUCCESS" or "FAILED"
    val apkPath: String?,
    val apkSizeBytes: Long,
    val timestampMillis: Long,
    val durationMillis: Long,
    val logText: String
)
