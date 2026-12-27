package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class NovelRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before saving to the cloud.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Signed-in user changed; aborting cross-user operation.")
        }
        return uid
    }

    private fun novelsCol(userId: String) =
        db.collection("users").document(userId).collection("novels")

    private fun charactersCol(userId: String, novelId: String) =
        novelsCol(userId).document(novelId).collection("characters")

    private fun chaptersCol(userId: String, novelId: String) =
        novelsCol(userId).document(novelId).collection("chapters")

    private fun researchCol(userId: String, novelId: String) =
        novelsCol(userId).document(novelId).collection("research")

    // --- Real-Time Streams ---

    fun observeNovels(userId: String): Flow<List<Novel>> = flow {
        val path = "users/$userId/novels"
        emitAll(
            novelsCol(userId)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Novel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(userId, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeNovel(userId: String, novelId: String): Flow<Novel?> = flow {
        val path = "users/$userId/novels/$novelId"
        emitAll(
            novelsCol(userId).document(novelId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(Novel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(userId, error, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeCharacters(userId: String, novelId: String): Flow<List<NovelCharacter>> = flow {
        val path = "users/$userId/novels/$novelId/characters"
        emitAll(
            charactersCol(userId, novelId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        NovelCharacter::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.name.lowercase() }
                }
                .catch { error ->
                    logStreamErrorIfActive(userId, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeChapters(userId: String, novelId: String): Flow<List<Chapter>> = flow {
        val path = "users/$userId/novels/$novelId/chapters"
        emitAll(
            chaptersCol(userId, novelId)
                .orderBy("chapterNumber", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Chapter::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(userId, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeResearch(userId: String, novelId: String): Flow<List<ResearchItem>> = flow {
        val path = "users/$userId/novels/$novelId/research"
        emitAll(
            researchCol(userId, novelId)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ResearchItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(userId, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    private fun logStreamErrorIfActive(
        userId: String,
        error: Throwable,
        op: OperationType,
        path: String
    ) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val logged = fsError ?: (error as? Exception)
        if (logged != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(logged, op, path)
        }
    }

    // --- Novel CRUD ---

    suspend fun createNovel(userId: String, novel: Novel): Result<String> {
        var docPath = "users/$userId/novels"
        return try {
            val uid = requireUserId(userId)
            val docRef = novelsCol(uid).document()
            docPath = docRef.path
            val safeTitle = novel.title.trim().take(160).ifEmpty { "Untitled Novel" }
            val safeGenre = novel.genre.trim().take(60).ifEmpty { "Fiction" }
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "subtitle" to novel.subtitle.trim().take(200),
                "authorName" to novel.authorName.trim().take(100),
                "genre" to safeGenre,
                "tone" to novel.tone.trim().take(100),
                "premise" to novel.premise.trim().take(2500),
                "plotStructure" to novel.plotStructure.trim().take(80),
                "setting" to novel.setting.trim().take(1500),
                "themes" to novel.themes.trim().take(600),
                "targetChapterCount" to novel.targetChapterCount.coerceIn(1L, 40L),
                "targetWordsPerChapter" to novel.targetWordsPerChapter.coerceIn(300L, 5000L),
                "agentConcurrency" to novel.agentConcurrency.coerceIn(1L, 5L),
                "artStyle" to novel.artStyle.trim().take(120),
                "coverPrompt" to novel.coverPrompt.trim().take(1200),
                "coverFileName" to novel.coverFileName.trim().take(200),
                "status" to NovelStatus.fromRaw(novel.status).name,
                "totalWords" to novel.totalWords.coerceIn(0L, 2_000_000L),
                "completedChapters" to novel.completedChapters.coerceIn(0L, 100L),
                "synopsis" to novel.synopsis.trim().take(4000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateNovel(
        userId: String,
        novelId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId"
        return try {
            val uid = requireUserId(userId)
            require(novelId.isNotBlank()) { "Novel ID must not be blank" }
            val allowed = updates.filterKeys {
                it !in setOf("id", "userId", "createdAt")
            }.toMutableMap()
            allowed["updatedAt"] = FieldValue.serverTimestamp()
            novelsCol(uid).document(novelId).update(allowed).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteNovel(userId: String, novelId: String): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId"
        return try {
            val uid = requireUserId(userId)
            require(novelId.isNotBlank()) { "Novel ID must not be blank" }
            // Delete subcollections cleanly before parent doc
            val chars = charactersCol(uid, novelId).get().await()
            for (doc in chars.documents) {
                doc.reference.delete().await()
            }
            val chaps = chaptersCol(uid, novelId).get().await()
            for (doc in chaps.documents) {
                doc.reference.delete().await()
            }
            val researchDocs = researchCol(uid, novelId).get().await()
            for (doc in researchDocs.documents) {
                doc.reference.delete().await()
            }
            novelsCol(uid).document(novelId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recomputeNovelStats(userId: String, novelId: String): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId"
        return try {
            val uid = requireUserId(userId)
            val snap = chaptersCol(uid, novelId).get().await()
            val chapters = snap.toObjects(Chapter::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val totalWords = chapters.sumOf { it.wordCount }.coerceIn(0L, 2_000_000L)
            val completed = chapters.count { it.parsedStatus == ChapterStatus.COMPLETE }.toLong()
            val anyActive = chapters.any {
                it.parsedStatus == ChapterStatus.DRAFTING ||
                    it.parsedStatus == ChapterStatus.POLISHING ||
                    it.parsedStatus == ChapterStatus.QUEUED
            }
            val newStatus = when {
                anyActive -> NovelStatus.DRAFTING.name
                chapters.isNotEmpty() && completed == chapters.size.toLong() -> NovelStatus.COMPLETE.name
                completed > 0L -> NovelStatus.REVISING.name
                else -> NovelStatus.PLANNING.name
            }
            novelsCol(uid).document(novelId).update(
                mapOf(
                    "totalWords" to totalWords,
                    "completedChapters" to completed,
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Character CRUD ---

    suspend fun addCharacter(userId: String, novelId: String, character: NovelCharacter): Result<String> {
        var docPath = "users/$userId/novels/$novelId/characters"
        return try {
            val uid = requireUserId(userId)
            require(novelId.isNotBlank()) { "Novel ID must not be blank" }
            val docRef = charactersCol(uid, novelId).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "novelId" to novelId,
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
                "relationships" to character.relationships.trim().take(1200),
                "portraitFileName" to character.portraitFileName.trim().take(200),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateCharacter(
        userId: String,
        novelId: String,
        characterId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId/characters/$characterId"
        return try {
            val uid = requireUserId(userId)
            val allowed = updates.filterKeys {
                it !in setOf("id", "userId", "novelId", "createdAt")
            }.toMutableMap()
            allowed["updatedAt"] = FieldValue.serverTimestamp()
            charactersCol(uid, novelId).document(characterId).update(allowed).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCharacter(userId: String, novelId: String, characterId: String): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId/characters/$characterId"
        return try {
            val uid = requireUserId(userId)
            charactersCol(uid, novelId).document(characterId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun replaceAllCharacters(
        userId: String,
        novelId: String,
        characters: List<NovelCharacter>
    ): Result<Unit> {
        val path = "users/$userId/novels/$novelId/characters"
        return try {
            val uid = requireUserId(userId)
            val existing = charactersCol(uid, novelId).get().await()
            val batch = db.batch()
            existing.documents.forEach { batch.delete(it.reference) }
            characters.forEach { ch ->
                val ref = charactersCol(uid, novelId).document()
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "novelId" to novelId,
                        "name" to ch.name.trim().take(120).ifEmpty { "Unnamed" },
                        "role" to ch.role.trim().take(80).ifEmpty { "Supporting" },
                        "archetype" to ch.archetype.trim().take(100),
                        "age" to ch.age.trim().take(40),
                        "appearance" to ch.appearance.trim().take(1200),
                        "personality" to ch.personality.trim().take(1200),
                        "backstory" to ch.backstory.trim().take(2500),
                        "motivation" to ch.motivation.trim().take(1200),
                        "arc" to ch.arc.trim().take(1200),
                        "voiceNotes" to ch.voiceNotes.trim().take(800),
                        "relationships" to ch.relationships.trim().take(1200),
                        "portraitFileName" to ch.portraitFileName.trim().take(200),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Chapter CRUD ---

    suspend fun addChapter(userId: String, novelId: String, chapter: Chapter): Result<String> {
        var docPath = "users/$userId/novels/$novelId/chapters"
        return try {
            val uid = requireUserId(userId)
            val docRef = chaptersCol(uid, novelId).document()
            docPath = docRef.path
            val safeContent = chapter.content.take(150_000)
            val wordCount = StudioConstants.countWords(safeContent)
            val payload = mapOf(
                "userId" to uid,
                "novelId" to novelId,
                "chapterNumber" to chapter.chapterNumber.coerceIn(1L, 100L),
                "title" to chapter.title.trim().take(200).ifEmpty { "Chapter ${chapter.chapterNumber}" },
                "actLabel" to chapter.actLabel.trim().take(80),
                "outlineBeat" to chapter.outlineBeat.trim().take(2500),
                "keyCharacters" to chapter.keyCharacters.map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(15),
                "sceneGoals" to chapter.sceneGoals.trim().take(1500),
                "content" to safeContent,
                "summary" to chapter.summary.trim().take(2500),
                "wordCount" to wordCount.coerceIn(0L, 100_000L),
                "status" to ChapterStatus.fromRaw(chapter.status).name,
                "agentName" to chapter.agentName.trim().take(80),
                "errorMessage" to chapter.errorMessage.trim().take(1000),
                "imagePrompt" to chapter.imagePrompt.trim().take(1200),
                "imageFileName" to chapter.imageFileName.trim().take(200),
                "draftRevision" to chapter.draftRevision.coerceIn(0L, 1000L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChapter(
        userId: String,
        novelId: String,
        chapterId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId/chapters/$chapterId"
        return try {
            val uid = requireUserId(userId)
            val allowed = updates.filterKeys {
                it !in setOf("id", "userId", "novelId", "createdAt")
            }.toMutableMap()
            allowed["updatedAt"] = FieldValue.serverTimestamp()
            chaptersCol(uid, novelId).document(chapterId).update(allowed).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteChapter(userId: String, novelId: String, chapterId: String): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId/chapters/$chapterId"
        return try {
            val uid = requireUserId(userId)
            chaptersCol(uid, novelId).document(chapterId).delete().await()
            recomputeNovelStats(uid, novelId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun replaceAllChapters(
        userId: String,
        novelId: String,
        chapters: List<Chapter>
    ): Result<Unit> {
        val path = "users/$userId/novels/$novelId/chapters"
        return try {
            val uid = requireUserId(userId)
            val existing = chaptersCol(uid, novelId).get().await()
            val batch = db.batch()
            existing.documents.forEach { batch.delete(it.reference) }
            chapters.forEachIndexed { idx, ch ->
                val ref = chaptersCol(uid, novelId).document()
                val safeContent = ch.content.take(150_000)
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "novelId" to novelId,
                        "chapterNumber" to (idx + 1L).coerceIn(1L, 100L),
                        "title" to ch.title.trim().take(200).ifEmpty { "Chapter ${idx + 1}" },
                        "actLabel" to ch.actLabel.trim().take(80),
                        "outlineBeat" to ch.outlineBeat.trim().take(2500),
                        "keyCharacters" to ch.keyCharacters.map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(15),
                        "sceneGoals" to ch.sceneGoals.trim().take(1500),
                        "content" to safeContent,
                        "summary" to ch.summary.trim().take(2500),
                        "wordCount" to StudioConstants.countWords(safeContent).coerceIn(0L, 100_000L),
                        "status" to ChapterStatus.fromRaw(ch.status).name,
                        "agentName" to ch.agentName.trim().take(80),
                        "errorMessage" to ch.errorMessage.trim().take(1000),
                        "imagePrompt" to ch.imagePrompt.trim().take(1200),
                        "imageFileName" to ch.imageFileName.trim().take(200),
                        "draftRevision" to ch.draftRevision.coerceIn(0L, 1000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            recomputeNovelStats(uid, novelId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Research Database CRUD ---

    suspend fun addResearchItem(userId: String, novelId: String, item: ResearchItem): Result<String> {
        var docPath = "users/$userId/novels/$novelId/research"
        return try {
            val uid = requireUserId(userId)
            require(novelId.isNotBlank()) { "Novel ID must not be blank" }
            val docRef = researchCol(uid, novelId).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "novelId" to novelId,
                "title" to item.title.trim().take(200).ifEmpty { "Untitled Reference" },
                "source" to ResearchSource.fromRaw(item.source).name,
                "category" to item.category.trim().take(60).ifEmpty { "Worldbuilding" },
                "summary" to item.summary.trim().take(2000),
                "excerpt" to item.excerpt.trim().take(12_000),
                "sourceUrl" to item.sourceUrl.trim().take(1000),
                "authorOrMeta" to item.authorOrMeta.trim().take(300),
                "tags" to item.tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(10),
                "useInDrafting" to item.useInDrafting,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateResearchItem(
        userId: String,
        novelId: String,
        itemId: String,
        updates: Map<String, Any>
    ): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId/research/$itemId"
        return try {
            val uid = requireUserId(userId)
            val allowed = updates.filterKeys {
                it !in setOf("id", "userId", "novelId", "createdAt")
            }.toMutableMap()
            allowed["updatedAt"] = FieldValue.serverTimestamp()
            researchCol(uid, novelId).document(itemId).update(allowed).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteResearchItem(userId: String, novelId: String, itemId: String): Result<Unit> {
        val docPath = "users/$userId/novels/$novelId/research/$itemId"
        return try {
            val uid = requireUserId(userId)
            researchCol(uid, novelId).document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
