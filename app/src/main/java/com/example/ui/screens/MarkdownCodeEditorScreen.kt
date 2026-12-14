package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WrapText
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DocumentEntity
import com.example.data.preferences.UserPreferences
import com.example.domain.CodeLanguage
import com.example.domain.DocumentFormat
import com.example.engine.CodeSyntaxEngine
import com.example.engine.JsonTreeNode
import com.example.engine.MarkdownParser
import com.example.engine.MdBlock
import com.example.engine.SyntaxValidationResult
import com.example.ui.components.DocAiModalSheet
import com.example.ui.components.FindReplaceBar
import com.example.ui.components.TypographyAndThemeSheet
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AppFontChoice
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalFolioColors
import com.example.ui.theme.LocalViewportMetrics
import com.example.viewmodel.DocAiUiState
import com.example.viewmodel.FolioViewModel
import kotlinx.coroutines.launch

private enum class TextEditorViewMode { EDIT, SPLIT, PREVIEW, JSON_TREE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkdownCodeEditorScreen(
    doc: DocumentEntity,
    prefs: UserPreferences,
    aiState: DocAiUiState,
    viewModel: FolioViewModel,
    onExportRequest: (ext: String) -> Unit,
    onOpenInReader: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val strings = LocalAppStrings.current
    val folioColors = LocalFolioColors.current
    val viewport = LocalViewportMetrics.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val isUk = prefs.language == AppLanguage.UK

    val format = remember(doc.formatName) { DocumentFormat.fromId(doc.formatName) }
    val isMarkdown = format == DocumentFormat.MARKDOWN

    var content by remember(doc.id) { mutableStateOf("") }
    var activeLanguage by remember(doc.id) {
        mutableStateOf(
            runCatching { CodeLanguage.valueOf(doc.detectedCodeLanguage) }
                .getOrDefault(CodeLanguage.detect(doc.title, ""))
        )
    }
    var viewMode by remember(doc.id) {
        mutableStateOf(
            if (isMarkdown && viewport.useTwoPane) TextEditorViewMode.SPLIT
            else TextEditorViewMode.EDIT
        )
    }
    var wordWrap by remember { mutableStateOf(true) }
    var showFindReplace by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var validationBanner by remember { mutableStateOf<SyntaxValidationResult?>(null) }

    val undoStack = remember(doc.id) { mutableStateListOf<String>() }
    val redoStack = remember(doc.id) { mutableStateListOf<String>() }

    LaunchedEffect(doc.id) {
        val loaded = viewModel.repository.readRawText(doc)
        content = loaded
        activeLanguage = CodeLanguage.detect(doc.title, loaded)
    }

    fun pushEdit(newText: String) {
        if (newText != content) {
            if (undoStack.size > 40) undoStack.removeAt(0)
            undoStack.add(content)
            redoStack.clear()
            content = newText
            validationBanner = null
        }
    }

    fun saveNow() {
        scope.launch {
            viewModel.repository.saveRawText(doc, content, activeLanguage)
            viewModel.postMessage(strings.saved)
        }
    }

    val isCodeMode = !isMarkdown && (format.isCodeFormat || activeLanguage != CodeLanguage.PLAIN)
    val activeFont = if (isCodeMode) prefs.codeFont else prefs.readerFont
    val syntaxColors = folioColors.syntax

    val highlightTransformation = remember(activeLanguage, syntaxColors) {
        VisualTransformation { text ->
            TransformedText(
                text = CodeSyntaxEngine.highlight(text.text, activeLanguage, syntaxColors),
                offsetMapping = OffsetMapping.Identity
            )
        }
    }

    val statsLine = remember(content, strings) {
        val lines = if (content.isEmpty()) 0 else content.count { it == '\n' } + 1
        val words = Regex("[\\p{L}\\p{N}_]+").findAll(content).count()
        "$lines ${strings.lines} • $words ${strings.words} • ${content.length} ${strings.chars}"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                navigationIcon = {
                    IconButton(onClick = { saveNow(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                },
                title = {
                    Column {
                        Text(
                            text = doc.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activeLanguage.label} • $statsLine",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { saveNow() }, modifier = Modifier.testTag("editor_save_btn")) {
                        Icon(Icons.Filled.Save, contentDescription = strings.save)
                    }
                    IconButton(onClick = { showFontSheet = true }, modifier = Modifier.testTag("editor_font_btn")) {
                        Icon(Icons.Filled.FontDownload, contentDescription = strings.fontAndStyles)
                    }
                    IconButton(onClick = { showAiSheet = true }, modifier = Modifier.testTag("editor_ai_btn")) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = strings.docAiTab, tint = MaterialTheme.colorScheme.primary)
                    }
                    Box {
                        IconButton(onClick = { showExportMenu = true }) {
                            Icon(Icons.Filled.Share, contentDescription = strings.export)
                        }
                        DropdownMenu(expanded = showExportMenu, onDismissRequest = { showExportMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(strings.openInReader) },
                                leadingIcon = { Icon(Icons.Filled.MenuBook, null) },
                                onClick = { showExportMenu = false; saveNow(); onOpenInReader() }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.exportPdf) },
                                onClick = { showExportMenu = false; saveNow(); onExportRequest("pdf") }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.exportMd) },
                                onClick = { showExportMenu = false; saveNow(); onExportRequest("md") }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.exportHtml) },
                                onClick = { showExportMenu = false; saveNow(); onExportRequest("html") }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.exportTxt) },
                                onClick = { showExportMenu = false; saveNow(); onExportRequest("txt") }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            // Quick Formatting / Code Symbol Bar that always fits cleanly on any screen width
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
            ) {
                val quickInserts = if (isMarkdown) {
                    listOf(
                        "H1" to "\n# ",
                        "H2" to "\n## ",
                        "B" to "**bold**",
                        "I" to "*italic*",
                        "~" to "~~strike~~",
                        "`code`" to "`code`",
                        "```" to "\n```json\n{\n  \n}\n```\n",
                        "[ ]" to "\n- [ ] ",
                        ">" to "\n> ",
                        "Table" to "\n| Col 1 | Col 2 |\n| --- | --- |\n| A | B |\n"
                    )
                } else {
                    listOf(
                        "Tab" to "  ",
                        "{}" to "{\n  \n}",
                        "[]" to "[]",
                        "()" to "()",
                        "\"\"" to "\"\"",
                        ":" to ": ",
                        ";" to ";",
                        "=" to " = ",
                        "<>" to "<>",
                        "//" to "// "
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(quickInserts) { (label, snippet) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { pushEdit(content + snippet) }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = prefs.codeFont.fontFamily,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                            )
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
        ) {
            // Compact scrollable command toolbar (fits every screen width cleanly!)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                // View Mode Switchers
                if (isMarkdown) {
                    item {
                        FilterChip(
                            selected = viewMode == TextEditorViewMode.EDIT,
                            onClick = { viewMode = TextEditorViewMode.EDIT },
                            label = { Text(strings.edit) },
                            leadingIcon = { Icon(Icons.Filled.Code, null, Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = viewMode == TextEditorViewMode.SPLIT,
                            onClick = { viewMode = TextEditorViewMode.SPLIT },
                            label = { Text(strings.splitView) },
                            leadingIcon = { Icon(Icons.Filled.VerticalSplit, null, Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = viewMode == TextEditorViewMode.PREVIEW,
                            onClick = { viewMode = TextEditorViewMode.PREVIEW },
                            label = { Text(strings.preview) },
                            leadingIcon = { Icon(Icons.Filled.Visibility, null, Modifier.size(16.dp)) }
                        )
                    }
                } else {
                    item {
                        FilterChip(
                            selected = viewMode == TextEditorViewMode.EDIT,
                            onClick = { viewMode = TextEditorViewMode.EDIT },
                            label = { Text(strings.rawCode) },
                            leadingIcon = { Icon(Icons.Filled.Code, null, Modifier.size(16.dp)) }
                        )
                    }
                    if (activeLanguage == CodeLanguage.JSON) {
                        item {
                            FilterChip(
                                selected = viewMode == TextEditorViewMode.JSON_TREE,
                                onClick = { viewMode = TextEditorViewMode.JSON_TREE },
                                label = { Text(strings.treeView) },
                                leadingIcon = { Icon(Icons.Filled.AccountTree, null, Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("json_tree_toggle")
                            )
                        }
                    }
                }

                // Language Picker Chip
                item {
                    Box {
                        FilterChip(
                            selected = false,
                            onClick = { showLangMenu = true },
                            label = { Text(activeLanguage.label) },
                            modifier = Modifier.testTag("code_language_picker")
                        )
                        DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                            CodeLanguage.entries.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang.label) },
                                    onClick = {
                                        activeLanguage = lang
                                        showLangMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Undo / Redo
                item {
                    IconButton(
                        enabled = undoStack.isNotEmpty(),
                        onClick = {
                            if (undoStack.isNotEmpty()) {
                                redoStack.add(content)
                                content = undoStack.removeAt(undoStack.lastIndex)
                            }
                        }
                    ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = strings.undo) }
                }
                item {
                    IconButton(
                        enabled = redoStack.isNotEmpty(),
                        onClick = {
                            if (redoStack.isNotEmpty()) {
                                undoStack.add(content)
                                content = redoStack.removeAt(redoStack.lastIndex)
                            }
                        }
                    ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = strings.redo) }
                }

                // Copy Code & Copy as Markdown
                item {
                    FilterChip(
                        selected = false,
                        onClick = {
                            clipboard.setText(AnnotatedString(content))
                            viewModel.postMessage(strings.copied)
                        },
                        label = { Text(strings.copyAllCode) },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("copy_all_code_btn")
                    )
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = {
                            val fenced = "```${activeLanguage.fenceTag}\n$content\n```"
                            clipboard.setText(AnnotatedString(fenced))
                            viewModel.postMessage(strings.copied)
                        },
                        label = { Text(strings.copyAsMarkdown) }
                    )
                }

                // Format / Minify / Validate for Code, JSON, XML, YAML
                if (activeLanguage != CodeLanguage.PLAIN) {
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                CodeSyntaxEngine.formatCode(content, activeLanguage)
                                    .onSuccess { pushEdit(it); viewModel.postMessage(strings.formatCode) }
                                    .onFailure { validationBanner = SyntaxValidationResult(false, it.localizedMessage ?: strings.invalidSyntax) }
                            },
                            label = { Text(strings.formatCode) },
                            leadingIcon = { Icon(Icons.Filled.FormatAlignLeft, null, Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("format_code_btn")
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                CodeSyntaxEngine.minifyCode(content, activeLanguage)
                                    .onSuccess { pushEdit(it); viewModel.postMessage(strings.minifyCode) }
                                    .onFailure { validationBanner = SyntaxValidationResult(false, it.localizedMessage ?: strings.invalidSyntax) }
                            },
                            label = { Text(strings.minifyCode) },
                            leadingIcon = { Icon(Icons.Filled.Compress, null, Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = {
                                validationBanner = CodeSyntaxEngine.validate(content, activeLanguage, isUk)
                            },
                            label = { Text(strings.validateCode) },
                            leadingIcon = { Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp)) }
                        )
                    }
                }

                // Find & Replace + Word Wrap
                item {
                    FilterChip(
                        selected = showFindReplace,
                        onClick = { showFindReplace = !showFindReplace },
                        label = { Text(strings.findReplace) },
                        leadingIcon = { Icon(Icons.Filled.FindReplace, null, Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = wordWrap,
                        onClick = { wordWrap = !wordWrap },
                        label = { Text(strings.wordWrap) },
                        leadingIcon = { Icon(Icons.Filled.WrapText, null, Modifier.size(16.dp)) }
                    )
                }
            }

            AnimatedVisibility(visible = showFindReplace) {
                FindReplaceBar(
                    sourceText = content,
                    onApplyReplace = { pushEdit(it) },
                    onClose = { showFindReplace = false }
                )
            }

            validationBanner?.let { res ->
                Surface(
                    color = if (res.isValid) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (res.isValid) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                            contentDescription = null,
                            tint = if (res.isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = listOf(res.message, res.stats).filter { it.isNotBlank() }.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (res.isValid) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Main Editor / Preview / Split / JSON Tree Area
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (viewMode) {
                    TextEditorViewMode.EDIT -> {
                        CodeAndTextEditorPane(
                            text = content,
                            onTextChange = { pushEdit(it) },
                            fontChoice = activeFont,
                            fontSizeSp = prefs.fontSizeSp,
                            lineHeightMult = prefs.lineHeightMultiplier,
                            showLineNumbers = isCodeMode || isMarkdown,
                            wordWrap = wordWrap,
                            visualTransformation = highlightTransformation,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    TextEditorViewMode.PREVIEW -> {
                        MarkdownRenderedPane(
                            markdown = content,
                            prefs = prefs,
                            onToggleCheckbox = { lineIdx ->
                                pushEdit(MarkdownParser.toggleCheckboxAtLine(content, lineIdx))
                            },
                            onCopyCodeBlock = { codeText ->
                                clipboard.setText(AnnotatedString(codeText))
                                viewModel.postMessage(strings.copied)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    TextEditorViewMode.SPLIT -> {
                        if (viewport.useTwoPane) {
                            Row(Modifier.fillMaxSize()) {
                                CodeAndTextEditorPane(
                                    text = content,
                                    onTextChange = { pushEdit(it) },
                                    fontChoice = activeFont,
                                    fontSizeSp = prefs.fontSizeSp,
                                    lineHeightMult = prefs.lineHeightMultiplier,
                                    showLineNumbers = true,
                                    wordWrap = wordWrap,
                                    visualTransformation = highlightTransformation,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                                MarkdownRenderedPane(
                                    markdown = content,
                                    prefs = prefs,
                                    onToggleCheckbox = { lineIdx ->
                                        pushEdit(MarkdownParser.toggleCheckboxAtLine(content, lineIdx))
                                    },
                                    onCopyCodeBlock = { codeText ->
                                        clipboard.setText(AnnotatedString(codeText))
                                        viewModel.postMessage(strings.copied)
                                    },
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                        } else {
                            Column(Modifier.fillMaxSize()) {
                                CodeAndTextEditorPane(
                                    text = content,
                                    onTextChange = { pushEdit(it) },
                                    fontChoice = activeFont,
                                    fontSizeSp = prefs.fontSizeSp,
                                    lineHeightMult = prefs.lineHeightMultiplier,
                                    showLineNumbers = true,
                                    wordWrap = wordWrap,
                                    visualTransformation = highlightTransformation,
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                MarkdownRenderedPane(
                                    markdown = content,
                                    prefs = prefs,
                                    onToggleCheckbox = { lineIdx ->
                                        pushEdit(MarkdownParser.toggleCheckboxAtLine(content, lineIdx))
                                    },
                                    onCopyCodeBlock = { codeText ->
                                        clipboard.setText(AnnotatedString(codeText))
                                        viewModel.postMessage(strings.copied)
                                    },
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                )
                            }
                        }
                    }
                    TextEditorViewMode.JSON_TREE -> {
                        JsonTreeInspectorPane(
                            rawJson = content,
                            onCopyNode = { copiedText ->
                                clipboard.setText(AnnotatedString(copiedText))
                                viewModel.postMessage(strings.copied)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showFontSheet) {
        TypographyAndThemeSheet(
            prefs = prefs,
            isCodeContext = isCodeMode,
            showReaderExtras = false,
            onSelectTheme = { viewModel.setThemeMode(it) },
            onSelectFont = { font ->
                if (isCodeMode) viewModel.setCodeFont(font) else viewModel.setReaderFont(font)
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
            plainText = content,
            isCodeDocument = isCodeMode,
            preferCloudGemini = prefs.preferCloudGemini,
            aiState = aiState,
            language = prefs.language,
            onToggleCloudMode = { viewModel.setPreferCloudGemini(it) },
            onPrepare = { viewModel.prepareDocAi(doc.id, doc.title, content) },
            onSummarize = { len, cloud -> viewModel.runDocumentSummary(doc.id, doc.title, content, len, cloud) },
            onAskQuestion = { q, cloud, _ -> viewModel.askDocumentQuestion(doc.id, doc.title, content, q, cloud) },
            onApplyCleanedText = { cleaned -> pushEdit(cleaned); saveNow() },
            onDismiss = { showAiSheet = false }
        )
    }
}

@Composable
private fun CodeAndTextEditorPane(
    text: String,
    onTextChange: (String) -> Unit,
    fontChoice: AppFontChoice,
    fontSizeSp: Float,
    lineHeightMult: Float,
    showLineNumbers: Boolean,
    wordWrap: Boolean,
    visualTransformation: VisualTransformation,
    modifier: Modifier = Modifier
) {
    val folioColors = LocalFolioColors.current
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val lineCount = remember(text) { (text.count { it == '\n' } + 1).coerceAtLeast(1) }

    val textStyle = TextStyle(
        fontFamily = fontChoice.fontFamily,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * lineHeightMult).sp,
        color = MaterialTheme.colorScheme.onBackground
    )

    Row(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(vScroll)
            .padding(vertical = 12.dp)
    ) {
        if (showLineNumbers) {
            Column(
                modifier = Modifier
                    .padding(start = 8.dp, end = 10.dp),
                horizontalAlignment = Alignment.End
            ) {
                for (ln in 1..lineCount) {
                    Text(
                        text = "$ln",
                        style = textStyle.copy(color = folioColors.syntax.gutterText, fontSize = (fontSizeSp * 0.85f).sp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height((lineCount * fontSizeSp * lineHeightMult).dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                .padding(horizontal = 12.dp)
        ) {
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = textStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = visualTransformation,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("code_editor_textfield")
            )
        }
    }
}

@Composable
private fun MarkdownRenderedPane(
    markdown: String,
    prefs: UserPreferences,
    onToggleCheckbox: (Int) -> Unit,
    onCopyCodeBlock: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val folioColors = LocalFolioColors.current
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }

    LazyColumn(
        modifier = modifier.background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = prefs.horizontalPaddingDp.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(blocks) { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val scale = when (block.level) {
                        1 -> 1.6f
                        2 -> 1.35f
                        3 -> 1.18f
                        else -> 1.05f
                    }
                    Text(
                        text = block.text,
                        fontFamily = prefs.readerFont.fontFamily,
                        fontSize = (prefs.fontSizeSp * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                is MdBlock.Paragraph -> {
                    val annotated = MarkdownParser.renderInline(
                        text = block.text,
                        codeBg = folioColors.syntax.codeBackground,
                        codeColor = folioColors.syntax.keyword,
                        linkColor = MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        text = annotated,
                        fontFamily = prefs.readerFont.fontFamily,
                        fontSize = prefs.fontSizeSp.sp,
                        lineHeight = (prefs.fontSizeSp * prefs.lineHeightMultiplier).sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                is MdBlock.CodeFence -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = folioColors.syntax.codeBackground,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = block.language.label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onCopyCodeBlock(block.code) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = strings.copy, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.copy, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            val highlighted = remember(block.code, block.language, folioColors.syntax) {
                                CodeSyntaxEngine.highlight(block.code, block.language, folioColors.syntax)
                            }
                            Text(
                                text = highlighted,
                                fontFamily = prefs.codeFont.fontFamily,
                                fontSize = (prefs.fontSizeSp * 0.85f).sp,
                                lineHeight = (prefs.fontSizeSp * 1.25f).sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp)
                            )
                        }
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(36.dp)
                                .background(MaterialTheme.colorScheme.secondary)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = block.text,
                            fontFamily = prefs.readerFont.fontFamily,
                            fontStyle = FontStyle.Italic,
                            fontSize = prefs.fontSizeSp.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is MdBlock.Checklist -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleCheckbox(block.lineIndex) }
                    ) {
                        Checkbox(
                            checked = block.checked,
                            onCheckedChange = { onToggleCheckbox(block.lineIndex) }
                        )
                        Text(
                            text = block.text,
                            fontFamily = prefs.readerFont.fontFamily,
                            fontSize = prefs.fontSizeSp.sp,
                            textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (block.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                is MdBlock.BulletItem -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", fontSize = prefs.fontSizeSp.sp, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = MarkdownParser.renderInline(block.text, folioColors.syntax.codeBackground, folioColors.syntax.keyword, MaterialTheme.colorScheme.tertiary),
                            fontFamily = prefs.readerFont.fontFamily,
                            fontSize = prefs.fontSizeSp.sp
                        )
                    }
                }
                is MdBlock.OrderedItem -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${block.number}.", fontSize = prefs.fontSizeSp.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = MarkdownParser.renderInline(block.text, folioColors.syntax.codeBackground, folioColors.syntax.keyword, MaterialTheme.colorScheme.tertiary),
                            fontFamily = prefs.readerFont.fontFamily,
                            fontSize = prefs.fontSizeSp.sp
                        )
                    }
                }
                is MdBlock.Table -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Column {
                            Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                block.headers.forEach { h ->
                                    Text(
                                        text = h,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.width(120.dp).padding(8.dp)
                                    )
                                }
                            }
                            block.rows.forEach { r ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row {
                                    r.forEach { cell ->
                                        Text(
                                            text = cell,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.width(120.dp).padding(8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                is MdBlock.Divider -> HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun JsonTreeInspectorPane(
    rawJson: String,
    onCopyNode: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val folioColors = LocalFolioColors.current
    val parsed = remember(rawJson) { CodeSyntaxEngine.parseJsonTree(rawJson) }
    val expandedPaths = remember { mutableStateListOf("$") }

    parsed.fold(
        onSuccess = { roots ->
            val flattened = remember(roots, expandedPaths.toList()) {
                val out = mutableListOf<JsonTreeNode>()
                fun visit(node: JsonTreeNode) {
                    out.add(node)
                    if (node.isContainer && node.path in expandedPaths) {
                        node.children.forEach { visit(it) }
                    }
                }
                roots.forEach { visit(it) }
                out
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(flattened, key = { it.path }) { node ->
                    val isExpanded = node.path in expandedPaths
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (node.depth * 14).coerceAtMost(70).dp)
                            .clickable {
                                if (node.isContainer) {
                                    if (isExpanded) expandedPaths.remove(node.path) else expandedPaths.add(node.path)
                                } else {
                                    onCopyNode(node.rawValue)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (node.isContainer) {
                                Icon(
                                    imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = node.key,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = folioColors.syntax.propertyKey
                                    )
                                    Text(
                                        text = node.typeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = folioColors.syntax.typeOrTag
                                    )
                                }
                                Text(
                                    text = node.preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (node.isContainer) MaterialTheme.colorScheme.onSurfaceVariant else folioColors.syntax.string,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onCopyNode("${node.path} = ${node.rawValue}") },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = strings.copy, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        onFailure = { err ->
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "${strings.invalidSyntax}: ${err.localizedMessage}",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    )
}
