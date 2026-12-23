package com.cyclelock.wallpapers.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "rotation_history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val wallpaperId: Long,
    val displayName: String,
    val previewModel: String,
    val appliedAtMillis: Long = System.currentTimeMillis(),
    val triggerSource: String,
    val targetScreen: String,
    val success: Boolean,
    val errorMessage: String? = null
)
