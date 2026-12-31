package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        EpisodeEntity::class,
        FactEntity::class,
        SearchCacheEntity::class,
        ConsentRecordEntity::class,
        AuditEntryEntity::class,
        TaskEntity::class,
        NoteEntity::class,
        RoutineEntity::class,
        BookmarkEntity::class,
        NotificationLogEntity::class,
        MediaQueueEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class CapitainDatabase : RoomDatabase() {
    abstract fun episodeDao(): EpisodeDao
    abstract fun factDao(): FactDao
    abstract fun searchCacheDao(): SearchCacheDao
    abstract fun consentDao(): ConsentDao
    abstract fun auditDao(): AuditDao
    abstract fun taskDao(): TaskDao
    abstract fun noteDao(): NoteDao
    abstract fun routineDao(): RoutineDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun notificationLogDao(): NotificationLogDao
    abstract fun mediaQueueDao(): MediaQueueDao

    companion object {
        @Volatile
        private var instance: CapitainDatabase? = null

        fun getInstance(context: Context): CapitainDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CapitainDatabase::class.java,
                    "capitain_local.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { instance = it }
            }
        }
    }
}
