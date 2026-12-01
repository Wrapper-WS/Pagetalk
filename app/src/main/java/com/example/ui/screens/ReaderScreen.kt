package com.example.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.db.SentenceEntity
import com.example.data.model.AppTheme
import com.example.data.model.PauseLength
import com.example.data.model.ReaderViewMode
import com.example.data.model.ReadingFont
import com.example.data.model.RectBox
import com.example.data.model.SkipChoices
import com.example.data.model.SleepTimerOption
import com.example.data.model.UserSettings
import com.example.ui.components.CalmSegmentedSwitch
import com.example.ui.components.FriendlyStateView
import com.example.ui.components.formatDuration
import com.example.ui.theme.LiterataFontFamily
import com.example.ui.theme.LocalPagetalkColors
import com.example.ui.theme.PoppinsFontFamily
import com.example.ui.viewmodel.ReaderUiState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

@Composable
fun ReaderScreen(
    uiState: ReaderUiState,
    playbackState: PlaybackUiState,
    settings: UserSettings,
    onRenderPage: suspend (Int, Int) -> Bitmap?,
    onParseBounds: (String) -> List<RectBox>,
    onBack: () -> Unit,
    onViewModeChange: (ReaderViewMode) -> Unit,
    onPageChanged: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextSentence: () -> Unit,
    onPreviousSentence: () -> Unit,
    onNextParagraph: () -> Unit,
    onPreviousParagraph: () -> Unit,
    onProgressScrub: (Float) -> Unit,
    onCycleSpeed: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onPauseLengthChange: (PauseLength) -> Unit,
    onVoiceSelect: (String) -> Unit,
    onPlayVoiceSample: (String) -> Unit,
    onSleepTimerSelect: (SleepTimerOption) -> Unit,
    onTapSentence: (SentenceEntity, Boolean) -> Unit,
    onSkipLinesLikeThis: (SentenceEntity) -> Unit,
    onReadSentenceAgain: (SentenceEntity) -> Unit,
    onAddBookmarkCurrent: () -> Unit,
    onAddBookmarkSentence: (SentenceEntity) -> Unit,
    onJumpToHeading: (com.example.data.db.HeadingEntity) -> Unit,
    onUpdateSkipChoices: (SkipChoices) -> Unit,
    onBringBackSkippedLines: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onReadingFontChange: (ReadingFont) -> Unit,
    onReadingFontSizeChange: (Float) -> Unit,
    onThemeChange: (AppTheme) -> Unit,
    onOpenBookmarksTab: () -> Unit
) {
    val colors = LocalPagetalkColors.current
    val context = LocalContext.current

    var menuExpanded by remember { mutableStateOf(false) }
    var showContentsSheet by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var showSkipSheet by remember { mutableStateOf(false) }
    var showFindSheet by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var longPressedSentence by remember { mutableStateOf<SentenceEntity?>(null) }
    var bookmarkSavedToast by remember { mutableStateOf(false) }

    BackHandler {
        onBack()
    }

    // Optional "Keep screen on while listening" (default off, active ONLY in Page or Text while playing)
    val shouldKeepScreenOn = settings.keepScreenOnWhileListening &&
        playbackState.isPlaying &&
        (uiState.viewMode == ReaderViewMode.PAGE || uiState.viewMode == ReaderViewMode.TEXT)

    DisposableEffect(shouldKeepScreenOn) {
        val window = (context as? Activity)?.window
        if (shouldKeepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(bookmarkSavedToast) {
        if (bookmarkSavedToast) {
            kotlinx.coroutines.delay(1800L)
            bookmarkSavedToast = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        // Top bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reader_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Library",
                        tint = colors.mainText
                    )
                }

                Text(
                    text = uiState.document?.name.orEmpty(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.mainText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )

                if (uiState.viewMode == ReaderViewMode.TEXT) {
                    IconButton(
                        onClick = { showAppearanceSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("reader_appearance_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatSize,
                            contentDescription = stringResource(R.string.reading_font_and_size),
                            tint = colors.mainText
                        )
                    }
                }

                IconButton(
                    onClick = {
                        onAddBookmarkCurrent()
                        bookmarkSavedToast = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reader_bookmark_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = stringResource(R.string.add_bookmark),
                        tint = colors.mainText
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("reader_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = colors.mainText
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = colors.card
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.contents_title), color = colors.mainText) },
                            leadingIcon = {
                                Icon(Icons.Rounded.FormatListBulleted, contentDescription = null, tint = colors.accent)
                            },
                            onClick = {
                                menuExpanded = false
                                showContentsSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.nav_bookmarks), color = colors.mainText) },
                            leadingIcon = {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = colors.accent)
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenBookmarksTab()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Find", color = colors.mainText) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.accent)
                            },
                            onClick = {
                                menuExpanded = false
                                showFindSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reading_font_and_size), color = colors.mainText) },
                            leadingIcon = {
                                Icon(Icons.Rounded.FormatSize, contentDescription = null, tint = colors.accent)
                            },
                            onClick = {
                                menuExpanded = false
                                showAppearanceSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_for_this_pdf), color = colors.mainText) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Tune, contentDescription = null, tint = colors.accent)
                            },
                            onClick = {
                                menuExpanded = false
                                showSkipSheet = true
                            }
                        )
                        if (uiState.userSkippedCount > 0) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.bring_back_skipped_lines), color = colors.accent) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, tint = colors.accent)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onBringBackSkippedLines()
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Page / Text / Listen segmented switch
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                CalmSegmentedSwitch(
                    options = listOf(
                        ReaderViewMode.PAGE to stringResource(R.string.view_page),
                        ReaderViewMode.TEXT to stringResource(R.string.view_text),
                        ReaderViewMode.LISTEN to stringResource(R.string.view_listen)
                    ),
                    selected = uiState.viewMode,
                    onSelect = onViewModeChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                )
            }
        }

        // Calm status / scan / bookmark banner
        AnimatedVisibility(visible = uiState.statusBanner != null || bookmarkSavedToast) {
            val bannerText = if (bookmarkSavedToast) "Place bookmarked" else uiState.statusBanner.orEmpty()
            Surface(
                color = colors.card,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.isPreparing && !bookmarkSavedToast) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (bookmarkSavedToast) colors.success else colors.softText
                    )
                }
            }
        }

        // Main Reader Content Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (uiState.errorMessage != null) {
                FriendlyStateView(
                    icon = Icons.Rounded.Search,
                    message = uiState.errorMessage,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                AnimatedContent(
                    targetState = uiState.viewMode,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(180)) },
                    label = "reader_view_switch"
                ) { mode ->
                    when (mode) {
                        ReaderViewMode.PAGE -> {
                            PageViewContent(
                                uiState = uiState,
                                playbackState = playbackState,
                                onRenderPage = onRenderPage,
                                onParseBounds = onParseBounds,
                                onPageChanged = onPageChanged,
                                onTapSentence = { onTapSentence(it, true) },
                                onLongPressSentence = { longPressedSentence = it }
                            )
                        }
                        ReaderViewMode.TEXT -> {
                            TextViewContent(
                                uiState = uiState,
                                playbackState = playbackState,
                                settings = settings,
                                onTapSentence = { onTapSentence(it, true) },
                                onLongPressSentence = { longPressedSentence = it }
                            )
                        }
                        ReaderViewMode.LISTEN -> {
                            ListenViewContent(
                                uiState = uiState,
                                playbackState = playbackState,
                                settings = settings,
                                onTogglePlayPause = onTogglePlayPause,
                                onNextSentence = onNextSentence,
                                onPreviousSentence = onPreviousSentence,
                                onNextParagraph = onNextParagraph,
                                onPreviousParagraph = onPreviousParagraph,
                                onProgressScrub = onProgressScrub,
                                onOpenVoiceSheet = { showVoiceSheet = true }
                            )
                        }
                    }
                }
            }
        }

        // Play Bar (visible in Page and Text at all times, hidden in Listen)
        if (uiState.viewMode != ReaderViewMode.LISTEN) {
            ReaderPlayBar(
                playbackState = playbackState,
                speechSpeed = settings.speechSpeed,
                onTogglePlayPause = onTogglePlayPause,
                onPreviousSentence = onPreviousSentence,
                onPreviousParagraph = onPreviousParagraph,
                onNextSentence = onNextSentence,
                onNextParagraph = onNextParagraph,
                onProgressScrub = onProgressScrub,
                onCycleSpeed = onCycleSpeed,
                onLongPressSpeed = { showVoiceSheet = true }
            )
        }
    }

    // Sheets
    if (showContentsSheet) {
        ContentsSheet(
            headings = uiState.headings,
            currentSentenceOrderIndex = playbackState.currentSentenceOrderIndex,
            onSelectHeading = onJumpToHeading,
            onDismiss = { showContentsSheet = false }
        )
    }

    if (showVoiceSheet) {
        VoiceAndSpeedSheet(
            settings = settings,
            playbackState = playbackState,
            onSpeedChange = onSpeedChange,
            onPitchChange = onPitchChange,
            onPauseLengthChange = onPauseLengthChange,
            onVoiceSelect = onVoiceSelect,
            onPlaySample = onPlayVoiceSample,
            onSleepTimerSelect = onSleepTimerSelect,
            onDismiss = { showVoiceSheet = false }
        )
    }

    if (showSkipSheet && uiState.document != null) {
        SkipChoicesSheet(
            title = stringResource(R.string.settings_for_this_pdf),
            choices = uiState.document.toSkipChoices(),
            userSkippedCount = uiState.userSkippedCount,
            onChoicesChange = onUpdateSkipChoices,
            onBringBackSkippedLines = onBringBackSkippedLines,
            onDismiss = { showSkipSheet = false }
        )
    }

    if (showFindSheet) {
        FindInDocumentSheet(
            query = uiState.searchQuery,
            hits = uiState.searchHits,
            onQueryChange = onFindQueryChange,
            onJumpToSentence = onTapSentence,
            onDismiss = { showFindSheet = false }
        )
    }

    if (showAppearanceSheet) {
        ReadingAppearanceSheet(
            settings = settings,
            onFontChange = onReadingFontChange,
            onFontSizeChange = onReadingFontSizeChange,
            onThemeChange = onThemeChange,
            onDismiss = { showAppearanceSheet = false }
        )
    }

    longPressedSentence?.let { target ->
        SentenceLongPressSheet(
            sentence = target,
            onSkipLinesLikeThis = { onSkipLinesLikeThis(target) },
            onReadThisAgain = { onReadSentenceAgain(target) },
            onAddBookmark = {
                onAddBookmarkSentence(target)
                bookmarkSavedToast = true
            },
            onDismiss = { longPressedSentence = null }
        )
    }
}

