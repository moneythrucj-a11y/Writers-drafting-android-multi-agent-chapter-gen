package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Chapter
import com.example.data.ExportFormat
import com.example.data.ExportOptions
import com.example.data.NovelCharacter
import com.example.data.OnlineSearchResult
import com.example.data.ResearchItem
import com.example.data.UiState
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.FeedbackBanner
import com.example.ui.viewmodel.NovelStudioViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    viewModel: NovelStudioViewModel,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit
) {
    val context = LocalContext.current
    val novelState by viewModel.novelState.collectAsStateWithLifecycle()
    val charactersState by viewModel.charactersState.collectAsStateWithLifecycle()
    val chaptersState by viewModel.chaptersState.collectAsStateWithLifecycle()
    val researchState by viewModel.researchState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchFilter by viewModel.searchFilter.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val searchWarnings by viewModel.searchWarnings.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val isSynthesizingBrief by viewModel.isSynthesizingBrief.collectAsStateWithLifecycle()
    val agentTasks by viewModel.agentTasks.collectAsStateWithLifecycle()
    val isSwarmRunning by viewModel.isSwarmRunning.collectAsStateWithLifecycle()
    val isGeneratingOutline by viewModel.isGeneratingOutline.collectAsStateWithLifecycle()
    val isGeneratingCast by viewModel.isGeneratingCast.collectAsStateWithLifecycle()
    val isGeneratingCover by viewModel.isGeneratingCover.collectAsStateWithLifecycle()
    val generatingArtIds by viewModel.generatingChapterArtIds.collectAsStateWithLifecycle()
    val generatingPortraitIds by viewModel.generatingPortraitIds.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showOutlineDialog by remember { mutableStateOf(false) }
    var showCoverDialog by remember { mutableStateOf(false) }
    var editingChapter by remember { mutableStateOf<Pair<Chapter, Boolean>?>(null) }
    var editingCharacter by remember { mutableStateOf<Pair<NovelCharacter, Boolean>?>(null) }
    var deletingChapter by remember { mutableStateOf<Chapter?>(null) }
    var deletingCharacter by remember { mutableStateOf<NovelCharacter?>(null) }
    var editingResearch by remember { mutableStateOf<Pair<ResearchItem, Boolean>?>(null) }
    var deletingResearch by remember { mutableStateOf<ResearchItem?>(null) }
    var previewResearchItem by remember { mutableStateOf<ResearchItem?>(null) }
    var previewSearchResult by remember { mutableStateOf<OnlineSearchResult?>(null) }

    var pendingSaveRequest by remember { mutableStateOf<Pair<ExportFormat, ExportOptions>?>(null) }
    val saveDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val req = pendingSaveRequest ?: return@rememberLauncherForActivityResult
        pendingSaveRequest = null
        if (uri != null) {
            val out = context.contentResolver.openOutputStream(uri)
            if (out != null) {
                viewModel.exportToOutputStream(req.first, req.second, out)
            }
        }
    }

    val novel = (novelState as? UiState.Success)?.data
    val chapters = (chaptersState as? UiState.Success)?.data.orEmpty()
    val characters = (charactersState as? UiState.Success)?.data.orEmpty()
    val researchItems = (researchState as? UiState.Success)?.data.orEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = novel?.title ?: "Novel Studio",
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (novel != null) {
                            Text(
                                text = if (isSwarmRunning) "Multi-agent swarm active · ${novel.agentConcurrency}x lanes"
                                else "${novel.genre} · ${novel.artStyle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSwarmRunning) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("studio_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(if (selectedTab == 0) Icons.Filled.Bolt else Icons.Outlined.Bolt, contentDescription = null) },
                    label = { Text("Agents") },
                    modifier = Modifier.testTag("tab_agents")
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(if (selectedTab == 1) Icons.Filled.FormatListBulleted else Icons.Outlined.FormatListBulleted, contentDescription = null) },
                    label = { Text("Outline") },
                    modifier = Modifier.testTag("tab_outline")
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(if (selectedTab == 2) Icons.Filled.Groups else Icons.Outlined.Groups, contentDescription = null) },
                    label = { Text("Cast") },
                    modifier = Modifier.testTag("tab_cast")
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(if (selectedTab == 3) Icons.Filled.TravelExplore else Icons.Outlined.TravelExplore, contentDescription = null) },
                    label = { Text("Research") },
                    modifier = Modifier.testTag("tab_research")
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(if (selectedTab == 4) Icons.Filled.Download else Icons.Outlined.Download, contentDescription = null) },
                    label = { Text("Export") },
                    modifier = Modifier.testTag("tab_export")
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FeedbackBanner(
                message = errorBanner ?: statusBanner,
                isError = errorBanner != null,
                onDismiss = viewModel::dismissBanner
            )

            Box(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    novelState is UiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    novelState is UiState.Error -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = (novelState as UiState.Error).message,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    novel == null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("This novel was removed.")
                        }
                    }
                    else -> {
                        when (selectedTab) {
                            0 -> AgentsCommandTab(
                                novel = novel,
                                chapters = chapters,
                                characters = characters,
                                artworkStorage = viewModel.artworkStorage,
                                agentTasks = agentTasks,
                                isSwarmRunning = isSwarmRunning,
                                isGeneratingCover = isGeneratingCover,
                                onConcurrencyChange = { count ->
                                    viewModel.updateNovelSettings(mapOf("agentConcurrency" to count.toLong()))
                                },
                                onLaunchSwarm = { onlyInc, polish, illustrate ->
                                    viewModel.launchMultiAgentDraft(onlyInc, polish, illustrate)
                                },
                                onStopSwarm = viewModel::stopAllAgents,
                                onOpenCoverDialog = { showCoverDialog = true },
                                onQuickGenerateOutline = { showOutlineDialog = true },
                                onQuickGenerateCast = { viewModel.generateCast(count = 5) },
                                onOpenChapter = onOpenChapter
                            )
                            1 -> OutlineTab(
                                novel = novel,
                                chapters = chapters,
                                artworkStorage = viewModel.artworkStorage,
                                generatingArtIds = generatingArtIds,
                                isGeneratingOutline = isGeneratingOutline,
                                onOpenOutlineDialog = { showOutlineDialog = true },
                                onAddChapter = {
                                    val next = (chapters.maxOfOrNull { it.chapterNumber } ?: 0L) + 1L
                                    editingChapter = Chapter(
                                        novelId = novel.id,
                                        chapterNumber = next,
                                        title = "Chapter $next"
                                    ) to true
                                },
                                onEditChapterBeat = { ch -> editingChapter = ch to false },
                                onDeleteChapter = { ch -> deletingChapter = ch },
                                onOpenChapter = onOpenChapter,
                                onGenerateChapterArt = { ch -> viewModel.generateChapterArtwork(ch) }
                            )
                            2 -> CharactersTab(
                                novel = novel,
                                characters = characters,
                                artworkStorage = viewModel.artworkStorage,
                                generatingPortraitIds = generatingPortraitIds,
                                isGeneratingCast = isGeneratingCast,
                                onGenerateCast = { viewModel.generateCast(count = 5, append = false) },
                                onAddCharacter = {
                                    editingCharacter = NovelCharacter(novelId = novel.id) to true
                                },
                                onEditCharacter = { ch -> editingCharacter = ch to false },
                                onDeleteCharacter = { ch -> deletingCharacter = ch },
                                onGeneratePortrait = viewModel::generatePortrait
                            )
                            3 -> ResearchTab(
                                novel = novel,
                                savedItems = researchItems,
                                searchQuery = searchQuery,
                                searchFilter = searchFilter,
                                searchResults = searchResults,
                                searchWarnings = searchWarnings,
                                searchError = searchError,
                                isSearching = isSearching,
                                isSynthesizingBrief = isSynthesizingBrief,
                                onQueryChange = viewModel::setSearchQuery,
                                onFilterChange = viewModel::setSearchFilter,
                                onSearch = { q -> viewModel.searchOnline(q, searchFilter) },
                                onClearSearch = viewModel::clearSearch,
                                onSaveResult = { res -> viewModel.saveSearchResult(res) },
                                onSynthesizeBrief = viewModel::synthesizeBriefAndSave,
                                onAddNote = {
                                    editingResearch = ResearchItem(novelId = novel.id) to true
                                },
                                onEditNote = { item -> editingResearch = item to false },
                                onDeleteNote = { item -> deletingResearch = item },
                                onToggleUseInDrafting = viewModel::toggleResearchInDrafting,
                                onPreviewItem = { item -> previewResearchItem = item },
                                onPreviewResult = { res -> previewSearchResult = res }
                            )
                            4 -> ExportTab(
                                novel = novel,
                                chapters = chapters,
                                characters = characters,
                                researchCount = researchItems.size,
                                isExporting = isExporting,
                                onShareExport = { format, options ->
                                    viewModel.exportForShare(format, options) { file ->
                                        val share = viewModel.shareIntent(file, format)
                                        context.startActivity(
                                            android.content.Intent.createChooser(share, "Share ${novel.title} (${format.title})")
                                        )
                                    }
                                },
                                onSaveExport = { format, options ->
                                    pendingSaveRequest = format to options
                                    saveDocLauncher.launch(viewModel.suggestedFileName(format))
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showOutlineDialog && novel != null) {
        OutlineGeneratorDialog(
            initialChapterCount = novel.targetChapterCount.toInt(),
            onGenerate = { count, notes -> viewModel.generateOutline(count, notes) },
            onDismiss = { showOutlineDialog = false }
        )
    }

    if (showCoverDialog && novel != null) {
        CoverArtDialog(
            initialPrompt = novel.coverPrompt,
            initialStyle = novel.artStyle,
            onGenerate = { prompt, style ->
                if (style != novel.artStyle) {
                    viewModel.updateNovelSettings(mapOf("artStyle" to style))
                }
                viewModel.generateCoverArtwork(prompt)
            },
            onDismiss = { showCoverDialog = false }
        )
    }

    editingChapter?.let { (ch, isNew) ->
        ChapterBeatDialog(
            initial = ch,
            isNew = isNew,
            onSave = { updated -> viewModel.addOrUpdateChapter(updated, isNew) },
            onDismiss = { editingChapter = null }
        )
    }

    editingCharacter?.let { (ch, isNew) ->
        CharacterEditorDialog(
            initial = ch,
            isNew = isNew,
            onSave = { updated -> viewModel.saveCharacter(updated, isNew) },
            onDismiss = { editingCharacter = null }
        )
    }

    deletingChapter?.let { ch ->
        ConfirmDeleteDialog(
            title = "Delete Chapter ${ch.chapterNumber}?",
            body = "Removes \"${ch.title}\" and its drafted prose.",
            onConfirm = {
                viewModel.deleteChapter(ch.id)
                deletingChapter = null
            },
            onDismiss = { deletingChapter = null }
        )
    }

    deletingCharacter?.let { ch ->
        ConfirmDeleteDialog(
            title = "Delete ${ch.name}?",
            body = "Removes this character dossier from the novel codex.",
            onConfirm = {
                viewModel.deleteCharacter(ch.id)
                deletingCharacter = null
            },
            onDismiss = { deletingCharacter = null }
        )
    }

    editingResearch?.let { (item, isNew) ->
        ResearchNoteEditorDialog(
            initial = item,
            isNew = isNew,
            onSave = { updated -> viewModel.saveCustomResearch(updated, isNew) },
            onDismiss = { editingResearch = null }
        )
    }

    deletingResearch?.let { item ->
        ConfirmDeleteDialog(
            title = "Remove reference?",
            body = "Deletes \"${item.title}\" from this novel's research database.",
            onConfirm = {
                viewModel.deleteResearch(item.id)
                deletingResearch = null
            },
            onDismiss = { deletingResearch = null }
        )
    }

    previewResearchItem?.let { item ->
        ResearchPreviewDialog(
            title = item.title,
            source = item.parsedSource,
            category = item.category,
            authorOrMeta = item.authorOrMeta,
            bodyText = item.excerpt.ifBlank { item.summary },
            sourceUrl = item.sourceUrl,
            onDismiss = { previewResearchItem = null }
        )
    }

    previewSearchResult?.let { res ->
        ResearchPreviewDialog(
            title = res.title,
            source = res.source,
            category = res.category,
            authorOrMeta = res.authorOrMeta,
            bodyText = res.excerpt.ifBlank { res.summary },
            sourceUrl = res.sourceUrl,
            primaryActionLabel = "Save to DB",
            onPrimaryAction = { viewModel.saveSearchResult(res) },
            onDismiss = { previewSearchResult = null }
        )
    }
}
