package com.example.data.model

import kotlinx.serialization.Serializable

enum class AppTheme {
    NIGHT, PAPER, SEPIA
}

enum class ReadingFont {
    LITERATA, POPPINS
}

enum class PauseLength(val label: String, val millis: Long) {
    SHORT("Short", 250L),
    NORMAL("Normal", 550L),
    LONG("Long", 950L)
}

enum class ReaderViewMode {
    PAGE, TEXT, LISTEN
}

enum class LibrarySortOrder(val label: String) {
    RECENT("Recent"),
    NAME("Name"),
    ADDED("Added")
}

enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("Off", null),
    MIN_5("5 minutes", 5),
    MIN_10("10 minutes", 10),
    MIN_15("15 minutes", 15),
    MIN_30("30 minutes", 30),
    MIN_45("45 minutes", 45),
    MIN_60("60 minutes", 60),
    END_OF_SECTION("End of this section", -1)
}

@Serializable
data class SkipChoices(
    val skipHeadersFooters: Boolean = true,
    val skipPageNumbers: Boolean = true,
    val skipFootnotes: Boolean = true,
    val skipTables: Boolean = true,
    val readWebLinksInFull: Boolean = false,
    val sayPictureNotice: Boolean = false
)

/**
 * Normalized bounding box (0f..1f relative to page width and height) so highlights
 * render accurately at any screen density or zoom level.
 */
@Serializable
data class RectBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class VoiceOption(
    val id: String,
    val displayName: String,
    val languageGroup: String,
    val localeTag: String
)

data class UserSettings(
    val onboardingCompleted: Boolean = false,
    val theme: AppTheme = AppTheme.NIGHT,
    val readingFont: ReadingFont = ReadingFont.LITERATA,
    val readingFontSizeSp: Float = 19f,
    val speechSpeed: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val pauseLength: PauseLength = PauseLength.NORMAL,
    val selectedVoiceId: String = "",
    val defaultSkipChoices: SkipChoices = SkipChoices(),
    val keepScreenOnWhileListening: Boolean = false,
    val librarySortOrder: LibrarySortOrder = LibrarySortOrder.RECENT
)
