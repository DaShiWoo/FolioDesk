package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.DocumentEntity
import com.example.data.local.ReadingProgressEntity
import com.example.data.preferences.UserPreferences
import com.example.domain.DocumentFormat
import com.example.engine.BookContent
import com.example.engine.CodeSyntaxEngine
import com.example.engine.DocumentFontManager
import com.example.engine.DocumentFontProfile
import com.example.engine.ReaderBlock
import com.example.engine.ReaderBlockKind
import com.example.ui.components.DocAiModalSheet
import com.example.ui.components.FormatBadge
import com.example.ui.components.HighlightDot
import com.example.ui.components.TypographyAndThemeSheet
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalFolioColors
import com.example.ui.theme.LocalReaderHardwareBridge
import com.example.ui.theme.LocalViewportMetrics
import com.example.ui.theme.VolumeKeyDirection
import com.example.viewmodel.DocAiUiState
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private enum class ShelfFilter { ALL, READING, COMPLETED, FAVORITES }

@Composable
fun ReaderShelfScreen(
    documents: List<DocumentEntity>,
    progressMap: Map<String, ReadingProgressEntity>,
    coverDirProvider: (String) -> File = { File("") },
    onOpenBook: (DocumentEntity) -> Unit,
    onImportBook: () -> Unit
) {
    val strings = LocalAppStrings.current
    val viewport = LocalViewportMetrics.current
    var shelfFilter by remember { mutableStateOf(ShelfFilter.ALL) }
    val isUk = strings.navReader == "Читалка"

    val books = remember(documents, progressMap, shelfFilter) {
        val allCapable = documents.filter { DocumentFormat.fromId(it.formatName).isBookCapable }
        when (shelfFilter) {
            ShelfFilter.ALL -> allCapable
            ShelfFilter.READING -> allCapable.filter { (progressMap[it.id]?.progressPercent ?: 0f) in 0.01f..0.97f }
            ShelfFilter.COMPLETED -> allCapable.filter { (progressMap[it.id]?.progressPercent ?: 0f) > 0.97f }
            ShelfFilter.FAVORITES -> allCapable.filter { it.isFavorite }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(viewport.screenPadding),
        verticalArrangement = Arrangement.spacedBy(viewport.itemSpacing)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.readerTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onImportBook, modifier = Modifier.testTag("shelf_import_book_btn")) {
                    Icon(Icons.Filled.FileOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.importFile, maxLines = 1)
                }
            }
        }

        // Shelf status filter chips (EPUB Reader parity)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chips = listOf(
                    ShelfFilter.ALL to (if (isUk) "Усі книги" else "All Books"),
                    ShelfFilter.READING to (if (isUk) "Читаю зараз" else "Reading"),
                    ShelfFilter.COMPLETED to (if (isUk) "Прочитані" else "Finished"),
                    ShelfFilter.FAVORITES to strings.filterFavorites
                )
                items(chips) { (filter, label) ->
                    FilterChip(
                        selected = shelfFilter == filter,
                        onClick = { shelfFilter = filter },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (books.isEmpty()) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_reader_shelf_1797241651573),
                            contentDescription = strings.readerEmptyTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (viewport.isLandscape) 120.dp else 180.dp)
                                .clip(MaterialTheme.shapes.medium)
                        )
                        Text(strings.readerEmptyTitle, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = strings.readerEmptyHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = onImportBook) {
                            Icon(Icons.Filled.MenuBook, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.importFile)
                        }
                    }
                }
            }
        } else {
            val rows = books.chunked(viewport.gridColumns)
            items(rows) { rowBooks ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(viewport.itemSpacing)
                ) {
                    rowBooks.forEach { book ->
                        val fmt = DocumentFormat.fromId(book.formatName)
                        val prog = progressMap[book.id]?.progressPercent ?: 0f
                        val coverBmp = remember(book.id) {
                            val file = coverDirProvider(book.id)
                            if (file.exists() && file.length() > 0L) {
                                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                            } else null
                        }

                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenBook(book) }
                                .testTag("shelf_book_${book.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (coverBmp != null) {
                                        Image(
                                            bitmap = coverBmp.asImageBitmap(),
                                            contentDescription = book.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(54.dp)
                                                .height(78.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FormatBadge(fmt)
                                            Text(
                                                text = "${(prog * 100).toInt()}%",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Text(
                                            text = book.title.substringBeforeLast('.'),
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (book.snippet.isNotBlank()) {
                                            Text(
                                                text = book.snippet,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { prog },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                                )
                            }
                        }
                    }
                    repeat(viewport.gridColumns - rowBooks.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class, ExperimentalFoundationApi::class)
@Composable
fun UniversalReaderScreen(
    doc: DocumentEntity,
    prefs: UserPreferences,
    aiState: DocAiUiState,
    viewModel: FolioViewModel,
    onRequestImportFont: () -> Unit = {},
    onSwitchToEditor: (() -> Unit)?,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    val folioColors = LocalFolioColors.current
    val viewport = LocalViewportMetrics.current
    val hardwareBridge = LocalReaderHardwareBridge.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isUk = prefs.language == AppLanguage.UK

    var bookContent by remember(doc.id) { mutableStateOf<BookContent?>(null) }
    var docFontProfile by remember(doc.id) { mutableStateOf<DocumentFontProfile?>(null) }
    val customFonts by viewModel.customImportedFonts.collectAsStateWithLifecycle()

    var chromeVisible by remember { mutableStateOf(true) }
    var showFontSheet by remember { mutableStateOf(false) }
    var showTocBookmarksSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var autoScrollActive by remember { mutableStateOf(false) }
    var orientationLockMode by remember { mutableIntStateOf(0) } // 0 = Auto, 1 = Portrait, 2 = Landscape

    // Paragraph action sheet (4-color highlights, notes, copy, share, explain/dictionary, TTS from here)
    var selectedActionBlock by remember { mutableStateOf<ReaderBlock?>(null) }
    var noteInput by remember { mutableStateOf("") }
    var selectedHighlightTag by remember { mutableStateOf("yellow") }

    // Clock string for minimal status footer
    var clockText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clockText = fmt.format(Date())
            delay(30_000L)
        }
    }

    val bookmarks by viewModel.observeBookmarks(doc.id).collectAsStateWithLifecycle(initialValue = emptyList())
    val listState = rememberLazyListState()

    // Resolve active FontFamily: 1) Document embedded/original font (if enabled & detected), 2) Custom imported .ttf/.otf, 3) Bundled font
    val customFontLoaded = remember(prefs.customImportedFontPath, customFonts) {
        DocumentFontManager.loadCustomFontByPath(prefs.customImportedFontPath)
    }
    val activeReadingFontFamily: FontFamily = remember(
        prefs.useDocumentEmbeddedFont,
        prefs.readerFont,
        docFontProfile,
        customFontLoaded
    ) {
        when {
            prefs.useDocumentEmbeddedFont && docFontProfile?.primaryFont != null -> docFontProfile!!.primaryFont!!.fontFamily
            customFontLoaded != null -> customFontLoaded.fontFamily
            else -> prefs.readerFont.fontFamily
        }
    }
    val activeFontBadgeLabel: String = remember(
        prefs.useDocumentEmbeddedFont,
        prefs.readerFont,
        docFontProfile,
        customFontLoaded
    ) {
        when {
            prefs.useDocumentEmbeddedFont && docFontProfile?.primaryFont != null -> docFontProfile!!.primaryFont!!.displayName
            customFontLoaded != null -> customFontLoaded.displayName
            else -> prefs.readerFont.displayName
        }
    }

    // Keep Screen On & Orientation Lock while inside Reader
    DisposableEffect(prefs.readerKeepScreenOn, orientationLockMode) {
        val activity = context.findActivity()
        if (prefs.readerKeepScreenOn) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        activity?.requestedOrientation = when (orientationLockMode) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Hardware Volume Key page turning
    DisposableEffect(prefs.readerVolumeKeyNav) {
        hardwareBridge.captureVolumeKeys = prefs.readerVolumeKeyNav
        onDispose { hardwareBridge.captureVolumeKeys = false }
    }

    // Offline Android Text-to-Speech (Read Aloud)
    var ttsReady by remember { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val targetLocale = if (prefs.language == AppLanguage.UK) Locale("uk", "UA") else Locale.US
                engine?.language = targetLocale
                ttsReady = true
            }
        }
        ttsEngine = engine
        onDispose {
            engine.stop()
            engine.shutdown()
        }
    }

    fun speakFromIndex(startIndex: Int) {
        val engine = ttsEngine ?: return
        val blocks = bookContent?.blocks.orEmpty()
        if (!ttsReady || blocks.isEmpty()) return
        engine.setSpeechRate(prefs.ttsSpeed)
        val toSpeak = blocks.drop(startIndex.coerceAtLeast(0)).take(16).joinToString(". ") { it.text }.take(3800)
        engine.speak(toSpeak, TextToSpeech.QUEUE_FLUSH, null, "folio_tts")
        isSpeaking = true
    }

    // Load Book Content + Embedded Document Fonts + Restore exact scroll position
    LaunchedEffect(doc.id) {
        val loaded = viewModel.repository.loadBookContent(doc)
        bookContent = loaded
        docFontProfile = viewModel.repository.loadDocumentFontProfile(doc)
        val saved = viewModel.repository.getReadingProgress(doc.id)
        if (saved != null && saved.paragraphIndex in loaded.blocks.indices) {
            listState.scrollToItem(saved.paragraphIndex, saved.scrollOffsetPx)
        }
    }

    // Persist smooth scroll position automatically on scroll idle
    LaunchedEffect(listState, bookContent) {
        val content = bookContent ?: return@LaunchedEffect
        val total = content.blocks.size.coerceAtLeast(1)
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .debounce(500L)
            .collect { (idx, offset) ->
                val blk = content.blocks.getOrNull(idx)
                val pct = (idx.toFloat() / (total - 1).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                viewModel.saveReadingProgress(
                    docId = doc.id,
                    chapterIndex = blk?.chapterIndex ?: 0,
                    paragraphIndex = idx,
                    scrollOffsetPx = offset,
                    progressPercent = pct
                )
            }
    }

    // Paged / Volume-Key step helper
    val useTwoColumn = viewport.isLandscape && prefs.readerTwoColumnLandscape
    fun stepPage(forward: Boolean, viewportHeightPx: Float) {
        scope.launch {
            val delta = (viewportHeightPx * 0.84f).coerceAtLeast(360f)
            if (prefs.readerPagedMode) {
                val currentIdx = listState.firstVisibleItemIndex
                val total = (bookContent?.blocks?.size ?: 1)
                val jump = if (useTwoColumn) 4 else 3
                val target = if (forward) (currentIdx + jump).coerceAtMost(total - 1) else (currentIdx - jump).coerceAtLeast(0)
                listState.animateScrollToItem(target)
            } else {
                listState.scrollBy(if (forward) delta else -delta)
            }
        }
    }

    // Hands-free Auto-Scroll loop (EPUB Reader parity)
    LaunchedEffect(autoScrollActive, prefs.readerAutoScrollSpeed) {
        if (!autoScrollActive) return@LaunchedEffect
        var lastNanos = 0L
        while (autoScrollActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    val pxPerSec = 52f * prefs.readerAutoScrollSpeed
                    listState.dispatchRawDelta(pxPerSec * dtSec)
                }
                lastNanos = frameNanos
            }
        }
    }

    val currentProgress by remember(bookContent) {
        derivedStateOf {
            val total = (bookContent?.blocks?.size ?: 1).coerceAtLeast(1)
            if (total <= 1) 1f else (listState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()).coerceIn(0f, 1f)
        }
    }

    val currentChapterTitle by remember(bookContent) {
        derivedStateOf {
            bookContent?.blocks?.getOrNull(listState.firstVisibleItemIndex)?.chapterTitle
                ?: bookContent?.title
                ?: doc.title
        }
    }

    val remainingMinutes by remember(bookContent) {
        derivedStateOf {
            val totalWords = bookContent?.totalWords ?: 0
            val leftWords = (totalWords * (1f - currentProgress)).toInt().coerceAtLeast(0)
            ceil(leftWords / 210.0).toInt().coerceAtLeast(if (leftWords > 20) 1 else 0)
        }
    }

    val bookmarkByParagraph = remember(bookmarks) {
        bookmarks.associateBy { it.paragraphIndex }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val screenHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(600f)

        // Listen to hardware volume key page turns
        LaunchedEffect(prefs.readerVolumeKeyNav, screenHeightPx) {
            if (!prefs.readerVolumeKeyNav) return@LaunchedEffect
            hardwareBridge.volumeEvents.collect { dir ->
                stepPage(forward = dir == VolumeKeyDirection.NEXT_PAGE, viewportHeightPx = screenHeightPx)
            }
        }

        val content = bookContent
        if (content != null) {
            val contentModifier = Modifier
                .fillMaxSize()
                .pointerInput(prefs.readerPagedMode, screenHeightPx) {
                    detectTapGestures { offset ->
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        if (prefs.readerPagedMode) {
                            when {
                                offset.x < width * 0.26f -> stepPage(forward = false, viewportHeightPx = screenHeightPx)
                                offset.x > width * 0.74f -> stepPage(forward = true, viewportHeightPx = screenHeightPx)
                                else -> chromeVisible = !chromeVisible
                            }
                        } else {
                            chromeVisible = !chromeVisible
                        }
                    }
                }
                .testTag("universal_reader_list")

            val blockRows: List<List<ReaderBlock>> = remember(content.blocks, useTwoColumn) {
                if (!useTwoColumn) content.blocks.map { listOf(it) }
                else {
                    val grouped = mutableListOf<List<ReaderBlock>>()
                    var i = 0
                    while (i < content.blocks.size) {
                        val b = content.blocks[i]
                        if (b.kind in setOf(ReaderBlockKind.CHAPTER_TITLE, ReaderBlockKind.CODE, ReaderBlockKind.DIVIDER)) {
                            grouped.add(listOf(b))
                            i++
                        } else {
                            val next = content.blocks.getOrNull(i + 1)
                            if (next != null && next.kind == ReaderBlockKind.PARAGRAPH) {
                                grouped.add(listOf(b, next))
                                i += 2
                            } else {
                                grouped.add(listOf(b))
                                i++
                            }
                        }
                    }
                    grouped
                }
            }

            LazyColumn(
                state = listState,
                modifier = contentModifier,
                contentPadding = PaddingValues(
                    start = prefs.horizontalPaddingDp.dp,
                    end = prefs.horizontalPaddingDp.dp,
                    top = 84.dp,
                    bottom = 128.dp
                ),
                verticalArrangement = Arrangement.spacedBy(prefs.readerParagraphSpacingDp.dp)
            ) {
                itemsIndexed(blockRows, key = { rowIdx, row -> "${rowIdx}_${row.first().index}" }) { _, rowBlocks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        rowBlocks.forEach { block ->
                            val bm = bookmarkByParagraph[block.index]
                            val highlightBg = when (bm?.highlightTag) {
                                "yellow" -> folioColors.highlightYellow.copy(alpha = 0.34f)
                                "mint" -> folioColors.highlightMint.copy(alpha = 0.36f)
                                "rose" -> folioColors.highlightRose.copy(alpha = 0.34f)
                                "sky" -> Color(0xFF90CAF9).copy(alpha = 0.32f)
                                else -> Color.Transparent
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(highlightBg)
                                    .combinedClickable(
                                        onClick = { chromeVisible = !chromeVisible },
                                        onLongClick = {
                                            selectedActionBlock = block
                                            noteInput = bm?.noteText.orEmpty()
                                            selectedHighlightTag = bm?.highlightTag ?: "yellow"
                                        }
                                    )
                                    .padding(
                                        horizontal = if (bm != null) 8.dp else 0.dp,
                                        vertical = if (bm != null) 4.dp else 0.dp
                                    )
                            ) {
                                ReaderBlockContent(
                                    block = block,
                                    prefs = prefs,
                                    readingFont = activeReadingFontFamily,
                                    folioColors = folioColors
                                )
                                if (bm != null) {
                                    Icon(
                                        imageVector = Icons.Filled.Bookmark,
                                        contentDescription = strings.bookmarksTitle,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.align(Alignment.TopEnd).size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Unobtrusive Mini Status Footer Bar (always visible in distraction-free mode when enabled)
        if (prefs.readerShowMiniStatusBar && !chromeVisible && content != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.90f))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = currentChapterTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${(currentProgress * 100).toInt()}% • ~${remainingMinutes} ${if (isUk) "хв" else "min"} • $clockText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Brightness Dimmer Overlay for night reading comfort
        if (prefs.readerDimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = prefs.readerDimAlpha))
            )
        }

        // Top Floating Reader Bar
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f)
                ),
                navigationIcon = {
                    IconButton(onClick = { autoScrollActive = false; ttsEngine?.stop(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.cancel)
                    }
                },
                title = {
                    Column {
                        Text(
                            text = bookContent?.title ?: doc.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$currentChapterTitle • $activeFontBadgeLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (onSwitchToEditor != null) {
                        IconButton(onClick = onSwitchToEditor) {
                            Icon(Icons.Filled.Edit, strings.openInEditor)
                        }
                    }
                    IconButton(onClick = { showTocBookmarksSheet = true }, modifier = Modifier.testTag("reader_toc_btn")) {
                        Icon(Icons.AutoMirrored.Filled.List, strings.tocTitle)
                    }
                    IconButton(onClick = { showAiSheet = true }, modifier = Modifier.testTag("reader_ai_btn")) {
                        Icon(Icons.Filled.AutoAwesome, strings.docAiTab, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }

        // Bottom Floating Reader Scrubber & EPUB Reader Controls
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.97f),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    // Auto-Scroll live speed strip when active
                    if (autoScrollActive) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isUk) "Автоскрол ${String.format(Locale.US, "%.1fx", prefs.readerAutoScrollSpeed)}"
                                else "Auto-Scroll ${String.format(Locale.US, "%.1fx", prefs.readerAutoScrollSpeed)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Slider(
                                value = prefs.readerAutoScrollSpeed,
                                onValueChange = { viewModel.setReaderAutoScrollSpeed(it) },
                                valueRange = 0.3f..3.0f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { stepPage(forward = false, viewportHeightPx = screenHeightPx) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, "Prev")
                        }
                        Text(
                            text = "${(currentProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Slider(
                            value = currentProgress,
                            onValueChange = { pct ->
                                val total = bookContent?.blocks?.size ?: return@Slider
                                val target = (pct * (total - 1)).toInt().coerceIn(0, (total - 1).coerceAtLeast(0))
                                scope.launch { listState.scrollToItem(target) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "~${remainingMinutes}${if (isUk) "хв" else "m"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = { stepPage(forward = true, viewportHeightPx = screenHeightPx) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, "Next")
                        }
                    }

                    // Quick Scroll vs Paged Mode Pill Strip
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            FilterChip(
                                selected = !prefs.readerPagedMode,
                                onClick = {
                                    val nextPaged = !prefs.readerPagedMode
                                    viewModel.setReaderPagedMode(nextPaged)
                                    viewModel.postMessage(
                                        if (!nextPaged) (if (isUk) "Режим: Прокрутка" else "Mode: Scroll")
                                        else (if (isUk) "Режим: Посторінково" else "Mode: Paged")
                                    )
                                },
                                label = {
                                    Text(
                                        if (!prefs.readerPagedMode) (if (isUk) "Прокрутка" else "Scroll")
                                        else (if (isUk) "Посторінково" else "Paged"),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (!prefs.readerPagedMode) Icons.Filled.ViewAgenda else Icons.Filled.MenuBook,
                                        null,
                                        Modifier.size(15.dp)
                                    )
                                },
                                modifier = Modifier.testTag("reader_scroll_mode_toggle")
                            )
                        }
                        item {
                            FilterChip(
                                selected = autoScrollActive,
                                onClick = { autoScrollActive = !autoScrollActive },
                                label = {
                                    Text(
                                        if (isUk) "Автоскрол" else "Auto-Scroll",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (autoScrollActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        null,
                                        Modifier.size(15.dp)
                                    )
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Quick Bookmark / Highlight current visible block
                        IconButton(
                            onClick = {
                                val blk = bookContent?.blocks?.getOrNull(listState.firstVisibleItemIndex)
                                if (blk != null) {
                                    selectedActionBlock = blk
                                    noteInput = ""
                                    selectedHighlightTag = "yellow"
                                }
                            },
                            modifier = Modifier.testTag("reader_add_bookmark_btn")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, strings.addBookmark)
                        }

                        // Hands-free Auto-Scroll toggle
                        IconButton(
                            onClick = { autoScrollActive = !autoScrollActive },
                            modifier = Modifier.testTag("reader_autoscroll_btn")
                        ) {
                            Icon(
                                imageVector = if (autoScrollActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isUk) "Автопрокрутка" else "Auto-Scroll",
                                tint = if (autoScrollActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Offline Read Aloud (TTS)
                        IconButton(
                            onClick = {
                                val engine = ttsEngine
                                if (engine != null && ttsReady) {
                                    if (isSpeaking) {
                                        engine.stop()
                                        isSpeaking = false
                                    } else {
                                        speakFromIndex(listState.firstVisibleItemIndex)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("reader_tts_btn")
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.Filled.RecordVoiceOver,
                                contentDescription = if (isSpeaking) strings.stopReading else strings.readAloud,
                                tint = if (isSpeaking) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Orientation Lock cycle (Auto -> Portrait -> Landscape)
                        IconButton(
                            onClick = {
                                orientationLockMode = (orientationLockMode + 1) % 3
                                val msg = when (orientationLockMode) {
                                    1 -> if (isUk) "Орієнтація: Портрет" else "Orientation: Portrait"
                                    2 -> if (isUk) "Орієнтація: Альбом" else "Orientation: Landscape"
                                    else -> if (isUk) "Орієнтація: Авто" else "Orientation: Auto"
                                }
                                viewModel.postMessage(msg)
                            },
                            modifier = Modifier.testTag("reader_orientation_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenRotation,
                                contentDescription = "Orientation",
                                tint = if (orientationLockMode != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Fonts, Document Original Font, & Reader Settings
                        IconButton(onClick = { showFontSheet = true }, modifier = Modifier.testTag("reader_font_btn")) {
                            Icon(Icons.Filled.FontDownload, strings.fontAndStyles)
                        }
                    }
                }
            }
        }
    }

    // 4-Color Highlight, Note, Copy, Share, Dictionary/Explain, & TTS Paragraph Action Sheet
    selectedActionBlock?.let { blk ->
        ModalBottomSheet(
            onDismissRequest = { selectedActionBlock = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isUk) "Дії з абзацом і маркером" else "Highlight & Passage Actions",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = blk.text.take(180),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                // 4-Color Highlight picker
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUk) "Колір:" else "Color:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    HighlightDot(folioColors.highlightYellow, selectedHighlightTag == "yellow", "Yellow") { selectedHighlightTag = "yellow" }
                    HighlightDot(folioColors.highlightMint, selectedHighlightTag == "mint", "Mint") { selectedHighlightTag = "mint" }
                    HighlightDot(folioColors.highlightRose, selectedHighlightTag == "rose", "Rose") { selectedHighlightTag = "rose" }
                    HighlightDot(Color(0xFF90CAF9), selectedHighlightTag == "sky", "Sky") { selectedHighlightTag = "sky" }
                }

                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    placeholder = { Text(strings.bookmarkNoteHint) },
                    modifier = Modifier.fillMaxWidth()
                )

                // Quick action chips: Copy, Share Quote, TTS from here, AI Explain
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                clipboard.setText(AnnotatedString(blk.text))
                                viewModel.postMessage(strings.copied)
                                selectedActionBlock = null
                            },
                            label = { Text(strings.copy) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                val title = bookContent?.title ?: doc.title
                                val shareBody = "«${blk.text}»\n— $title"
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareBody)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, strings.export))
                                selectedActionBlock = null
                            },
                            label = { Text(if (isUk) "Поділитися" else "Share") },
                            leadingIcon = { Icon(Icons.Filled.Share, null, Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                speakFromIndex(blk.index)
                                selectedActionBlock = null
                            },
                            label = { Text(if (isUk) "Читати звідси" else "Read from here") },
                            leadingIcon = { Icon(Icons.Filled.RecordVoiceOver, null, Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                val q = if (isUk) "Поясни простими словами цей фрагмент і ключові терміни: ${blk.text.take(400)}"
                                else "Explain this passage and key terms simply: ${blk.text.take(400)}"
                                viewModel.askDocumentQuestion(
                                    docId = doc.id,
                                    title = bookContent?.title ?: doc.title,
                                    plainText = blk.text,
                                    question = q,
                                    useCloudGemini = prefs.preferCloudGemini
                                )
                                selectedActionBlock = null
                                showAiSheet = true
                            },
                            label = { Text(if (isUk) "Словник / Пояснити" else "Define / Explain") },
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp)) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { selectedActionBlock = null }) { Text(strings.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        viewModel.addBookmark(
                            docId = doc.id,
                            chapterTitle = blk.chapterTitle,
                            paragraphIndex = blk.index,
                            quoteSnippet = blk.text,
                            noteText = noteInput,
                            highlightTag = selectedHighlightTag
                        )
                        viewModel.postMessage(strings.saved)
                        selectedActionBlock = null
                    }) {
                        Text(if (isUk) "Зберегти закладку" else "Save Highlight")
                    }
                }
            }
        }
    }

    // TOC + Bookmarks/Highlights (+ Export to MD) + Full-Text Search Sheet
    if (showTocBookmarksSheet && bookContent != null) {
        var sheetTab by remember { mutableIntStateOf(0) }
        var searchInBook by remember { mutableStateOf("") }
        val content = bookContent!!

        ModalBottomSheet(
            onDismissRequest = { showTocBookmarksSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TabRow(selectedTabIndex = sheetTab, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab(selected = sheetTab == 0, onClick = { sheetTab = 0 }, text = { Text(strings.tocTitle) })
                    Tab(selected = sheetTab == 1, onClick = { sheetTab = 1 }, text = { Text("${strings.bookmarksTitle} (${bookmarks.size})") })
                    Tab(selected = sheetTab == 2, onClick = { sheetTab = 2 }, text = { Icon(Icons.Filled.Search, strings.findPlaceholder) })
                }

                when (sheetTab) {
                    0 -> LazyColumn(modifier = Modifier.height(340.dp)) {
                        items(content.chapters) { ch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showTocBookmarksSheet = false
                                        scope.launch { listState.animateScrollToItem(ch.startBlockIndex) }
                                    }
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(ch.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("#${ch.startBlockIndex + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                    1 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (bookmarks.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.exportHighlightsToMarkdown(content.title, bookmarks)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Share, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isUk) "Експортувати всі цитати у Markdown (.md)" else "Export All Highlights to Markdown (.md)")
                            }
                        }
                        LazyColumn(modifier = Modifier.height(310.dp)) {
                            items(bookmarks, key = { it.id }) { bm ->
                                val tagColor = when (bm.highlightTag) {
                                    "mint" -> folioColors.highlightMint
                                    "rose" -> folioColors.highlightRose
                                    "sky" -> Color(0xFF90CAF9)
                                    else -> folioColors.highlightYellow
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showTocBookmarksSheet = false
                                            scope.launch { listState.animateScrollToItem(bm.paragraphIndex.coerceIn(0, content.blocks.lastIndex)) }
                                        }
                                        .padding(vertical = 10.dp, horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(44.dp)
                                            .clip(CircleShape)
                                            .background(tagColor)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(bm.chapterTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        Text(bm.quoteSnippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (bm.noteText.isNotBlank()) {
                                            Text(bm.noteText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                        }
                                    }
                                    IconButton(onClick = { viewModel.deleteBookmark(bm.id) }) {
                                        Icon(Icons.Filled.Delete, strings.delete, tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                    2 -> {
                        OutlinedTextField(
                            value = searchInBook,
                            onValueChange = { searchInBook = it },
                            placeholder = { Text(strings.findPlaceholder) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        val hits = remember(searchInBook, content) {
                            if (searchInBook.length < 2) emptyList()
                            else content.blocks.filter { it.text.contains(searchInBook, ignoreCase = true) }.take(40)
                        }
                        LazyColumn(modifier = Modifier.height(280.dp)) {
                            items(hits) { blk ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showTocBookmarksSheet = false
                                            scope.launch { listState.animateScrollToItem(blk.index) }
                                        }
                                        .padding(vertical = 10.dp, horizontal = 6.dp)
                                ) {
                                    Text("${blk.chapterTitle} • #${blk.index + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(blk.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
            documentFontProfile = docFontProfile,
            customFonts = customFonts,
            onRequestImportFont = onRequestImportFont,
            onToggleUseDocumentFont = { viewModel.setUseDocumentEmbeddedFont(it) },
            onSelectCustomFont = { viewModel.setCustomImportedFontPath(it) },
            onSelectTheme = { viewModel.setThemeMode(it) },
            onSelectFont = { viewModel.setReaderFont(it) },
            onFontSizeChange = { viewModel.setFontSize(it) },
            onLineHeightChange = { viewModel.setLineHeight(it) },
            onPaddingChange = { viewModel.setHorizontalPadding(it) },
            onJustifyChange = { viewModel.setJustify(it) },
            onDimChange = { viewModel.setDimAlpha(it) },
            onTtsSpeedChange = { viewModel.setTtsSpeed(it) },
            onPagedModeChange = { viewModel.setReaderPagedMode(it) },
            onParagraphIndentChange = { viewModel.setReaderParagraphIndent(it) },
            onParagraphSpacingChange = { viewModel.setReaderParagraphSpacing(it) },
            onBoldTextChange = { viewModel.setReaderBoldText(it) },
            onTwoColumnChange = { viewModel.setReaderTwoColumnLandscape(it) },
            onKeepScreenOnChange = { viewModel.setReaderKeepScreenOn(it) },
            onVolumeKeyNavChange = { viewModel.setReaderVolumeKeyNav(it) },
            onMiniStatusBarChange = { viewModel.setReaderShowMiniStatusBar(it) },
            onDismiss = { showFontSheet = false }
        )
    }

    if (showAiSheet && bookContent != null) {
        val plainText = remember(bookContent) { bookContent!!.plainText }
        DocAiModalSheet(
            docId = doc.id,
            docTitle = bookContent!!.title,
            plainText = plainText,
            isCodeDocument = false,
            preferCloudGemini = prefs.preferCloudGemini,
            aiState = aiState,
            language = prefs.language,
            onToggleCloudMode = { viewModel.setPreferCloudGemini(it) },
            onPrepare = { viewModel.prepareDocAi(doc.id, bookContent!!.title, plainText) },
            onSummarize = { len, cloud -> viewModel.runDocumentSummary(doc.id, bookContent!!.title, plainText, len, cloud) },
            onAskQuestion = { q, cloud, _ -> viewModel.askDocumentQuestion(doc.id, bookContent!!.title, plainText, q, cloud) },
            onJumpToParagraph = { paraIdx ->
                val target = paraIdx.coerceIn(0, (bookContent!!.blocks.lastIndex).coerceAtLeast(0))
                scope.launch { listState.animateScrollToItem(target) }
            },
            onDismiss = { showAiSheet = false }
        )
    }
}

@Composable
private fun ReaderBlockContent(
    block: ReaderBlock,
    prefs: UserPreferences,
    readingFont: FontFamily,
    folioColors: com.example.ui.theme.FolioExtendedColors
) {
    val textAlign = if (prefs.textAlignJustify && block.kind == ReaderBlockKind.PARAGRAPH) {
        TextAlign.Justify
    } else TextAlign.Start
    val bodyWeight = if (prefs.readerBoldText) FontWeight.Medium else FontWeight.Normal

    when (block.kind) {
        ReaderBlockKind.CHAPTER_TITLE -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = block.text,
                    fontFamily = readingFont,
                    fontSize = (prefs.fontSizeSp * 1.48f).sp,
                    lineHeight = (prefs.fontSizeSp * 1.85f).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        ReaderBlockKind.HEADING -> {
            Text(
                text = block.text,
                fontFamily = readingFont,
                fontSize = (prefs.fontSizeSp * 1.24f).sp,
                lineHeight = (prefs.fontSizeSp * 1.55f).sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        ReaderBlockKind.QUOTE, ReaderBlockKind.EPIGRAPH -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(12.dp)
            ) {
                Box(Modifier.width(3.dp).height(34.dp).background(MaterialTheme.colorScheme.secondary))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = block.text,
                    fontFamily = readingFont,
                    fontStyle = FontStyle.Italic,
                    fontWeight = bodyWeight,
                    fontSize = (prefs.fontSizeSp * 0.95f).sp,
                    lineHeight = (prefs.fontSizeSp * prefs.lineHeightMultiplier).sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        ReaderBlockKind.CODE -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = folioColors.syntax.codeBackground,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = CodeSyntaxEngine.highlight(block.text, block.codeLanguage, folioColors.syntax),
                    fontFamily = prefs.codeFont.fontFamily,
                    fontSize = (prefs.fontSizeSp * 0.84f).sp,
                    lineHeight = (prefs.fontSizeSp * 1.25f).sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        ReaderBlockKind.DIVIDER -> {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text("•  •  •", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ReaderBlockKind.PARAGRAPH -> {
            val formatted = if (prefs.readerParagraphIndent && block.text.length > 36 && !block.text.startsWith("•") && !block.text.startsWith("☑") && !block.text.startsWith("☐")) {
                "\u2003\u2003${block.text}"
            } else {
                block.text
            }
            Text(
                text = formatted,
                fontFamily = readingFont,
                fontWeight = bodyWeight,
                fontSize = prefs.fontSizeSp.sp,
                lineHeight = (prefs.fontSizeSp * prefs.lineHeightMultiplier).sp,
                textAlign = textAlign,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
