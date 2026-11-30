package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DocumentEntity::class,
        SentenceEntity::class,
        HeadingEntity::class,
        BookmarkEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class PagetalkDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun sentenceDao(): SentenceDao
    abstract fun headingDao(): HeadingDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        @Volatile
        private var INSTANCE: PagetalkDatabase? = null

        fun getInstance(context: Context): PagetalkDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PagetalkDatabase::class.java,
                    "pagetalk_local.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
