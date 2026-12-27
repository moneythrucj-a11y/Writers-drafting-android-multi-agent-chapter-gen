package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.NovelAiEngine
import com.example.core.ArtworkStorage
import com.example.data.AgentTaskState
import com.example.data.Chapter
import com.example.data.ChapterStatus
import com.example.data.ExportFormat
import com.example.data.ExportOptions
import com.example.data.Novel
import com.example.data.NovelCharacter
import com.example.data.NovelRepository
import com.example.data.NovelStatus
import com.example.data.OnlineSearchResult
import com.example.data.ResearchItem
import com.example.data.ResearchSource
import com.example.data.SearchDatabaseFilter
import com.example.data.StudioConstants
import com.example.data.UiState
import com.example.export.ManuscriptExporter
import com.example.research.OnlineResearchService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.OutputStream

private const val TAG = "NovelStudioVM"

class NovelStudioViewModel(
    private val repository: NovelRepository,
    private val aiEngine: NovelAiEngine,
    val artworkStorage: ArtworkStorage,
    private val exporter: ManuscriptExporter,
    private val researchService: OnlineResearchService = OnlineResearchService(),
    private val currentUserId: String,
    val novelId: String
) : ViewModel() {

    val novelState: StateFlow<UiState<Novel?>> = repository.observeNovel(currentUserId, novelId)
        .map<Novel?, UiState<Novel?>> { UiState.Success(it) }
        .catch { error -> unwrapAndEmitError(error, "Failed to load novel.") { emit(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val charactersState: StateFlow<UiState<List<NovelCharacter>>> =
        repository.observeCharacters(currentUserId, novelId)
            .map<List<NovelCharacter>, UiState<List<NovelCharacter>>> { UiState.Success(it) }
            .catch { error -> unwrapAndEmitError(error, "Failed to load characters.") { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val chaptersState: StateFlow<UiState<List<Chapter>>> =
        repository.observeChapters(currentUserId, novelId)
            .map<List<Chapter>, UiState<List<Chapter>>> { UiState.Success(it) }
            .catch { error -> unwrapAndEmitError(error, "Failed to load chapters.") { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val researchState: StateFlow<UiState<List<ResearchItem>>> =
        repository.observeResearch(currentUserId, novelId)
            .map<List<ResearchItem>, UiState<List<ResearchItem>>> { UiState.Success(it) }
            .catch { error -> unwrapAndEmitError(error, "Failed to load research database.") { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private suspend fun <T> unwrapAndEmitError(
        error: Throwable,
        fallback: String,
        emitFn: suspend (UiState<T>) -> Unit
    ) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        Log.w(TAG, fallback, root)
        emitFn(UiState.Error(root.message ?: fallback))
    }

    // Live Multi-Agent Orchestrator State
    private val _agentTasks = MutableStateFlow<Map<String, AgentTaskState>>(emptyMap())
    val agentTasks: StateFlow<Map<String, AgentTaskState>> = _agentTasks.asStateFlow()

    private val _streamingProse = MutableStateFlow<Map<String, String>>(emptyMap())
    val streamingProse: StateFlow<Map<String, String>> = _streamingProse.asStateFlow()

    private val _isSwarmRunning = MutableStateFlow(false)
    val isSwarmRunning: StateFlow<Boolean> = _isSwarmRunning.asStateFlow()

    private val _isGeneratingOutline = MutableStateFlow(false)
    val isGeneratingOutline: StateFlow<Boolean> = _isGeneratingOutline.asStateFlow()

    private val _isGeneratingCast = MutableStateFlow(false)
    val isGeneratingCast: StateFlow<Boolean> = _isGeneratingCast.asStateFlow()

    private val _isGeneratingCover = MutableStateFlow(false)
    val isGeneratingCover: StateFlow<Boolean> = _isGeneratingCover.asStateFlow()

    private val _generatingChapterArtIds = MutableStateFlow<Set<String>>(emptySet())
    val generatingChapterArtIds: StateFlow<Set<String>> = _generatingChapterArtIds.asStateFlow()

    private val _generatingPortraitIds = MutableStateFlow<Set<String>>(emptySet())
    val generatingPortraitIds: StateFlow<Set<String>> = _generatingPortraitIds.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    // Online Search & Content Database Retrieval State
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchFilter = MutableStateFlow(SearchDatabaseFilter.ALL)
    val searchFilter: StateFlow<SearchDatabaseFilter> = _searchFilter.asStateFlow()

    private val _searchResults = MutableStateFlow<List<OnlineSearchResult>>(emptyList())
    val searchResults: StateFlow<List<OnlineSearchResult>> = _searchResults.asStateFlow()

    private val _searchWarnings = MutableStateFlow<List<String>>(emptyList())
    val searchWarnings: StateFlow<List<String>> = _searchWarnings.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _isSynthesizingBrief = MutableStateFlow(false)
    val isSynthesizingBrief: StateFlow<Boolean> = _isSynthesizingBrief.asStateFlow()

    private var searchJob: Job? = null
    private var swarmJob: Job? = null
    private val activeSingleJobs = mutableMapOf<String, Job>()

    private val currentNovel: Novel?
        get() = (novelState.value as? UiState.Success)?.data

    private val currentCharacters: List<NovelCharacter>
        get() = (charactersState.value as? UiState.Success)?.data.orEmpty()

    private val currentChapters: List<Chapter>
        get() = (chaptersState.value as? UiState.Success)?.data.orEmpty()

    private val currentResearch: List<ResearchItem>
        get() = (researchState.value as? UiState.Success)?.data.orEmpty()

    private val currentActiveResearch: List<ResearchItem>
        get() = currentResearch.filter { it.useInDrafting }

    fun dismissBanner() {
        _statusBanner.value = null
        _errorBanner.value = null
    }

    // --- Novel Settings ---

    fun updateNovelSettings(updates: Map<String, Any>) {
        viewModelScope.launch {
            val res = repository.updateNovel(currentUserId, novelId, updates)
            if (res.isFailure) {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Could not save settings."
            }
        }
    }

    // --- Outline Generator & CRUD ---

    fun generateOutline(chapterCount: Int, customNotes: String = "") {
        val novel = currentNovel ?: return
        if (_isGeneratingOutline.value) return
        viewModelScope.launch {
            _isGeneratingOutline.value = true
            try {
                val (synopsis, beats) = aiEngine.generatePlotOutline(
                    novel = novel,
                    characters = currentCharacters,
                    chapterCount = chapterCount.coerceIn(3, 30),
                    customNotes = customNotes,
                    research = currentActiveResearch
                )
                if (beats.isEmpty()) {
                    _errorBanner.value = "The AI returned an empty outline. Please try again."
                    return@launch
                }
                val newChapters = beats.map { b ->
                    Chapter(
                        userId = currentUserId,
                        novelId = novelId,
                        chapterNumber = b.chapterNumber,
                        title = b.title,
                        actLabel = b.actLabel,
                        outlineBeat = b.outlineBeat,
                        keyCharacters = b.keyCharacters,
                        sceneGoals = b.sceneGoals,
                        imagePrompt = b.imagePrompt,
                        status = ChapterStatus.OUTLINED.name
                    )
                }
                repository.replaceAllChapters(currentUserId, novelId, newChapters)
                repository.updateNovel(
                    currentUserId,
                    novelId,
                    mapOf(
                        "synopsis" to synopsis,
                        "targetChapterCount" to newChapters.size.toLong()
                    )
                )
                _statusBanner.value = "Generated ${newChapters.size}-chapter plot outline."
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Outline generation timed out. Try fewer chapters or retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Outline generation failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to generate plot outline."
            } finally {
                _isGeneratingOutline.value = false
            }
        }
    }

    fun addOrUpdateChapter(chapter: Chapter, isNew: Boolean) {
        viewModelScope.launch {
            val res = if (isNew) {
                val nextNum = (currentChapters.maxOfOrNull { it.chapterNumber } ?: 0L) + 1L
                repository.addChapter(currentUserId, novelId, chapter.copy(chapterNumber = nextNum))
                    .map { Unit }
            } else {
                val words = StudioConstants.countWords(chapter.content)
                repository.updateChapter(
                    currentUserId,
                    novelId,
                    chapter.id,
                    mapOf(
                        "title" to chapter.title.trim().take(200).ifEmpty { "Chapter ${chapter.chapterNumber}" },
                        "actLabel" to chapter.actLabel.trim().take(80),
                        "outlineBeat" to chapter.outlineBeat.trim().take(2500),
                        "sceneGoals" to chapter.sceneGoals.trim().take(1500),
                        "keyCharacters" to chapter.keyCharacters.take(15),
                        "imagePrompt" to chapter.imagePrompt.trim().take(1200),
                        "content" to chapter.content.take(150_000),
                        "summary" to chapter.summary.trim().take(2500),
                        "wordCount" to words.coerceIn(0L, 100_000L),
                        "status" to ChapterStatus.fromRaw(chapter.status).name
                    )
                )
            }
            if (res.isSuccess) {
                repository.recomputeNovelStats(currentUserId, novelId)
            } else {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save chapter."
            }
        }
    }

    fun deleteChapter(chapterId: String) {
        viewModelScope.launch {
            val res = repository.deleteChapter(currentUserId, novelId, chapterId)
            if (res.isFailure) {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete chapter."
            }
        }
    }

    // --- Character Generator & CRUD ---

    fun generateCast(count: Int = 5, guidance: String = "", append: Boolean = false) {
        val novel = currentNovel ?: return
        if (_isGeneratingCast.value) return
        viewModelScope.launch {
            _isGeneratingCast.value = true
            try {
                val drafts = aiEngine.generateCharacters(
                    novel = novel,
                    count = count.coerceIn(1, 10),
                    extraGuidance = guidance,
                    research = currentActiveResearch
                )
                if (drafts.isEmpty()) {
                    _errorBanner.value = "The AI returned no characters. Please try again."
                    return@launch
                }
                val models = drafts.map { d ->
                    NovelCharacter(
                        userId = currentUserId,
                        novelId = novelId,
                        name = d.name,
                        role = d.role,
                        archetype = d.archetype,
                        age = d.age,
                        appearance = d.appearance,
                        personality = d.personality,
                        backstory = d.backstory,
                        motivation = d.motivation,
                        arc = d.arc,
                        voiceNotes = d.voiceNotes,
                        relationships = d.relationships
                    )
                }
                if (append) {
                    models.forEach { repository.addCharacter(currentUserId, novelId, it) }
                } else {
                    repository.replaceAllCharacters(currentUserId, novelId, models)
                }
                _statusBanner.value = "Created ${models.size} character dossiers."
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Character generation timed out. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Cast generation failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to generate characters."
            } finally {
                _isGeneratingCast.value = false
            }
        }
    }

    fun saveCharacter(character: NovelCharacter, isNew: Boolean) {
        viewModelScope.launch {
            val res = if (isNew) {
                repository.addCharacter(currentUserId, novelId, character).map { Unit }
            } else {
                repository.updateCharacter(
                    currentUserId,
                    novelId,
                    character.id,
                    mapOf(
                        "name" to character.name.trim().take(120).ifEmpty { "Unnamed Character" },
                        "role" to character.role.trim().take(80).ifEmpty { "Supporting" },
                        "archetype" to character.archetype.trim().take(100),
                        "age" to character.age.trim().take(40),
                        "appearance" to character.appearance.trim().take(1200),
                        "personality" to character.personality.trim().take(1200),
                        "backstory" to character.backstory.trim().take(2500),
                        "motivation" to character.motivation.trim().take(1200),
                        "arc" to character.arc.trim().take(1200),
                        "voiceNotes" to character.voiceNotes.trim().take(800),
                        "relationships" to character.relationships.trim().take(1200)
                    )
                )
            }
            if (res.isFailure) {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save character."
            }
        }
    }

    fun deleteCharacter(characterId: String) {
        viewModelScope.launch {
            val res = repository.deleteCharacter(currentUserId, novelId, characterId)
            if (res.isFailure) {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete character."
            }
        }
    }

    // --- Online Search & Research Content Database ---

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchFilter(filter: SearchDatabaseFilter) {
        _searchFilter.value = filter
        val q = _searchQuery.value.trim()
        if (q.isNotEmpty()) {
            searchOnline(q, filter)
        }
    }

    fun searchOnline(query: String = _searchQuery.value, filter: SearchDatabaseFilter = _searchFilter.value) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            _searchError.value = "Enter a topic, era, place, book, or concept to search."
            return
        }
        _searchQuery.value = clean
        _searchFilter.value = filter
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _isSearching.value = true
            _searchError.value = null
            _searchWarnings.value = emptyList()
            try {
                val response = researchService.search(clean, filter)
                _searchResults.value = response.results
                _searchWarnings.value = response.warnings
                if (response.results.isEmpty() && response.warnings.isNotEmpty()) {
                    _searchError.value = "Unable to reach online databases. Check your connection and retry."
                } else if (response.results.isEmpty()) {
                    _searchError.value = "No matching entries found for \"$clean\". Try broader terms."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Online research search failed", e)
                _searchError.value = e.localizedMessage ?: "Search failed. Please try again."
            } finally {
                _isSearching.value = false
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _searchWarnings.value = emptyList()
        _searchError.value = null
    }

    fun saveSearchResult(result: OnlineSearchResult, useInDrafting: Boolean = true) {
        viewModelScope.launch {
            val item = ResearchItem(
                userId = currentUserId,
                novelId = novelId,
                title = result.title,
                source = result.source.name,
                category = result.category,
                summary = result.summary,
                excerpt = result.excerpt,
                sourceUrl = result.sourceUrl,
                authorOrMeta = result.authorOrMeta,
                tags = result.tags,
                useInDrafting = useInDrafting
            )
            val res = repository.addResearchItem(currentUserId, novelId, item)
            if (res.isSuccess) {
                _statusBanner.value = "Saved \"${result.title.take(36)}\" to Research DB."
            } else {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save reference."
            }
        }
    }

    fun saveCustomResearch(item: ResearchItem, isNew: Boolean) {
        viewModelScope.launch {
            val res = if (isNew) {
                repository.addResearchItem(currentUserId, novelId, item).map { Unit }
            } else {
                repository.updateResearchItem(
                    currentUserId,
                    novelId,
                    item.id,
                    mapOf(
                        "title" to item.title.trim().take(200).ifEmpty { "Untitled Note" },
                        "source" to ResearchSource.fromRaw(item.source).name,
                        "category" to item.category.trim().take(60).ifEmpty { "Worldbuilding" },
                        "summary" to item.summary.trim().take(2000),
                        "excerpt" to item.excerpt.trim().take(12_000),
                        "sourceUrl" to item.sourceUrl.trim().take(1000),
                        "authorOrMeta" to item.authorOrMeta.trim().take(300),
                        "tags" to item.tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(10),
                        "useInDrafting" to item.useInDrafting
                    )
                )
            }
            if (res.isSuccess) {
                _statusBanner.value = if (isNew) "Added note to Research DB." else "Updated research reference."
            } else {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save research note."
            }
        }
    }

    fun toggleResearchInDrafting(item: ResearchItem) {
        viewModelScope.launch {
            val next = !item.useInDrafting
            val res = repository.updateResearchItem(
                currentUserId,
                novelId,
                item.id,
                mapOf("useInDrafting" to next)
            )
            if (res.isFailure) {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update toggle."
            }
        }
    }

    fun deleteResearch(itemId: String) {
        viewModelScope.launch {
            val res = repository.deleteResearchItem(currentUserId, novelId, itemId)
            if (res.isFailure) {
                _errorBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete reference."
            }
        }
    }

    fun synthesizeBriefAndSave() {
        val novel = currentNovel ?: return
        val results = _searchResults.value
        val query = _searchQuery.value.trim()
        if (results.isEmpty() || _isSynthesizingBrief.value) return
        viewModelScope.launch {
            _isSynthesizingBrief.value = true
            try {
                val briefText = aiEngine.synthesizeResearchBrief(novel, query, results)
                if (briefText.isBlank()) {
                    _errorBanner.value = "Could not synthesize brief from current results."
                    return@launch
                }
                val item = ResearchItem(
                    userId = currentUserId,
                    novelId = novelId,
                    title = "Research Brief: $query".take(190),
                    source = ResearchSource.AI_BRIEF.name,
                    category = "Worldbuilding",
                    summary = briefText.lineSequence().firstOrNull { it.isNotBlank() }?.take(260)
                        ?: "AI-synthesized writer's brief from ${results.size} online sources.",
                    excerpt = briefText.take(11_500),
                    sourceUrl = results.firstOrNull { it.sourceUrl.isNotBlank() }?.sourceUrl.orEmpty(),
                    authorOrMeta = "Synthesized from ${results.size} sources (${results.map { it.source.badge }.distinct().joinToString(", ")})",
                    tags = query.split(Regex("\\s+")).filter { it.length >= 3 }.take(6),
                    useInDrafting = true
                )
                val saved = repository.addResearchItem(currentUserId, novelId, item)
                if (saved.isSuccess) {
                    _statusBanner.value = "Writer's brief saved & enabled for AI drafting."
                } else {
                    _errorBanner.value = saved.exceptionOrNull()?.localizedMessage ?: "Brief generated but could not save."
                }
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Brief synthesis timed out. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Synthesize brief failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to synthesize research brief."
            } finally {
                _isSynthesizingBrief.value = false
            }
        }
    }

    // --- Artwork Generation (Cover, Chapter Art, Character Portraits) ---

    fun generateCoverArtwork(customPrompt: String? = null) {
        val novel = currentNovel ?: return
        if (_isGeneratingCover.value) return
        viewModelScope.launch {
            _isGeneratingCover.value = true
            try {
                if (!customPrompt.isNullOrBlank()) {
                    repository.updateNovel(currentUserId, novelId, mapOf("coverPrompt" to customPrompt.trim().take(1200)))
                }
                val bitmap = aiEngine.generateCoverArt(novel, customPrompt)
                val fileName = artworkStorage.saveBitmap(novelId, "cover_${System.currentTimeMillis()}.jpg", bitmap)
                bitmap.recycle()
                repository.updateNovel(currentUserId, novelId, mapOf("coverFileName" to fileName))
                _statusBanner.value = "Book cover artwork updated."
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Cover image generation timed out after 60s."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Cover art generation failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to generate cover art."
            } finally {
                _isGeneratingCover.value = false
            }
        }
    }

    fun generateChapterArtwork(chapter: Chapter, customPrompt: String? = null) {
        val novel = currentNovel ?: return
        if (chapter.id in _generatingChapterArtIds.value) return
        viewModelScope.launch {
            _generatingChapterArtIds.update { it + chapter.id }
            try {
                val effectivePrompt = when {
                    !customPrompt.isNullOrBlank() -> customPrompt.trim()
                    chapter.imagePrompt.isNotBlank() -> chapter.imagePrompt
                    else -> runCatching { aiEngine.craftChapterImagePrompt(novel, chapter) }.getOrDefault("")
                }
                if (effectivePrompt.isNotBlank()) {
                    repository.updateChapter(
                        currentUserId,
                        novelId,
                        chapter.id,
                        mapOf("imagePrompt" to effectivePrompt.take(1200))
                    )
                }
                val bmp = aiEngine.generateChapterArt(novel, chapter, effectivePrompt)
                val fileName = artworkStorage.saveBitmap(
                    novelId,
                    "ch_${chapter.chapterNumber}_${System.currentTimeMillis()}.jpg",
                    bmp
                )
                bmp.recycle()
                repository.updateChapter(
                    currentUserId,
                    novelId,
                    chapter.id,
                    mapOf("imageFileName" to fileName)
                )
                _statusBanner.value = "Artwork ready for Chapter ${chapter.chapterNumber}."
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Chapter ${chapter.chapterNumber} artwork timed out after 60s."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chapter artwork failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to generate chapter artwork."
            } finally {
                _generatingChapterArtIds.update { it - chapter.id }
            }
        }
    }

    fun generatePortrait(character: NovelCharacter) {
        val novel = currentNovel ?: return
        if (character.id in _generatingPortraitIds.value) return
        viewModelScope.launch {
            _generatingPortraitIds.update { it + character.id }
            try {
                val bmp = aiEngine.generateCharacterPortrait(novel, character)
                val fileName = artworkStorage.saveBitmap(
                    novelId,
                    "char_${character.id.take(10)}_${System.currentTimeMillis()}.jpg",
                    bmp
                )
                bmp.recycle()
                repository.updateCharacter(
                    currentUserId,
                    novelId,
                    character.id,
                    mapOf("portraitFileName" to fileName)
                )
                _statusBanner.value = "Portrait generated for ${character.name}."
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Portrait generation timed out after 60s."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Portrait generation failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to generate portrait."
            } finally {
                _generatingPortraitIds.update { it - character.id }
            }
        }
    }

    // --- Multi-Agent Simultaneous Chapter Drafting Engine ---

    fun launchMultiAgentDraft(
        onlyIncomplete: Boolean = true,
        autoPolish: Boolean = false,
        autoIllustrate: Boolean = false
    ) {
        val novel = currentNovel ?: return
        val chaptersSnapshot = currentChapters.sortedBy { it.chapterNumber }
        if (chaptersSnapshot.isEmpty()) {
            _errorBanner.value = "Generate or add a plot outline before launching agents."
            return
        }
        val targets = if (onlyIncomplete) {
            chaptersSnapshot.filter { it.parsedStatus != ChapterStatus.COMPLETE || it.content.isBlank() }
        } else chaptersSnapshot

        if (targets.isEmpty()) {
            _statusBanner.value = "All chapters are already complete!"
            return
        }

        swarmJob?.cancel()
        val concurrency = novel.agentConcurrency.toInt().coerceIn(1, 5)
        val semaphore = Semaphore(permits = concurrency)
        val agentPoolMutex = Mutex()
        val availableAgents = ArrayDeque(StudioConstants.AGENT_NAMES.take(concurrency))

        swarmJob = viewModelScope.launch {
            _isSwarmRunning.value = true
            _statusBanner.value = "Running $concurrency parallel agents across ${targets.size} chapters..."
            repository.updateNovel(currentUserId, novelId, mapOf("status" to NovelStatus.DRAFTING.name))

            // Mark all targets as queued up front
            targets.forEach { ch ->
                _agentTasks.update {
                    it + (ch.id to AgentTaskState(
                        chapterId = ch.id,
                        chapterNumber = ch.chapterNumber,
                        chapterTitle = ch.title,
                        agentName = "Waiting slot",
                        phase = "Queued",
                        targetWords = novel.targetWordsPerChapter.toInt()
                    ))
                }
                repository.updateChapter(
                    currentUserId,
                    novelId,
                    ch.id,
                    mapOf("status" to ChapterStatus.QUEUED.name, "errorMessage" to "")
                )
            }

            try {
                coroutineScope {
                    targets.map { ch ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                val agentName = agentPoolMutex.withLock {
                                    availableAgents.removeFirstOrNull() ?: "Agent Worker"
                                }
                                try {
                                    runChapterAgentPipeline(
                                        novel = novel,
                                        chapter = ch,
                                        characters = currentCharacters,
                                        allChapters = currentChapters,
                                        agentName = agentName,
                                        autoPolish = autoPolish,
                                        autoIllustrate = autoIllustrate,
                                        directionOverride = ""
                                    )
                                } finally {
                                    agentPoolMutex.withLock {
                                        availableAgents.addLast(agentName)
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
                repository.recomputeNovelStats(currentUserId, novelId)
                _statusBanner.value = "Multi-agent run finished for ${targets.size} chapters."
            } catch (e: CancellationException) {
                _statusBanner.value = "Multi-agent drafting paused."
                throw e
            } finally {
                _isSwarmRunning.value = false
            }
        }
    }

    fun stopAllAgents() {
        swarmJob?.cancel()
        swarmJob = null
        activeSingleJobs.values.forEach { it.cancel() }
        activeSingleJobs.clear()
        _isSwarmRunning.value = false
        viewModelScope.launch {
            repository.recomputeNovelStats(currentUserId, novelId)
        }
    }

    fun draftSingleChapter(
        chapter: Chapter,
        autoPolish: Boolean = false,
        directionOverride: String = ""
    ) {
        val novel = currentNovel ?: return
        activeSingleJobs[chapter.id]?.cancel()
        activeSingleJobs[chapter.id] = viewModelScope.launch {
            try {
                runChapterAgentPipeline(
                    novel = novel,
                    chapter = chapter,
                    characters = currentCharacters,
                    allChapters = currentChapters,
                    agentName = "Agent Alpha",
                    autoPolish = autoPolish,
                    autoIllustrate = false,
                    directionOverride = directionOverride
                )
                repository.recomputeNovelStats(currentUserId, novelId)
            } finally {
                activeSingleJobs.remove(chapter.id)
            }
        }
    }

    fun polishSingleChapter(chapter: Chapter) {
        val novel = currentNovel ?: return
        if (chapter.content.isBlank()) {
            _errorBanner.value = "Draft this chapter first before running the editor polish."
            return
        }
        activeSingleJobs[chapter.id]?.cancel()
        activeSingleJobs[chapter.id] = viewModelScope.launch {
            try {
                updateAgentState(
                    chapter,
                    "Line Editor",
                    "Polishing",
                    StudioConstants.countWords(chapter.content).toInt(),
                    novel.targetWordsPerChapter.toInt(),
                    "Refining rhythm, imagery & voice..."
                )
                repository.updateChapter(
                    currentUserId,
                    novelId,
                    chapter.id,
                    mapOf("status" to ChapterStatus.POLISHING.name, "agentName" to "Line Editor", "errorMessage" to "")
                )
                val polished = aiEngine.polishChapterStream(novel, chapter, currentCharacters) { acc ->
                    _streamingProse.update { it + (chapter.id to acc) }
                    updateAgentState(
                        chapter,
                        "Line Editor",
                        "Polishing",
                        StudioConstants.countWords(acc).toInt(),
                        novel.targetWordsPerChapter.toInt(),
                        acc.takeLast(140)
                    )
                }
                val wc = StudioConstants.countWords(polished)
                repository.updateChapter(
                    currentUserId,
                    novelId,
                    chapter.id,
                    mapOf(
                        "content" to polished.take(150_000),
                        "wordCount" to wc.coerceIn(0L, 100_000L),
                        "status" to ChapterStatus.COMPLETE.name,
                        "draftRevision" to (chapter.draftRevision + 1L).coerceAtMost(1000L),
                        "agentName" to "Line Editor",
                        "errorMessage" to ""
                    )
                )
                _streamingProse.update { it - chapter.id }
                updateAgentState(chapter, "Line Editor", "Done", wc.toInt(), novel.targetWordsPerChapter.toInt(), "Polish complete")
                repository.recomputeNovelStats(currentUserId, novelId)
                _statusBanner.value = "Chapter ${chapter.chapterNumber} polished ($wc words)."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Polish failed for ch ${chapter.chapterNumber}", e)
                val msg = e.localizedMessage ?: "Editor polish failed."
                repository.updateChapter(
                    currentUserId,
                    novelId,
                    chapter.id,
                    mapOf("status" to ChapterStatus.ERROR.name, "errorMessage" to msg.take(1000))
                )
                updateAgentState(chapter, "Line Editor", "Error", 0, novel.targetWordsPerChapter.toInt(), "", msg)
                _errorBanner.value = msg
            } finally {
                activeSingleJobs.remove(chapter.id)
            }
        }
    }

    private suspend fun runChapterAgentPipeline(
        novel: Novel,
        chapter: Chapter,
        characters: List<NovelCharacter>,
        allChapters: List<Chapter>,
        agentName: String,
        autoPolish: Boolean,
        autoIllustrate: Boolean,
        directionOverride: String
    ) {
        val targetWords = novel.targetWordsPerChapter.toInt()
        try {
            updateAgentState(chapter, agentName, "Drafting", 0, targetWords, "Opening scene...")
            repository.updateChapter(
                currentUserId,
                novelId,
                chapter.id,
                mapOf(
                    "status" to ChapterStatus.DRAFTING.name,
                    "agentName" to agentName,
                    "errorMessage" to ""
                )
            )

            var draftedText = aiEngine.draftChapterStream(
                novel = novel,
                chapter = chapter,
                characters = characters,
                allChapters = allChapters,
                agentName = agentName,
                directionOverride = directionOverride,
                research = currentActiveResearch
            ) { acc ->
                _streamingProse.update { it + (chapter.id to acc) }
                val words = StudioConstants.countWords(acc).toInt()
                updateAgentState(chapter, agentName, "Drafting", words, targetWords, acc.takeLast(140))
            }

            if (draftedText.isBlank()) {
                throw IllegalStateException("AI returned empty prose for Chapter ${chapter.chapterNumber}.")
            }

            if (autoPolish) {
                updateAgentState(
                    chapter,
                    "Editor Pass",
                    "Polishing",
                    StudioConstants.countWords(draftedText).toInt(),
                    targetWords,
                    "Polishing manuscript draft..."
                )
                repository.updateChapter(
                    currentUserId,
                    novelId,
                    chapter.id,
                    mapOf("status" to ChapterStatus.POLISHING.name, "agentName" to "Editor Pass")
                )
                val tempChapter = chapter.copy(content = draftedText)
                val polished = aiEngine.polishChapterStream(novel, tempChapter, characters) { acc ->
                    _streamingProse.update { it + (chapter.id to acc) }
                    val words = StudioConstants.countWords(acc).toInt()
                    updateAgentState(chapter, "Editor Pass", "Polishing", words, targetWords, acc.takeLast(140))
                }
                if (polished.isNotBlank()) draftedText = polished
            }

            val wordCount = StudioConstants.countWords(draftedText)

            updateAgentState(chapter, agentName, "Summarizing", wordCount.toInt(), targetWords, "Updating continuity memory...")
            val summary = runCatching {
                aiEngine.summarizeChapter(chapter.copy(content = draftedText))
            }.getOrDefault(chapter.outlineBeat)

            var savedImageFile = chapter.imageFileName
            var imagePrompt = chapter.imagePrompt
            if (autoIllustrate) {
                updateAgentState(chapter, "Art Agent", "Illustrating", wordCount.toInt(), targetWords, "Painting chapter illustration...")
                _generatingChapterArtIds.update { it + chapter.id }
                try {
                    if (imagePrompt.isBlank()) {
                        imagePrompt = runCatching {
                            aiEngine.craftChapterImagePrompt(novel, chapter.copy(content = draftedText))
                        }.getOrDefault("")
                    }
                    val bmp = aiEngine.generateChapterArt(novel, chapter.copy(imagePrompt = imagePrompt), imagePrompt)
                    savedImageFile = artworkStorage.saveBitmap(
                        novelId,
                        "ch_${chapter.chapterNumber}_${System.currentTimeMillis()}.jpg",
                        bmp
                    )
                    bmp.recycle()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Auto-illustration failed for ch ${chapter.chapterNumber}", e)
                } finally {
                    _generatingChapterArtIds.update { it - chapter.id }
                }
            }

            repository.updateChapter(
                currentUserId,
                novelId,
                chapter.id,
                mapOf(
                    "content" to draftedText.take(150_000),
                    "summary" to summary.take(2500),
                    "wordCount" to wordCount.coerceIn(0L, 100_000L),
                    "imagePrompt" to imagePrompt.take(1200),
                    "imageFileName" to savedImageFile.take(200),
                    "status" to ChapterStatus.COMPLETE.name,
                    "agentName" to agentName,
                    "errorMessage" to "",
                    "draftRevision" to (chapter.draftRevision + 1L).coerceAtMost(1000L)
                )
            )
            _streamingProse.update { it - chapter.id }
            updateAgentState(chapter, agentName, "Done", wordCount.toInt(), targetWords, "Completed ($wordCount words)")
        } catch (e: TimeoutCancellationException) {
            val msg = "Timed out drafting Chapter ${chapter.chapterNumber}."
            Log.e(TAG, msg, e)
            _streamingProse.update { it - chapter.id }
            repository.updateChapter(
                currentUserId,
                novelId,
                chapter.id,
                mapOf("status" to ChapterStatus.ERROR.name, "errorMessage" to msg)
            )
            updateAgentState(chapter, agentName, "Error", 0, targetWords, "", msg)
        } catch (e: CancellationException) {
            _streamingProse.update { it - chapter.id }
            throw e
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Agent error drafting Chapter ${chapter.chapterNumber}."
            Log.e(TAG, msg, e)
            _streamingProse.update { it - chapter.id }
            repository.updateChapter(
                currentUserId,
                novelId,
                chapter.id,
                mapOf("status" to ChapterStatus.ERROR.name, "errorMessage" to msg.take(1000))
            )
            updateAgentState(chapter, agentName, "Error", 0, targetWords, "", msg)
        }
    }

    private fun updateAgentState(
        chapter: Chapter,
        agentName: String,
        phase: String,
        words: Int,
        targetWords: Int,
        preview: String,
        error: String = ""
    ) {
        _agentTasks.update {
            it + (chapter.id to AgentTaskState(
                chapterId = chapter.id,
                chapterNumber = chapter.chapterNumber,
                chapterTitle = chapter.title,
                agentName = agentName,
                phase = phase,
                streamedWords = words,
                targetWords = targetWords,
                previewSnippet = preview.replace("\n", " ").trim(),
                errorMessage = error
            ))
        }
    }

    // --- Export Actions ---

    fun exportForShare(
        format: ExportFormat,
        options: ExportOptions,
        onReady: (File) -> Unit
    ) {
        val novel = currentNovel ?: return
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val file = exporter.exportToCacheFile(
                    novel = novel,
                    characters = currentCharacters,
                    chapters = currentChapters,
                    format = format,
                    options = options,
                    research = currentResearch
                )
                onReady(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Export failed", e)
                _errorBanner.value = "Export failed: ${e.localizedMessage}"
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun exportToOutputStream(
        format: ExportFormat,
        options: ExportOptions,
        outputStream: OutputStream
    ) {
        val novel = currentNovel ?: return
        viewModelScope.launch {
            _isExporting.value = true
            try {
                outputStream.use { out ->
                    exporter.exportToStream(novel, currentCharacters, currentChapters, format, options, out, currentResearch)
                }
                _statusBanner.value = "Saved ${format.title} manuscript to your device."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Save export failed", e)
                _errorBanner.value = "Save failed: ${e.localizedMessage}"
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun suggestedFileName(format: ExportFormat): String =
        exporter.sanitizeFileName(currentNovel?.title ?: "manuscript", format.extension)

    fun shareIntent(file: File, format: ExportFormat) =
        exporter.buildShareIntent(file, format, currentNovel?.title ?: "Manuscript")

    override fun onCleared() {
        super.onCleared()
        searchJob?.cancel()
        swarmJob?.cancel()
        activeSingleJobs.values.forEach { it.cancel() }
    }
}
