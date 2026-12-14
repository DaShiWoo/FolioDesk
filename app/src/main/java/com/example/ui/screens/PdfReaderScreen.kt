package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.DocumentEntity
import com.example.data.preferences.UserPreferences
import com.example.engine.DocumentFontManager
import com.example.engine.PdfLayoutMode
import com.example.engine.PdfSearchMatch
import com.example.engine.PdfSmartEngine
import com.example.engine.PdfVirtualPage
import com.example.ui.components.DocAiModalSheet
import com.example.ui.components.HighlightDot
import com.example.ui.components.TypographyAndThemeSheet
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalReaderHardwareBridge
import com.example.ui.theme.LocalViewportMetrics
import com.example.ui.theme.VolumeKeyDirection
import com.example.viewmodel.DocAiUiState
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private data class PdfInkStroke(val points: List<Offset>, val color: Color, val strokeWidth: Float)
private data class PdfTextOverlay(val text: String, val xFrac: Float, val yFrac: Float)

private fun Context.findHostActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * Smart Adaptive Mobile PDF Book Reader & Annotator:
 * - Auto-detects multi-page PDF sheets (2-up spreads & 2x2 4-up grids) and splits them into full-screen mobile pages.
 * - Supports Auto, 1-page, 1->2 LTR, 1->2 RTL, 2x2 Grid, and Mobile Reflow Text Mode.
 * - Smart Auto-Crop trims dead white PDF margins for maximum legibility on phones.
 * - Supports scanned PDF OCR/reflow via ultra-low-cost Gemini Lite on demand.
 * - Preserves zoom, double-tap zoom, tap zones, volume-key navigation, eye comfort filters,
 *   freehand ink drawing, text callouts, Room bookmarks, and reading progress persistence.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerAnnotatorScreen(
    doc: DocumentEntity,
    prefs: UserPreferences,
    aiState: DocAiUiState,
    viewModel: FolioViewModel,
    onRequestImportFont: () -> Unit = {},
    onExportRequest: (ext: String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    val viewport = LocalViewportMetrics.current
    val hardwareBridge = LocalReaderHardwareBridge.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isUk = prefs.language == AppLanguage.UK

    var layoutMode by remember(doc.id) { mutableStateOf(PdfLayoutMode.fromId(prefs.pdfDefaultLayoutMode)) }
    var virtualPages by remember(doc.id) { mutableStateOf<List<PdfVirtualPage>>(emptyList()) }
    var currentVirtualIdx by remember(doc.id) { mutableIntStateOf(0) }
    var physicalPageCount by remember(doc.id) { mutableIntStateOf(0) }
    var isBuildingLayout by remember(doc.id) { mutableStateOf(true) }
    var renderedBitmap by remember(doc.id) { mutableStateOf<Bitmap?>(null) }
    var isRenderingPage by remember(doc.id) { mutableStateOf(false) }

    // Offline per-page text, reflow paragraphs + on-demand Gemini Lite OCR reflow per physical page
    var pageTexts by remember(doc.id) { mutableStateOf<List<String>>(emptyList()) }
    var reflowParagraphs by remember(doc.id) { mutableStateOf<List<String>>(emptyList()) }
    var extractedTextForAi by remember(doc.id) { mutableStateOf("") }
    val ocrReflowCache = remember(doc.id) { mutableStateMapOf<Int, List<String>>() }
    var isRunningOcrReflow by remember { mutableStateOf(false) }

    // Full-text Search & Selectable Page Text / Quote Copying state
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeSearchResultIdx by remember { mutableIntStateOf(0) }
    var showPageTextSheet by remember { mutableStateOf(false) }
    var quoteBookmarkInput by remember { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current

    var chromeVisible by remember { mutableStateOf(true) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var eyeFilterMode by remember { mutableIntStateOf(0) } // 0 = Normal, 1 = Warm Sepia, 2 = Night Invert
    var drawMode by remember { mutableStateOf(false) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var noteInput by remember { mutableStateOf("") }

    val customFonts by viewModel.customImportedFonts.collectAsStateWithLifecycle()
    val bookmarks by remember(doc.id) { viewModel.observeBookmarks(doc.id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val activeReflowFontFamily = remember(prefs.readerFont, prefs.customImportedFontPath, customFonts) {
        val customLoaded = customFonts.firstOrNull { it.sourceFilePath == prefs.customImportedFontPath }
            ?: DocumentFontManager.loadCustomFontByPath(prefs.customImportedFontPath)
        customLoaded?.fontFamily ?: prefs.readerFont.fontFamily
    }

    // Strokes & notes keyed by physical page index so they burn accurately into the exported PDF
    val pageStrokes = remember(doc.id) { mutableMapOf<Int, MutableList<PdfInkStroke>>() }
    val pageNotes = remember(doc.id) { mutableMapOf<Int, MutableList<PdfTextOverlay>>() }
    var strokeVersion by remember { mutableIntStateOf(0) }
    var activeStrokePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var inkColor by remember { mutableStateOf(Color(0xFFB85D3B)) }

    var rendererHolder by remember(doc.id) { mutableStateOf<Pair<ParcelFileDescriptor, PdfRenderer>?>(null) }
    var restoredInitialProgress by remember(doc.id) { mutableStateOf(false) }
    val pdfRenderMutex = remember(doc.id) { Mutex() }
    var bitmapCacheEpoch by remember(doc.id) { mutableIntStateOf(0) }
    val bitmapCache = remember(doc.id) {
        object : LruCache<String, Bitmap>(28 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
        }
    }
    val pdfScrollListState = rememberLazyListState()
    var scrolledToInitialPage by remember(doc.id) { mutableStateOf(false) }

    fun jumpToVirtualPage(targetIdx: Int, animate: Boolean = true) {
        val clamped = targetIdx.coerceIn(0, (virtualPages.size - 1).coerceAtLeast(0))
        currentVirtualIdx = clamped
        if (prefs.pdfScrollMode && layoutMode != PdfLayoutMode.REFLOW_TEXT && virtualPages.isNotEmpty()) {
            scope.launch {
                if (animate) pdfScrollListState.animateScrollToItem(clamped)
                else pdfScrollListState.scrollToItem(clamped)
            }
        }
    }

    // Keep screen awake when enabled in reader settings
    DisposableEffect(prefs.readerKeepScreenOn) {
        val window = context.findHostActivity()?.window
        if (prefs.readerKeepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Hardware Volume-Key page turning
    DisposableEffect(prefs.readerVolumeKeyNav) {
        hardwareBridge.captureVolumeKeys = prefs.readerVolumeKeyNav
        onDispose { hardwareBridge.captureVolumeKeys = false }
    }

    LaunchedEffect(prefs.readerVolumeKeyNav, virtualPages.size, prefs.pdfScrollMode) {
        if (!prefs.readerVolumeKeyNav) return@LaunchedEffect
        hardwareBridge.volumeEvents.collect { dir ->
            when (dir) {
                VolumeKeyDirection.NEXT_PAGE -> {
                    if (currentVirtualIdx < virtualPages.lastIndex) jumpToVirtualPage(currentVirtualIdx + 1)
                }
                VolumeKeyDirection.PREV_PAGE -> {
                    if (currentVirtualIdx > 0) jumpToVirtualPage(currentVirtualIdx - 1)
                }
            }
        }
    }

    // Open PdfRenderer safely
    DisposableEffect(doc.id) {
        val file = File(doc.localPath)
        val holder = runCatching {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            physicalPageCount = renderer.pageCount
            pfd to renderer
        }.getOrNull()
        rendererHolder = holder
        onDispose {
            bitmapCache.evictAll()
            runCatching { holder?.second?.close() }
            runCatching { holder?.first?.close() }
        }
    }

    // Extract per-page searchable text + offline reflow paragraphs + AI text in background
    LaunchedEffect(doc.id, physicalPageCount) {
        withContext(Dispatchers.IO) {
            val file = File(doc.localPath)
            val extractedPerPage = PdfSmartEngine.extractPageTexts(file, expectedPageCount = physicalPageCount)
            pageTexts = extractedPerPage
            val combined = extractedPerPage.filter { it.isNotBlank() }.joinToString("\n\n")
            val paragraphs = if (combined.isNotBlank()) {
                combined.split(Regex("\\n\\s*\\n"))
                    .map { it.replace("\n", " ").trim() }
                    .filter { it.length >= 2 }
            } else {
                PdfSmartEngine.extractReflowTextParagraphs(file)
            }
            reflowParagraphs = paragraphs
            extractedTextForAi = if (paragraphs.isNotEmpty()) {
                paragraphs.joinToString("\n\n")
            } else {
                viewModel.repository.extractPlainTextForAi(doc)
            }
        }
    }

    val searchMatches: List<PdfSearchMatch> = remember(searchQuery, pageTexts, virtualPages) {
        PdfSmartEngine.searchInPdfPages(pageTexts, virtualPages, searchQuery)
    }
    LaunchedEffect(searchMatches) {
        activeSearchResultIdx = 0
    }

    // Rebuild virtual page map whenever layout mode changes (remembering current physical page!)
    LaunchedEffect(rendererHolder, layoutMode) {
        val renderer = rendererHolder?.second ?: return@LaunchedEffect
        isBuildingLayout = true
        val prevPhysical = virtualPages.getOrNull(currentVirtualIdx)?.physicalPageIndex ?: 0
        val effectiveBuildMode = if (layoutMode == PdfLayoutMode.REFLOW_TEXT) PdfLayoutMode.SINGLE_PAGE else layoutMode
        val built = withContext(Dispatchers.IO) {
            pdfRenderMutex.withLock {
                PdfSmartEngine.buildVirtualPages(renderer, effectiveBuildMode)
            }
        }
        virtualPages = built

        if (!restoredInitialProgress) {
            val saved = viewModel.repository.getReadingProgress(doc.id)
            if (saved != null && built.isNotEmpty()) {
                currentVirtualIdx = saved.paragraphIndex.coerceIn(0, built.lastIndex)
            }
            restoredInitialProgress = true
        } else if (built.isNotEmpty()) {
            val matchIdx = built.indexOfFirst { it.physicalPageIndex == prevPhysical }
            currentVirtualIdx = if (matchIdx >= 0) matchIdx else currentVirtualIdx.coerceIn(0, built.lastIndex)
        }
        scrolledToInitialPage = false
        isBuildingLayout = false
    }

    val activeVPage = virtualPages.getOrNull(currentVirtualIdx)
    val activePhysicalPage = activeVPage?.physicalPageIndex ?: 0
    val hasAutoDetectedSpread = remember(virtualPages) { virtualPages.any { it.detectedSpreadHint } }

    // Sync initial scroll position & track active page while scrolling vertically
    LaunchedEffect(prefs.pdfScrollMode, layoutMode, virtualPages.size, isBuildingLayout) {
        if (!prefs.pdfScrollMode || layoutMode == PdfLayoutMode.REFLOW_TEXT || isBuildingLayout || virtualPages.isEmpty()) {
            return@LaunchedEffect
        }
        if (!scrolledToInitialPage) {
            val target = currentVirtualIdx.coerceIn(0, virtualPages.lastIndex)
            pdfScrollListState.scrollToItem(target)
            scrolledToInitialPage = true
        }
        snapshotFlow { pdfScrollListState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstVis ->
                if (firstVis in virtualPages.indices) {
                    currentVirtualIdx = firstVis
                }
            }
    }

    // Render active virtual page bitmap (used directly in Paged mode & for OCR/Gemini on current page)
    LaunchedEffect(rendererHolder, activeVPage, prefs.pdfAutoCropMargins, bitmapCacheEpoch) {
        val renderer = rendererHolder?.second ?: return@LaunchedEffect
        val vPage = activeVPage ?: return@LaunchedEffect
        val cacheKey = "${vPage.virtualIndex}_${prefs.pdfAutoCropMargins}_$bitmapCacheEpoch"
        val cached = bitmapCache.get(cacheKey)
        if (cached != null) {
            renderedBitmap = cached
            isRenderingPage = false
            return@LaunchedEffect
        }
        isRenderingPage = true
        val targetW = if (viewport.isLandscape) 1500 else 1280
        val bmp = withContext(Dispatchers.IO) {
            pdfRenderMutex.withLock {
                PdfSmartEngine.renderVirtualPageBitmap(
                    renderer = renderer,
                    vPage = vPage,
                    autoCropMargins = prefs.pdfAutoCropMargins,
                    targetWidthPx = targetW
                )
            }
        }
        if (bmp != null) {
            bitmapCache.put(cacheKey, bmp)
        }
        renderedBitmap = bmp
        if (!prefs.pdfScrollMode) {
            zoomScale = 1f
            panOffset = Offset.Zero
        }
        isRenderingPage = false
    }

    // Persist reading progress into Room whenever virtual page changes
    LaunchedEffect(currentVirtualIdx, virtualPages.size) {
        if (virtualPages.isNotEmpty()) {
            val pct = (currentVirtualIdx + 1).toFloat() / virtualPages.size.toFloat()
            viewModel.saveReadingProgress(
                docId = doc.id,
                chapterIndex = activePhysicalPage,
                paragraphIndex = currentVirtualIdx,
                scrollOffsetPx = 0,
                progressPercent = pct
            )
        }
    }

    fun saveAnnotatedPdf() {
        val renderer = rendererHolder?.second ?: return
        scope.launch(Dispatchers.IO) {
            pdfRenderMutex.withLock {
                val outPdf = PdfDocument()
                for (pIdx in 0 until renderer.pageCount) {
                    renderer.openPage(pIdx).use { page ->
                        val info = PdfDocument.PageInfo.Builder(page.width, page.height, pIdx + 1).create()
                        val outPage = outPdf.startPage(info)
                        val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                        val c = AndroidCanvas(bmp)
                        c.drawColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        outPage.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, page.width, page.height), null)
                        bmp.recycle()

                        pageStrokes[pIdx]?.forEach { stroke ->
                            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                color = stroke.color.toArgb()
                                style = AndroidPaint.Style.STROKE
                                strokeWidth = 3f
                                strokeCap = AndroidPaint.Cap.ROUND
                            }
                            val path = AndroidPath()
                            stroke.points.forEachIndexed { i, pt ->
                                val x = pt.x * page.width
                                val y = pt.y * page.height
                                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            outPage.canvas.drawPath(path, paint)
                        }
                        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.rgb(184, 93, 59)
                            textSize = 14f
                        }
                        pageNotes[pIdx]?.forEach { note ->
                            outPage.canvas.drawText(note.text, note.xFrac * page.width, note.yFrac * page.height, textPaint)
                        }
                        outPdf.finishPage(outPage)
                    }
                }
                val tmp = File(doc.localPath + ".tmp")
                tmp.outputStream().use { outPdf.writeTo(it) }
                outPdf.close()
                runCatching { rendererHolder?.second?.close() }
                runCatching { rendererHolder?.first?.close() }
                val target = File(doc.localPath)
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
                val newPfd = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
                val newRenderer = PdfRenderer(newPfd)
                withContext(Dispatchers.Main) {
                    bitmapCache.evictAll()
                    bitmapCacheEpoch++
                    rendererHolder = newPfd to newRenderer
                    physicalPageCount = newRenderer.pageCount
                    viewModel.postMessage(strings.saved)
                }
            }
        }
    }

    val colorFilter = remember(eyeFilterMode) {
        when (eyeFilterMode) {
            1 -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.95f, 0f, 0f, 0f, 8f,
                        0f, 0.90f, 0f, 0f, 2f,
                        0f, 0f, 0.78f, 0f, -6f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            2 -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.9f, 0f, 0f, 0f, 240f,
                        0f, -0.9f, 0f, 0f, 235f,
                        0f, 0f, -0.9f, 0f, 225f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            else -> null
        }
    }

    val totalVirtual = virtualPages.size.coerceAtLeast(1)
    val progressPct = (((currentVirtualIdx + 1).toFloat() / totalVirtual) * 100f).roundToInt().coerceIn(0, 100)

    Scaffold(
        topBar = {
            AnimatedVisibility(visible = chromeVisible, enter = fadeIn(), exit = fadeOut()) {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        navigationIcon = {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.cancel) }
                        },
                        title = {
                            Column {
                                Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                                val subLabel = if (activeVPage != null && activeVPage.totalSubPages > 1) {
                                    if (isUk) "Стор. ${activeVPage.label} (${currentVirtualIdx + 1}/$totalVirtual) • Розворот адаптовано"
                                    else "Page ${activeVPage.label} (${currentVirtualIdx + 1}/$totalVirtual) • Spread Adapted"
                                } else {
                                    "${strings.pageOf} ${currentVirtualIdx + 1} / $totalVirtual ($progressPct%)"
                                }
                                Text(subLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showSearchBar = !showSearchBar },
                                modifier = Modifier.testTag("pdf_search_toggle_btn")
                            ) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = if (isUk) "Пошук у PDF" else "Search PDF",
                                    tint = if (showSearchBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = {
                                    val label = activeVPage?.label ?: "${currentVirtualIdx + 1}"
                                    viewModel.addBookmark(
                                        docId = doc.id,
                                        chapterTitle = if (isUk) "PDF Стор. $label" else "PDF Page $label",
                                        paragraphIndex = currentVirtualIdx,
                                        quoteSnippet = if (isUk) "Сторінка $label (${currentVirtualIdx + 1}/$totalVirtual)" else "Page $label (${currentVirtualIdx + 1}/$totalVirtual)",
                                        noteText = "",
                                        highlightTag = "yellow"
                                    )
                                    viewModel.postMessage(if (isUk) "Закладку додано (Стор. $label)" else "Bookmarked (Page $label)")
                                },
                                modifier = Modifier.testTag("pdf_quick_bookmark_btn")
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, if (isUk) "Закладка" else "Bookmark")
                            }
                            IconButton(onClick = { showBookmarksSheet = true }) {
                                Icon(Icons.Filled.Bookmark, strings.bookmarksTitle)
                            }
                            if (layoutMode == PdfLayoutMode.REFLOW_TEXT) {
                                IconButton(onClick = { showFontSheet = true }) {
                                    Icon(Icons.Filled.FontDownload, strings.fontAndStyles)
                                }
                            } else {
                                IconButton(onClick = { saveAnnotatedPdf() }) {
                                    Icon(Icons.Filled.Save, strings.save)
                                }
                            }
                            IconButton(onClick = { showAiSheet = true }) {
                                Icon(Icons.Filled.AutoAwesome, strings.docAiTab, tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { onExportRequest("pdf") }) {
                                Icon(Icons.Filled.Share, strings.export)
                            }
                        }
                    )

                    // Expandable Full-Text Search Bar inside PDF
                    AnimatedVisibility(visible = showSearchBar) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = {
                                            Text(
                                                if (isUk) "Пошук тексту в PDF..." else "Search text in PDF...",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        singleLine = true,
                                        leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(18.dp)) },
                                        trailingIcon = {
                                            if (searchQuery.isNotEmpty()) {
                                                IconButton(onClick = { searchQuery = "" }) {
                                                    Icon(Icons.Filled.Close, if (isUk) "Очистити" else "Clear", Modifier.size(18.dp))
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("pdf_search_input")
                                    )
                                    if (searchMatches.isNotEmpty()) {
                                        Text(
                                            text = "${activeSearchResultIdx + 1}/${searchMatches.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(
                                            onClick = {
                                                val prev = if (activeSearchResultIdx > 0) activeSearchResultIdx - 1 else searchMatches.lastIndex
                                                activeSearchResultIdx = prev
                                                jumpToVirtualPage(searchMatches[prev].virtualPageIndex)
                                            }
                                        ) {
                                            Icon(Icons.Filled.KeyboardArrowUp, if (isUk) "Попередній" else "Previous match")
                                        }
                                        IconButton(
                                            onClick = {
                                                val next = (activeSearchResultIdx + 1) % searchMatches.size
                                                activeSearchResultIdx = next
                                                jumpToVirtualPage(searchMatches[next].virtualPageIndex)
                                            }
                                        ) {
                                            Icon(Icons.Filled.KeyboardArrowDown, if (isUk) "Наступний" else "Next match")
                                        }
                                    }
                                    IconButton(onClick = { showSearchBar = false }) {
                                        Icon(Icons.Filled.Close, strings.cancel)
                                    }
                                }

                                if (searchQuery.trim().length >= 2) {
                                    if (searchMatches.isEmpty()) {
                                        Text(
                                            text = if (pageTexts.all { it.isBlank() }) {
                                                if (isUk) "У цьому PDF немає текстового шару (скан). Використайте OCR у вікні «Текст / Цитата»."
                                                else "No selectable text layer detected (scanned PDF). Use OCR in Page Text sheet."
                                            } else {
                                                if (isUk) "Збігів не знайдено" else "No matches found"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            itemsIndexed(searchMatches.take(20)) { idx, hit ->
                                                val isActive = idx == activeSearchResultIdx
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                                    ),
                                                    modifier = Modifier
                                                        .width(230.dp)
                                                        .clickable {
                                                            activeSearchResultIdx = idx
                                                            jumpToVirtualPage(hit.virtualPageIndex)
                                                        }
                                                ) {
                                                    Column(modifier = Modifier.padding(8.dp)) {
                                                        Text(
                                                            text = if (isUk) "Стор. ${hit.pageLabel} (${hit.matchCountOnPage})"
                                                            else "Page ${hit.pageLabel} (${hit.matchCountOnPage})",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        Text(
                                                            text = hit.snippet,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Smart Adaptive Mobile PDF Mode Strip (Auto, 1-page, 2-up LTR/RTL, 2x2 Grid, Reflow Text, Auto-Crop)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val modeChips = listOf(
                                PdfLayoutMode.AUTO to (if (isUk) "Авто-адапт." else "Smart Auto"),
                                PdfLayoutMode.SINGLE_PAGE to (if (isUk) "1 стор." else "1 Page"),
                                PdfLayoutMode.SPLIT_2UP_LTR to (if (isUk) "1→2 (Л→П)" else "2-Up LTR"),
                                PdfLayoutMode.SPLIT_2UP_RTL to (if (isUk) "1→2 (П→Л)" else "2-Up RTL"),
                                PdfLayoutMode.SPLIT_4UP_GRID to (if (isUk) "2×2 (4 стор.)" else "2×2 Grid"),
                                PdfLayoutMode.REFLOW_TEXT to (if (isUk) "Текст (Reflow)" else "Reflow Text")
                            )
                            items(modeChips) { (mode, label) ->
                                FilterChip(
                                    selected = layoutMode == mode,
                                    onClick = {
                                        layoutMode = mode
                                        viewModel.setPdfDefaultLayoutMode(mode.id)
                                        if (mode == PdfLayoutMode.REFLOW_TEXT) drawMode = false
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("pdf_mode_${mode.id}")
                                )
                            }
                            if (layoutMode != PdfLayoutMode.REFLOW_TEXT) {
                                item {
                                    FilterChip(
                                        selected = prefs.pdfScrollMode,
                                        onClick = {
                                            val next = !prefs.pdfScrollMode
                                            viewModel.setPdfScrollMode(next)
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                            scrolledToInitialPage = false
                                        },
                                        label = {
                                            Text(
                                                if (prefs.pdfScrollMode) (if (isUk) "Прокрутка" else "Scroll")
                                                else (if (isUk) "Посторінково" else "Paged"),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                if (prefs.pdfScrollMode) Icons.Filled.ViewAgenda else Icons.AutoMirrored.Filled.MenuBook,
                                                null,
                                                Modifier.size(15.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("pdf_scroll_mode_chip")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = prefs.pdfAutoCropMargins,
                                        onClick = { viewModel.setPdfAutoCropMargins(!prefs.pdfAutoCropMargins) },
                                        label = {
                                            Text(
                                                if (isUk) "Обрізка полів" else "Auto-Crop",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Filled.Crop, null, Modifier.size(15.dp)) },
                                        modifier = Modifier.testTag("pdf_autocrop_chip")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(visible = chromeVisible, enter = fadeIn(), exit = fadeOut()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        // Scrubber Slider for instant jumping across virtual pages
                        if (totalVirtual > 1 && layoutMode != PdfLayoutMode.REFLOW_TEXT) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = activeVPage?.label ?: "${currentVirtualIdx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Slider(
                                    value = currentVirtualIdx.toFloat(),
                                    onValueChange = { jumpToVirtualPage(it.roundToInt(), animate = false) },
                                    valueRange = 0f..(totalVirtual - 1).coerceAtLeast(1).toFloat(),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "$progressPct%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                enabled = currentVirtualIdx > 0,
                                onClick = { jumpToVirtualPage(currentVirtualIdx - 1) }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, "Prev")
                            }

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (layoutMode != PdfLayoutMode.REFLOW_TEXT) {
                                    item {
                                        FilterChip(
                                            selected = showPageTextSheet,
                                            onClick = { showPageTextSheet = true },
                                            label = {
                                                Text(
                                                    if (isUk) "Текст / Цитата" else "Select Text",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            },
                                            leadingIcon = { Icon(Icons.Filled.TextFields, null, Modifier.size(15.dp)) },
                                            modifier = Modifier.testTag("pdf_select_text_chip")
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = drawMode,
                                            onClick = { drawMode = !drawMode },
                                            label = { Text(strings.pdfDrawMode, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                            leadingIcon = { Icon(Icons.Filled.Draw, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = { showAddNoteDialog = true },
                                            label = { Text(strings.pdfTextNote, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                            leadingIcon = { Icon(Icons.Filled.NoteAdd, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    item {
                                        val filterName = when (eyeFilterMode) {
                                            1 -> if (isUk) "Сепія" else "Sepia"
                                            2 -> if (isUk) "Ніч" else "Night"
                                            else -> strings.pdfNightFilter
                                        }
                                        FilterChip(
                                            selected = eyeFilterMode != 0,
                                            onClick = { eyeFilterMode = (eyeFilterMode + 1) % 3 },
                                            label = { Text(filterName, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                            leadingIcon = { Icon(Icons.Filled.RemoveRedEye, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    if (drawMode) {
                                        item {
                                            HighlightDot(Color(0xFFB85D3B), inkColor == Color(0xFFB85D3B), "Terracotta") {
                                                inkColor = Color(0xFFB85D3B)
                                            }
                                        }
                                        item {
                                            HighlightDot(Color(0xFF1F2421), inkColor == Color(0xFF1F2421), "Ink") {
                                                inkColor = Color(0xFF1F2421)
                                            }
                                        }
                                        item {
                                            HighlightDot(Color(0xFF2E6B4F), inkColor == Color(0xFF2E6B4F), "Forest") {
                                                inkColor = Color(0xFF2E6B4F)
                                            }
                                        }
                                        item {
                                            IconButton(onClick = {
                                                pageStrokes[activePhysicalPage]?.let { list ->
                                                    if (list.isNotEmpty()) {
                                                        list.removeAt(list.lastIndex)
                                                        strokeVersion++
                                                    }
                                                }
                                            }) { Icon(Icons.AutoMirrored.Filled.Undo, strings.undo) }
                                        }
                                    }
                                } else {
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = { showFontSheet = true },
                                            label = { Text(strings.fontAndStyles, style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.FontDownload, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                }
                            }

                            IconButton(
                                enabled = currentVirtualIdx < totalVirtual - 1,
                                onClick = { jumpToVirtualPage(currentVirtualIdx + 1) }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, "Next")
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(
                    if (layoutMode == PdfLayoutMode.REFLOW_TEXT) MaterialTheme.colorScheme.background
                    else MaterialTheme.colorScheme.surfaceContainerLow
                ),
            contentAlignment = Alignment.Center
        ) {
            if (layoutMode == PdfLayoutMode.REFLOW_TEXT) {
                // ===== MOBILE REFLOW TEXT MODE (adapts awkward PDFs into book-grade reflowable mobile text) =====
                val currentOcrParagraphs = ocrReflowCache[activePhysicalPage]
                val displayParagraphs = when {
                    !currentOcrParagraphs.isNullOrEmpty() -> currentOcrParagraphs
                    reflowParagraphs.isNotEmpty() -> reflowParagraphs
                    else -> emptyList()
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = prefs.horizontalPaddingDp.dp,
                        vertical = 18.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(prefs.readerParagraphSpacingDp.dp)
                ) {
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.ViewAgenda, null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = if (isUk) "Мобільний Reflow-режим PDF" else "Mobile PDF Reflow Mode",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                Text(
                                    text = if (displayParagraphs.isEmpty()) {
                                        if (isUk) "Цей PDF схожий на скан (текст у вигляді зображення). Натисніть кнопку нижче, щоб розпізнати поточну сторінку (${activePhysicalPage + 1}) через Gemini Lite."
                                        else "This PDF appears to be scanned images. Tap below to extract and reflow page ${activePhysicalPage + 1} with Gemini Lite."
                                    } else {
                                        if (isUk) "Текст адаптовано під ширину екрана, шрифт і тему. Якщо сторінка відсканована — можна додатково розпізнати її через Gemini Lite."
                                        else "Text is reflowed for your phone width, font, and theme. You can also OCR-reflow the current scanned page via Gemini Lite."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = !isRunningOcrReflow && renderedBitmap != null,
                                        onClick = {
                                            val bmp = renderedBitmap ?: return@Button
                                            isRunningOcrReflow = true
                                            scope.launch {
                                                val res = viewModel.extractPdfPageReflowWithGemini(bmp, isUk)
                                                res.onSuccess { text ->
                                                    val paras = text.split(Regex("\\n\\s*\\n"))
                                                        .map { it.trim() }
                                                        .filter { it.isNotBlank() }
                                                    if (paras.isNotEmpty()) {
                                                        ocrReflowCache[activePhysicalPage] = paras
                                                    } else {
                                                        viewModel.postMessage(if (isUk) "Текст не знайдено на сторінці" else "No text detected on page")
                                                    }
                                                }.onFailure { err ->
                                                    viewModel.postMessage(err.localizedMessage ?: "OCR failed")
                                                }
                                                isRunningOcrReflow = false
                                            }
                                        },
                                        modifier = Modifier.testTag("pdf_reflow_ocr_btn")
                                    ) {
                                        if (isRunningOcrReflow) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                        } else {
                                            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            if (isUk) "Розпізнати стор. ${activePhysicalPage + 1}" else "OCR Page ${activePhysicalPage + 1}"
                                        )
                                    }
                                    if (currentOcrParagraphs != null && reflowParagraphs.isNotEmpty()) {
                                        OutlinedButton(onClick = { ocrReflowCache.remove(activePhysicalPage) }) {
                                            Text(if (isUk) "Весь текст" else "Full Text")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(displayParagraphs) { _, para ->
                        val bodyText = if (prefs.readerParagraphIndent && para.length > 40) "\u3000\u3000$para" else para
                        SelectionContainer {
                            Text(
                                text = bodyText,
                                fontFamily = activeReflowFontFamily,
                                fontSize = prefs.fontSizeSp.sp,
                                lineHeight = (prefs.fontSizeSp * prefs.lineHeightMultiplier).sp,
                                fontWeight = if (prefs.readerBoldText) FontWeight.Medium else FontWeight.Normal,
                                textAlign = if (prefs.textAlignJustify) TextAlign.Justify else TextAlign.Start,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { chromeVisible = !chromeVisible }
                            )
                        }
                    }
                }
            } else if (isBuildingLayout || virtualPages.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = if (isUk) "Адаптація сторінок PDF під екран..." else "Adapting PDF pages for your screen...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (prefs.pdfScrollMode) {
                // ===== CONTINUOUS VERTICAL SCROLL PDF VIEWER (NATIVE ZOOMED LAZYCOLUMN + HORIZONTAL SCROLL) =====
                val horizontalScrollState = rememberScrollState()
                LaunchedEffect(zoomScale) {
                    if (zoomScale <= 1.02f && horizontalScrollState.value != 0) {
                        horizontalScrollState.scrollTo(0)
                    }
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(drawMode) {
                            if (!drawMode) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomScale > 1.15f) {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            zoomScale = 1.9f
                                        }
                                    },
                                    onTap = { chromeVisible = !chromeVisible }
                                )
                            }
                        }
                        .pointerInput(drawMode) {
                            if (!drawMode) {
                                awaitEachGesture {
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.count { it.pressed }
                                        if (pressed >= 2) {
                                            val zChange = event.calculateZoom()
                                            if (zChange != 1f) {
                                                zoomScale = (zoomScale * zChange).coerceIn(1f, 3.5f)
                                                if (zoomScale <= 1.02f) panOffset = Offset.Zero
                                            }
                                            event.changes.forEach { it.consume() }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                        }
                ) {
                    val zoomedWidth = maxWidth * zoomScale
                    val highResTier = zoomScale > 1.35f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(
                                state = horizontalScrollState,
                                enabled = !drawMode && zoomScale > 1.02f
                            )
                    ) {
                        LazyColumn(
                            state = pdfScrollListState,
                            userScrollEnabled = !drawMode,
                            contentPadding = PaddingValues(horizontal = if (chromeVisible) 8.dp else 4.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .width(zoomedWidth)
                                .fillMaxHeight()
                                .testTag("pdf_scroll_list")
                        ) {
                            itemsIndexed(virtualPages, key = { _, vp -> vp.virtualIndex }) { _, vPage ->
                                val resTag = if (highResTier) "hi" else "std"
                                val cacheKey = "${vPage.virtualIndex}_${prefs.pdfAutoCropMargins}_${bitmapCacheEpoch}_$resTag"
                                var itemBmp by remember(cacheKey) { mutableStateOf(bitmapCache.get(cacheKey)) }
                                LaunchedEffect(cacheKey, rendererHolder) {
                                    val existing = bitmapCache.get(cacheKey)
                                    if (existing != null) {
                                        itemBmp = existing
                                        return@LaunchedEffect
                                    }
                                    val renderer = rendererHolder?.second ?: return@LaunchedEffect
                                    val targetW = when {
                                        highResTier -> 2048
                                        viewport.isLandscape -> 1440
                                        else -> 1200
                                    }
                                    val rendered = withContext(Dispatchers.IO) {
                                        pdfRenderMutex.withLock {
                                            PdfSmartEngine.renderVirtualPageBitmap(
                                                renderer = renderer,
                                                vPage = vPage,
                                                autoCropMargins = prefs.pdfAutoCropMargins,
                                                targetWidthPx = targetW
                                            )
                                        }
                                    }
                                    if (rendered != null) {
                                        bitmapCache.put(cacheKey, rendered)
                                        itemBmp = rendered
                                    }
                                }

                                val pageAspect = if (itemBmp != null) {
                                    (itemBmp!!.width.toFloat() / itemBmp!!.height.coerceAtLeast(1).toFloat()).coerceIn(0.42f, 2.5f)
                                } else {
                                    vPage.aspectRatio
                                }

                                Card(
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(pageAspect)
                                        .testTag("pdf_scroll_page_${vPage.virtualIndex}")
                                ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    val bmp = itemBmp
                                    if (bmp == null) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                    } else {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "PDF Page ${vPage.label}",
                                            contentScale = ContentScale.Fit,
                                            colorFilter = colorFilter,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    // Ink overlay per physical page in scroll view
                                    val pIdx = vPage.physicalPageIndex
                                    val currentList = remember(pIdx, strokeVersion) {
                                        pageStrokes[pIdx].orEmpty().toList()
                                    }
                                    val vRegion = vPage.region
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(
                                                if (drawMode) {
                                                    Modifier.pointerInput(pIdx, inkColor, vRegion) {
                                                        detectDragGestures(
                                                            onDragStart = { pos ->
                                                                val fx = (pos.x / size.width).coerceIn(0f, 1f)
                                                                val fy = (pos.y / size.height).coerceIn(0f, 1f)
                                                                val mapped = Offset(vRegion.left + fx * vRegion.width(), vRegion.top + fy * vRegion.height())
                                                                activeStrokePoints = listOf(mapped)
                                                            },
                                                            onDrag = { change, _ ->
                                                                change.consume()
                                                                val fx = (change.position.x / size.width).coerceIn(0f, 1f)
                                                                val fy = (change.position.y / size.height).coerceIn(0f, 1f)
                                                                val mapped = Offset(vRegion.left + fx * vRegion.width(), vRegion.top + fy * vRegion.height())
                                                                activeStrokePoints = activeStrokePoints + mapped
                                                            },
                                                            onDragEnd = {
                                                                if (activeStrokePoints.size > 1) {
                                                                    pageStrokes.getOrPut(pIdx) { mutableListOf() }
                                                                        .add(PdfInkStroke(activeStrokePoints, inkColor, 6f))
                                                                    strokeVersion++
                                                                }
                                                                activeStrokePoints = emptyList()
                                                            }
                                                        )
                                                    }
                                                } else Modifier
                                            )
                                    ) {
                                        fun drawStroke(pts: List<Offset>, color: Color, width: Float) {
                                            if (pts.size < 2) return
                                            val path = Path()
                                            val rx = vRegion.left
                                            val ry = vRegion.top
                                            val rw = vRegion.width().coerceAtLeast(0.01f)
                                            val rh = vRegion.height().coerceAtLeast(0.01f)
                                            pts.forEachIndexed { idx, p ->
                                                val x = ((p.x - rx) / rw) * size.width
                                                val y = ((p.y - ry) / rh) * size.height
                                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                            }
                                            drawPath(path, color = color, style = Stroke(width = width, cap = StrokeCap.Round))
                                        }
                                        currentList.forEach { drawStroke(it.points, it.color, it.strokeWidth) }
                                        if (activeStrokePoints.size > 1 && pIdx == activePhysicalPage) {
                                            drawStroke(activeStrokePoints, inkColor, 6f)
                                        }
                                    }

                                    // Text callout notes on this physical page
                                    val notes = remember(pIdx, strokeVersion) {
                                        pageNotes[pIdx].orEmpty().toList()
                                    }
                                    notes.forEachIndexed { idx, note ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(top = (14 + idx * 42).dp, start = 14.dp)
                                        ) {
                                            Text(
                                                text = note.text,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    // Page number corner badge
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp)
                                    ) {
                                        Text(
                                            text = vPage.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }

                    // Reset zoom pill when zoomed
                    if (zoomScale > 1.08f) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .clickable {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                }
                        ) {
                            Text(
                                text = "${String.format(java.util.Locale.US, "%.1fx", zoomScale)} ✕",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Subtle status pill when chrome is hidden
                    if (!chromeVisible && prefs.readerShowMiniStatusBar) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                        ) {
                            Text(
                                text = "${if (isUk) "Стор." else "Pg."} ${activeVPage?.label ?: (currentVirtualIdx + 1)} • ${currentVirtualIdx + 1}/$totalVirtual • $progressPct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            } else {
                // ===== PAGED SMART ADAPTIVE PDF VIEWER =====
                val bmp = renderedBitmap
                if (bmp == null && isRenderingPage) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = if (isUk) "Адаптація сторінок PDF під екран..." else "Adapting PDF pages for your screen...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (bmp != null) {
                    var pagedContainerSize by remember { mutableStateOf(IntSize.Zero) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { pagedContainerSize = it }
                            .padding(if (chromeVisible) 6.dp else 0.dp)
                            .graphicsLayer(
                                scaleX = zoomScale,
                                scaleY = zoomScale,
                                translationX = panOffset.x,
                                translationY = panOffset.y
                            )
                            .then(
                                if (!drawMode) {
                                    Modifier
                                        .pointerInput(currentVirtualIdx, zoomScale, totalVirtual) {
                                            detectTapGestures(
                                                onDoubleTap = {
                                                    if (zoomScale > 1.15f) {
                                                        zoomScale = 1f
                                                        panOffset = Offset.Zero
                                                    } else {
                                                        zoomScale = 2.2f
                                                    }
                                                },
                                                onTap = { tapPos ->
                                                    if (zoomScale <= 1.08f) {
                                                        val frac = tapPos.x / size.width.coerceAtLeast(1)
                                                        when {
                                                            frac < 0.25f && currentVirtualIdx > 0 -> currentVirtualIdx--
                                                            frac > 0.75f && currentVirtualIdx < totalVirtual - 1 -> currentVirtualIdx++
                                                            else -> chromeVisible = !chromeVisible
                                                        }
                                                    } else {
                                                        chromeVisible = !chromeVisible
                                                    }
                                                }
                                            )
                                        }
                                        .pointerInput(currentVirtualIdx, totalVirtual) {
                                            awaitEachGesture {
                                                var swipeDx = 0f
                                                var swipeDy = 0f
                                                var wasPinching = false
                                                do {
                                                    val event = awaitPointerEvent()
                                                    val pressed = event.changes.count { it.pressed }
                                                    if (pressed >= 2) {
                                                        wasPinching = true
                                                        val zoom = event.calculateZoom()
                                                        val pan = event.calculatePan()
                                                        val newZoom = (zoomScale * zoom).coerceIn(1f, 4f)
                                                        zoomScale = newZoom
                                                        val maxX = (pagedContainerSize.width * (newZoom - 1f)) / 2f
                                                        val maxY = (pagedContainerSize.height * (newZoom - 1f)) / 2f
                                                        panOffset = if (newZoom > 1.02f) {
                                                            Offset(
                                                                (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                                (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                                            )
                                                        } else Offset.Zero
                                                        event.changes.forEach { it.consume() }
                                                    } else if (pressed == 1 && !wasPinching) {
                                                        val pan = event.calculatePan()
                                                        if (zoomScale > 1.04f) {
                                                            val maxX = (pagedContainerSize.width * (zoomScale - 1f)) / 2f
                                                            val maxY = (pagedContainerSize.height * (zoomScale - 1f)) / 2f
                                                            panOffset = Offset(
                                                                (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                                (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                                            )
                                                            if (kotlin.math.abs(pan.x) > 0.5f || kotlin.math.abs(pan.y) > 0.5f) {
                                                                event.changes.forEach { it.consume() }
                                                            }
                                                        } else {
                                                            swipeDx += pan.x
                                                            swipeDy += pan.y
                                                        }
                                                    }
                                                } while (event.changes.any { it.pressed })

                                                if (!wasPinching && zoomScale <= 1.04f) {
                                                    if (kotlin.math.abs(swipeDx) > 85f && kotlin.math.abs(swipeDx) > kotlin.math.abs(swipeDy) * 1.25f) {
                                                        if (swipeDx < 0f && currentVirtualIdx < totalVirtual - 1) {
                                                            currentVirtualIdx++
                                                        } else if (swipeDx > 0f && currentVirtualIdx > 0) {
                                                            currentVirtualIdx--
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(modifier = Modifier.aspectRatio(bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f))) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "PDF Page ${activeVPage?.label ?: (currentVirtualIdx + 1)}",
                                contentScale = ContentScale.Fit,
                                colorFilter = colorFilter,
                                modifier = Modifier.fillMaxSize()
                            )

                            // Ink overlay mapped onto the active physical page (with virtual region awareness)
                            val currentList = remember(activePhysicalPage, strokeVersion) {
                                pageStrokes[activePhysicalPage].orEmpty().toList()
                            }
                            val vRegion = activeVPage?.region
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (drawMode) {
                                            Modifier.pointerInput(activePhysicalPage, inkColor, vRegion) {
                                                detectDragGestures(
                                                    onDragStart = { pos ->
                                                        val fx = (pos.x / size.width).coerceIn(0f, 1f)
                                                        val fy = (pos.y / size.height).coerceIn(0f, 1f)
                                                        val mapped = if (vRegion != null) {
                                                            Offset(vRegion.left + fx * vRegion.width(), vRegion.top + fy * vRegion.height())
                                                        } else Offset(fx, fy)
                                                        activeStrokePoints = listOf(mapped)
                                                    },
                                                    onDrag = { change, _ ->
                                                        change.consume()
                                                        val fx = (change.position.x / size.width).coerceIn(0f, 1f)
                                                        val fy = (change.position.y / size.height).coerceIn(0f, 1f)
                                                        val mapped = if (vRegion != null) {
                                                            Offset(vRegion.left + fx * vRegion.width(), vRegion.top + fy * vRegion.height())
                                                        } else Offset(fx, fy)
                                                        activeStrokePoints = activeStrokePoints + mapped
                                                    },
                                                    onDragEnd = {
                                                        if (activeStrokePoints.size > 1) {
                                                            pageStrokes.getOrPut(activePhysicalPage) { mutableListOf() }
                                                                .add(PdfInkStroke(activeStrokePoints, inkColor, 6f))
                                                            strokeVersion++
                                                        }
                                                        activeStrokePoints = emptyList()
                                                    }
                                                )
                                            }
                                        } else Modifier
                                    )
                            ) {
                                fun drawStroke(pts: List<Offset>, color: Color, width: Float) {
                                    if (pts.size < 2) return
                                    val path = Path()
                                    val rx = vRegion?.left ?: 0f
                                    val ry = vRegion?.top ?: 0f
                                    val rw = (vRegion?.width() ?: 1f).coerceAtLeast(0.01f)
                                    val rh = (vRegion?.height() ?: 1f).coerceAtLeast(0.01f)
                                    pts.forEachIndexed { idx, p ->
                                        val x = ((p.x - rx) / rw) * size.width
                                        val y = ((p.y - ry) / rh) * size.height
                                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                    }
                                    drawPath(path, color = color, style = Stroke(width = width, cap = StrokeCap.Round))
                                }
                                currentList.forEach { drawStroke(it.points, it.color, it.strokeWidth) }
                                if (activeStrokePoints.size > 1) drawStroke(activeStrokePoints, inkColor, 6f)
                            }

                            // Text callout notes on this page
                            val notes = remember(activePhysicalPage, strokeVersion) {
                                pageNotes[activePhysicalPage].orEmpty().toList()
                            }
                            notes.forEachIndexed { idx, note ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(top = (14 + idx * 42).dp, start = 14.dp)
                                ) {
                                    Text(
                                        text = note.text,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Subtle status pill when chrome is hidden
                    if (!chromeVisible && prefs.readerShowMiniStatusBar) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                        ) {
                            Text(
                                text = "${if (isUk) "Стор." else "Pg."} ${activeVPage?.label ?: (currentVirtualIdx + 1)} • ${currentVirtualIdx + 1}/$totalVirtual • $progressPct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Helpful spread-detected subtle banner on first view when AUTO split a multi-page PDF
                    if (chromeVisible && layoutMode == PdfLayoutMode.AUTO && hasAutoDetectedSpread && currentVirtualIdx == 0) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                        ) {
                            Text(
                                text = if (isUk) "Виявлено розворот PDF — автоматично поділено під телефон"
                                else "Multi-page PDF spread detected — adapted for mobile",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddNoteDialog) {
        AlertDialog(
            onDismissRequest = { showAddNoteDialog = false },
            title = { Text(strings.pdfTextNote) },
            text = {
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    placeholder = { Text(strings.bookmarkNoteHint) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (noteInput.isNotBlank()) {
                        val existing = pageNotes.getOrPut(activePhysicalPage) { mutableListOf() }
                        val rx = activeVPage?.region?.left ?: 0.08f
                        val ry = activeVPage?.region?.top ?: 0.12f
                        existing.add(
                            PdfTextOverlay(
                                text = noteInput.trim(),
                                xFrac = (rx + 0.05f).coerceIn(0.04f, 0.85f),
                                yFrac = (ry + 0.08f + existing.size * 0.07f).coerceAtMost(0.88f)
                            )
                        )
                        strokeVersion++
                        noteInput = ""
                    }
                    showAddNoteDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showBookmarksSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBookmarksSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.bookmarksTitle, style = MaterialTheme.typography.headlineSmall)
                    if (bookmarks.isNotEmpty()) {
                        TextButton(onClick = { viewModel.exportHighlightsToMarkdown(doc.title, bookmarks) }) {
                            Text(if (isUk) "Експорт .md" else "Export .md")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (bookmarks.isEmpty()) {
                    Text(
                        text = if (isUk) "Поки немає закладок. Натисніть іконку закладки зверху, щоб зберегти сторінку."
                        else "No bookmarks yet. Tap the bookmark icon at the top to save this page.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        jumpToVirtualPage(bm.paragraphIndex)
                                        showBookmarksSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(bm.chapterTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                        if (bm.quoteSnippet.isNotBlank()) {
                                            Text(bm.quoteSnippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    IconButton(onClick = { viewModel.deleteBookmark(bm.id) }) {
                                        Icon(Icons.Filled.Delete, strings.delete, tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFontSheet) {
        TypographyAndThemeSheet(
            prefs = prefs,
            showReaderExtras = true,
            customFonts = customFonts,
            onRequestImportFont = onRequestImportFont,
            onSelectCustomFont = { viewModel.setCustomImportedFontPath(it) },
            onSelectTheme = { viewModel.setThemeMode(it) },
            onSelectFont = {
                viewModel.setCustomImportedFontPath(null)
                viewModel.setReaderFont(it)
            },
            onFontSizeChange = { viewModel.setFontSize(it) },
            onLineHeightChange = { viewModel.setLineHeight(it) },
            onPaddingChange = { viewModel.setHorizontalPadding(it) },
            onJustifyChange = { viewModel.setJustify(it) },
            onDimChange = { viewModel.setDimAlpha(it) },
            onTtsSpeedChange = { viewModel.setTtsSpeed(it) },
            onParagraphIndentChange = { viewModel.setReaderParagraphIndent(it) },
            onParagraphSpacingChange = { viewModel.setReaderParagraphSpacing(it) },
            onBoldTextChange = { viewModel.setReaderBoldText(it) },
            onKeepScreenOnChange = { viewModel.setReaderKeepScreenOn(it) },
            onVolumeKeyNavChange = { viewModel.setReaderVolumeKeyNav(it) },
            onMiniStatusBarChange = { viewModel.setReaderShowMiniStatusBar(it) },
            onDismiss = { showFontSheet = false }
        )
    }

    if (showPageTextSheet) {
        val ocrPageText = ocrReflowCache[activePhysicalPage]?.joinToString("\n\n").orEmpty()
        val nativePageText = pageTexts.getOrNull(activePhysicalPage).orEmpty()
        val displayPageText = ocrPageText.ifBlank { nativePageText }
        val pageLabel = activeVPage?.label ?: "${activePhysicalPage + 1}"

        ModalBottomSheet(
            onDismissRequest = { showPageTextSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUk) "Текст сторінки $pageLabel" else "Page $pageLabel Selectable Text",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (displayPageText.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(displayPageText))
                                viewModel.postMessage(if (isUk) "Текст сторінки скопійовано" else "Page text copied")
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isUk) "Копіювати" else "Copy All", maxLines = 1, softWrap = false)
                        }
                    }
                }

                Text(
                    text = if (isUk) "Утримуйте слово, щоб виділити фрагмент та скопіювати цитату."
                    else "Long-press any word below to select and copy a quote.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (displayPageText.isBlank()) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (isUk) "На цій сторінці немає текстового шару (схоже на скан). Розпізнайте текст через Gemini Lite:"
                                else "No embedded text layer found on this page (likely a scan). Run Gemini Lite OCR:",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                enabled = !isRunningOcrReflow && renderedBitmap != null,
                                onClick = {
                                    val bmp = renderedBitmap ?: return@Button
                                    isRunningOcrReflow = true
                                    scope.launch {
                                        val res = viewModel.extractPdfPageReflowWithGemini(bmp, isUk)
                                        res.onSuccess { text ->
                                            val paras = text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotBlank() }
                                            if (paras.isNotEmpty()) {
                                                ocrReflowCache[activePhysicalPage] = paras
                                            } else {
                                                viewModel.postMessage(if (isUk) "Текст не розпізнано" else "No text detected")
                                            }
                                        }.onFailure { err ->
                                            viewModel.postMessage(err.localizedMessage ?: "OCR failed")
                                        }
                                        isRunningOcrReflow = false
                                    }
                                }
                            ) {
                                if (isRunningOcrReflow) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                } else {
                                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(if (isUk) "Розпізнати текст (OCR)" else "Run Page OCR")
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                SelectionContainer {
                                    Text(
                                        text = displayPageText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        lineHeight = 22.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = quoteBookmarkInput,
                            onValueChange = { quoteBookmarkInput = it },
                            placeholder = {
                                Text(
                                    if (isUk) "Вставте цитату для закладки (або порожньо)" else "Paste quote to bookmark (optional)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val snippet = quoteBookmarkInput.trim().ifBlank { displayPageText.take(180) }
                                viewModel.addBookmark(
                                    docId = doc.id,
                                    chapterTitle = if (isUk) "PDF Стор. $pageLabel" else "PDF Page $pageLabel",
                                    paragraphIndex = currentVirtualIdx,
                                    quoteSnippet = snippet,
                                    noteText = "",
                                    highlightTag = "yellow"
                                )
                                quoteBookmarkInput = ""
                                viewModel.postMessage(if (isUk) "Цитату збережено у закладки" else "Quote saved to bookmarks")
                                showPageTextSheet = false
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isUk) "Цитата" else "Save", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    if (showAiSheet) {
        DocAiModalSheet(
            docId = doc.id,
            docTitle = doc.title,
            plainText = extractedTextForAi,
            isCodeDocument = false,
            preferCloudGemini = prefs.preferCloudGemini,
            aiState = aiState,
            language = prefs.language,
            pdfPageBitmap = renderedBitmap,
            onToggleCloudMode = { viewModel.setPreferCloudGemini(it) },
            onPrepare = { viewModel.prepareDocAi(doc.id, doc.title, extractedTextForAi) },
            onSummarize = { len, cloud -> viewModel.runDocumentSummary(doc.id, doc.title, extractedTextForAi, len, cloud) },
            onAskQuestion = { q, cloud, bmp -> viewModel.askDocumentQuestion(doc.id, doc.title, extractedTextForAi, q, cloud, bmp) },
            onDismiss = { showAiSheet = false }
        )
    }
}
