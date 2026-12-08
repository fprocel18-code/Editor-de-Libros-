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
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed interface LibraryLoadResult {
    data object NotLinked : LibraryLoadResult
    data class PermissionLost(val folderName: String?) : LibraryLoadResult
    data class Ready(val folderName: String, val books: List<BookLibraryItem>) : LibraryLoadResult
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
        val raw = prefs.getString(KEY_TREE_URI, null)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun linkFolder(treeUri: Uri): Boolean {
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            appContext.contentResolver.takePersistableUriPermission(treeUri, rwFlags)
        } catch (_: SecurityException) {
            try {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
        } catch (_: Exception) {
        }
        prefs.edit().putString(KEY_TREE_URI, treeUri.toString()).commit()
        return true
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
        prefs.edit().remove(KEY_TREE_URI).commit()
    }

    suspend fun loadLibrary(): LibraryLoadResult = withContext(Dispatchers.IO) {
        val treeUri = getSavedFolderUri() ?: return@withContext LibraryLoadResult.NotLinked
        val fallbackName = treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null }

        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return@withContext LibraryLoadResult.PermissionLost(fallbackName)
        }

        val folderName = queryFolderDisplayName(treeUri, rootDocId) ?: fallbackName ?: "Carpeta vinculada"
        val books = ArrayList<BookLibraryItem>()
        val subfolderIds = ArrayList<String>()

        val directSuccess = scanDirectory(
            treeUri = treeUri,
            parentDocId = rootDocId,
            outBooks = books,
            outSubfolderIds = subfolderIds
        )
        if (!directSuccess) {
            return@withContext LibraryLoadResult.PermissionLost(folderName)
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

        LibraryLoadResult.Ready(folderName, books)
    }

    private fun scanDirectory(
        treeUri: Uri,
        parentDocId: String,
        outBooks: MutableList<BookLibraryItem>,
        outSubfolderIds: MutableList<String>
    ): Boolean {
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        } catch (_: Exception) {
            return false
        }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        return try {
            val cursor = appContext.contentResolver.query(childrenUri, projection, null, null, null)
                ?: return false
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
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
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
    }
}
