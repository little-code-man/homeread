package com.homeread.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [CachedBookEntity::class], version = 1, exportSchema = false)
abstract class HomeReadDatabase : RoomDatabase() {
    abstract fun cachedBookDao(): CachedBookDao

    companion object {
        fun build(context: Context): HomeReadDatabase =
            Room.databaseBuilder(context.applicationContext, HomeReadDatabase::class.java, "homeread.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
