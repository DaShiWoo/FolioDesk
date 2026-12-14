package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface FolioDao {
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeAllDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: String): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: DocumentEntity)

    @Query("UPDATE documents SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE documents SET updatedAt = :updatedAt, sizeBytes = :sizeBytes, snippet = :snippet, detectedCodeLanguage = :codeLang WHERE id = :id")
    suspend fun updateDocumentMeta(
        id: String,
        updatedAt: Long,
        sizeBytes: Long,
        snippet: String,
        codeLang: String
    )

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    // Reading Progress
    @Query("SELECT * FROM reading_progress")
    fun observeAllReadingProgress(): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress WHERE documentId = :docId LIMIT 1")
    suspend fun getReadingProgress(docId: String): ReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingProgress(progress: ReadingProgressEntity)

    // Bookmarks
    @Query("SELECT * FROM bookmarks WHERE documentId = :docId ORDER BY paragraphIndex ASC, createdAt DESC")
    fun observeBookmarks(docId: String): Flow<List<BookmarkNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkNoteEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    // AI Cache
    @Query("SELECT * FROM ai_analysis_cache WHERE documentId = :docId LIMIT 1")
    fun observeAiCache(docId: String): Flow<AiAnalysisCacheEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAiCache(cache: AiAnalysisCacheEntity)

    // Junk Scan Reports
    @Query("SELECT * FROM junk_scan_reports ORDER BY scannedAt DESC LIMIT 10")
    fun observeScanReports(): Flow<List<JunkScanReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScanReport(report: JunkScanReportEntity): Long

    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    suspend fun getAllDocumentsOnce(): List<DocumentEntity>

    @Query("SELECT * FROM reading_progress")
    suspend fun getAllReadingProgressOnce(): List<ReadingProgressEntity>

    @Query("SELECT * FROM bookmarks")
    suspend fun getAllBookmarksOnce(): List<BookmarkNoteEntity>

    @Query("UPDATE junk_scan_reports SET aiAdvice = :advice WHERE id = :id")
    suspend fun updateScanReportAdvice(id: Long, advice: String)
}

@Database(
    entities = [
        DocumentEntity::class,
        ReadingProgressEntity::class,
        BookmarkNoteEntity::class,
        AiAnalysisCacheEntity::class,
        JunkScanReportEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folioDao(): FolioDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "foliodesk_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
