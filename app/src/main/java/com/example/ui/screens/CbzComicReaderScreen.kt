package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.DocumentEntity
import com.example.data.preferences.UserPreferences
import com.example.engine.LegacyAndArchiveFormatEngine
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalReaderHardwareBridge
import com.example.ui.theme.VolumeKeyDirection
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Dedicated Offline Comic & Graphic Book Archive Reader (.cbz):
 * - Extracts and sorts pages cleanly in private cache with downsampled bitmap decoding.
 * - Supports pinch-zoom, double-tap zoom, tap zones, LTR/RTL (Manga) toggle, volume keys,
 *   eye comfort filters, Room bookmarks, and reading progress persistence.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CbzComicReaderScreen(
    doc: DocumentEntity,
    prefs: UserPreferences,
    viewModel: FolioViewModel,
    onExportRequest: (ext: String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    val hardwareBridge = LocalReaderHardwareBridge.current
    val isUk = prefs.language == AppLanguage.UK

    var pageFiles by remember(doc.id) { mutableStateOf<List<File>>(emptyList()) }
    var isLoadingArchive by remember(doc.id) { mutableStateOf(true) }
    var currentPageIdx by remember(doc.id) { mutableIntStateOf(0) }
    var currentBitmap by remember(doc.id) { mutableStateOf<Bitmap?>(null) }
    var chromeVisible by remember { mutableStateOf(true) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var rtlMangaMode by remember { mutableStateOf(false) }
    var eyeFilterMode by remember { mutableIntStateOf(0) }
    var showBookmarksSheet by remember { mutableStateOf(false) }

    val bookmarks by remember(doc.id) { viewModel.observeBookmarks(doc.id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    // Volume-key page navigation
    DisposableEffect(prefs.readerVolumeKeyNav) {
        hardwareBridge.captureVolumeKeys = prefs.readerVolumeKeyNav
        onDispose { hardwareBridge.captureVolumeKeys = false }
    }

    LaunchedEffect(prefs.readerVolumeKeyNav, pageFiles.size) {
        if (!prefs.readerVolumeKeyNav) return@LaunchedEffect
        hardwareBridge.volumeEvents.collect { dir ->
            when (dir) {
                VolumeKeyDirection.NEXT_PAGE -> if (currentPageIdx < pageFiles.lastIndex) currentPageIdx++
                VolumeKeyDirection.PREV_PAGE -> if (currentPageIdx > 0) currentPageIdx--
            }
        }
    }

    // Extract CBZ archive & restore saved reading progress
    LaunchedEffect(doc.id) {
        isLoadingArchive = true
        val extracted = withContext(Dispatchers.IO) {
            LegacyAndArchiveFormatEngine.extractCbzPages(
                cbzFile = File(doc.localPath),
                targetDir = viewModel.repository.getCbzCacheDir(doc.id)
            )
        }
        pageFiles = extracted
        val saved = viewModel.repository.getReadingProgress(doc.id)
        if (saved != null && extracted.isNotEmpty()) {
            currentPageIdx = saved.paragraphIndex.coerceIn(0, extracted.lastIndex)
        }
        isLoadingArchive = false
    }

    // Decode current page image safely
    LaunchedEffect(pageFiles, currentPageIdx) {
        val pageFile = pageFiles.getOrNull(currentPageIdx)
        currentBitmap = if (pageFile != null && pageFile.exists()) {
            withContext(Dispatchers.IO) { decodeSampledComicPage(pageFile, maxDim = 2048) }
        } else null
        zoomScale = 1f
        panOffset = Offset.Zero
    }

    // Persist reading progress
    LaunchedEffect(currentPageIdx, pageFiles.size) {
        if (pageFiles.isNotEmpty()) {
            val pct = (currentPageIdx + 1).toFloat() / pageFiles.size.toFloat()
            viewModel.saveReadingProgress(
                docId = doc.id,
                chapterIndex = 0,
                paragraphIndex = currentPageIdx,
                scrollOffsetPx = 0,
                progressPercent = pct
            )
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

    val totalPages = pageFiles.size.coerceAtLeast(1)
    val progressPct = (((currentPageIdx + 1).toFloat() / totalPages) * 100f).roundToInt().coerceIn(0, 100)

    Scaffold(
        topBar = {
            AnimatedVisibility(visible = chromeVisible, enter = fadeIn(), exit = fadeOut()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.cancel) }
                    },
                    title = {
                        Column {
                            Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${if (isUk) "Стор." else "Page"} ${currentPageIdx + 1} / $totalPages ($progressPct%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val pg = currentPageIdx + 1
                                viewModel.addBookmark(
                                    docId = doc.id,
                                    chapterTitle = if (isUk) "CBZ Стор. $pg" else "CBZ Page $pg",
                                    paragraphIndex = currentPageIdx,
                                    quoteSnippet = if (isUk) "Сторінка $pg з $totalPages" else "Page $pg of $totalPages",
                                    noteText = "",
                                    highlightTag = "yellow"
                                )
                                viewModel.postMessage(if (isUk) "Закладку додано (Стор. $pg)" else "Bookmarked (Page $pg)")
                            },
                            modifier = Modifier.testTag("cbz_quick_bookmark_btn")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, if (isUk) "Закладка" else "Bookmark")
                        }
                        IconButton(onClick = { showBookmarksSheet = true }) {
                            Icon(Icons.Filled.Bookmark, strings.bookmarksTitle)
                        }
                        IconButton(onClick = { onExportRequest("cbz") }) {
                            Icon(Icons.Filled.Share, strings.export)
                        }
                    }
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(visible = chromeVisible, enter = fadeIn(), exit = fadeOut()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        if (pageFiles.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("${currentPageIdx + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Slider(
                                    value = currentPageIdx.toFloat(),
                                    onValueChange = { currentPageIdx = it.roundToInt().coerceIn(0, pageFiles.lastIndex) },
                                    valueRange = 0f..pageFiles.lastIndex.coerceAtLeast(1).toFloat(),
                                    modifier = Modifier.weight(1f)
                                )
                                Text("$progressPct%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                enabled = currentPageIdx > 0,
                                onClick = { currentPageIdx-- }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, "Prev")
                            }

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                item {
                                    FilterChip(
                                        selected = rtlMangaMode,
                                        onClick = { rtlMangaMode = !rtlMangaMode },
                                        label = {
                                            Text(
                                                if (rtlMangaMode) (if (isUk) "Манґа (П→Л)" else "Manga RTL")
                                                else (if (isUk) "Комікс (Л→П)" else "Comic LTR"),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Filled.SwapHoriz, null, Modifier.size(15.dp)) },
                                        modifier = Modifier.testTag("cbz_direction_chip")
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
                            }

                            IconButton(
                                enabled = currentPageIdx < pageFiles.lastIndex,
                                onClick = { currentPageIdx++ }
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
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoadingArchive -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = if (isUk) "Відкриття коміксу CBZ..." else "Opening CBZ archive...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                pageFiles.isEmpty() -> {
                    Text(
                        text = if (isUk) "В архіві CBZ не знайдено сторінок-зображень."
                        else "No image pages found inside this CBZ archive.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
                else -> {
                    val bmp = currentBitmap
                    if (bmp != null) {
                        var containerSize by remember { mutableStateOf(IntSize.Zero) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { containerSize = it }
                                .graphicsLayer(
                                    scaleX = zoomScale,
                                    scaleY = zoomScale,
                                    translationX = panOffset.x,
                                    translationY = panOffset.y
                                )
                                .pointerInput(currentPageIdx, zoomScale, pageFiles.size, rtlMangaMode) {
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
                                                val leftNext = rtlMangaMode
                                                when {
                                                    frac < 0.25f -> {
                                                        if (leftNext && currentPageIdx < pageFiles.lastIndex) currentPageIdx++
                                                        else if (!leftNext && currentPageIdx > 0) currentPageIdx--
                                                    }
                                                    frac > 0.75f -> {
                                                        if (leftNext && currentPageIdx > 0) currentPageIdx--
                                                        else if (!leftNext && currentPageIdx < pageFiles.lastIndex) currentPageIdx++
                                                    }
                                                    else -> chromeVisible = !chromeVisible
                                                }
                                            } else {
                                                chromeVisible = !chromeVisible
                                            }
                                        }
                                    )
                                }
                                .pointerInput(currentPageIdx, pageFiles.size, rtlMangaMode) {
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
                                                val nextZoom = (zoomScale * zoom).coerceIn(1f, 4f)
                                                zoomScale = nextZoom
                                                val maxX = (containerSize.width * (nextZoom - 1f)) / 2f
                                                val maxY = (containerSize.height * (nextZoom - 1f)) / 2f
                                                panOffset = if (nextZoom > 1.02f) {
                                                    Offset(
                                                        (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                        (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                                    )
                                                } else Offset.Zero
                                                event.changes.forEach { it.consume() }
                                            } else if (pressed == 1 && !wasPinching) {
                                                val pan = event.calculatePan()
                                                if (zoomScale > 1.04f) {
                                                    val maxX = (containerSize.width * (zoomScale - 1f)) / 2f
                                                    val maxY = (containerSize.height * (zoomScale - 1f)) / 2f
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
                                                val goNext = if (rtlMangaMode) swipeDx > 0f else swipeDx < 0f
                                                if (goNext && currentPageIdx < pageFiles.lastIndex) {
                                                    currentPageIdx++
                                                } else if (!goNext && currentPageIdx > 0) {
                                                    currentPageIdx--
                                                }
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "CBZ Page ${currentPageIdx + 1}",
                                contentScale = ContentScale.Fit,
                                colorFilter = colorFilter,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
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
                    } else {
                        CircularProgressIndicator()
                    }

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
                                text = "${if (isUk) "Стор." else "Pg."} ${currentPageIdx + 1}/$totalPages • $progressPct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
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
                Text(strings.bookmarksTitle, style = MaterialTheme.typography.headlineSmall)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (bookmarks.isEmpty()) {
                    Text(
                        text = if (isUk) "Поки немає закладок." else "No bookmarks yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        currentPageIdx = bm.paragraphIndex.coerceIn(0, (pageFiles.lastIndex).coerceAtLeast(0))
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
}

private fun decodeSampledComicPage(file: File, maxDim: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    while (largest / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeFile(file.absolutePath, opts)
}.getOrNull()
