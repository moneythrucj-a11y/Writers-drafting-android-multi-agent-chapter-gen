package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NovelStatus(val label: String) {
    PLANNING("Planning"),
    DRAFTING("Drafting"),
    REVISING("Revising"),
    COMPLETE("Complete");

    companion object {
        fun fromRaw(raw: String): NovelStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PLANNING
    }
}

enum class ChapterStatus(val label: String) {
    OUTLINED("Outlined"),
    QUEUED("Queued"),
    DRAFTING("Drafting"),
    POLISHING("Polishing"),
    COMPLETE("Complete"),
    ERROR("Needs Retry");

    companion object {
        fun fromRaw(raw: String): ChapterStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OUTLINED
    }
}

enum class ExportFormat(
    val title: String,
    val extension: String,
    val mimeType: String,
    val subtitle: String,
    val badge: String
) {
    PDF(
        title = "Typeset PDF",
        extension = "pdf",
        mimeType = "application/pdf",
        subtitle = "Print-ready pages with cover art, TOC, illustrations & page numbers",
        badge = "PRINT"
    ),
    EPUB(
        title = "EPUB 3 E-Book",
        extension = "epub",
        mimeType = "application/epub+zip",
        subtitle = "Reflowable e-reader book with embedded cover & chapter images",
        badge = "E-BOOK"
    ),
    HTML(
        title = "Interactive HTML",
        extension = "html",
        mimeType = "text/html",
        subtitle = "Self-contained web edition with book typography & embedded art",
        badge = "WEB"
    ),
    MARKDOWN(
        title = "Markdown",
        extension = "md",
        mimeType = "text/markdown",
        subtitle = "Clean universal format ready for Scrivener, Vellum, or Git",
        badge = "DOCS"
    ),
    TXT(
        title = "Plain Manuscript",
        extension = "txt",
        mimeType = "text/plain",
        subtitle = "Submission-style manuscript text with word counts & scene breaks",
        badge = "DRAFT"
    ),
    JSON(
        title = "Project Archive",
        extension = "json",
        mimeType = "application/json",
        subtitle = "Complete structured backup of outline, characters & chapters",
        badge = "DATA"
    )
}

