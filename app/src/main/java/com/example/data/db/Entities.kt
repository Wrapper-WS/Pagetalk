package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.SkipChoices

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val storedFilePath: String,
    val thumbnailPath: String? = null,
    val fileSizeBytes: Long = 0L,
    val pageCount: Int = 0,
    val lastPage: Int = 0,
    val lastSentenceIndex: Int = 0,
    val totalSentences: Int = 0,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val addedAt: Long = System.currentTimeMillis(),
    val isPrepared: Boolean = false,
    val isScanned: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val processedPages: Int = 0,
    val skipHeadersFooters: Boolean = true,
    val skipPageNumbers: Boolean = true,
    val skipFootnotes: Boolean = true,
    val skipTables: Boolean = true,
    val readWebLinksInFull: Boolean = false,
    val sayPictureNotice: Boolean = false,
    val customSkipPatternsJson: String = "[]",
    val detectedLanguageTag: String? = null
) {
    fun toSkipChoices(): SkipChoices = SkipChoices(
        skipHeadersFooters = skipHeadersFooters,
        skipPageNumbers = skipPageNumbers,
        skipFootnotes = skipFootnotes,
        skipTables = skipTables,
        readWebLinksInFull = readWebLinksInFull,
        sayPictureNotice = sayPictureNotice
    )

    val progressFraction: Float
        get() = when {
            totalSentences > 1 -> (lastSentenceIndex.toFloat() / (totalSentences - 1).toFloat()).coerceIn(0f, 1f)
            pageCount > 1 -> (lastPage.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

@Entity(
    tableName = "sentences",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId"), Index("documentId", "orderIndex")]
)
data class SentenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val orderIndex: Int,
    val paragraphIndex: Int,
    val pageNumber: Int,
    val text: String,
    val spokenTextFullLinks: String,
    val normalizedPattern: String,
    val isHeading: Boolean = false,
    val isListItem: Boolean = false,
    val isFootnote: Boolean = false,
    val isTablePlaceholder: Boolean = false,
    val isTableRow: Boolean = false,
    val isPicturePlaceholder: Boolean = false,
    val isHeaderFooter: Boolean = false,
    val isPageNumber: Boolean = false,
    val isUserSkipped: Boolean = false,
    val boundsJson: String = "[]"
)

@Entity(
    tableName = "headings",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId")]
)
data class HeadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val title: String,
    val pageNumber: Int,
    val sentenceIndex: Int,
    val level: Int = 1
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId")]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val documentName: String,
    val pageNumber: Int,
    val sentenceIndex: Int,
    val sentencePreview: String,
    val createdAt: Long = System.currentTimeMillis()
)