@Composable
private fun PageViewContent(
    uiState: ReaderUiState,
    playbackState: PlaybackUiState,
    onRenderPage: suspend (Int, Int) -> Bitmap?,
    onParseBounds: (String) -> List<RectBox>,
    onPageChanged: (Int) -> Unit,
    onTapSentence: (SentenceEntity) -> Unit,
    onLongPressSentence: (SentenceEntity) -> Unit
) {
    val colors = LocalPagetalkColors.current
    val totalPages = uiState.pageCount.coerceAtLeast(1)
    val initialPageIndex = if (playbackState.documentId == uiState.document?.id) {
        playbackState.currentPageNumber.coerceIn(0, totalPages - 1)
    } else {
        uiState.currentPage.coerceIn(0, totalPages - 1)
    }
    val pagerState = rememberPagerState(
        initialPage = initialPageIndex,
        pageCount = { totalPages }
    )
    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    // Reset zoom lock whenever active page changes
    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    // Auto-turn page when voice reaches the next page
    LaunchedEffect(playbackState.currentPageNumber, playbackState.isPlaying) {
        if (playbackState.isPlaying && playbackState.currentPageNumber in 0 until totalPages) {
            if (pagerState.currentPage != playbackState.currentPageNumber) {
                pagerState.animateScrollToPage(
                    page = playbackState.currentPageNumber,
                    animationSpec = tween(220)
                )
            }
        }
    }

    // Keep pager synced when user jumps via Contents / Find / Bookmarks
    LaunchedEffect(uiState.currentPage) {
        if (uiState.currentPage in 0 until totalPages && pagerState.currentPage != uiState.currentPage) {
            pagerState.scrollToPage(uiState.currentPage)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { page -> onPageChanged(page) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            modifier = Modifier.fillMaxSize()
        ) { pageIndex ->
            PdfSinglePage(
                pageIndex = pageIndex,
                uiState = uiState,
                playbackState = playbackState,
                onRenderPage = onRenderPage,
                onParseBounds = onParseBounds,
                onZoomChanged = { zoomed ->
                    if (pageIndex == pagerState.currentPage) {
                        isCurrentPageZoomed = zoomed
                    }
                },
                onTapSentence = onTapSentence,
                onLongPressSentence = onLongPressSentence
            )
        }

        // Subtle floating page number pill
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.card.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, colors.line),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(14.dp)
        ) {
            Text(
                text = "${pagerState.currentPage + 1} / $totalPages",
                style = MaterialTheme.typography.labelMedium,
                color = colors.softText,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun PdfSinglePage(
    pageIndex: Int,
    uiState: ReaderUiState,
    playbackState: PlaybackUiState,
    onRenderPage: suspend (Int, Int) -> Bitmap?,
    onParseBounds: (String) -> List<RectBox>,
    onZoomChanged: (Boolean) -> Unit,
    onTapSentence: (SentenceEntity) -> Unit,
    onLongPressSentence: (SentenceEntity) -> Unit
) {
    val colors = LocalPagetalkColors.current
    val density = LocalDensity.current

    var zoom by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offsetX by remember(pageIndex) { mutableFloatStateOf(0f) }
    var offsetY by remember(pageIndex) { mutableFloatStateOf(0f) }

    LaunchedEffect(zoom) {
        onZoomChanged(zoom > 1.02f)
    }

    val pageSentences = remember(uiState.visibleSentences, pageIndex) {
        uiState.visibleSentences.filter { it.pageNumber == pageIndex }
    }
    val activeSentence = remember(pageSentences, playbackState.currentSentenceOrderIndex) {
        pageSentences.firstOrNull { it.orderIndex == playbackState.currentSentenceOrderIndex }
    }
    val activeBounds = remember(activeSentence?.boundsJson) {
        activeSentence?.let { onParseBounds(it.boundsJson) }.orEmpty()
    }

    // Smoothly glide highlight box bounds across sentences (210 ms)
    val firstBox = activeBounds.firstOrNull()
    val animatedTop by animateFloatAsState(
        targetValue = firstBox?.top ?: 0f,
        animationSpec = tween(210),
        label = "page_highlight_top"
    )
    val animatedLeft by animateFloatAsState(
        targetValue = firstBox?.left ?: 0f,
        animationSpec = tween(210),
        label = "page_highlight_left"
    )
    val animatedRight by animateFloatAsState(
        targetValue = firstBox?.right ?: 0f,
        animationSpec = tween(210),
        label = "page_highlight_right"
    )
    val animatedBottom by animateFloatAsState(
        targetValue = firstBox?.bottom ?: 0f,
        animationSpec = tween(210),
        label = "page_highlight_bottom"
    )

    // Smoothly glide active word fraction within the sentence (140 ms)
    val sentenceTextLen = activeSentence?.text?.length ?: 0
    val wr = playbackState.wordRange
    val hasValidWord = sentenceTextLen > 0 &&
        wr.sentenceOrderIndex == activeSentence?.orderIndex &&
        wr.endChar > wr.startChar
    val targetWordStart = if (hasValidWord) {
        (wr.startChar.toFloat() / sentenceTextLen).coerceIn(0f, 1f)
    } else {
        0f
    }
    val targetWordEnd = if (hasValidWord) {
        (wr.endChar.toFloat() / sentenceTextLen).coerceIn(targetWordStart, 1f)
    } else {
        0f
    }
    val animatedWordStart by animateFloatAsState(
        targetValue = targetWordStart,
        animationSpec = tween(140),
        label = "page_word_start"
    )
    val animatedWordEnd by animateFloatAsState(
        targetValue = targetWordEnd,
        animationSpec = tween(140),
        label = "page_word_end"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        val targetWidthPx = with(density) { maxWidth.roundToPx().coerceIn(720, 1800) }
        val bitmap by produceState<Bitmap?>(initialValue = null, key1 = pageIndex, key2 = targetWidthPx) {
            value = onRenderPage(pageIndex, targetWidthPx)
        }

        if (bitmap == null) {
            CircularProgressIndicator(color = colors.accent)
        } else {
            val bmp = bitmap!!
            val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(10.dp))
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = offsetX,
                        translationY = offsetY
                    )
                    .pointerInput(pageIndex) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pointerCount = event.changes.count { it.pressed }
                                if (pointerCount >= 2 || zoom > 1.02f) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val newZoom = (zoom * zoomChange).coerceIn(1f, 3.2f)
                                    zoom = newZoom
                                    if (newZoom > 1.02f) {
                                        val maxOffsetX = (size.width * (newZoom - 1f)) / 2f
                                        val maxOffsetY = (size.height * (newZoom - 1f)) / 2f
                                        offsetX = (offsetX + panChange.x).coerceIn(-maxOffsetX, maxOffsetX)
                                        offsetY = (offsetY + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                        if (pointerCount >= 2) {
                                            event.changes.forEach { if (it.pressed) it.consume() }
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(pageSentences) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                if (size.width > 0 && size.height > 0 && pageSentences.isNotEmpty()) {
                                    val nx = (tapOffset.x / size.width).coerceIn(0f, 1f)
                                    val ny = (tapOffset.y / size.height).coerceIn(0f, 1f)
                                    val matched = pageSentences.firstOrNull { s ->
                                        onParseBounds(s.boundsJson).any { b ->
                                            nx in (b.left - 0.03f)..(b.right + 0.03f) &&
                                                ny in (b.top - 0.02f)..(b.bottom + 0.02f)
                                        }
                                    }
                                    if (matched != null) {
                                        onTapSentence(matched)
                                    }
                                }
                            },
                            onDoubleTap = { tapOffset ->
                                if (zoom > 1.05f) {
                                    zoom = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    val targetZoom = 2f
                                    val maxOffsetX = (size.width * (targetZoom - 1f)) / 2f
                                    val maxOffsetY = (size.height * (targetZoom - 1f)) / 2f
                                    val centerX = size.width / 2f
                                    val centerY = size.height / 2f
                                    zoom = targetZoom
                                    offsetX = ((centerX - tapOffset.x) * (targetZoom - 1f))
                                        .coerceIn(-maxOffsetX, maxOffsetX)
                                    offsetY = ((centerY - tapOffset.y) * (targetZoom - 1f))
                                        .coerceIn(-maxOffsetY, maxOffsetY)
                                }
                            },
                            onLongPress = { tapOffset ->
                                if (size.width > 0 && size.height > 0 && pageSentences.isNotEmpty()) {
                                    val nx = (tapOffset.x / size.width).coerceIn(0f, 1f)
                                    val ny = (tapOffset.y / size.height).coerceIn(0f, 1f)
                                    val matched = pageSentences.firstOrNull { s ->
                                        onParseBounds(s.boundsJson).any { b ->
                                            nx in (b.left - 0.03f)..(b.right + 0.03f) &&
                                                ny in (b.top - 0.02f)..(b.bottom + 0.02f)
                                        }
                                    } ?: activeSentence ?: pageSentences.first()
                                    onLongPressSentence(matched)
                                }
                            }
                        )
                    }
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF page ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                // Sentence & Word Highlight Overlay on the original PDF page
                if (activeBounds.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val deltaY = if (firstBox != null) animatedTop - firstBox.top else 0f
                        val deltaX = if (firstBox != null) animatedLeft - firstBox.left else 0f

                        activeBounds.forEachIndexed { idx, box ->
                            val isSingleBox = activeBounds.size == 1
                            val leftFrac = if (isSingleBox) {
                                animatedLeft
                            } else {
                                (box.left + deltaX * 0.35f)
                            }.coerceIn(0f, 1f)
                            val topFrac = if (isSingleBox) {
                                animatedTop
                            } else {
                                (box.top + deltaY * 0.65f)
                            }.coerceIn(0f, 1f)
                            val rightFrac = if (isSingleBox) {
                                animatedRight
                            } else {
                                (box.right + deltaX * 0.35f)
                            }.coerceIn(leftFrac, 1f)
                            val bottomFrac = if (isSingleBox) {
                                animatedBottom
                            } else {
                                (box.bottom + deltaY * 0.65f)
                            }.coerceIn(topFrac, 1f)

                            val leftPx = leftFrac * size.width
                            val topPx = topFrac * size.height
                            val w = ((rightFrac - leftFrac) * size.width).coerceAtLeast(8f)
                            val h = ((bottomFrac - topFrac) * size.height).coerceAtLeast(8f)

                            drawRoundRect(
                                color = colors.sentenceHighlight,
                                topLeft = Offset(leftPx, topPx),
                                size = Size(w, h),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                        }

                        // Exact word tint gliding smoothly across the sentence bounding boxes
                        if (hasValidWord && animatedWordEnd > animatedWordStart) {
                            val startFrac = animatedWordStart.coerceIn(0f, 1f)
                            val endFrac = animatedWordEnd.coerceIn(startFrac, 1f)
                            val boxIdx = (startFrac * activeBounds.size).toInt().coerceIn(0, activeBounds.lastIndex)
                            val targetBox = activeBounds[boxIdx]
                            val localStart = (startFrac * activeBounds.size - boxIdx).coerceIn(0f, 0.92f)
                            val localSpan = ((endFrac - startFrac) * activeBounds.size).coerceIn(0.06f, 1f - localStart)

                            val bw = (targetBox.right - targetBox.left) * size.width
                            val bh = (targetBox.bottom - targetBox.top) * size.height
                            val wx = targetBox.left * size.width + bw * localStart
                            val wy = targetBox.top * size.height
                            drawRoundRect(
                                color = colors.wordHighlight,
                                topLeft = Offset(wx, wy),
                                size = Size((bw * localSpan).coerceAtLeast(10f), bh.coerceAtLeast(8f)),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                        }
                    }
                }
            }

            // Friendly notice if a prepared page has no words at all
            if (!uiState.isPreparing && pageSentences.isEmpty() && uiState.visibleSentences.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.card.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.nothing_to_read),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.softText,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TextViewContent(
    uiState: ReaderUiState,
    playbackState: PlaybackUiState,
    settings: UserSettings,
    onTapSentence: (SentenceEntity) -> Unit,
    onLongPressSentence: (SentenceEntity) -> Unit
) {
    val colors = LocalPagetalkColors.current
    val listState = rememberLazyListState()
    val readingFamily = if (settings.readingFont == ReadingFont.LITERATA) {
        LiterataFontFamily
    } else {
        PoppinsFontFamily
    }

    // Smooth auto-scroll following the currently spoken sentence
    LaunchedEffect(playbackState.currentVisibleIndex, uiState.visibleSentences.size) {
        val idx = playbackState.currentVisibleIndex
        if (idx in uiState.visibleSentences.indices) {
            listState.animateScrollToItem(index = idx, scrollOffset = -140)
        }
    }

    if (uiState.visibleSentences.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (uiState.isPreparing) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = colors.accent)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.getting_ready),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.softText
                    )
                }
            } else {
                FriendlyStateView(
                    icon = Icons.Rounded.Search,
                    message = stringResource(R.string.nothing_to_read)
                )
            }
        }
        return
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(uiState.visibleSentences, key = { _, it -> it.id }) { index, sentence ->
                val prev = if (index > 0) uiState.visibleSentences[index - 1] else null
                val showPageMarker = (index == 0 && uiState.pageCount > 1) ||
                    (prev != null && prev.pageNumber != sentence.pageNumber)
                val isNewParagraph = prev != null &&
                    prev.pageNumber == sentence.pageNumber &&
                    prev.paragraphIndex != sentence.paragraphIndex

                val isCurrent = sentence.orderIndex == playbackState.currentSentenceOrderIndex
                val bgColor by animateColorAsState(
                    targetValue = if (isCurrent) colors.sentenceHighlight else Color.Transparent,
                    animationSpec = tween(220),
                    label = "sentence_highlight_bg"
                )

                val annotated = remember(
                    sentence.text,
                    isCurrent,
                    playbackState.wordRange,
                    colors.wordHighlight
                ) {
                    buildAnnotatedString {
                        val wr = playbackState.wordRange
                        if (isCurrent &&
                            wr.sentenceOrderIndex == sentence.orderIndex &&
                            wr.startChar >= 0 &&
                            wr.endChar > wr.startChar &&
                            wr.endChar <= sentence.text.length
                        ) {
                            append(sentence.text.substring(0, wr.startChar))
                            withStyle(SpanStyle(background = colors.wordHighlight)) {
                                append(sentence.text.substring(wr.startChar, wr.endChar))
                            }
                            append(sentence.text.substring(wr.endChar))
                        } else {
                            append(sentence.text)
                        }
                    }
                }

                val fontSizeSp = if (sentence.isHeading) {
                    (settings.readingFontSizeSp + 4f).coerceAtMost(34f)
                } else {
                    settings.readingFontSizeSp
                }

                val topSpacing = when {
                    showPageMarker -> 0.dp
                    sentence.isHeading -> 18.dp
                    isNewParagraph -> 14.dp
                    else -> 0.dp
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    if (showPageMarker) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    top = if (index == 0) 0.dp else 18.dp,
                                    bottom = 10.dp,
                                    start = 10.dp,
                                    end = 10.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Page ${sentence.pageNumber + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.softText
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                thickness = 1.dp,
                                color = colors.line
                            )
                        }
                    }

                    Text(
                        text = annotated,
                        style = TextStyle(
                            fontFamily = if (sentence.isHeading) PoppinsFontFamily else readingFamily,
                            fontWeight = if (sentence.isHeading) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.6f).sp
                        ),
                        color = if (sentence.isTablePlaceholder || sentence.isPicturePlaceholder) {
                            colors.softText
                        } else {
                            colors.mainText
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = topSpacing)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgColor)
                            .combinedClickable(
                                onClick = { onTapSentence(sentence) },
                                onLongClick = { onLongPressSentence(sentence) }
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("text_sentence_${sentence.orderIndex}")
                    )
                }
            }
        }
    }
}

