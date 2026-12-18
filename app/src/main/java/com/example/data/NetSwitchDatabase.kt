package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AppRuleEntity::class, TrafficEventEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class NetSwitchDatabase : RoomDatabase() {
    abstract fun appRuleDao(): AppRuleDao
    abstract fun trafficEventDao(): TrafficEventDao

    companion object {
        @Volatile
        private var INSTANCE: NetSwitchDatabase? = null

        fun getInstance(context: Context): NetSwitchDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetSwitchDatabase::class.java,
                    "netswitch.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
