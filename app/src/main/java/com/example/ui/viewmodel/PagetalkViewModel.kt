package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.PagetalkApplication
import com.example.audio.PlaybackUiState
import com.example.data.db.BookmarkEntity
import com.example.data.db.DocumentEntity
import com.example.data.model.AppTheme
import com.example.data.model.LibrarySortOrder
import com.example.data.model.PauseLength
import com.example.data.model.ReadingFont
import com.example.data.model.SkipChoices
import com.example.data.model.SleepTimerOption
import com.example.data.model.UserSettings
import com.example.data.repository.PdfImportResult
import com.example.data.repository.UnlockResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppDialogState(
    val isImporting: Boolean = false,
    val damagedFileMessage: String? = null,
    val passwordPromptDoc: DocumentEntity? = null,
    val passwordError: String? = null,
    val pendingOpenDocId: Long? = null,
    val pendingOpenSentenceIndex: Int? = null,
    val pendingSessionPassword: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class PagetalkViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PagetalkApplication
    val settingsRepository = app.settingsRepository
    val documentRepository = app.documentRepository
    val playbackController = app.playbackController

    val loadedSettings: StateFlow<UserSettings?> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings: StateFlow<UserSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _dialogState = MutableStateFlow(AppDialogState())
    val dialogState: StateFlow<AppDialogState> = _dialogState.asStateFlow()

    val documents: StateFlow<List<DocumentEntity>> = settings
        .map { it.librarySortOrder }
        .flatMapLatest { sortOrder -> documentRepository.observeDocuments(sortOrder) }
        .combine(_searchQuery) { docs, query ->
            val q = query.trim()
            if (q.isEmpty()) docs else docs.filter { it.name.contains(q, ignoreCase = true) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allDocumentsUnfiltered: StateFlow<List<DocumentEntity>> =
        documentRepository.observeDocuments(LibrarySortOrder.NAME)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarks: StateFlow<List<BookmarkEntity>> = documentRepository.observeAllBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // In-memory only session passwords (never persisted)
    private val sessionPasswords = mutableMapOf<Long, String>()

    fun getSessionPassword(docId: Long): String? = sessionPasswords[docId]

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingCompleted(true)
        }
    }

    fun refreshVoices() {
        playbackController.refreshVoices()
    }

    fun clearVoiceDroppedNotice() {
        playbackController.clearVoiceDroppedNotice()
    }

    fun setTheme(theme: AppTheme) = viewModelScope.launch {
        settingsRepository.setTheme(theme)
    }

    fun setReadingFont(font: ReadingFont) = viewModelScope.launch {
        settingsRepository.setReadingFont(font)
    }

    fun setReadingFontSize(sizeSp: Float) = viewModelScope.launch {
        settingsRepository.setReadingFontSize(sizeSp)
    }

    fun setSpeechSpeed(speed: Float) = viewModelScope.launch {
        settingsRepository.setSpeechSpeed(speed)
    }

    fun setSpeechPitch(pitch: Float) = viewModelScope.launch {
        settingsRepository.setSpeechPitch(pitch)
    }

    fun setPauseLength(pauseLength: PauseLength) = viewModelScope.launch {
        settingsRepository.setPauseLength(pauseLength)
    }

    fun setSelectedVoiceId(voiceId: String) = viewModelScope.launch {
        settingsRepository.setSelectedVoiceId(voiceId)
    }

    fun setDefaultSkipChoices(choices: SkipChoices) = viewModelScope.launch {
        settingsRepository.setDefaultSkipChoices(choices)
    }

    fun setKeepScreenOn(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setKeepScreenOn(enabled)
    }

    fun setLibrarySortOrder(order: LibrarySortOrder) = viewModelScope.launch {
        settingsRepository.setLibrarySortOrder(order)
    }

    fun setSleepTimer(option: SleepTimerOption) {
        playbackController.setSleepTimer(option)
    }

    fun playVoiceSample(voiceId: String) {
        playbackController.playVoiceSample(voiceId)
    }

    fun createInstallVoiceIntent(): Intent = playbackController.createInstallVoiceIntent()

    fun importPdfUri(uri: Uri) {
        viewModelScope.launch {
            _dialogState.update { it.copy(isImporting = true, damagedFileMessage = null) }
            val result = documentRepository.importPdf(uri, settings.value.defaultSkipChoices)
            when (result) {
                is PdfImportResult.Success -> {
                    _dialogState.update {
                        it.copy(
                            isImporting = false,
                            pendingOpenDocId = result.document.id,
                            pendingOpenSentenceIndex = null
                        )
                    }
                }
                is PdfImportResult.PasswordRequired -> {
                    _dialogState.update {
                        it.copy(
                            isImporting = false,
                            passwordPromptDoc = result.document,
                            passwordError = null
                        )
                    }
                }
                is PdfImportResult.Damaged -> {
                    _dialogState.update {
                        it.copy(
                            isImporting = false,
                            damagedFileMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun requestOpenDocument(doc: DocumentEntity, targetSentenceIndex: Int? = null) {
        if (doc.isPasswordProtected && sessionPasswords[doc.id] == null) {
            _dialogState.update {
                it.copy(
                    passwordPromptDoc = doc,
                    passwordError = null,
                    pendingOpenSentenceIndex = targetSentenceIndex
                )
            }
        } else {
            _dialogState.update {
                it.copy(
                    pendingOpenDocId = doc.id,
                    pendingOpenSentenceIndex = targetSentenceIndex
                )
            }
        }
    }

    fun requestOpenBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            val doc = documentRepository.getDocument(bookmark.documentId)
            if (doc != null) {
                requestOpenDocument(doc, bookmark.sentenceIndex)
            }
        }
    }

    fun submitPassword(password: String) {
        val doc = _dialogState.value.passwordPromptDoc ?: return
        viewModelScope.launch {
            when (documentRepository.verifyPassword(doc, password)) {
                is UnlockResult.Unlocked -> {
                    sessionPasswords[doc.id] = password
                    _dialogState.update {
                        it.copy(
                            passwordPromptDoc = null,
                            passwordError = null,
                            pendingOpenDocId = doc.id,
                            pendingSessionPassword = password
                        )
                    }
                }
                UnlockResult.WrongPassword -> {
                    _dialogState.update {
                        it.copy(passwordError = "That password did not unlock this PDF. Please try again.")
                    }
                }
                UnlockResult.Damaged -> {
                    _dialogState.update {
                        it.copy(
                            passwordPromptDoc = null,
                            passwordError = null,
                            damagedFileMessage = "This PDF could not be opened. It may be damaged."
                        )
                    }
                }
            }
        }
    }

    fun dismissPasswordPrompt() {
        _dialogState.update { it.copy(passwordPromptDoc = null, passwordError = null) }
    }

    fun dismissDamagedDialog() {
        _dialogState.update { it.copy(damagedFileMessage = null) }
    }

    fun consumePendingOpen() {
        _dialogState.update {
            it.copy(pendingOpenDocId = null, pendingOpenSentenceIndex = null, pendingSessionPassword = null)
        }
    }

    fun renameDocument(docId: Long, newName: String) {
        viewModelScope.launch {
            documentRepository.renameDocument(docId, newName)
        }
    }

    fun removeDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            if (playbackController.state.value.documentId == doc.id) {
                playbackController.pause()
            }
            sessionPasswords.remove(doc.id)
            documentRepository.removeDocument(doc)
        }
    }

    fun removeAllDocuments() {
        viewModelScope.launch {
            playbackController.pause()
            sessionPasswords.clear()
            documentRepository.removeAllDocuments()
        }
    }

    fun removeBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            documentRepository.removeBookmark(bookmarkId)
        }
    }

    fun createShareIntent(doc: DocumentEntity): Intent? = documentRepository.createShareIntent(doc)
}
