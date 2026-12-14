package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.data.local.DocumentEntity
import com.example.domain.DocumentFormat
import com.example.ui.components.CreateDocumentDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.AiAndJunkAnalyzerScreen
import com.example.ui.screens.CbzComicReaderScreen
import com.example.ui.screens.MarkdownCodeEditorScreen
import com.example.ui.screens.PdfViewerAnnotatorScreen
import com.example.ui.screens.ReaderShelfScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SlideDeckEditorScreen
import com.example.ui.screens.SpreadsheetEditorScreen
import com.example.ui.screens.UniversalReaderScreen
import com.example.ui.screens.UpdateLockScreen
import com.example.ui.screens.WordRichEditorScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.AdaptiveViewportHost
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.FolioDeskTheme
import com.example.ui.theme.LocalReaderHardwareBridge
import com.example.ui.theme.LocalViewportMetrics
import com.example.ui.theme.ReaderHardwareBridge
import com.example.ui.theme.VolumeKeyDirection
import com.example.update.PlayUpdateController
import com.example.update.PlayUpdateUiState
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.flow.MutableStateFlow

private enum class MainTab { FILES, READER, ANALYZER, SETTINGS }

private sealed interface ActiveDocumentRoute {
    data class Editor(val doc: DocumentEntity) : ActiveDocumentRoute
    data class Reader(val doc: DocumentEntity) : ActiveDocumentRoute
}

class MainActivity : ComponentActivity() {

    private lateinit var playUpdateController: PlayUpdateController
    private val incomingExternalFileUri = MutableStateFlow<Uri?>(null)
    private val readerHardwareBridge = ReaderHardwareBridge()

