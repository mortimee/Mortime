package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_rules")
data class AppRuleEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val mode: String,
    val isPinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val networkMode: NetworkMode
        get() = NetworkMode.fromKey(mode)
}
