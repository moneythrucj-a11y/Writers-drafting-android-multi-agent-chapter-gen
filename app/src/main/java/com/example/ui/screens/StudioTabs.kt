package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.core.ArtworkStorage
import com.example.data.AgentTaskState
import com.example.data.Chapter
import com.example.data.ChapterStatus
import com.example.data.ExportFormat
import com.example.data.ExportOptions
import com.example.data.Novel
import com.example.data.NovelCharacter
import com.example.ui.components.ArtworkImage
import com.example.ui.components.ChapterStatusPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AgentCompleteColor
import com.example.ui.theme.AgentDraftingColor
import com.example.ui.theme.AgentPolishingColor
import com.example.ui.theme.AgentQueuedColor
import java.text.NumberFormat
import java.util.Locale

// --- TAB 1: Multi-Agent Command Center ---

@Composable
fun AgentsCommandTab(
    novel: Novel,
    chapters: List<Chapter>,
    characters: List<NovelCharacter>,
    artworkStorage: ArtworkStorage,
    agentTasks: Map<String, AgentTaskState>,
    isSwarmRunning: Boolean,
    isGeneratingCover: Boolean,
    onConcurrencyChange: (Int) -> Unit,
    onLaunchSwarm: (onlyIncomplete: Boolean, autoPolish: Boolean, autoIllustrate: Boolean) -> Unit,
    onStopSwarm: () -> Unit,
    onOpenCoverDialog: () -> Unit,
    onQuickGenerateOutline: () -> Unit,
    onQuickGenerateCast: () -> Unit,
    onOpenChapter: (String) -> Unit
) {
    var autoPolish by remember { mutableStateOf(true) }
    var autoIllustrate by remember { mutableStateOf(false) }
    val numFmt = remember { NumberFormat.getNumberInstance(Locale.US) }

    val totalWords = chapters.sumOf { it.wordCount }
    val completeCount = chapters.count { it.parsedStatus == ChapterStatus.COMPLETE }
    val progress = if (chapters.isEmpty()) 0f else completeCount.toFloat() / chapters.size.toFloat()
    val liveTasks = agentTasks.values.sortedBy { it.chapterNumber }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Cover + Quick Identity Hero
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    ArtworkImage(
                        artworkStorage = artworkStorage,
                        novelId = novel.id,
                        fileName = novel.coverFileName,
                        contentDescription = "Book cover for ${novel.title}",
                        titleFallback = novel.title,
                        subtitleFallback = novel.authorName,
                        isGenerating = isGeneratingCover,
                        generatingLabel = "Painting cover (30–60s)...",
                        cornerRadius = 12.dp,
                        modifier = Modifier
                            .width(106.dp)
                            .aspectRatio(3f / 4f)
                            .clickable(onClick = onOpenCoverDialog)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${novel.genre} · ${novel.plotStructure}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = novel.title,
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (novel.subtitle.isNotBlank()) {
                            Text(
                                text = novel.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "$completeCount/${chapters.size} chapters · ${numFmt.format(totalWords)} words · ${characters.size} cast",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.tertiary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onOpenCoverDialog,
                            enabled = !isGeneratingCover,
                            modifier = Modifier.testTag("generate_cover_button")
                        ) {
                            Icon(Icons.Filled.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (novel.coverFileName.isBlank()) "Generate Cover" else "Edit Cover Art")
                        }
                    }
                }
            }
        }

        // Parallel Multi-Agent Control Deck
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionHeader(
                        title = "Multi-Agent Swarm",
                        subtitle = "Run simultaneous AI writers across chapters with shared continuity",
                        icon = Icons.Filled.Bolt
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Simultaneous Agent Lanes",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        (1..5).forEach { count ->
                            val selected = novel.agentConcurrency.toInt() == count
                            FilterChip(
                                selected = selected,
                                onClick = { if (!isSwarmRunning) onConcurrencyChange(count) },
                                label = { Text("${count}x", style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("concurrency_${count}x_chip")
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Auto Line-Editor Polish", style = MaterialTheme.typography.titleSmall)
                            Text("Runs an editor pass after each draft", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoPolish, onCheckedChange = { autoPolish = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Auto Chapter Artwork", style = MaterialTheme.typography.titleSmall)
                            Text("Paints a 16:9 illustration per chapter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoIllustrate, onCheckedChange = { autoIllustrate = it })
                    }
                    Spacer(Modifier.height(12.dp))
                    if (isSwarmRunning) {
                        Button(
                            onClick = onStopSwarm,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("stop_swarm_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Pause All Active Agents")
                        }
                    } else {
                        val remaining = chapters.count { it.parsedStatus != ChapterStatus.COMPLETE || it.content.isBlank() }
                        Button(
                            onClick = { onLaunchSwarm(remaining > 0, autoPolish, autoIllustrate) },
                            enabled = chapters.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("launch_swarm_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    chapters.isEmpty() -> "Add Outline First"
                                    remaining > 0 -> "Draft $remaining Remaining (${novel.agentConcurrency}x Agents)"
                                    else -> "Re-Draft Whole Novel (${novel.agentConcurrency}x Agents)"
                                }
                            )
                        }
                    }
                }
            }
        }

        // Quick Setup shortcuts if empty
        if (characters.isEmpty() || chapters.isEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (characters.isEmpty()) {
                        OutlinedButton(
                            onClick = onQuickGenerateCast,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate Cast")
                        }
                    }
                    if (chapters.isEmpty()) {
                        OutlinedButton(
                            onClick = onQuickGenerateOutline,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate Outline")
                        }
                    }
                }
            }
        }

        // Live Agent Activity Monitor
        if (liveTasks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Live Agent Lanes",
                    subtitle = "Tap any chapter to watch live streaming prose"
                )
            }
            items(liveTasks, key = { it.chapterId }) { task ->
                AgentLaneCard(task = task, onClick = { onOpenChapter(task.chapterId) })
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun AgentLaneCard(task: AgentTaskState, onClick: () -> Unit) {
    val phaseColor = when (task.phase) {
        "Drafting" -> AgentDraftingColor
        "Polishing" -> AgentPolishingColor
        "Illustrating" -> MaterialTheme.colorScheme.secondary
        "Queued", "Summarizing" -> AgentQueuedColor
        "Done" -> AgentCompleteColor
        "Error" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val ratio = if (task.targetWords > 0) {
        (task.streamedWords.toFloat() / task.targetWords.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, phaseColor.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${task.agentName} · Ch. ${task.chapterNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    color = phaseColor
                )
                StatusPill(label = task.phase, color = phaseColor, pulsing = task.phase in setOf("Drafting", "Polishing", "Illustrating"))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = task.chapterTitle,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { if (task.phase == "Done") 1f else ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = phaseColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = task.errorMessage.ifBlank { task.previewSnippet.ifBlank { "${task.streamedWords} / ${task.targetWords} words" } },
                style = MaterialTheme.typography.bodySmall,
                color = if (task.errorMessage.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// --- TAB 2: Plot Outline ---

@Composable
fun OutlineTab(
    novel: Novel,
    chapters: List<Chapter>,
    artworkStorage: ArtworkStorage,
    generatingArtIds: Set<String>,
    isGeneratingOutline: Boolean,
    onOpenOutlineDialog: () -> Unit,
    onAddChapter: () -> Unit,
    onEditChapterBeat: (Chapter) -> Unit,
    onDeleteChapter: (Chapter) -> Unit,
    onOpenChapter: (String) -> Unit,
    onGenerateChapterArt: (Chapter) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Plot Outline",
                subtitle = "${novel.plotStructure} · ${chapters.size} chapters",
                action = {
                    Row {
                        IconButton(onClick = onAddChapter, modifier = Modifier.testTag("add_chapter_button")) {
                            Icon(Icons.Filled.Add, contentDescription = "Add chapter")
                        }
                        IconButton(
                            onClick = onOpenOutlineDialog,
                            enabled = !isGeneratingOutline,
                            modifier = Modifier.testTag("regen_outline_button")
                        ) {
                            if (isGeneratingOutline) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = "Generate outline with AI", tint = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            )
        }

        if (novel.synopsis.isNotBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("SYNOPSIS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.height(4.dp))
                        Text(novel.synopsis, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (chapters.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No outline chapters yet", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Generate a full multi-act outline customized to your characters and premise, or add chapters manually.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onOpenOutlineDialog, enabled = !isGeneratingOutline) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Generate Outline with AI")
                        }
                    }
                }
            }
        } else {
            items(chapters, key = { it.id }) { ch ->
                ChapterOutlineCard(
                    novelId = novel.id,
                    chapter = ch,
                    artworkStorage = artworkStorage,
                    isGeneratingArt = ch.id in generatingArtIds,
                    onOpen = { onOpenChapter(ch.id) },
                    onEditBeat = { onEditChapterBeat(ch) },
                    onGenerateArt = { onGenerateChapterArt(ch) },
                    onDelete = { onDeleteChapter(ch) }
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ChapterOutlineCard(
    novelId: String,
    chapter: Chapter,
    artworkStorage: ArtworkStorage,
    isGeneratingArt: Boolean,
    onOpen: () -> Unit,
    onEditBeat: () -> Unit,
    onGenerateArt: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("chapter_card_${chapter.chapterNumber}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${chapter.chapterNumber}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = chapter.actLabel.ifBlank { "Chapter" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ChapterStatusPill(chapter.parsedStatus)
            }
            Spacer(Modifier.height(8.dp))
            Text(text = chapter.title, style = MaterialTheme.typography.titleLarge)
            if (chapter.outlineBeat.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = chapter.outlineBeat,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (chapter.imageFileName.isNotBlank() || isGeneratingArt) {
                Spacer(Modifier.height(10.dp))
                ArtworkImage(
                    artworkStorage = artworkStorage,
                    novelId = novelId,
                    fileName = chapter.imageFileName,
                    contentDescription = "Chapter ${chapter.chapterNumber} artwork",
                    isGenerating = isGeneratingArt,
                    generatingLabel = "Painting scene art...",
                    cornerRadius = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${chapter.wordCount} words · rev ${chapter.draftRevision}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    IconButton(onClick = onGenerateArt, enabled = !isGeneratingArt) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = "Generate chapter artwork",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(onClick = onEditBeat) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit chapter outline",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete chapter",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

// --- TAB 3: Character Codex ---

@Composable
fun CharactersTab(
    novel: Novel,
    characters: List<NovelCharacter>,
    artworkStorage: ArtworkStorage,
    generatingPortraitIds: Set<String>,
    isGeneratingCast: Boolean,
    onGenerateCast: () -> Unit,
    onAddCharacter: () -> Unit,
    onEditCharacter: (NovelCharacter) -> Unit,
    onDeleteCharacter: (NovelCharacter) -> Unit,
    onGeneratePortrait: (NovelCharacter) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Character Codex",
                subtitle = "${characters.size} dossiers synced to drafting agents",
                action = {
                    Row {
                        IconButton(onClick = onAddCharacter, modifier = Modifier.testTag("add_character_button")) {
                            Icon(Icons.Filled.Add, contentDescription = "Add character")
                        }
                        IconButton(
                            onClick = onGenerateCast,
                            enabled = !isGeneratingCast,
                            modifier = Modifier.testTag("generate_cast_button")
                        ) {
                            if (isGeneratingCast) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = "Generate cast with AI", tint = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            )
        }

        if (characters.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No characters cast yet", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Generate a vivid ensemble with backstories, motivations, arcs, and voice notes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onGenerateCast, enabled = !isGeneratingCast) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Generate Cast with AI")
                        }
                    }
                }
            }
        } else {
            items(characters, key = { it.id }) { ch ->
                CharacterDossierCard(
                    novelId = novel.id,
                    character = ch,
                    artworkStorage = artworkStorage,
                    isGeneratingPortrait = ch.id in generatingPortraitIds,
                    onEdit = { onEditCharacter(ch) },
                    onDelete = { onDeleteCharacter(ch) },
                    onGeneratePortrait = { onGeneratePortrait(ch) }
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun CharacterDossierCard(
    novelId: String,
    character: NovelCharacter,
    artworkStorage: ArtworkStorage,
    isGeneratingPortrait: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onGeneratePortrait: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                ArtworkImage(
                    artworkStorage = artworkStorage,
                    novelId = novelId,
                    fileName = character.portraitFileName,
                    contentDescription = "Portrait of ${character.name}",
                    titleFallback = character.name.take(2).uppercase(),
                    isGenerating = isGeneratingPortrait,
                    generatingLabel = "Painting...",
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(character.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = listOfNotNull(
                            character.role.takeIf { it.isNotBlank() },
                            character.archetype.takeIf { it.isNotBlank() },
                            character.age.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (character.motivation.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Motivation: ${character.motivation}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (character.personality.isNotBlank() || character.backstory.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = character.backstory.ifBlank { character.personality },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (character.voiceNotes.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Voice: ${character.voiceNotes}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onGeneratePortrait, enabled = !isGeneratingPortrait) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = "Generate portrait",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit character", modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete character", modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

// --- TAB 4: Export & Manuscript ---

@Composable
fun ExportTab(
    novel: Novel,
    chapters: List<Chapter>,
    characters: List<NovelCharacter>,
    researchCount: Int = 0,
    isExporting: Boolean,
    onShareExport: (ExportFormat, ExportOptions) -> Unit,
    onSaveExport: (ExportFormat, ExportOptions) -> Unit
) {
    var selectedFormat by remember { mutableStateOf(ExportFormat.PDF) }
    var includeCover by remember { mutableStateOf(true) }
    var includeChapterArt by remember { mutableStateOf(true) }
    var includeCharacters by remember { mutableStateOf(true) }
    var includeOutline by remember { mutableStateOf(true) }
    var includeResearch by remember { mutableStateOf(false) }
    val numFmt = remember { NumberFormat.getNumberInstance(Locale.US) }

    val options = ExportOptions(
        includeCoverArt = includeCover,
        includeChapterIllustrations = includeChapterArt,
        includeCharacterCodex = includeCharacters,
        includePlotOutline = includeOutline,
        includeResearchNotes = includeResearch
    )

    val illustratedChapters = chapters.count { it.imageFileName.isNotBlank() }
    val totalWords = chapters.sumOf { it.wordCount }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Publish & Export",
                subtitle = "${numFmt.format(totalWords)} words · ${chapters.size} chapters · $illustratedChapters illustrated"
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Manuscript Contents", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    ExportToggle("Include Book Cover Art", includeCover) { includeCover = it }
                    ExportToggle("Include Chapter Illustrations ($illustratedChapters ready)", includeChapterArt) { includeChapterArt = it }
                    ExportToggle("Include Character Codex (${characters.size} cast)", includeCharacters) { includeCharacters = it }
                    ExportToggle("Include Plot Outline (${chapters.size} beats)", includeOutline) { includeOutline = it }
                    ExportToggle("Include Research & Citations ($researchCount saved)", includeResearch) { includeResearch = it }
                }
            }
        }

        item {
            Text("Choose Export Format", style = MaterialTheme.typography.titleSmall)
        }

        items(ExportFormat.entries) { format ->
            val selected = format == selectedFormat
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedFormat = format }
                    .testTag("export_format_${format.extension}"),
                shape = RoundedCornerShape(16.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = ".${format.extension.uppercase()}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(format.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(6.dp))
                            Text(format.badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        Text(format.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onShareExport(selectedFormat, options) },
                    enabled = !isExporting && chapters.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("export_share_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share .${selectedFormat.extension}")
                    }
                }
                OutlinedButton(
                    onClick = { onSaveExport(selectedFormat, options) },
                    enabled = !isExporting && chapters.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("export_save_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Copy")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ExportToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
