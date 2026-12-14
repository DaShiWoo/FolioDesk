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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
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
import com.example.ui.components.DocAiModalSheet
import com.example.ui.components.HighlightDot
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
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    val folioColors = LocalFolioColors.current
    val viewport = LocalViewportMetrics.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isUk = prefs.language == AppLanguage.UK
    val isPro = prefs.officeProMode

    val blocks = remember(doc.id) { mutableStateListOf<RichBlock>() }
    val undoStack = remember(doc.id) { mutableStateListOf<List<RichBlock>>() }
    val redoStack = remember(doc.id) { mutableStateListOf<List<RichBlock>>() }
    var docFontProfile by remember(doc.id) { mutableStateOf<DocumentFontProfile?>(null) }
    val customFonts by viewModel.customImportedFonts.collectAsStateWithLifecycle()
    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var selectedIdx by remember(doc.id) { mutableIntStateOf(0) }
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
        isLoading = false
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
    }

    fun saveNow() {
        scope.launch {
            viewModel.repository.saveRichBlocks(doc, blocks.toList())
            viewModel.postMessage(strings.saved)
        }
    }

    fun updateSelected(recordUndo: Boolean = true, transform: (RichBlock) -> RichBlock) {
        if (selectedIdx in blocks.indices) {
            if (recordUndo) pushUndoSnapshot()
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
                        IconButton(onClick = { saveNow(); onBack() }) {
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
                                    onClick = { showExportMenu = false; saveNow(); onOpenInReader() }
                                )
                                DropdownMenuItem(text = { Text("Word (.docx)") }, onClick = { showExportMenu = false; saveNow(); onExportRequest("docx") })
                                DropdownMenuItem(text = { Text(strings.exportPdf) }, onClick = { showExportMenu = false; saveNow(); onExportRequest("pdf") })
                                DropdownMenuItem(text = { Text(strings.exportMd) }, onClick = { showExportMenu = false; saveNow(); onExportRequest("md") })
                                DropdownMenuItem(text = { Text(strings.exportTxt) }, onClick = { showExportMenu = false; saveNow(); onExportRequest("txt") })
                            }
                        }
                    }
                )

                // ===== PRO WORD RIBBON (Tables, Page Break, Outline, Find & Replace, Templates, Undo/Redo) =====
                if (isPro) {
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
            Column(modifier = Modifier.fillMaxWidth().imePadding()) {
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
                                                val cols = rows.firstOrNull()?.size ?: 2
                                                blocks[idx] = block.copy(tableRows = rows + listOf(List(cols) { "" }))
                                            },
                                            label = { Text(if (isUk) "+ Ряд" else "+ Row", style = MaterialTheme.typography.labelSmall) }
                                        )
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                blocks[idx] = block.copy(tableRows = rows.map { it + "" })
                                            },
                                            label = { Text(if (isUk) "+ Ст." else "+ Col", style = MaterialTheme.typography.labelSmall) }
                                        )
                                        if (rows.size > 1) {
                                            FilterChip(
                                                selected = false,
                                                onClick = { blocks[idx] = block.copy(tableRows = rows.dropLast(1)) },
                                                label = { Text(if (isUk) "− Ряд" else "− Row", style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                        if ((rows.firstOrNull()?.size ?: 0) > 1) {
                                            FilterChip(
                                                selected = false,
                                                onClick = { blocks[idx] = block.copy(tableRows = rows.map { it.dropLast(1) }) },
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

    val slides = remember(doc.id) { mutableStateListOf<SlideItem>() }
    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var activeIdx by remember(doc.id) { mutableIntStateOf(0) }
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
                    viewModel.postMessage(if (isUk) "Фото додано на слайд" else "Image added to slide")
                }
            }
        }
    }

    BackHandler {
        if (presentationMode) presentationMode = false else onBack()
    }

    LaunchedEffect(doc.id) {
        isLoading = true
        slides.clear()
        slides.addAll(viewModel.repository.loadSlideDeck(doc).slides)
        activeIdx = 0
        isLoading = false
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

    fun saveNow() {
        scope.launch {
            viewModel.repository.saveSlideDeck(doc, SlideDeckData(slides.toList()))
            viewModel.postMessage(strings.saved)
        }
    }

    // ===== FULL-SCREEN SLIDESHOW PRESENTATION MODE =====
    if (presentationMode && current != null) {
        val pal = slidePaletteFor(current.themePreset)
        val mins = elapsedSec / 60
        val secs = elapsedSec % 60
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(pal.bg)
                .padding(20.dp)
        ) {
            // Slide body rendered cleanly in presentation layout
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
                    color = pal.muted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (current.notes.isNotBlank()) {
                        OutlinedButton(onClick = { showPresenterNotes = !showPresenterNotes }) {
                            Text(if (isUk) "Нотатки" else "Notes", color = pal.text)
                        }
                    }
                    IconButton(onClick = { presentationMode = false }) {
                        Icon(Icons.Filled.Close, strings.cancel, tint = pal.text)
                    }
                }
            }

            if (showPresenterNotes && current.notes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.72f),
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
                    Icon(Icons.AutoMirrored.Filled.NavigateBefore, null, tint = pal.text)
                    Text(if (isUk) "Назад" else "Prev", color = pal.text)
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
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                navigationIcon = {
                    IconButton(onClick = { saveNow(); onBack() }) {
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
                        IconButton(onClick = { presentationMode = true }, modifier = Modifier.testTag("slides_present_btn")) {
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
                            DropdownMenuItem(text = { Text("PowerPoint (.pptx)") }, onClick = { showExportMenu = false; saveNow(); onExportRequest("pptx") })
                            DropdownMenuItem(text = { Text(strings.exportPdf) }, onClick = { showExportMenu = false; saveNow(); onExportRequest("pdf") })
                        }
                    }
                }
            )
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
        } else Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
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
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = thumbPal.bg,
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
                                if (s.imagePath.isNotBlank()) {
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
                                color = thumbPal.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = s.body.replace("\n", " ").ifBlank { "…" },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = thumbPal.muted,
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

                // PRO Layout & Theme Selector Strips
                if (isPro) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(SlideLayout.entries) { lay ->
                            FilterChip(
                                selected = current.layout == lay,
                                onClick = { slides[activeIdx] = current.copy(layout = lay) },
                                label = { Text(if (isUk) lay.labelUk else lay.labelEn, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(SlideThemePreset.entries) { th ->
                            FilterChip(
                                selected = current.themePreset == th,
                                onClick = { slides[activeIdx] = current.copy(themePreset = th) },
                                label = { Text(if (isUk) th.labelUk else th.labelEn, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                // Responsive Editorial Slide Canvas (adapts height to content so text never clips)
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
                            onValueChange = { slides[activeIdx] = current.copy(title = it) },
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
                                    onValueChange = { slides[activeIdx] = current.copy(statValue = it) },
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
                                    onValueChange = { slides[activeIdx] = current.copy(statLabel = it) },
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
                                    onValueChange = { slides[activeIdx] = current.copy(body = it) },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = prefs.readerFont.fontFamily, color = pal.text),
                                    cursorBrush = SolidColor(pal.accent),
                                    modifier = Modifier.weight(1f).heightIn(min = 120.dp)
                                )
                                Box(Modifier.width(1.dp).heightIn(min = 120.dp).background(pal.accent.copy(alpha = 0.25f)))
                                BasicTextField(
                                    value = current.rightColumnBody,
                                    onValueChange = { slides[activeIdx] = current.copy(rightColumnBody = it) },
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
                                    onValueChange = { slides[activeIdx] = current.copy(body = it) },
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

                // Slide Actions (Present, Image, Reorder, Duplicate, Delete)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = true,
                            onClick = { presentationMode = true },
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
                                onClick = { slides[activeIdx] = current.copy(imagePath = "") },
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
                                },
                                label = { Text(strings.delete) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, Modifier.size(16.dp)) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = current.notes,
                    onValueChange = { slides[activeIdx] = current.copy(notes = it) },
                    label = { Text(strings.pdfTextNote) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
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
