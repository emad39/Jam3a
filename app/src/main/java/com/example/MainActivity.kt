package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutFromMajlis
import com.example.data.CloudMajlisRepository
import com.example.data.QuizRepository
import com.example.data.WeeklyStorage
import com.example.ui.components.GeometricPatternBackground
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExplorerScreen
import com.example.ui.screens.GamePlayScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LobbyScreen
import com.example.ui.screens.WeeklyScreen
import com.example.ui.theme.MajlisTheme
import com.example.viewmodel.AppTab
import com.example.viewmodel.MajlisViewModel
import com.example.viewmodel.SessionPhase
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MajlisTheme {
                MajlisRoot()
            }
        }
    }
}

@Composable
fun MajlisRoot() {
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

    val signedInUser = currentUser
    if (signedInUser == null) {
        GeometricPatternBackground {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = Firebase.auth.currentUser
                }
            )
        }
    } else {
        key(signedInUser.uid) {
            AuthenticatedMajlisApp(user = signedInUser)
        }
    }
}

@Composable
private fun AuthenticatedMajlisApp(user: FirebaseUser) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val authScope = rememberCoroutineScope()

    val viewModel: MajlisViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val db = FirebaseFirestore.getInstance(
                    appContext.getString(R.string.firestore_database_id)
                )
                MajlisViewModel(
                    repository = QuizRepository(appContext),
                    cloudRepository = CloudMajlisRepository(db = db),
                    weeklyStorage = WeeklyStorage(appContext),
                    currentUserId = user.uid,
                    defaultDisplayName = user.displayName?.trim().orEmpty().ifBlank { "مشارك" }
                )
            }
        }
    )

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val inSession = state.phase != SessionPhase.IDLE

    BackHandler(enabled = inSession) {
        viewModel.exitToHome()
    }

    GeometricPatternBackground {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!inSession && !state.isLoadingDb && state.dbError == null) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.MAJLIS,
                            onClick = { viewModel.selectTab(AppTab.MAJLIS) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == AppTab.MAJLIS) {
                                        Icons.Filled.Groups
                                    } else {
                                        Icons.Outlined.Groups
                                    },
                                    contentDescription = stringResource(R.string.nav_majlis)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_majlis)) },
                            modifier = Modifier.testTag("nav_tab_majlis")
                        )
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.WEEKLY,
                            onClick = { viewModel.selectTab(AppTab.WEEKLY) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == AppTab.WEEKLY) {
                                        Icons.Filled.CalendarMonth
                                    } else {
                                        Icons.Outlined.CalendarMonth
                                    },
                                    contentDescription = stringResource(R.string.nav_weekly)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_weekly)) },
                            modifier = Modifier.testTag("nav_tab_weekly")
                        )
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.EXPLORER,
                            onClick = { viewModel.selectTab(AppTab.EXPLORER) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == AppTab.EXPLORER) {
                                        Icons.Filled.MenuBook
                                    } else {
                                        Icons.Outlined.MenuBook
                                    },
                                    contentDescription = stringResource(R.string.nav_explorer)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_explorer)) },
                            modifier = Modifier.testTag("nav_tab_explorer")
                        )
                    }
                }
            }
        ) { innerPadding ->
            when {
                state.isLoadingDb -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = stringResource(R.string.status_loading_db),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }

                state.dbError != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.dbError ?: "خطأ في تحميل قاعدة الأسئلة",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                state.phase == SessionPhase.LOBBY -> {
                    LobbyScreen(
                        state = state,
                        onSelectSection = viewModel::selectSection,
                        onSelectDifficulty = viewModel::selectDifficulty,
                        onStartRound = viewModel::startLobbyRound,
                        onExitLobby = viewModel::exitToHome,
                        contentPadding = innerPadding
                    )
                }

                inSession -> {
                    GamePlayScreen(
                        state = state,
                        onSubmitAnswer = viewModel::submitAnswer,
                        onAdvanceFromReveal = viewModel::advanceFromReveal,
                        onStartNewRoom = viewModel::startNewOnlineRoomFromPodium,
                        onExitToHome = viewModel::exitToHome,
                        contentPadding = innerPadding
                    )
                }

                else -> {
                    when (state.activeTab) {
                        AppTab.MAJLIS -> HomeScreen(
                            state = state,
                            onCreateRoom = viewModel::createRoom,
                            onJoinRoom = viewModel::joinRoomWithCode,
                            onReconnectLastRoom = viewModel::reconnectLastRoom,
                            onOpenWeekly = { viewModel.selectTab(AppTab.WEEKLY) },
                            onOpenExplorer = { viewModel.selectTab(AppTab.EXPLORER) },
                            onSignOut = {
                                viewModel.prepareForSignOut()
                                signOutFromMajlis(
                                    credentialManager = credentialManager,
                                    scope = authScope
                                )
                            },
                            contentPadding = innerPadding
                        )
                        AppTab.WEEKLY -> WeeklyScreen(
                            state = state,
                            onUpdateFamilyCode = viewModel::updateFamilyCode,
                            onStartChallenge = viewModel::startWeeklyChallenge,
                            contentPadding = innerPadding
                        )
                        AppTab.EXPLORER -> ExplorerScreen(
                            state = state,
                            contentPadding = innerPadding
                        )
                    }
                }
            }
        }
    }
}
