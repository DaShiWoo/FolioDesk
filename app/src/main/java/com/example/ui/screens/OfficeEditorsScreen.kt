package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.DocumentEntity
import com.example.data.preferences.UserPreferences
import com.example.engine.BlockAlign
import com.example.engine.BlockKind
import com.example.engine.DocumentFontManager
import com.example.engine.DocumentFontProfile
import com.example.engine.OfficeDocumentEngine
import com.example.engine.RichBlock
import com.example.engine.SlideDeckData
import com.example.engine.SlideItem
import com.example.engine.SlideLayout
import com.example.engine.SlideThemePreset
import com.example.engine.SlideVisualElement
import com.example.engine.SlideVisualKind
import com.example.ui.components.DocAiModalSheet
import com.example.ui.components.HighlightDot
import com.example.ui.components.OfficeHtmlWebView
import com.example.ui.components.OfficeModeTogglePill
import com.example.ui.components.TypographyAndThemeSheet
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalFolioColors
import com.example.ui.theme.LocalViewportMetrics
import com.example.ui.theme.ViewportClass
import com.example.viewmodel.DocAiUiState
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.ceil

@Composable
private fun rememberDecodedLocalBitmap(path: String, maxDimPx: Int = 1280): Bitmap? {
    var bmp by remember(path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(path) {
        bmp = if (path.isBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                val f = File(path)
                if (!f.exists()) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxDimPx || bounds.outHeight / sample > maxDimPx) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(path, opts)
            }.getOrNull()
        }
    }
    return bmp
}

private fun parseColorHex(hex: String): Color? {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return null
    return runCatching { Color((0xFF000000L or clean.toLong(16)).toInt()) }.getOrNull()
}

// ===================== 1. WORD / RICH DOC EDITOR (.docx / .odt / .rtf) =====================

