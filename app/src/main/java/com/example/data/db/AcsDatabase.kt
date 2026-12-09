package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [BuildHistoryEntity::class], version = 1, exportSchema = false)
abstract class AcsDatabase : RoomDatabase() {
    abstract fun buildHistoryDao(): BuildHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AcsDatabase? = null

        fun getInstance(context: Context): AcsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AcsDatabase::class.java,
                    "acs_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
