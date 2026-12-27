package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeneratedConcept
import com.example.ai.NovelAiEngine
import com.example.core.ArtworkStorage
import com.example.data.Chapter
import com.example.data.ChapterStatus
import com.example.data.Novel
import com.example.data.NovelCharacter
import com.example.data.NovelRepository
import com.example.data.NovelStatus
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "NovelLibraryVM"

sealed interface ConceptSparkState {
    data object Idle : ConceptSparkState
    data object Loading : ConceptSparkState
    data class Ready(val concept: GeneratedConcept) : ConceptSparkState
    data class Error(val message: String) : ConceptSparkState
}

class NovelLibraryViewModel(
    private val repository: NovelRepository,
    private val aiEngine: NovelAiEngine,
    private val artworkStorage: ArtworkStorage,
    private val currentUserId: String
) : ViewModel() {

    val novelsState: StateFlow<UiState<List<Novel>>> = repository.observeNovels(currentUserId)
        .map<List<Novel>, UiState<List<Novel>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing novels", root)
            emit(UiState.Error(root.message ?: "Failed to load your novel library."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _conceptState = MutableStateFlow<ConceptSparkState>(ConceptSparkState.Idle)
    val conceptState: StateFlow<ConceptSparkState> = _conceptState.asStateFlow()

    private val _isCreating = MutableStateFlow(false)
    val isCreating: StateFlow<Boolean> = _isCreating.asStateFlow()

    private val _creationStatus = MutableStateFlow("")
    val creationStatus: StateFlow<String> = _creationStatus.asStateFlow()

    private val _transientError = MutableStateFlow<String?>(null)
    val transientError: StateFlow<String?> = _transientError.asStateFlow()

    fun clearError() {
        _transientError.value = null
    }

    fun resetConceptState() {
        _conceptState.value = ConceptSparkState.Idle
    }

    fun sparkConcept(
        ideaSeed: String,
        genre: String,
        tone: String,
        structure: String,
        artStyle: String
    ) {
        viewModelScope.launch {
            _conceptState.value = ConceptSparkState.Loading
            try {
                val concept = aiEngine.generateNovelConcept(
                    ideaSeed = ideaSeed,
                    preferredGenre = genre,
                    preferredTone = tone,
                    preferredStructure = structure,
                    artStyle = artStyle
                )
                _conceptState.value = ConceptSparkState.Ready(concept)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Concept generation timed out", e)
                _conceptState.value = ConceptSparkState.Error("AI concept generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Concept generation failed", e)
                _conceptState.value = ConceptSparkState.Error(e.localizedMessage ?: "Failed to generate concept.")
            }
        }
    }

    fun createNovelProject(
        novel: Novel,
        autoGenerateCast: Boolean,
        autoGenerateOutline: Boolean,
        autoGenerateCover: Boolean,
        onCreated: (String) -> Unit
    ) {
        if (_isCreating.value) return
        viewModelScope.launch {
            _isCreating.value = true
            _creationStatus.value = "Creating manuscript workspace..."
            try {
                val createResult = repository.createNovel(currentUserId, novel.copy(status = NovelStatus.PLANNING.name))
                val novelId = createResult.getOrElse { err ->
                    _transientError.value = err.localizedMessage ?: "Failed to create novel."
                    return@launch
                }
                val savedNovel = novel.copy(id = novelId, userId = currentUserId)
                var generatedCast: List<NovelCharacter> = emptyList()

                if (autoGenerateCast) {
                    _creationStatus.value = "Casting characters with AI..."
                    try {
                        val drafts = aiEngine.generateCharacters(savedNovel, count = 5)
                        generatedCast = drafts.map { d ->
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
                        if (generatedCast.isNotEmpty()) {
                            repository.replaceAllCharacters(currentUserId, novelId, generatedCast)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Initial cast generation failed", e)
                        _transientError.value = "Novel created, but cast generation failed: ${e.localizedMessage}"
                    }
                }

                if (autoGenerateOutline) {
                    _creationStatus.value = "Architecting ${novel.targetChapterCount}-chapter outline..."
                    try {
                        val (synopsis, beats) = aiEngine.generatePlotOutline(
                            novel = savedNovel,
                            characters = generatedCast,
                            chapterCount = novel.targetChapterCount.toInt().coerceIn(3, 25)
                        )
                        if (synopsis.isNotBlank()) {
                            repository.updateNovel(currentUserId, novelId, mapOf("synopsis" to synopsis))
                        }
                        if (beats.isNotEmpty()) {
                            val chapters = beats.map { b ->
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
                            repository.replaceAllChapters(currentUserId, novelId, chapters)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Initial outline generation failed", e)
                        _transientError.value = "Novel created, but outline generation failed: ${e.localizedMessage}"
                    }
                }

                if (autoGenerateCover) {
                    _creationStatus.value = "Painting book cover art..."
                    try {
                        val bmp = aiEngine.generateCoverArt(savedNovel)
                        val fileName = artworkStorage.saveBitmap(novelId, "cover_${System.currentTimeMillis()}.jpg", bmp)
                        bmp.recycle()
                        repository.updateNovel(currentUserId, novelId, mapOf("coverFileName" to fileName))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Initial cover generation failed", e)
                        _transientError.value = "Novel created, but cover art failed: ${e.localizedMessage}"
                    }
                }

                onCreated(novelId)
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isCreating.value = false
                _creationStatus.value = ""
            }
        }
    }

    fun deleteNovel(novelId: String) {
        viewModelScope.launch {
            val result = repository.deleteNovel(currentUserId, novelId)
            if (result.isSuccess) {
                artworkStorage.deleteNovelArtwork(novelId)
            } else {
                _transientError.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to delete novel."
            }
        }
    }
}
