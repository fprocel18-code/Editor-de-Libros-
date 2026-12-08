package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.domain.BookTextProcessor
import com.example.domain.LoadedProject
import com.example.domain.ProjectJsonSerializer
import com.example.model.BookLibraryItem
import com.example.model.ChapterState
import com.example.model.LibraryViewMode
import com.example.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

sealed interface LibraryLoadResult {
    data object NotLinked : LibraryLoadResult
    data class PermissionLost(val folderName: String?) : LibraryLoadResult
    data class TransientError(val folderName: String?) : LibraryLoadResult
    data class Ready(val folderName: String, val books: List<BookLibraryItem>) : LibraryLoadResult
}

data class CachedLibrarySnapshot(
    val folderUriString: String,
    val folderName: String,
    val books: List<BookLibraryItem>
)

private enum class ScanOutcome {
    OK,
    PERMISSION_DENIED,
    TRANSIENT_ERROR
}

class ProjectLibraryRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSavedViewMode(): LibraryViewMode {
        val raw = prefs.getString(KEY_VIEW_MODE, LibraryViewMode.LIST.name)
        return runCatching { LibraryViewMode.valueOf(raw ?: LibraryViewMode.LIST.name) }
            .getOrDefault(LibraryViewMode.LIST)
    }

    fun saveViewMode(mode: LibraryViewMode) {
        prefs.edit().putString(KEY_VIEW_MODE, mode.name).apply()
    }

    fun getSavedFolderUri(): Uri? {
        val raw = prefs.getString(KEY_TREE_URI, null)?.takeIf { it.isNotBlank() }
        if (raw != null) {
            val parsed = runCatching { Uri.parse(raw) }.getOrNull()
            if (parsed != null) return parsed
        }
        val persistedTree = runCatching {
            appContext.contentResolver.persistedUriPermissions
                .lastOrNull { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
                ?.uri
        }.getOrNull()
        if (persistedTree != null) {
            prefs.edit().putString(KEY_TREE_URI, persistedTree.toString()).commit()
        }
        return persistedTree
    }

    fun linkFolder(treeUri: Uri, grantedFlags: Int = 0): Boolean {
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val preferredFlags = (grantedFlags and rwFlags).let { if (it != 0) it else rwFlags }

        var persisted = false
        try {
            appContext.contentResolver.takePersistableUriPermission(treeUri, preferredFlags)
            persisted = true
        } catch (_: Throwable) {
        }
        if (!persisted && preferredFlags != Intent.FLAG_GRANT_READ_URI_PERMISSION) {
            try {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                persisted = true
            } catch (_: Throwable) {
            }
        }

        // Release stale tree grants for other folders so we never hit Android's persisted URI limit
        try {
            val targetStr = treeUri.toString()
            for (perm in appContext.contentResolver.persistedUriPermissions) {
                if (DocumentsContract.isTreeUri(perm.uri) && perm.uri.toString() != targetStr) {
                    try {
                        appContext.contentResolver.releasePersistableUriPermission(perm.uri, rwFlags)
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }

        val previousUri = prefs.getString(KEY_TREE_URI, null)
        prefs.edit().putString(KEY_TREE_URI, treeUri.toString()).commit()
        if (previousUri != treeUri.toString()) {
            clearLibraryCache()
        }
        return true
    }

    fun unlinkFolder() {
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val existing = getSavedFolderUri()
        if (existing != null) {
            try {
                appContext.contentResolver.releasePersistableUriPermission(existing, rwFlags)
            } catch (_: Exception) {
            }
        }
        try {
            for (perm in appContext.contentResolver.persistedUriPermissions) {
                if (DocumentsContract.isTreeUri(perm.uri)) {
                    try {
                        appContext.contentResolver.releasePersistableUriPermission(perm.uri, rwFlags)
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }
        prefs.edit().remove(KEY_TREE_URI).commit()
        clearLibraryCache()
    }

    suspend fun loadCachedLibrarySnapshot(): CachedLibrarySnapshot? = withContext(Dispatchers.IO) {
        val savedUri = getSavedFolderUri()?.toString() ?: return@withContext null
        val cacheFile = File(appContext.filesDir, LIBRARY_CACHE_FILE_NAME)
        if (!cacheFile.exists()) return@withContext null
        try {
            val root = JSONObject(cacheFile.readText(Charsets.UTF_8))
            val cachedUri = root.optString("folderUri", "")
            if (cachedUri != savedUri) return@withContext null
            val folderName = root.optString("folderName", "Carpeta vinculada").ifBlank { "Carpeta vinculada" }
            val arr = root.optJSONArray("books") ?: JSONArray()
            val items = ArrayList<BookLibraryItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val docUri = obj.optString("uri", "").takeIf { it.isNotBlank() } ?: continue
                val fileName = obj.optString("fileName", "").takeIf { it.isNotBlank() } ?: continue
                val displayTitle = obj.optString("displayTitle", fileName).ifBlank { fileName }
                items.add(
                    BookLibraryItem(
                        documentUriString = docUri,
                        fileName = fileName,
                        displayTitle = displayTitle,
                        chapterCount = obj.optInt("chapterCount", 0),
                        lastModifiedMillis = obj.optLong("lastModifiedMillis", 0L),
                        fontSizePt = obj.optInt("fontSizePt", 12)
                    )
                )
            }
            CachedLibrarySnapshot(folderUriString = savedUri, folderName = folderName, books = items)
        } catch (_: Throwable) {
            null
        }
    }

    private fun saveLibraryCache(folderUriString: String, folderName: String, books: List<BookLibraryItem>) {
        try {
            val arr = JSONArray()
            for (book in books) {
                arr.put(
                    JSONObject().apply {
                        put("uri", book.documentUriString)
                        put("fileName", book.fileName)
                        put("displayTitle", book.displayTitle)
                        put("chapterCount", book.chapterCount)
                        put("lastModifiedMillis", book.lastModifiedMillis)
                        put("fontSizePt", book.fontSizePt)
                    }
                )
            }
            val root = JSONObject().apply {
                put("folderUri", folderUriString)
                put("folderName", folderName)
                put("books", arr)
            }
            val target = File(appContext.filesDir, LIBRARY_CACHE_FILE_NAME)
            val tmp = File(appContext.filesDir, "$LIBRARY_CACHE_FILE_NAME.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
    }

    private fun clearLibraryCache() {
        try {
            File(appContext.filesDir, LIBRARY_CACHE_FILE_NAME).delete()
        } catch (_: Throwable) {
        }
    }

    suspend fun loadLibrary(): LibraryLoadResult = withContext(Dispatchers.IO) {
        val treeUri = getSavedFolderUri() ?: return@withContext LibraryLoadResult.NotLinked
        val fallbackName = treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null }

        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: SecurityException) {
            return@withContext LibraryLoadResult.PermissionLost(fallbackName)
        } catch (_: Exception) {
            return@withContext LibraryLoadResult.TransientError(fallbackName)
        }

        val folderName = queryFolderDisplayName(treeUri, rootDocId) ?: fallbackName ?: "Carpeta vinculada"
        val books = ArrayList<BookLibraryItem>()
        val subfolderIds = ArrayList<String>()

        var outcome = scanDirectory(
            treeUri = treeUri,
            parentDocId = rootDocId,
            outBooks = books,
            outSubfolderIds = subfolderIds
        )
        if (outcome == ScanOutcome.TRANSIENT_ERROR) {
            delay(150L)
            books.clear()
            subfolderIds.clear()
            outcome = scanDirectory(
                treeUri = treeUri,
                parentDocId = rootDocId,
                outBooks = books,
                outSubfolderIds = subfolderIds
            )
        }

        when (outcome) {
            ScanOutcome.PERMISSION_DENIED -> return@withContext LibraryLoadResult.PermissionLost(folderName)
            ScanOutcome.TRANSIENT_ERROR -> return@withContext LibraryLoadResult.TransientError(folderName)
            ScanOutcome.OK -> Unit
        }

        if (books.isEmpty() && subfolderIds.isNotEmpty()) {
            val dummySubs = ArrayList<String>()
            for (subId in subfolderIds.take(15)) {
                scanDirectory(
                    treeUri = treeUri,
                    parentDocId = subId,
                    outBooks = books,
                    outSubfolderIds = dummySubs
                )
            }
        }

        saveLibraryCache(treeUri.toString(), folderName, books)
        LibraryLoadResult.Ready(folderName, books)
    }

    private fun scanDirectory(
        treeUri: Uri,
        parentDocId: String,
        outBooks: MutableList<BookLibraryItem>,
        outSubfolderIds: MutableList<String>
    ): ScanOutcome {
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        } catch (_: Exception) {
            return ScanOutcome.TRANSIENT_ERROR
        }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        return try {
            val cursor = appContext.contentResolver.query(childrenUri, projection, null, null, null)
                ?: return ScanOutcome.TRANSIENT_ERROR
            cursor.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (c.moveToNext()) {
                    val docId = if (idIdx >= 0 && !c.isNull(idIdx)) c.getString(idIdx) else null
                    val displayName = if (nameIdx >= 0 && !c.isNull(nameIdx)) c.getString(nameIdx) else null
                    if (docId.isNullOrBlank() || displayName.isNullOrBlank()) continue
                    if (displayName.startsWith(".")) continue

                    val mime = if (mimeIdx >= 0 && !c.isNull(mimeIdx)) c.getString(mimeIdx) ?: "" else ""
                    val lastMod = if (modIdx >= 0 && !c.isNull(modIdx)) c.getLong(modIdx) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        outSubfolderIds.add(docId)
                        continue
                    }

                    val isJson = displayName.endsWith(".json", ignoreCase = true) ||
                        mime.equals("application/json", ignoreCase = true) ||
                        mime.equals("text/json", ignoreCase = true)
                    if (!isJson) continue

                    try {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val summary = readSummarySafely(docUri, displayName)
                        val fallbackTitle = displayName
                            .removeSuffix(".json")
                            .removeSuffix(".JSON")
                            .ifBlank { displayName }
                        val cleanTitle = summary?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle

                        outBooks.add(
                            BookLibraryItem(
                                documentUriString = docUri.toString(),
                                fileName = displayName,
                                displayTitle = cleanTitle,
                                chapterCount = summary?.chapterCount ?: 0,
                                lastModifiedMillis = lastMod,
                                fontSizePt = summary?.fontSizePt ?: 12
                            )
                        )
                    } catch (_: Throwable) {
                        // Never let a single unreadable entry abort scanning the remaining folder
                    }
                }
            }
            ScanOutcome.OK
        } catch (_: SecurityException) {
            ScanOutcome.PERMISSION_DENIED
        } catch (_: Exception) {
            ScanOutcome.TRANSIENT_ERROR
        }
    }

    suspend fun createBookInLinkedFolder(title: String): Pair<Uri, LoadedProject>? = withContext(Dispatchers.IO) {
        val treeUri = getSavedFolderUri() ?: return@withContext null

        val parentDocUri = try {
            DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
        } catch (_: Exception) {
            return@withContext null
        }

        val cleanTitle = title.trim().ifEmpty { "Nuevo Libro" }
        val fileBase = BookTextProcessor.sanitizeBookFileName(cleanTitle)
        val targetName = "$fileBase.json"

        val createdUri = try {
            DocumentsContract.createDocument(
                appContext.contentResolver,
                parentDocUri,
                "application/json",
                targetName
            )
        } catch (_: Exception) {
            null
        } ?: return@withContext null

        val initialChapters = listOf(ChapterState())
        val wrote = writeProjectStreamingToUri(
            uri = createdUri,
            chapters = initialChapters,
            fontSizePt = 12,
            includeCover = false,
            coverDataUri = null,
            bookTitle = cleanTitle
        )
        if (!wrote) return@withContext null

        val actualName = ImageUtils.queryDisplayName(appContext, createdUri)
            ?.removeSuffix(".json")
            ?.removeSuffix(".JSON")
            ?.ifBlank { cleanTitle }
            ?: cleanTitle

        createdUri to LoadedProject(
            title = actualName,
            chapters = initialChapters,
            fontSizePt = 12,
            includeCover = false,
            coverDataUri = null
        )
    }

    suspend fun openProjectDocument(uri: Uri): LoadedProject? = withContext(Dispatchers.IO) {
        try {
            val fileName = ImageUtils.queryDisplayName(appContext, uri)
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                ProjectJsonSerializer.fromJsonFromStream(stream, fileName)
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun saveProjectToDocument(
        uri: Uri,
        bookTitle: String,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ): Boolean = withContext(Dispatchers.IO) {
        writeProjectStreamingToUri(
            uri = uri,
            chapters = chapters,
            fontSizePt = fontSizePt,
            includeCover = includeCover,
            coverDataUri = coverDataUri,
            bookTitle = bookTitle
        )
    }

    suspend fun renameBookDocument(uri: Uri, newTitle: String): Uri? = withContext(Dispatchers.IO) {
        val cleanBase = BookTextProcessor.sanitizeBookFileName(newTitle)
        try {
            val renamedUri = DocumentsContract.renameDocument(
                appContext.contentResolver,
                uri,
                "$cleanBase.json"
            )
            renamedUri ?: uri
        } catch (_: Exception) {
            null
        }
    }

    suspend fun duplicateBookDocument(sourceUri: Uri, suggestedTitle: String): Uri? = withContext(Dispatchers.IO) {
        val treeUri = getSavedFolderUri() ?: return@withContext null
        val loaded = openProjectDocument(sourceUri) ?: return@withContext null
        val parentDocUri = try {
            DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
        } catch (_: Exception) {
            return@withContext null
        }

        val cleanBase = BookTextProcessor.sanitizeBookFileName("$suggestedTitle (copia)")
        val createdUri = try {
            DocumentsContract.createDocument(
                appContext.contentResolver,
                parentDocUri,
                "application/json",
                "$cleanBase.json"
            )
        } catch (_: Exception) {
            null
        } ?: return@withContext null

        val wrote = writeProjectStreamingToUri(
            uri = createdUri,
            chapters = loaded.chapters,
            fontSizePt = loaded.fontSizePt,
            includeCover = loaded.includeCover,
            coverDataUri = loaded.coverDataUri,
            bookTitle = "$suggestedTitle (copia)"
        )
        if (wrote) createdUri else null
    }

    suspend fun deleteBookDocument(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            DocumentsContract.deleteDocument(appContext.contentResolver, uri)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun saveLocalDraftBackup(
        bookTitle: String,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?
    ) = withContext(Dispatchers.IO) {
        try {
            val target = File(appContext.filesDir, DRAFT_FILE_NAME)
            val tmp = File(appContext.filesDir, "$DRAFT_FILE_NAME.tmp")
            FileOutputStream(tmp).use { fos ->
                ProjectJsonSerializer.writeJsonToStream(
                    outputStream = fos,
                    chapters = chapters,
                    fontSizePt = fontSizePt,
                    includeCover = includeCover,
                    coverDataUri = coverDataUri,
                    bookTitle = bookTitle
                )
                fos.flush()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun readSummarySafely(docUri: Uri, displayName: String) = try {
        appContext.contentResolver.openInputStream(docUri)?.use { stream ->
            ProjectJsonSerializer.readSummaryFromStream(stream, displayName)
        }
    } catch (_: Throwable) {
        null
    }

    private fun writeProjectStreamingToUri(
        uri: Uri,
        chapters: List<ChapterState>,
        fontSizePt: Int,
        includeCover: Boolean,
        coverDataUri: String?,
        bookTitle: String?
    ): Boolean {
        return try {
            val stream = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: return false
            stream.use { os ->
                ProjectJsonSerializer.writeJsonToStream(
                    outputStream = os,
                    chapters = chapters,
                    fontSizePt = fontSizePt,
                    includeCover = includeCover,
                    coverDataUri = coverDataUri,
                    bookTitle = bookTitle
                )
                os.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun queryFolderDisplayName(treeUri: Uri, rootDocId: String): String? {
        return try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            appContext.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "book_library_prefs"
        private const val KEY_TREE_URI = "linked_folder_tree_uri"
        private const val KEY_VIEW_MODE = "library_view_mode_v2"
        private const val DRAFT_FILE_NAME = "active_draft_backup.json"
        private const val LIBRARY_CACHE_FILE_NAME = "linked_library_cache.json"
    }
}
