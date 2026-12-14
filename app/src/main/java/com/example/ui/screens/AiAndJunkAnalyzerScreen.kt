package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DocumentEntity
import com.example.data.local.JunkScanReportEntity
import com.example.data.preferences.UserPreferences
import com.example.domain.DocumentFormat
import com.example.engine.JunkCategory
import com.example.engine.formatBytes
import com.example.ui.components.DocAiPanelContent
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalViewportMetrics
import com.example.viewmodel.DocAiUiState
import com.example.viewmodel.FolioViewModel
import com.example.viewmodel.JunkAuditUiState

@Composable
fun AiAndJunkAnalyzerScreen(
    prefs: UserPreferences,
    documents: List<DocumentEntity>,
    aiState: DocAiUiState,
    junkState: JunkAuditUiState,
    scanReports: List<JunkScanReportEntity>,
    initialDocId: String?,
    viewModel: FolioViewModel,
    onPickFolderToScan: () -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit
) {
    val strings = LocalAppStrings.current
    val viewport = LocalViewportMetrics.current
    val isUk = prefs.language == AppLanguage.UK

    var activeTab by remember(initialDocId) { mutableIntStateOf(if (initialDocId != null) 1 else 0) }
    var selectedDocId by remember(initialDocId, documents) {
        mutableStateOf(initialDocId ?: documents.firstOrNull()?.id)
    }
    var selectedDocText by remember(selectedDocId) { mutableStateOf("") }
    var showConfirmDelete by remember { mutableStateOf(false) }

    val selectedDoc = remember(selectedDocId, documents) { documents.firstOrNull { it.id == selectedDocId } }

    LaunchedEffect(selectedDoc?.id) {
        val d = selectedDoc ?: return@LaunchedEffect
        val text = viewModel.repository.extractPlainTextForAi(d)
        selectedDocText = text
        viewModel.prepareDocAi(d.id, d.title, text)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = viewport.screenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = strings.aiStudioTitle,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        TabRow(
            selectedTabIndex = activeTab,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.clip(RoundedCornerShape(12.dp))
        ) {
            Tab(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                text = { Text(strings.junkAuditTab, maxLines = 1) },
                modifier = Modifier.testTag("analyzer_tab_junk")
            )
            Tab(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                text = { Text(strings.docAiTab, maxLines = 1) },
                modifier = Modifier.testTag("analyzer_tab_doc_ai")
            )
        }

        if (activeTab == 0) {
            // ================= TAB 0: JUNK & DUPLICATES AUDITOR =================
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.CleaningServices, null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = if (isUk) "Офлайн-аудит папок (SHA-256 + SAF)" else "Offline Folder Audit (SHA-256 + SAF)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = if (isUk) {
                                    "Оберіть папку (наприклад, Завантаження або Документи). Додаток офлайн знайде точні дублікати, копії, порожні, тимчасові й великі файли без зайвих дозволів."
                                } else {
                                    "Choose any folder (e.g., Downloads or Documents). FolioDesk scans offline for exact SHA-256 duplicates, copies, temp junk, empty, and large files."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onPickFolderToScan,
                                enabled = !junkState.isScanning,
                                modifier = Modifier.fillMaxWidth().testTag("pick_folder_scan_btn")
                            ) {
                                Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.pickFolderToScan)
                            }
                        }
                    }
                }

                if (junkState.isScanning) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                Text("${strings.scanningFolder} (${junkState.scannedCount})", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                junkState.errorMessage?.let { err ->
                    item {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                        }
                    }
                }

                val audit = junkState.auditResult
                if (audit != null) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(audit.folderName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(
                                    text = "${strings.reclaimableSpace}: ${formatBytes(audit.reclaimableBytes)}  •  ${audit.totalFilesScanned} files",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.requestGeminiJunkAdvice() },
                                        enabled = !junkState.isGeneratingAdvice,
                                        modifier = Modifier.weight(1f).testTag("junk_ai_advice_btn")
                                    ) {
                                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.aiCleanupAdvice, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (junkState.selectedUris.isNotEmpty()) {
                                        Button(
                                            onClick = { showConfirmDelete = true },
                                            enabled = !junkState.isDeleting,
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier.weight(1f).testTag("junk_delete_selected_btn")
                                        ) {
                                            Icon(Icons.Filled.DeleteForever, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("${strings.deleteSelected} (${junkState.selectedUris.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (junkState.isGeneratingAdvice) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    }

                    junkState.aiAdvice?.let { advice ->
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Gemini Cleanup Strategy", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(advice.overview, style = MaterialTheme.typography.bodySmall)
                                    if (advice.safeToDelete.isNotEmpty()) {
                                        Text(if (isUk) "Безпечно видалити:" else "Safe to remove:", style = MaterialTheme.typography.labelLarge)
                                        advice.safeToDelete.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                    }
                                    if (advice.cautionWarnings.isNotEmpty()) {
                                        Text(if (isUk) "Перевірте перед видаленням:" else "Check carefully:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                                        advice.cautionWarnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                    }
                                    if (advice.organizationTips.isNotEmpty()) {
                                        Text(if (isUk) "Поради з організації:" else "Organization tips:", style = MaterialTheme.typography.labelLarge)
                                        advice.organizationTips.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                        }
                    }

                    // Grouped findings
                    JunkCategory.entries.forEach { cat ->
                        val itemsInCat = audit.findings.filter { it.category == cat }
                        if (itemsInCat.isNotEmpty()) {
                            item {
                                val title = when (cat) {
                                    JunkCategory.EXACT_DUPLICATE -> strings.duplicatesGroup
                                    JunkCategory.SIMILAR_COPY -> strings.similarCopiesGroup
                                    JunkCategory.TEMP_JUNK -> strings.tempJunkGroup
                                    JunkCategory.EMPTY_FILE -> strings.emptyFilesGroup
                                    JunkCategory.LARGE_FILE -> strings.largeFilesGroup
                                }
                                Text(
                                    text = "$title (${itemsInCat.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(itemsInCat, key = { it.uri.toString() }) { finding ->
                                val checked = finding.uri in junkState.selectedUris
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.toggleJunkSelection(finding.uri) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(checked = checked, onCheckedChange = { viewModel.toggleJunkSelection(finding.uri) })
                                        Column(Modifier.weight(1f)) {
                                            Text(finding.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${formatBytes(finding.sizeBytes)} • ${finding.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Past scan reports from Room
                if (scanReports.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.History, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (isUk) "Історія аудитів (локально)" else "Recent Audits (local)", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    items(scanReports, key = { it.id }) { rep ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(rep.folderName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${rep.totalFiles} files • ${formatBytes(rep.reclaimableBytes)} reclaimable • ${rep.duplicatesCount} duplicates",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // ================= TAB 1: DOCUMENT AI STUDIO =================
            if (documents.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(strings.emptyWorkspaceHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Text(strings.selectDocumentForAi, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(documents, key = { it.id }) { d ->
                        FilterChip(
                            selected = d.id == selectedDoc?.id,
                            onClick = { selectedDocId = d.id },
                            label = { Text(d.title.take(22), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (selectedDoc != null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        DocAiPanelContent(
                            docTitle = selectedDoc.title,
                            plainText = selectedDocText,
                            isCodeDocument = DocumentFormat.fromId(selectedDoc.formatName).isCodeFormat,
                            preferCloudGemini = prefs.preferCloudGemini,
                            aiState = aiState,
                            language = prefs.language,
                            onToggleCloudMode = { viewModel.setPreferCloudGemini(it) },
                            onSummarize = { len, cloud -> viewModel.runDocumentSummary(selectedDoc.id, selectedDoc.title, selectedDocText, len, cloud) },
                            onAskQuestion = { q, cloud, _ -> viewModel.askDocumentQuestion(selectedDoc.id, selectedDoc.title, selectedDocText, q, cloud) },
                            onJumpToParagraph = { onOpenDocument(selectedDoc) }
                        )
                    }
                }
            }
        }
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title = { Text(strings.confirmDeleteTitle) },
            text = { Text(strings.confirmDeleteMessage) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showConfirmDelete = false
                        viewModel.deleteSelectedJunk()
                    }
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) { Text(strings.cancel) }
            }
        )
    }
}
