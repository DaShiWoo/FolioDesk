package com.example.data

import android.content.Context
import android.net.Uri
import com.example.data.local.BookmarkNoteEntity
import com.example.data.local.DocumentEntity
import com.example.data.local.FolioDao
import com.example.data.local.ReadingProgressEntity
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.AppFontChoice
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupSummary(
    val documentsCount: Int,
    val bookmarksCount: Int,
    val fontsCount: Int,
    val mediaFilesCount: Int
)

/**
 * 100% Offline Local Backup Export & Restore Engine (No Cloud).
 * Packages all workspace documents, embedded Office media, custom .ttf/.otf fonts,
 * Room metadata (documents, reading progress, bookmarks/highlights), and user preferences
 * into a single portable .zip file via Android Storage Access Framework (SAF).
 */
object LocalBackupManager {

    private const val MANIFEST_ENTRY = "foliodesk_backup_manifest.json"

    suspend fun exportOfflineBackup(
        context: Context,
        dao: FolioDao,
        prefs: UserPreferences,
        targetUri: Uri
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val docs = dao.getAllDocumentsOnce()
            val progressList = dao.getAllReadingProgressOnce()
            val bookmarks = dao.getAllBookmarksOnce()

            val manifest = JSONObject().apply {
                put("schemaVersion", 1)
                put("exportedAt", System.currentTimeMillis())
                put("preferences", JSONObject().apply {
                    put("themeMode", prefs.themeMode.id)
                    put("language", prefs.language.code)
                    put("readerFont", prefs.readerFont.id)
                    put("codeFont", prefs.codeFont.id)
                    put("fontSizeSp", prefs.fontSizeSp.toDouble())
                    put("lineHeightMultiplier", prefs.lineHeightMultiplier.toDouble())
                    put("horizontalPaddingDp", prefs.horizontalPaddingDp)
                    put("textAlignJustify", prefs.textAlignJustify)
                    put("officeProMode", prefs.officeProMode)
                    put("useDocumentEmbeddedFont", prefs.useDocumentEmbeddedFont)
                    put("pdfAutoCropMargins", prefs.pdfAutoCropMargins)
                    put("pdfDefaultLayoutMode", prefs.pdfDefaultLayoutMode)
                })
                put("documents", JSONArray().apply {
                    docs.forEach { d ->
                        put(JSONObject().apply {
                            put("id", d.id)
                            put("title", d.title)
                            put("formatName", d.formatName)
                            put("fileName", File(d.localPath).name)
                            put("sizeBytes", d.sizeBytes)
                            put("updatedAt", d.updatedAt)
                            put("isFavorite", d.isFavorite)
                            put("snippet", d.snippet)
                            put("detectedCodeLanguage", d.detectedCodeLanguage)
                        })
                    }
                })
                put("readingProgress", JSONArray().apply {
                    progressList.forEach { p ->
                        put(JSONObject().apply {
                            put("documentId", p.documentId)
                            put("chapterIndex", p.chapterIndex)
                            put("paragraphIndex", p.paragraphIndex)
                            put("scrollOffsetPx", p.scrollOffsetPx)
                            put("progressPercent", p.progressPercent.toDouble())
                            put("lastReadAt", p.lastReadAt)
                        })
                    }
                })
                put("bookmarks", JSONArray().apply {
                    bookmarks.forEach { b ->
                        put(JSONObject().apply {
                            put("documentId", b.documentId)
                            put("chapterTitle", b.chapterTitle)
                            put("paragraphIndex", b.paragraphIndex)
                            put("quoteSnippet", b.quoteSnippet)
                            put("noteText", b.noteText)
                            put("highlightTag", b.highlightTag)
                            put("createdAt", b.createdAt)
                        })
                    }
                })
            }

            var docsWritten = 0
            var fontsWritten = 0
            var mediaWritten = 0

            val outStream = context.contentResolver.openOutputStream(targetUri)
                ?: error("Cannot open destination backup file")

            ZipOutputStream(outStream).use { zos ->
                // 1. Write manifest JSON
                zos.putNextEntry(ZipEntry(MANIFEST_ENTRY))
                zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                // 2. Write workspace files
                docs.forEach { doc ->
                    val f = File(doc.localPath)
                    if (f.exists() && f.isFile) {
                        zos.putNextEntry(ZipEntry("workspace/${f.name}"))
                        f.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                        docsWritten++
                    }
                }

                // 3. Write embedded Office media images
                val mediaDir = File(context.filesDir, "office_media")
                if (mediaDir.exists()) {
                    mediaDir.walkTopDown().filter { it.isFile }.forEach { mf ->
                        val rel = mf.relativeTo(mediaDir).path.replace('\\', '/')
                        zos.putNextEntry(ZipEntry("office_media/$rel"))
                        mf.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                        mediaWritten++
                    }
                }

                // 4. Write custom user-imported fonts
                val customFontsDir = File(context.filesDir, "custom_fonts")
                if (customFontsDir.exists()) {
                    customFontsDir.listFiles()?.filter { it.isFile }?.forEach { ff ->
                        zos.putNextEntry(ZipEntry("custom_fonts/${ff.name}"))
                        ff.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                        fontsWritten++
                    }
                }
            }

            BackupSummary(
                documentsCount = docsWritten,
                bookmarksCount = bookmarks.size,
                fontsCount = fontsWritten,
                mediaFilesCount = mediaWritten
            )
        }
    }

    suspend fun restoreOfflineBackup(
        context: Context,
        dao: FolioDao,
        prefsRepo: UserPreferencesRepository,
        sourceUri: Uri
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val workspaceDir = File(context.filesDir, "workspace").apply { mkdirs() }
            val mediaDir = File(context.filesDir, "office_media").apply { mkdirs() }
            val customFontsDir = File(context.filesDir, "custom_fonts").apply { mkdirs() }

            var manifestJson: String? = null
            var fontsRestored = 0
            var mediaRestored = 0

            val inStream = context.contentResolver.openInputStream(sourceUri)
                ?: error("Cannot open selected backup archive")

            ZipInputStream(inStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && !name.contains("..")) {
                        when {
                            name == MANIFEST_ENTRY -> {
                                val baos = ByteArrayOutputStream()
                                zis.copyTo(baos)
                                manifestJson = baos.toString("UTF-8")
                            }
                            name.startsWith("workspace/") -> {
                                val fileName = name.removePrefix("workspace/").substringAfterLast('/')
                                if (fileName.isNotBlank()) {
                                    File(workspaceDir, fileName).outputStream().use { zis.copyTo(it) }
                                }
                            }
                            name.startsWith("office_media/") -> {
                                val rel = name.removePrefix("office_media/")
                                val target = File(mediaDir, rel)
                                target.parentFile?.mkdirs()
                                target.outputStream().use { zis.copyTo(it) }
                                mediaRestored++
                            }
                            name.startsWith("custom_fonts/") -> {
                                val fontName = name.removePrefix("custom_fonts/").substringAfterLast('/')
                                if (fontName.isNotBlank()) {
                                    File(customFontsDir, fontName).outputStream().use { zis.copyTo(it) }
                                    fontsRestored++
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val root = JSONObject(manifestJson ?: error("Backup manifest missing in ZIP"))

            // Restore Preferences
            root.optJSONObject("preferences")?.let { p ->
                p.optString("themeMode").takeIf { it.isNotBlank() }?.let { prefsRepo.setThemeMode(AppThemeMode.fromId(it)) }
                p.optString("language").takeIf { it.isNotBlank() }?.let { prefsRepo.setLanguage(AppLanguage.fromCode(it)) }
                p.optString("readerFont").takeIf { it.isNotBlank() }?.let { prefsRepo.setReaderFont(AppFontChoice.fromId(it)) }
                p.optString("codeFont").takeIf { it.isNotBlank() }?.let { prefsRepo.setCodeFont(AppFontChoice.fromId(it)) }
                if (p.has("fontSizeSp")) prefsRepo.setFontSize(p.optDouble("fontSizeSp", 17.0).toFloat())
                if (p.has("lineHeightMultiplier")) prefsRepo.setLineHeight(p.optDouble("lineHeightMultiplier", 1.55).toFloat())
                if (p.has("horizontalPaddingDp")) prefsRepo.setHorizontalPadding(p.optInt("horizontalPaddingDp", 20))
                if (p.has("textAlignJustify")) prefsRepo.setJustify(p.optBoolean("textAlignJustify", false))
                if (p.has("officeProMode")) prefsRepo.setOfficeProMode(p.optBoolean("officeProMode", true))
                if (p.has("useDocumentEmbeddedFont")) prefsRepo.setUseDocumentEmbeddedFont(p.optBoolean("useDocumentEmbeddedFont", true))
                if (p.has("pdfAutoCropMargins")) prefsRepo.setPdfAutoCropMargins(p.optBoolean("pdfAutoCropMargins", true))
                p.optString("pdfDefaultLayoutMode").takeIf { it.isNotBlank() }?.let { prefsRepo.setPdfDefaultLayoutMode(it) }
            }

            // Restore Documents
            var docsRestored = 0
            val docsArr = root.optJSONArray("documents") ?: JSONArray()
            for (i in 0 until docsArr.length()) {
                val obj = docsArr.getJSONObject(i)
                val fileName = obj.optString("fileName")
                val localFile = File(workspaceDir, fileName)
                if (localFile.exists()) {
                    dao.upsertDocument(
                        DocumentEntity(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            formatName = obj.getString("formatName"),
                            localPath = localFile.absolutePath,
                            sourceUri = null,
                            sizeBytes = localFile.length(),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                            isFavorite = obj.optBoolean("isFavorite", false),
                            snippet = obj.optString("snippet", ""),
                            detectedCodeLanguage = obj.optString("detectedCodeLanguage", "PLAIN")
                        )
                    )
                    docsRestored++
                }
            }

            // Restore Reading Progress
            val progArr = root.optJSONArray("readingProgress") ?: JSONArray()
            for (i in 0 until progArr.length()) {
                val obj = progArr.getJSONObject(i)
                dao.upsertReadingProgress(
                    ReadingProgressEntity(
                        documentId = obj.getString("documentId"),
                        chapterIndex = obj.optInt("chapterIndex", 0),
                        paragraphIndex = obj.optInt("paragraphIndex", 0),
                        scrollOffsetPx = obj.optInt("scrollOffsetPx", 0),
                        progressPercent = obj.optDouble("progressPercent", 0.0).toFloat(),
                        lastReadAt = obj.optLong("lastReadAt", System.currentTimeMillis())
                    )
                )
            }

            // Restore Bookmarks (deduplicated by documentId + paragraphIndex + quoteSnippet)
            val existingBookmarks = dao.getAllBookmarksOnce()
                .map { Triple(it.documentId, it.paragraphIndex, it.quoteSnippet) }
                .toHashSet()
            var bookmarksRestored = 0
            val bmArr = root.optJSONArray("bookmarks") ?: JSONArray()
            for (i in 0 until bmArr.length()) {
                val obj = bmArr.getJSONObject(i)
                val docId = obj.getString("documentId")
                val pIdx = obj.optInt("paragraphIndex", 0)
                val quote = obj.optString("quoteSnippet", "")
                if (Triple(docId, pIdx, quote) !in existingBookmarks) {
                    dao.insertBookmark(
                        BookmarkNoteEntity(
                            documentId = docId,
                            chapterTitle = obj.optString("chapterTitle", ""),
                            paragraphIndex = pIdx,
                            quoteSnippet = quote,
                            noteText = obj.optString("noteText", ""),
                            highlightTag = obj.optString("highlightTag", "yellow"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    bookmarksRestored++
                }
            }

            BackupSummary(
                documentsCount = docsRestored,
                bookmarksCount = bookmarksRestored,
                fontsCount = fontsRestored,
                mediaFilesCount = mediaRestored
            )
        }
    }
}
