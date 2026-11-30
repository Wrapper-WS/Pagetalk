package com.example.ui.navigation

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.ui.components.DamagedPdfDialog
import com.example.ui.components.PasswordPromptDialog
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.GetVoiceScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.LocalPagetalkColors
import com.example.ui.theme.PagetalkTheme
import com.example.ui.viewmodel.PagetalkViewModel
import com.example.ui.viewmodel.ReaderViewModel
import kotlinx.serialization.Serializable

@Serializable
data object WelcomeRoute

@Serializable
data object GetVoiceRoute

@Serializable
data object HomeRoute

@Serializable
data class ReaderRoute(
    val documentId: Long,
    val targetSentenceIndex: Int = -1
)

private enum class HomeTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    LIBRARY(R.string.nav_library, Icons.Rounded.MenuBook, Icons.Outlined.MenuBook, "nav_library"),
    BOOKMARKS(R.string.nav_bookmarks, Icons.Rounded.Bookmark, Icons.Outlined.BookmarkBorder, "nav_bookmarks"),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
}

@Composable
fun PagetalkApp(
    widthSizeClass: WindowWidthSizeClass,
    incomingPdfUri: Uri?,
    onIncomingPdfConsumed: () -> Unit,
    appViewModel: PagetalkViewModel = viewModel()
) {
    val context = LocalContext.current
    val loadedSettings by appViewModel.loadedSettings.collectAsStateWithLifecycle()
    val settings = loadedSettings ?: com.example.data.model.UserSettings()
    val playbackState by appViewModel.playbackState.collectAsStateWithLifecycle()
    val documents by appViewModel.documents.collectAsStateWithLifecycle()
    val allDocuments by appViewModel.allDocumentsUnfiltered.collectAsStateWithLifecycle()
    val bookmarks by appViewModel.bookmarks.collectAsStateWithLifecycle()
    val searchQuery by appViewModel.searchQuery.collectAsStateWithLifecycle()
    val dialogState by appViewModel.dialogState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    var activeTab by remember { mutableStateOf(HomeTab.LIBRARY) }

    // Android 13+ notification permission for media notification controls
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* playback works either way */ }

    // SAF OpenDocument picker for PDF files (zero storage permission needed)
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            appViewModel.importPdfUri(uri)
        }
    }

    // Handle PDFs opened from WhatsApp, Files, Downloads, or Share
    LaunchedEffect(incomingPdfUri, loadedSettings != null) {
        if (incomingPdfUri != null && loadedSettings != null) {
            if (!settings.onboardingCompleted) {
                appViewModel.completeOnboarding()
            }
            appViewModel.importPdfUri(incomingPdfUri)
            onIncomingPdfConsumed()
        }
    }

    // Request notification permission once when playback first starts on Android 13+
    var hasRequestedNotificationPermission by remember { mutableStateOf(false) }
    LaunchedEffect(playbackState.isPlaying) {
        if (playbackState.isPlaying &&
            !hasRequestedNotificationPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            hasRequestedNotificationPermission = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Persist exact position whenever the app backgrounds or exits
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        appViewModel.playbackController.persistCurrentPosition()
    }

    // Guide user to install an offline voice if playback is requested with no offline voice available
    LaunchedEffect(playbackState.needsVoiceInstall) {
        if (playbackState.needsVoiceInstall) {
            appViewModel.playbackController.clearNeedsVoiceInstall()
            navController.navigate(GetVoiceRoute)
        }
    }

    // Soft voice-dropped notification
    LaunchedEffect(playbackState.voiceDroppedNotice) {
        val notice = playbackState.voiceDroppedNotice
        if (!notice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(notice)
            appViewModel.clearVoiceDroppedNotice()
        }
    }

    // Navigate automatically when a document is imported or unlocked
    LaunchedEffect(dialogState.pendingOpenDocId, loadedSettings != null) {
        val docId = dialogState.pendingOpenDocId
        if (docId != null && loadedSettings != null) {
            val sentenceTarget = dialogState.pendingOpenSentenceIndex ?: -1
            appViewModel.consumePendingOpen()
            // Ensure HomeRoute is in the backstack if arriving from external Share on first launch
            if (navController.currentDestination?.route?.contains("WelcomeRoute") == true) {
                navController.navigate(HomeRoute) {
                    popUpTo(WelcomeRoute) { inclusive = true }
                }
            }
            navController.navigate(ReaderRoute(documentId = docId, targetSentenceIndex = sentenceTarget))
        }
    }

    PagetalkTheme(appTheme = settings.theme) {
        val colors = LocalPagetalkColors.current

        // Wait ~10-20ms for DataStore preferences to load so returning users never flash WelcomeScreen
        if (loadedSettings == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.background)
            )
            return@PagetalkTheme
        }

        val startDestination: Any = if (settings.onboardingCompleted) HomeRoute else WelcomeRoute

        Scaffold(
            containerColor = colors.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { outerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.background)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    enterTransition = { fadeIn(animationSpec = tween(220)) },
                    exitTransition = { fadeOut(animationSpec = tween(180)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                    popExitTransition = { fadeOut(animationSpec = tween(180)) }
                ) {
                    composable<WelcomeRoute> {
                        WelcomeScreen(
                            onGetStarted = {
                                appViewModel.refreshVoices()
                                appViewModel.completeOnboarding()
                                if (playbackState.ttsReady && !playbackState.hasOfflineVoices) {
                                    navController.navigate(GetVoiceRoute) {
                                        popUpTo(WelcomeRoute) { inclusive = true }
                                    }
                                } else {
                                    navController.navigate(HomeRoute) {
                                        popUpTo(WelcomeRoute) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable<GetVoiceRoute> {
                        GetVoiceScreen(
                            onInstallVoice = {
                                runCatching {
                                    context.startActivity(appViewModel.createInstallVoiceIntent())
                                }
                            },
                            onCheckAgain = {
                                appViewModel.refreshVoices()
                                if (playbackState.hasOfflineVoices) {
                                    navController.navigate(HomeRoute) {
                                        popUpTo(GetVoiceRoute) { inclusive = true }
                                    }
                                }
                            },
                            onContinueAnyway = {
                                navController.navigate(HomeRoute) {
                                    popUpTo(GetVoiceRoute) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<HomeRoute> {
                        val useRail = widthSizeClass != WindowWidthSizeClass.Compact

                        val openShare: (com.example.data.db.DocumentEntity) -> Unit = { doc ->
                            appViewModel.createShareIntent(doc)?.let { shareIntent ->
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
                                }
                            }
                        }

                        val tabContent: @Composable (Modifier) -> Unit = { contentModifier ->
                            when (activeTab) {
                                HomeTab.LIBRARY -> LibraryScreen(
                                    documents = documents,
                                    searchQuery = searchQuery,
                                    sortOrder = settings.librarySortOrder,
                                    isImporting = dialogState.isImporting,
                                    onSearchQueryChange = appViewModel::setSearchQuery,
                                    onSortOrderChange = appViewModel::setLibrarySortOrder,
                                    onAddPdfClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                    onOpenDocument = { doc -> appViewModel.requestOpenDocument(doc) },
                                    onRenameDocument = appViewModel::renameDocument,
                                    onRemoveDocument = appViewModel::removeDocument,
                                    onShareDocument = openShare,
                                    modifier = contentModifier
                                )
                                HomeTab.BOOKMARKS -> BookmarksScreen(
                                    bookmarks = bookmarks,
                                    onOpenBookmark = appViewModel::requestOpenBookmark,
                                    onRemoveBookmark = appViewModel::removeBookmark,
                                    modifier = contentModifier
                                )
                                HomeTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    playbackState = playbackState,
                                    documents = allDocuments,
                                    onThemeChange = appViewModel::setTheme,
                                    onReadingFontChange = appViewModel::setReadingFont,
                                    onReadingFontSizeChange = appViewModel::setReadingFontSize,
                                    onSpeechSpeedChange = appViewModel::setSpeechSpeed,
                                    onSpeechPitchChange = appViewModel::setSpeechPitch,
                                    onPauseLengthChange = appViewModel::setPauseLength,
                                    onVoiceSelect = appViewModel::setSelectedVoiceId,
                                    onPlayVoiceSample = appViewModel::playVoiceSample,
                                    onSleepTimerSelect = appViewModel::setSleepTimer,
                                    onDefaultSkipChoicesChange = appViewModel::setDefaultSkipChoices,
                                    onKeepScreenOnChange = appViewModel::setKeepScreenOn,
                                    onRemoveDocument = appViewModel::removeDocument,
                                    onRemoveAllDocuments = appViewModel::removeAllDocuments,
                                    modifier = contentModifier
                                )
                            }
                        }

                        if (useRail) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(outerPadding)
                            ) {
                                NavigationRail(
                                    containerColor = colors.card,
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    HomeTab.entries.forEach { tab ->
                                        val selected = activeTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { activeTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = stringResource(tab.labelRes)
                                                )
                                            },
                                            label = { Text(stringResource(tab.labelRes)) },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = colors.accent,
                                                selectedTextColor = colors.accent,
                                                indicatorColor = colors.sentenceHighlight,
                                                unselectedIconColor = colors.softText,
                                                unselectedTextColor = colors.softText
                                            ),
                                            modifier = Modifier.testTag(tab.tag)
                                        )
                                    }
                                }
                                tabContent(Modifier.weight(1f))
                            }
                        } else {
                            Scaffold(
                                containerColor = colors.background,
                                bottomBar = {
                                    NavigationBar(containerColor = colors.card) {
                                        HomeTab.entries.forEach { tab ->
                                            val selected = activeTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { activeTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = stringResource(tab.labelRes)
                                                    )
                                                },
                                                label = { Text(stringResource(tab.labelRes)) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = colors.accent,
                                                    selectedTextColor = colors.accent,
                                                    indicatorColor = colors.sentenceHighlight,
                                                    unselectedIconColor = colors.softText,
                                                    unselectedTextColor = colors.softText
                                                ),
                                                modifier = Modifier.testTag(tab.tag)
                                            )
                                        }
                                    }
                                }
                            ) { innerPadding ->
                                tabContent(Modifier.padding(innerPadding))
                            }
                        }
                    }

                    composable<ReaderRoute> { backStackEntry ->
                        val route = backStackEntry.toRoute<ReaderRoute>()
                        val readerViewModel: ReaderViewModel = viewModel()
                        val readerState by readerViewModel.uiState.collectAsStateWithLifecycle()
                        val readerPlayback by readerViewModel.playbackState.collectAsStateWithLifecycle()

                        LaunchedEffect(route.documentId, route.targetSentenceIndex) {
                            val sessionPass = appViewModel.getSessionPassword(route.documentId)
                            readerViewModel.openDocument(
                                documentId = route.documentId,
                                password = sessionPass,
                                targetSentenceIndex = route.targetSentenceIndex.takeIf { it >= 0 }
                            )
                        }

                        ReaderScreen(
                            uiState = readerState,
                            playbackState = readerPlayback,
                            settings = settings,
                            onRenderPage = readerViewModel::renderPage,
                            onParseBounds = readerViewModel::parseBounds,
                            onBack = {
                                readerViewModel.savePositionOnExit()
                                navController.popBackStack()
                            },
                            onViewModeChange = readerViewModel::setViewMode,
                            onPageChanged = readerViewModel::setCurrentPage,
                            onTogglePlayPause = readerViewModel::togglePlayPause,
                            onNextSentence = readerViewModel::nextSentence,
                            onPreviousSentence = readerViewModel::previousSentence,
                            onNextParagraph = readerViewModel::nextParagraph,
                            onPreviousParagraph = readerViewModel::previousParagraph,
                            onProgressScrub = readerViewModel::jumpToProgress,
                            onCycleSpeed = {
                                val nextSpeed = when {
                                    settings.speechSpeed < 1.2f -> 1.25f
                                    settings.speechSpeed < 1.45f -> 1.5f
                                    settings.speechSpeed < 1.95f -> 2.0f
                                    else -> 1.0f
                                }
                                appViewModel.setSpeechSpeed(nextSpeed)
                            },
                            onSpeedChange = appViewModel::setSpeechSpeed,
                            onPitchChange = appViewModel::setSpeechPitch,
                            onPauseLengthChange = appViewModel::setPauseLength,
                            onVoiceSelect = appViewModel::setSelectedVoiceId,
                            onPlayVoiceSample = appViewModel::playVoiceSample,
                            onSleepTimerSelect = appViewModel::setSleepTimer,
                            onTapSentence = readerViewModel::tapSentence,
                            onSkipLinesLikeThis = readerViewModel::skipLinesLikeThis,
                            onReadSentenceAgain = readerViewModel::readSentenceAgain,
                            onAddBookmarkCurrent = readerViewModel::addBookmarkForCurrent,
                            onAddBookmarkSentence = readerViewModel::addBookmarkForSentence,
                            onJumpToHeading = readerViewModel::jumpToHeading,
                            onUpdateSkipChoices = readerViewModel::updateDocumentSkipChoices,
                            onBringBackSkippedLines = readerViewModel::bringBackSkippedLines,
                            onFindQueryChange = readerViewModel::setFindQuery,
                            onReadingFontChange = appViewModel::setReadingFont,
                            onReadingFontSizeChange = appViewModel::setReadingFontSize,
                            onThemeChange = appViewModel::setTheme,
                            onOpenBookmarksTab = {
                                readerViewModel.savePositionOnExit()
                                activeTab = HomeTab.BOOKMARKS
                                navController.popBackStack()
                            }
                        )
                    }
                }
            }

            // Password prompt for locked PDFs (never stored)
            dialogState.passwordPromptDoc?.let { lockedDoc ->
                PasswordPromptDialog(
                    documentName = lockedDoc.name,
                    errorMessage = dialogState.passwordError,
                    onConfirm = appViewModel::submitPassword,
                    onDismiss = appViewModel::dismissPasswordPrompt
                )
            }

            // Damaged file dialog
            dialogState.damagedFileMessage?.let { msg ->
                DamagedPdfDialog(
                    message = msg,
                    onDismiss = appViewModel::dismissDamagedDialog
                )
            }
        }
    }
}
