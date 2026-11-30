package com.example.audio

import com.example.data.db.HeadingEntity
import com.example.data.db.SentenceEntity
import com.example.data.model.SkipChoices
import com.example.data.model.SleepTimerOption
import com.example.data.model.VoiceOption

data class WordHighlightRange(
    val sentenceOrderIndex: Int = -1,
    val startChar: Int = 0,
    val endChar: Int = 0
)

data class PlaybackUiState(
    val documentId: Long = -1L,
    val documentTitle: String = "",
    val currentHeading: String = "",
    val isPlaying: Boolean = false,
    val currentVisibleIndex: Int = 0, // index inside activeSentences
    val currentSentenceOrderIndex: Int = 0, // SentenceEntity.orderIndex
    val currentPageNumber: Int = 0,
    val totalVisibleSentences: Int = 0,
    val wordRange: WordHighlightRange = WordHighlightRange(),
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingSeconds: Int? = null,
    val ttsReady: Boolean = false,
    val hasOfflineVoices: Boolean = true,
    val needsVoiceInstall: Boolean = false,
    val availableVoices: List<VoiceOption> = emptyList(),
    val activeVoiceId: String = "",
    val voiceDroppedNotice: String? = null
)

/**
 * Pure helper that filters a document's prepared sentences according to SkipChoices and user skips.
 */
object SentenceFilter {
    fun filterReadable(
        allSentences: List<SentenceEntity>,
        skipChoices: SkipChoices
    ): List<SentenceEntity> {
        return allSentences.filter { s ->
            if (s.isUserSkipped) return@filter false
            if (s.isHeaderFooter && skipChoices.skipHeadersFooters) return@filter false
            if (s.isPageNumber && skipChoices.skipPageNumbers) return@filter false
            if (s.isFootnote && skipChoices.skipFootnotes) return@filter false
            if (s.isTablePlaceholder && !skipChoices.skipTables) return@filter false
            if (s.isTableRow && skipChoices.skipTables) return@filter false
            if (s.isPicturePlaceholder && !skipChoices.sayPictureNotice) return@filter false
            s.text.isNotBlank()
        }
    }

    fun resolveHeadingForSentence(
        headings: List<HeadingEntity>,
        sentenceOrderIndex: Int
    ): String {
        return headings.lastOrNull { it.sentenceIndex <= sentenceOrderIndex }?.title.orEmpty()
    }
}
