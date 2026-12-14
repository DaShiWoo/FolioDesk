package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.UserPreferences
import com.example.domain.DocumentFormat
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AppFontChoice
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalFolioColors

@Composable
fun formatBadgeColor(format: DocumentFormat): Color {
    val ext = LocalFolioColors.current
    return when (format) {
        DocumentFormat.PDF -> ext.badgePdf
        DocumentFormat.DOCX, DocumentFormat.DOC, DocumentFormat.ODT, DocumentFormat.RTF -> ext.badgeWord
        DocumentFormat.XLSX, DocumentFormat.XLS, DocumentFormat.ODS, DocumentFormat.CSV -> ext.badgeSheet
        DocumentFormat.PPTX, DocumentFormat.PPT -> ext.badgeSlides
        DocumentFormat.MARKDOWN -> ext.badgeMarkdown
        DocumentFormat.JSON, DocumentFormat.XML, DocumentFormat.YAML, DocumentFormat.HTML, DocumentFormat.CODE -> ext.badgeCode
        DocumentFormat.EPUB, DocumentFormat.FB2, DocumentFormat.MOBI, DocumentFormat.DJVU, DocumentFormat.CBZ -> ext.badgeBook
        DocumentFormat.TXT -> MaterialTheme.colorScheme.secondary
    }
}

