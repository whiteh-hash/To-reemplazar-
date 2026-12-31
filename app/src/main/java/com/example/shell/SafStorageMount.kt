package com.example.shell

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.InputStream
import java.io.OutputStream

data class SafEntry(
    val documentId: String,
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long
)

data class SafMountInfo(
    val isMounted: Boolean,
    val treeUriString: String = "",
    val displayName: String = ""
)

/**
 * Play-Policy compliant real device storage mount using Android Storage Access Framework (SAF).
 * Exposes the user-selected folder inside Ubuntu's virtual filesystem at /mnt/storage and ~/storage
 * without requesting broad READ_EXTERNAL_STORAGE / WRITE_EXTERNAL_STORAGE / MANAGE_EXTERNAL_STORAGE.
 */
class SafStorageMount(private val context: Context) {
    private val prefs = context.getSharedPreferences("capitain_ubuntu_storage", Context.MODE_PRIVATE)
    private val keyTreeUri = "mounted_tree_uri"
    private val keyDisplayName = "mounted_display_name"
    private val maxTextBytes = 512_000L

    @Volatile
    private var cachedMount: SafMountInfo? = null

    fun mountTree(treeUri: Uri): Result<SafMountInfo> = runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val name = querySingleString(rootUri, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment?.substringAfter(':')?.substringAfterLast('/').orEmpty()
                .ifBlank { "almacenamiento" }

        prefs.edit()
            .putString(keyTreeUri, treeUri.toString())
            .putString(keyDisplayName, name)
            .apply()

        val info = SafMountInfo(
            isMounted = true,
            treeUriString = treeUri.toString(),
            displayName = name
        )
        cachedMount = info
        info
    }

