package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.Chapter
import com.example.data.Novel
import com.example.data.NovelCharacter
import com.example.data.OnlineSearchResult
import com.example.data.ResearchItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "NovelAiEngine"
private const val PRIMARY_TEXT_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_TEXT_MODEL = "gemini-3.5-flash-lite"
private const val IMAGE_MODEL = "gemini-nano-banana-2.1"

private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val CHAPTER_PRIMARY_TIMEOUT_MS = 45_000L
private const val CHAPTER_FALLBACK_TIMEOUT_MS = 55_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class GeneratedConcept(
    val title: String,
    val subtitle: String,
    val genre: String,
    val tone: String,
    val premise: String,
    val plotStructure: String,
    val setting: String,
    val themes: String,
    val synopsis: String,
    val coverPrompt: String
)

data class GeneratedCharacterDraft(
    val name: String,
    val role: String,
    val archetype: String,
    val age: String,
    val appearance: String,
    val personality: String,
    val backstory: String,
    val motivation: String,
    val arc: String,
    val voiceNotes: String,
    val relationships: String
)

data class GeneratedChapterBeat(
    val chapterNumber: Long,
    val title: String,
    val actLabel: String,
    val outlineBeat: String,
    val keyCharacters: List<String>,
    val sceneGoals: String,
    val imagePrompt: String
)

