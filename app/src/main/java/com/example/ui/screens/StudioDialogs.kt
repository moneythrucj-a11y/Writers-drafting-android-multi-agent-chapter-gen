package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.Chapter
import com.example.data.NovelCharacter
import com.example.data.StudioConstants
import com.example.ui.components.OptionChipRow
import kotlin.math.roundToInt

@Composable
fun OutlineGeneratorDialog(
    initialChapterCount: Int,
    onGenerate: (chapterCount: Int, customNotes: String) -> Unit,
    onDismiss: () -> Unit
) {
    var count by remember { mutableFloatStateOf(initialChapterCount.coerceIn(3, 24).toFloat()) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Generate Plot Outline", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Rebuilds your chapter-by-chapter beats using your cast, premise, and structure. You can customize every chapter afterward.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Chapter Count", style = MaterialTheme.typography.bodySmall)
                    Text("${count.roundToInt()} chapters", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
                Slider(value = count, onValueChange = { count = it }, valueRange = 3f..20f, steps = 16)
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Custom twists or pacing notes") },
                    placeholder = { Text("e.g., Add a midpoint betrayal in Chapter 5...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onGenerate(count.roundToInt(), notes)
                onDismiss()
            }) {
                Text("Generate")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CoverArtDialog(
    initialPrompt: String,
    initialStyle: String,
    onGenerate: (prompt: String, style: String) -> Unit,
    onDismiss: () -> Unit
) {
    var prompt by remember { mutableStateOf(initialPrompt) }
    var style by remember { mutableStateOf(initialStyle.ifBlank { StudioConstants.ART_STYLES.first() }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Book Cover Studio", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Describe the visual jacket illustration (portrait 3:4). Text and letters are automatically excluded for clean typography.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Art Direction", style = MaterialTheme.typography.labelMedium)
                OptionChipRow(StudioConstants.ART_STYLES, style, { style = it })
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Cover visual prompt") },
                    placeholder = { Text("Leave blank to auto-craft from premise & setting...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onGenerate(prompt, style)
                onDismiss()
            }) {
                Text("Paint Cover")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ChapterBeatDialog(
    initial: Chapter,
    isNew: Boolean,
    onSave: (Chapter) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var actLabel by remember { mutableStateOf(initial.actLabel) }
    var beat by remember { mutableStateOf(initial.outlineBeat) }
    var goals by remember { mutableStateOf(initial.sceneGoals) }
    var charsText by remember { mutableStateOf(initial.keyCharacters.joinToString(", ")) }
    var imagePrompt by remember { mutableStateOf(initial.imagePrompt) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add Chapter" else "Edit Ch. ${initial.chapterNumber}", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = actLabel, onValueChange = { actLabel = it }, label = { Text("Act Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = beat, onValueChange = { beat = it }, label = { Text("Plot Beat / Events") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = goals, onValueChange = { goals = it }, label = { Text("Scene Goal & Conflict") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = charsText, onValueChange = { charsText = it }, label = { Text("Key Characters (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = imagePrompt, onValueChange = { imagePrompt = it }, label = { Text("Illustration Prompt") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                val updated = initial.copy(
                    title = title.trim().ifEmpty { "Chapter ${initial.chapterNumber}" },
                    actLabel = actLabel.trim(),
                    outlineBeat = beat.trim(),
                    sceneGoals = goals.trim(),
                    keyCharacters = charsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(15),
                    imagePrompt = imagePrompt.trim()
                )
                onSave(updated)
                onDismiss()
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CharacterEditorDialog(
    initial: NovelCharacter,
    isNew: Boolean,
    onSave: (NovelCharacter) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var role by remember { mutableStateOf(initial.role.ifBlank { StudioConstants.CHARACTER_ROLES.first() }) }
    var archetype by remember { mutableStateOf(initial.archetype) }
    var age by remember { mutableStateOf(initial.age) }
    var appearance by remember { mutableStateOf(initial.appearance) }
    var personality by remember { mutableStateOf(initial.personality) }
    var motivation by remember { mutableStateOf(initial.motivation) }
    var backstory by remember { mutableStateOf(initial.backstory) }
    var arc by remember { mutableStateOf(initial.arc) }
    var voiceNotes by remember { mutableStateOf(initial.voiceNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New Character" else "Edit ${initial.name}", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OptionChipRow(StudioConstants.CHARACTER_ROLES, role, { role = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = archetype, onValueChange = { archetype = it }, label = { Text("Archetype") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = age, onValueChange = { age = it }, label = { Text("Age") }, singleLine = true, modifier = Modifier.width(88.dp))
                }
                OutlinedTextField(value = appearance, onValueChange = { appearance = it }, label = { Text("Visual Appearance") }, minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = motivation, onValueChange = { motivation = it }, label = { Text("Motivation & Stakes") }, minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = personality, onValueChange = { personality = it }, label = { Text("Personality & Flaws") }, minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = backstory, onValueChange = { backstory = it }, label = { Text("Backstory") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = arc, onValueChange = { arc = it }, label = { Text("Character Arc") }, minLines = 1, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = voiceNotes, onValueChange = { voiceNotes = it }, label = { Text("Dialogue Voice Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    initial.copy(
                        name = name.trim().ifEmpty { "Unnamed Character" },
                        role = role,
                        archetype = archetype.trim(),
                        age = age.trim(),
                        appearance = appearance.trim(),
                        personality = personality.trim(),
                        motivation = motivation.trim(),
                        backstory = backstory.trim(),
                        arc = arc.trim(),
                        voiceNotes = voiceNotes.trim()
                    )
                )
                onDismiss()
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
