package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [RomEntity::class], version = 1, exportSchema = false)
abstract class ConsoleDatabase : RoomDatabase() {
    abstract fun romDao(): RomDao

    companion object {
        @Volatile
        private var INSTANCE: ConsoleDatabase? = null

        fun getInstance(context: Context): ConsoleDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ConsoleDatabase::class.java,
                    "consoles_local_library.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
