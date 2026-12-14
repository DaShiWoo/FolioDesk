package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PivotTableChart
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DocumentEntity
import com.example.data.preferences.UserPreferences
import com.example.engine.CellHorizontalAlign
import com.example.engine.CellNumberFormat
import com.example.engine.CellStyle
import com.example.engine.ChartKind
import com.example.engine.ConditionalFormatConfig
import com.example.engine.ConditionalFormatMode
import com.example.engine.ExcelProEngine
import com.example.engine.NativePivotTableInfo
import com.example.engine.OfficeDocumentEngine
import com.example.engine.PivotAggregation
import com.example.engine.PivotTableConfig
import com.example.engine.SheetData
import com.example.engine.WorkbookData
import com.example.ui.components.DocAiModalSheet
import com.example.ui.components.HighlightDot
import com.example.ui.components.OfficeModeTogglePill
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalViewportMetrics
import com.example.viewmodel.DocAiUiState
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private enum class ExcelRibbonTab { HOME, FORMULAS, PIVOT, CHARTS, DATA }

private fun parseHexColorSafe(hex: String): Color? {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return null
    return runCatching {
        val value = clean.toLong(16)
        if (clean.length == 6) Color((0xFF000000L or value).toInt())
        else Color(value.toInt())
    }.getOrNull()
}

