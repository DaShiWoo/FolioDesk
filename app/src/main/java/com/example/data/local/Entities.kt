package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val formatName: String,
    val localPath: String,
    val sourceUri: String? = null,
    val sizeBytes: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val snippet: String = "",
    val detectedCodeLanguage: String = "PLAIN"
)

@Entity(tableName = "reading_progress")
data class ReadingProgressEntity(
    @PrimaryKey val documentId: String,
    val chapterIndex: Int = 0,
    val paragraphIndex: Int = 0,
    val scrollOffsetPx: Int = 0,
    val progressPercent: Float = 0f,
    val lastReadAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "bookmarks")
data class BookmarkNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: String,
    val chapterTitle: String,
    val paragraphIndex: Int,
    val quoteSnippet: String,
    val noteText: String = "",
    val highlightTag: String = "yellow",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ai_analysis_cache")
data class AiAnalysisCacheEntity(
    @PrimaryKey val documentId: String,
    val engineMode: String,
    val summaryText: String,
    val keyFactsText: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "junk_scan_reports")
data class JunkScanReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val folderName: String,
    val folderUri: String,
    val scannedAt: Long = System.currentTimeMillis(),
    val totalFiles: Int,
    val reclaimableBytes: Long,
    val duplicatesCount: Int,
    val aiAdvice: String = ""
)
