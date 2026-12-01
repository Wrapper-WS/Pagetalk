package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.PagetalkApplication
import com.example.audio.PlaybackUiState
import com.example.audio.SentenceFilter
import com.example.data.db.BookmarkEntity
import com.example.data.db.DocumentEntity
import com.example.data.db.HeadingEntity
import com.example.data.db.SentenceEntity
import com.example.data.model.ReaderViewMode
import com.example.data.model.RectBox
import com.example.data.model.SkipChoices
import com.example.pdf.PreparationUpdate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class SearchHit(
    val sentence: SentenceEntity,
    val matchPreview: String
)

data class ReaderUiState(
    val document: DocumentEntity? = null,
    val viewMode: ReaderViewMode = ReaderViewMode.PAGE,
    val currentPage: Int = 0,
    val pageCount: Int = 0,
    val allSentences: List<SentenceEntity> = emptyList(),
    val visibleSentences: List<SentenceEntity> = emptyList(),
    val headings: List<HeadingEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val userSkippedCount: Int = 0,
    val isPreparing: Boolean = false,
    val isScannedDocument: Boolean = false,
    val processedPages: Int = 0,
    val readyToListen: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val searchHits: List<SearchHit> = emptyList()
)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PagetalkApplication
    private val documentRepository = app.documentRepository
    private val pdfProcessor = app.pdfProcessor
    private val pageRenderer = app.pdfPageRenderer
    val playbackController = app.playbackController

    private val json = Json { ignoreUnknownKeys = true }

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state

    private var activeDocId: Long = -1L
    private var activePassword: String? = null
    private var initialTargetSentence: Int? = null
    private var lastHandledTargetSentence: Int? = null
    private var observerJob: Job? = null
    private var preparationJob: Job? = null
    private var hasSyncedInitialPosition = false
    private var lastPlaybackSyncKey: PlaybackSyncKey? = null

    private data class PlaybackSyncKey(
        val docId: Long,
        val skipChoices: SkipChoices,
        val sentenceCount: Int,
        val firstSentenceId: Long?,
        val lastSentenceId: Long?,
        val userSkippedCount: Int,
        val headingCount: Int
    )

    fun openDocument(documentId: Long, password: String?, targetSentenceIndex: Int? = null) {
        if (activeDocId == documentId && observerJob != null) {
            if (targetSentenceIndex != null && targetSentenceIndex != lastHandledTargetSentence) {
                lastHandledTargetSentence = targetSentenceIndex
                val targetSentence = _uiState.value.visibleSentences.firstOrNull {
                    it.orderIndex >= targetSentenceIndex
                }
                if (targetSentence != null) {
                    _uiState.update { it.copy(currentPage = targetSentence.pageNumber) }
                }
                playbackController.jumpToOrderIndex(
                    orderIndex = targetSentenceIndex,
                    autoPlay = false,
                    requester = "Reader.openTargetSentence"
                )
            }
            return
        }
        activeDocId = documentId
        activePassword = password
        initialTargetSentence = targetSentenceIndex
        lastHandledTargetSentence = targetSentenceIndex
        hasSyncedInitialPosition = false
        lastPlaybackSyncKey = null

        observerJob?.cancel()
        preparationJob?.cancel()

        viewModelScope.launch {
            documentRepository.touchLastOpened(documentId)
            val doc = documentRepository.getDocument(documentId)
            if (doc == null) {
                _uiState.update { it.copy(errorMessage = "This PDF could not be opened. It may be damaged.") }
                return@launch
            }

            val openedPages = runCatching {
                pageRenderer.open(doc.storedFilePath, password)
            }.getOrDefault(doc.pageCount)

            _uiState.update {
                it.copy(
                    document = doc,
                    pageCount = openedPages.coerceAtLeast(doc.pageCount),
                    currentPage = doc.lastPage.coerceIn(0, (openedPages - 1).coerceAtLeast(0)),
                    isScannedDocument = doc.isScanned,
                    processedPages = doc.processedPages,
                    readyToListen = doc.totalSentences > 0,
                    isPreparing = !doc.isPrepared,
                    statusBanner = if (!doc.isPrepared) {
                        if (doc.isScanned) {
                            "This PDF is made of pictures of pages. Getting the words ready may take a few minutes."
                        } else {
                            "Getting your PDF ready…"
                        }
                    } else null
                )
            }

            startObservingDocument(documentId)

            if (!doc.isPrepared || doc.totalSentences == 0) {
                startPreparation(doc, password)
            }
        }
    }

    private fun startObservingDocument(documentId: Long) {
        observerJob = viewModelScope.launch {
            combine(
                documentRepository.observeDocument(documentId),
                documentRepository.observeSentences(documentId),
                documentRepository.observeHeadings(documentId),
                documentRepository.observeBookmarksForDocument(documentId),
                documentRepository.observeUserSkippedCount(documentId)
            ) { doc, allSentences, headings, bookmarks, skippedCount ->
                val skipChoices = doc?.toSkipChoices() ?: SkipChoices()
                val visible = SentenceFilter.filterReadable(allSentences, skipChoices)
                Sextuple(doc, allSentences, visible, headings, bookmarks, skippedCount)
            }.collect { (doc, allSentences, visible, headings, bookmarks, skippedCount) ->
                if (doc == null) return@collect

                _uiState.update { state ->
                    val updatedHits = if (state.searchQuery.isNotBlank()) {
                        computeSearchHits(visible, state.searchQuery)
                    } else {
                        emptyList()
                    }
                    state.copy(
                        document = doc,
                        pageCount = maxOf(state.pageCount, doc.pageCount),
                        allSentences = allSentences,
                        visibleSentences = visible,
                        headings = headings,
                        bookmarks = bookmarks,
                        userSkippedCount = skippedCount,
                        isScannedDocument = doc.isScanned,
                        processedPages = doc.processedPages,
                        readyToListen = visible.isNotEmpty(),
                        searchHits = updatedHits
                    )
                }

                if (visible.isNotEmpty()) {
                    val syncKey = PlaybackSyncKey(
                        docId = doc.id,
                        skipChoices = doc.toSkipChoices(),
                        sentenceCount = visible.size,
                        firstSentenceId = visible.firstOrNull()?.id,
                        lastSentenceId = visible.lastOrNull()?.id,
                        userSkippedCount = skippedCount,
                        headingCount = headings.size
                    )
                    if (!hasSyncedInitialPosition) {
                        hasSyncedInitialPosition = true
                        lastPlaybackSyncKey = syncKey
                        val startOrderIdx = initialTargetSentence ?: doc.lastSentenceIndex
                        playbackController.loadDocument(
                            documentId = doc.id,
                            title = doc.name,
                            sentences = visible,
                            headings = headings,
                            skipChoices = doc.toSkipChoices(),
                            detectedLanguage = doc.detectedLanguageTag,
                            initialOrderIndex = startOrderIdx
                        )
                        val startSentence = visible.firstOrNull { it.orderIndex >= startOrderIdx } ?: visible.first()
                        _uiState.update { it.copy(currentPage = startSentence.pageNumber) }
                    } else if (syncKey != lastPlaybackSyncKey) {
                        // Only update playback controller when sentences, headings, or skip rules actually changed.
                        // Quiet position saves (lastPage / lastSentenceIndex / lastOpenedAt) NEVER trigger this!
                        lastPlaybackSyncKey = syncKey
                        playbackController.updateActiveSentences(
                            sentences = visible,
                            headings = headings,
                            skipChoices = doc.toSkipChoices()
                        )
                    }
                }
            }
        }
    }

    private fun startPreparation(doc: DocumentEntity, password: String?) {
        preparationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPreparing = true,
                    statusBanner = "Getting your PDF ready…"
                )
            }
            pdfProcessor.prepareDocument(doc, password) { update ->
                when (update) {
                    is PreparationUpdate.Progress -> {
                        val banner = when {
                            update.isScanned ->
                                "This PDF is made of pictures of pages. Getting the words ready may take a few minutes."
                            update.readyToListen && update.processedPages < update.totalPages ->
                                "Ready to listen • ${update.processedPages} of ${update.totalPages} pages ready"
                            else -> "Getting your PDF ready…"
                        }
                        _uiState.update {
                            it.copy(
                                isPreparing = update.processedPages < update.totalPages,
                                isScannedDocument = update.isScanned,
                                processedPages = update.processedPages,
                                readyToListen = update.readyToListen,
                                statusBanner = banner
                            )
                        }
                    }
                    is PreparationUpdate.Completed -> {
                        _uiState.update {
                            it.copy(
                                isPreparing = false,
                                isScannedDocument = update.isScanned,
                                readyToListen = update.totalSentences > 0,
                                statusBanner = null
                            )
                        }
                    }
                    is PreparationUpdate.Failed -> {
                        _uiState.update {
                            it.copy(
                                isPreparing = false,
                                errorMessage = update.message,
                                statusBanner = null
                            )
                        }
                    }
                }
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return pageRenderer.renderPage(pageIndex, targetWidthPx)
    }

    fun parseBounds(boundsJson: String): List<RectBox> {
        if (boundsJson.isBlank() || boundsJson == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<RectBox>>(boundsJson) }.getOrDefault(emptyList())
    }

    fun setViewMode(mode: ReaderViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun setCurrentPage(page: Int) {
        val clamped = page.coerceIn(0, (_uiState.value.pageCount - 1).coerceAtLeast(0))
        _uiState.update { it.copy(currentPage = clamped) }
        val docId = _uiState.value.document?.id ?: return
        // Only adjust the paused cursor when the user actually turns to a DIFFERENT page while paused.
        if (!playbackState.value.isPlaying && clamped != playbackState.value.currentPageNumber) {
            val firstOnPage = _uiState.value.visibleSentences.firstOrNull { it.pageNumber == clamped }
            if (firstOnPage != null) {
                playbackController.jumpToOrderIndex(
                    orderIndex = firstOnPage.orderIndex,
                    autoPlay = false,
                    requester = "PageView.swipeWhilePaused"
                )
            } else {
                viewModelScope.launch {
                    documentRepository.saveProgress(docId, clamped, playbackState.value.currentSentenceOrderIndex)
                }
            }
        }
    }

    fun togglePlayPause() = playbackController.togglePlayPause(requester = "ReaderUI.playPause")
    fun nextSentence() = playbackController.nextSentence(requester = "ReaderUI.nextSentence")
    fun previousSentence() = playbackController.previousSentence(requester = "ReaderUI.prevSentence")
    fun nextParagraph() = playbackController.nextParagraph(requester = "ReaderUI.nextParagraph")
    fun previousParagraph() = playbackController.previousParagraph(requester = "ReaderUI.prevParagraph")
    fun jumpToProgress(fraction: Float) = playbackController.jumpToProgressFraction(fraction, requester = "ReaderUI.scrub")

    fun tapSentence(sentence: SentenceEntity, autoPlay: Boolean = true) {
        _uiState.update { it.copy(currentPage = sentence.pageNumber) }
        playbackController.jumpToOrderIndex(sentence.orderIndex, autoPlay = autoPlay, requester = "ReaderUI.tapSentence")
    }

    fun jumpToHeading(heading: HeadingEntity) {
        _uiState.update { it.copy(currentPage = heading.pageNumber) }
        playbackController.jumpToOrderIndex(
            orderIndex = heading.sentenceIndex,
            autoPlay = playbackState.value.isPlaying,
            requester = "ReaderUI.jumpHeading"
        )
    }

    fun readSentenceAgain(sentence: SentenceEntity) {
        _uiState.update { it.copy(currentPage = sentence.pageNumber) }
        playbackController.jumpToOrderIndex(
            orderIndex = sentence.orderIndex,
            autoPlay = true,
            requester = "User.readSentenceAgain"
        )
    }

    fun skipLinesLikeThis(sentence: SentenceEntity) {
        val docId = _uiState.value.document?.id ?: return
        viewModelScope.launch {
            documentRepository.skipSimilarLines(docId, sentence.normalizedPattern)
        }
    }

    fun bringBackSkippedLines() {
        val docId = _uiState.value.document?.id ?: return
        viewModelScope.launch {
            documentRepository.bringBackSkippedLines(docId)
        }
    }

    fun addBookmarkForCurrent() {
        val doc = _uiState.value.document ?: return
        val st = playbackState.value
        val current = _uiState.value.visibleSentences.getOrNull(st.currentVisibleIndex)
            ?: _uiState.value.visibleSentences.firstOrNull { it.pageNumber == _uiState.value.currentPage }
            ?: return
        addBookmarkForSentence(current)
    }

    fun addBookmarkForSentence(sentence: SentenceEntity) {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            documentRepository.addBookmark(
                doc = doc,
                pageNumber = sentence.pageNumber,
                sentenceIndex = sentence.orderIndex,
                sentenceText = sentence.text
            )
        }
    }

    fun updateDocumentSkipChoices(choices: SkipChoices) {
        val docId = _uiState.value.document?.id ?: return
        viewModelScope.launch {
            documentRepository.updateDocumentSkipChoices(docId, choices)
        }
    }

    fun setFindQuery(query: String) {
        val hits = computeSearchHits(_uiState.value.visibleSentences, query)
        _uiState.update { it.copy(searchQuery = query, searchHits = hits) }
    }

    private fun computeSearchHits(sentences: List<SentenceEntity>, query: String): List<SearchHit> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return sentences.asSequence()
            .filter { it.text.contains(q, ignoreCase = true) }
            .take(80)
            .map { s -> SearchHit(sentence = s, matchPreview = s.text.take(180)) }
            .toList()
    }

    fun savePositionOnExit() {
        playbackController.persistCurrentPosition()
    }

    override fun onCleared() {
        super.onCleared()
        playbackController.persistCurrentPosition()
    }

    private data class Sextuple<A, B, C, D, E, F>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
        val sixth: F
    )
}
