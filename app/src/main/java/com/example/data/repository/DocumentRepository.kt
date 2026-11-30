package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.db.BookmarkEntity
import com.example.data.db.DocumentEntity
import com.example.data.db.HeadingEntity
import com.example.data.db.PagetalkDatabase
import com.example.data.db.SentenceEntity
import com.example.data.model.LibrarySortOrder
import com.example.data.model.SkipChoices
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed interface PdfImportResult {
    data class Success(val document: DocumentEntity) : PdfImportResult
    data class PasswordRequired(val document: DocumentEntity) : PdfImportResult
    data class Damaged(val message: String = "This PDF could not be opened. It may be damaged.") : PdfImportResult
}

sealed interface UnlockResult {
    data class Unlocked(val pageCount: Int) : UnlockResult
    data object WrongPassword : UnlockResult
    data object Damaged : UnlockResult
}

class DocumentRepository(
    private val context: Context,
    private val database: PagetalkDatabase
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val pdfsDir = File(context.filesDir, "pdfs").apply { mkdirs() }
    private val thumbsDir = File(context.filesDir, "thumbnails").apply { mkdirs() }

    fun observeDocuments(sortOrder: LibrarySortOrder): Flow<List<DocumentEntity>> = when (sortOrder) {
        LibrarySortOrder.RECENT -> database.documentDao().observeAllByRecent()
        LibrarySortOrder.NAME -> database.documentDao().observeAllByName()
        LibrarySortOrder.ADDED -> database.documentDao().observeAllByAdded()
    }

    fun observeDocument(id: Long): Flow<DocumentEntity?> = database.documentDao().observeById(id)

    suspend fun getDocument(id: Long): DocumentEntity? = database.documentDao().getById(id)

    fun observeSentences(documentId: Long): Flow<List<SentenceEntity>> =
        database.sentenceDao().observeForDocument(documentId)

    suspend fun getSentences(documentId: Long): List<SentenceEntity> =
        database.sentenceDao().getForDocument(documentId)

    fun observeHeadings(documentId: Long): Flow<List<HeadingEntity>> =
        database.headingDao().observeForDocument(documentId)

    fun observeAllBookmarks(): Flow<List<BookmarkEntity>> =
        database.bookmarkDao().observeAll()

    fun observeBookmarksForDocument(documentId: Long): Flow<List<BookmarkEntity>> =
        database.bookmarkDao().observeForDocument(documentId)

    fun observeUserSkippedCount(documentId: Long): Flow<Int> =
        database.sentenceDao().observeUserSkippedCount(documentId)

    /**
     * Copies a PDF from SAF / Share / Open-With Uri into app-private storage so it always opens
     * even if the original file is moved or deleted.
     */
    suspend fun importPdf(
        uri: Uri,
        defaultSkipChoices: SkipChoices
    ): PdfImportResult = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri)
        val fileName = "${UUID.randomUUID()}.pdf"
        val destFile = File(pdfsDir, fileName)

        try {
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext PdfImportResult.Damaged()
            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (!destFile.exists() || destFile.length() == 0L) {
                destFile.delete()
                return@withContext PdfImportResult.Damaged()
            }

            // Inspect PDF with PDFBox to validate integrity, page count, or password lock
            var pageCount = 0
            var isPasswordProtected = false
            try {
                PDDocument.load(destFile).use { pdDoc ->
                    pageCount = pdDoc.numberOfPages
                }
            } catch (_: InvalidPasswordException) {
                isPasswordProtected = true
            } catch (_: Throwable) {
                destFile.delete()
                return@withContext PdfImportResult.Damaged()
            }

            val thumbPath = if (!isPasswordProtected && pageCount > 0) {
                generateThumbnail(destFile, fileName.removeSuffix(".pdf"))
            } else {
                null
            }

            val now = System.currentTimeMillis()
            val entity = DocumentEntity(
                name = displayName,
                storedFilePath = destFile.absolutePath,
                thumbnailPath = thumbPath,
                fileSizeBytes = destFile.length(),
                pageCount = pageCount,
                lastOpenedAt = now,
                addedAt = now,
                isPasswordProtected = isPasswordProtected,
                skipHeadersFooters = defaultSkipChoices.skipHeadersFooters,
                skipPageNumbers = defaultSkipChoices.skipPageNumbers,
                skipFootnotes = defaultSkipChoices.skipFootnotes,
                skipTables = defaultSkipChoices.skipTables,
                readWebLinksInFull = defaultSkipChoices.readWebLinksInFull,
                sayPictureNotice = defaultSkipChoices.sayPictureNotice
            )

            val id = database.documentDao().insert(entity)
            val saved = entity.copy(id = id)

            if (isPasswordProtected) {
                PdfImportResult.PasswordRequired(saved)
            } else {
                PdfImportResult.Success(saved)
            }
        } catch (_: Throwable) {
            runCatching { destFile.delete() }
            PdfImportResult.Damaged()
        }
    }

    suspend fun verifyPassword(doc: DocumentEntity, password: String): UnlockResult =
        withContext(Dispatchers.IO) {
            val file = File(doc.storedFilePath)
            if (!file.exists()) return@withContext UnlockResult.Damaged
            try {
                PDDocument.load(file, password).use { pdDoc ->
                    val pages = pdDoc.numberOfPages
                    if (doc.pageCount != pages) {
                        database.documentDao().update(doc.copy(pageCount = pages))
                    }
                    UnlockResult.Unlocked(pages)
                }
            } catch (_: InvalidPasswordException) {
                UnlockResult.WrongPassword
            } catch (_: Throwable) {
                UnlockResult.Damaged
            }
        }

    suspend fun renameDocument(docId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        database.documentDao().rename(docId, clean)
        database.bookmarkDao().updateDocumentName(docId, clean)
    }

    suspend fun removeDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        database.documentDao().deleteById(doc.id)
        runCatching { File(doc.storedFilePath).delete() }
        doc.thumbnailPath?.let { runCatching { File(it).delete() } }
    }

    suspend fun removeAllDocuments() = withContext(Dispatchers.IO) {
        val all = database.documentDao().getAll()
        database.documentDao().deleteAll()
        for (doc in all) {
            runCatching { File(doc.storedFilePath).delete() }
            doc.thumbnailPath?.let { runCatching { File(it).delete() } }
        }
    }

    suspend fun saveProgress(docId: Long, page: Int, sentenceIndex: Int) {
        database.documentDao().updateProgress(docId, page, sentenceIndex, System.currentTimeMillis())
    }

    suspend fun touchLastOpened(docId: Long) {
        database.documentDao().touchLastOpened(docId, System.currentTimeMillis())
    }

    suspend fun updateDocumentSkipChoices(docId: Long, choices: SkipChoices) {
        database.documentDao().updateSkipChoices(
            id = docId,
            headers = choices.skipHeadersFooters,
            pageNums = choices.skipPageNumbers,
            footnotes = choices.skipFootnotes,
            tables = choices.skipTables,
            links = choices.readWebLinksInFull,
            pictures = choices.sayPictureNotice
        )
    }

    /**
     * Rule 14: Skip lines like this across the whole document.
     */
    suspend fun skipSimilarLines(docId: Long, normalizedPattern: String) {
        if (normalizedPattern.isBlank()) return
        database.sentenceDao().markPatternSkipped(docId, normalizedPattern)
        val doc = database.documentDao().getById(docId) ?: return
        val existing = runCatching {
            json.decodeFromString<List<String>>(doc.customSkipPatternsJson).toMutableSet()
        }.getOrDefault(mutableSetOf())
        existing.add(normalizedPattern)
        database.documentDao().updateCustomSkipPatterns(docId, json.encodeToString(existing.toList()))
    }

    /**
     * Rule 14: Bring back skipped lines for this document.
     */
    suspend fun bringBackSkippedLines(docId: Long) {
        database.sentenceDao().resetUserSkips(docId)
        database.documentDao().updateCustomSkipPatterns(docId, "[]")
    }

    suspend fun addBookmark(
        doc: DocumentEntity,
        pageNumber: Int,
        sentenceIndex: Int,
        sentenceText: String
    ) {
        val preview = sentenceText.trim().take(160)
        database.bookmarkDao().insert(
            BookmarkEntity(
                documentId = doc.id,
                documentName = doc.name,
                pageNumber = pageNumber,
                sentenceIndex = sentenceIndex,
                sentencePreview = preview
            )
        )
    }

    suspend fun removeBookmark(bookmarkId: Long) {
        database.bookmarkDao().deleteById(bookmarkId)
    }

    fun createShareIntent(doc: DocumentEntity): Intent? {
        val file = File(doc.storedFilePath)
        if (!file.exists()) return null
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, doc.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        var name: String? = null
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) name = cursor.getString(idx)
                        }
                    }
            }
        }
        val fallback = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Untitled PDF"
        return fallback.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "Untitled PDF" }
    }

    private fun generateThumbnail(pdfFile: File, idPrefix: String): String? {
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    val page = renderer.openPage(0)
                    try {
                        val width = 220
                        val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val height = (width * aspect).toInt().coerceIn(220, 360)
                        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val thumbFile = File(thumbsDir, "${idPrefix}.png")
                        FileOutputStream(thumbFile).use { out ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
                        }
                        bmp.recycle()
                        thumbFile.absolutePath
                    } finally {
                        page.close()
                    }
                }
            }
        }.getOrNull()
    }
}
