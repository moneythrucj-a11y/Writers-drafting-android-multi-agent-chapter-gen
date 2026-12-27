package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.Novel
import com.example.data.OnlineSearchResult
import com.example.data.ResearchItem
import com.example.data.ResearchSource
import com.example.data.SearchDatabaseFilter
import com.example.data.StudioConstants
import com.example.ui.components.SectionHeader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResearchTab(
    novel: Novel,
    savedItems: List<ResearchItem>,
    searchQuery: String,
    searchFilter: SearchDatabaseFilter,
    searchResults: List<OnlineSearchResult>,
    searchWarnings: List<String>,
    searchError: String?,
    isSearching: Boolean,
    isSynthesizingBrief: Boolean,
    onQueryChange: (String) -> Unit,
    onFilterChange: (SearchDatabaseFilter) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSaveResult: (OnlineSearchResult) -> Unit,
    onSynthesizeBrief: () -> Unit,
    onAddNote: () -> Unit,
    onEditNote: (ResearchItem) -> Unit,
    onDeleteNote: (ResearchItem) -> Unit,
    onToggleUseInDrafting: (ResearchItem) -> Unit,
    onPreviewItem: (ResearchItem) -> Unit,
    onPreviewResult: (OnlineSearchResult) -> Unit
) {
    val context = LocalContext.current
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = Online Search, 1 = Saved DB
    var selectedCategory by rememberSaveable { mutableStateOf("All") }

    val savedKeys = remember(savedItems) {
        savedItems.map { "${it.title.lowercase()}|${it.sourceUrl.lowercase()}" }.toSet()
    }
    val activeCount = savedItems.count { it.useInDrafting }

    val suggestedQueries = remember(novel.setting, novel.genre, novel.themes) {
        buildList {
            novel.setting.split(",", ";", ".")
                .map { it.trim() }
                .firstOrNull { it.length in 4..40 }
                ?.let { add(it) }
            novel.themes.split(",", ";")
                .map { it.trim() }
                .filter { it.length in 3..30 }
                .take(2)
                .forEach { add(it) }
            if (novel.genre.isNotBlank()) add("${novel.genre} tropes")
        }.distinct().take(4)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Research & Sources",
                subtitle = "$activeCount active reference${if (activeCount == 1) "" else "s"} guiding AI agents",
                icon = Icons.Filled.TravelExplore,
                action = {
                    IconButton(
                        onClick = onAddNote,
                        modifier = Modifier.testTag("add_research_note_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add custom research note")
                    }
                }
            )
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Online Search") },
                    modifier = Modifier.testTag("research_mode_search")
                )
                SegmentedButton(
                    selected = mode == 1,
                    onClick = { mode = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Filled.LibraryBooks, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Saved DB (${savedItems.size})") },
                    modifier = Modifier.testTag("research_mode_saved")
                )
            }
        }

        if (mode == 0) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search history, science, books, lexicon...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = onClearSearch) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                                }
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(searchQuery) }),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("research_search_input")
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onSearch(searchQuery) },
                        enabled = !isSearching && searchQuery.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("research_search_button")
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Searching...")
                        } else {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Search Databases")
                        }
                    }
                    if (searchResults.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onSynthesizeBrief,
                            enabled = !isSynthesizingBrief,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("synthesize_brief_button")
                        ) {
                            if (isSynthesizingBrief) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("AI Brief")
                            }
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchDatabaseFilter.entries) { filter ->
                        FilterChip(
                            selected = filter == searchFilter,
                            onClick = { onFilterChange(filter) },
                            label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("research_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            if (searchWarnings.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Some sources unavailable: ${searchWarnings.joinToString(" · ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            if (!searchError.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = searchError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (searchResults.isEmpty() && !isSearching && searchError.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text("Live Content Databases", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Query Wikipedia, Open Library, Project Gutenberg, Crossref academic papers, and the Datamuse literary lexicon—then save or synthesize briefs directly into your drafting agents.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (suggestedQueries.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Text("Suggested for this novel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(suggestedQueries) { q ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { onSearch(q) },
                                            label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                items(searchResults, key = { it.id }) { result ->
                    val isSaved = "${result.title.lowercase()}|${result.sourceUrl.lowercase()}" in savedKeys
                    OnlineSearchResultCard(
                        result = result,
                        isSaved = isSaved,
                        onSave = { onSaveResult(result) },
                        onPreview = { onPreviewResult(result) },
                        onOpenUrl = { url -> openExternalUrl(context, url) }
                    )
                }
            }
        } else {
            // --- Saved Content Database View ---
            val categories = listOf("All") + StudioConstants.RESEARCH_CATEGORIES
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }

            val filtered = if (selectedCategory == "All") savedItems
            else savedItems.filter { it.category.equals(selectedCategory, ignoreCase = true) }

            if (filtered.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                if (savedItems.isEmpty()) "Your research database is empty" else "No items in $selectedCategory",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Search online sources to save references, or add custom worldbuilding notes. Enabled items are automatically grounded in your AI outline, cast, and chapter drafts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { mode = 0 }) {
                                    Text("Search Online")
                                }
                                OutlinedButton(onClick = onAddNote) {
                                    Text("Add Note")
                                }
                            }
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    SavedResearchCard(
                        item = item,
                        onToggleUseInDrafting = { onToggleUseInDrafting(item) },
                        onPreview = { onPreviewItem(item) },
                        onEdit = { onEditNote(item) },
                        onDelete = { onDeleteNote(item) },
                        onOpenUrl = { url -> openExternalUrl(context, url) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun OnlineSearchResultCard(
    result: OnlineSearchResult,
    isSaved: Boolean,
    onSave: () -> Unit,
    onPreview: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPreview)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                if (result.thumbnailUrl.startsWith("https://")) {
                    AsyncImage(
                        model = result.thumbnailUrl,
                        contentDescription = result.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    SourceBadge(result.source, result.category)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = result.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (result.authorOrMeta.isNotBlank()) {
                        Text(
                            text = result.authorOrMeta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (result.summary.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (result.sourceUrl.isNotBlank()) {
                        IconButton(onClick = { onOpenUrl(result.sourceUrl) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open source link",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    TextButton(onClick = onPreview) {
                        Text("Read")
                    }
                }
                if (isSaved) {
                    TextButton(onClick = {}, enabled = false) {
                        Icon(Icons.Filled.BookmarkAdded, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Saved")
                    }
                } else {
                    OutlinedButton(onClick = onSave) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save to DB")
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedResearchCard(
    item: ResearchItem,
    onToggleUseInDrafting: () -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.useInDrafting) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPreview)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SourceBadge(item.parsedSource, item.category)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (item.useInDrafting) "In AI" else "Off",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.useInDrafting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = item.useInDrafting,
                        onCheckedChange = { onToggleUseInDrafting() }
                    )
                }
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.authorOrMeta.isNotBlank()) {
                Text(
                    text = item.authorOrMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.summary.isNotBlank() || item.excerpt.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.summary.ifBlank { item.excerpt },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.sourceUrl.isNotBlank()) {
                    IconButton(onClick = { onOpenUrl(item.sourceUrl) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open source", modifier = Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit research item", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete research item", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun SourceBadge(source: ResearchSource, category: String) {
    val bgColor = when (source) {
        ResearchSource.AI_BRIEF -> MaterialTheme.colorScheme.secondaryContainer
        ResearchSource.WIKIPEDIA -> MaterialTheme.colorScheme.primaryContainer
        ResearchSource.CROSSREF -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val fgColor = when (source) {
        ResearchSource.AI_BRIEF -> MaterialTheme.colorScheme.onSecondaryContainer
        ResearchSource.WIKIPEDIA -> MaterialTheme.colorScheme.onPrimaryContainer
        ResearchSource.CROSSREF -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(shape = RoundedCornerShape(6.dp), color = bgColor) {
            Text(
                text = source.badge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fgColor,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        Text(
            text = category,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun openExternalUrl(context: android.content.Context, rawUrl: String) {
    val trimmed = rawUrl.trim()
    if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)))
    }
}