@Keep
@IgnoreExtraProperties
data class Novel(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subtitle: String = "",
    val authorName: String = "",
    val genre: String = "Fantasy",
    val tone: String = "Atmospheric & Cinematic",
    val premise: String = "",
    val plotStructure: String = "Three-Act",
    val setting: String = "",
    val themes: String = "",
    val targetChapterCount: Long = 10L,
    val targetWordsPerChapter: Long = 1500L,
    val agentConcurrency: Long = 3L,
    val artStyle: String = "Oil Painting Editorial",
    val coverPrompt: String = "",
    val coverFileName: String = "",
    val status: String = NovelStatus.PLANNING.name,
    val totalWords: Long = 0L,
    val completedChapters: Long = 0L,
    val synopsis: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: NovelStatus get() = NovelStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class NovelCharacter(
    @DocumentId val id: String = "",
    val userId: String = "",
    val novelId: String = "",
    val name: String = "",
    val role: String = "Supporting",
    val archetype: String = "",
    val age: String = "",
    val appearance: String = "",
    val personality: String = "",
    val backstory: String = "",
    val motivation: String = "",
    val arc: String = "",
    val voiceNotes: String = "",
    val relationships: String = "",
    val portraitFileName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Chapter(
    @DocumentId val id: String = "",
    val userId: String = "",
    val novelId: String = "",
    val chapterNumber: Long = 1L,
    val title: String = "",
    val actLabel: String = "Act I",
    val outlineBeat: String = "",
    val keyCharacters: List<String> = emptyList(),
    val sceneGoals: String = "",
    val content: String = "",
    val summary: String = "",
    val wordCount: Long = 0L,
    val status: String = ChapterStatus.OUTLINED.name,
    val agentName: String = "",
    val errorMessage: String = "",
    val imagePrompt: String = "",
    val imageFileName: String = "",
    val draftRevision: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: ChapterStatus get() = ChapterStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class ResearchItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val novelId: String = "",
    val title: String = "",
    val source: String = ResearchSource.WIKIPEDIA.name,
    val category: String = "Worldbuilding",
    val summary: String = "",
    val excerpt: String = "",
    val sourceUrl: String = "",
    val authorOrMeta: String = "",
    val tags: List<String> = emptyList(),
    val useInDrafting: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedSource: ResearchSource get() = ResearchSource.fromRaw(source)
}

enum class ResearchSource(val label: String, val badge: String) {
    WIKIPEDIA("Wikipedia", "WIKI"),
    OPEN_LIBRARY("Open Library", "BOOKS"),
    GUTENBERG("Classic Literature", "GUTENBERG"),
    CROSSREF("Scholarly Papers", "PAPER"),
    DATAMUSE("Literary Lexicon", "WORDS"),
    AI_BRIEF("AI Research Brief", "BRIEF"),
    CUSTOM("Author Note", "NOTE");

    companion object {
        fun fromRaw(raw: String): ResearchSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOM
    }
}

enum class SearchDatabaseFilter(val label: String) {
    ALL("All Sources"),
    WIKIPEDIA("Wikipedia"),
    OPEN_LIBRARY("Books"),
    GUTENBERG("Classics"),
    CROSSREF("Academic"),
    DATAMUSE("Lexicon")
}

data class OnlineSearchResult(
    val id: String,
    val title: String,
    val source: ResearchSource,
    val category: String,
    val summary: String,
    val excerpt: String,
    val sourceUrl: String,
    val authorOrMeta: String,
    val tags: List<String> = emptyList(),
    val thumbnailUrl: String = ""
)

data class AgentTaskState(
    val chapterId: String,
    val chapterNumber: Long,
    val chapterTitle: String,
    val agentName: String,
    val phase: String, // "Queued", "Drafting", "Polishing", "Summarizing", "Illustrating", "Done", "Error"
    val streamedWords: Int = 0,
    val targetWords: Int = 1500,
    val previewSnippet: String = "",
    val errorMessage: String = ""
)

data class ExportOptions(
    val includeCoverArt: Boolean = true,
    val includeChapterIllustrations: Boolean = true,
    val includeCharacterCodex: Boolean = true,
    val includePlotOutline: Boolean = true,
    val includeResearchNotes: Boolean = false
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

object StudioConstants {
    val GENRES = listOf(
        "Literary Fiction",
        "Fantasy",
        "Sci-Fi",
        "Mystery Thriller",
        "Historical Fiction",
        "Romance",
        "Gothic Horror",
        "Young Adult",
        "Speculative"
    )

    val TONES = listOf(
        "Atmospheric & Cinematic",
        "Lyrical & Emotional",
        "Witty & Fast-Paced",
        "Noir & Gritty",
        "Hopeful & Warm",
        "Tense & Suspenseful"
    )

    val PLOT_STRUCTURES = listOf(
        "Three-Act",
        "Hero's Journey",
        "Save the Cat",
        "Seven-Point",
        "Mystery Spiral",
        "Nonlinear Braid"
    )

    val ART_STYLES = listOf(
        "Oil Painting Editorial",
        "Watercolor Storybook",
        "Classic Woodcut Engraving",
        "Painterly Concept Art",
        "Minimalist Modern Jacket",
        "Golden Age Folio Illustration",
        "Atmospheric Film Still"
    )

    val CHARACTER_ROLES = listOf(
        "Protagonist",
        "Antagonist",
        "Deuteragonist",
        "Mentor",
        "Catalyst",
        "Supporting"
    )

    val RESEARCH_CATEGORIES = listOf(
        "Worldbuilding",
        "History",
        "Science & Tech",
        "Character Lore",
        "Atmosphere",
        "Literature",
        "Vocabulary"
    )

    val AGENT_NAMES = listOf(
        "Agent Alpha",
        "Agent Beta",
        "Agent Gamma",
        "Agent Delta",
        "Agent Epsilon"
    )

    fun countWords(text: String): Long {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0L
        return trimmed.split(Regex("\\s+")).count { it.isNotBlank() }.toLong()
    }
}