@Composable
fun FormatBadge(
    format: DocumentFormat,
    modifier: Modifier = Modifier,
    overrideLabel: String? = null
) {
    val bg = formatBadgeColor(format)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = overrideLabel ?: format.badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = bg,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun ThemeSegmentedRow(
    currentTheme: AppThemeMode,
    onSelect: (AppThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val items = listOf(
        Triple(AppThemeMode.PAPER_LIGHT, strings.themePaper, Icons.Filled.LightMode),
        Triple(AppThemeMode.SEPIA, strings.themeSepia, Icons.Filled.MenuBook),
        Triple(AppThemeMode.INK_DARK, strings.themeNight, Icons.Filled.DarkMode)
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { (mode, label, icon) ->
            val selected = currentTheme == mode
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(mode) }
                    .testTag("theme_${mode.id}"),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        modifier = Modifier.size(16.dp),
                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun OfficeModeTogglePill(
    isProMode: Boolean,
    isUk: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isProMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (isProMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onToggle)
            .testTag("office_mode_toggle_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (isProMode) {
                    if (isUk) "PRO" else "PRO"
                } else {
                    if (isUk) "Простий" else "Simple"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isProMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateDocumentDialog(
    onCreate: (name: String, format: DocumentFormat) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    var selectedFormat by remember { mutableStateOf(DocumentFormat.MARKDOWN) }

    val creatableFormats = remember {
        listOf(
            DocumentFormat.MARKDOWN,
            DocumentFormat.JSON,
            DocumentFormat.DOCX,
            DocumentFormat.XLSX,
            DocumentFormat.CSV,
            DocumentFormat.PDF,
            DocumentFormat.PPTX,
            DocumentFormat.CODE,
            DocumentFormat.XML,
            DocumentFormat.YAML,
            DocumentFormat.HTML,
            DocumentFormat.TXT
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(strings.createDocumentTitle, style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.documentNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_doc_name_input")
                )
                Text(
                    text = strings.chooseFormat,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    creatableFormats.forEach { fmt ->
                        val selected = selectedFormat == fmt
                        FilterChip(
                            selected = selected,
                            onClick = { selectedFormat = fmt },
                            label = { Text(fmt.badgeLabel) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.testTag("format_chip_${fmt.ext}")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, selectedFormat) },
                modifier = Modifier.testTag("confirm_create_doc")
            ) {
                Text(strings.create)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TypographyAndThemeSheet(
    prefs: UserPreferences,
    isCodeContext: Boolean = false,
    showReaderExtras: Boolean = true,
    documentFontProfile: com.example.engine.DocumentFontProfile? = null,
    customFonts: List<com.example.engine.LoadedFontInfo> = emptyList(),
    onRequestImportFont: (() -> Unit)? = null,
    onToggleUseDocumentFont: ((Boolean) -> Unit)? = null,
    onSelectCustomFont: ((String?) -> Unit)? = null,
    onSelectTheme: (AppThemeMode) -> Unit,
    onSelectFont: (AppFontChoice) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onPaddingChange: (Int) -> Unit,
    onJustifyChange: (Boolean) -> Unit,
    onDimChange: (Float) -> Unit,
    onTtsSpeedChange: (Float) -> Unit,
    onPagedModeChange: ((Boolean) -> Unit)? = null,
    onParagraphIndentChange: ((Boolean) -> Unit)? = null,
    onParagraphSpacingChange: ((Int) -> Unit)? = null,
    onBoldTextChange: ((Boolean) -> Unit)? = null,
    onTwoColumnChange: ((Boolean) -> Unit)? = null,
    onKeepScreenOnChange: ((Boolean) -> Unit)? = null,
    onVolumeKeyNavChange: ((Boolean) -> Unit)? = null,
    onMiniStatusBarChange: ((Boolean) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isUk = prefs.language == AppLanguage.UK
    val activeFont = if (isCodeContext) prefs.codeFont else prefs.readerFont
    val docPrimaryFont = documentFontProfile?.primaryFont

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = strings.fontAndStyles,
                style = MaterialTheme.typography.headlineSmall
            )

            ThemeSegmentedRow(currentTheme = prefs.themeMode, onSelect = onSelectTheme)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Embedded / Original Document Font card (when detected in loaded file)
            if (!isCodeContext && docPrimaryFont != null && onToggleUseDocumentFont != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (prefs.useDocumentEmbeddedFont) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        if (prefs.useDocumentEmbeddedFont) 1.5.dp else 1.dp,
                        if (prefs.useDocumentEmbeddedFont) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (isUk) "Шрифт документа (оригінал)" else "Original Document Font",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = docPrimaryFont.displayName,
                                fontFamily = docPrimaryFont.fontFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (documentFontProfile.embeddedFonts.size > 1) {
                                Text(
                                    text = if (isUk) "У файлі знайдено шрифтів: ${documentFontProfile.embeddedFonts.size}"
                                    else "${documentFontProfile.embeddedFonts.size} embedded fonts found in file",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = prefs.useDocumentEmbeddedFont,
                            onCheckedChange = onToggleUseDocumentFont
                        )
                    }
                }
            }

            // Custom imported .ttf/.otf fonts section
            if (!isCodeContext && (customFonts.isNotEmpty() || onRequestImportFont != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUk) "Ваші шрифти (.ttf / .otf)" else "Your Imported Fonts (.ttf / .otf)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (onRequestImportFont != null) {
                        TextButton(onClick = onRequestImportFont) {
                            Text(
                                text = if (isUk) "+ Імпорт" else "+ Import",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                if (customFonts.isNotEmpty() && onSelectCustomFont != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        customFonts.forEach { cf ->
                            val isSelected = !prefs.useDocumentEmbeddedFont && prefs.customImportedFontPath == cf.sourceFilePath
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectCustomFont(cf.sourceFilePath) },
                                label = { Text(cf.displayName, fontFamily = cf.fontFamily) }
                            )
                        }
                    }
                }
            }

            Text(
                text = strings.typographySection,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppFontChoice.entries.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { font ->
                            val selected = activeFont == font &&
                                (isCodeContext || (!prefs.useDocumentEmbeddedFont && prefs.customImportedFontPath.isNullOrBlank()) || docPrimaryFont == null && prefs.customImportedFontPath.isNullOrBlank())
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onToggleUseDocumentFont?.invoke(false)
                                        onSelectFont(font)
                                    }
                                    .testTag("font_choice_${font.id}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = font.displayName,
                                        fontFamily = font.fontFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (isUk) font.categoryUk else font.categoryEn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Font size slider
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.fontSize, style = MaterialTheme.typography.labelLarge)
                    Text("${prefs.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = prefs.fontSizeSp,
                    onValueChange = onFontSizeChange,
                    valueRange = 12f..34f
                )
            }

            // Line height slider
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.lineHeight, style = MaterialTheme.typography.labelLarge)
                    Text(String.format(java.util.Locale.US, "%.2fx", prefs.lineHeightMultiplier), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = prefs.lineHeightMultiplier,
                    onValueChange = onLineHeightChange,
                    valueRange = 1.15f..2.3f
                )
            }

            if (showReaderExtras) {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.pageMargins, style = MaterialTheme.typography.labelLarge)
                        Text("${prefs.horizontalPaddingDp} dp", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = prefs.horizontalPaddingDp.toFloat(),
                        onValueChange = { onPaddingChange(it.toInt()) },
                        valueRange = 8f..44f
                    )
                }

                if (onParagraphSpacingChange != null) {
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (isUk) "Відступ між абзацами" else "Paragraph Spacing", style = MaterialTheme.typography.labelLarge)
                            Text("${prefs.readerParagraphSpacingDp} dp", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = prefs.readerParagraphSpacingDp.toFloat(),
                            onValueChange = { onParagraphSpacingChange(it.toInt()) },
                            valueRange = 4f..32f
                        )
                    }
                }

                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.brightnessDim, style = MaterialTheme.typography.labelLarge)
                        Text("${(prefs.readerDimAlpha * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = prefs.readerDimAlpha,
                        onValueChange = onDimChange,
                        valueRange = 0f..0.55f
                    )
                }

                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.speechSpeed, style = MaterialTheme.typography.labelLarge)
                        Text(String.format(java.util.Locale.US, "%.1fx", prefs.ttsSpeed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = prefs.ttsSpeed,
                        onValueChange = onTtsSpeedChange,
                        valueRange = 0.6f..2.0f
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Reader mode & EPUB Reader ergonomics toggles
                if (onPagedModeChange != null) {
                    ReaderToggleRow(
                        label = if (isUk) "Посторінковий режим (зони натискання)" else "Paged Book Mode (Tap Zones)",
                        checked = prefs.readerPagedMode,
                        onCheckedChange = onPagedModeChange
                    )
                }
                ReaderToggleRow(
                    label = strings.textAlign + " (Justify)",
                    checked = prefs.textAlignJustify,
                    onCheckedChange = onJustifyChange
                )
                if (onParagraphIndentChange != null) {
                    ReaderToggleRow(
                        label = if (isUk) "Абзацний відступ (червоний рядок)" else "First-Line Paragraph Indent",
                        checked = prefs.readerParagraphIndent,
                        onCheckedChange = onParagraphIndentChange
                    )
                }
                if (onBoldTextChange != null) {
                    ReaderToggleRow(
                        label = if (isUk) "Напівжирний шрифт (контраст)" else "Medium-Bold Text Contrast",
                        checked = prefs.readerBoldText,
                        onCheckedChange = onBoldTextChange
                    )
                }
                if (onTwoColumnChange != null) {
                    ReaderToggleRow(
                        label = if (isUk) "2 колонки у горизонтальному режимі" else "Two-Column Spread in Landscape",
                        checked = prefs.readerTwoColumnLandscape,
                        onCheckedChange = onTwoColumnChange
                    )
                }
                if (onVolumeKeyNavChange != null) {
                    ReaderToggleRow(
                        label = if (isUk) "Гортання кнопками гучності" else "Volume Keys Page Turning",
                        checked = prefs.readerVolumeKeyNav,
                        onCheckedChange = onVolumeKeyNavChange
                    )
                }
                if (onKeepScreenOnChange != null) {
                    ReaderToggleRow(
                        label = if (isUk) "Не вимикати екран під час читання" else "Keep Screen Awake While Reading",
                        checked = prefs.readerKeepScreenOn,
                        onCheckedChange = onKeepScreenOnChange
                    )
                }
                if (onMiniStatusBarChange != null) {
                    ReaderToggleRow(
                        label = if (isUk) "Нижня міні-панель (час, %, розділ)" else "Bottom Mini Status Bar (Time, %, Chapter)",
                        checked = prefs.readerShowMiniStatusBar,
                        onCheckedChange = onMiniStatusBarChange
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun FindReplaceBar(
    sourceText: String,
    onApplyReplace: (String) -> Unit,
    onClose: () -> Unit
) {
    val strings = LocalAppStrings.current
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var matchCase by remember { mutableStateOf(false) }

    val matchCount = remember(sourceText, query, useRegex, matchCase) {
        if (query.isEmpty()) 0
        else runCatching {
            val opts = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            val pattern = if (useRegex) Regex(query, opts) else Regex(Regex.escape(query), opts)
            pattern.findAll(sourceText).count()
        }.getOrDefault(0)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.FindReplace, contentDescription = strings.findReplace, modifier = Modifier.size(18.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(strings.findPlaceholder) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$matchCount",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = strings.cancel)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    placeholder = { Text(strings.replacePlaceholder) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = query.isNotEmpty() && matchCount > 0,
                    onClick = {
                        runCatching {
                            val opts = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
                            val pattern = if (useRegex) Regex(query, opts) else Regex(Regex.escape(query), opts)
                            onApplyReplace(pattern.replace(sourceText, replacement))
                        }
                    }
                ) {
                    Text(strings.replaceAll)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = matchCase,
                    onClick = { matchCase = !matchCase },
                    label = { Text(strings.matchCase) }
                )
                FilterChip(
                    selected = useRegex,
                    onClick = { useRegex = !useRegex },
                    label = { Text(strings.regexMode) }
                )
            }
        }
    }
}

@Composable
fun HighlightDot(
    color: Color,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = contentDescription,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