/**
 * Dual-Mode Spreadsheet Studio (.xlsx / .csv):
 * - Simple Mode: lightweight mobile grid + formula bar + sheet tabs.
 * - Full Pro Office Mode: 55+ Excel functions (fx picker, AutoSum), 1D & 2D Cross-Tab Pivot Tables,
 *   native Canvas Bar/Line/Pie Charts, Sort & Live Filter, Conditional Formatting (Heatmap / Data Bars / Threshold),
 *   Cell Styling & Number Formatting, Freeze Panes, Find & Replace, Remove Duplicates, Transpose, Undo/Redo, and Live Status Bar Stats.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpreadsheetEditorScreen(
    doc: DocumentEntity,
    prefs: UserPreferences,
    aiState: DocAiUiState,
    viewModel: FolioViewModel,
    onExportRequest: (ext: String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    val viewport = LocalViewportMetrics.current
    val scope = rememberCoroutineScope()
    val isUk = prefs.language == AppLanguage.UK
    val isPro = prefs.officeProMode

    var workbook by remember(doc.id) { mutableStateOf(WorkbookData(listOf(SheetData("Sheet1", List(8) { List(5) { "" } })))) }
    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var activeSheetIdx by remember(doc.id) { mutableIntStateOf(0) }
    var selectedRow by remember(doc.id) { mutableIntStateOf(0) }
    var selectedCol by remember(doc.id) { mutableIntStateOf(0) }
    var activeRibbonTab by remember { mutableStateOf(ExcelRibbonTab.HOME) }

    // Undo / Redo history
    val undoStack = remember(doc.id) { mutableStateListOf<WorkbookData>() }
    val redoStack = remember(doc.id) { mutableStateListOf<WorkbookData>() }
    var clipboardCellRaw by remember { mutableStateOf<String?>(null) }

    // Live Auto-Filter state (non-destructive view filter)
    var filterQuery by remember(doc.id) { mutableStateOf("") }
    var filterColumnIdx by remember(doc.id) { mutableIntStateOf(-1) } // -1 = any column

    // Grid scroll controllers & navigation state
    val lazyListState = rememberLazyListState()
    val hScroll = rememberScrollState()
    val density = LocalDensity.current

    // Modals & menus
    var showAiSheet by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showFormulaPicker by remember { mutableStateOf(false) }
    var showPivotModal by remember { mutableStateOf(false) }
    var showChartModal by remember { mutableStateOf(false) }
    var showCondFormatModal by remember { mutableStateOf(false) }
    var showFindReplaceDialog by remember { mutableStateOf(false) }
    var showRenameSheetDialog by remember { mutableStateOf(false) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var showGoToDialog by remember { mutableStateOf(false) }
    var activePivotMeta by remember { mutableStateOf<NativePivotTableInfo?>(null) }

    LaunchedEffect(doc.id) {
        isLoading = true
        workbook = viewModel.repository.loadWorkbook(doc)
        activeSheetIdx = 0
        selectedRow = 0
        selectedCol = 0
        undoStack.clear()
        redoStack.clear()
        isLoading = false
    }

    val currentSheet = workbook.sheets.getOrElse(activeSheetIdx) { workbook.sheets.first() }
    val selectedRaw = currentSheet.rows.getOrNull(selectedRow)?.getOrNull(selectedCol).orEmpty()
    val cellKey = "$selectedRow:$selectedCol"
    val selectedFormulaNote = currentSheet.cellFormulas[cellKey]?.takeIf { it != selectedRaw }
    val selectedStyle = currentSheet.cellStyles[cellKey] ?: CellStyle()
    val cellRefLabel = "${OfficeDocumentEngine.colIndexToName(selectedCol)}${selectedRow + 1}"

    // Single-pass memoized evaluation cache across the active sheet
    val evalCache = remember(currentSheet, workbook) {
        ExcelProEngine.precomputeSheetCache(currentSheet, workbook)
    }

    fun colWidthFor(cIdx: Int): androidx.compose.ui.unit.Dp {
        val rawPx = currentSheet.colWidthsPx[cIdx] ?: if (isPro) 122 else 116
        return viewport.scaledDp(rawPx.toFloat().coerceIn(82f, 220f))
    }

    fun evalCellFast(rIdx: Int, cIdx: Int, raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("=")) return raw
        return evalCache["${currentSheet.name}:$rIdx:$cIdx"]
            ?: ExcelProEngine.evaluateCell(raw, currentSheet, workbook, 0, rIdx, cIdx)
    }

    // Precompute visible row indices when live Auto-Filter is active
    val visibleRowIndices = remember(currentSheet, workbook, evalCache, filterQuery, filterColumnIdx) {
        if (filterQuery.isBlank()) {
            currentSheet.rows.indices.toList()
        } else {
            val q = filterQuery.trim().lowercase()
            currentSheet.rows.indices.filter { rIdx ->
                if (rIdx == 0) true
                else {
                    val row = currentSheet.rows[rIdx]
                    if (filterColumnIdx in row.indices) {
                        evalCellFast(rIdx, filterColumnIdx, row[filterColumnIdx]).lowercase().contains(q)
                    } else {
                        row.withIndex().any { (ci, raw) -> evalCellFast(rIdx, ci, raw).lowercase().contains(q) }
                    }
                }
            }
        }
    }

    val rowsToRender = remember(isPro, currentSheet.freezeHeaderRow, visibleRowIndices) {
        if (isPro && currentSheet.freezeHeaderRow) {
            visibleRowIndices.filter { it != 0 }
        } else {
            visibleRowIndices
        }
    }

    fun navigateToCell(targetSheetIdx: Int, r: Int, c: Int) {
        val safeSheet = targetSheetIdx.coerceIn(0, workbook.sheets.lastIndex.coerceAtLeast(0))
        val targetSheet = workbook.sheets[safeSheet]
        val maxR = targetSheet.rows.lastIndex.coerceAtLeast(0)
        val maxC = ((targetSheet.rows.maxOfOrNull { it.size } ?: 1) - 1).coerceAtLeast(0)
        val safeR = r.coerceIn(0, maxR)
        val safeC = c.coerceIn(0, maxC)
        if (safeSheet != activeSheetIdx) {
            activeSheetIdx = safeSheet
            filterQuery = ""
        }
        selectedRow = safeR
        selectedCol = safeC
        scope.launch {
            val listIdx = if (safeSheet == activeSheetIdx) {
                rowsToRender.indexOf(safeR).takeIf { it >= 0 } ?: safeR
            } else safeR
            runCatching { lazyListState.animateScrollToItem(listIdx.coerceAtLeast(0)) }

            val startCol = if (isPro && targetSheet.freezeFirstCol) 1 else 0
            var offsetDp = 0.dp
            for (ci in startCol until safeC) {
                val w = targetSheet.colWidthsPx[ci] ?: if (isPro) 122 else 116
                offsetDp += viewport.scaledDp(w.toFloat().coerceIn(82f, 220f))
            }
            val offsetPx = with(density) { offsetDp.toPx() }.roundToInt()
            runCatching { hScroll.animateScrollTo(offsetPx.coerceAtLeast(0)) }
        }
    }

    fun commitWorkbook(newWorkbook: WorkbookData, recordUndo: Boolean = true) {
        if (recordUndo) {
            undoStack.add(workbook)
            if (undoStack.size > 30) undoStack.removeAt(0)
            redoStack.clear()
        }
        workbook = newWorkbook
    }

    fun updateActiveSheet(recordUndo: Boolean = true, transform: (SheetData) -> SheetData) {
        val nextSheets = workbook.sheets.toMutableList()
        if (activeSheetIdx in nextSheets.indices) {
            nextSheets[activeSheetIdx] = transform(nextSheets[activeSheetIdx])
            commitWorkbook(workbook.copy(sheets = nextSheets), recordUndo = recordUndo)
        }
    }

    fun updateCell(r: Int, c: Int, newVal: String, recordUndo: Boolean = false) {
        updateActiveSheet(recordUndo = recordUndo) { sheet ->
            val nextRows = sheet.rows.mapIndexed { rIdx, row ->
                if (rIdx == r) {
                    val padded = if (c >= row.size) row + List(c - row.size + 1) { "" } else row
                    padded.mapIndexed { cIdx, v -> if (cIdx == c) newVal else v }
                } else row
            }
            sheet.copy(rows = nextRows)
        }
    }

    fun updateCellStyle(transform: (CellStyle) -> CellStyle) {
        updateActiveSheet(recordUndo = true) { sheet ->
            val nextMap = sheet.cellStyles.toMutableMap()
            val prev = nextMap[cellKey] ?: CellStyle()
            nextMap[cellKey] = transform(prev)
            sheet.copy(cellStyles = nextMap)
        }
    }

    fun saveNow() {
        scope.launch {
            viewModel.repository.saveWorkbook(doc, workbook)
            viewModel.postMessage(strings.saved)
        }
    }

    val plainTextForAi = remember(workbook) {
        workbook.sheets.joinToString("\n\n") { s ->
            val cache = ExcelProEngine.precomputeSheetCache(s, workbook)
            "${s.name}:\n" + s.rows.mapIndexed { rIdx, r ->
                r.mapIndexed { cIdx, cell ->
                    if (cell.trimStart().startsWith("=")) {
                        cache["${s.name}:$rIdx:$cIdx"] ?: ExcelProEngine.evaluateCell(cell, s, workbook, 0, rIdx, cIdx)
                    } else cell
                }.joinToString(" | ")
            }.joinToString("\n")
        }
    }

    // Numeric range min/max for conditional formatting (Heatmap / Data Bars)
    val condColBounds = remember(currentSheet, evalCache, currentSheet.conditionalFormat) {
        val cf = currentSheet.conditionalFormat
        if (cf.mode == ConditionalFormatMode.NONE) null
        else {
            val vals = mutableListOf<Double>()
            currentSheet.rows.drop(1).forEachIndexed { rOff, row ->
                val rIdx = rOff + 1
                row.forEachIndexed { cIdx, raw ->
                    if (cf.columnIndex == -1 || cf.columnIndex == cIdx) {
                        evalCellFast(rIdx, cIdx, raw)
                            .replace(",", ".").toDoubleOrNull()?.let { vals.add(it) }
                    }
                }
            }
            if (vals.isEmpty()) null else (vals.minOrNull() ?: 0.0) to (vals.maxOrNull() ?: 1.0)
        }
    }

    val quickStats = remember(currentSheet, evalCache, selectedCol, isPro) {
        if (!isPro) emptyMap() else ExcelProEngine.columnQuickStats(currentSheet, workbook, selectedCol, evalCache)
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
                title = {
                    Text(
                        text = doc.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium
                    )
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
                    IconButton(onClick = { showAiSheet = true }) {
                        Icon(Icons.Filled.AutoAwesome, strings.docAiTab, tint = MaterialTheme.colorScheme.primary)
                    }
                    Box {
                        IconButton(onClick = { showExportMenu = true }) { Icon(Icons.Filled.Share, strings.export) }
                        DropdownMenu(expanded = showExportMenu, onDismissRequest = { showExportMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Excel (.xlsx)") },
                                onClick = { showExportMenu = false; saveNow(); onExportRequest("xlsx") }
                            )
                            DropdownMenuItem(
                                text = { Text("CSV (.csv)") },
                                onClick = { showExportMenu = false; saveNow(); onExportRequest("csv") }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.exportPdf) },
                                onClick = { showExportMenu = false; saveNow(); onExportRequest("pdf") }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (isPro) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val colLetter = OfficeDocumentEngine.colIndexToName(selectedCol)
                        if (quickStats.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                item {
                                    Text(
                                        text = "$colLetter:",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                quickStats.entries.forEach { (k, v) ->
                                    item {
                                        Text(
                                            text = "$k $v",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = prefs.codeFont.fontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = if (isUk) "Клітинка $cellRefLabel • Рядків: ${visibleRowIndices.size}/${currentSheet.rows.size}"
                                else "Cell $cellRefLabel • Rows: ${visibleRowIndices.size}/${currentSheet.rows.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (filterQuery.isNotBlank()) {
                            TextButton(
                                onClick = { filterQuery = ""; filterColumnIdx = -1 },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = if (isUk) "Скинути фільтр" else "Clear Filter",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            // ===== PRO OFFICE RIBBON (only visible in Full Pro Mode) =====
            if (isPro) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        // Ribbon Category Tabs
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val tabs = listOf(
                                Triple(ExcelRibbonTab.HOME, if (isUk) "Головна" else "Home", Icons.Filled.TableChart),
                                Triple(ExcelRibbonTab.FORMULAS, if (isUk) "Формули fx" else "Formulas", Icons.Filled.Functions),
                                Triple(ExcelRibbonTab.PIVOT, if (isUk) "Зведена" else "Pivot", Icons.Filled.PivotTableChart),
                                Triple(ExcelRibbonTab.CHARTS, if (isUk) "Діаграми" else "Charts", Icons.Filled.BarChart),
                                Triple(ExcelRibbonTab.DATA, if (isUk) "Дані" else "Data", Icons.Filled.FilterList)
                            )
                            items(tabs) { (tab, label, icon) ->
                                FilterChip(
                                    selected = activeRibbonTab == tab,
                                    onClick = {
                                        activeRibbonTab = tab
                                        if (tab == ExcelRibbonTab.PIVOT) showPivotModal = true
                                        if (tab == ExcelRibbonTab.CHARTS) showChartModal = true
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(icon, null, Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("excel_ribbon_${tab.name.lowercase()}")
                                )
                            }
                        }

                        // Contextual Ribbon Tool Strip
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when (activeRibbonTab) {
                                ExcelRibbonTab.HOME -> {
                                    item {
                                        IconButton(
                                            enabled = undoStack.isNotEmpty(),
                                            onClick = {
                                                if (undoStack.isNotEmpty()) {
                                                    redoStack.add(workbook)
                                                    workbook = undoStack.removeAt(undoStack.lastIndex)
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.AutoMirrored.Filled.Undo, strings.undo, Modifier.size(18.dp)) }
                                    }
                                    item {
                                        IconButton(
                                            enabled = redoStack.isNotEmpty(),
                                            onClick = {
                                                if (redoStack.isNotEmpty()) {
                                                    undoStack.add(workbook)
                                                    workbook = redoStack.removeAt(redoStack.lastIndex)
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.AutoMirrored.Filled.Redo, strings.redo, Modifier.size(18.dp)) }
                                    }
                                    item {
                                        IconButton(
                                            onClick = {
                                                clipboardCellRaw = selectedRaw
                                                viewModel.postMessage(if (isUk) "Скопійовано $cellRefLabel" else "Copied $cellRefLabel")
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.Filled.ContentCopy, strings.copy, Modifier.size(18.dp)) }
                                    }
                                    item {
                                        IconButton(
                                            enabled = clipboardCellRaw != null,
                                            onClick = {
                                                clipboardCellRaw?.let { updateCell(selectedRow, selectedCol, it, recordUndo = true) }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) { Icon(Icons.Filled.ContentPaste, if (isUk) "Вставити" else "Paste", Modifier.size(18.dp)) }
                                    }
                                    item {
                                        FilterChip(
                                            selected = selectedStyle.bold,
                                            onClick = { updateCellStyle { it.copy(bold = !it.bold) } },
                                            label = { Icon(Icons.Filled.FormatBold, "Bold", Modifier.size(16.dp)) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = selectedStyle.italic,
                                            onClick = { updateCellStyle { it.copy(italic = !it.italic) } },
                                            label = { Icon(Icons.Filled.FormatItalic, "Italic", Modifier.size(16.dp)) }
                                        )
                                    }
                                    item {
                                        val nextAlign = when (selectedStyle.align) {
                                            CellHorizontalAlign.AUTO, CellHorizontalAlign.LEFT -> CellHorizontalAlign.CENTER
                                            CellHorizontalAlign.CENTER -> CellHorizontalAlign.RIGHT
                                            CellHorizontalAlign.RIGHT -> CellHorizontalAlign.LEFT
                                        }
                                        val alignIcon = when (selectedStyle.align) {
                                            CellHorizontalAlign.CENTER -> Icons.Filled.FormatAlignCenter
                                            CellHorizontalAlign.RIGHT -> Icons.AutoMirrored.Filled.FormatAlignRight
                                            else -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                        }
                                        IconButton(onClick = { updateCellStyle { it.copy(align = nextAlign) } }, modifier = Modifier.size(36.dp)) {
                                            Icon(alignIcon, strings.textAlign, Modifier.size(18.dp))
                                        }
                                    }
                                    // Cell Fill Color palette
                                    val fills = listOf("" to Color(0xFFFFFFFF), "#FBF3C1" to Color(0xFFFBF3C1), "#D7EFE0" to Color(0xFFD7EFE0), "#FADBD8" to Color(0xFFFADBD8), "#D6EAF8" to Color(0xFFD6EAF8))
                                    items(fills) { (hex, clr) ->
                                        HighlightDot(clr, selectedStyle.fillColorHex == hex, hex.ifEmpty { "None" }) {
                                            updateCellStyle { it.copy(fillColorHex = hex) }
                                        }
                                    }
                                    // Number Formats
                                    items(CellNumberFormat.entries) { fmt ->
                                        FilterChip(
                                            selected = selectedStyle.numberFormat == fmt,
                                            onClick = { updateCellStyle { it.copy(numberFormat = fmt) } },
                                            label = { Text(if (isUk) fmt.labelUk else fmt.labelEn, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                updateActiveSheet { s ->
                                                    val cols = (s.rows.firstOrNull()?.size ?: 4)
                                                    val insertIdx = (selectedRow + 1).coerceIn(0, s.rows.size)
                                                    val m = s.rows.toMutableList()
                                                    m.add(insertIdx, List(cols) { "" })
                                                    s.copy(rows = m)
                                                }
                                            },
                                            label = { Text(if (isUk) "+ Рядок" else "+ Row", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                updateActiveSheet { s ->
                                                    if (s.rows.size <= 1) s
                                                    else {
                                                        val m = s.rows.toMutableList()
                                                        if (selectedRow in m.indices) m.removeAt(selectedRow)
                                                        selectedRow = selectedRow.coerceIn(0, (m.lastIndex).coerceAtLeast(0))
                                                        s.copy(rows = m)
                                                    }
                                                }
                                            },
                                            label = { Text(if (isUk) "− Рядок" else "− Row", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                updateActiveSheet { s ->
                                                    val insertC = (selectedCol + 1).coerceAtLeast(0)
                                                    s.copy(rows = s.rows.map { r ->
                                                        val m = r.toMutableList()
                                                        m.add(insertC.coerceAtMost(m.size), "")
                                                        m
                                                    })
                                                }
                                            },
                                            label = { Text(if (isUk) "+ Стовп." else "+ Col", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                updateActiveSheet { s ->
                                                    val maxC = s.rows.maxOfOrNull { it.size } ?: 1
                                                    if (maxC <= 1) s
                                                    else {
                                                        val next = s.rows.map { r ->
                                                            if (selectedCol in r.indices) r.filterIndexed { idx, _ -> idx != selectedCol } else r
                                                        }
                                                        selectedCol = selectedCol.coerceIn(0, (maxC - 2).coerceAtLeast(0))
                                                        s.copy(rows = next)
                                                    }
                                                }
                                            },
                                            label = { Text(if (isUk) "− Стовп." else "− Col", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }

                                ExcelRibbonTab.FORMULAS -> {
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                val colL = OfficeDocumentEngine.colIndexToName(selectedCol)
                                                val endRow = (selectedRow).coerceAtLeast(2)
                                                updateCell(selectedRow, selectedCol, "=SUM(${colL}2:${colL}$endRow)", recordUndo = true)
                                            },
                                            label = { Text("Σ AutoSum", style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("excel_autosum_btn")
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = { showFormulaPicker = true },
                                            label = { Text(if (isUk) "Усі 55+ функцій (fx)" else "All 55+ Functions (fx)", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.Functions, null, Modifier.size(15.dp)) },
                                            modifier = Modifier.testTag("excel_fx_catalog_btn")
                                        )
                                    }
                                    val quickFns = listOf(
                                        "AVERAGE" to "=AVERAGE(B2:B10)",
                                        "IF" to "=IF(B2>0, \"Так\", \"Ні\")",
                                        "SUMIF" to "=SUMIF(A2:A10, \"Категорія\", B2:B10)",
                                        "VLOOKUP" to "=VLOOKUP(A2, A2:D10, 2, FALSE)",
                                        "XLOOKUP" to "=XLOOKUP(A2, A2:A10, B2:B10, \"-\")",
                                        "IFERROR" to "=IFERROR(B2/C2, 0)"
                                    )
                                    items(quickFns) { (lbl, tmpl) ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { updateCell(selectedRow, selectedCol, tmpl, recordUndo = true) },
                                            label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }

                                ExcelRibbonTab.PIVOT -> {
                                    item {
                                        FilterChip(
                                            selected = true,
                                            onClick = { showPivotModal = true },
                                            label = { Text(if (isUk) "Конструктор Зведеної таблиці" else "Pivot Table Builder", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.PivotTableChart, null, Modifier.size(15.dp)) },
                                            modifier = Modifier.testTag("excel_open_pivot_btn")
                                        )
                                    }
                                    item {
                                        Text(
                                            text = if (isUk) "Групування, матриця (рядки × стовпці), SUM/AVG/COUNT/% та новий аркуш"
                                            else "Group rows × columns with SUM/AVG/COUNT/% and insert as new sheet",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                ExcelRibbonTab.CHARTS -> {
                                    item {
                                        FilterChip(
                                            selected = true,
                                            onClick = { showChartModal = true },
                                            label = { Text(if (isUk) "Побудувати діаграму (Bar / Line / Pie)" else "Build Chart (Bar / Line / Pie)", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.BarChart, null, Modifier.size(15.dp)) },
                                            modifier = Modifier.testTag("excel_open_chart_btn")
                                        )
                                    }
                                }

                                ExcelRibbonTab.DATA -> {
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                updateActiveSheet { ExcelProEngine.sortSheetByColumn(it, workbook, selectedCol, ascending = true) }
                                                viewModel.postMessage(if (isUk) "Відсортовано A→Z / ↑" else "Sorted Ascending")
                                            },
                                            label = { Text(if (isUk) "Сорт ↑" else "Sort ↑", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.SortByAlpha, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                updateActiveSheet { ExcelProEngine.sortSheetByColumn(it, workbook, selectedCol, ascending = false) }
                                                viewModel.postMessage(if (isUk) "Відсортовано Z→A / ↓" else "Sorted Descending")
                                            },
                                            label = { Text(if (isUk) "Сорт ↓" else "Sort ↓", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = filterQuery.isNotBlank(),
                                            onClick = { showFilterDialog = true },
                                            label = { Text(if (isUk) "Фільтр" else "Filter", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.FilterList, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = currentSheet.conditionalFormat.mode != ConditionalFormatMode.NONE,
                                            onClick = { showCondFormatModal = true },
                                            label = { Text(if (isUk) "Умовне форм." else "Cond. Format", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = currentSheet.freezeHeaderRow,
                                            onClick = { updateActiveSheet { it.copy(freezeHeaderRow = !it.freezeHeaderRow) } },
                                            label = { Text(if (isUk) "Закріпити 1-й ряд." else "Freeze Row 1", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = currentSheet.freezeFirstCol,
                                            onClick = { updateActiveSheet { it.copy(freezeFirstCol = !it.freezeFirstCol) } },
                                            label = { Text(if (isUk) "Закріпити ст. A" else "Freeze Col A", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = { showFindReplaceDialog = true },
                                            label = { Text(if (isUk) "Пошук і заміна" else "Find & Replace", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                var removedCount = 0
                                                updateActiveSheet { s ->
                                                    val (deduped, removed) = ExcelProEngine.removeDuplicateRows(s)
                                                    removedCount = removed
                                                    deduped
                                                }
                                                viewModel.postMessage(
                                                    if (isUk) "Видалено дублікатів: $removedCount" else "Removed duplicates: $removedCount"
                                                )
                                            },
                                            label = { Text(if (isUk) "Прибрати дублі" else "Dedupe", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                updateActiveSheet { ExcelProEngine.transposeSheet(it) }
                                                selectedRow = 0; selectedCol = 0
                                            },
                                            label = { Text(if (isUk) "Транспонувати" else "Transpose", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.SwapHoriz, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = false,
                                            onClick = { showRenameSheetDialog = true },
                                            label = { Text(if (isUk) "Перейм. аркуш" else "Rename Sheet", style = MaterialTheme.typography.labelSmall) },
                                            leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(15.dp)) }
                                        )
                                    }
                                    if (workbook.sheets.size > 1) {
                                        item {
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    val next = workbook.sheets.filterIndexed { i, _ -> i != activeSheetIdx }
                                                    commitWorkbook(workbook.copy(sheets = next))
                                                    activeSheetIdx = activeSheetIdx.coerceIn(0, next.lastIndex)
                                                },
                                                label = { Text(if (isUk) "Видалити аркуш" else "Delete Sheet", style = MaterialTheme.typography.labelSmall) },
                                                leadingIcon = { Icon(Icons.Filled.Delete, null, Modifier.size(15.dp)) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            // ===== FORMULA BAR & GRID NAVIGATION ENTRY (Shared in both Simple & Pro) =====
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { showGoToDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testTag("cell_nav_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = cellRefLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = prefs.codeFont.fontFamily,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Icon(
                                imageVector = Icons.Filled.UnfoldMore,
                                contentDescription = if (isUk) "Перейти до клітинки або діапазону" else "Go to cell or range",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    if (isPro) {
                        IconButton(
                            onClick = { showFormulaPicker = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Filled.Functions, "fx", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    OutlinedTextField(
                        value = selectedRaw,
                        onValueChange = { updateCell(selectedRow, selectedCol, it) },
                        placeholder = { Text(strings.formulaHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = prefs.codeFont.fontFamily, fontSize = 14.sp),
                        modifier = Modifier.weight(1f).testTag("spreadsheet_formula_bar")
                    )
                }
                if (!selectedFormulaNote.isNullOrBlank()) {
                    Text(
                        text = "fx: $selectedFormulaNote",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = prefs.codeFont.fontFamily,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }

            // ===== SHEET TABS + NATIVE PIVOT BADGES + BLOCK JUMP ARROWS =====
            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(workbook.sheets) { idx, s ->
                    FilterChip(
                        selected = idx == activeSheetIdx,
                        onClick = { navigateToCell(idx, 0, 0) },
                        label = {
                            Text(
                                if (s.pivotTables.isNotEmpty()) "${s.name} • Pivot" else s.name,
                                maxLines = 1
                            )
                        }
                    )
                }
                if (currentSheet.pivotTables.isNotEmpty()) {
                    items(currentSheet.pivotTables) { pMeta ->
                        FilterChip(
                            selected = true,
                            onClick = {
                                activePivotMeta = pMeta
                                showPivotModal = true
                            },
                            leadingIcon = { Icon(Icons.Filled.PivotTableChart, null, Modifier.size(15.dp)) },
                            label = {
                                Text(
                                    "${pMeta.name}${if (pMeta.ref.isNotBlank()) " (${pMeta.ref})" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.testTag("pivot_inspect_chip")
                        )
                    }
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = { showGoToDialog = true },
                        leadingIcon = { Icon(Icons.Filled.MyLocation, null, Modifier.size(15.dp)) },
                        label = { Text(if (isUk) "Навігація" else "Go To", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("grid_nav_chip")
                    )
                }
                // Quick Excel-style Ctrl+Arrow block edge jumps
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val (nr, nc) = ExcelProEngine.findNextNonEmptyCell(currentSheet, selectedRow, selectedCol, 0, -1)
                                    navigateToCell(activeSheetIdx, nr, nc)
                                },
                                modifier = Modifier.size(36.dp)
                            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, if (isUk) "До краю ліворуч" else "Jump left", Modifier.size(18.dp)) }
                            IconButton(
                                onClick = {
                                    val (nr, nc) = ExcelProEngine.findNextNonEmptyCell(currentSheet, selectedRow, selectedCol, -1, 0)
                                    navigateToCell(activeSheetIdx, nr, nc)
                                },
                                modifier = Modifier.size(36.dp)
                            ) { Icon(Icons.Filled.KeyboardArrowUp, if (isUk) "До краю вгору" else "Jump up", Modifier.size(18.dp)) }
                            IconButton(
                                onClick = {
                                    val (nr, nc) = ExcelProEngine.findNextNonEmptyCell(currentSheet, selectedRow, selectedCol, 1, 0)
                                    navigateToCell(activeSheetIdx, nr, nc)
                                },
                                modifier = Modifier.size(36.dp)
                            ) { Icon(Icons.Filled.KeyboardArrowDown, if (isUk) "До краю вниз" else "Jump down", Modifier.size(18.dp)) }
                            IconButton(
                                onClick = {
                                    val (nr, nc) = ExcelProEngine.findNextNonEmptyCell(currentSheet, selectedRow, selectedCol, 0, 1)
                                    navigateToCell(activeSheetIdx, nr, nc)
                                },
                                modifier = Modifier.size(36.dp)
                            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, if (isUk) "До краю праворуч" else "Jump right", Modifier.size(18.dp)) }
                        }
                    }
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = {
                            val newName = "Sheet ${workbook.sheets.size + 1}"
                            commitWorkbook(workbook.copy(sheets = workbook.sheets + SheetData(newName, List(8) { List(5) { "" } })))
                            activeSheetIdx = workbook.sheets.lastIndex
                        },
                        label = { Text(strings.addSheet) },
                        leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(15.dp)) }
                    )
                }
                if (!isPro) {
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                updateActiveSheet { s ->
                                    val cols = (s.rows.firstOrNull()?.size ?: 4)
                                    s.copy(rows = s.rows + listOf(List(cols) { "" }))
                                }
                            },
                            label = { Text(strings.addRow) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                updateActiveSheet { s -> s.copy(rows = s.rows.map { it + "" }) }
                            },
                            label = { Text(strings.addCol) }
                        )
                    }
                }
            }

            // ===== INTERACTIVE SPREADSHEET GRID =====
            if (isLoading) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = if (isUk) "Завантаження таблиці..." else "Loading spreadsheet...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val colCount = currentSheet.rows.maxOfOrNull { it.size } ?: 4
                val freezeFirstColActive = isPro && currentSheet.freezeFirstCol && colCount > 1

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    // Column header row (pinned above vertical scroll; col 0 also pinned when freezeFirstColActive)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(34.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) { Text("#", style = MaterialTheme.typography.labelSmall) }

                        if (freezeFirstColActive) {
                            Box(
                                modifier = Modifier
                                    .width(colWidthFor(0))
                                    .height(34.dp)
                                    .background(
                                        if (selectedCol == 0) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .clickable { selectedCol = 0 },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = OfficeDocumentEngine.colIndexToName(0),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(34.dp)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                            )
                        }

                        Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll)) {
                            val startCol = if (freezeFirstColActive) 1 else 0
                            for (c in startCol until colCount) {
                                Box(
                                    modifier = Modifier
                                        .width(colWidthFor(c))
                                        .height(34.dp)
                                        .background(
                                            if (c == selectedCol) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                        .clickable { selectedCol = c },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = OfficeDocumentEngine.colIndexToName(c),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Frozen Row 1 if freezeHeaderRow is enabled in Pro mode
                    if (isPro && currentSheet.freezeHeaderRow && currentSheet.rows.isNotEmpty()) {
                        SpreadsheetRowLine(
                            rIdx = 0,
                            row = currentSheet.rows[0],
                            colCount = colCount,
                            colWidthProvider = ::colWidthFor,
                            freezeFirstCol = freezeFirstColActive,
                            hScroll = hScroll,
                            selectedRow = selectedRow,
                            selectedCol = selectedCol,
                            currentSheet = currentSheet,
                            workbook = workbook,
                            evalCache = evalCache,
                            prefs = prefs,
                            isPro = true,
                            condColBounds = null,
                            onSelect = { r, c -> selectedRow = r; selectedCol = c }
                        )
                        HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                    }

                    // Virtualized vertically scrollable data rows
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        items(rowsToRender, key = { it }) { rIdx ->
                            val row = currentSheet.rows.getOrNull(rIdx)
                            if (row != null) {
                                SpreadsheetRowLine(
                                    rIdx = rIdx,
                                    row = row,
                                    colCount = colCount,
                                    colWidthProvider = ::colWidthFor,
                                    freezeFirstCol = freezeFirstColActive,
                                    hScroll = hScroll,
                                    selectedRow = selectedRow,
                                    selectedCol = selectedCol,
                                    currentSheet = currentSheet,
                                    workbook = workbook,
                                    evalCache = evalCache,
                                    prefs = prefs,
                                    isPro = isPro,
                                    condColBounds = condColBounds,
                                    onSelect = { r, c -> selectedRow = r; selectedCol = c }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ===== 1. FORMULA PICKER SHEET (55+ functions) =====
    if (showFormulaPicker) {
        var searchFx by remember { mutableStateOf("") }
        var selectedCat by remember { mutableStateOf("All") }
        val cats = listOf("All", "Math", "Logic", "Lookup", "Text", "Finance", "Date")

        ModalBottomSheet(
            onDismissRequest = { showFormulaPicker = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isUk) "Бібліотека формул Excel (55+ функцій)" else "Excel Formula Library (55+ Functions)",
                    style = MaterialTheme.typography.headlineSmall
                )
                OutlinedTextField(
                    value = searchFx,
                    onValueChange = { searchFx = it },
                    placeholder = { Text(if (isUk) "Пошук функції (SUMIF, VLOOKUP, PMT...)" else "Search function (SUMIF, VLOOKUP, PMT...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(cats) { c ->
                        FilterChip(
                            selected = selectedCat == c,
                            onClick = { selectedCat = c },
                            label = { Text(c, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                val filtered = remember(searchFx, selectedCat) {
                    ExcelProEngine.formulaCatalog.filter { item ->
                        (selectedCat == "All" || item.category == selectedCat) &&
                            (searchFx.isBlank() || item.name.contains(searchFx, true) || item.descUk.contains(searchFx, true) || item.descEn.contains(searchFx, true))
                    }
                }
                LazyColumn(
                    modifier = Modifier.height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered) { fx ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    updateCell(selectedRow, selectedCol, fx.template, recordUndo = true)
                                    showFormulaPicker = false
                                }
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(fx.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(fx.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(fx.template, fontFamily = prefs.codeFont.fontFamily, fontSize = 12.sp)
                                Text(if (isUk) fx.descUk else fx.descEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    // ===== 2. PIVOT TABLE BUILDER & NATIVE PIVOT INSPECTOR MODAL (Зведені таблиці) =====
    if (showPivotModal) {
        val headers = currentSheet.rows.firstOrNull().orEmpty().mapIndexed { i, h ->
            h.ifBlank { OfficeDocumentEngine.colIndexToName(i) }
        }.ifEmpty { listOf("A", "B") }

        var rowFieldCol by remember(activePivotMeta, currentSheet.name) {
            mutableIntStateOf(
                activePivotMeta?.rowFieldIndices?.firstOrNull()?.coerceIn(0, headers.lastIndex) ?: 0
            )
        }
        var colFieldCol by remember(activePivotMeta, currentSheet.name) {
            mutableStateOf(
                activePivotMeta?.colFieldIndices?.firstOrNull()?.coerceIn(0, headers.lastIndex)
            )
        }
        var valueFieldCol by remember(activePivotMeta, currentSheet.name) {
            mutableIntStateOf(
                activePivotMeta?.dataFieldIndices?.firstOrNull()?.coerceIn(0, headers.lastIndex)
                    ?: 1.coerceAtMost(headers.lastIndex)
            )
        }
        var agg by remember(activePivotMeta, currentSheet.name) {
            mutableStateOf(activePivotMeta?.aggregation ?: PivotAggregation.SUM)
        }
        var filterFieldCol by remember { mutableStateOf<Int?>(null) }
        var filterFieldVal by remember { mutableStateOf("") }
        var activeSourceRange by remember(activePivotMeta) {
            mutableStateOf(activePivotMeta?.sourceRef?.substringAfter('!', "")?.takeIf { it.contains(':') })
        }

        val allNativePivots = remember(workbook) {
            workbook.sheets.flatMapIndexed { sIdx, sh ->
                sh.pivotTables.map { sIdx to it }
            }
        }

        val pivotPreview = remember(
            currentSheet, workbook, evalCache, rowFieldCol, colFieldCol, valueFieldCol, agg, filterFieldCol, filterFieldVal, activeSourceRange, isUk
        ) {
            ExcelProEngine.buildPivotTable(
                sourceSheet = currentSheet,
                workbook = workbook,
                config = PivotTableConfig(
                    rowFieldCol = rowFieldCol,
                    columnFieldCol = colFieldCol,
                    valueFieldCol = valueFieldCol,
                    aggregation = agg,
                    filterFieldCol = filterFieldCol,
                    filterValue = filterFieldVal.takeIf { it.isNotBlank() },
                    sourceRange = activeSourceRange
                ),
                isUk = isUk,
                evalCache = evalCache
            )
        }

        ModalBottomSheet(
            onDismissRequest = { showPivotModal = false; activePivotMeta = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isUk) "Зведена таблиця (Pivot Table)" else "Pivot Table Builder",
                    style = MaterialTheme.typography.headlineSmall
                )

                if (allNativePivots.isNotEmpty()) {
                    Text(
                        text = if (isUk) "Виявлені зведені таблиці в книзі:" else "Detected Native Pivot Tables:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    allNativePivots.forEach { (sIdx, pMeta) ->
                        val sheetTitle = workbook.sheets.getOrNull(sIdx)?.name.orEmpty()
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${pMeta.name}  •  $sheetTitle${if (pMeta.ref.isNotBlank()) "!${pMeta.ref}" else ""}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val metaDesc = buildString {
                                    if (pMeta.rowFields.isNotEmpty()) append("Rows: ${pMeta.rowFields.joinToString()}  ")
                                    if (pMeta.columnFields.isNotEmpty()) append("Cols: ${pMeta.columnFields.joinToString()}  ")
                                    if (pMeta.dataFields.isNotEmpty()) append("Values: ${pMeta.dataFields.joinToString()} (${pMeta.aggregation.name})")
                                }
                                if (metaDesc.isNotBlank()) {
                                    Text(metaDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (pMeta.sourceRef.isNotBlank()) {
                                    Text(
                                        text = (if (isUk) "Джерело: " else "Source: ") + pMeta.sourceRef,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = prefs.codeFont.fontFamily
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val target = ExcelProEngine.resolveNavigationTarget(
                                                pMeta.ref.substringBefore(':').ifBlank { "A1" },
                                                workbook,
                                                sIdx
                                            )
                                            showPivotModal = false
                                            activePivotMeta = null
                                            if (target != null) navigateToCell(target.sheetIndex, target.row, target.col)
                                        }
                                    ) {
                                        Text(if (isUk) "Перейти до таблиці" else "Jump to Pivot")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val rebuilt = ExcelProEngine.buildPivotFromNativeMeta(pMeta, workbook, currentSheet, isUk)
                                            val pivotName = "${pMeta.name} (Refresh)"
                                            val newSheet = ExcelProEngine.pivotResultToSheet(pivotName, rebuilt)
                                            commitWorkbook(workbook.copy(sheets = workbook.sheets + newSheet))
                                            activeSheetIdx = workbook.sheets.lastIndex
                                            selectedRow = 0
                                            selectedCol = 0
                                            showPivotModal = false
                                            activePivotMeta = null
                                        }
                                    ) {
                                        Text(if (isUk) "Оновити з джерела" else "Rebuild from Source")
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Text(
                    text = if (isUk) "Рядки (групування):" else "Row Field (Group by):",
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(headers) { idx, name ->
                        FilterChip(
                            selected = rowFieldCol == idx,
                            onClick = { rowFieldCol = idx },
                            label = { Text(name, maxLines = 1) }
                        )
                    }
                }

                Text(
                    text = if (isUk) "Стовпці (перехресна матриця, необов'язково):" else "Column Cross-Tab (Optional):",
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = colFieldCol == null,
                            onClick = { colFieldCol = null },
                            label = { Text(if (isUk) "Немає (1D)" else "None (1D)") }
                        )
                    }
                    itemsIndexed(headers) { idx, name ->
                        FilterChip(
                            selected = colFieldCol == idx,
                            onClick = { colFieldCol = idx },
                            label = { Text(name, maxLines = 1) }
                        )
                    }
                }

                Text(
                    text = if (isUk) "Значення для обчислення:" else "Value Field:",
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(headers) { idx, name ->
                        FilterChip(
                            selected = valueFieldCol == idx,
                            onClick = { valueFieldCol = idx },
                            label = { Text(name, maxLines = 1) }
                        )
                    }
                }

                Text(
                    text = if (isUk) "Фільтр поля (необов'язково):" else "Page Filter Field (Optional):",
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = filterFieldCol == null,
                            onClick = { filterFieldCol = null; filterFieldVal = "" },
                            label = { Text(if (isUk) "Усі записи" else "All") }
                        )
                    }
                    itemsIndexed(headers) { idx, name ->
                        FilterChip(
                            selected = filterFieldCol == idx,
                            onClick = { filterFieldCol = idx },
                            label = { Text(name, maxLines = 1) }
                        )
                    }
                }
                if (filterFieldCol != null) {
                    OutlinedTextField(
                        value = filterFieldVal,
                        onValueChange = { filterFieldVal = it },
                        label = { Text(if (isUk) "Значення фільтру" else "Filter value") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(
                    text = if (isUk) "Агрегація:" else "Aggregation:",
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PivotAggregation.entries) { a ->
                        FilterChip(
                            selected = agg == a,
                            onClick = { agg = a },
                            label = { Text(if (isUk) a.labelUk else a.labelEn, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = if (isUk) "Попередній перегляд зведеної:" else "Live Pivot Preview:",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                // Live horizontal-scrollable pivot preview table
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(8.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pivotPreview.headers.forEach { h ->
                                Text(
                                    text = h,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(105.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        pivotPreview.rows.take(12).forEach { r ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                r.forEach { cell ->
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = if (cell.toDoubleOrNull() != null) prefs.codeFont.fontFamily else prefs.readerFont.fontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(105.dp)
                                    )
                                }
                            }
                        }
                        if (pivotPreview.grandTotalRow.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pivotPreview.grandTotalRow.forEach { cell ->
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(105.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val pivotName = if (isUk) "Зведена ${workbook.sheets.size + 1}" else "Pivot ${workbook.sheets.size + 1}"
                        val newSheet = ExcelProEngine.pivotResultToSheet(pivotName, pivotPreview)
                        commitWorkbook(workbook.copy(sheets = workbook.sheets + newSheet))
                        activeSheetIdx = workbook.sheets.lastIndex
                        selectedRow = 0
                        selectedCol = 0
                        showPivotModal = false
                        activePivotMeta = null
                        viewModel.postMessage(if (isUk) "Створено аркуш «$pivotName»" else "Created sheet \"$pivotName\"")
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pivot_insert_sheet_btn")
                ) {
                    Icon(Icons.Filled.PivotTableChart, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isUk) "Створити аркуш Зведеної таблиці" else "Insert as New Pivot Sheet")
                }
            }
        }
    }

    // ===== 3. INTERACTIVE CHARTS MODAL (Bar / Line / Pie Canvas) =====
    if (showChartModal) {
        val headers = currentSheet.rows.firstOrNull().orEmpty().mapIndexed { i, h ->
            h.ifBlank { OfficeDocumentEngine.colIndexToName(i) }
        }.ifEmpty { listOf("A", "B") }
        var chartKind by remember { mutableStateOf(ChartKind.BAR) }
        var labelCol by remember { mutableIntStateOf(0) }
        var valueCol by remember { mutableIntStateOf(1.coerceAtMost(headers.lastIndex)) }
        val series = remember(currentSheet, workbook, labelCol, valueCol) {
            ExcelProEngine.extractChartSeries(currentSheet, workbook, labelCol, valueCol)
        }
        val palette = listOf(
            Color(0xFFB85D3B), Color(0xFF2E6B4F), Color(0xFF3E6990),
            Color(0xFFD49A3A), Color(0xFF8B4F6B), Color(0xFF5D7A4F)
        )

        ModalBottomSheet(
            onDismissRequest = { showChartModal = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(if (isUk) "Діаграми та візуалізація" else "Spreadsheet Charts", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartKind.entries.forEach { k ->
                        FilterChip(
                            selected = chartKind == k,
                            onClick = { chartKind = k },
                            label = { Text(if (isUk) k.labelUk else k.labelEn) }
                        )
                    }
                }
                Text(if (isUk) "Підписи (вісь X):" else "Labels (X-axis):", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(headers) { idx, h ->
                        FilterChip(selected = labelCol == idx, onClick = { labelCol = idx }, label = { Text(h) })
                    }
                }
                Text(if (isUk) "Числові значення (вісь Y):" else "Numeric Values (Y-axis):", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(headers) { idx, h ->
                        FilterChip(selected = valueCol == idx, onClick = { valueCol = idx }, label = { Text(h) })
                    }
                }

                if (series.isEmpty()) {
                    Text(
                        text = if (isUk) "Оберіть стовпець із числами для побудови діаграми." else "Select a numeric column to render the chart.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    val primaryColor = MaterialTheme.colorScheme.primary
                    val gridColor = MaterialTheme.colorScheme.outlineVariant
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().height(230.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                            val maxVal = max(series.maxOf { kotlin.math.abs(it.value) }, 1.0)
                            when (chartKind) {
                                ChartKind.BAR -> {
                                    // Horizontal baseline + grid
                                    for (g in 0..3) {
                                        val gy = size.height * (g / 3f)
                                        drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                                    }
                                    val barSlot = size.width / series.size.coerceAtLeast(1)
                                    val barW = (barSlot * 0.62f).coerceAtLeast(6f)
                                    series.forEachIndexed { idx, pt ->
                                        val h = ((pt.value.coerceAtLeast(0.0) / maxVal) * size.height * 0.92f).toFloat()
                                        val left = idx * barSlot + (barSlot - barW) / 2f
                                        drawRect(
                                            color = palette[idx % palette.size],
                                            topLeft = Offset(left, size.height - h),
                                            size = Size(barW, h)
                                        )
                                    }
                                }
                                ChartKind.LINE -> {
                                    for (g in 0..3) {
                                        val gy = size.height * (g / 3f)
                                        drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                                    }
                                    val stepX = if (series.size > 1) size.width / (series.size - 1) else size.width / 2f
                                    val path = Path()
                                    series.forEachIndexed { idx, pt ->
                                        val x = idx * stepX
                                        val y = size.height - ((pt.value.coerceAtLeast(0.0) / maxVal) * size.height * 0.90f).toFloat()
                                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                        drawCircle(primaryColor, radius = 6f, center = Offset(x, y))
                                    }
                                    drawPath(path, color = primaryColor, style = Stroke(width = 4f))
                                }
                                ChartKind.PIE -> {
                                    val total = series.sumOf { it.value.coerceAtLeast(0.0) }.coerceAtLeast(1.0)
                                    val diameter = minOf(size.width, size.height) * 0.9f
                                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                                    var startAngle = -90f
                                    series.forEachIndexed { idx, pt ->
                                        val sweep = ((pt.value.coerceAtLeast(0.0) / total) * 360.0).toFloat()
                                        drawArc(
                                            color = palette[idx % palette.size],
                                            startAngle = startAngle,
                                            sweepAngle = sweep,
                                            useCenter = true,
                                            topLeft = topLeft,
                                            size = Size(diameter, diameter)
                                        )
                                        startAngle += sweep
                                    }
                                }
                            }
                        }
                    }

                    // Crisp legend with values
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        series.take(10).forEachIndexed { idx, pt ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(palette[idx % palette.size]))
                                    Text(pt.label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    text = ExcelProEngine.formatDouble(pt.value),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = prefs.codeFont.fontFamily,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ===== 4. CONDITIONAL FORMATTING DIALOG =====
    if (showCondFormatModal) {
        var mode by remember { mutableStateOf(currentSheet.conditionalFormat.mode) }
        var thresholdTxt by remember { mutableStateOf(currentSheet.conditionalFormat.threshold.toString()) }
        var targetColOnly by remember { mutableStateOf(currentSheet.conditionalFormat.columnIndex == selectedCol) }

        AlertDialog(
            onDismissRequest = { showCondFormatModal = false },
            title = { Text(if (isUk) "Умовне форматування" else "Conditional Formatting") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConditionalFormatMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(if (isUk) m.labelUk else m.labelEn) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (mode == ConditionalFormatMode.HIGHLIGHT_GT || mode == ConditionalFormatMode.HIGHLIGHT_LT) {
                        OutlinedTextField(
                            value = thresholdTxt,
                            onValueChange = { thresholdTxt = it },
                            label = { Text(if (isUk) "Порогове значення" else "Threshold") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    FilterChip(
                        selected = targetColOnly,
                        onClick = { targetColOnly = !targetColOnly },
                        label = {
                            Text(
                                if (targetColOnly) (if (isUk) "Тільки стовпець ${OfficeDocumentEngine.colIndexToName(selectedCol)}" else "Only Col ${OfficeDocumentEngine.colIndexToName(selectedCol)}")
                                else (if (isUk) "Усі числові стовпці" else "All numeric columns")
                            )
                        }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val thr = thresholdTxt.replace(",", ".").toDoubleOrNull() ?: 0.0
                    updateActiveSheet {
                        it.copy(
                            conditionalFormat = ConditionalFormatConfig(
                                mode = mode,
                                columnIndex = if (targetColOnly) selectedCol else -1,
                                threshold = thr
                            )
                        )
                    }
                    showCondFormatModal = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showCondFormatModal = false }) { Text(strings.cancel) }
            }
        )
    }

    // ===== 5. AUTO-FILTER DIALOG =====
    if (showFilterDialog) {
        var qInput by remember { mutableStateOf(filterQuery) }
        var onlySelectedCol by remember { mutableStateOf(filterColumnIdx == selectedCol) }
        AlertDialog(
            onDismissRequest = { showFilterDialog = false },
            title = { Text(if (isUk) "Фільтр рядків" else "Filter Rows") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qInput,
                        onValueChange = { qInput = it },
                        label = { Text(if (isUk) "Містить текст або значення" else "Contains text or value") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilterChip(
                        selected = onlySelectedCol,
                        onClick = { onlySelectedCol = !onlySelectedCol },
                        label = {
                            Text(
                                if (onlySelectedCol) (if (isUk) "Тільки у стовпці ${OfficeDocumentEngine.colIndexToName(selectedCol)}" else "Only in column ${OfficeDocumentEngine.colIndexToName(selectedCol)}")
                                else (if (isUk) "По всій таблиці" else "Across all columns")
                            )
                        }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    filterQuery = qInput.trim()
                    filterColumnIdx = if (onlySelectedCol) selectedCol else -1
                    showFilterDialog = false
                }) { Text(if (isUk) "Застосувати" else "Apply") }
            },
            dismissButton = {
                TextButton(onClick = {
                    filterQuery = ""; filterColumnIdx = -1; showFilterDialog = false
                }) { Text(if (isUk) "Скинути" else "Clear") }
            }
        )
    }

    // ===== 6. FIND & REPLACE DIALOG =====
    if (showFindReplaceDialog) {
        var findTxt by remember { mutableStateOf("") }
        var replaceTxt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFindReplaceDialog = false },
            title = { Text(if (isUk) "Пошук і заміна" else "Find & Replace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = findTxt,
                        onValueChange = { findTxt = it },
                        label = { Text(if (isUk) "Знайти" else "Find") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = replaceTxt,
                        onValueChange = { replaceTxt = it },
                        label = { Text(if (isUk) "Замінити на" else "Replace with") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (findTxt.isNotEmpty()) {
                        var count = 0
                        updateActiveSheet { s ->
                            s.copy(
                                rows = s.rows.map { r ->
                                    r.map { cell ->
                                        if (cell.contains(findTxt, ignoreCase = true)) {
                                            count++
                                            cell.replace(findTxt, replaceTxt, ignoreCase = true)
                                        } else cell
                                    }
                                }
                            )
                        }
                        viewModel.postMessage(if (isUk) "Замінено клітинок: $count" else "Replaced cells: $count")
                    }
                    showFindReplaceDialog = false
                }) { Text(if (isUk) "Замінити всі" else "Replace All") }
            },
            dismissButton = {
                TextButton(onClick = { showFindReplaceDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    // ===== 7. RENAME SHEET DIALOG =====
    if (showRenameSheetDialog) {
        var nameInput by remember { mutableStateOf(currentSheet.name) }
        AlertDialog(
            onDismissRequest = { showRenameSheetDialog = false },
            title = { Text(if (isUk) "Перейменувати аркуш" else "Rename Sheet") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (nameInput.isNotBlank()) {
                        updateActiveSheet { it.copy(name = nameInput.trim()) }
                    }
                    showRenameSheetDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameSheetDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    // ===== 8. GO TO / GRID NAVIGATION DIALOG =====
    if (showGoToDialog) {
        var refInput by remember { mutableStateOf("") }
        var findInput by remember { mutableStateOf("") }
        val findMatches = remember(findInput, currentSheet, evalCache) {
            if (findInput.isBlank()) emptyList()
            else ExcelProEngine.findMatchingCells(currentSheet, workbook, findInput, evalCache)
        }
        AlertDialog(
            onDismissRequest = { showGoToDialog = false },
            title = { Text(if (isUk) "Навігація по таблиці" else "Go To & Grid Navigation") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = refInput,
                        onValueChange = { refInput = it },
                        label = { Text(if (isUk) "Адреса (напр. D250, Sheet2!B10)" else "Reference (e.g. D250, Sheet2!B10)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("goto_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = false,
                            onClick = { showGoToDialog = false; navigateToCell(activeSheetIdx, 0, 0) },
                            label = { Text("A1") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                val lastDataRow = currentSheet.rows.indexOfLast { r -> r.any { it.isNotBlank() } }.coerceAtLeast(0)
                                showGoToDialog = false
                                navigateToCell(activeSheetIdx, lastDataRow, selectedCol)
                            },
                            label = { Text(if (isUk) "Кінець ↓" else "Last Row") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                val lastCol = (currentSheet.rows.getOrNull(selectedRow)?.indexOfLast { it.isNotBlank() } ?: 0).coerceAtLeast(0)
                                showGoToDialog = false
                                navigateToCell(activeSheetIdx, selectedRow, lastCol)
                            },
                            label = { Text(if (isUk) "Кінець →" else "Last Col") }
                        )
                    }
                    if (workbook.namedRanges.isNotEmpty()) {
                        Text(
                            text = if (isUk) "Іменовані діапазони:" else "Named Ranges:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        workbook.namedRanges.entries.take(8).forEach { (nKey, nRef) ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    ExcelProEngine.resolveNavigationTarget(nRef.removePrefix("="), workbook, activeSheetIdx)?.let { t ->
                                        showGoToDialog = false
                                        navigateToCell(t.sheetIndex, t.row, t.col)
                                    }
                                },
                                label = { Text("$nKey -> ${nRef.removePrefix("=")}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    val allPivots = workbook.sheets.flatMapIndexed { idx, s -> s.pivotTables.map { idx to it } }
                    if (allPivots.isNotEmpty()) {
                        Text(
                            text = if (isUk) "Зведені таблиці:" else "Pivot Tables:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        allPivots.forEach { (sIdx, p) ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    ExcelProEngine.resolveNavigationTarget(p.ref.substringBefore(':').ifBlank { "A1" }, workbook, sIdx)?.let { t ->
                                        showGoToDialog = false
                                        navigateToCell(t.sheetIndex, t.row, t.col)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Filled.PivotTableChart, null, Modifier.size(15.dp)) },
                                label = { Text("${p.name} (${workbook.sheets[sIdx].name}!${p.ref})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedTextField(
                        value = findInput,
                        onValueChange = { findInput = it },
                        label = { Text(if (isUk) "Швидкий пошук клітинки" else "Find cell value/formula") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (findMatches.isNotEmpty()) {
                        Text(
                            text = if (isUk) "Збігів: ${findMatches.size}" else "Matches: ${findMatches.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(findMatches.take(16)) { (mr, mc) ->
                                FilterChip(
                                    selected = mr == selectedRow && mc == selectedCol,
                                    onClick = {
                                        showGoToDialog = false
                                        navigateToCell(activeSheetIdx, mr, mc)
                                    },
                                    label = { Text("${OfficeDocumentEngine.colIndexToName(mc)}${mr + 1}") }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = ExcelProEngine.resolveNavigationTarget(refInput, workbook, activeSheetIdx)
                        if (target != null) {
                            showGoToDialog = false
                            navigateToCell(target.sheetIndex, target.row, target.col)
                        } else {
                            viewModel.postMessage(if (isUk) "Некоректна адреса або діапазон" else "Invalid address or range")
                        }
                    }
                ) { Text(if (isUk) "Перейти" else "Go") }
            },
            dismissButton = {
                TextButton(onClick = { showGoToDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showAiSheet) {
        DocAiModalSheet(
            docId = doc.id,
            docTitle = doc.title,
            plainText = plainTextForAi,
            isCodeDocument = false,
            preferCloudGemini = prefs.preferCloudGemini,
            aiState = aiState,
            language = prefs.language,
            onToggleCloudMode = { viewModel.setPreferCloudGemini(it) },
            onPrepare = { viewModel.prepareDocAi(doc.id, doc.title, plainTextForAi) },
            onSummarize = { len, cloud -> viewModel.runDocumentSummary(doc.id, doc.title, plainTextForAi, len, cloud) },
            onAskQuestion = { q, cloud, _ -> viewModel.askDocumentQuestion(doc.id, doc.title, plainTextForAi, q, cloud) },
            onDismiss = { showAiSheet = false }
        )
    }
}

@Composable
private fun SpreadsheetRowLine(
    rIdx: Int,
    row: List<String>,
    colCount: Int,
    colWidthProvider: (Int) -> androidx.compose.ui.unit.Dp,
    freezeFirstCol: Boolean,
    hScroll: androidx.compose.foundation.ScrollState,
    selectedRow: Int,
    selectedCol: Int,
    currentSheet: SheetData,
    workbook: WorkbookData,
    evalCache: Map<String, String>,
    prefs: UserPreferences,
    isPro: Boolean,
    condColBounds: Pair<Double, Double>?,
    onSelect: (Int, Int) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(42.dp)
                .background(
                    if (rIdx == selectedRow) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("${rIdx + 1}", style = MaterialTheme.typography.labelSmall)
        }

        if (freezeFirstCol && colCount > 0) {
            SpreadsheetCellBox(
                rIdx = rIdx,
                cIdx = 0,
                raw = row.getOrNull(0).orEmpty(),
                cellWidth = colWidthProvider(0),
                isSelected = rIdx == selectedRow && selectedCol == 0,
                currentSheet = currentSheet,
                workbook = workbook,
                evalCache = evalCache,
                prefs = prefs,
                isPro = isPro,
                condColBounds = condColBounds,
                onSelect = onSelect
            )
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(42.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            )
        }

        Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll)) {
            val startCol = if (freezeFirstCol) 1 else 0
            for (cIdx in startCol until colCount) {
                SpreadsheetCellBox(
                    rIdx = rIdx,
                    cIdx = cIdx,
                    raw = row.getOrNull(cIdx).orEmpty(),
                    cellWidth = colWidthProvider(cIdx),
                    isSelected = rIdx == selectedRow && cIdx == selectedCol,
                    currentSheet = currentSheet,
                    workbook = workbook,
                    evalCache = evalCache,
                    prefs = prefs,
                    isPro = isPro,
                    condColBounds = condColBounds,
                    onSelect = onSelect
                )
            }
        }
    }
}

@Composable
private fun SpreadsheetCellBox(
    rIdx: Int,
    cIdx: Int,
    raw: String,
    cellWidth: androidx.compose.ui.unit.Dp,
    isSelected: Boolean,
    currentSheet: SheetData,
    workbook: WorkbookData,
    evalCache: Map<String, String>,
    prefs: UserPreferences,
    isPro: Boolean,
    condColBounds: Pair<Double, Double>?,
    onSelect: (Int, Int) -> Unit
) {
    val style = currentSheet.cellStyles["$rIdx:$cIdx"]
    val evaluated = remember(raw, evalCache, rIdx, cIdx) {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("=")) raw
        else evalCache["${currentSheet.name}:$rIdx:$cIdx"]
            ?: ExcelProEngine.evaluateCell(raw, currentSheet, workbook, 0, rIdx, cIdx)
    }
    val display = remember(evaluated, style, isPro) {
        if (isPro) ExcelProEngine.formatCellForDisplay(evaluated, style) else evaluated
    }
    val numVal = evaluated.replace(",", ".").toDoubleOrNull()

    val cf = currentSheet.conditionalFormat
    val cfApplies = isPro && rIdx > 0 && numVal != null &&
        cf.mode != ConditionalFormatMode.NONE &&
        (cf.columnIndex == -1 || cf.columnIndex == cIdx)

    var dataBarFrac = 0f
    val condBg: Color? = if (cfApplies && numVal != null) {
        when (cf.mode) {
            ConditionalFormatMode.HEATMAP -> {
                val (mn, mx) = condColBounds ?: (0.0 to 1.0)
                val t = if (mx > mn) ((numVal - mn) / (mx - mn)).toFloat().coerceIn(0f, 1f) else 0.5f
                when {
                    t < 0.33f -> Color(0xFFFADBD8).copy(alpha = 0.65f)
                    t < 0.66f -> Color(0xFFFBF3C1).copy(alpha = 0.65f)
                    else -> Color(0xFFD7EFE0).copy(alpha = 0.72f)
                }
            }
            ConditionalFormatMode.DATA_BARS -> {
                val (mn, mx) = condColBounds ?: (0.0 to 1.0)
                val span = max(mx - minOf(0.0, mn), 1.0)
                dataBarFrac = (numVal.coerceAtLeast(0.0) / span).toFloat().coerceIn(0f, 1f)
                null
            }
            ConditionalFormatMode.HIGHLIGHT_GT -> {
                if (numVal > cf.threshold) Color(0xFFD7EFE0).copy(alpha = 0.75f) else null
            }
            ConditionalFormatMode.HIGHLIGHT_LT -> {
                if (numVal < cf.threshold) Color(0xFFFADBD8).copy(alpha = 0.75f) else null
            }
            ConditionalFormatMode.NONE -> null
        }
    } else null

    val explicitFill = if (isPro && !style?.fillColorHex.isNullOrBlank()) {
        parseHexColorSafe(style!!.fillColorHex)
    } else null

    val cellBg = condBg
        ?: explicitFill
        ?: if (rIdx == 0) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerLowest

    val textAlign = when (style?.align) {
        CellHorizontalAlign.CENTER -> TextAlign.Center
        CellHorizontalAlign.RIGHT -> TextAlign.End
        CellHorizontalAlign.LEFT -> TextAlign.Start
        else -> if (numVal != null && rIdx > 0) TextAlign.End else TextAlign.Start
    }
    val contentAlign = when (textAlign) {
        TextAlign.Center -> Alignment.Center
        TextAlign.End -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }

    Surface(
        border = BorderStroke(
            width = if (isSelected) 2.dp else 0.5.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        color = cellBg,
        modifier = Modifier
            .width(cellWidth)
            .height(42.dp)
            .clickable { onSelect(rIdx, cIdx) }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (dataBarFrac > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(dataBarFrac)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                )
            }
            Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                contentAlignment = contentAlign
            ) {
                Text(
                    text = display,
                    fontFamily = if (raw.startsWith("=") || numVal != null) prefs.codeFont.fontFamily else prefs.readerFont.fontFamily,
                    fontWeight = if (rIdx == 0 || raw.startsWith("=") || style?.bold == true) FontWeight.SemiBold else FontWeight.Normal,
                    fontStyle = if (style?.italic == true) FontStyle.Italic else FontStyle.Normal,
                    color = if (evaluated.startsWith("#")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
