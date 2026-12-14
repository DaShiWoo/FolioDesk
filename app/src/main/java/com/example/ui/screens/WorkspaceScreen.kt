package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DocumentEntity
import com.example.data.local.ReadingProgressEntity
import com.example.data.preferences.UserPreferences
import com.example.domain.DocumentFormat
import com.example.domain.WorkspaceFilter
import com.example.engine.formatBytes
import com.example.ui.components.FormatBadge
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalViewportMetrics

@Composable
fun WorkspaceScreen(
    prefs: UserPreferences,
    documents: List<DocumentEntity>,
    allDocumentsCount: Int,
    progressMap: Map<String, ReadingProgressEntity>,
    searchQuery: String,
    selectedFilter: WorkspaceFilter,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (WorkspaceFilter) -> Unit,
    onCycleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onOpenDocument: (DocumentEntity, Boolean) -> Unit, // (doc, preferReader)
    onToggleFavorite: (DocumentEntity) -> Unit,
    onDeleteDocument: (DocumentEntity) -> Unit,
    onRequestCreate: () -> Unit,
    onRequestImport: () -> Unit,
    onRequestScanFolder: () -> Unit,
    onOpenAiForDoc: (DocumentEntity) -> Unit
) {
    val strings = LocalAppStrings.current
    val viewport = LocalViewportMetrics.current
    var fabExpanded by remember { mutableStateOf(false) }

    val filters = remember(strings) {
        listOf(
            WorkspaceFilter.ALL to strings.filterAll,
            WorkspaceFilter.MARKDOWN to strings.filterMarkdown,
            WorkspaceFilter.CODE to strings.filterCode,
            WorkspaceFilter.PDF to strings.filterPdf,
            WorkspaceFilter.WORD to strings.filterWord,
            WorkspaceFilter.SHEETS to strings.filterSheets,
            WorkspaceFilter.SLIDES to strings.filterSlides,
            WorkspaceFilter.BOOKS to strings.filterBooks,
            WorkspaceFilter.FAVORITES to strings.filterFavorites
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = viewport.screenPadding,
                end = viewport.screenPadding,
                top = viewport.scaledDp(10f),
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(viewport.itemSpacing)
        ) {
            // Editorial Hero Banner scaled cleanly to viewport height
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(viewport.heroBannerHeight)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_workspace_banner_1797241650859),
                            contentDescription = strings.workspaceTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
                                            MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = viewport.screenPadding, vertical = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.appName,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(onClick = onCycleTheme)
                                            .testTag("quick_theme_toggle")
                                    ) {
                                        val themeTag = when (prefs.themeMode) {
                                            AppThemeMode.PAPER_LIGHT -> strings.themePaper
                                            AppThemeMode.SEPIA -> strings.themeSepia
                                            AppThemeMode.INK_DARK -> strings.themeNight
                                        }
                                        Text(
                                            text = themeTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(onClick = onToggleLanguage)
                                            .testTag("quick_lang_toggle")
                                    ) {
                                        Text(
                                            text = prefs.language.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = strings.workspaceSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Search bar + quick actions row
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text(strings.searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = strings.searchPlaceholder) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = strings.cancel)
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workspace_search_input")
                )
            }

            // Format Filter Chips (Markdown & Code/JSON elevated first!)
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(filters) { (filter, label) ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { onFilterSelect(filter) },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            // Continue Working Carousel (when documents exist)
            if (documents.isNotEmpty() && searchQuery.isBlank() && selectedFilter == WorkspaceFilter.ALL) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.continueWorking,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(documents.take(5), key = { "recent_${it.id}" }) { doc ->
                                val fmt = DocumentFormat.fromId(doc.formatName)
                                val prog = progressMap[doc.id]?.progressPercent ?: 0f
                                Card(
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .width(viewport.scaledDp(176f))
                                        .clickable {
                                            val preferReader = fmt in setOf(DocumentFormat.EPUB, DocumentFormat.FB2)
                                            onOpenDocument(doc, preferReader)
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FormatBadge(
                                                format = fmt,
                                                overrideLabel = if (fmt == DocumentFormat.CODE) doc.detectedCodeLanguage else null
                                            )
                                            Text(
                                                text = formatBytes(doc.sizeBytes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = doc.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (prog > 0f) {
                                            LinearProgressIndicator(
                                                progress = { prog },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(CircleShape)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Empty State or Adaptive Document Grid
            if (documents.isEmpty()) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = if (allDocumentsCount == 0) strings.emptyWorkspaceTitle else strings.noResults,
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                text = strings.emptyWorkspaceHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onRequestCreate,
                                    modifier = Modifier.weight(1f).testTag("empty_create_btn")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.createNew, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = onRequestImport,
                                    modifier = Modifier.weight(1f).testTag("empty_import_btn")
                                ) {
                                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.importFile, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = "${strings.allDocuments} (${documents.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                val chunked = documents.chunked(viewport.gridColumns)
                items(chunked) { rowDocs ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(viewport.itemSpacing)
                    ) {
                        rowDocs.forEach { doc ->
                            DocumentCardItem(
                                doc = doc,
                                progress = progressMap[doc.id]?.progressPercent ?: 0f,
                                onOpenEditor = { onOpenDocument(doc, false) },
                                onOpenReader = { onOpenDocument(doc, true) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onOpenAi = { onOpenAiForDoc(doc) },
                                onDelete = { onDeleteDocument(doc) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(viewport.gridColumns - rowDocs.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Expandable Speed-Dial FAB
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(viewport.screenPadding),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(visible = fabExpanded) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpeedDialRow(
                        label = strings.scanFolder,
                        icon = Icons.Filled.FolderOpen,
                        onClick = { fabExpanded = false; onRequestScanFolder() }
                    )
                    SpeedDialRow(
                        label = strings.importFile,
                        icon = Icons.Filled.FileOpen,
                        onClick = { fabExpanded = false; onRequestImport() }
                    )
                    SpeedDialRow(
                        label = strings.createNew,
                        icon = Icons.Filled.Edit,
                        onClick = { fabExpanded = false; onRequestCreate() }
                    )
                }
            }

            ExtendedFloatingActionButton(
                onClick = { fabExpanded = !fabExpanded },
                icon = {
                    Icon(
                        imageVector = if (fabExpanded) Icons.Filled.Close else Icons.Filled.Add,
                        contentDescription = strings.createNew
                    )
                },
                text = { Text(if (fabExpanded) strings.cancel else strings.createNew) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("workspace_fab")
            )
        }
    }
}

@Composable
private fun SpeedDialRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 2.dp
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ) {
            Icon(icon, contentDescription = label)
        }
    }
}

@Composable
private fun DocumentCardItem(
    doc: DocumentEntity,
    progress: Float,
    onOpenEditor: () -> Unit,
    onOpenReader: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenAi: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val format = DocumentFormat.fromId(doc.formatName)
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .clickable {
                if (format in setOf(DocumentFormat.EPUB, DocumentFormat.FB2)) onOpenReader()
                else onOpenEditor()
            }
            .testTag("doc_card_${doc.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    FormatBadge(
                        format = format,
                        overrideLabel = if (format == DocumentFormat.CODE && doc.detectedCodeLanguage != "PLAIN") {
                            doc.detectedCodeLanguage
                        } else null
                    )
                    Text(
                        text = formatBytes(doc.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (doc.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = strings.filterFavorites,
                            tint = if (doc.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Menu", modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (format !in setOf(DocumentFormat.EPUB, DocumentFormat.FB2)) {
                                DropdownMenuItem(
                                    text = { Text(strings.openInEditor) },
                                    leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                    onClick = { menuOpen = false; onOpenEditor() }
                                )
                            }
                            if (format.isBookCapable || format.isCodeFormat) {
                                DropdownMenuItem(
                                    text = { Text(strings.openInReader) },
                                    leadingIcon = { Icon(Icons.Filled.MenuBook, null) },
                                    onClick = { menuOpen = false; onOpenReader() }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(strings.docAiTab) },
                                leadingIcon = { Icon(Icons.Filled.AutoAwesome, null) },
                                onClick = { menuOpen = false; onOpenAi() }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; onDelete() }
                            )
                        }
                    }
                }
            }

            Text(
                text = doc.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (doc.snippet.isNotBlank()) {
                Text(
                    text = doc.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                )
            }
        }
    }
}
