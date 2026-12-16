package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [ActionLogEntity::class], version = 1, exportSchema = false)
abstract class TabPilotDatabase : RoomDatabase() {
    abstract fun actionLogDao(): ActionLogDao

    companion object {
        @Volatile private var instance: TabPilotDatabase? = null

        fun getInstance(context: Context): TabPilotDatabase {
            return instance
                ?: synchronized(this) {
                    instance
                        ?: Room.databaseBuilder(
                                context.applicationContext,
                                TabPilotDatabase::class.java,
                                "tabpilot.db",
                            )
                            .build()
                            .also { instance = it }
                }
        }
    }
}
