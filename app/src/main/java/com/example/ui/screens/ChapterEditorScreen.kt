package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ChapterStatus
import com.example.data.StudioConstants
import com.example.data.UiState
import com.example.ui.components.ArtworkImage
import com.example.ui.components.ChapterStatusPill
import com.example.ui.components.FeedbackBanner
import com.example.ui.theme.ManuscriptProseStyle
import com.example.ui.viewmodel.NovelStudioViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterEditorScreen(
    viewModel: NovelStudioViewModel,
    chapterId: String,
    onBack: () -> Unit
) {
    val novelState by viewModel.novelState.collectAsStateWithLifecycle()
    val chaptersState by viewModel.chaptersState.collectAsStateWithLifecycle()
    val researchState by viewModel.researchState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val streamingMap by viewModel.streamingProse.collectAsStateWithLifecycle()
    val generatingArtIds by viewModel.generatingChapterArtIds.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    val novel = (novelState as? UiState.Success)?.data
    val chapter = (chaptersState as? UiState.Success)?.data?.firstOrNull { it.id == chapterId }
    val researchItems = (researchState as? UiState.Success)?.data.orEmpty()
    val liveStream = streamingMap[chapterId]
    val isStreaming = liveStream != null
    val isGeneratingArt = chapterId in generatingArtIds

    var isEditMode by remember { mutableStateOf(false) }
    var draftText by remember(chapterId) { mutableStateOf("") }
    var showArtDialog by remember { mutableStateOf(false) }
    var showRewriteDialog by remember { mutableStateOf(false) }
    var showResearchSheet by remember { mutableStateOf(false) }

    LaunchedEffect(chapter?.content) {
        if (!isEditMode && chapter != null) {
            draftText = chapter.content
        }
    }

    val displayedProse = liveStream ?: if (isEditMode) draftText else (chapter?.content ?: "")
    val liveWordCount = StudioConstants.countWords(displayedProse)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = chapter?.let { "Ch. ${it.chapterNumber}: ${it.title}" } ?: "Chapter",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isStreaming) "Agent streaming · $liveWordCount words"
                            else "$liveWordCount words · rev ${chapter?.draftRevision ?: 0}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isStreaming) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chapter_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to studio")
                    }
                },
                actions = {
                    if (isEditMode && chapter != null) {
                        IconButton(
                            onClick = {
                                viewModel.addOrUpdateChapter(
                                    chapter.copy(
                                        content = draftText,
                                        wordCount = StudioConstants.countWords(draftText),
                                        status = if (draftText.isNotBlank()) ChapterStatus.COMPLETE.name else ChapterStatus.OUTLINED.name
                                    ),
                                    isNew = false
                                )
                                isEditMode = false
                            },
                            modifier = Modifier.testTag("save_chapter_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = "Save chapter prose")
                        }
                    } else if (!isStreaming && chapter != null) {
                        IconButton(
                            onClick = {
                                draftText = chapter.content
                                isEditMode = true
                            },
                            modifier = Modifier.testTag("edit_chapter_mode_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit manuscript")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FeedbackBanner(
                message = errorBanner ?: statusBanner,
                isError = errorBanner != null,
                onDismiss = viewModel::dismissBanner
            )

            if (chapter == null || novel == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                // Chapter Header Illustration Card
                ArtworkImage(
                    artworkStorage = viewModel.artworkStorage,
                    novelId = novel.id,
                    fileName = chapter.imageFileName,
                    contentDescription = "Illustration for Chapter ${chapter.chapterNumber}",
                    titleFallback = chapter.title,
                    subtitleFallback = chapter.actLabel,
                    isGenerating = isGeneratingArt,
                    generatingLabel = "Painting chapter illustration (30–60s)...",
                    cornerRadius = 18.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )

                Spacer(Modifier.height(10.dp))

                // AI Action Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { viewModel.draftSingleChapter(chapter) },
                        enabled = !isStreaming,
                        label = { Text(if (chapter.content.isBlank()) "Draft" else "Redraft") },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("draft_chapter_chip")
                    )
                    AssistChip(
                        onClick = { viewModel.polishSingleChapter(chapter) },
                        enabled = !isStreaming && chapter.content.isNotBlank(),
                        label = { Text("Polish") },
                        leadingIcon = { Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("polish_chapter_chip")
                    )
                    AssistChip(
                        onClick = { showRewriteDialog = true },
                        enabled = !isStreaming,
                        label = { Text("Direct") },
                        leadingIcon = { Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { showArtDialog = true },
                        enabled = !isGeneratingArt,
                        label = { Text("Art") },
                        leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chapter_art_chip")
                    )
                    AssistChip(
                        onClick = { showResearchSheet = true },
                        label = { Text("Research") },
                        leadingIcon = { Icon(Icons.Filled.TravelExplore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chapter_research_chip")
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ChapterStatusPill(chapter.parsedStatus)
                    Text(
                        text = chapter.actLabel.ifBlank { "Manuscript" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                if (chapter.errorMessage.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = chapter.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (chapter.outlineBeat.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("OUTLINE BEAT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.height(4.dp))
                            Text(chapter.outlineBeat, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                Text(
                    text = "Chapter ${chapter.chapterNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(Modifier.height(18.dp))

                when {
                    isEditMode && !isStreaming -> {
                        OutlinedTextField(
                            value = draftText,
                            onValueChange = { draftText = it },
                            textStyle = ManuscriptProseStyle.copy(color = MaterialTheme.colorScheme.onBackground),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.secondary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chapter_prose_editor"),
                            minLines = 14
                        )
                    }
                    displayedProse.isBlank() -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Ready to Draft", style = MaterialTheme.typography.headlineSmall)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Launch a writing agent on this chapter, or start writing manually.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = { viewModel.draftSingleChapter(chapter) }) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Draft with AI")
                                    }
                                    OutlinedButton(onClick = { isEditMode = true }) {
                                        Text("Write Manually")
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = displayedProse,
                            style = ManuscriptProseStyle,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (isStreaming) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Streaming manuscript prose...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }

    if (showArtDialog && chapter != null) {
        var prompt by remember(chapter.imagePrompt) { mutableStateOf(chapter.imagePrompt) }
        AlertDialog(
            onDismissRequest = { showArtDialog = false },
            title = { Text("Chapter ${chapter.chapterNumber} Artwork", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paints a 16:9 widescreen scene illustration matching your book's art style (${novel?.artStyle.orEmpty()}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text("Scene illustration prompt") },
                        placeholder = { Text("Leave blank to auto-craft from drafted prose...") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.generateChapterArtwork(chapter, prompt)
                    showArtDialog = false
                }) {
                    Text("Generate Art")
                }
            },
            dismissButton = {
                TextButton(onClick = { showArtDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRewriteDialog && chapter != null) {
        var direction by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRewriteDialog = false },
            title = { Text("Direct Revision", style = MaterialTheme.typography.headlineSmall) },
            text = {
                OutlinedTextField(
                    value = direction,
                    onValueChange = { direction = it },
                    label = { Text("Guidance for the agent") },
                    placeholder = { Text("e.g., Increase suspense, add sharper dialogue, focus on sensory rain...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.draftSingleChapter(chapter, autoPolish = true, directionOverride = direction)
                    showRewriteDialog = false
                }) {
                    Text("Draft & Polish")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRewriteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showResearchSheet && chapter != null) {
        ChapterResearchSheet(
            savedItems = researchItems,
            searchQuery = searchQuery,
            searchResults = searchResults,
            isSearching = isSearching,
            searchError = searchError,
            onQueryChange = viewModel::setSearchQuery,
            onSearch = { q -> viewModel.searchOnline(q) },
            onSaveResult = { res -> viewModel.saveSearchResult(res) },
            onInsertSnippet = { snippet ->
                val base = if (isEditMode) draftText else chapter.content
                draftText = if (base.isBlank()) snippet else "$base\n\n$snippet"
                isEditMode = true
                showResearchSheet = false
            },
            onDismiss = { showResearchSheet = false }
        )
    }
}