    private val inAppUpdateLauncher: ActivityResultLauncher<IntentSenderRequest> =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (::playUpdateController.isInitialized) {
                playUpdateController.onInAppUpdateResult(
                    resultCode = result.resultCode,
                    updateFlowLauncher = inAppUpdateLauncher
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE any UI or ViewModel
        configureAppCheck(this, intent)

        // STEP 2: Initialize native Google Play In-App Updates (restores persisted offline lock if any)
        playUpdateController = PlayUpdateController(applicationContext)
        playUpdateController.checkForUpdate(
            resumeStalledUpdate = true,
            updateFlowLauncher = inAppUpdateLauncher
        )

        // STEP 3: Capture any file tapped in Android ("Open With" / "Share")
        handleExternalFileIntent(intent)

        enableEdgeToEdge()

        setContent {
            val viewModel: FolioViewModel = viewModel()
            val updateState by playUpdateController.state.collectAsStateWithLifecycle()
            val pendingExternalUri by incomingExternalFileUri.collectAsStateWithLifecycle()
            FolioDeskApp(
                viewModel = viewModel,
                hardwareBridge = readerHardwareBridge,
                updateState = updateState,
                pendingExternalUri = pendingExternalUri,
                onConsumeExternalUri = { incomingExternalFileUri.value = null },
                onTriggerPlayUpdate = {
                    playUpdateController.triggerPrimaryUpdate(this, inAppUpdateLauncher)
                },
                onOpenClosedTesting = {
                    playUpdateController.openClosedTestingPage(this)
                },
                onManualCheckUpdate = {
                    playUpdateController.checkForUpdate(
                        resumeStalledUpdate = true,
                        updateFlowLauncher = inAppUpdateLauncher,
                        manualCheck = true
                    )
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalFileIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (::playUpdateController.isInitialized) {
            // Re-query Google Play directly on every foreground return & resume stalled immediate updates
            playUpdateController.checkForUpdate(
                resumeStalledUpdate = true,
                updateFlowLauncher = inAppUpdateLauncher
            )
        }
    }

    private fun handleExternalFileIntent(intent: Intent?) {
        if (intent == null) return
        val uri = when (intent.action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> {
                intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        }
        if (uri != null) {
            incomingExternalFileUri.value = uri
        }
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (readerHardwareBridge.captureVolumeKeys) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    readerHardwareBridge.emitVolumeKey(VolumeKeyDirection.NEXT_PAGE)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    readerHardwareBridge.emitVolumeKey(VolumeKeyDirection.PREV_PAGE)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun FolioDeskApp(
    viewModel: FolioViewModel,
    hardwareBridge: ReaderHardwareBridge,
    updateState: PlayUpdateUiState,
    pendingExternalUri: Uri?,
    onConsumeExternalUri: () -> Unit,
    onTriggerPlayUpdate: () -> Unit,
    onOpenClosedTesting: () -> Unit,
    onManualCheckUpdate: () -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val allDocs by viewModel.allDocuments.collectAsStateWithLifecycle()
    val filteredDocs by viewModel.filteredDocuments.collectAsStateWithLifecycle()
    val progressMap by viewModel.readingProgressMap.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val aiState by viewModel.docAiState.collectAsStateWithLifecycle()
    val junkState by viewModel.junkState.collectAsStateWithLifecycle()
    val scanReports by viewModel.scanReports.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.FILES) }
    var activeRoute by remember { mutableStateOf<ActiveDocumentRoute?>(null) }
    var analyzerDocId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    // Pending export state for SAF CreateDocument
    var pendingExportDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var pendingExportExt by remember { mutableStateOf("pdf") }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg!!)
            viewModel.consumeSnackbar()
        }
    }

    val readerPreferredFormats = remember {
        setOf(DocumentFormat.EPUB, DocumentFormat.FB2, DocumentFormat.MOBI, DocumentFormat.DJVU)
    }

    // Automatically open files launched from Android File Manager / Email / Messenger ("Open With")
    LaunchedEffect(pendingExternalUri) {
        val uri = pendingExternalUri ?: return@LaunchedEffect
        onConsumeExternalUri()
        viewModel.importDocument(uri) { entity ->
            val fmt = DocumentFormat.fromId(entity.formatName)
            activeRoute = if (fmt in readerPreferredFormats) {
                ActiveDocumentRoute.Reader(entity)
            } else {
                ActiveDocumentRoute.Editor(entity)
            }
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importDocument(uri) { entity ->
                val fmt = DocumentFormat.fromId(entity.formatName)
                activeRoute = if (fmt in readerPreferredFormats) {
                    ActiveDocumentRoute.Reader(entity)
                } else {
                    ActiveDocumentRoute.Editor(entity)
                }
            }
        }
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            currentTab = MainTab.ANALYZER
            analyzerDocId = null
            activeRoute = null
            viewModel.scanFolderTree(treeUri)
        }
    }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomFont(uri)
        }
    }

    fun requestImportCustomFont() {
        fontPickerLauncher.launch(
            arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")
        )
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportOfflineBackup(uri)
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreOfflineBackup(uri)
        }
    }

    val createExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val doc = pendingExportDoc
        if (uri != null && doc != null) {
            viewModel.exportDocument(doc, uri, pendingExportExt)
        }
        pendingExportDoc = null
    }

    fun triggerExport(doc: DocumentEntity, ext: String) {
        pendingExportDoc = doc
        pendingExportExt = ext
        val base = doc.title.substringBeforeLast('.')
        createExportLauncher.launch("$base.$ext")
    }

    fun openDocument(doc: DocumentEntity, preferReader: Boolean) {
        val fmt = DocumentFormat.fromId(doc.formatName)
        activeRoute = when {
            fmt == DocumentFormat.PDF || fmt == DocumentFormat.CBZ -> ActiveDocumentRoute.Editor(doc) // Dedicated native visual viewers
            preferReader || fmt in readerPreferredFormats -> ActiveDocumentRoute.Reader(doc)
            else -> ActiveDocumentRoute.Editor(doc)
        }
    }

    val strings = stringsFor(prefs.language)

    FolioDeskTheme(themeMode = prefs.themeMode) {
        CompositionLocalProvider(
            LocalAppStrings provides strings,
            LocalReaderHardwareBridge provides hardwareBridge
        ) {
            AdaptiveViewportHost(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                val viewport = LocalViewportMetrics.current
                val route = activeRoute

                if (updateState.isUpdateLocked) {
                    UpdateLockScreen(
                        updateState = updateState,
                        language = prefs.language,
                        onUpdateClick = onTriggerPlayUpdate,
                        onOpenClosedTestingClick = onOpenClosedTesting,
                        onRecheckClick = onManualCheckUpdate
                    )
                } else if (route != null) {
                    // Full-screen Document Editor or Universal Reader
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (route) {
                            is ActiveDocumentRoute.Reader -> {
                                val fmt = DocumentFormat.fromId(route.doc.formatName)
                                val canEdit = fmt !in setOf(
                                    DocumentFormat.EPUB,
                                    DocumentFormat.FB2,
                                    DocumentFormat.MOBI,
                                    DocumentFormat.DJVU,
                                    DocumentFormat.CBZ,
                                    DocumentFormat.PDF
                                )
                                UniversalReaderScreen(
                                    doc = route.doc,
                                    prefs = prefs,
                                    aiState = aiState,
                                    viewModel = viewModel,
                                    onRequestImportFont = { requestImportCustomFont() },
                                    onSwitchToEditor = if (canEdit) {
                                        { activeRoute = ActiveDocumentRoute.Editor(route.doc) }
                                    } else null,
                                    onBack = { activeRoute = null }
                                )
                            }
                            is ActiveDocumentRoute.Editor -> {
                                val doc = route.doc
                                when (DocumentFormat.fromId(doc.formatName)) {
                                    DocumentFormat.PDF -> PdfViewerAnnotatorScreen(
                                        doc = doc,
                                        prefs = prefs,
                                        aiState = aiState,
                                        viewModel = viewModel,
                                        onRequestImportFont = { requestImportCustomFont() },
                                        onExportRequest = { ext -> triggerExport(doc, ext) },
                                        onBack = { activeRoute = null }
                                    )
                                    DocumentFormat.CBZ -> CbzComicReaderScreen(
                                        doc = doc,
                                        prefs = prefs,
                                        viewModel = viewModel,
                                        onExportRequest = { ext -> triggerExport(doc, ext) },
                                        onBack = { activeRoute = null }
                                    )
                                    DocumentFormat.DOCX, DocumentFormat.DOC, DocumentFormat.ODT, DocumentFormat.RTF -> WordRichEditorScreen(
                                        doc = doc,
                                        prefs = prefs,
                                        aiState = aiState,
                                        viewModel = viewModel,
                                        onRequestImportFont = { requestImportCustomFont() },
                                        onExportRequest = { ext -> triggerExport(doc, ext) },
                                        onOpenInReader = { activeRoute = ActiveDocumentRoute.Reader(doc) },
                                        onBack = { activeRoute = null }
                                    )
                                    DocumentFormat.XLSX, DocumentFormat.XLS, DocumentFormat.ODS, DocumentFormat.CSV -> SpreadsheetEditorScreen(
                                        doc = doc,
                                        prefs = prefs,
                                        aiState = aiState,
                                        viewModel = viewModel,
                                        onExportRequest = { ext -> triggerExport(doc, ext) },
                                        onBack = { activeRoute = null }
                                    )
                                    DocumentFormat.PPTX, DocumentFormat.PPT -> SlideDeckEditorScreen(
                                        doc = doc,
                                        prefs = prefs,
                                        aiState = aiState,
                                        viewModel = viewModel,
                                        onExportRequest = { ext -> triggerExport(doc, ext) },
                                        onBack = { activeRoute = null }
                                    )
                                    DocumentFormat.EPUB, DocumentFormat.FB2, DocumentFormat.MOBI, DocumentFormat.DJVU -> UniversalReaderScreen(
                                        doc = doc,
                                        prefs = prefs,
                                        aiState = aiState,
                                        viewModel = viewModel,
                                        onRequestImportFont = { requestImportCustomFont() },
                                        onSwitchToEditor = null,
                                        onBack = { activeRoute = null }
                                    )
                                    else -> MarkdownCodeEditorScreen(
                                        doc = doc,
                                        prefs = prefs,
                                        aiState = aiState,
                                        viewModel = viewModel,
                                        onExportRequest = { ext -> triggerExport(doc, ext) },
                                        onOpenInReader = { activeRoute = ActiveDocumentRoute.Reader(doc) },
                                        onBack = { activeRoute = null }
                                    )
                                }
                            }
                        }
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .padding(viewport.screenPadding)
                        )
                    }
                } else {
                    // Main Adaptive Shell: NavigationRail in Landscape/Tablet, NavigationBar in Compact Portrait
                    val navItems = listOf(
                        Triple(MainTab.FILES, strings.navFiles, Icons.Filled.Description to Icons.Outlined.Description),
                        Triple(MainTab.READER, strings.navReader, Icons.Filled.MenuBook to Icons.Outlined.MenuBook),
                        Triple(MainTab.ANALYZER, strings.navAnalyzer, Icons.Filled.AutoAwesome to Icons.Outlined.AutoAwesome),
                        Triple(MainTab.SETTINGS, strings.navSettings, Icons.Filled.Tune to Icons.Outlined.Tune)
                    )

                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!viewport.useNavigationRail) {
                                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                                    navItems.forEach { (tab, label, icons) ->
                                        val selected = currentTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = { Icon(if (selected) icons.first else icons.second, contentDescription = label) },
                                            label = { Text(label, maxLines = 1) },
                                            modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (viewport.useNavigationRail) {
                                NavigationRail(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    navItems.forEach { (tab, label, icons) ->
                                        val selected = currentTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = { Icon(if (selected) icons.first else icons.second, contentDescription = label) },
                                            label = { Text(label, maxLines = 1) },
                                            modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                when (currentTab) {
                                    MainTab.FILES -> WorkspaceScreen(
                                        prefs = prefs,
                                        documents = filteredDocs,
                                        allDocumentsCount = allDocs.size,
                                        progressMap = progressMap,
                                        searchQuery = searchQuery,
                                        selectedFilter = selectedFilter,
                                        onSearchChange = { viewModel.setSearchQuery(it) },
                                        onFilterSelect = { viewModel.setFilter(it) },
                                        onCycleTheme = {
                                            val next = when (prefs.themeMode) {
                                                AppThemeMode.PAPER_LIGHT -> AppThemeMode.SEPIA
                                                AppThemeMode.SEPIA -> AppThemeMode.INK_DARK
                                                AppThemeMode.INK_DARK -> AppThemeMode.PAPER_LIGHT
                                            }
                                            viewModel.setThemeMode(next)
                                        },
                                        onToggleLanguage = {
                                            val next = if (prefs.language == AppLanguage.UK) AppLanguage.EN else AppLanguage.UK
                                            viewModel.setLanguage(next)
                                        },
                                        onOpenDocument = { doc, preferReader -> openDocument(doc, preferReader) },
                                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                                        onDeleteDocument = { viewModel.deleteDocument(it) },
                                        onRequestCreate = { showCreateDialog = true },
                                        onRequestImport = { openDocLauncher.launch(arrayOf("*/*")) },
                                        onRequestScanFolder = { openFolderLauncher.launch(null) },
                                        onOpenAiForDoc = { doc ->
                                            analyzerDocId = doc.id
                                            currentTab = MainTab.ANALYZER
                                        }
                                    )
                                    MainTab.READER -> ReaderShelfScreen(
                                        documents = allDocs,
                                        progressMap = progressMap,
                                        coverDirProvider = { docId -> viewModel.repository.getBookCoverFile(docId) },
                                        onOpenBook = { doc -> openDocument(doc, preferReader = true) },
                                        onImportBook = { openDocLauncher.launch(arrayOf("*/*")) }
                                    )
                                    MainTab.ANALYZER -> AiAndJunkAnalyzerScreen(
                                        prefs = prefs,
                                        documents = allDocs,
                                        aiState = aiState,
                                        junkState = junkState,
                                        scanReports = scanReports,
                                        initialDocId = analyzerDocId,
                                        viewModel = viewModel,
                                        onPickFolderToScan = { openFolderLauncher.launch(null) },
                                        onOpenDocument = { doc -> openDocument(doc, preferReader = false) }
                                    )
                                    MainTab.SETTINGS -> SettingsScreen(
                                        prefs = prefs,
                                        documentsCount = allDocs.size,
                                        viewModel = viewModel,
                                        updateState = updateState,
                                        onRequestImportFont = { requestImportCustomFont() },
                                        onRequestExportBackup = {
                                            exportBackupLauncher.launch("FolioDesk_Backup.zip")
                                        },
                                        onRequestRestoreBackup = {
                                            restoreBackupLauncher.launch(
                                                arrayOf("application/zip", "application/octet-stream", "*/*")
                                            )
                                        },
                                        onCheckPlayUpdate = onManualCheckUpdate,
                                        onOpenClosedTesting = onOpenClosedTesting
                                    )
                                }
                            }
                        }
                    }
                }

                if (!updateState.isUpdateLocked && showCreateDialog) {
                    CreateDocumentDialog(
                        onCreate = { name, format ->
                            showCreateDialog = false
                            viewModel.createDocument(name, format) { created ->
                                openDocument(created, preferReader = false)
                            }
                        },
                        onDismiss = { showCreateDialog = false }
                    )
                }
            }
        }
    }
}
