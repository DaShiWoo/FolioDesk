package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.CloudJunkAdvice
import com.example.ai.GeminiAiService
import com.example.ai.KeyInfoReport
import com.example.ai.LocalDocumentAiEngine
import com.example.ai.OfflineQaAnswer
import com.example.ai.SummaryLength
import com.example.ai.TextCleanResult
import com.example.data.WorkspaceRepository
import com.example.data.local.AiAnalysisCacheEntity
import com.example.data.local.AppDatabase
import com.example.data.local.BookmarkNoteEntity
import com.example.data.local.DocumentEntity
import com.example.data.local.JunkScanReportEntity
import com.example.data.local.ReadingProgressEntity
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.domain.CodeLanguage
import com.example.domain.DocumentFormat
import com.example.domain.WorkspaceFilter
import com.example.engine.FolderAuditResult
import com.example.engine.FolderJunkScanner
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.AppFontChoice
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "FolioViewModel"

data class DocAiUiState(
    val documentId: String = "",
    val documentTitle: String = "",
    val isLoading: Boolean = false,
    val isStreaming: Boolean = false,
    val summaryText: String = "",
    val summaryEngineLabel: String = "",
    val keyInfo: KeyInfoReport? = null,
    val qaHistory: List<OfflineQaAnswer> = emptyList(),
    val cleanPreview: TextCleanResult? = null,
    val errorMessage: String? = null
)

data class JunkAuditUiState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val auditResult: FolderAuditResult? = null,
    val selectedUris: Set<Uri> = emptySet(),
    val isDeleting: Boolean = false,
    val isGeneratingAdvice: Boolean = false,
    val aiAdvice: CloudJunkAdvice? = null,
    val lastReportId: Long? = null,
    val errorMessage: String? = null
)

class FolioViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    val repository = WorkspaceRepository(application, database.folioDao())
    private val prefsRepo = UserPreferencesRepository(application)
    private val geminiService = GeminiAiService()

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(WorkspaceFilter.ALL)
    val selectedFilter: StateFlow<WorkspaceFilter> = _selectedFilter.asStateFlow()

    val allDocuments: StateFlow<List<DocumentEntity>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredDocuments: StateFlow<List<DocumentEntity>> = combine(
        repository.allDocuments,
        _searchQuery,
        _selectedFilter
    ) { docs, query, filter ->
        val q = query.trim().lowercase()
        docs.filter { doc ->
            val format = DocumentFormat.fromId(doc.formatName)
            val matchesFilter = format.matchesFilter(filter, doc.isFavorite)
            val matchesQuery = q.isEmpty() ||
                doc.title.lowercase().contains(q) ||
                doc.snippet.lowercase().contains(q) ||
                doc.formatName.lowercase().contains(q) ||
                doc.detectedCodeLanguage.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val readingProgressMap: StateFlow<Map<String, ReadingProgressEntity>> = repository.allReadingProgress
        .combine(MutableStateFlow(Unit)) { list, _ -> list.associateBy { it.documentId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val scanReports: StateFlow<List<JunkScanReportEntity>> = repository.scanReports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _docAiState = MutableStateFlow(DocAiUiState())
    val docAiState: StateFlow<DocAiUiState> = _docAiState.asStateFlow()

    private val _junkState = MutableStateFlow(JunkAuditUiState())
    val junkState: StateFlow<JunkAuditUiState> = _junkState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun postMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setFilter(filter: WorkspaceFilter) {
        _selectedFilter.value = filter
    }

    private val _customImportedFonts = MutableStateFlow(
        com.example.engine.DocumentFontManager.loadCustomImportedFonts(application)
    )
    val customImportedFonts: StateFlow<List<com.example.engine.LoadedFontInfo>> = _customImportedFonts.asStateFlow()

    // Preferences updates
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setLanguage(lang: AppLanguage) = viewModelScope.launch { prefsRepo.setLanguage(lang) }
    fun setReaderFont(font: AppFontChoice) = viewModelScope.launch { prefsRepo.setReaderFont(font) }
    fun setCodeFont(font: AppFontChoice) = viewModelScope.launch { prefsRepo.setCodeFont(font) }
    fun setFontSize(sizeSp: Float) = viewModelScope.launch { prefsRepo.setFontSize(sizeSp) }
    fun setLineHeight(mult: Float) = viewModelScope.launch { prefsRepo.setLineHeight(mult) }
    fun setHorizontalPadding(dp: Int) = viewModelScope.launch { prefsRepo.setHorizontalPadding(dp) }
    fun setJustify(justify: Boolean) = viewModelScope.launch { prefsRepo.setJustify(justify) }
    fun setDimAlpha(alpha: Float) = viewModelScope.launch { prefsRepo.setDimAlpha(alpha) }
    fun setTtsSpeed(speed: Float) = viewModelScope.launch { prefsRepo.setTtsSpeed(speed) }
    fun setPreferCloudGemini(cloud: Boolean) = viewModelScope.launch { prefsRepo.setPreferCloudGemini(cloud) }

    fun setUseDocumentEmbeddedFont(enabled: Boolean) = viewModelScope.launch { prefsRepo.setUseDocumentEmbeddedFont(enabled) }
    fun setCustomImportedFontPath(path: String?) = viewModelScope.launch {
        prefsRepo.setCustomImportedFontPath(path)
        if (!path.isNullOrBlank()) prefsRepo.setUseDocumentEmbeddedFont(false)
    }
    fun setReaderPagedMode(paged: Boolean) = viewModelScope.launch { prefsRepo.setReaderPagedMode(paged) }
    fun setReaderParagraphIndent(indent: Boolean) = viewModelScope.launch { prefsRepo.setReaderParagraphIndent(indent) }
    fun setReaderParagraphSpacing(dp: Int) = viewModelScope.launch { prefsRepo.setReaderParagraphSpacing(dp) }
    fun setReaderBoldText(bold: Boolean) = viewModelScope.launch { prefsRepo.setReaderBoldText(bold) }
    fun setReaderTwoColumnLandscape(enabled: Boolean) = viewModelScope.launch { prefsRepo.setReaderTwoColumnLandscape(enabled) }
    fun setReaderKeepScreenOn(enabled: Boolean) = viewModelScope.launch { prefsRepo.setReaderKeepScreenOn(enabled) }
    fun setReaderVolumeKeyNav(enabled: Boolean) = viewModelScope.launch { prefsRepo.setReaderVolumeKeyNav(enabled) }
    fun setReaderShowMiniStatusBar(enabled: Boolean) = viewModelScope.launch { prefsRepo.setReaderShowMiniStatusBar(enabled) }
    fun setReaderAutoScrollSpeed(speed: Float) = viewModelScope.launch { prefsRepo.setReaderAutoScrollSpeed(speed) }
    fun setPdfAutoCropMargins(enabled: Boolean) = viewModelScope.launch { prefsRepo.setPdfAutoCropMargins(enabled) }
    fun setPdfDefaultLayoutMode(modeId: String) = viewModelScope.launch { prefsRepo.setPdfDefaultLayoutMode(modeId) }
    fun setPdfScrollMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.setPdfScrollMode(enabled) }
    fun setOfficeProMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.setOfficeProMode(enabled) }

    fun importCustomFont(uri: Uri) {
        val app = getApplication<Application>()
        val isUk = preferences.value.language == AppLanguage.UK
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                com.example.engine.DocumentFontManager.importCustomFontFromUri(app, uri)
            }
            res.onSuccess { loaded ->
                _customImportedFonts.value = com.example.engine.DocumentFontManager.loadCustomImportedFonts(app)
                prefsRepo.setCustomImportedFontPath(loaded.sourceFilePath)
                prefsRepo.setUseDocumentEmbeddedFont(false)
                _snackbarMessage.value = if (isUk) "Шрифт додано: ${loaded.displayName}" else "Font imported: ${loaded.displayName}"
            }.onFailure { err ->
                Log.e(TAG, "Custom font import failed", err)
                _snackbarMessage.value = if (isUk) "Не вдалося завантажити .ttf/.otf шрифт" else "Failed to import .ttf/.otf font"
            }
        }
    }

    fun exportHighlightsToMarkdown(bookTitle: String, bookmarks: List<BookmarkNoteEntity>) {
        if (bookmarks.isEmpty()) return
        val isUk = preferences.value.language == AppLanguage.UK
        viewModelScope.launch {
            val created = repository.exportHighlightsToMarkdownDoc(bookTitle, bookmarks, isUk)
            _snackbarMessage.value = if (isUk) "Експортовано у ${created.title}" else "Exported to ${created.title}"
        }
    }

    fun exportOfflineBackup(targetUri: Uri) {
        val app = getApplication<Application>()
        val isUk = preferences.value.language == AppLanguage.UK
        viewModelScope.launch {
            val res = com.example.data.LocalBackupManager.exportOfflineBackup(
                context = app,
                dao = database.folioDao(),
                prefs = preferences.value,
                targetUri = targetUri
            )
            res.onSuccess { s ->
                _snackbarMessage.value = if (isUk) {
                    "Бекап збережено: ${s.documentsCount} док., ${s.bookmarksCount} закл., ${s.fontsCount} шрифтів"
                } else {
                    "Backup saved: ${s.documentsCount} docs, ${s.bookmarksCount} bookmarks, ${s.fontsCount} fonts"
                }
            }.onFailure { err ->
                Log.e(TAG, "Backup export failed", err)
                _snackbarMessage.value = err.localizedMessage ?: "Backup export failed"
            }
        }
    }

    fun restoreOfflineBackup(sourceUri: Uri) {
        val app = getApplication<Application>()
        val isUk = preferences.value.language == AppLanguage.UK
        viewModelScope.launch {
            val res = com.example.data.LocalBackupManager.restoreOfflineBackup(
                context = app,
                dao = database.folioDao(),
                prefsRepo = prefsRepo,
                sourceUri = sourceUri
            )
            res.onSuccess { s ->
                _customImportedFonts.value = com.example.engine.DocumentFontManager.loadCustomImportedFonts(app)
                _snackbarMessage.value = if (isUk) {
                    "Відновлено: ${s.documentsCount} док., ${s.bookmarksCount} закл., ${s.fontsCount} шрифтів"
                } else {
                    "Restored: ${s.documentsCount} docs, ${s.bookmarksCount} bookmarks, ${s.fontsCount} fonts"
                }
            }.onFailure { err ->
                Log.e(TAG, "Backup restore failed", err)
                _snackbarMessage.value = err.localizedMessage ?: "Backup restore failed"
            }
        }
    }

    suspend fun extractPdfPageReflowWithGemini(pageBitmap: Bitmap, isUk: Boolean): Result<String> {
        val prompt = if (isUk) {
            "Витягни та акуратно відформатуй увесь читабельний текст із цієї сторінки PDF у чисті абзаци для зручного читання на телефоні. Без зайвих коментарів, лише текст сторінки."
        } else {
            "Extract and cleanly reflow all readable text from this PDF page into crisp paragraphs for mobile reading. Output only the page text with no commentary."
        }
        return runCatching {
            var collected = ""
            geminiService.streamMultimodalPdfAnalysis(pageBitmap, prompt, isUk) { partial ->
                collected = partial
            }
            collected.trim()
        }
    }

    // Document CRUD
    fun createDocument(
        name: String,
        format: DocumentFormat,
        onCreated: (DocumentEntity) -> Unit
    ) {
        viewModelScope.launch {
            val isUk = preferences.value.language == AppLanguage.UK
            val entity = repository.createNewDocument(name, format, isUk)
            onCreated(entity)
        }
    }

    fun importDocument(uri: Uri, onImported: (DocumentEntity) -> Unit) {
        viewModelScope.launch {
            val result = repository.importDocumentFromUri(uri)
            result.onSuccess { entity ->
                val isUk = preferences.value.language == AppLanguage.UK
                _snackbarMessage.value = if (isUk) "Імпортовано: ${entity.title}" else "Imported: ${entity.title}"
                onImported(entity)
            }.onFailure { err ->
                Log.e(TAG, "Import failed", err)
                _snackbarMessage.value = err.localizedMessage ?: "Import failed"
            }
        }
    }

    fun toggleFavorite(doc: DocumentEntity) = viewModelScope.launch {
        repository.toggleFavorite(doc)
    }

    fun deleteDocument(doc: DocumentEntity) = viewModelScope.launch {
        repository.deleteDocument(doc)
        val isUk = preferences.value.language == AppLanguage.UK
        _snackbarMessage.value = if (isUk) "Видалено: ${doc.title}" else "Deleted: ${doc.title}"
    }

    fun exportDocument(doc: DocumentEntity, targetUri: Uri, targetExt: String) = viewModelScope.launch {
        val isUk = preferences.value.language == AppLanguage.UK
        repository.exportToUri(doc, targetUri, targetExt)
            .onSuccess {
                _snackbarMessage.value = if (isUk) "Експортовано (.${targetExt})" else "Exported (.${targetExt})"
            }
            .onFailure { err ->
                Log.e(TAG, "Export failed", err)
                _snackbarMessage.value = err.localizedMessage ?: "Export failed"
            }
    }

    fun observeBookmarks(docId: String): Flow<List<BookmarkNoteEntity>> = repository.observeBookmarks(docId)

    fun addBookmark(
        docId: String,
        chapterTitle: String,
        paragraphIndex: Int,
        quoteSnippet: String,
        noteText: String,
        highlightTag: String = "yellow"
    ) = viewModelScope.launch {
        repository.addBookmark(
            BookmarkNoteEntity(
                documentId = docId,
                chapterTitle = chapterTitle,
                paragraphIndex = paragraphIndex,
                quoteSnippet = quoteSnippet.take(180),
                noteText = noteText.trim(),
                highlightTag = highlightTag
            )
        )
    }

    fun deleteBookmark(id: Long) = viewModelScope.launch { repository.deleteBookmark(id) }

    fun saveReadingProgress(
        docId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        scrollOffsetPx: Int,
        progressPercent: Float
    ) = viewModelScope.launch {
        repository.saveReadingProgress(
            ReadingProgressEntity(
                documentId = docId,
                chapterIndex = chapterIndex,
                paragraphIndex = paragraphIndex,
                scrollOffsetPx = scrollOffsetPx,
                progressPercent = progressPercent.coerceIn(0f, 1f),
                lastReadAt = System.currentTimeMillis()
            )
        )
    }

    // ===================== HYBRID OFFLINE + CLOUD AI =====================

    fun prepareDocAi(docId: String, title: String, plainText: String) {
        val isUk = preferences.value.language == AppLanguage.UK
        viewModelScope.launch {
            val keyInfo = withContext(Dispatchers.Default) {
                LocalDocumentAiEngine.extractKeyInfo(plainText, title, isUk)
            }
            val cleanPrev = withContext(Dispatchers.Default) {
                LocalDocumentAiEngine.cleanMessyText(plainText)
            }
            _docAiState.update { current ->
                if (current.documentId == docId) {
                    current.copy(documentTitle = title, keyInfo = keyInfo, cleanPreview = cleanPrev)
                } else {
                    DocAiUiState(
                        documentId = docId,
                        documentTitle = title,
                        keyInfo = keyInfo,
                        cleanPreview = cleanPrev
                    )
                }
            }
        }
    }

    fun runDocumentSummary(
        docId: String,
        title: String,
        plainText: String,
        length: SummaryLength,
        useCloudGemini: Boolean
    ) {
        val isUk = preferences.value.language == AppLanguage.UK
        viewModelScope.launch {
            _docAiState.update { it.copy(documentId = docId, documentTitle = title, isLoading = true, errorMessage = null) }
            try {
                if (!useCloudGemini) {
                    val summary = withContext(Dispatchers.Default) {
                        LocalDocumentAiEngine.summarize(plainText, title, length, isUk)
                    }
                    val engineLabel = if (isUk) "Офлайн AI (TextRank + TF-IDF)" else "Offline AI (TextRank + TF-IDF)"
                    _docAiState.update {
                        it.copy(isLoading = false, summaryText = summary, summaryEngineLabel = engineLabel)
                    }
                    repository.saveAiCache(
                        AiAnalysisCacheEntity(docId, "OFFLINE_LOCAL", summary, "", System.currentTimeMillis())
                    )
                } else {
                    val res = geminiService.generateStructuredDocSummary(title, plainText, isUk)
                    val formatted = buildString {
                        if (res.category.isNotBlank()) appendLine("[${res.category}]\n")
                        appendLine(res.summary)
                        if (res.keyPoints.isNotEmpty()) {
                            appendLine()
                            appendLine(if (isUk) "Ключові тези:" else "Key Takeaways:")
                            res.keyPoints.forEach { appendLine("• $it") }
                        }
                        if (res.actionItems.isNotEmpty()) {
                            appendLine()
                            appendLine(if (isUk) "Задачі та дії:" else "Action Items:")
                            res.actionItems.forEach { appendLine("☐ $it") }
                        }
                    }.trim()
                    _docAiState.update {
                        it.copy(isLoading = false, summaryText = formatted, summaryEngineLabel = "Gemini Cloud")
                    }
                    repository.saveAiCache(
                        AiAnalysisCacheEntity(docId, "CLOUD_GEMINI", formatted, res.keyPoints.joinToString("\n"), System.currentTimeMillis())
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Summary timed out", e)
                _docAiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (isUk) "Час очікування Gemini вичерпано. Спробуйте ще раз або перемкніться на Офлайн AI."
                        else "Gemini request timed out. Retry or switch to Offline AI."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Summary failed", e)
                _docAiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "AI analysis failed."
                    )
                }
            }
        }
    }

    fun askDocumentQuestion(
        docId: String,
        title: String,
        plainText: String,
        question: String,
        useCloudGemini: Boolean,
        pdfPageBitmap: Bitmap? = null
    ) {
        val q = question.trim()
        if (q.isEmpty()) return
        val isUk = preferences.value.language == AppLanguage.UK

        viewModelScope.launch {
            _docAiState.update { it.copy(documentId = docId, documentTitle = title, isLoading = true, errorMessage = null) }
            try {
                if (!useCloudGemini) {
                    val offlineAns = withContext(Dispatchers.Default) {
                        LocalDocumentAiEngine.answerQuestion(plainText, q, isUk)
                    }
                    _docAiState.update {
                        it.copy(isLoading = false, qaHistory = listOf(offlineAns) + it.qaHistory)
                    }
                } else {
                    // Add placeholder streaming item at top
                    val placeholder = OfflineQaAnswer(q, "", emptyList(), fromCloud = true)
                    _docAiState.update {
                        it.copy(isLoading = false, isStreaming = true, qaHistory = listOf(placeholder) + it.qaHistory)
                    }
                    val fullAnswer = if (pdfPageBitmap != null) {
                        geminiService.streamMultimodalPdfAnalysis(pdfPageBitmap, q, isUk) { partial ->
                            updateLatestQaAnswer(partial)
                        }
                    } else {
                        val langInstr = if (isUk) "Відповідай українською мовою чітко й по суті." else "Answer clearly and concisely in English."
                        val prompt = """
                            $langInstr
                            Document title: "$title"
                            User request: $q
                            
                            Document content:
                            ${plainText.take(18_000)}
                        """.trimIndent()
                        geminiService.streamAnswer(prompt) { partial ->
                            updateLatestQaAnswer(partial)
                        }
                    }
                    updateLatestQaAnswer(fullAnswer.ifBlank { if (isUk) "Модель повернула порожню відповідь." else "Empty response from model." })
                    _docAiState.update { it.copy(isStreaming = false) }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Q&A timed out", e)
                _docAiState.update {
                    it.copy(
                        isLoading = false,
                        isStreaming = false,
                        errorMessage = if (isUk) "Таймаут відповіді Gemini. Спробуйте ще раз або використайте Офлайн AI."
                        else "Gemini timed out. Please retry or use Offline AI."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Q&A failed", e)
                _docAiState.update {
                    it.copy(
                        isLoading = false,
                        isStreaming = false,
                        errorMessage = e.localizedMessage ?: "AI Q&A failed."
                    )
                }
            }
        }
    }

    private fun updateLatestQaAnswer(newText: String) {
        _docAiState.update { state ->
            val first = state.qaHistory.firstOrNull() ?: return@update state
            state.copy(qaHistory = listOf(first.copy(answerText = newText)) + state.qaHistory.drop(1))
        }
    }

    // ===================== FOLDER JUNK AUDITOR =====================

    fun scanFolderTree(treeUri: Uri) {
        val app = getApplication<Application>()
        val isUk = preferences.value.language == AppLanguage.UK
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            _junkState.value = JunkAuditUiState(isScanning = true)
            try {
                val result = FolderJunkScanner.scanFolderTree(app, treeUri, isUk) { count ->
                    _junkState.update { it.copy(scannedCount = count) }
                }
                val defaultSelected = result.findings
                    .filter { it.category in setOf(com.example.engine.JunkCategory.EXACT_DUPLICATE, com.example.engine.JunkCategory.TEMP_JUNK, com.example.engine.JunkCategory.EMPTY_FILE) }
                    .map { it.uri }
                    .toSet()

                val reportId = repository.saveScanReport(
                    JunkScanReportEntity(
                        folderName = result.folderName,
                        folderUri = treeUri.toString(),
                        totalFiles = result.totalFilesScanned,
                        reclaimableBytes = result.reclaimableBytes,
                        duplicatesCount = result.duplicatesCount
                    )
                )

                _junkState.value = JunkAuditUiState(
                    isScanning = false,
                    scannedCount = result.totalFilesScanned,
                    auditResult = result,
                    selectedUris = defaultSelected,
                    lastReportId = reportId
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Folder scan failed", e)
                _junkState.value = JunkAuditUiState(
                    isScanning = false,
                    errorMessage = e.localizedMessage ?: "Folder scan failed"
                )
            }
        }
    }

    fun toggleJunkSelection(uri: Uri) {
        _junkState.update { state ->
            val next = if (uri in state.selectedUris) state.selectedUris - uri else state.selectedUris + uri
            state.copy(selectedUris = next)
        }
    }

    fun deleteSelectedJunk() {
        val current = _junkState.value
        val toDelete = current.selectedUris
        if (toDelete.isEmpty()) return
        val app = getApplication<Application>()
        val isUk = preferences.value.language == AppLanguage.UK

        viewModelScope.launch {
            _junkState.update { it.copy(isDeleting = true) }
            val deletedCount = FolderJunkScanner.deleteSelectedFiles(app, toDelete)
            val remaining = current.auditResult?.let { audit ->
                audit.copy(findings = audit.findings.filterNot { it.uri in toDelete })
            }
            _junkState.update {
                it.copy(
                    isDeleting = false,
                    auditResult = remaining,
                    selectedUris = emptySet()
                )
            }
            _snackbarMessage.value = if (isUk) "Видалено файлів: $deletedCount" else "Deleted $deletedCount files"
        }
    }

    fun requestGeminiJunkAdvice() {
        val audit = _junkState.value.auditResult ?: return
        val isUk = preferences.value.language == AppLanguage.UK
        viewModelScope.launch {
            _junkState.update { it.copy(isGeneratingAdvice = true, errorMessage = null) }
            try {
                val advice = geminiService.generateJunkCleanupAdvice(audit.toAnonymizedSummary(), isUk)
                _junkState.update { it.copy(isGeneratingAdvice = false, aiAdvice = advice) }
                _junkState.value.lastReportId?.let { id ->
                    repository.updateScanReportAdvice(id, advice.overview)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Junk advice timed out", e)
                _junkState.update {
                    it.copy(
                        isGeneratingAdvice = false,
                        errorMessage = if (isUk) "Таймаут Gemini. Спробуйте ще раз." else "Gemini request timed out."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Junk advice failed", e)
                _junkState.update {
                    it.copy(
                        isGeneratingAdvice = false,
                        errorMessage = e.localizedMessage ?: "AI cleanup advice failed"
                    )
                }
            }
        }
    }
}
