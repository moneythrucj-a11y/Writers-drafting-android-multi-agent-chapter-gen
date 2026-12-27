package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.NovelAiEngine
import com.example.core.ArtworkStorage
import com.example.core.configureAppCheck
import com.example.data.NovelRepository
import com.example.export.ManuscriptExporter
import com.example.research.OnlineResearchService
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.ChapterEditorScreen
import com.example.ui.screens.CreateNovelSheet
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.QuillForgeTheme
import com.example.ui.viewmodel.NovelLibraryViewModel
import com.example.ui.viewmodel.NovelStudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_STUDIO = "studio/{novelId}"
private const val ROUTE_CHAPTER = "chapter/{novelId}/{chapterId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent BEFORE Compose UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            QuillForgeTheme {
                QuillForgeRoot()
            }
        }
    }
}

@Composable
private fun QuillForgeRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedQuillForgeApp(
                currentUserId = user.uid,
                displayName = user.displayName ?: user.email?.substringBefore("@").orEmpty()
            )
        }
    }
}

@Composable
private fun AuthenticatedQuillForgeApp(
    currentUserId: String,
    displayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val libraryViewModel: NovelLibraryViewModel = viewModel(
        key = "library_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val repo = NovelRepository(db)
                val artwork = ArtworkStorage(app)
                NovelLibraryViewModel(repo, NovelAiEngine(), artwork, currentUserId)
            }
        }
    )

    val artworkStorage = remember(context) { ArtworkStorage(context.applicationContext) }
    var showCreateSheet by remember { mutableStateOf(false) }

    NavHost(navController = navController, startDestination = ROUTE_LIBRARY) {
        composable(ROUTE_LIBRARY) {
            val novelsState by libraryViewModel.novelsState.collectAsStateWithLifecycle()
            val error by libraryViewModel.transientError.collectAsStateWithLifecycle()

            LibraryScreen(
                userDisplayName = displayName,
                novelsState = novelsState,
                artworkStorage = artworkStorage,
                transientError = error,
                onDismissError = libraryViewModel::clearError,
                onCreateClicked = { showCreateSheet = true },
                onOpenNovel = { novelId -> navController.navigate("studio/$novelId") },
                onDeleteNovel = libraryViewModel::deleteNovel,
                onSignOut = {
                    signOutUser(credentialManager = credentialManager, scope = scope)
                }
            )
        }

        composable(
            route = ROUTE_STUDIO,
            arguments = listOf(navArgument("novelId") { type = NavType.StringType })
        ) { entry ->
            val novelId = entry.arguments?.getString("novelId") ?: return@composable
            val studioViewModel: NovelStudioViewModel = viewModel(
                key = "studio_${currentUserId}_$novelId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        val repo = NovelRepository(db)
                        val artwork = ArtworkStorage(app)
                        val exporter = ManuscriptExporter(app, artwork)
                        NovelStudioViewModel(
                            repository = repo,
                            aiEngine = NovelAiEngine(),
                            artworkStorage = artwork,
                            exporter = exporter,
                            researchService = OnlineResearchService(),
                            currentUserId = currentUserId,
                            novelId = novelId
                        )
                    }
                }
            )

            StudioScreen(
                viewModel = studioViewModel,
                onBack = { navController.popBackStack() },
                onOpenChapter = { chapterId -> navController.navigate("chapter/$novelId/$chapterId") }
            )
        }

        composable(
            route = ROUTE_CHAPTER,
            arguments = listOf(
                navArgument("novelId") { type = NavType.StringType },
                navArgument("chapterId") { type = NavType.StringType }
            )
        ) { entry ->
            val novelId = entry.arguments?.getString("novelId") ?: return@composable
            val chapterId = entry.arguments?.getString("chapterId") ?: return@composable
            val parentEntry = remember(entry) {
                runCatching { navController.getBackStackEntry(ROUTE_STUDIO) }.getOrDefault(entry)
            }
            val studioViewModel: NovelStudioViewModel = viewModel(
                viewModelStoreOwner = parentEntry,
                key = "studio_${currentUserId}_$novelId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        val repo = NovelRepository(db)
                        val artwork = ArtworkStorage(app)
                        val exporter = ManuscriptExporter(app, artwork)
                        NovelStudioViewModel(
                            repository = repo,
                            aiEngine = NovelAiEngine(),
                            artworkStorage = artwork,
                            exporter = exporter,
                            researchService = OnlineResearchService(),
                            currentUserId = currentUserId,
                            novelId = novelId
                        )
                    }
                }
            )

            ChapterEditorScreen(
                viewModel = studioViewModel,
                chapterId = chapterId,
                onBack = { navController.popBackStack() }
            )
        }
    }

    if (showCreateSheet) {
        val conceptState by libraryViewModel.conceptState.collectAsStateWithLifecycle()
        val isCreating by libraryViewModel.isCreating.collectAsStateWithLifecycle()
        val creationStatus by libraryViewModel.creationStatus.collectAsStateWithLifecycle()

        CreateNovelSheet(
            defaultAuthorName = displayName,
            conceptState = conceptState,
            isCreating = isCreating,
            creationStatus = creationStatus,
            onSparkConcept = libraryViewModel::sparkConcept,
            onResetConcept = libraryViewModel::resetConceptState,
            onCreateNovel = { novel, autoCast, autoOutline, autoCover ->
                libraryViewModel.createNovelProject(
                    novel = novel,
                    autoGenerateCast = autoCast,
                    autoGenerateOutline = autoOutline,
                    autoGenerateCover = autoCover,
                    onCreated = { newId ->
                        showCreateSheet = false
                        navController.navigate("studio/$newId")
                    }
                )
            },
            onDismiss = { showCreateSheet = false }
        )
    }
}
