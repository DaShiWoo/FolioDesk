package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.UserPreferences
import com.example.ui.components.ThemeSegmentedRow
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AppFontChoice
import com.example.ui.theme.LocalViewportMetrics
import com.example.update.PlayUpdateUiState
import com.example.update.UpdateCheckStatus
import com.example.viewmodel.FolioViewModel

@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    documentsCount: Int,
    viewModel: FolioViewModel,
    updateState: PlayUpdateUiState,
    onRequestImportFont: () -> Unit = {},
    onCheckPlayUpdate: () -> Unit,
    onOpenClosedTesting: () -> Unit
) {
    val strings = LocalAppStrings.current
    val viewport = LocalViewportMetrics.current
    val isUk = prefs.language == AppLanguage.UK
    val customFonts by viewModel.customImportedFonts.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(viewport.screenPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(strings.settingsTitle, style = MaterialTheme.typography.headlineMedium)
        }

        // Theme selector
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(strings.appearanceSection, style = MaterialTheme.typography.titleMedium)
                    ThemeSegmentedRow(currentTheme = prefs.themeMode, onSelect = { viewModel.setThemeMode(it) })

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isUk) "Мова інтерфейсу" else "Interface Language", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = prefs.language == lang,
                                    onClick = { viewModel.setLanguage(lang) },
                                    label = { Text(lang.label) },
                                    modifier = Modifier.testTag("settings_lang_${lang.code}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Office Suite Mode Switcher (Simple vs Full PRO)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isUk) "Режим Офісу (Excel, Word, Слайд-студія)" else "Office Suite Mode (Excel, Word, Slides)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (isUk) "Простий — мінімум елементів для швидкого перегляду та правок. PRO — зведені таблиці, 55+ формул, діаграми, умовне форматування, таблиці Word та показ слайдів."
                        else "Simple — calm minimal editor. PRO — Pivot Tables, 55+ Excel formulas, charts, conditional formatting, Word tables & slideshow presentation mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !prefs.officeProMode,
                            onClick = { viewModel.setOfficeProMode(false) },
                            label = { Text(if (isUk) "Простий режим" else "Simple Mode") },
                            modifier = Modifier.weight(1f).testTag("settings_office_simple")
                        )
                        FilterChip(
                            selected = prefs.officeProMode,
                            onClick = { viewModel.setOfficeProMode(true) },
                            label = { Text(if (isUk) "Повний PRO Офіс" else "Full PRO Office") },
                            modifier = Modifier.weight(1f).testTag("settings_office_pro")
                        )
                    }
                }
            }
        }

        // All 8 bundled fonts selector (Reading & Code)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.typographySection, style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(
                            onClick = onRequestImportFont,
                            modifier = Modifier.testTag("settings_import_font_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Text(if (isUk) " .ttf / .otf" else " .ttf / .otf")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (isUk) "Зберігати шрифти документів" else "Use Original Document Fonts",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = if (isUk) "Автоматично завантажувати вбудовані шрифти з EPUB, DOCX, ODT, RTF"
                                else "Automatically render embedded & declared fonts from EPUB, DOCX, ODT, RTF",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.useDocumentEmbeddedFont,
                            onCheckedChange = { viewModel.setUseDocumentEmbeddedFont(it) }
                        )
                    }

                    if (customFonts.isNotEmpty()) {
                        Text(
                            text = if (isUk) "Імпортовані шрифти" else "Imported Custom Fonts",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        customFonts.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { cf ->
                                    val selected = !prefs.useDocumentEmbeddedFont && prefs.customImportedFontPath == cf.sourceFilePath
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(
                                            if (selected) 1.5.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { viewModel.setCustomImportedFontPath(cf.sourceFilePath) }
                                    ) {
                                        Column(Modifier.padding(10.dp)) {
                                            Text(cf.displayName, fontFamily = cf.fontFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = if (isUk) "Власний шрифт" else "Custom Font",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AppFontChoice.entries.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { font ->
                                val selected = prefs.customImportedFontPath.isNullOrBlank() && prefs.readerFont == font
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(
                                        if (selected) 1.5.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            viewModel.setCustomImportedFontPath(null)
                                            viewModel.setReaderFont(font)
                                        }
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(font.displayName, fontFamily = font.fontFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.fontSize, style = MaterialTheme.typography.labelLarge)
                        Text("${prefs.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(value = prefs.fontSizeSp, onValueChange = { viewModel.setFontSize(it) }, valueRange = 12f..32f)
                }
            }
        }

        // Default AI engine preference
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.aiEngineSection, style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (prefs.preferCloudGemini) strings.cloudGeminiBadge else strings.offlineAiBadge,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (isUk) "Офлайн AI (TextRank + BM25) працює завжди; Gemini Cloud дає глибокий генеративний аналіз за наявності мережі."
                                else "Offline AI (TextRank + BM25) works without internet; Gemini Cloud unlocks deep generative & PDF vision analysis when online.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.preferCloudGemini,
                            onCheckedChange = { viewModel.setPreferCloudGemini(it) }
                        )
                    }
                }
            }
        }

        // Native Google Play In-App Updates & Closed Testing Track Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (isUk) "Оновлення Google Play" else "Google Play Updates",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = "v${updateState.currentVersionName} (${updateState.currentVersionCode})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    val statusText = when (updateState.status) {
                        UpdateCheckStatus.CHECKING -> if (isUk) "Запит до Google Play..." else "Querying Google Play..."
                        UpdateCheckStatus.UP_TO_DATE -> if (isUk) "Встановлено актуальну збірку Google Play." else "You are on the latest Google Play build."
                        UpdateCheckStatus.UPDATE_REQUIRED -> if (isUk) "Знайдено новішу збірку (#${updateState.requiredVersionCode})." else "Newer build available (#${updateState.requiredVersionCode})."
                        UpdateCheckStatus.SILENT_IDLE -> if (isUk) "Тихий офлайн-режим: перевірка напряму через Google Play при старті й поверненні." else "Silent standby: checks Google Play directly on launch & resume."
                    }

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onCheckPlayUpdate,
                            enabled = updateState.status != UpdateCheckStatus.CHECKING,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_check_play_update")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Text(
                                text = if (isUk) " Перевірити" else " Check",
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenClosedTesting,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_closed_testing_link")
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null)
                            Text(
                                text = if (isUk) " Тестування" else " Testing",
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Pixel-Exact Dynamic Viewport Vector Calibration & Offline Storage Info
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isUk) "Векторне масштабування екрана" else "Native Vector Viewport Calibration",
                        style = MaterialTheme.typography.titleMedium
                    )
                    val pCal = viewport.portraitCalibration
                    val lCal = viewport.landscapeCalibration
                    Text(
                        text = if (isUk) {
                            "Активний екран: ${viewport.widthPx} × ${viewport.heightPx} px (${viewport.sizeClass.name}) • Масштаб: ${String.format(java.util.Locale.US, "%.2fx", viewport.vectorScale)}"
                        } else {
                            "Active viewport: ${viewport.widthPx} × ${viewport.heightPx} px (${viewport.sizeClass.name}) • Scale: ${String.format(java.util.Locale.US, "%.2fx", viewport.vectorScale)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (pCal != null && lCal != null) {
                        Text(
                            text = "Portrait: ${pCal.widthPx}×${pCal.heightPx} px  |  Landscape: ${lCal.widthPx}×${lCal.heightPx} px",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${strings.storageSection}: $documentsCount • ${strings.offlineReadyBadge}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