class NovelAiEngine {

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(fallbackTimeoutMs) { block(fallback) }
    }

    // --- Structured Schemas ---

    private val conceptSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Evocative, publishable novel title"),
            "subtitle" to Schema.string(description = "Short poetic subtitle or tagline"),
            "genre" to Schema.string(description = "Primary literary genre"),
            "tone" to Schema.string(description = "Mood and prose voice"),
            "premise" to Schema.string(description = "Compelling 2-3 sentence story premise"),
            "plotStructure" to Schema.string(description = "Best matching plot structure name"),
            "setting" to Schema.string(description = "Vivid world-building, time period, and locations"),
            "themes" to Schema.string(description = "Comma-separated core themes"),
            "synopsis" to Schema.string(description = "Back-cover blurb with stakes and hook"),
            "coverPrompt" to Schema.string(description = "Detailed art prompt for the book cover with no text")
        )
    )

    private val charactersSchema = Schema.obj(
        properties = mapOf(
            "characters" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(),
                        "role" to Schema.string(description = "Protagonist, Antagonist, Deuteragonist, Mentor, Catalyst, or Supporting"),
                        "archetype" to Schema.string(),
                        "age" to Schema.string(),
                        "appearance" to Schema.string(),
                        "personality" to Schema.string(),
                        "backstory" to Schema.string(),
                        "motivation" to Schema.string(),
                        "arc" to Schema.string(),
                        "voiceNotes" to Schema.string(),
                        "relationships" to Schema.string()
                    )
                )
            )
        )
    )

    private val outlineSchema = Schema.obj(
        properties = mapOf(
            "synopsis" to Schema.string(description = "Updated full arc synopsis"),
            "chapters" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "chapterNumber" to Schema.integer(),
                        "title" to Schema.string(),
                        "actLabel" to Schema.string(description = "e.g., Act I · Setup"),
                        "outlineBeat" to Schema.string(description = "Detailed 3-5 sentence scene sequence"),
                        "keyCharacters" to Schema.array(items = Schema.string()),
                        "sceneGoals" to Schema.string(description = "Emotional turn, conflict, and hook"),
                        "imagePrompt" to Schema.string(description = "Cinematic chapter illustration prompt with no text")
                    )
                )
            )
        )
    )

    private fun jsonModel(modelName: String, level: ThinkingLevel, schema: Schema, maxTokens: Int = 8192): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private fun proseModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.85f
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryConceptModel by lazy { jsonModel(PRIMARY_TEXT_MODEL, ThinkingLevel.LOW, conceptSchema, 4096) }
    private val fallbackConceptModel by lazy { jsonModel(FALLBACK_TEXT_MODEL, ThinkingLevel.MINIMAL, conceptSchema, 4096) }

    private val primaryCharsModel by lazy { jsonModel(PRIMARY_TEXT_MODEL, ThinkingLevel.LOW, charactersSchema, 8192) }
    private val fallbackCharsModel by lazy { jsonModel(FALLBACK_TEXT_MODEL, ThinkingLevel.MINIMAL, charactersSchema, 8192) }

    private val primaryOutlineModel by lazy { jsonModel(PRIMARY_TEXT_MODEL, ThinkingLevel.LOW, outlineSchema, 8192) }
    private val fallbackOutlineModel by lazy { jsonModel(FALLBACK_TEXT_MODEL, ThinkingLevel.MINIMAL, outlineSchema, 8192) }

    private val primaryProseModel by lazy { proseModel(PRIMARY_TEXT_MODEL, ThinkingLevel.LOW) }
    private val fallbackProseModel by lazy { proseModel(FALLBACK_TEXT_MODEL, ThinkingLevel.MINIMAL) }

    private val primaryBriefModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_TEXT_MODEL,
            generationConfig = generationConfig {
                temperature = 0.4f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackBriefModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_TEXT_MODEL,
            generationConfig = generationConfig {
                temperature = 0.4f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val fastUtilityModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_TEXT_MODEL,
            generationConfig = generationConfig {
                temperature = 0.5f
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private fun formatResearchBlock(research: List<ResearchItem>): String {
        val active = research.filter { it.useInDrafting }.take(10)
        if (active.isEmpty()) return ""
        return buildString {
            appendLine("RESEARCH & REFERENCE DATABASE (ground factual, cultural, historical, and atmospheric details accurately):")
            active.forEach { item ->
                val srcLabel = item.parsedSource.label
                val detail = item.excerpt.ifBlank { item.summary }.take(650)
                appendLine("- [${srcLabel} · ${item.category}] ${item.title}: $detail")
            }
        }.trim()
    }

    private fun imageModel(aspectRatio: AspectRatio): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(aspectRatio)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )

    private val coverImageModel by lazy { imageModel(AspectRatio.PORTRAIT_3x4) }
    private val chapterImageModel by lazy { imageModel(AspectRatio.LANDSCAPE_16x9) }
    private val portraitImageModel by lazy { imageModel(AspectRatio.SQUARE_1x1) }

    // --- 1. Spark Novel Concept ---

    suspend fun generateNovelConcept(
        ideaSeed: String,
        preferredGenre: String,
        preferredTone: String,
        preferredStructure: String,
        artStyle: String
    ): GeneratedConcept {
        val prompt = """
            You are a bestselling developmental editor and creative director.
            Transform this story spark into a rich, original, publishable novel concept.

            Story spark: ${ideaSeed.ifBlank { "Surprise me with an unforgettable high-concept novel." }}
            Preferred genre: $preferredGenre
            Preferred tone: $preferredTone
            Plot structure: $preferredStructure
            Cover art style: $artStyle

            Keep coverPrompt purely visual with NO text, letters, logos, or typography instructions.
        """.trimIndent()

        val rawJson = runWithFallback(primaryConceptModel, fallbackConceptModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
        val obj = JSONObject(rawJson)
        return GeneratedConcept(
            title = obj.optString("title", "Untitled Novel"),
            subtitle = obj.optString("subtitle", ""),
            genre = obj.optString("genre", preferredGenre),
            tone = obj.optString("tone", preferredTone),
            premise = obj.optString("premise", ideaSeed),
            plotStructure = obj.optString("plotStructure", preferredStructure),
            setting = obj.optString("setting", ""),
            themes = obj.optString("themes", ""),
            synopsis = obj.optString("synopsis", ""),
            coverPrompt = obj.optString("coverPrompt", "")
        )
    }

    // --- 2. Character Cast Generator ---

    suspend fun generateCharacters(
        novel: Novel,
        count: Int = 5,
        extraGuidance: String = "",
        research: List<ResearchItem> = emptyList()
    ): List<GeneratedCharacterDraft> {
        val researchBlock = formatResearchBlock(research)
        val prompt = """
            You are a master character architect crafting a compelling, deeply human novel cast.
            Generate exactly $count distinct, memorable characters that create rich dramatic tension.

            Novel Title: ${novel.title}
            Genre: ${novel.genre}
            Tone: ${novel.tone}
            Premise: ${novel.premise}
            Setting: ${novel.setting}
            Themes: ${novel.themes}
            Extra guidance: ${extraGuidance.ifBlank { "Include a Protagonist, Antagonist, Deuteragonist/Ally, Mentor or Catalyst, and a surprising wild-card Supporting character." }}
            ${if (researchBlock.isNotBlank()) "\n$researchBlock\n" else ""}
            For each character provide vivid visual appearance notes (useful for portrait generation),
            flaws, clear motivation, transformation arc, dialogue voice quirks, and relationships to other cast members.
        """.trimIndent()

        val rawJson = runWithFallback(primaryCharsModel, fallbackCharsModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("characters") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                add(
                    GeneratedCharacterDraft(
                        name = c.optString("name", "Character ${i + 1}"),
                        role = c.optString("role", "Supporting"),
                        archetype = c.optString("archetype", ""),
                        age = c.optString("age", ""),
                        appearance = c.optString("appearance", ""),
                        personality = c.optString("personality", ""),
                        backstory = c.optString("backstory", ""),
                        motivation = c.optString("motivation", ""),
                        arc = c.optString("arc", ""),
                        voiceNotes = c.optString("voiceNotes", ""),
                        relationships = c.optString("relationships", "")
                    )
                )
            }
        }
    }

    // --- 3. Plot Outline Generator ---

    suspend fun generatePlotOutline(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapterCount: Int,
        customNotes: String = "",
        research: List<ResearchItem> = emptyList()
    ): Pair<String, List<GeneratedChapterBeat>> {
        val castSummary = if (characters.isEmpty()) {
            "No characters locked yet; invent cohesive character roles as needed."
        } else {
            characters.joinToString("\n") { "- ${it.name} (${it.role}): ${it.motivation.take(180)}" }
        }
        val researchBlock = formatResearchBlock(research)
        val prompt = """
            You are a bestselling story architect. Create a tightly paced, emotionally resonant
            $chapterCount-chapter novel outline using the "${novel.plotStructure}" framework.

            Title: ${novel.title}
            Genre: ${novel.genre}
            Tone: ${novel.tone}
            Premise: ${novel.premise}
            Setting: ${novel.setting}
            Themes: ${novel.themes}
            Art Style: ${novel.artStyle}
            Author Customization Notes: ${customNotes.ifBlank { "Ensure escalating stakes, memorable turning points, and a deeply satisfying finale." }}

            Cast:
            $castSummary
            ${if (researchBlock.isNotBlank()) "\n$researchBlock\n" else ""}
            Generate an updated synopsis and exactly $chapterCount sequential chapters (chapterNumber 1 through $chapterCount).
            Every imagePrompt must describe a concrete cinematic scene from that chapter with NO text or letters.
        """.trimIndent()

        val rawJson = runWithFallback(primaryOutlineModel, fallbackOutlineModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
        val root = JSONObject(rawJson)
        val synopsis = root.optString("synopsis", novel.synopsis)
        val arr = root.optJSONArray("chapters") ?: return synopsis to emptyList()
        val beats = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val keyCharsArr = obj.optJSONArray("keyCharacters")
                val keyChars = buildList {
                    if (keyCharsArr != null) {
                        for (j in 0 until keyCharsArr.length()) {
                            val name = keyCharsArr.optString(j).trim()
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                }
                add(
                    GeneratedChapterBeat(
                        chapterNumber = obj.optLong("chapterNumber", i + 1L).coerceIn(1L, 100L),
                        title = obj.optString("title", "Chapter ${i + 1}"),
                        actLabel = obj.optString("actLabel", "Act I"),
                        outlineBeat = obj.optString("outlineBeat", ""),
                        keyCharacters = keyChars.take(15),
                        sceneGoals = obj.optString("sceneGoals", ""),
                        imagePrompt = obj.optString("imagePrompt", "")
                    )
                )
            }
        }.sortedBy { it.chapterNumber }
        return synopsis to beats
    }

    // --- 4. Streaming Multi-Agent Chapter Drafter ---

    suspend fun draftChapterStream(
        novel: Novel,
        chapter: Chapter,
        characters: List<NovelCharacter>,
        allChapters: List<Chapter>,
        agentName: String,
        directionOverride: String = "",
        research: List<ResearchItem> = emptyList(),
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        val prevChapter = allChapters.lastOrNull { it.chapterNumber == chapter.chapterNumber - 1L }
        val nextChapter = allChapters.firstOrNull { it.chapterNumber == chapter.chapterNumber + 1L }
        val activeCast = if (chapter.keyCharacters.isNotEmpty()) {
            characters.filter { c -> chapter.keyCharacters.any { it.contains(c.name, ignoreCase = true) || c.name.contains(it, ignoreCase = true) } }
                .ifEmpty { characters }
        } else characters

        val castBlock = activeCast.joinToString("\n") {
            "- ${it.name} (${it.role}, ${it.archetype}): ${it.personality}. Motivation: ${it.motivation}. Voice: ${it.voiceNotes}"
        }.ifBlank { "Use the characters implied by the chapter beat consistently." }

        val continuityBlock = buildString {
            if (prevChapter != null) {
                appendLine("Previous Chapter (Ch. ${prevChapter.chapterNumber}: ${prevChapter.title}):")
                appendLine(prevChapter.summary.ifBlank { prevChapter.outlineBeat })
            } else {
                appendLine("This is the opening chapter of the novel—hook the reader from the very first sentence.")
            }
            if (nextChapter != null) {
                appendLine("Upcoming Chapter Bridge (Ch. ${nextChapter.chapterNumber}: ${nextChapter.title}):")
                appendLine(nextChapter.outlineBeat.take(400))
            }
        }
        val researchBlock = formatResearchBlock(research)

        val targetWords = novel.targetWordsPerChapter.coerceIn(400L, 4000L)
        val prompt = """
            You are $agentName, a literary novelist drafting Chapter ${chapter.chapterNumber} of "${novel.title}".
            Write publication-grade, immersive narrative prose ready for a final manuscript—show don't tell,
            vivid sensory grounding, sharp subtext-rich dialogue, and zero meta-commentary or chapter title header.

            BOOK BIBLE:
            - Genre: ${novel.genre}
            - Tone & Voice: ${novel.tone}
            - Setting: ${novel.setting}
            - Core Themes: ${novel.themes}
            - Premise: ${novel.premise}

            ACTIVE CHARACTERS:
            $castBlock

            CONTINUITY:
            $continuityBlock
            ${if (researchBlock.isNotBlank()) "\n$researchBlock\n" else ""}
            CHAPTER ASSIGNMENT:
            - Chapter ${chapter.chapterNumber}: ${chapter.title} (${chapter.actLabel})
            - Outline Beat: ${chapter.outlineBeat}
            - Scene Goals & Tension: ${chapter.sceneGoals}
            - Target Length: approximately $targetWords words
            ${if (directionOverride.isNotBlank()) "- Special Revision Direction: $directionOverride" else ""}

            Begin directly with the prose of Chapter ${chapter.chapterNumber}. Do NOT include "Chapter X" heading, author notes, or trailing explanations.
        """.trimIndent()

        return runWithFallback(
            primary = primaryProseModel,
            fallback = fallbackProseModel,
            primaryTimeoutMs = CHAPTER_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = CHAPTER_FALLBACK_TIMEOUT_MS
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString().trim()
        }
    }

    // --- 5. Editor Agent Polish Pass ---

    suspend fun polishChapterStream(
        novel: Novel,
        chapter: Chapter,
        characters: List<NovelCharacter>,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        val voiceNotes = characters.joinToString("\n") { "- ${it.name}: ${it.voiceNotes}" }
        val prompt = """
            You are the Senior Copy & Line Editor performing a final manuscript polish on Chapter ${chapter.chapterNumber}: "${chapter.title}" of "${novel.title}".
            Elevate sentence rhythm, cut filler words and clichés, deepen sensory precision, sharpen character voice differentiation,
            and preserve every plot event and continuity beat. Maintain the target tone (${novel.tone}) and genre (${novel.genre}).

            Character Voices:
            $voiceNotes

            Draft Manuscript to Polish:
            ${chapter.content}

            Output ONLY the polished chapter prose—no title header, no notes, no change log.
        """.trimIndent()

        return runWithFallback(
            primary = primaryProseModel,
            fallback = fallbackProseModel,
            primaryTimeoutMs = CHAPTER_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = CHAPTER_FALLBACK_TIMEOUT_MS
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString().trim()
        }
    }

    // --- 6. Fast Continuity Summary & Image Prompt ---

    suspend fun summarizeChapter(chapter: Chapter): String {
        val excerpt = chapter.content.take(9000)
        if (excerpt.isBlank()) return chapter.outlineBeat
        val prompt = """
            Write a crisp 2-3 sentence continuity summary of this chapter covering key events,
            revelations, and emotional shift so other chapter-drafting agents stay consistent.

            Chapter ${chapter.chapterNumber}: ${chapter.title}
            $excerpt
        """.trimIndent()
        return withTimeout(PRIMARY_TIMEOUT_MS) {
            fastUtilityModel.generateContent(prompt).text?.trim().orEmpty()
        }
    }

    suspend fun craftChapterImagePrompt(novel: Novel, chapter: Chapter): String {
        val source = chapter.content.take(3500).ifBlank { chapter.outlineBeat }
        val prompt = """
            Write a single vivid, cinematic visual illustration prompt (2 sentences max) depicting the most iconic scene from this chapter.
            Match the art style: "${novel.artStyle}". Genre: ${novel.genre}. Setting: ${novel.setting}.
            CRITICAL: Describe lighting, composition, mood, and subjects only. Do NOT include any text, words, letters, watermarks, or book covers.

            Chapter ${chapter.chapterNumber}: ${chapter.title}
            $source
        """.trimIndent()
        return withTimeout(PRIMARY_TIMEOUT_MS) {
            fastUtilityModel.generateContent(prompt).text?.trim().orEmpty()
        }
    }

    // --- 6b. Online Research Brief Synthesizer ---

    suspend fun synthesizeResearchBrief(
        novel: Novel,
        query: String,
        results: List<OnlineSearchResult>
    ): String {
        val sourcesBlock = results.take(10).mapIndexed { idx, r ->
            """
            [${idx + 1}] (${r.source.label}) ${r.title} — ${r.authorOrMeta}
            URL: ${r.sourceUrl}
            ${r.excerpt.ifBlank { r.summary }.take(800)}
            """.trimIndent()
        }.joinToString("\n\n")

        val prompt = """
            You are a research editor assisting the author of "${novel.title}" (${novel.genre}, ${novel.tone}).
            Novel setting: ${novel.setting.ifBlank { "Unspecified" }}
            Novel premise: ${novel.premise.ifBlank { "Unspecified" }}

            Synthesize the retrieved online database entries below for the search "$query" into a crisp, practical writer's research brief:
            1. Key Facts & Authentic Details (bullet points, strictly grounded in the retrieved entries—no invented claims)
            2. Sensory & Vocabulary Cues (concrete objects, terms, textures, or period phrasing)
            3. Story Integration Ideas (2-3 concrete ways to weave these details into scenes or character conflict)
            4. Sources Cited (short numbered list matching the entries used)

            Retrieved Database Entries:
            $sourcesBlock
        """.trimIndent()

        return runWithFallback(primaryBriefModel, fallbackBriefModel) { model ->
            model.generateContent(prompt).text?.trim().orEmpty()
        }
    }

    // --- 7. Runtime AI Art Generation (Gemini Nano Banana 2.1) ---

    suspend fun generateCoverArt(novel: Novel, customPrompt: String? = null): Bitmap {
        val basePrompt = customPrompt?.takeIf { it.isNotBlank() }
            ?: novel.coverPrompt.takeIf { it.isNotBlank() }
            ?: "Atmospheric visual representation of ${novel.title}, ${novel.premise}, set in ${novel.setting}"
        val finalPrompt = buildString {
            append(basePrompt)
            append(". Art direction: ${novel.artStyle.ifBlank { "Oil Painting Editorial" }}.")
            append(" Genre mood: ${novel.genre}, ${novel.tone}.")
            append(" Award-winning fine-press novel jacket artwork, rich dramatic lighting, vertical portrait composition with clean breathing room for title typography, strictly NO text, NO letters, NO words, NO logos, NO watermark.")
        }
        return generateBitmap(coverImageModel, finalPrompt)
    }

    suspend fun generateChapterArt(novel: Novel, chapter: Chapter, customPrompt: String? = null): Bitmap {
        val basePrompt = customPrompt?.takeIf { it.isNotBlank() }
            ?: chapter.imagePrompt.takeIf { it.isNotBlank() }
            ?: "Iconic scene from ${chapter.title}: ${chapter.outlineBeat.ifBlank { chapter.sceneGoals }}"
        val finalPrompt = buildString {
            append(basePrompt)
            append(". Art direction: ${novel.artStyle.ifBlank { "Oil Painting Editorial" }}.")
            append(" Setting: ${novel.setting}. Mood: ${novel.tone}.")
            append(" Widescreen cinematic chapter header illustration, rich atmosphere, cohesive book illustration style, strictly NO text, NO letters, NO captions, NO watermark.")
        }
        return generateBitmap(chapterImageModel, finalPrompt)
    }

    suspend fun generateCharacterPortrait(novel: Novel, character: NovelCharacter): Bitmap {
        val finalPrompt = buildString {
            append("Expressive fine-art character portrait of ${character.name}, ")
            if (character.age.isNotBlank()) append("${character.age}, ")
            append("${character.role}. ")
            if (character.appearance.isNotBlank()) append("Appearance: ${character.appearance}. ")
            if (character.personality.isNotBlank()) append("Expression reflects ${character.personality}. ")
            append("Art style: ${novel.artStyle.ifBlank { "Oil Painting Editorial" }}. ")
            append("Setting ambiance: ${novel.setting}. Soft studio-grade rim lighting, head-and-shoulders framing, strictly NO text, NO letters, NO borders.")
        }
        return generateBitmap(portraitImageModel, finalPrompt)
    }

    private suspend fun generateBitmap(model: GenerativeModel, prompt: String): Bitmap {
        return withTimeout(IMAGE_TIMEOUT_MS) {
            val response = model.generateContent(prompt)
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image ?: throw IllegalStateException("No artwork was returned by the image model.")
        }
    }
}
