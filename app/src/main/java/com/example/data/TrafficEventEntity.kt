package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "traffic_events")
data class TrafficEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appName: String,
    val action: String, // ROUTED_MOBILE, BLOCKED_MOBILE_LEAK, BLOCKED_WIFI_LEAK, BLOCKED_OFFLINE
    val protocol: String,
    val destination: String,
    val bytes: Long,
    val timestamp: Long = System.currentTimeMillis(),
)