/**
 * Calm full-screen eyes-free Listen view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListenViewContent(
    uiState: ReaderUiState,
    playbackState: PlaybackUiState,
    settings: UserSettings,
    onTogglePlayPause: () -> Unit,
    onNextSentence: () -> Unit,
    onPreviousSentence: () -> Unit,
    onNextParagraph: () -> Unit,
    onPreviousParagraph: () -> Unit,
    onProgressScrub: (Float) -> Unit,
    onOpenVoiceSheet: () -> Unit
) {
    val colors = LocalPagetalkColors.current
    val currentSentence = uiState.visibleSentences.getOrNull(playbackState.currentVisibleIndex)
    val readingFamily = if (settings.readingFont == ReadingFont.LITERATA) {
        LiterataFontFamily
    } else {
        PoppinsFontFamily
    }

    val progress = if (playbackState.totalVisibleSentences > 1) {
        playbackState.currentVisibleIndex.toFloat() / (playbackState.totalVisibleSentences - 1).toFloat()
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Document title & section heading
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = playbackState.currentHeading.ifBlank { "Page ${playbackState.currentPageNumber + 1}" },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = uiState.document?.name.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.softText,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Current sentence in large calm typography with live word highlight
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = currentSentence?.orderIndex ?: -1,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(180)) },
                    label = "listen_sentence_fade"
                ) { targetOrderIndex ->
                    val sentenceForDisplay = uiState.visibleSentences.firstOrNull {
                        it.orderIndex == targetOrderIndex
                    } ?: currentSentence
                    val sentenceText = sentenceForDisplay?.text ?: if (uiState.isPreparing) {
                        stringResource(R.string.getting_ready)
                    } else {
                        stringResource(R.string.ready_to_play)
                    }

                    val annotated = remember(
                        sentenceText,
                        playbackState.wordRange,
                        sentenceForDisplay?.orderIndex,
                        colors.wordHighlight
                    ) {
                        buildAnnotatedString {
                            val wr = playbackState.wordRange
                            if (sentenceForDisplay != null &&
                                wr.sentenceOrderIndex == sentenceForDisplay.orderIndex &&
                                wr.startChar >= 0 &&
                                wr.endChar > wr.startChar &&
                                wr.endChar <= sentenceText.length
                            ) {
                                append(sentenceText.substring(0, wr.startChar))
                                withStyle(SpanStyle(background = colors.wordHighlight)) {
                                    append(sentenceText.substring(wr.startChar, wr.endChar))
                                }
                                append(sentenceText.substring(wr.endChar))
                            } else {
                                append(sentenceText)
                            }
                        }
                    }

                    Text(
                        text = annotated,
                        style = TextStyle(
                            fontFamily = readingFamily,
                            fontSize = 23.sp,
                            lineHeight = 36.sp
                        ),
                        color = colors.mainText,
                        textAlign = TextAlign.Center,
                        maxLines = 7,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Controls section
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                var isScrubbing by remember { mutableStateOf(false) }
                var scrubValue by remember { mutableFloatStateOf(progress) }
                val displayedProgress = if (isScrubbing) scrubValue else progress.coerceIn(0f, 1f)

                Slider(
                    value = displayedProgress,
                    onValueChange = {
                        isScrubbing = true
                        scrubValue = it.coerceIn(0f, 1f)
                    },
                    onValueChangeFinished = {
                        isScrubbing = false
                        onProgressScrub(scrubValue)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.line
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Listening progress, ${(displayedProgress * 100).toInt()} percent, page ${playbackState.currentPageNumber + 1}"
                        }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Page ${playbackState.currentPageNumber + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.softText
                    )
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.softText
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Big Play/Pause & Back/Forward
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = onPreviousSentence,
                                onLongClick = onPreviousParagraph
                            )
                            .testTag("listen_prev_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous sentence. Hold for previous paragraph.",
                                tint = colors.mainText,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = colors.accent,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .combinedClickable(onClick = onTogglePlayPause)
                            .testTag("listen_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = colors.onAccent,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = onNextSentence,
                                onLongClick = onNextParagraph
                            )
                            .testTag("listen_next_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next sentence. Hold for next paragraph.",
                                tint = colors.mainText,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Speed & Sleep Timer pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .combinedClickable(onClick = onOpenVoiceSheet)
                            .testTag("listen_speed_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = String.format("%.1fx", settings.speechSpeed),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.mainText
                            )
                        }
                    }

                    val sleepLabel = when {
                        playbackState.sleepTimerRemainingSeconds != null ->
                            formatDuration(playbackState.sleepTimerRemainingSeconds)
                        playbackState.sleepTimerOption != SleepTimerOption.OFF ->
                            playbackState.sleepTimerOption.label
                        else -> "Sleep timer"
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.card,
                        border = BorderStroke(
                            1.dp,
                            if (playbackState.sleepTimerOption != SleepTimerOption.OFF) colors.accent else colors.line
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .combinedClickable(onClick = onOpenVoiceSheet)
                            .testTag("listen_sleep_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = null,
                                tint = if (playbackState.sleepTimerOption != SleepTimerOption.OFF) {
                                    colors.accent
                                } else {
                                    colors.softText
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = sleepLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.mainText
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Persistent Play Bar at bottom of Page & Text views with slim draggable progress line,
 * Play/Pause, Back/Forward sentence (long press: paragraph), and Speed chip (tap cycles, long press opens voice sheet).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderPlayBar(
    playbackState: PlaybackUiState,
    speechSpeed: Float,
    onTogglePlayPause: () -> Unit,
    onPreviousSentence: () -> Unit,
    onPreviousParagraph: () -> Unit,
    onNextSentence: () -> Unit,
    onNextParagraph: () -> Unit,
    onProgressScrub: (Float) -> Unit,
    onCycleSpeed: () -> Unit,
    onLongPressSpeed: () -> Unit
) {
    val colors = LocalPagetalkColors.current
    val progress = if (playbackState.totalVisibleSentences > 1) {
        playbackState.currentVisibleIndex.toFloat() / (playbackState.totalVisibleSentences - 1).toFloat()
    } else {
        0f
    }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val shownFraction = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)

    Surface(
        color = colors.card,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Slim edge-to-edge draggable progress line across the top of the play bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .pointerInput(playbackState.totalVisibleSentences) {
                        detectTapGestures { offset ->
                            if (size.width > 0) {
                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onProgressScrub(frac)
                            }
                        }
                    }
                    .pointerInput(playbackState.totalVisibleSentences) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                if (size.width > 0) {
                                    dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                }
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                if (size.width > 0) {
                                    dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                onProgressScrub(dragFraction)
                            },
                            onDragCancel = {
                                isDragging = false
                            }
                        )
                    }
                    .semantics {
                        contentDescription = "Listening progress, ${(shownFraction * 100).toInt()} percent"
                    }
                    .testTag("play_bar_progress_slider"),
                contentAlignment = Alignment.TopStart
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                ) {
                    val trackHeight = if (isDragging) 5.dp.toPx() else 3.dp.toPx()
                    val trackY = 0f
                    // Track background
                    drawRect(
                        color = colors.line,
                        topLeft = Offset(0f, trackY),
                        size = Size(size.width, trackHeight)
                    )
                    // Active progress fill
                    val fillW = (size.width * shownFraction).coerceIn(0f, size.width)
                    drawRect(
                        color = colors.accent,
                        topLeft = Offset(0f, trackY),
                        size = Size(fillW, trackHeight)
                    )
                    // Subtle thumb dot (larger while dragging)
                    val thumbR = if (isDragging) 6.dp.toPx() else 3.5.dp.toPx()
                    drawCircle(
                        color = colors.accent,
                        radius = thumbR,
                        center = Offset(fillW.coerceIn(thumbR, (size.width - thumbR).coerceAtLeast(thumbR)), trackY + trackHeight / 2f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Speed chip: tap cycles 1.0x, 1.25x, 1.5x, 2.0x; long press opens voice sheet
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.elevatedCard,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClickLabel = "Change reading speed",
                            onLongClickLabel = "Open voice and speed settings",
                            onClick = onCycleSpeed,
                            onLongClick = onLongPressSpeed
                        )
                        .semantics {
                            contentDescription = "Reading speed ${String.format("%.1f", speechSpeed)} times"
                        }
                        .testTag("play_bar_speed_chip")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (speechSpeed % 1f == 0f || (speechSpeed * 10f) % 1f == 0f) {
                                String.format("%.1fx", speechSpeed)
                            } else {
                                String.format("%.2fx", speechSpeed)
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.mainText
                        )
                    }
                }

                // Back / Play-Pause / Forward controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = onPreviousSentence,
                                onLongClick = onPreviousParagraph
                            )
                            .testTag("play_bar_prev_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Back one sentence. Hold for back one paragraph.",
                            tint = colors.mainText,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = colors.accent,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .combinedClickable(onClick = onTogglePlayPause)
                            .testTag("play_bar_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = colors.onAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = onNextSentence,
                                onLongClick = onNextParagraph
                            )
                            .testTag("play_bar_next_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Forward one sentence. Hold for forward one paragraph.",
                            tint = colors.mainText,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Right side: sleep timer / voice sheet button with live remaining time when active
                if (playbackState.sleepTimerOption != SleepTimerOption.OFF) {
                    val sleepText = playbackState.sleepTimerRemainingSeconds?.let { formatDuration(it) }
                        ?: "Section"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.elevatedCard,
                        border = BorderStroke(1.dp, colors.accent),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClickLabel = "Change sleep timer",
                                onClick = onLongPressSpeed
                            )
                            .semantics {
                                contentDescription = "Sleep timer active, $sleepText remaining"
                            }
                            .testTag("play_bar_voice_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = stringResource(R.string.sleep_timer_title),
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = sleepText,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.accent
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onLongPressSpeed,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("play_bar_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = stringResource(R.string.voice_and_speed),
                            tint = colors.softText
                        )
                    }
                }
            }
        }
    }
}
