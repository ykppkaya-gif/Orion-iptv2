package com.orion.iptv.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PlaylistEntity::class, ChannelEntity::class, EpgProgramEntity::class],
    version = 3,
    exportSchema = false
)
abstract class OrionDatabase : RoomDatabase() {
    abstract fun orionDao(): OrionDao

    companion object {
        @Volatile
        private var INSTANCE: OrionDatabase? = null

        fun getInstance(context: Context): OrionDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    OrionDatabase::class.java,
                    "orion_iptv_db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }

        fun getDatabase(context: Context): OrionDatabase = getInstance(context)
    }
}