private enum class WordViewMode { ORIGINAL, EDITOR }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordRichEditorScreen(
    doc: DocumentEntity,
    prefs: UserPreferences,
    aiState: DocAiUiState,
    viewModel: FolioViewModel,
    onRequestImportFont: () -> Unit = {},
    onExportRequest: (ext: String) -> Unit,
    onOpenInReader: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val folioColors = LocalFolioColors.current
    val viewport = LocalViewportMetrics.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isUk = prefs.language == AppLanguage.UK
    val isPro = prefs.officeProMode
    val isDarkUi = MaterialTheme.colorScheme.background.luminance() < 0.45f

    val blocks = remember(doc.id) { mutableStateListOf<RichBlock>() }
    val undoStack = remember(doc.id) { mutableStateListOf<List<RichBlock>>() }
    val redoStack = remember(doc.id) { mutableStateListOf<List<RichBlock>>() }
    var docFontProfile by remember(doc.id) { mutableStateOf<DocumentFontProfile?>(null) }
    val customFonts by viewModel.customImportedFonts.collectAsStateWithLifecycle()
    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var selectedIdx by remember(doc.id) { mutableIntStateOf(0) }
    var viewMode by remember(doc.id) { mutableStateOf(WordViewMode.ORIGINAL) }
    var hasUnsavedEdits by remember(doc.id) { mutableStateOf(false) }
    var htmlVersion by remember(doc.id) { mutableIntStateOf(0) }
    var originalHtml by remember(doc.id) { mutableStateOf("") }
    var isLoadingHtml by remember(doc.id) { mutableStateOf(true) }

    var showFontSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showFindReplace by remember { mutableStateOf(false) }
    var showOutlineSheet by remember { mutableStateOf(false) }
    var showTemplatesSheet by remember { mutableStateOf(false) }
    var replaceImageBlockIdx by remember { mutableIntStateOf(-1) }

    val wordPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = viewModel.repository.copyPickedImageToMedia(doc.id, uri)
                res.onSuccess { localPath ->
                    undoStack.add(blocks.toList())
                    if (undoStack.size > 30) undoStack.removeAt(0)
                    redoStack.clear()
                    if (replaceImageBlockIdx in blocks.indices && blocks[replaceImageBlockIdx].kind == BlockKind.IMAGE) {
                        blocks[replaceImageBlockIdx] = blocks[replaceImageBlockIdx].copy(imagePath = localPath)
                        selectedIdx = replaceImageBlockIdx
                    } else {
                        val insertPos = (selectedIdx + 1).coerceIn(0, blocks.size)
                        blocks.add(insertPos, RichBlock(kind = BlockKind.IMAGE, imagePath = localPath, align = BlockAlign.CENTER))
                        selectedIdx = insertPos
                    }
                    hasUnsavedEdits = true
                    replaceImageBlockIdx = -1
                    viewModel.postMessage(if (isUk) "Зображення додано в документ" else "Image added to document")
                }.onFailure {
                    viewModel.postMessage(if (isUk) "Не вдалося завантажити фото" else "Failed to load image")
                }
            }
        } else {
            replaceImageBlockIdx = -1
        }
    }

    LaunchedEffect(doc.id) {
        isLoading = true
        blocks.clear()
        blocks.addAll(viewModel.repository.loadRichBlocks(doc))
        docFontProfile = viewModel.repository.loadDocumentFontProfile(doc)
        undoStack.clear()
        redoStack.clear()
        hasUnsavedEdits = false
        isLoading = false
    }

    LaunchedEffect(
        doc.id,
        htmlVersion,
        isDarkUi,
        docFontProfile,
        prefs.useDocumentEmbeddedFont,
        prefs.customImportedFontPath
    ) {
        isLoadingHtml = true
        originalHtml = viewModel.repository.loadWordOriginalHtml(
            doc = doc,
            isDarkUi = isDarkUi,
            fontProfile = if (prefs.useDocumentEmbeddedFont) docFontProfile else null,
            customFontPath = prefs.customImportedFontPath
        )
        isLoadingHtml = false
    }

    val activeRichFontFamily = remember(prefs.useDocumentEmbeddedFont, prefs.customImportedFontPath, prefs.readerFont, docFontProfile, customFonts) {
        when {
            prefs.useDocumentEmbeddedFont && docFontProfile?.primaryFont != null -> docFontProfile!!.primaryFont!!.fontFamily
            !prefs.customImportedFontPath.isNullOrBlank() -> {
                customFonts.firstOrNull { it.sourceFilePath == prefs.customImportedFontPath }?.fontFamily
                    ?: DocumentFontManager.loadCustomFontByPath(prefs.customImportedFontPath)?.fontFamily
                    ?: prefs.readerFont.fontFamily
            }
            else -> prefs.readerFont.fontFamily
        }
    }

    fun pushUndoSnapshot() {
        undoStack.add(blocks.toList())
        if (undoStack.size > 30) undoStack.removeAt(0)
        redoStack.clear()
        hasUnsavedEdits = true
    }

    fun saveNow(showToast: Boolean = true) {
        scope.launch {
            viewModel.repository.saveRichBlocks(doc, blocks.toList())
            hasUnsavedEdits = false
            htmlVersion++
            if (showToast) viewModel.postMessage(strings.saved)
        }
    }

    fun switchWordMode(target: WordViewMode) {
        if (target == WordViewMode.ORIGINAL && hasUnsavedEdits) {
            scope.launch {
                viewModel.repository.saveRichBlocks(doc, blocks.toList())
                hasUnsavedEdits = false
                htmlVersion++
                viewMode = target
            }
        } else {
            viewMode = target
        }
    }

    BackHandler {
        if (hasUnsavedEdits) saveNow(showToast = false)
        onBack()
    }

    fun updateSelected(recordUndo: Boolean = true, transform: (RichBlock) -> RichBlock) {
        if (selectedIdx in blocks.indices) {
            if (recordUndo) pushUndoSnapshot() else hasUnsavedEdits = true
            blocks[selectedIdx] = transform(blocks[selectedIdx])
        }
    }

    val selectedBlock = blocks.getOrNull(selectedIdx)
    val plainText = remember(blocks.toList()) { OfficeDocumentEngine.blocksToPlainText(blocks.toList()) }
    val wordCount = remember(plainText) { plainText.split(Regex("\\s+")).count { it.isNotBlank() } }
    val pageEstimate = remember(wordCount, blocks.toList()) {
        val breaks = blocks.count { it.kind == BlockKind.PAGE_BREAK }
        (ceil(wordCount / 320.0).toInt().coerceAtLeast(1)) + breaks
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    navigationIcon = {
                        IconButton(onClick = {
                            if (hasUnsavedEdits) saveNow(showToast = false)
                            onBack()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                        }
                    },
                    title = {
                        Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    },
                    actions = {
                        OfficeModeTogglePill(
                            isProMode = isPro,
                            isUk = isUk,
                            onToggle = {
                                val next = !isPro
                                viewModel.setOfficeProMode(next)
                                viewModel.postMessage(
                                    if (next) (if (isUk) "Увімкнено Повний PRO Офіс" else "Full Pro Office enabled")
                                    else (if (isUk) "Увімкнено Простий режим" else "Simple mode enabled")
                                )
                            }
                        )
                        IconButton(onClick = { saveNow() }) { Icon(Icons.Filled.Save, strings.save) }
                        IconButton(onClick = { showFontSheet = true }) { Icon(Icons.Filled.FontDownload, strings.fontAndStyles) }
                        IconButton(onClick = { showAiSheet = true }) {
                            Icon(Icons.Filled.AutoAwesome, strings.docAiTab, tint = MaterialTheme.colorScheme.primary)
                        }
                        Box {
                            IconButton(onClick = { showExportMenu = true }) { Icon(Icons.Filled.Share, strings.export) }
                            DropdownMenu(expanded = showExportMenu, onDismissRequest = { showExportMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(strings.openInReader) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null) },
                                    onClick = { showExportMenu = false; if (hasUnsavedEdits) saveNow(false); onOpenInReader() }
                                )
                                DropdownMenuItem(text = { Text("Word (.docx)") }, onClick = { showExportMenu = false; if (hasUnsavedEdits) saveNow(false); onExportRequest("docx") })
                                DropdownMenuItem(text = { Text(strings.exportPdf) }, onClick = { showExportMenu = false; if (hasUnsavedEdits) saveNow(false); onExportRequest("pdf") })
                                DropdownMenuItem(text = { Text(strings.exportMd) }, onClick = { showExportMenu = false; if (hasUnsavedEdits) saveNow(false); onExportRequest("md") })
                                DropdownMenuItem(text = { Text(strings.exportTxt) }, onClick = { showExportMenu = false; if (hasUnsavedEdits) saveNow(false); onExportRequest("txt") })
                            }
                        }
                    }
                )

                // View mode switcher: Original (Chromium layout) vs Editor (Structured blocks)
                if (!isLoading) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = viewMode == WordViewMode.ORIGINAL,
                                onClick = { switchWordMode(WordViewMode.ORIGINAL) },
                                label = { Text(if (isUk) "Оригінал" else "Original", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                leadingIcon = { Icon(Icons.Filled.Visibility, null, Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("word_mode_original")
                            )
                            FilterChip(
                                selected = viewMode == WordViewMode.EDITOR,
                                onClick = { switchWordMode(WordViewMode.EDITOR) },
                                label = { Text(if (isUk) "Редактор" else "Editor", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("word_mode_editor")
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "$wordCount ${if (isUk) "слів" else "words"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // ===== PRO WORD RIBBON (Tables, Page Break, Outline, Find & Replace, Templates, Undo/Redo) =====
                if (isPro && viewMode == WordViewMode.EDITOR) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 1.dp) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                IconButton(
                                    enabled = undoStack.isNotEmpty(),
                                    onClick = {
                                        if (undoStack.isNotEmpty()) {
                                            redoStack.add(blocks.toList())
                                            val prev = undoStack.removeAt(undoStack.lastIndex)
                                            blocks.clear(); blocks.addAll(prev)
                                            hasUnsavedEdits = true
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) { Icon(Icons.AutoMirrored.Filled.Undo, strings.undo, Modifier.size(18.dp)) }
                            }
                            item {
                                IconButton(
                                    enabled = redoStack.isNotEmpty(),
                                    onClick = {
                                        if (redoStack.isNotEmpty()) {
                                            undoStack.add(blocks.toList())
                                            val next = redoStack.removeAt(redoStack.lastIndex)
                                            blocks.clear(); blocks.addAll(next)
                                            hasUnsavedEdits = true
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) { Icon(Icons.AutoMirrored.Filled.Redo, strings.redo, Modifier.size(18.dp)) }
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        replaceImageBlockIdx = -1
                                        wordPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    label = { Text(if (isUk) "+ Фото" else "+ Image", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("word_insert_image_btn")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        pushUndoSnapshot()
                                        val tbl = RichBlock(
                                            kind = BlockKind.TABLE,
                                            tableRows = listOf(
                                                listOf(if (isUk) "Колонка 1" else "Column 1", if (isUk) "Колонка 2" else "Column 2", if (isUk) "Колонка 3" else "Column 3"),
                                                listOf("", "", ""),
                                                listOf("", "", "")
                                            )
                                        )
                                        val insertPos = (selectedIdx + 1).coerceIn(0, blocks.size)
                                        blocks.add(insertPos, tbl)
                                        selectedIdx = insertPos
                                    },
                                    label = { Text(if (isUk) "+ Таблиця" else "+ Table", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(Icons.Filled.TableChart, null, Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("word_insert_table_btn")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        pushUndoSnapshot()
                                        val insertPos = (selectedIdx + 1).coerceIn(0, blocks.size)
                                        blocks.add(insertPos, RichBlock(kind = BlockKind.PAGE_BREAK))
                                        selectedIdx = insertPos
                                    },
                                    label = { Text(if (isUk) "Розрив стор." else "Page Break", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(Icons.Filled.HorizontalRule, null, Modifier.size(15.dp)) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { showOutlineSheet = true },
                                    label = { Text(if (isUk) "Зміст" else "Outline", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(15.dp)) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { showFindReplace = true },
                                    label = { Text(if (isUk) "Пошук" else "Find", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(15.dp)) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { showTemplatesSheet = true },
                                    label = { Text(if (isUk) "Шаблони" else "Templates", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(Icons.Filled.Description, null, Modifier.size(15.dp)) }
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (viewMode == WordViewMode.EDITOR) Column(modifier = Modifier.fillMaxWidth().imePadding()) {
                if (selectedBlock != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val basicKinds = listOf(
                                BlockKind.H1, BlockKind.H2, BlockKind.H3, BlockKind.PARAGRAPH,
                                BlockKind.BULLET, BlockKind.NUMBERED, BlockKind.CHECKLIST, BlockKind.QUOTE, BlockKind.CODE
                            )
                            items(basicKinds) { kind ->
                                FilterChip(
                                    selected = selectedBlock.kind == kind,
                                    onClick = { updateSelected { it.copy(kind = kind) } },
                                    label = { Text(kind.name.take(5), style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            item {
                                IconButton(onClick = { updateSelected { it.copy(isBold = !it.isBold) } }) {
                                    Icon(Icons.Filled.FormatBold, "Bold", tint = if (selectedBlock.isBold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            item {
                                IconButton(onClick = { updateSelected { it.copy(isItalic = !it.isItalic) } }) {
                                    Icon(Icons.Filled.FormatItalic, "Italic", tint = if (selectedBlock.isItalic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            item {
                                IconButton(onClick = { updateSelected { it.copy(isUnderline = !it.isUnderline) } }) {
                                    Icon(Icons.Filled.FormatUnderlined, "Underline", tint = if (selectedBlock.isUnderline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            item {
                                IconButton(onClick = { updateSelected { it.copy(isStrikethrough = !it.isStrikethrough) } }) {
                                    Icon(Icons.Filled.FormatStrikethrough, "Strike", tint = if (selectedBlock.isStrikethrough) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (isPro) {
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = { updateSelected { it.copy(fontSizeDeltaSp = (it.fontSizeDeltaSp - 2).coerceAtLeast(-4)) } },
                                        label = { Text("A−", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = { updateSelected { it.copy(fontSizeDeltaSp = (it.fontSizeDeltaSp + 2).coerceAtMost(12)) } },
                                        label = { Text("A+", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                item {
                                    IconButton(onClick = { updateSelected { it.copy(indentLevel = (it.indentLevel + 1).coerceAtMost(4)) } }) {
                                        Icon(Icons.AutoMirrored.Filled.FormatIndentIncrease, "Indent")
                                    }
                                }
                                item {
                                    IconButton(onClick = { updateSelected { it.copy(indentLevel = (it.indentLevel - 1).coerceAtLeast(0)) } }) {
                                        Icon(Icons.AutoMirrored.Filled.FormatIndentDecrease, "Outdent")
                                    }
                                }
                                // Text Color dots in Pro Mode
                                val textColors = listOf("" to Color(0xFF1F2421), "#B85D3B" to Color(0xFFB85D3B), "#2E6B4F" to Color(0xFF2E6B4F), "#2B5B84" to Color(0xFF2B5B84))
                                items(textColors) { (hex, clr) ->
                                    HighlightDot(clr, selectedBlock.textColorHex == hex, hex.ifEmpty { "Auto" }) {
                                        updateSelected { it.copy(textColorHex = hex) }
                                    }
                                }
                            }
                            item {
                                IconButton(onClick = {
                                    val nextAlign = when (selectedBlock.align) {
                                        BlockAlign.START -> BlockAlign.CENTER
                                        BlockAlign.CENTER -> BlockAlign.END
                                        BlockAlign.END -> BlockAlign.JUSTIFY
                                        BlockAlign.JUSTIFY -> BlockAlign.START
                                    }
                                    updateSelected { it.copy(align = nextAlign) }
                                }) {
                                    val alignIcon = when (selectedBlock.align) {
                                        BlockAlign.START -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                        BlockAlign.CENTER -> Icons.Filled.FormatAlignCenter
                                        BlockAlign.END -> Icons.AutoMirrored.Filled.FormatAlignRight
                                        BlockAlign.JUSTIFY -> Icons.Filled.FormatAlignJustify
                                    }
                                    Icon(alignIcon, strings.textAlign)
                                }
                            }
                            item {
                                HighlightDot(MaterialTheme.colorScheme.surfaceContainerLowest, selectedBlock.highlightTag.isEmpty(), "None") {
                                    updateSelected { it.copy(highlightTag = "") }
                                }
                            }
                            item {
                                HighlightDot(folioColors.highlightYellow, selectedBlock.highlightTag == "yellow", "Yellow") {
                                    updateSelected { it.copy(highlightTag = "yellow") }
                                }
                            }
                            item {
                                HighlightDot(folioColors.highlightMint, selectedBlock.highlightTag == "mint", "Mint") {
                                    updateSelected { it.copy(highlightTag = "mint") }
                                }
                            }
                            item {
                                HighlightDot(folioColors.highlightRose, selectedBlock.highlightTag == "rose", "Rose") {
                                    updateSelected { it.copy(highlightTag = "rose") }
                                }
                            }
                            item {
                                IconButton(
                                    enabled = selectedIdx > 0,
                                    onClick = {
                                        if (selectedIdx > 0) {
                                            pushUndoSnapshot()
                                            val item = blocks.removeAt(selectedIdx)
                                            blocks.add(selectedIdx - 1, item)
                                            selectedIdx--
                                        }
                                    }
                                ) { Icon(Icons.Filled.ArrowUpward, "Move Up") }
                            }
                            item {
                                IconButton(
                                    enabled = selectedIdx < blocks.lastIndex,
                                    onClick = {
                                        if (selectedIdx < blocks.lastIndex) {
                                            pushUndoSnapshot()
                                            val item = blocks.removeAt(selectedIdx)
                                            blocks.add(selectedIdx + 1, item)
                                            selectedIdx++
                                        }
                                    }
                                ) { Icon(Icons.Filled.ArrowDownward, "Move Down") }
                            }
                            item {
                                IconButton(
                                    enabled = blocks.size > 1,
                                    onClick = {
                                        if (blocks.size > 1 && selectedIdx in blocks.indices) {
                                            pushUndoSnapshot()
                                            blocks.removeAt(selectedIdx)
                                            selectedIdx = (selectedIdx - 1).coerceAtLeast(0)
                                        }
                                    }
                                ) { Icon(Icons.Filled.Delete, strings.delete, tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
                if (isPro) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isUk) "Слів: $wordCount • Символів: ${plainText.length} • ~Стор.: $pageEstimate"
                                else "Words: $wordCount • Chars: ${plainText.length} • ~Pages: $pageEstimate",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${blocks.size} ${if (isUk) "бл." else "blk"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = if (isUk) "Відкриття документа..." else "Opening document...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (viewMode == WordViewMode.ORIGINAL) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isLoadingHtml && originalHtml.isEmpty()) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                } else {
                    OfficeHtmlWebView(
                        html = originalHtml,
                        mediaBaseDir = viewModel.repository.officeMediaDir(doc.id),
                        isDarkBackground = isDarkUi,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("word_original_webview")
                    )
                }
            }
        } else LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(innerPadding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(viewport.screenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(blocks, key = { _, b -> b.id }) { idx, block ->
                val isSelected = idx == selectedIdx
                when (block.kind) {
                    BlockKind.IMAGE -> {
                        val bmp = rememberDecodedLocalBitmap(block.imagePath, maxDimPx = 1400)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().clickable { selectedIdx = idx }
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = block.imageCaption.ifBlank { "Document image" },
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(220.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                    )
                                } else {
                                    Text(
                                        text = if (isUk) "Зображення не знайдено" else "Image preview unavailable",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(20.dp)
                                    )
                                }
                                BasicTextField(
                                    value = block.imageCaption,
                                    onValueChange = { cap ->
                                        selectedIdx = idx
                                        hasUnsavedEdits = true
                                        blocks[idx] = block.copy(imageCaption = cap)
                                    },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontStyle = FontStyle.Italic,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    decorationBox = { inner ->
                                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            if (block.imageCaption.isEmpty()) {
                                                Text(
                                                    text = if (isUk) "Підпис до зображення..." else "Image caption...",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.outline
                                                )
                                            }
                                            inner()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (isSelected) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                replaceImageBlockIdx = idx
                                                wordPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            }
                                        ) {
                                            Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isUk) "Замінити" else "Replace", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                pushUndoSnapshot()
                                                blocks.removeAt(idx)
                                                if (blocks.isEmpty()) blocks.add(RichBlock(text = ""))
                                                selectedIdx = (idx - 1).coerceAtLeast(0)
                                            }
                                        ) {
                                            Icon(Icons.Filled.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                            Spacer(Modifier.width(4.dp))
                                            Text(strings.delete, color = MaterialTheme.colorScheme.error, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    BlockKind.PAGE_BREAK -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().clickable { selectedIdx = idx }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline)
                                Text(
                                    text = if (isUk) "  РОЗРИВ СТОРІНКИ  " else "  PAGE BREAK  ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }

                    BlockKind.TABLE -> {
                        val rows = block.tableRows.ifEmpty { listOf(listOf("", ""), listOf("", "")) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().clickable { selectedIdx = idx }
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isSelected) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                hasUnsavedEdits = true
                                                val cols = rows.firstOrNull()?.size ?: 2
                                                blocks[idx] = block.copy(tableRows = rows + listOf(List(cols) { "" }))
                                            },
                                            label = { Text(if (isUk) "+ Ряд" else "+ Row", style = MaterialTheme.typography.labelSmall) }
                                        )
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                hasUnsavedEdits = true
                                                blocks[idx] = block.copy(tableRows = rows.map { it + "" })
                                            },
                                            label = { Text(if (isUk) "+ Ст." else "+ Col", style = MaterialTheme.typography.labelSmall) }
                                        )
                                        if (rows.size > 1) {
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    hasUnsavedEdits = true
                                                    blocks[idx] = block.copy(tableRows = rows.dropLast(1))
                                                },
                                                label = { Text(if (isUk) "− Ряд" else "− Row", style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                        if ((rows.firstOrNull()?.size ?: 0) > 1) {
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    hasUnsavedEdits = true
                                                    blocks[idx] = block.copy(tableRows = rows.map { it.dropLast(1) })
                                                },
                                                label = { Text(if (isUk) "− Ст." else "− Col", style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                                Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                    Column {
                                        rows.forEachIndexed { rIdx, r ->
                                            Row {
                                                r.forEachIndexed { cIdx, cellVal ->
                                                    Surface(
                                                        color = if (rIdx == 0) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
                                                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                                                        modifier = Modifier.width(116.dp).height(40.dp)
                                                    ) {
                                                        Box(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                                                            BasicTextField(
                                                                value = cellVal,
                                                                onValueChange = { nextCell ->
                                                                    selectedIdx = idx
                                                                    hasUnsavedEdits = true
                                                                    val updated = rows.mapIndexed { ri, rowItem ->
                                                                        if (ri == rIdx) rowItem.mapIndexed { ci, cv -> if (ci == cIdx) nextCell else cv }
                                                                        else rowItem
                                                                    }
                                                                    blocks[idx] = block.copy(tableRows = updated)
                                                                },
                                                                singleLine = true,
                                                                textStyle = TextStyle(
                                                                    fontFamily = activeRichFontFamily,
                                                                    fontSize = 13.sp,
                                                                    fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                                                    color = MaterialTheme.colorScheme.onSurface
                                                                ),
                                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                                modifier = Modifier.fillMaxWidth()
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
                    }

                    else -> {
                        val highlightBg = when (block.highlightTag) {
                            "yellow" -> folioColors.highlightYellow.copy(alpha = 0.45f)
                            "mint" -> folioColors.highlightMint.copy(alpha = 0.45f)
                            "rose" -> folioColors.highlightRose.copy(alpha = 0.45f)
                            else -> if (block.kind == BlockKind.CODE) folioColors.syntax.codeBackground else MaterialTheme.colorScheme.surfaceContainerLowest
                        }
                        val sizeScale = when (block.kind) {
                            BlockKind.H1 -> 1.55f
                            BlockKind.H2 -> 1.3f
                            BlockKind.H3 -> 1.15f
                            BlockKind.CODE -> 0.86f
                            else -> 1f
                        }
                        val textAlign = when (block.align) {
                            BlockAlign.START -> TextAlign.Start
                            BlockAlign.CENTER -> TextAlign.Center
                            BlockAlign.END -> TextAlign.End
                            BlockAlign.JUSTIFY -> TextAlign.Justify
                        }
                        val decoration = when {
                            block.isUnderline && block.isStrikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                            block.isUnderline -> TextDecoration.Underline
                            block.isStrikethrough -> TextDecoration.LineThrough
                            else -> TextDecoration.None
                        }
                        val explicitColor = parseColorHex(block.textColorHex) ?: MaterialTheme.colorScheme.onSurface
                        val computedSizeSp = (prefs.fontSizeSp * sizeScale + block.fontSizeDeltaSp).coerceIn(11f, 40f)

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = highlightBg,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 18).dp)
                                .clickable { selectedIdx = idx }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (block.kind == BlockKind.CHECKLIST) {
                                    Checkbox(
                                        checked = block.checked,
                                        onCheckedChange = { checked ->
                                            selectedIdx = idx
                                            hasUnsavedEdits = true
                                            blocks[idx] = block.copy(checked = checked)
                                        }
                                    )
                                } else if (block.kind == BlockKind.BULLET) {
                                    Text("•", fontSize = prefs.fontSizeSp.sp, color = MaterialTheme.colorScheme.primary)
                                } else if (block.kind == BlockKind.NUMBERED) {
                                    Text("${idx + 1}.", fontSize = prefs.fontSizeSp.sp, color = MaterialTheme.colorScheme.primary)
                                }

                                BasicTextField(
                                    value = block.text,
                                    onValueChange = { txt ->
                                        selectedIdx = idx
                                        hasUnsavedEdits = true
                                        blocks[idx] = block.copy(text = txt)
                                    },
                                    textStyle = TextStyle(
                                        fontFamily = if (block.kind == BlockKind.CODE) prefs.codeFont.fontFamily else activeRichFontFamily,
                                        fontSize = computedSizeSp.sp,
                                        lineHeight = (computedSizeSp * prefs.lineHeightMultiplier).sp,
                                        fontWeight = if (block.isBold || block.kind in setOf(BlockKind.H1, BlockKind.H2, BlockKind.H3)) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (block.isItalic || block.kind == BlockKind.QUOTE) FontStyle.Italic else FontStyle.Normal,
                                        textDecoration = decoration,
                                        textAlign = textAlign,
                                        color = explicitColor
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    decorationBox = { inner ->
                                        Box(Modifier.fillMaxWidth()) {
                                            if (block.text.isEmpty()) {
                                                Text(
                                                    text = when (block.kind) {
                                                        BlockKind.H1, BlockKind.H2, BlockKind.H3 -> if (isUk) "Заголовок..." else "Heading..."
                                                        else -> if (isUk) "Почніть вводити текст..." else "Start typing..."
                                                    },
                                                    style = TextStyle(
                                                        fontFamily = activeRichFontFamily,
                                                        fontSize = computedSizeSp.sp,
                                                        color = MaterialTheme.colorScheme.outline
                                                    )
                                                )
                                            }
                                            inner()
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            pushUndoSnapshot()
                            blocks.add(RichBlock(kind = BlockKind.PARAGRAPH, text = ""))
                            selectedIdx = blocks.lastIndex
                        },
                        modifier = Modifier.weight(1f).testTag("word_add_block_btn")
                    ) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.addBlock, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            replaceImageBlockIdx = -1
                            wordPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.testTag("word_bottom_add_image_btn")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isUk) "Фото" else "Image", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    if (showFindReplace) {
        var findQ by remember { mutableStateOf("") }
        var replaceQ by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFindReplace = false },
            title = { Text(if (isUk) "Пошук і заміна в документі" else "Find & Replace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = findQ, onValueChange = { findQ = it }, label = { Text(if (isUk) "Знайти" else "Find") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = replaceQ, onValueChange = { replaceQ = it }, label = { Text(if (isUk) "Замінити на" else "Replace with") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (findQ.isNotEmpty()) {
                        pushUndoSnapshot()
                        var replaced = 0
                        for (i in blocks.indices) {
                            val b = blocks[i]
                            if (b.text.contains(findQ, ignoreCase = true)) {
                                replaced++
                                blocks[i] = b.copy(text = b.text.replace(findQ, replaceQ, ignoreCase = true))
                            }
                        }
                        viewModel.postMessage(if (isUk) "Замінено у блоках: $replaced" else "Replaced in $replaced blocks")
                    }
                    showFindReplace = false
                }) { Text(if (isUk) "Замінити всі" else "Replace All") }
            },
            dismissButton = { TextButton(onClick = { showFindReplace = false }) { Text(strings.cancel) } }
        )
    }

    if (showOutlineSheet) {
        val headings = blocks.mapIndexedNotNull { idx, b ->
            if (b.kind in setOf(BlockKind.H1, BlockKind.H2, BlockKind.H3) && b.text.isNotBlank()) idx to b else null
        }
        ModalBottomSheet(onDismissRequest = { showOutlineSheet = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (isUk) "Зміст документа" else "Document Outline", style = MaterialTheme.typography.headlineSmall)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (headings.isEmpty()) {
                    Text(
                        text = if (isUk) "Додайте заголовки H1–H3, щоб створити інтерактивний зміст." else "Add H1–H3 headings to generate an interactive outline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    headings.forEach { (bIdx, b) ->
                        val pad = when (b.kind) { BlockKind.H2 -> 14.dp; BlockKind.H3 -> 28.dp; else -> 0.dp }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().padding(start = pad).clickable {
                                selectedIdx = bIdx
                                showOutlineSheet = false
                                scope.launch { listState.animateScrollToItem(bIdx) }
                            }
                        ) {
                            Text(b.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }

    if (showTemplatesSheet) {
        val templates = listOf(
            (if (isUk) "Бізнес-звіт з таблицею" else "Business Report + Table") to listOf(
                RichBlock(kind = BlockKind.H1, text = if (isUk) "Щомісячний звіт" else "Monthly Report"),
                RichBlock(kind = BlockKind.PARAGRAPH, text = if (isUk) "Короткий огляд ключових показників та досягнень за період." else "Executive summary of key metrics and milestones."),
                RichBlock(kind = BlockKind.H2, text = if (isUk) "Основні метрики" else "Key Metrics"),
                RichBlock(kind = BlockKind.TABLE, tableRows = listOf(
                    listOf(if (isUk) "Показник" else "Metric", if (isUk) "План" else "Target", if (isUk) "Факт" else "Actual"),
                    listOf(if (isUk) "Дохід" else "Revenue", "100 000", "114 500"),
                    listOf(if (isUk) "Нові клієнти" else "New Clients", "40", "52")
                )),
                RichBlock(kind = BlockKind.H2, text = if (isUk) "Наступні кроки" else "Next Steps"),
                RichBlock(kind = BlockKind.CHECKLIST, text = if (isUk) "Погодити бюджет на наступний квартал" else "Approve next quarter budget")
            ),
            (if (isUk) "Протокол зустрічі" else "Meeting Minutes") to listOf(
                RichBlock(kind = BlockKind.H1, text = if (isUk) "Протокол зустрічі" else "Meeting Notes"),
                RichBlock(kind = BlockKind.H3, text = if (isUk) "Учасники та порядок денний" else "Attendees & Agenda"),
                RichBlock(kind = BlockKind.BULLET, text = if (isUk) "Статус поточних задач" else "Status update on active tasks"),
                RichBlock(kind = BlockKind.H3, text = if (isUk) "Домовленості та задачі" else "Action Items"),
                RichBlock(kind = BlockKind.CHECKLIST, text = if (isUk) "Підготувати фінальний документ до п'ятниці" else "Prepare final draft by Friday")
            ),
            (if (isUk) "Резюме (CV)" else "Resume (CV)") to listOf(
                RichBlock(kind = BlockKind.H1, text = if (isUk) "Ім'я Прізвище" else "Full Name", align = BlockAlign.CENTER),
                RichBlock(kind = BlockKind.PARAGRAPH, text = "email@example.com • +380 • LinkedIn", align = BlockAlign.CENTER),
                RichBlock(kind = BlockKind.H2, text = if (isUk) "Досвід роботи" else "Experience"),
                RichBlock(kind = BlockKind.BULLET, text = if (isUk) "Посада, Компанія (2023–2026) — ключові результати" else "Role, Company (2023–2026) — key achievements"),
                RichBlock(kind = BlockKind.H2, text = if (isUk) "Навички" else "Skills"),
                RichBlock(kind = BlockKind.PARAGRAPH, text = if (isUk) "Аналітика, управління проєктами, Excel, документація" else "Analytics, Project Management, Excel, Documentation")
            )
        )
        ModalBottomSheet(onDismissRequest = { showTemplatesSheet = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (isUk) "Готові шаблони Word" else "Word Document Templates", style = MaterialTheme.typography.headlineSmall)
                templates.forEach { (title, tmplBlocks) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().clickable {
                            pushUndoSnapshot()
                            blocks.addAll(tmplBlocks.map { it.copy(id = UUID.randomUUID().toString()) })
                            showTemplatesSheet = false
                            viewModel.postMessage(if (isUk) "Додано шаблон: $title" else "Inserted template: $title")
                        }
                    ) {
                        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(14.dp))
                    }
                }
            }
        }
    }

    if (showFontSheet) {
        TypographyAndThemeSheet(
            prefs = prefs,
            showReaderExtras = false,
            documentFontProfile = docFontProfile,
            customFonts = customFonts,
            onRequestImportFont = onRequestImportFont,
            onToggleUseDocumentFont = { viewModel.setUseDocumentEmbeddedFont(it) },
            onSelectCustomFont = { viewModel.setCustomImportedFontPath(it) },
            onSelectTheme = { viewModel.setThemeMode(it) },
            onSelectFont = {
                viewModel.setUseDocumentEmbeddedFont(false)
                viewModel.setCustomImportedFontPath(null)
                viewModel.setReaderFont(it)
            },
            onFontSizeChange = { viewModel.setFontSize(it) },
            onLineHeightChange = { viewModel.setLineHeight(it) },
            onPaddingChange = { viewModel.setHorizontalPadding(it) },
            onJustifyChange = { viewModel.setJustify(it) },
            onDimChange = { viewModel.setDimAlpha(it) },
            onTtsSpeedChange = { viewModel.setTtsSpeed(it) },
            onDismiss = { showFontSheet = false }
        )
    }

    if (showAiSheet) {
        DocAiModalSheet(
            docId = doc.id,
            docTitle = doc.title,
            plainText = plainText,
            isCodeDocument = false,
            preferCloudGemini = prefs.preferCloudGemini,
            aiState = aiState,
            language = prefs.language,
            onToggleCloudMode = { viewModel.setPreferCloudGemini(it) },
            onPrepare = { viewModel.prepareDocAi(doc.id, doc.title, plainText) },
            onSummarize = { len, cloud -> viewModel.runDocumentSummary(doc.id, doc.title, plainText, len, cloud) },
            onAskQuestion = { q, cloud, _ -> viewModel.askDocumentQuestion(doc.id, doc.title, plainText, q, cloud) },
            onApplyCleanedText = { cleaned ->
                pushUndoSnapshot()
                blocks.clear()
                blocks.addAll(cleaned.split("\n\n").map { RichBlock(text = it) })
                saveNow()
            },
            onDismiss = { showAiSheet = false }
        )
    }
}

// ===================== 2. POWERPOINT SLIDE STUDIO (.pptx) =====================

private data class SlidePalette(val bg: Color, val accent: Color, val text: Color, val muted: Color)

private fun slidePaletteFor(preset: SlideThemePreset): SlidePalette = when (preset) {
    SlideThemePreset.WARM_PAPER -> SlidePalette(Color(0xFFFAF7F2), Color(0xFFB85D3B), Color(0xFF1F2421), Color(0xFF6B655D))
    SlideThemePreset.INK_SLATE -> SlidePalette(Color(0xFF1B1D1F), Color(0xFFE08B67), Color(0xFFF3EFEA), Color(0xFFA7A19A))
    SlideThemePreset.TERRACOTTA -> SlidePalette(Color(0xFF3A1F18), Color(0xFFF2B880), Color(0xFFFCF6F0), Color(0xFFD6B5A3))
    SlideThemePreset.FOREST -> SlidePalette(Color(0xFF182C25), Color(0xFF8FD1A9), Color(0xFFF1F7F4), Color(0xFFA9C2B6))
    SlideThemePreset.ROYAL_NAVY -> SlidePalette(Color(0xFF162238), Color(0xFF7FB3E6), Color(0xFFF2F6FC), Color(0xFFA6B8D0))
}

private enum class SlideDeckViewMode { SLIDE, SCROLL_FEED, EDIT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlideDeckEditorScreen(
    doc: DocumentEntity,
    prefs: UserPreferences,
    aiState: DocAiUiState,
    viewModel: FolioViewModel,
    onExportRequest: (ext: String) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val viewport = LocalViewportMetrics.current
    val scope = rememberCoroutineScope()
    val isUk = prefs.language == AppLanguage.UK
    val isPro = prefs.officeProMode
    val isDarkUi = MaterialTheme.colorScheme.background.luminance() < 0.45f

    val slides = remember(doc.id) { mutableStateListOf<SlideItem>() }
    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var activeIdx by remember(doc.id) { mutableIntStateOf(0) }
    var viewMode by remember(doc.id) { mutableStateOf(SlideDeckViewMode.SCROLL_FEED) }
    var hasUnsavedEdits by remember(doc.id) { mutableStateOf(false) }
    var htmlVersion by remember(doc.id) { mutableIntStateOf(0) }
    var feedHtml by remember(doc.id) { mutableStateOf("") }
    var isLoadingFeedHtml by remember(doc.id) { mutableStateOf(true) }
    var singleSlideHtml by remember(doc.id) { mutableStateOf("") }
    var isLoadingSlideHtml by remember(doc.id) { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var presentationMode by remember { mutableStateOf(false) }
    var showPresenterNotes by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }

    val slidePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && activeIdx in slides.indices) {
            scope.launch {
                val res = viewModel.repository.copyPickedImageToMedia(doc.id, uri)
                res.onSuccess { localPath ->
                    slides[activeIdx] = slides[activeIdx].copy(imagePath = localPath)
                    hasUnsavedEdits = true
                    viewModel.postMessage(if (isUk) "Фото додано на слайд" else "Image added to slide")
                }
            }
        }
    }

    fun saveNow(showToast: Boolean = true) {
        scope.launch {
            viewModel.repository.saveSlideDeck(doc, SlideDeckData(slides.toList()))
            hasUnsavedEdits = false
            htmlVersion++
            if (showToast) viewModel.postMessage(strings.saved)
        }
    }

    fun switchSlideViewMode(target: SlideDeckViewMode) {
        if ((target == SlideDeckViewMode.SCROLL_FEED || target == SlideDeckViewMode.SLIDE) && hasUnsavedEdits) {
            scope.launch {
                viewModel.repository.saveSlideDeck(doc, SlideDeckData(slides.toList()))
                hasUnsavedEdits = false
                htmlVersion++
                viewMode = target
            }
        } else {
            viewMode = target
        }
    }

    BackHandler {
        if (presentationMode) {
            presentationMode = false
        } else {
            if (hasUnsavedEdits) saveNow(showToast = false)
            onBack()
        }
    }

    LaunchedEffect(doc.id) {
        isLoading = true
        slides.clear()
        val loaded = viewModel.repository.loadSlideDeck(doc).slides
        slides.addAll(loaded)
        activeIdx = 0
        hasUnsavedEdits = false
        val hasVisualContent = loaded.any {
            it.elements.isNotEmpty() || it.backgroundImagePath.isNotBlank() ||
                it.extraImagePaths.isNotEmpty() || it.tables.isNotEmpty() ||
                it.backgroundColorHex.isNotBlank() || it.imagePath.isNotBlank()
        }
        viewMode = when {
            loaded.size > 1 -> SlideDeckViewMode.SCROLL_FEED
            hasVisualContent -> SlideDeckViewMode.SLIDE
            else -> SlideDeckViewMode.SCROLL_FEED
        }
        isLoading = false
    }

    LaunchedEffect(doc.id, htmlVersion, isDarkUi) {
        isLoadingFeedHtml = true
        feedHtml = viewModel.repository.loadPresentationOriginalHtml(
            doc = doc,
            singleSlideIndex = null,
            isDarkUi = isDarkUi
        )
        isLoadingFeedHtml = false
    }

    LaunchedEffect(doc.id, activeIdx, htmlVersion, isDarkUi, viewMode, presentationMode) {
        if (viewMode == SlideDeckViewMode.SLIDE || presentationMode) {
            isLoadingSlideHtml = true
            singleSlideHtml = viewModel.repository.loadPresentationOriginalHtml(
                doc = doc,
                singleSlideIndex = activeIdx,
                isDarkUi = if (presentationMode) true else isDarkUi
            )
            isLoadingSlideHtml = false
        }
    }

    LaunchedEffect(presentationMode) {
        if (presentationMode) {
            elapsedSec = 0
            while (presentationMode) {
                delay(1000L)
                elapsedSec++
            }
        }
    }

    val current = slides.getOrNull(activeIdx)
    val plainText = remember(slides.toList()) {
        slides.mapIndexed { i, s -> "Slide ${i + 1}: ${s.title}\n${s.body}\n${s.rightColumnBody}\n${s.statValue} ${s.statLabel}\n${s.notes}" }
            .joinToString("\n\n")
    }

    // ===== FULL-SCREEN SLIDESHOW PRESENTATION MODE =====
    if (presentationMode && current != null) {
        val stageBg = Color(0xFF111316)
        val stageText = Color(0xFFF3F5F7)
        val stageMuted = Color(0xFFB5BCC4)
        val mins = elapsedSec / 60
        val secs = elapsedSec % 60
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(stageBg)
                .padding(16.dp)
        ) {
            if (singleSlideHtml.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 56.dp, bottom = 72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    OfficeHtmlWebView(
                        html = singleSlideHtml,
                        mediaBaseDir = viewModel.repository.officeMediaDir(doc.id),
                        isDarkBackground = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("presentation_webview")
                    )
                }
            } else {
                val pal = slidePaletteFor(current.themePreset)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 52.dp, bottom = 72.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = if (current.layout in setOf(SlideLayout.TITLE_ONLY, SlideLayout.BIG_STAT, SlideLayout.QUOTE_HERO)) Alignment.CenterHorizontally else Alignment.Start
                ) {
                    Text(
                        text = current.title,
                        fontFamily = prefs.readerFont.fontFamily,
                        fontSize = if (current.layout == SlideLayout.TITLE_ONLY) 34.sp else 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = pal.accent,
                        textAlign = if (current.layout in setOf(SlideLayout.TITLE_ONLY, SlideLayout.BIG_STAT, SlideLayout.QUOTE_HERO)) TextAlign.Center else TextAlign.Start
                    )
                    Spacer(Modifier.height(16.dp))
                    when (current.layout) {
                        SlideLayout.BIG_STAT -> {
                            Text(
                                text = current.statValue.ifBlank { "94%" },
                                fontFamily = prefs.codeFont.fontFamily,
                                fontSize = 54.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = pal.text
                            )
                            if (current.statLabel.isNotBlank()) {
                                Text(current.statLabel, fontSize = 18.sp, color = pal.muted, textAlign = TextAlign.Center)
                            }
                            if (current.body.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Text(current.body, fontSize = 17.sp, color = pal.text, textAlign = TextAlign.Center)
                            }
                        }
                        SlideLayout.TWO_COLUMN -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                Text(current.body, fontSize = 17.sp, lineHeight = 26.sp, color = pal.text, modifier = Modifier.weight(1f))
                                Text(current.rightColumnBody, fontSize = 17.sp, lineHeight = 26.sp, color = pal.text, modifier = Modifier.weight(1f))
                            }
                        }
                        SlideLayout.QUOTE_HERO -> {
                            Text(
                                text = "«${current.body}»",
                                fontFamily = prefs.readerFont.fontFamily,
                                fontStyle = FontStyle.Italic,
                                fontSize = 24.sp,
                                lineHeight = 34.sp,
                                color = pal.text,
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {
                            Text(
                                text = current.body,
                                fontFamily = prefs.readerFont.fontFamily,
                                fontSize = 19.sp,
                                lineHeight = 29.sp,
                                color = pal.text,
                                textAlign = if (current.layout == SlideLayout.TITLE_ONLY) TextAlign.Center else TextAlign.Start
                            )
                        }
                    }
                    if (current.imagePath.isNotBlank()) {
                        val slideBmp = rememberDecodedLocalBitmap(current.imagePath, maxDimPx = 1400)
                        if (slideBmp != null) {
                            Spacer(Modifier.height(14.dp))
                            Image(
                                bitmap = slideBmp.asImageBitmap(),
                                contentDescription = current.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    }
                }
            }

            // Presenter top bar: timer + slide counter + notes toggle + exit
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${activeIdx + 1} / ${slides.size}  •  %02d:%02d".format(mins, secs),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = prefs.codeFont.fontFamily,
                    color = stageMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (current.notes.isNotBlank()) {
                        OutlinedButton(onClick = { showPresenterNotes = !showPresenterNotes }) {
                            Text(if (isUk) "Нотатки" else "Notes", color = stageText)
                        }
                    }
                    IconButton(onClick = { presentationMode = false }) {
                        Icon(Icons.Filled.Close, strings.cancel, tint = stageText)
                    }
                }
            }

            if (showPresenterNotes && current.notes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp).fillMaxWidth()
                ) {
                    Text(current.notes, color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }

            // Bottom prev/next controls
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(enabled = activeIdx > 0, onClick = { activeIdx-- }) {
                    Icon(Icons.AutoMirrored.Filled.NavigateBefore, null, tint = stageText)
                    Text(if (isUk) "Назад" else "Prev", color = stageText)
                }
                Button(enabled = activeIdx < slides.lastIndex, onClick = { activeIdx++ }) {
                    Text(if (isUk) "Далі" else "Next")
                    Icon(Icons.AutoMirrored.Filled.NavigateNext, null)
                }
            }
        }
        return
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    navigationIcon = {
                        IconButton(onClick = {
                            if (hasUnsavedEdits) saveNow(showToast = false)
                            onBack()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, strings.cancel)
                        }
                    },
                    title = { Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        OfficeModeTogglePill(
                            isProMode = isPro,
                            isUk = isUk,
                            onToggle = { viewModel.setOfficeProMode(!isPro) }
                        )
                        if (slides.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    if (hasUnsavedEdits) saveNow(showToast = false)
                                    presentationMode = true
                                },
                                modifier = Modifier.testTag("slides_present_btn")
                            ) {
                                Icon(Icons.Filled.PlayArrow, if (isUk) "Показ слайдів" else "Present", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = { saveNow() }) { Icon(Icons.Filled.Save, strings.save) }
                        IconButton(onClick = { showAiSheet = true }) {
                            Icon(Icons.Filled.AutoAwesome, strings.docAiTab, tint = MaterialTheme.colorScheme.primary)
                        }
                        Box {
                            IconButton(onClick = { showExportMenu = true }) { Icon(Icons.Filled.Share, strings.export) }
                            DropdownMenu(expanded = showExportMenu, onDismissRequest = { showExportMenu = false }) {
                                DropdownMenuItem(text = { Text("PowerPoint (.pptx)") }, onClick = { showExportMenu = false; if (hasUnsavedEdits) saveNow(false); onExportRequest("pptx") })
                                DropdownMenuItem(text = { Text(strings.exportPdf) }, onClick = { showExportMenu = false; if (hasUnsavedEdits) saveNow(false); onExportRequest("pdf") })
                            }
                        }
                    }
                )

                // View Mode Switcher: Scroll Feed / Single Visual Slide / Text & Notes Editor
                if (!isLoading) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                FilterChip(
                                    selected = viewMode == SlideDeckViewMode.SCROLL_FEED,
                                    onClick = { switchSlideViewMode(SlideDeckViewMode.SCROLL_FEED) },
                                    label = {
                                        Text(
                                            if (isUk) "Стрічка (${slides.size})" else "Scroll (${slides.size})",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.ViewAgenda, null, Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("slides_mode_feed")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = viewMode == SlideDeckViewMode.SLIDE,
                                    onClick = { switchSlideViewMode(SlideDeckViewMode.SLIDE) },
                                    label = {
                                        Text(
                                            if (isUk) "Слайд" else "Slide",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Visibility, null, Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("slides_mode_slide")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = viewMode == SlideDeckViewMode.EDIT,
                                    onClick = { switchSlideViewMode(SlideDeckViewMode.EDIT) },
                                    label = {
                                        Text(
                                            if (isUk) "Редактор" else "Edit",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("slides_mode_edit")
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = if (isUk) "Завантаження слайдів..." else "Loading slides...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (viewMode == SlideDeckViewMode.SCROLL_FEED) {
            // ===== FULL-FIDELITY CHROMIUM PRESENTATION SCROLL FEED (ALL SLIDES, PINCH-ZOOM) =====
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isLoadingFeedHtml && feedHtml.isEmpty()) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                } else {
                    OfficeHtmlWebView(
                        html = feedHtml,
                        mediaBaseDir = viewModel.repository.officeMediaDir(doc.id),
                        isDarkBackground = isDarkUi,
                        onSlideClick = { idx ->
                            if (idx in slides.indices) {
                                activeIdx = idx
                                switchSlideViewMode(SlideDeckViewMode.SLIDE)
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("slides_original_webview")
                    )
                }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                        .clickable {
                            slides.add(
                                SlideItem(
                                    title = if (isUk) "Слайд ${slides.size + 1}" else "Slide ${slides.size + 1}",
                                    body = "• ",
                                    themePreset = current?.themePreset ?: SlideThemePreset.WARM_PAPER
                                )
                            )
                            hasUnsavedEdits = true
                            activeIdx = slides.lastIndex
                            viewMode = SlideDeckViewMode.EDIT
                        }
                        .testTag("slide_add_btn_feed")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            text = strings.addSlide,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        } else Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (viewMode == SlideDeckViewMode.EDIT) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(viewport.screenPadding)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Visual Slide Thumbnails Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(slides) { idx, s ->
                    val isSel = idx == activeIdx
                    val thumbPal = slidePaletteFor(s.themePreset)
                    val thumbBg = parseColorHex(s.backgroundColorHex) ?: thumbPal.bg
                    val thumbText = if (thumbBg.luminance() < 0.42f) Color(0xFFF3F5F7) else thumbPal.text
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = thumbBg,
                        border = BorderStroke(
                            width = if (isSel) 2.5.dp else 1.dp,
                            color = if (isSel) MaterialTheme.colorScheme.primary else thumbPal.accent.copy(alpha = 0.45f)
                        ),
                        tonalElevation = if (isSel) 3.dp else 1.dp,
                        modifier = Modifier
                            .width(128.dp)
                            .height(82.dp)
                            .clickable { activeIdx = idx }
                            .testTag("slide_thumb_$idx")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isSel) MaterialTheme.colorScheme.primary else thumbPal.accent.copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) MaterialTheme.colorScheme.onPrimary else thumbPal.accent,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                                if (s.imagePath.isNotBlank() || s.extraImagePaths.isNotEmpty() || s.backgroundImagePath.isNotBlank()) {
                                    Icon(
                                        Icons.Filled.AddPhotoAlternate,
                                        contentDescription = null,
                                        tint = thumbPal.accent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Text(
                                text = s.title.ifBlank { if (isUk) "Слайд ${idx + 1}" else "Slide ${idx + 1}" },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = thumbText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = s.body.replace("\n", " ").ifBlank { "…" },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = thumbText.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .width(96.dp)
                            .height(82.dp)
                            .clickable {
                                slides.add(
                                    SlideItem(
                                        title = if (isUk) "Слайд ${slides.size + 1}" else "Slide ${slides.size + 1}",
                                        body = "• ",
                                        themePreset = current?.themePreset ?: SlideThemePreset.WARM_PAPER
                                    )
                                )
                                hasUnsavedEdits = true
                                activeIdx = slides.lastIndex
                            }
                            .testTag("slide_add_btn")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.addSlide,
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (current != null) {
                val pal = slidePaletteFor(current.themePreset)

                if (viewMode == SlideDeckViewMode.SLIDE) {
                    // ===== SINGLE CHROMIUM FIDELITY SLIDE VIEW =====
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        if (isLoadingSlideHtml && singleSlideHtml.isEmpty()) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        } else if (singleSlideHtml.isNotEmpty()) {
                            OfficeHtmlWebView(
                                html = singleSlideHtml,
                                mediaBaseDir = viewModel.repository.officeMediaDir(doc.id),
                                isDarkBackground = isDarkUi,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .testTag("visual_slide_active")
                            )
                        } else {
                            VisualSlideCanvas(
                                slide = current,
                                slideIndex = activeIdx,
                                totalSlides = slides.size,
                                prefs = prefs,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 820.dp)
                                    .align(Alignment.Center)
                                    .testTag("visual_slide_active")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            enabled = activeIdx > 0,
                            onClick = { activeIdx-- }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, null, Modifier.size(18.dp))
                            Text(if (isUk) "Попередній" else "Prev")
                        }
                        Text(
                            text = "${activeIdx + 1} / ${slides.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Button(
                            enabled = activeIdx < slides.lastIndex,
                            onClick = { activeIdx++ }
                        ) {
                            Text(if (isUk) "Наступний" else "Next")
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, null, Modifier.size(18.dp))
                        }
                    }

                    if (current.notes.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                Modifier
                                    .padding(10.dp)
                                    .heightIn(max = 88.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = strings.pdfTextNote,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = current.notes,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                } else {
                    // ===== TEXT & LAYOUT EDITOR VIEW =====
                    // PRO Layout & Theme Selector Strips
                    if (isPro) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(SlideLayout.entries) { lay ->
                                FilterChip(
                                    selected = current.layout == lay,
                                    onClick = {
                                        hasUnsavedEdits = true
                                        slides[activeIdx] = current.copy(layout = lay)
                                    },
                                    label = { Text(if (isUk) lay.labelUk else lay.labelEn, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(SlideThemePreset.entries) { th ->
                                FilterChip(
                                    selected = current.themePreset == th,
                                    onClick = {
                                        hasUnsavedEdits = true
                                        slides[activeIdx] = current.copy(themePreset = th, backgroundColorHex = "")
                                    },
                                    label = { Text(if (isUk) th.labelUk else th.labelEn, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    // Responsive Editorial Slide Editor Card
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = pal.bg),
                        border = BorderStroke(1.5.dp, pal.accent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${activeIdx + 1} / ${slides.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = prefs.codeFont.fontFamily,
                                    color = pal.muted
                                )
                                Text(
                                    text = if (isUk) current.layout.labelUk else current.layout.labelEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pal.muted
                                )
                            }

                            BasicTextField(
                                value = current.title,
                                onValueChange = {
                                    hasUnsavedEdits = true
                                    slides[activeIdx] = current.copy(title = it)
                                },
                                textStyle = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = prefs.readerFont.fontFamily,
                                    color = pal.accent,
                                    fontWeight = FontWeight.Bold
                                ),
                                cursorBrush = SolidColor(pal.accent),
                                decorationBox = { inner ->
                                    Box(Modifier.fillMaxWidth()) {
                                        if (current.title.isEmpty()) {
                                            Text(
                                                text = if (isUk) "Заголовок слайда..." else "Slide title...",
                                                style = MaterialTheme.typography.headlineSmall.copy(color = pal.muted.copy(alpha = 0.6f))
                                            )
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (isPro && current.layout == SlideLayout.BIG_STAT) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BasicTextField(
                                        value = current.statValue.ifEmpty { "94%" },
                                        onValueChange = {
                                            hasUnsavedEdits = true
                                            slides[activeIdx] = current.copy(statValue = it)
                                        },
                                        textStyle = TextStyle(
                                            fontFamily = prefs.codeFont.fontFamily,
                                            fontSize = 34.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = pal.text
                                        ),
                                        cursorBrush = SolidColor(pal.accent),
                                        modifier = Modifier.width(120.dp)
                                    )
                                    BasicTextField(
                                        value = current.statLabel.ifEmpty { if (isUk) "Ключовий показник" else "Key Metric" },
                                        onValueChange = {
                                            hasUnsavedEdits = true
                                            slides[activeIdx] = current.copy(statLabel = it)
                                        },
                                        textStyle = MaterialTheme.typography.titleMedium.copy(color = pal.muted),
                                        cursorBrush = SolidColor(pal.accent),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            if (isPro && current.layout == SlideLayout.TWO_COLUMN) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    BasicTextField(
                                        value = current.body,
                                        onValueChange = {
                                            hasUnsavedEdits = true
                                            slides[activeIdx] = current.copy(body = it)
                                        },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = prefs.readerFont.fontFamily, color = pal.text),
                                        cursorBrush = SolidColor(pal.accent),
                                        modifier = Modifier.weight(1f).heightIn(min = 120.dp)
                                    )
                                    Box(Modifier.width(1.dp).heightIn(min = 120.dp).background(pal.accent.copy(alpha = 0.25f)))
                                    BasicTextField(
                                        value = current.rightColumnBody,
                                        onValueChange = {
                                            hasUnsavedEdits = true
                                            slides[activeIdx] = current.copy(rightColumnBody = it)
                                        },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = prefs.readerFont.fontFamily, color = pal.text),
                                        cursorBrush = SolidColor(pal.accent),
                                        modifier = Modifier.weight(1f).heightIn(min = 120.dp)
                                    )
                                }
                            } else {
                                val slideBmp = if (current.imagePath.isNotBlank()) {
                                    rememberDecodedLocalBitmap(current.imagePath, maxDimPx = 1100)
                                } else null

                                val bodyField: @Composable (Modifier) -> Unit = { mod ->
                                    BasicTextField(
                                        value = current.body,
                                        onValueChange = {
                                            hasUnsavedEdits = true
                                            slides[activeIdx] = current.copy(body = it)
                                        },
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            fontFamily = prefs.readerFont.fontFamily,
                                            lineHeight = 24.sp,
                                            fontStyle = if (isPro && current.layout == SlideLayout.QUOTE_HERO) FontStyle.Italic else FontStyle.Normal,
                                            color = pal.text
                                        ),
                                        cursorBrush = SolidColor(pal.accent),
                                        decorationBox = { inner ->
                                            Box(Modifier.fillMaxWidth()) {
                                                if (current.body.isEmpty()) {
                                                    Text(
                                                        text = if (isUk) "Текст або пункти слайда..." else "Slide text or bullets...",
                                                        style = MaterialTheme.typography.bodyLarge.copy(color = pal.muted.copy(alpha = 0.6f))
                                                    )
                                                }
                                                inner()
                                            }
                                        },
                                        modifier = mod.heightIn(min = 100.dp)
                                    )
                                }

                                if (slideBmp != null && viewport.sizeClass != ViewportClass.COMPACT) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        bodyField(Modifier.weight(1.1f))
                                        Image(
                                            bitmap = slideBmp.asImageBitmap(),
                                            contentDescription = current.title,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .weight(0.9f)
                                                .heightIn(min = 140.dp, max = 240.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                    }
                                } else {
                                    bodyField(Modifier.fillMaxWidth())
                                    if (slideBmp != null) {
                                        Image(
                                            bitmap = slideBmp.asImageBitmap(),
                                            contentDescription = current.title,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 140.dp, max = 240.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = current.notes,
                        onValueChange = {
                            hasUnsavedEdits = true
                            slides[activeIdx] = current.copy(notes = it)
                        },
                        label = { Text(strings.pdfTextNote) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Slide Actions (Present, Image, Reorder, Duplicate, Delete)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = true,
                            onClick = {
                                if (hasUnsavedEdits) saveNow(showToast = false)
                                presentationMode = true
                            },
                            label = { Text(if (isUk) "Показ слайдів" else "Present") },
                            leadingIcon = { Icon(Icons.Filled.PlayArrow, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("slide_present_chip")
                        )
                    }
                    item {
                        FilterChip(
                            selected = current.imagePath.isNotBlank(),
                            onClick = {
                                slidePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            label = {
                                Text(
                                    if (current.imagePath.isNotBlank()) (if (isUk) "Змінити фото" else "Change Photo")
                                    else (if (isUk) "+ Фото" else "+ Image")
                                )
                            },
                            leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("slide_add_image_btn")
                        )
                    }
                    if (current.imagePath.isNotBlank()) {
                        item {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    hasUnsavedEdits = true
                                    slides[activeIdx] = current.copy(imagePath = "")
                                },
                                label = { Text(if (isUk) "Прибрати фото" else "Remove Photo") }
                            )
                        }
                    }
                    if (isPro) {
                        if (activeIdx > 0) {
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val item = slides.removeAt(activeIdx)
                                        slides.add(activeIdx - 1, item)
                                        activeIdx--
                                        hasUnsavedEdits = true
                                    },
                                    label = { Text("←") }
                                )
                            }
                        }
                        if (activeIdx < slides.lastIndex) {
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val item = slides.removeAt(activeIdx)
                                        slides.add(activeIdx + 1, item)
                                        activeIdx++
                                        hasUnsavedEdits = true
                                    },
                                    label = { Text("→") }
                                )
                            }
                        }
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                slides.add(activeIdx + 1, current.copy(id = UUID.randomUUID().toString()))
                                activeIdx++
                                hasUnsavedEdits = true
                            },
                            label = { Text(strings.copy) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp)) }
                        )
                    }
                    if (slides.size > 1) {
                        item {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    slides.removeAt(activeIdx)
                                    activeIdx = (activeIdx - 1).coerceAtLeast(0)
                                    hasUnsavedEdits = true
                                },
                                label = { Text(strings.delete) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, Modifier.size(16.dp)) }
                            )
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
            plainText = plainText,
            isCodeDocument = false,
            preferCloudGemini = prefs.preferCloudGemini,
            aiState = aiState,
            language = prefs.language,
            onToggleCloudMode = { viewModel.setPreferCloudGemini(it) },
            onPrepare = { viewModel.prepareDocAi(doc.id, doc.title, plainText) },
            onSummarize = { len, cloud -> viewModel.runDocumentSummary(doc.id, doc.title, plainText, len, cloud) },
            onAskQuestion = { q, cloud, _ -> viewModel.askDocumentQuestion(doc.id, doc.title, plainText, q, cloud) },
            onDismiss = { showAiSheet = false }
        )
    }
}

@Composable
private fun VisualSlideCanvas(
    slide: SlideItem,
    slideIndex: Int,
    totalSlides: Int,
    prefs: UserPreferences,
    modifier: Modifier = Modifier
) {
    val pal = slidePaletteFor(slide.themePreset)
    val bgColor = parseColorHex(slide.backgroundColorHex) ?: pal.bg
    val isDarkBg = bgColor.luminance() < 0.42f
    val fallbackTextColor = if (isDarkBg) Color(0xFFF3F5F7) else Color(0xFF1F2421)
    val fallbackMutedColor = if (isDarkBg) Color(0xFFB5BCC4) else Color(0xFF5D5A55)
    val safeAspect = slide.aspectRatio.coerceIn(0.65f, 2.2f)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier.aspectRatio(safeAspect)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
        ) {
            val canvasW = maxWidth
            val canvasH = maxHeight
            val scaleRatio = (canvasW.value / 720f).coerceIn(0.35f, 1.35f)

            // 1. Background image (from slide, layout, or master)
            if (slide.backgroundImagePath.isNotBlank()) {
                val bgBmp = rememberDecodedLocalBitmap(slide.backgroundImagePath, maxDimPx = 1400)
                if (bgBmp != null) {
                    Image(
                        bitmap = bgBmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (slide.elements.isNotEmpty()) {
                // 2. Positioned visual OOXML shapes, images, and tables
                slide.elements.forEach { el ->
                    val boxMod = Modifier
                        .offset(
                            x = canvasW * el.xFrac.coerceIn(0f, 0.96f),
                            y = canvasH * el.yFrac.coerceIn(0f, 0.96f)
                        )
                        .size(
                            width = canvasW * el.wFrac.coerceIn(0.04f, 1f),
                            height = canvasH * el.hFrac.coerceIn(0.04f, 1f)
                        )
                    VisualElementView(
                        element = el,
                        scaleRatio = scaleRatio,
                        fallbackTextColor = fallbackTextColor,
                        fallbackAccentColor = pal.accent,
                        fontFamily = prefs.readerFont.fontFamily,
                        modifier = boxMod
                    )
                }
            } else {
                // 3. Fallback styled visual card for created/legacy slides without explicit coordinates
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(pal.accent)
                        .align(Alignment.TopCenter)
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding((16f * scaleRatio).coerceIn(10f, 24f).dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy((8f * scaleRatio).coerceIn(4f, 12f).dp)
                ) {
                    if (slide.title.isNotBlank()) {
                        Text(
                            text = slide.title,
                            fontFamily = prefs.readerFont.fontFamily,
                            fontSize = (24f * scaleRatio).coerceIn(13f, 28f).sp,
                            lineHeight = (30f * scaleRatio).coerceIn(16f, 34f).sp,
                            fontWeight = FontWeight.Bold,
                            color = pal.accent
                        )
                    }
                    when (slide.layout) {
                        SlideLayout.BIG_STAT -> {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = slide.statValue.ifBlank { "94%" },
                                    fontFamily = prefs.codeFont.fontFamily,
                                    fontSize = (38f * scaleRatio).coerceIn(20f, 44f).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = fallbackTextColor
                                )
                                if (slide.statLabel.isNotBlank()) {
                                    Text(
                                        text = slide.statLabel,
                                        fontSize = (15f * scaleRatio).coerceIn(10f, 18f).sp,
                                        color = fallbackMutedColor,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                            }
                            if (slide.body.isNotBlank()) {
                                Text(
                                    text = slide.body,
                                    fontFamily = prefs.readerFont.fontFamily,
                                    fontSize = (15f * scaleRatio).coerceIn(10f, 18f).sp,
                                    color = fallbackTextColor
                                )
                            }
                        }
                        SlideLayout.TWO_COLUMN -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = slide.body,
                                    fontFamily = prefs.readerFont.fontFamily,
                                    fontSize = (14f * scaleRatio).coerceIn(9.5f, 17f).sp,
                                    color = fallbackTextColor,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = slide.rightColumnBody,
                                    fontFamily = prefs.readerFont.fontFamily,
                                    fontSize = (14f * scaleRatio).coerceIn(9.5f, 17f).sp,
                                    color = fallbackTextColor,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        else -> {
                            val allImages = (listOf(slide.imagePath) + slide.extraImagePaths)
                                .filter { it.isNotBlank() }
                                .distinct()
                            if (allImages.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (slide.body.isNotBlank()) {
                                        Text(
                                            text = slide.body,
                                            fontFamily = prefs.readerFont.fontFamily,
                                            fontSize = (15f * scaleRatio).coerceIn(9.5f, 18f).sp,
                                            lineHeight = (21f * scaleRatio).coerceIn(13f, 25f).sp,
                                            fontStyle = if (slide.layout == SlideLayout.QUOTE_HERO) FontStyle.Italic else FontStyle.Normal,
                                            color = fallbackTextColor,
                                            modifier = Modifier.weight(1.1f)
                                        )
                                    }
                                    val firstBmp = rememberDecodedLocalBitmap(allImages.first(), maxDimPx = 1000)
                                    if (firstBmp != null) {
                                        Image(
                                            bitmap = firstBmp.asImageBitmap(),
                                            contentDescription = slide.title,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .weight(0.9f)
                                                .heightIn(max = canvasH * 0.62f)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                }
                            } else if (slide.body.isNotBlank()) {
                                Text(
                                    text = if (slide.layout == SlideLayout.QUOTE_HERO) "«${slide.body}»" else slide.body,
                                    fontFamily = prefs.readerFont.fontFamily,
                                    fontSize = (16f * scaleRatio).coerceIn(10f, 19f).sp,
                                    lineHeight = (22f * scaleRatio).coerceIn(14f, 26f).sp,
                                    fontStyle = if (slide.layout == SlideLayout.QUOTE_HERO) FontStyle.Italic else FontStyle.Normal,
                                    color = fallbackTextColor
                                )
                            }
                        }
                    }

                    slide.tables.forEach { tbl ->
                        VisualSlideTable(
                            rows = tbl,
                            scaleRatio = scaleRatio,
                            accentColor = pal.accent,
                            textColor = fallbackTextColor,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Subtle slide counter badge
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = (if (isDarkBg) Color.Black else Color.White).copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            ) {
                Text(
                    text = "${slideIndex + 1}/$totalSlides",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = fallbackTextColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun VisualElementView(
    element: SlideVisualElement,
    scaleRatio: Float,
    fallbackTextColor: Color,
    fallbackAccentColor: Color,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    modifier: Modifier = Modifier
) {
    when (element.kind) {
        SlideVisualKind.IMAGE -> {
            val bmp = rememberDecodedLocalBitmap(element.imagePath, maxDimPx = 1100)
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = modifier.clip(RoundedCornerShape(4.dp))
                )
            }
        }
        SlideVisualKind.TABLE -> {
            VisualSlideTable(
                rows = element.tableRows,
                scaleRatio = scaleRatio,
                accentColor = fallbackAccentColor,
                textColor = fallbackTextColor,
                modifier = modifier
            )
        }
        SlideVisualKind.TEXT_SHAPE -> {
            val fillCol = parseColorHex(element.fillColorHex)
            val strokeCol = parseColorHex(element.borderColorHex)
            val txtCol = parseColorHex(element.textColorHex) ?: when {
                fillCol != null && fillCol.alpha > 0.4f -> {
                    if (fillCol.luminance() < 0.45f) Color(0xFFF4F6F8) else Color(0xFF1E2225)
                }
                else -> fallbackTextColor
            }
            val shape = when (element.shapeType.lowercase()) {
                "ellipse", "oval" -> CircleShape
                "roundrect", "round1rect", "round2samerec" -> RoundedCornerShape(8.dp)
                else -> RoundedCornerShape(3.dp)
            }
            Surface(
                shape = shape,
                color = fillCol ?: Color.Transparent,
                border = strokeCol?.let { BorderStroke(1.dp, it) },
                modifier = modifier
            ) {
                if (element.text.isNotBlank()) {
                    val textAlign = when (element.align) {
                        BlockAlign.CENTER -> TextAlign.Center
                        BlockAlign.END -> TextAlign.End
                        BlockAlign.JUSTIFY -> TextAlign.Justify
                        BlockAlign.START -> TextAlign.Start
                    }
                    val scaledSp = (element.fontSizeSp * scaleRatio).coerceIn(8.5f, 30f)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = (6f * scaleRatio).coerceIn(2f, 10f).dp, vertical = 2.dp),
                        contentAlignment = when (element.align) {
                            BlockAlign.CENTER -> Alignment.Center
                            BlockAlign.END -> Alignment.TopEnd
                            BlockAlign.START, BlockAlign.JUSTIFY -> Alignment.TopStart
                        }
                    ) {
                        Text(
                            text = element.text,
                            fontFamily = fontFamily,
                            fontSize = scaledSp.sp,
                            lineHeight = (scaledSp * 1.25f).sp,
                            fontWeight = if (element.isBold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (element.isItalic) FontStyle.Italic else FontStyle.Normal,
                            textAlign = textAlign,
                            color = txtCol,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun VisualSlideTable(
    rows: List<List<String>>,
    scaleRatio: Float,
    accentColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    if (rows.isEmpty()) return
    val cellSp = (11.5f * scaleRatio).coerceIn(7.5f, 13f).sp
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = textColor.copy(alpha = 0.05f),
        border = BorderStroke(0.8.dp, textColor.copy(alpha = 0.22f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            rows.take(12).forEachIndexed { rIdx, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (rIdx == 0) accentColor.copy(alpha = 0.18f) else Color.Transparent)
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    row.forEach { cell ->
                        Text(
                            text = cell,
                            fontSize = cellSp,
                            lineHeight = (cellSp.value * 1.2f).sp,
                            fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = textColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (rIdx < rows.lastIndex) {
                    HorizontalDivider(color = textColor.copy(alpha = 0.14f), thickness = 0.5.dp)
                }
            }
        }
    }
}
