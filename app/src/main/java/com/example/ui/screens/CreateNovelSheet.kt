package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Novel
import com.example.data.StudioConstants
import com.example.ui.components.OptionChipRow
import com.example.ui.viewmodel.ConceptSparkState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateNovelSheet(
    defaultAuthorName: String,
    conceptState: ConceptSparkState,
    isCreating: Boolean,
    creationStatus: String,
    onSparkConcept: (idea: String, genre: String, tone: String, structure: String, artStyle: String) -> Unit,
    onResetConcept: () -> Unit,
    onCreateNovel: (
        novel: Novel,
        autoCast: Boolean,
        autoOutline: Boolean,
        autoCover: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var ideaSeed by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var authorName by remember { mutableStateOf(defaultAuthorName) }
    var genre by remember { mutableStateOf("Fantasy") }
    var tone by remember { mutableStateOf(StudioConstants.TONES.first()) }
    var plotStructure by remember { mutableStateOf(StudioConstants.PLOT_STRUCTURES.first()) }
    var premise by remember { mutableStateOf("") }
    var setting by remember { mutableStateOf("") }
    var themes by remember { mutableStateOf("") }
    var synopsis by remember { mutableStateOf("") }
    var artStyle by remember { mutableStateOf(StudioConstants.ART_STYLES.first()) }
    var coverPrompt by remember { mutableStateOf("") }

    var chapterCount by remember { mutableFloatStateOf(8f) }
    var wordsPerChapter by remember { mutableFloatStateOf(1200f) }
    var agentConcurrency by remember { mutableFloatStateOf(3f) }

    var autoCast by remember { mutableStateOf(true) }
    var autoOutline by remember { mutableStateOf(true) }
    var autoCover by remember { mutableStateOf(false) }

    LaunchedEffect(conceptState) {
        if (conceptState is ConceptSparkState.Ready) {
            val c = conceptState.concept
            title = c.title
            subtitle = c.subtitle
            if (c.genre.isNotBlank()) genre = c.genre
            if (c.tone.isNotBlank()) tone = c.tone
            premise = c.premise
            if (c.plotStructure.isNotBlank()) plotStructure = c.plotStructure
            setting = c.setting
            themes = c.themes
            synopsis = c.synopsis
            coverPrompt = c.coverPrompt
            onResetConcept()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isCreating) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = "Forge a New Novel",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Start from a single spark or customize every blueprint parameter.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))

            // AI Concept Spark Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Spark Concept with AI",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ideaSeed,
                        onValueChange = { ideaSeed = it },
                        placeholder = { Text("e.g., A deep-sea archivist hears songs from a sunken library...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("novel_idea_seed_input"),
                        minLines = 2,
                        maxLines = 4
                    )
                    Spacer(Modifier.height(10.dp))
                    if (conceptState is ConceptSparkState.Error) {
                        Text(
                            text = conceptState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = { onSparkConcept(ideaSeed, genre, tone, plotStructure, artStyle) },
                        enabled = conceptState !is ConceptSparkState.Loading && !isCreating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("spark_concept_button")
                    ) {
                        if (conceptState is ConceptSparkState.Loading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Imagining title, premise & cover art...")
                        } else {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Auto-Fill Concept with AI")
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Novel Title *") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("novel_title_input")
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Subtitle") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = authorName,
                    onValueChange = { authorName = it },
                    label = { Text("Pen Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(14.dp))
            Text("Genre", style = MaterialTheme.typography.titleSmall)
            OptionChipRow(StudioConstants.GENRES, genre, { genre = it })

            Spacer(Modifier.height(10.dp))
            Text("Tone & Voice", style = MaterialTheme.typography.titleSmall)
            OptionChipRow(StudioConstants.TONES, tone, { tone = it })

            Spacer(Modifier.height(10.dp))
            Text("Plot Structure", style = MaterialTheme.typography.titleSmall)
            OptionChipRow(StudioConstants.PLOT_STRUCTURES, plotStructure, { plotStructure = it })

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = premise,
                onValueChange = { premise = it },
                label = { Text("Premise / Logline") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = setting,
                onValueChange = { setting = it },
                label = { Text("World & Setting") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(14.dp))
            Text("Artwork Direction", style = MaterialTheme.typography.titleSmall)
            OptionChipRow(StudioConstants.ART_STYLES, artStyle, { artStyle = it })

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(6.dp))
                Text("Multi-Agent Studio Sizing", style = MaterialTheme.typography.titleMedium)
            }

            Spacer(Modifier.height(8.dp))
            SliderMetricRow(
                label = "Chapters",
                valueLabel = "${chapterCount.roundToInt()} chapters",
                value = chapterCount,
                range = 3f..20f,
                steps = 16,
                onChange = { chapterCount = it }
            )
            SliderMetricRow(
                label = "Words / Chapter",
                valueLabel = "~${(wordsPerChapter / 100).roundToInt() * 100} words",
                value = wordsPerChapter,
                range = 500f..3000f,
                steps = 9,
                onChange = { wordsPerChapter = it }
            )
            SliderMetricRow(
                label = "Parallel Agents",
                valueLabel = "${agentConcurrency.roundToInt()}x simultaneous",
                value = agentConcurrency,
                range = 1f..5f,
                steps = 3,
                onChange = { agentConcurrency = it }
            )

            Spacer(Modifier.height(12.dp))
            ToggleRow("Auto-generate Character Cast", "Builds 5 nuanced dossiers on creation", autoCast) { autoCast = it }
            ToggleRow("Auto-generate Plot Outline", "Creates chapter-by-chapter beats & art prompts", autoOutline) { autoOutline = it }
            ToggleRow("Auto-paint Cover Art", "Synthesizes a 3:4 jacket cover (takes ~40s)", autoCover) { autoCover = it }

            AnimatedVisibility(visible = isCreating) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = creationStatus.ifBlank { "Setting up studio..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val novel = Novel(
                        title = title.trim().ifEmpty { ideaSeed.trim().take(60).ifEmpty { "Untitled Novel" } },
                        subtitle = subtitle.trim(),
                        authorName = authorName.trim(),
                        genre = genre,
                        tone = tone,
                        premise = premise.trim().ifEmpty { ideaSeed.trim() },
                        plotStructure = plotStructure,
                        setting = setting.trim(),
                        themes = themes.trim(),
                        targetChapterCount = chapterCount.roundToInt().toLong(),
                        targetWordsPerChapter = ((wordsPerChapter / 100f).roundToInt() * 100L).coerceIn(300L, 5000L),
                        agentConcurrency = agentConcurrency.roundToInt().toLong().coerceIn(1L, 5L),
                        artStyle = artStyle,
                        coverPrompt = coverPrompt.trim(),
                        synopsis = synopsis.trim()
                    )
                    onCreateNovel(novel, autoCast, autoOutline, autoCover)
                },
                enabled = !isCreating && conceptState !is ConceptSparkState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("create_novel_submit_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Create Novel Studio", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SliderMetricRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
