package com.example.ui.components

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.SummaryLength
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.viewmodel.DocAiUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocAiModalSheet(
    docId: String,
    docTitle: String,
    plainText: String,
    isCodeDocument: Boolean,
    preferCloudGemini: Boolean,
    aiState: DocAiUiState,
    language: AppLanguage,
    pdfPageBitmap: Bitmap? = null,
    onToggleCloudMode: (Boolean) -> Unit,
    onPrepare: () -> Unit,
    onSummarize: (SummaryLength, Boolean) -> Unit,
    onAskQuestion: (String, Boolean, Bitmap?) -> Unit,
    onJumpToParagraph: ((Int) -> Unit)? = null,
    onApplyCleanedText: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(docId, plainText.length) {
        onPrepare()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        DocAiPanelContent(
            docTitle = docTitle,
            plainText = plainText,
            isCodeDocument = isCodeDocument,
            preferCloudGemini = preferCloudGemini,
            aiState = aiState,
            language = language,
            pdfPageBitmap = pdfPageBitmap,
            onToggleCloudMode = onToggleCloudMode,
            onSummarize = onSummarize,
            onAskQuestion = onAskQuestion,
            onJumpToParagraph = { idx ->
                onJumpToParagraph?.invoke(idx)
                onDismiss()
            },
            onApplyCleanedText = onApplyCleanedText?.let { apply ->
                { cleaned ->
                    apply(cleaned)
                    onDismiss()
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocAiPanelContent(
    docTitle: String,
    plainText: String,
    isCodeDocument: Boolean,
    preferCloudGemini: Boolean,
    aiState: DocAiUiState,
    language: AppLanguage,
    pdfPageBitmap: Bitmap? = null,
    onToggleCloudMode: (Boolean) -> Unit,
    onSummarize: (SummaryLength, Boolean) -> Unit,
    onAskQuestion: (String, Boolean, Bitmap?) -> Unit,
    onJumpToParagraph: ((Int) -> Unit)? = null,
    onApplyCleanedText: ((String) -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val isUk = language == AppLanguage.UK
    val clipboard = LocalClipboardManager.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var summaryLength by remember { mutableStateOf(SummaryLength.MEDIUM) }
    var questionInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 620.dp)
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Offline/Cloud switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = docTitle.ifBlank { strings.docAiTab },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1
                )
                Text(
                    text = if (preferCloudGemini) strings.cloudGeminiBadge else strings.offlineNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = !preferCloudGemini,
                    onClick = { onToggleCloudMode(false) },
                    label = { Text(strings.offlineAiBadge, style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    modifier = Modifier.testTag("ai_mode_offline")
                )
                FilterChip(
                    selected = preferCloudGemini,
                    onClick = { onToggleCloudMode(true) },
                    label = { Text("Gemini", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    modifier = Modifier.testTag("ai_mode_cloud")
                )
            }
        }

        // 4 Tabs: Summary / Key Info / Q&A / Clean
        val tabs = listOf(strings.summaryTab, strings.keyInfoTab, strings.qaTab, strings.cleanTab)
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.clip(RoundedCornerShape(12.dp))
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                    modifier = Modifier.testTag("ai_tab_$idx")
                )
            }
        }

        // Error banner if present
        aiState.errorMessage?.let { err ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                // TAB 0: SUMMARY
                0 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            SummaryLength.SHORT to strings.summaryShort,
                            SummaryLength.MEDIUM to strings.summaryMedium,
                            SummaryLength.DETAILED to strings.summaryDetailed
                        ).forEach { (len, lbl) ->
                            FilterChip(
                                selected = summaryLength == len,
                                onClick = { summaryLength = len },
                                label = { Text(lbl) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onSummarize(summaryLength, preferCloudGemini) },
                            enabled = !aiState.isLoading,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("generate_summary_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.generateSummary)
                        }
                        if (aiState.summaryText.isNotBlank()) {
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(aiState.summaryText)) }
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = strings.copy, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (aiState.isLoading) {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (aiState.summaryText.isNotBlank()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (aiState.summaryEngineLabel.isNotBlank()) {
                                    Text(
                                        text = aiState.summaryEngineLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = aiState.summaryText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                // TAB 1: KEY INFO (100% instant offline extraction)
                1 -> {
                    val info = aiState.keyInfo
                    if (info != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricMiniCard(label = strings.words, value = "${info.wordCount}", modifier = Modifier.weight(1f))
                            MetricMiniCard(label = strings.readTimeMin, value = "~${info.estimatedReadMinutes}", modifier = Modifier.weight(1f))
                            MetricMiniCard(label = if (isUk) "Речень" else "Sentences", value = "${info.sentenceCount}", modifier = Modifier.weight(1f))
                        }

                        if (info.keywords.isNotEmpty()) {
                            SectionChipsCard(
                                title = if (isUk) "Ключові теми (TF-IDF)" else "Key Topics (TF-IDF)",
                                items = info.keywords
                            )
                        }
                        if (info.codeStructure.isNotEmpty()) {
                            SectionListCard(
                                title = if (isUk) "Структура коду / JSON" else "Code / JSON Structure",
                                items = info.codeStructure
                            )
                        }
                        if (info.actionItems.isNotEmpty()) {
                            SectionListCard(
                                title = if (isUk) "Знайдені задачі та дії" else "Detected Action Items",
                                items = info.actionItems
                            )
                        }
                        if (info.dates.isNotEmpty()) {
                            SectionChipsCard(
                                title = if (isUk) "Дати" else "Dates",
                                items = info.dates
                            )
                        }
                        if (info.numbersAndAmounts.isNotEmpty()) {
                            SectionChipsCard(
                                title = if (isUk) "Числа та показники" else "Numbers & Metrics",
                                items = info.numbersAndAmounts
                            )
                        }
                        if (info.headings.isNotEmpty()) {
                            SectionListCard(
                                title = if (isUk) "Заголовки та розділи" else "Headings & Outline",
                                items = info.headings
                            )
                        }
                        if (info.linksAndEmails.isNotEmpty()) {
                            SectionListCard(
                                title = if (isUk) "Посилання та контакти" else "Links & Contacts",
                                items = info.linksAndEmails
                            )
                        }
                    }
                }

                // TAB 2: Q&A (Offline BM25 + Cloud Gemini)
                2 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = questionInput,
                            onValueChange = { questionInput = it },
                            placeholder = { Text(strings.askQuestionHint) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_qa_input")
                        )
                        IconButton(
                            onClick = {
                                if (questionInput.isNotBlank()) {
                                    onAskQuestion(questionInput, preferCloudGemini, pdfPageBitmap)
                                    questionInput = ""
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .testTag("ai_qa_send")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = strings.askButton,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }

                    // Quick action chips
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isCodeDocument) {
                            AssistChip(
                                onClick = {
                                    val q = if (isUk) "Поясни структуру цього коду та знайди можливі помилки" else "Explain this code structure and flag any issues"
                                    onAskQuestion(q, preferCloudGemini, null)
                                },
                                label = { Text(strings.explainCode) }
                            )
                        }
                        if (preferCloudGemini) {
                            AssistChip(
                                onClick = {
                                    val q = if (isUk) "Переклади основний зміст документа англійською мовою" else "Translate the core content into Ukrainian"
                                    onAskQuestion(q, true, pdfPageBitmap)
                                },
                                leadingIcon = { Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(strings.translateDoc) }
                            )
                        }
                        if (pdfPageBitmap != null && preferCloudGemini) {
                            AssistChip(
                                onClick = {
                                    val q = if (isUk) "Опиши і розпізнай увесь текст із поточної сторінки PDF" else "Read and explain the current PDF page"
                                    onAskQuestion(q, true, pdfPageBitmap)
                                },
                                label = { Text(if (isUk) "Розібрати сторінку PDF" else "Analyze PDF Page") }
                            )
                        }
                    }

                    if (aiState.isLoading) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    aiState.qaHistory.forEach { qa ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = qa.question,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (qa.fromCloud) "Gemini" else "BM25",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Text(
                                    text = qa.answerText.ifBlank { "..." },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (qa.evidences.isNotEmpty()) {
                                    qa.evidences.forEach { ev ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = onJumpToParagraph != null) {
                                                    onJumpToParagraph?.invoke(ev.paragraphIndex)
                                                }
                                        ) {
                                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${strings.jumpToSource} #${ev.paragraphIndex + 1} (${ev.confidencePercent}%)",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    if (onJumpToParagraph != null) {
                                                        Icon(
                                                            Icons.Filled.NorthEast,
                                                            contentDescription = strings.jumpToSource,
                                                            modifier = Modifier.size(14.dp),
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = ev.excerpt,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 3
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 3: OFFLINE TEXT CLEANER
                3 -> {
                    val clean = aiState.cleanPreview
                    if (clean != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = if (isUk) "Офлайн-очищення форматування" else "Offline Text Cleanup",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                Text(
                                    text = if (isUk) {
                                        "Зайвих пробілів: ${clean.removedSpaces} • Склеєно переносів: ${clean.joinedLines} • Очищено тегів: ${clean.strippedTags}"
                                    } else {
                                        "Extra spaces: ${clean.removedSpaces} • Broken wraps joined: ${clean.joinedLines} • Stripped tags: ${clean.strippedTags}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = clean.cleanedText.take(600),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 10
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (onApplyCleanedText != null) {
                                        Button(
                                            onClick = { onApplyCleanedText(clean.cleanedText) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(strings.applyToDocument)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { clipboard.setText(AnnotatedString(clean.cleanedText)) }
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = strings.copy, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.copy)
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

@Composable
private fun MetricMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionChipsCard(title: String, items: List<String>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = item,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionListCard(title: String, items: List<String>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            items.forEach { item ->
                Text("• $item", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
