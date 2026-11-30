package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY lastOpenedAt DESC")
    fun observeAllByRecent(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents ORDER BY name COLLATE NOCASE ASC")
    fun observeAllByName(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents ORDER BY addedAt DESC")
    fun observeAllByAdded(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observeById(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getById(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents")
    suspend fun getAll(): List<DocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(doc: DocumentEntity): Long

    @Update
    suspend fun update(doc: DocumentEntity)

    @Query("UPDATE documents SET name = :newName WHERE id = :id")
    suspend fun rename(id: Long, newName: String)

    @Query("UPDATE documents SET lastPage = :page, lastSentenceIndex = :sentenceIndex, lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun updateProgress(id: Long, page: Int, sentenceIndex: Int, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun touchLastOpened(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET processedPages = :processedPages, totalSentences = :totalSentences, isPrepared = :isPrepared, isScanned = :isScanned, detectedLanguageTag = :languageTag WHERE id = :id")
    suspend fun updatePreparationState(
        id: Long,
        processedPages: Int,
        totalSentences: Int,
        isPrepared: Boolean,
        isScanned: Boolean,
        languageTag: String?
    )

    @Query("UPDATE documents SET skipHeadersFooters = :headers, skipPageNumbers = :pageNums, skipFootnotes = :footnotes, skipTables = :tables, readWebLinksInFull = :links, sayPictureNotice = :pictures WHERE id = :id")
    suspend fun updateSkipChoices(
        id: Long,
        headers: Boolean,
        pageNums: Boolean,
        footnotes: Boolean,
        tables: Boolean,
        links: Boolean,
        pictures: Boolean
    )

    @Query("UPDATE documents SET customSkipPatternsJson = :patternsJson WHERE id = :id")
    suspend fun updateCustomSkipPatterns(id: Long, patternsJson: String)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM documents")
    suspend fun deleteAll()
}

@Dao
interface SentenceDao {
    @Query("SELECT * FROM sentences WHERE documentId = :documentId ORDER BY orderIndex ASC")
    fun observeForDocument(documentId: Long): Flow<List<SentenceEntity>>

    @Query("SELECT * FROM sentences WHERE documentId = :documentId ORDER BY orderIndex ASC")
    suspend fun getForDocument(documentId: Long): List<SentenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sentences: List<SentenceEntity>)

    @Query("DELETE FROM sentences WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: Long)

    @Query("UPDATE sentences SET isUserSkipped = 1 WHERE documentId = :documentId AND normalizedPattern = :pattern")
    suspend fun markPatternSkipped(documentId: Long, pattern: String)

    @Query("UPDATE sentences SET isUserSkipped = 0 WHERE documentId = :documentId")
    suspend fun resetUserSkips(documentId: Long)

    @Query("SELECT COUNT(*) FROM sentences WHERE documentId = :documentId AND isUserSkipped = 1")
    fun observeUserSkippedCount(documentId: Long): Flow<Int>
}

@Dao
interface HeadingDao {
    @Query("SELECT * FROM headings WHERE documentId = :documentId ORDER BY sentenceIndex ASC")
    fun observeForDocument(documentId: Long): Flow<List<HeadingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(headings: List<HeadingEntity>)

    @Query("DELETE FROM headings WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId ORDER BY sentenceIndex ASC")
    fun observeForDocument(documentId: Long): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bookmarks SET documentName = :newName WHERE documentId = :documentId")
    suspend fun updateDocumentName(documentId: Long, newName: String)
}
