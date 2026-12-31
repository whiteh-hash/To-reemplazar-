package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "episodes")
data class EpisodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val userInput: String,
    val assistantOutput: String,
    val modelUsed: String,
    val sourcesJson: String = "[]"
)

@Entity(
    tableName = "facts",
    indices = [Index(value = ["key"], unique = true)]
)
data class FactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val key: String,
    val value: String,
    val updatedAt: Long
)

@Entity(
    tableName = "scraper_cache",
    indices = [Index(value = ["cacheKey"], unique = true)]
)
data class SearchCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val cacheKey: String,
    val sourceEngine: String,
    val url: String,
    val title: String,
    val content: String,
    val fetchedAt: Long,
    val expiresAt: Long
)

@Entity(
    tableName = "consent_records",
    indices = [Index(value = ["category"], unique = true)]
)
data class ConsentRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val disclosureVersion: String,
    val accepted: Boolean,
    val updatedAt: Long,
    val proofHash: String
)

@Entity(tableName = "audit_log")
data class AuditEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val actor: String,
    val toolName: String,
    val canonicalArgs: String,
    val modelUsed: String,
    val transport: String,
    val status: String,
    val detail: String,
    val prevHash: String,
    val entryHash: String
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val dueAtMillis: Long = 0L,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val reminderCode: Int = 0
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val content: String,
    val tag: String = "general",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val commandsJson: String,
    val triggerHour: Int = -1,
    val triggerMinute: Int = -1,
    val enabled: Boolean = true
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["url"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val kind: String = "web",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "notification_log")
data class NotificationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val notificationKey: String,
    val canReply: Boolean,
    val timestamp: Long
)

@Entity(tableName = "media_queue")
data class MediaQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val source: String = "youtube",
    val addedAt: Long = System.currentTimeMillis()
)