    fun unmount(): String {
        val existing = prefs.getString(keyTreeUri, null)
        if (!existing.isNullOrBlank()) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.releasePersistableUriPermission(Uri.parse(existing), flags)
            }
        }
        prefs.edit().remove(keyTreeUri).remove(keyDisplayName).apply()
        cachedMount = SafMountInfo(isMounted = false)
        return "Almacenamiento /mnt/storage desmontado."
    }

    fun getMountInfo(): SafMountInfo {
        cachedMount?.let { return it }
        val uriStr = prefs.getString(keyTreeUri, null).orEmpty()
        if (uriStr.isBlank()) {
            return SafMountInfo(isMounted = false).also { cachedMount = it }
        }
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull()
        val hasPersisted = uri != null && context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        val info = if (hasPersisted) {
            SafMountInfo(
                isMounted = true,
                treeUriString = uriStr,
                displayName = prefs.getString(keyDisplayName, null).orEmpty().ifBlank { "almacenamiento" }
            )
        } else {
            SafMountInfo(isMounted = false)
        }
        cachedMount = info
        return info
    }

    private fun activeTreeUri(): Uri? {
        val info = getMountInfo()
        if (!info.isMounted || info.treeUriString.isBlank()) return null
        return runCatching { Uri.parse(info.treeUriString) }.getOrNull()
    }

    fun listChildren(relativeDir: String): List<SafEntry> {
        val treeUri = activeTreeUri() ?: return emptyList()
        val dirEntry = resolveEntry(relativeDir) ?: return emptyList()
        if (!dirEntry.isDirectory) return emptyList()
        val normalizedBase = normalizeRelative(relativeDir)
        return queryChildren(treeUri, dirEntry.documentId, normalizedBase)
            .sortedWith(compareBy<SafEntry> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    fun resolveEntry(relativePath: String): SafEntry? {
        val treeUri = activeTreeUri() ?: return null
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val norm = normalizeRelative(relativePath)
        if (norm.isEmpty()) {
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val name = querySingleString(rootUri, DocumentsContract.Document.COLUMN_DISPLAY_NAME) ?: "/"
            return SafEntry(
                documentId = rootDocId,
                name = name,
                relativePath = "",
                isDirectory = true,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                sizeBytes = 0L,
                lastModified = querySingleLong(rootUri, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            )
        }
        var currentDocId = rootDocId
        var currentEntry: SafEntry? = null
        val parts = norm.split('/').filter { it.isNotBlank() }
        val builtPath = StringBuilder()
        for (part in parts) {
            if (builtPath.isNotEmpty()) builtPath.append('/')
            builtPath.append(part)
            val children = queryChildren(treeUri, currentDocId, builtPath.toString().substringBeforeLast('/', ""))
            val match = children.firstOrNull { it.name == part }
                ?: children.firstOrNull { it.name.equals(part, ignoreCase = true) }
                ?: return null
            currentEntry = match
            currentDocId = match.documentId
        }
        return currentEntry
    }

    fun readText(relativePath: String): Result<String> = runCatching {
        val treeUri = activeTreeUri() ?: throw IllegalStateException("No hay almacenamiento montado en /mnt/storage.")
        val entry = resolveEntry(relativePath) ?: throw IllegalArgumentException("No encontrado en /mnt/storage: $relativePath")
        require(!entry.isDirectory) { "La ruta es un directorio: $relativePath" }
        require(entry.sizeBytes <= maxTextBytes || entry.sizeBytes == 0L) {
            "El archivo supera el límite de lectura (500 KB)."
        }
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
        val input: InputStream = context.contentResolver.openInputStream(docUri)
            ?: throw IllegalStateException("No se pudo abrir $relativePath")
        input.use { stream ->
            val bytes = stream.readBytes()
            require(bytes.size <= maxTextBytes) { "El archivo supera el límite de lectura (500 KB)." }
            String(bytes, Charsets.UTF_8)
        }
    }

    fun readBytes(relativePath: String): Result<ByteArray> = runCatching {
        val treeUri = activeTreeUri() ?: throw IllegalStateException("No hay almacenamiento montado en /mnt/storage.")
        val entry = resolveEntry(relativePath) ?: throw IllegalArgumentException("No encontrado en /mnt/storage: $relativePath")
        require(!entry.isDirectory) { "La ruta es un directorio: $relativePath" }
        require(entry.sizeBytes <= 2_000_000L || entry.sizeBytes == 0L) {
            "El archivo supera el límite de lectura binaria (2 MB)."
        }
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
        context.contentResolver.openInputStream(docUri)?.use { it.readBytes() }
            ?: throw IllegalStateException("No se pudo leer $relativePath")
    }

    fun writeText(relativePath: String, content: String, append: Boolean): Result<String> = runCatching {
        val treeUri = activeTreeUri() ?: throw IllegalStateException("No hay almacenamiento montado en /mnt/storage.")
        val norm = normalizeRelative(relativePath)
        require(norm.isNotEmpty()) { "Especifica un nombre de archivo válido." }
        val existing = resolveEntry(norm)
        val targetDocId = if (existing != null) {
            require(!existing.isDirectory) { "No se puede sobrescribir un directorio." }
            existing.documentId
        } else {
            val parentRel = norm.substringBeforeLast('/', "")
            val fileName = norm.substringAfterLast('/')
            val parentDocId = ensureDirectoriesInternal(treeUri, parentRel)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val mime = guessMimeType(fileName)
            val createdUri = DocumentsContract.createDocument(context.contentResolver, parentUri, mime, fileName)
                ?: throw IllegalStateException("Android no permitió crear '$fileName' en el almacenamiento montado.")
            DocumentsContract.getDocumentId(createdUri)
        }

        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, targetDocId)
        val mode = if (append && existing != null) "wa" else "wt"
        val out: OutputStream = context.contentResolver.openOutputStream(docUri, mode)
            ?: context.contentResolver.openOutputStream(docUri)
            ?: throw IllegalStateException("No se pudo escribir en $norm")
        out.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        "${if (append) "Anexado en" else "Guardado en"} /mnt/storage/$norm (${content.toByteArray(Charsets.UTF_8).size} bytes)."
    }

    fun createDirectory(relativePath: String): Result<String> = runCatching {
        val treeUri = activeTreeUri() ?: throw IllegalStateException("No hay almacenamiento montado en /mnt/storage.")
        val norm = normalizeRelative(relativePath)
        require(norm.isNotEmpty()) { "Especifica un nombre de carpeta." }
        ensureDirectoriesInternal(treeUri, norm)
        "Carpeta lista: /mnt/storage/$norm"
    }

    fun delete(relativePath: String): Result<String> = runCatching {
        val treeUri = activeTreeUri() ?: throw IllegalStateException("No hay almacenamiento montado en /mnt/storage.")
        val norm = normalizeRelative(relativePath)
        require(norm.isNotEmpty()) { "No se puede borrar la raíz de /mnt/storage." }
        val entry = resolveEntry(norm) ?: throw IllegalArgumentException("No existe: /mnt/storage/$norm")
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
        val ok = DocumentsContract.deleteDocument(context.contentResolver, docUri)
        if (!ok) throw IllegalStateException("No se pudo eliminar /mnt/storage/$norm.")
        "Eliminado: /mnt/storage/$norm"
    }

    fun rename(srcRel: String, newName: String): Result<String> = runCatching {
        val treeUri = activeTreeUri() ?: throw IllegalStateException("No hay almacenamiento montado en /mnt/storage.")
        val norm = normalizeRelative(srcRel)
        require(norm.isNotEmpty()) { "No se puede renombrar la raíz." }
        val entry = resolveEntry(norm) ?: throw IllegalArgumentException("No existe: /mnt/storage/$norm")
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
        val renamedUri = DocumentsContract.renameDocument(context.contentResolver, docUri, newName)
            ?: throw IllegalStateException("No se pudo renombrar $norm.")
        "Renombrado a ${renamedUri.lastPathSegment ?: newName}."
    }

    fun walkEntries(startRel: String = "", maxItems: Int = 200): List<SafEntry> {
        val treeUri = activeTreeUri() ?: return emptyList()
        val start = resolveEntry(startRel) ?: return emptyList()
        val results = mutableListOf<SafEntry>()
        fun recurse(docId: String, relPrefix: String, depth: Int) {
            if (results.size >= maxItems || depth > 8) return
            val children = queryChildren(treeUri, docId, relPrefix)
                .sortedWith(compareBy<SafEntry> { !it.isDirectory }.thenBy { it.name.lowercase() })
            for (child in children) {
                if (results.size >= maxItems) return
                results.add(child)
                if (child.isDirectory) {
                    recurse(child.documentId, child.relativePath, depth + 1)
                }
            }
        }
        if (!start.isDirectory) return listOf(start)
        recurse(start.documentId, normalizeRelative(startRel), 0)
        return results
    }

    fun searchText(term: String, startRel: String = "", ignoreCase: Boolean = true, maxHits: Int = 80): List<String> {
        val entries = walkEntries(startRel, maxItems = 180).filter { !it.isDirectory && it.sizeBytes <= maxTextBytes }
        val hits = mutableListOf<String>()
        for (entry in entries) {
            if (hits.size >= maxHits) break
            if (!isProbablyTextFile(entry.name, entry.mimeType)) continue
            readText(entry.relativePath).onSuccess { text ->
                text.lines().forEachIndexed { idx, line ->
                    if (hits.size < maxHits && line.contains(term, ignoreCase = ignoreCase)) {
                        hits.add("/mnt/storage/${entry.relativePath}:${idx + 1}: ${line.trim().take(120)}")
                    }
                }
            }
        }
        return hits
    }

    private fun ensureDirectoriesInternal(treeUri: Uri, relativeDir: String): String {
        var currentDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val norm = normalizeRelative(relativeDir)
        if (norm.isEmpty()) return currentDocId
        val parts = norm.split('/').filter { it.isNotBlank() }
        val builtPath = StringBuilder()
        for (part in parts) {
            val baseRel = builtPath.toString()
            if (builtPath.isNotEmpty()) builtPath.append('/')
            builtPath.append(part)
            val existing = queryChildren(treeUri, currentDocId, baseRel)
                .firstOrNull { it.isDirectory && it.name.equals(part, ignoreCase = true) }
            currentDocId = if (existing != null) {
                existing.documentId
            } else {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
                val created = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    part
                ) ?: throw IllegalStateException("No se pudo crear la carpeta '$part'.")
                DocumentsContract.getDocumentId(created)
            }
        }
        return currentDocId
    }

    private fun queryChildren(treeUri: Uri, parentDocId: String, parentRel: String): List<SafEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val out = mutableListOf<SafEntry>()
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val rel = if (parentRel.isEmpty()) name else "$parentRel/$name"
                    out.add(
                        SafEntry(
                            documentId = docId,
                            name = name,
                            relativePath = rel,
                            isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            mimeType = mime,
                            sizeBytes = size,
                            lastModified = mod
                        )
                    )
                }
            }
        }
        return out
    }

    private fun querySingleString(docUri: Uri, column: String): String? = runCatching {
        context.contentResolver.query(docUri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun querySingleLong(docUri: Uri, column: String): Long = runCatching {
        context.contentResolver.query(docUri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)

    fun normalizeRelative(raw: String): String {
        val cleaned = raw.trim().replace('\\', '/').trim('/')
        if (cleaned.isEmpty() || cleaned == ".") return ""
        val stack = mutableListOf<String>()
        for (part in cleaned.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> stack.add(part)
            }
        }
        return stack.joinToString("/")
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "sh", "bash" -> "text/x-shellscript"
            "txt", "md", "log", "csv", "ini", "conf", "env", "yml", "yaml", "toml", "py", "js", "kt", "java" -> "text/plain"
            "json" -> "application/json"
            "xml", "html", "htm" -> "text/html"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    private fun isProbablyTextFile(name: String, mime: String): Boolean {
        if (mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") || mime.contains("javascript") || mime.contains("shell")) {
            return true
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("sh", "bash", "txt", "md", "json", "csv", "log", "conf", "ini", "env", "yml", "yaml", "toml", "py", "js", "ts", "kt", "java", "c", "h", "cpp", "xml", "html", "css", "sql")
    }
}
