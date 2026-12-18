package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrafficEventDao {
    @Query("SELECT * FROM traffic_events ORDER BY timestamp DESC LIMIT 150")
    fun observeRecentEvents(): Flow<List<TrafficEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: TrafficEventEntity)

    @Query("DELETE FROM traffic_events")
    suspend fun clearEvents()

    @Query("DELETE FROM traffic_events WHERE id NOT IN (SELECT id FROM traffic_events ORDER BY timestamp DESC LIMIT 200)")
    suspend fun trimOldEvents()
}
