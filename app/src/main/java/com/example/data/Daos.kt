package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM episodes ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 60): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 12): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE userInput LIKE '%' || :q || '%' OR assistantOutput LIKE '%' || :q || '%' ORDER BY timestamp DESC LIMIT 40")
    suspend fun search(q: String): List<EpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: EpisodeEntity): Long

    @Query("DELETE FROM episodes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM episodes")
    suspend fun clearAll()
}

@Dao
interface FactDao {
    @Query("SELECT * FROM facts ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<FactEntity>>

    @Query("SELECT * FROM facts ORDER BY updatedAt DESC")
    suspend fun getAll(): List<FactEntity>

    @Query("SELECT * FROM facts WHERE key LIKE '%' || :q || '%' OR value LIKE '%' || :q || '%' ORDER BY updatedAt DESC")
    suspend fun search(q: String): List<FactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(fact: FactEntity)

    @Query("DELETE FROM facts WHERE key = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM facts")
    suspend fun clearAll()
}

@Dao
interface SearchCacheDao {
    @Query("SELECT * FROM scraper_cache WHERE cacheKey = :cacheKey AND expiresAt > :now LIMIT 1")
    suspend fun getValid(cacheKey: String, now: Long): SearchCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: SearchCacheEntity)

    @Query("DELETE FROM scraper_cache WHERE expiresAt <= :now")
    suspend fun purgeExpired(now: Long)

    @Query("DELETE FROM scraper_cache")
    suspend fun clearAll()
}

@Dao
interface ConsentDao {
    @Query("SELECT * FROM consent_records ORDER BY category ASC")
    fun observeAll(): Flow<List<ConsentRecordEntity>>

    @Query("SELECT * FROM consent_records WHERE category = :category LIMIT 1")
    suspend fun getByCategory(category: String): ConsentRecordEntity?

    @Query("SELECT category FROM consent_records WHERE accepted = 1")
    suspend fun getAcceptedCategories(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: ConsentRecordEntity)

    @Query("UPDATE consent_records SET accepted = 0, updatedAt = :now WHERE accepted = 1")
    suspend fun revokeAll(now: Long)
}

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_log ORDER BY id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<AuditEntryEntity>>

    @Query("SELECT * FROM audit_log ORDER BY id DESC LIMIT 1")
    suspend fun getLatest(): AuditEntryEntity?

    @Query("SELECT * FROM audit_log ORDER BY id ASC")
    suspend fun getAllChronological(): List<AuditEntryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: AuditEntryEntity): Long

    @Query("DELETE FROM audit_log")
    suspend fun clearAll()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY done ASC, CASE WHEN dueAtMillis = 0 THEN 9999999999999 ELSE dueAtMillis END ASC, createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY done ASC, createdAt DESC")
    suspend fun getAll(): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity): Long

    @Query("UPDATE tasks SET done = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM tasks")
    suspend fun clearAll()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    suspend fun getAll(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE title LIKE '%' || :q || '%' OR content LIKE '%' || :q || '%' ORDER BY updatedAt DESC")
    suspend fun search(q: String): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity): Long

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notes")
    suspend fun clearAll()
}

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines ORDER BY id ASC")
    fun observeAll(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines ORDER BY id ASC")
    suspend fun getAll(): List<RoutineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(routine: RoutineEntity): Long

    @Query("UPDATE routines SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM routines")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    suspend fun getAll(): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}

@Dao
interface NotificationLogDao {
    @Query("SELECT * FROM notification_log ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<NotificationLogEntity>>

    @Query("SELECT * FROM notification_log ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 20): List<NotificationLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: NotificationLogEntity)

    @Query("DELETE FROM notification_log WHERE notificationKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM notification_log")
    suspend fun clearAll()
}

@Dao
interface MediaQueueDao {
    @Query("SELECT * FROM media_queue ORDER BY addedAt DESC LIMIT 50")
    fun observeAll(): Flow<List<MediaQueueEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: MediaQueueEntity)

    @Query("DELETE FROM media_queue WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM media_queue")
    suspend fun clearAll()
}
