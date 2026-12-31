package com.example.data

import com.example.security.SecureTokenStore
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

class CapitainRepository(private val database: CapitainDatabase) {
    val recentEpisodes: Flow<List<EpisodeEntity>> = database.episodeDao().observeRecent(80)
    val facts: Flow<List<FactEntity>> = database.factDao().observeAll()
    val consents: Flow<List<ConsentRecordEntity>> = database.consentDao().observeAll()
    val auditLogs: Flow<List<AuditEntryEntity>> = database.auditDao().observeRecent(200)
    val tasks: Flow<List<TaskEntity>> = database.taskDao().observeAll()
    val notes: Flow<List<NoteEntity>> = database.noteDao().observeAll()
    val routines: Flow<List<RoutineEntity>> = database.routineDao().observeAll()
    val bookmarks: Flow<List<BookmarkEntity>> = database.bookmarkDao().observeAll()
    val notifications: Flow<List<NotificationLogEntity>> = database.notificationLogDao().observeRecent()
    val mediaQueue: Flow<List<MediaQueueEntity>> = database.mediaQueueDao().observeAll()

    suspend fun getRecentEpisodes(limit: Int = 10): List<EpisodeEntity> {
        return database.episodeDao().getRecent(limit).reversed()
    }

    suspend fun searchEpisodes(query: String): List<EpisodeEntity> {
        return database.episodeDao().search(query.trim())
    }

    suspend fun addEpisode(
        userInput: String,
        assistantOutput: String,
        modelUsed: String,
        sources: List<Pair<String, String>> = emptyList()
    ) {
        val sourcesArray = JSONArray()
        sources.forEach { (title, url) ->
            sourcesArray.put(JSONObject().put("title", title).put("url", url))
        }
        database.episodeDao().insert(
            EpisodeEntity(
                timestamp = System.currentTimeMillis(),
                userInput = userInput,
                assistantOutput = assistantOutput,
                modelUsed = modelUsed,
                sourcesJson = sourcesArray.toString()
            )
        )
    }

    suspend fun deleteEpisode(id: Long) {
        database.episodeDao().deleteById(id)
    }

    suspend fun getAllFacts(): List<FactEntity> = database.factDao().getAll()

    suspend fun searchFacts(query: String): List<FactEntity> = database.factDao().search(query.trim())

