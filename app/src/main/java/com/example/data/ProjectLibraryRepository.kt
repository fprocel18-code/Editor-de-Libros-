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
import com.example.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed interface LibraryLoadResult {
    data object NotLinked : LibraryLoadResult
    data class PermissionLost(val folderName: String?) : LibraryLoadResult
    data class Ready(val folderName: String, val books: List<BookLibraryItem>) : LibraryLoadResult
}

class ProjectLibraryRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSavedViewMode(): com.example.model.LibraryViewMode {
        val raw = prefs.getString(KEY_VIEW_MODE, com.example.model.LibraryViewMode.GRID.name)
        return runCatching { com.example.model.LibraryViewMode.valueOf(raw ?: "GRID") }
            .getOrDefault(com.example.model.LibraryViewMode.GRID)
    }

    fun saveViewMode(mode: com.example.model.LibraryViewMode) {
        prefs.edit().putString(KEY_VIEW_MODE, mode.name).apply()
    }

    fun getSavedFolderUri(): Uri? {
        val raw = prefs.getString(KEY_TREE_URI, null)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun hasPersistedReadWritePermission(treeUri: Uri): Boolean {
        val persisted = appContext.contentResolver.persistedUriPermissions
        return persisted.any {
            it.uri == treeUri && it.isReadPermission && it.isWritePermission
        }
    }

    fun linkFolder(treeUri: Uri): Boolean {
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
            prefs.edit().putString(KEY_TREE_URI, treeUri.toString()).apply()
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun unlinkFolder() {
        val existing = getSavedFolderUri()
        if (existing != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                appContext.contentResolver.releasePersistableUriPermission(existing, flags)
            } catch (_: Exception) {
            }
        }
        prefs.edit().remove(KEY_TREE_URI).apply()
    }

    suspend fun loadLibrary(): LibraryLoadResult = withContext(Dispatchers.IO) {
        val treeUri = getSavedFolderUri() ?: return@withContext LibraryLoadResult.NotLinked
        if (!hasPersistedReadWritePermission(treeUri)) {
            val fallbackName = treeUri.lastPathSegment?.substringAfterLast(':')
            return@withContext LibraryLoadResult.PermissionLost(fallbackName)
        }

        val folderName = queryFolderDisplayName(treeUri)
        val books = ArrayList<BookLibraryItem>()
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
        } catch (_: Exception) {
            return@withContext LibraryLoadResult.PermissionLost(folderName)
        }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        try {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""
                    val lastMod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (!displayName.endsWith(".json", ignoreCase = true)) continue

                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val summary = readSummarySafely(docUri, displayName) ?: continue
                    val cleanTitle = summary.title
                        ?: displayName.removeSuffix(".json").removeSuffix(".JSON")

                    books.add(
                        BookLibraryItem(
                            documentUriString = docUri.toString(),
                            fileName = displayName,
                            displayTitle = cleanTitle,
                            chapterCount = summary.chapterCount,
                            lastModifiedMillis = lastMod,
                            coverDataUri = summary.coverDataUri,
                            fontSizePt = summary.fontSizePt
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext LibraryLoadResult.PermissionLost(folderName)
        } catch (_: Exception) {
            return@withContext LibraryLoadResult.Ready(folderName, emptyList())
        }

        LibraryLoadResult.Ready(folderName, books)
    }

    suspend fun createBookInLinkedFolder(title: String): Pair<Uri, LoadedProject>? = withContext(Dispatchers.IO) {
        val treeUri = getSavedFolderUri() ?: return@withContext null
        if (!hasPersistedReadWritePermission(treeUri)) return@withContext null

        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri)
        )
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
        val initialJson = ProjectJsonSerializer.toJson(
            chapters = initialChapters,
            fontSizePt = 12,
            includeCover = false,
            coverDataUri = null,
            bookTitle = cleanTitle
        )
        val wrote = writeTextToDocumentUri(createdUri, initialJson)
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
            val content = appContext.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: return@withContext null
            ProjectJsonSerializer.fromJson(content, fileName)
        } catch (_: Exception) {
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
        val json = ProjectJsonSerializer.toJson(
            chapters = chapters,
            fontSizePt = fontSizePt,
            includeCover = includeCover,
            coverDataUri = coverDataUri,
            bookTitle = bookTitle
        )
        writeTextToDocumentUri(uri, json)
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
        if (!hasPersistedReadWritePermission(treeUri)) return@withContext null

        val loaded = openProjectDocument(sourceUri) ?: return@withContext null
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri)
        )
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

        val json = ProjectJsonSerializer.toJson(
            chapters = loaded.chapters,
            fontSizePt = loaded.fontSizePt,
            includeCover = loaded.includeCover,
            coverDataUri = loaded.coverDataUri,
            bookTitle = "$suggestedTitle (copia)"
        )
        if (writeTextToDocumentUri(createdUri, json)) createdUri else null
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
            val file = File(appContext.filesDir, DRAFT_FILE_NAME)
            val json = ProjectJsonSerializer.toJson(
                chapters = chapters,
                fontSizePt = fontSizePt,
                includeCover = includeCover,
                coverDataUri = coverDataUri,
                bookTitle = bookTitle
            )
            file.writeText(json, Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private fun readSummarySafely(docUri: Uri, displayName: String) = try {
        val text = appContext.contentResolver.openInputStream(docUri)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() }
        if (text != null) ProjectJsonSerializer.readSummaryOrNull(text, displayName) else null
    } catch (_: Exception) {
        null
    }

    private fun writeTextToDocumentUri(uri: Uri, content: String): Boolean {
        return try {
            val stream = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: return false
            stream.use { os ->
                os.write(content.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun queryFolderDisplayName(treeUri: Uri): String {
        return try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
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
            treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "Carpeta vinculada"
        } catch (_: Exception) {
            treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "Carpeta vinculada"
        }
    }

    companion object {
        private const val PREFS_NAME = "book_library_prefs"
        private const val KEY_TREE_URI = "linked_folder_tree_uri"
        private const val KEY_VIEW_MODE = "library_view_mode"
        private const val DRAFT_FILE_NAME = "active_draft_backup.json"
    }
}
