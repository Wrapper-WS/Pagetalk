package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppTheme
import com.example.data.model.LibrarySortOrder
import com.example.data.model.PauseLength
import com.example.data.model.ReadingFont
import com.example.data.model.SkipChoices
import com.example.data.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.pagetalkDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pagetalk_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME = stringPreferencesKey("theme")
        val READING_FONT = stringPreferencesKey("reading_font")
        val READING_FONT_SIZE = floatPreferencesKey("reading_font_size")
        val SPEECH_SPEED = floatPreferencesKey("speech_speed")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val PAUSE_LENGTH = stringPreferencesKey("pause_length")
        val SELECTED_VOICE_ID = stringPreferencesKey("selected_voice_id")
        val SKIP_HEADERS_FOOTERS = booleanPreferencesKey("skip_headers_footers")
        val SKIP_PAGE_NUMBERS = booleanPreferencesKey("skip_page_numbers")
        val SKIP_FOOTNOTES = booleanPreferencesKey("skip_footnotes")
        val SKIP_TABLES = booleanPreferencesKey("skip_tables")
        val READ_WEB_LINKS_IN_FULL = booleanPreferencesKey("read_web_links_in_full")
        val SAY_PICTURE_NOTICE = booleanPreferencesKey("say_picture_notice")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val LIBRARY_SORT_ORDER = stringPreferencesKey("library_sort_order")
    }

    val settingsFlow: Flow<UserSettings> = context.pagetalkDataStore.data.map { prefs ->
        UserSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            theme = prefs[Keys.THEME]?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() }
                ?: AppTheme.NIGHT,
            readingFont = prefs[Keys.READING_FONT]?.let { runCatching { ReadingFont.valueOf(it) }.getOrNull() }
                ?: ReadingFont.LITERATA,
            readingFontSizeSp = (prefs[Keys.READING_FONT_SIZE] ?: 19f).coerceIn(15f, 32f),
            speechSpeed = (prefs[Keys.SPEECH_SPEED] ?: 1.0f).coerceIn(0.5f, 3.0f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.7f, 1.3f),
            pauseLength = prefs[Keys.PAUSE_LENGTH]?.let { runCatching { PauseLength.valueOf(it) }.getOrNull() }
                ?: PauseLength.NORMAL,
            selectedVoiceId = prefs[Keys.SELECTED_VOICE_ID] ?: "",
            defaultSkipChoices = SkipChoices(
                skipHeadersFooters = prefs[Keys.SKIP_HEADERS_FOOTERS] ?: true,
                skipPageNumbers = prefs[Keys.SKIP_PAGE_NUMBERS] ?: true,
                skipFootnotes = prefs[Keys.SKIP_FOOTNOTES] ?: true,
                skipTables = prefs[Keys.SKIP_TABLES] ?: true,
                readWebLinksInFull = prefs[Keys.READ_WEB_LINKS_IN_FULL] ?: false,
                sayPictureNotice = prefs[Keys.SAY_PICTURE_NOTICE] ?: false
            ),
            keepScreenOnWhileListening = prefs[Keys.KEEP_SCREEN_ON] ?: false,
            librarySortOrder = prefs[Keys.LIBRARY_SORT_ORDER]?.let {
                runCatching { LibrarySortOrder.valueOf(it) }.getOrNull()
            } ?: LibrarySortOrder.RECENT
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.pagetalkDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setTheme(theme: AppTheme) {
        context.pagetalkDataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setReadingFont(font: ReadingFont) {
        context.pagetalkDataStore.edit { it[Keys.READING_FONT] = font.name }
    }

    suspend fun setReadingFontSize(sizeSp: Float) {
        context.pagetalkDataStore.edit { it[Keys.READING_FONT_SIZE] = sizeSp.coerceIn(15f, 32f) }
    }

    suspend fun setSpeechSpeed(speed: Float) {
        context.pagetalkDataStore.edit { it[Keys.SPEECH_SPEED] = speed.coerceIn(0.5f, 3.0f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.pagetalkDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.7f, 1.3f) }
    }

    suspend fun setPauseLength(pauseLength: PauseLength) {
        context.pagetalkDataStore.edit { it[Keys.PAUSE_LENGTH] = pauseLength.name }
    }

    suspend fun setSelectedVoiceId(voiceId: String) {
        context.pagetalkDataStore.edit { it[Keys.SELECTED_VOICE_ID] = voiceId }
    }

    suspend fun setDefaultSkipChoices(choices: SkipChoices) {
        context.pagetalkDataStore.edit {
            it[Keys.SKIP_HEADERS_FOOTERS] = choices.skipHeadersFooters
            it[Keys.SKIP_PAGE_NUMBERS] = choices.skipPageNumbers
            it[Keys.SKIP_FOOTNOTES] = choices.skipFootnotes
            it[Keys.SKIP_TABLES] = choices.skipTables
            it[Keys.READ_WEB_LINKS_IN_FULL] = choices.readWebLinksInFull
            it[Keys.SAY_PICTURE_NOTICE] = choices.sayPictureNotice
        }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.pagetalkDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setLibrarySortOrder(order: LibrarySortOrder) {
        context.pagetalkDataStore.edit { it[Keys.LIBRARY_SORT_ORDER] = order.name }
    }
}