    suspend fun upsertFact(key: String, value: String) {
        database.factDao().upsert(
            FactEntity(
                key = key.trim().lowercase(),
                value = value.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun forgetFact(key: String) {
        database.factDao().deleteByKey(key.trim().lowercase())
    }

    suspend fun addTask(title: String, dueAtMillis: Long = 0L, reminderCode: Int = 0): Long {
        return database.taskDao().upsert(
            TaskEntity(
                title = title.trim(),
                dueAtMillis = dueAtMillis,
                done = false,
                createdAt = System.currentTimeMillis(),
                reminderCode = reminderCode
            )
        )
    }

    suspend fun getAllTasks(): List<TaskEntity> = database.taskDao().getAll()

    suspend fun setTaskDone(id: Long, done: Boolean) = database.taskDao().setDone(id, done)

    suspend fun deleteTask(id: Long) = database.taskDao().deleteById(id)

    suspend fun addNote(title: String, content: String, tag: String = "general"): Long {
        return database.noteDao().upsert(
            NoteEntity(
                title = title.trim().ifBlank { content.trim().take(36) },
                content = content.trim(),
                tag = tag.trim().lowercase().ifBlank { "general" },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getAllNotes(): List<NoteEntity> = database.noteDao().getAll()

    suspend fun searchNotes(query: String): List<NoteEntity> = database.noteDao().search(query.trim())

    suspend fun deleteNote(id: Long) = database.noteDao().deleteById(id)

    suspend fun upsertRoutine(
        name: String,
        description: String,
        commands: List<String>,
        triggerHour: Int = -1,
        triggerMinute: Int = -1
    ): Long {
        return database.routineDao().upsert(
            RoutineEntity(
                name = name.trim(),
                description = description.trim(),
                commandsJson = JSONArray(commands).toString(),
                triggerHour = triggerHour,
                triggerMinute = triggerMinute,
                enabled = true
            )
        )
    }

    suspend fun getAllRoutines(): List<RoutineEntity> = database.routineDao().getAll()

    suspend fun seedDefaultRoutinesIfEmpty() {
        if (database.routineDao().getAll().isNotEmpty()) return
        upsertRoutine(
            name = "Buenos días",
            description = "Consulta estado del sistema y abre resumen matutino.",
            commands = listOf("dime el clima de hoy", "estado del dispositivo"),
            triggerHour = 8,
            triggerMinute = 0
        )
        upsertRoutine(
            name = "Modo noche",
            description = "Activa No Molestar y reduce brillo al 15%.",
            commands = listOf("activa no molestar", "brillo al 15"),
            triggerHour = 23,
            triggerMinute = 0
        )
        upsertRoutine(
            name = "Modo enfoque",
            description = "No Molestar en prioridad y volumen multimedia al 25%.",
            commands = listOf("activa no molestar", "volumen al 25")
        )
    }

    suspend fun setRoutineEnabled(id: Long, enabled: Boolean) = database.routineDao().setEnabled(id, enabled)

    suspend fun deleteRoutine(id: Long) = database.routineDao().deleteById(id)

    suspend fun addBookmark(title: String, url: String, kind: String = "web") {
        if (!url.startsWith("https://")) return
        database.bookmarkDao().upsert(
            BookmarkEntity(
                title = title.trim().ifBlank { url },
                url = url.trim(),
                kind = kind.trim().lowercase(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBookmark(id: Long) = database.bookmarkDao().deleteById(id)

    suspend fun addNotificationLog(entry: NotificationLogEntity) {
        database.notificationLogDao().insert(entry)
    }

    suspend fun getRecentNotifications(limit: Int = 20): List<NotificationLogEntity> {
        return database.notificationLogDao().getRecent(limit)
    }

    suspend fun clearNotifications() = database.notificationLogDao().clearAll()

    suspend fun addToMediaQueue(title: String, url: String, source: String = "youtube") {
        if (!url.startsWith("https://")) return
        database.mediaQueueDao().insert(
            MediaQueueEntity(
                title = title.trim().ifBlank { "Pista" },
                url = url.trim(),
                source = source,
                addedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeFromMediaQueue(id: Long) = database.mediaQueueDao().deleteById(id)

    suspend fun clearMemory() {
        database.episodeDao().clearAll()
        database.factDao().clearAll()
    }

    suspend fun exportMemoryBundleJson(): String {
        val root = JSONObject()
        root.put("version", 2)
        root.put("exportedAt", System.currentTimeMillis())

        val factsArr = JSONArray()
        database.factDao().getAll().forEach {
            factsArr.put(JSONObject().put("key", it.key).put("value", it.value).put("updatedAt", it.updatedAt))
        }
        root.put("facts", factsArr)

        val notesArr = JSONArray()
        database.noteDao().getAll().forEach {
            notesArr.put(JSONObject().put("title", it.title).put("content", it.content).put("tag", it.tag).put("updatedAt", it.updatedAt))
        }
        root.put("notes", notesArr)

        val tasksArr = JSONArray()
        database.taskDao().getAll().forEach {
            tasksArr.put(JSONObject().put("title", it.title).put("dueAtMillis", it.dueAtMillis).put("done", it.done))
        }
        root.put("tasks", tasksArr)

        val bookmarksArr = JSONArray()
        database.bookmarkDao().getAll().forEach {
            bookmarksArr.put(JSONObject().put("title", it.title).put("url", it.url).put("kind", it.kind))
        }
        root.put("bookmarks", bookmarksArr)

        val routinesArr = JSONArray()
        database.routineDao().getAll().forEach {
            routinesArr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("description", it.description)
                    .put("commandsJson", it.commandsJson)
                    .put("triggerHour", it.triggerHour)
                    .put("triggerMinute", it.triggerMinute)
            )
        }
        root.put("routines", routinesArr)
        return root.toString(2)
    }

    suspend fun importMemoryBundleJson(rawJson: String): Result<String> {
        return runCatching {
            val root = JSONObject(rawJson)
            var count = 0
            root.optJSONArray("facts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val k = o.optString("key")
                    val v = o.optString("value")
                    if (k.isNotBlank() && v.isNotBlank()) {
                        upsertFact(k, v)
                        count++
                    }
                }
            }
            root.optJSONArray("notes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val c = o.optString("content")
                    if (c.isNotBlank()) {
                        addNote(o.optString("title"), c, o.optString("tag", "general"))
                        count++
                    }
                }
            }
            root.optJSONArray("tasks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val t = o.optString("title")
                    if (t.isNotBlank()) {
                        addTask(t, o.optLong("dueAtMillis", 0L))
                        count++
                    }
                }
            }
            root.optJSONArray("bookmarks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("url")
                    if (u.startsWith("https://")) {
                        addBookmark(o.optString("title"), u, o.optString("kind", "web"))
                        count++
                    }
                }
            }
            "Respaldo restaurado: $count elementos importados."
        }
    }

    suspend fun getCachedSearch(cacheKey: String): SearchCacheEntity? {
        val now = System.currentTimeMillis()
        database.searchCacheDao().purgeExpired(now)
        return database.searchCacheDao().getValid(cacheKey, now)
    }

    suspend fun putCachedSearch(
        cacheKey: String,
        sourceEngine: String,
        url: String,
        title: String,
        content: String,
        ttlMillis: Long
    ) {
        val now = System.currentTimeMillis()
        database.searchCacheDao().put(
            SearchCacheEntity(
                cacheKey = cacheKey,
                sourceEngine = sourceEngine,
                url = url,
                title = title,
                content = content,
                fetchedAt = now,
                expiresAt = now + ttlMillis
            )
        )
    }

    suspend fun clearScraperCache() {
        database.searchCacheDao().clearAll()
    }

    suspend fun isConsentAccepted(category: String): Boolean {
        return database.consentDao().getByCategory(category)?.accepted == true
    }

    suspend fun getAcceptedConsentIds(): Set<String> {
        return database.consentDao().getAcceptedCategories().toSet()
    }

    suspend fun recordConsent(category: String, disclosureVersion: String, accepted: Boolean) {
        val now = System.currentTimeMillis()
        val proof = SecureTokenStore.sha256Hex("$category|$disclosureVersion|$accepted|$now")
        database.consentDao().upsert(
            ConsentRecordEntity(
                category = category,
                disclosureVersion = disclosureVersion,
                accepted = accepted,
                updatedAt = now,
                proofHash = proof
            )
        )
        appendAudit(
            actor = "UI",
            toolName = if (accepted) "consent_grant" else "consent_revoke",
            canonicalArgs = "category=$category,version=$disclosureVersion",
            modelUsed = "local",
            transport = "STANDARD_API",
            status = if (accepted) "OK" else "REVOKED",
            detail = "hash=${proof.take(12)}"
        )
    }

    suspend fun revokeAllConsents() {
        database.consentDao().revokeAll(System.currentTimeMillis())
        appendAudit(
            actor = "UI",
            toolName = "kill_switch",
            canonicalArgs = "scope=all_shizuku_consents",
            modelUsed = "local",
            transport = "STANDARD_API",
            status = "REVOKED",
            detail = "Todos los consentimientos revocados"
        )
    }

    suspend fun appendAudit(
        actor: String,
        toolName: String,
        canonicalArgs: String,
        modelUsed: String,
        transport: String,
        status: String,
        detail: String
    ) {
        val now = System.currentTimeMillis()
        val prevHash = database.auditDao().getLatest()?.entryHash ?: GENESIS_HASH
        val payload = "$prevHash|$now|$actor|$toolName|$canonicalArgs|$modelUsed|$transport|$status|$detail"
        val entryHash = SecureTokenStore.sha256Hex(payload)
        database.auditDao().insert(
            AuditEntryEntity(
                timestamp = now,
                actor = actor,
                toolName = toolName,
                canonicalArgs = canonicalArgs,
                modelUsed = modelUsed,
                transport = transport,
                status = status,
                detail = detail.take(240),
                prevHash = prevHash,
                entryHash = entryHash
            )
        )
    }

    suspend fun exportAuditJson(): String {
        val entries = database.auditDao().getAllChronological()
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("timestamp", entry.timestamp)
                    .put("actor", entry.actor)
                    .put("tool", entry.toolName)
                    .put("args", entry.canonicalArgs)
                    .put("model", entry.modelUsed)
                    .put("transport", entry.transport)
                    .put("status", entry.status)
                    .put("detail", entry.detail)
                    .put("prevHash", entry.prevHash)
                    .put("entryHash", entry.entryHash)
            )
        }
        return array.toString(2)
    }

    companion object {
        private const val GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"
    }
}
