package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.db.DocumentEntity
import com.example.data.model.AppTheme
import com.example.data.model.PauseLength
import com.example.data.model.ReadingFont
import com.example.data.model.SkipChoices
import com.example.data.model.SleepTimerOption
import com.example.data.model.UserSettings
import com.example.ui.components.CalmSegmentedSwitch
import com.example.ui.components.CalmSwitchRow
import com.example.ui.components.SectionLabel
import com.example.ui.components.formatFileSize
import com.example.ui.theme.LiterataFontFamily
import com.example.ui.theme.LocalPagetalkColors
import com.example.ui.theme.NightAccent
import com.example.ui.theme.NightBackground
import com.example.ui.theme.NightCard
import com.example.ui.theme.PaperAccent
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.PaperCard
import com.example.ui.theme.PoppinsFontFamily
import com.example.ui.theme.SepiaAccent
import com.example.ui.theme.SepiaBackground
import com.example.ui.theme.SepiaCard
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: UserSettings,
    playbackState: PlaybackUiState,
    documents: List<DocumentEntity>,
    onThemeChange: (AppTheme) -> Unit,
    onReadingFontChange: (ReadingFont) -> Unit,
    onReadingFontSizeChange: (Float) -> Unit,
    onSpeechSpeedChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onPauseLengthChange: (PauseLength) -> Unit,
    onVoiceSelect: (String) -> Unit,
    onPlayVoiceSample: (String) -> Unit,
    onSleepTimerSelect: (SleepTimerOption) -> Unit,
    onDefaultSkipChoicesChange: (SkipChoices) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onRemoveDocument: (DocumentEntity) -> Unit,
    onRemoveAllDocuments: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPagetalkColors.current
    var showVoiceSheet by remember { mutableStateOf(false) }
    var showSkipSheet by remember { mutableStateOf(false) }
    var showRemoveAllConfirm by remember { mutableStateOf(false) }
    var docPendingRemove by remember { mutableStateOf<DocumentEntity?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.mainText
                )
            }

            // Theme picker
            item {
                Column {
                    SectionLabel(stringResource(R.string.theme_title))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ThemeChoiceCard(
                            label = stringResource(R.string.theme_night),
                            bg = NightBackground,
                            card = NightCard,
                            accent = NightAccent,
                            selected = settings.theme == AppTheme.NIGHT,
                            onClick = { onThemeChange(AppTheme.NIGHT) },
                            modifier = Modifier.weight(1f),
                            testTag = "theme_night_button"
                        )
                        ThemeChoiceCard(
                            label = stringResource(R.string.theme_paper),
                            bg = PaperBackground,
                            card = PaperCard,
                            accent = PaperAccent,
                            selected = settings.theme == AppTheme.PAPER,
                            onClick = { onThemeChange(AppTheme.PAPER) },
                            modifier = Modifier.weight(1f),
                            testTag = "theme_paper_button"
                        )
                        ThemeChoiceCard(
                            label = stringResource(R.string.theme_sepia),
                            bg = SepiaBackground,
                            card = SepiaCard,
                            accent = SepiaAccent,
                            selected = settings.theme == AppTheme.SEPIA,
                            onClick = { onThemeChange(AppTheme.SEPIA) },
                            modifier = Modifier.weight(1f),
                            testTag = "theme_sepia_button"
                        )
                    }
                }
            }

            // Reading font and size
            item {
                Column {
                    SectionLabel(stringResource(R.string.reading_font_and_size))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            CalmSegmentedSwitch(
                                options = listOf(
                                    ReadingFont.LITERATA to "Literata",
                                    ReadingFont.POPPINS to "Poppins"
                                ),
                                selected = settings.readingFont,
                                onSelect = onReadingFontChange,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Text size",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.mainText
                                )
                                Text(
                                    text = "${settings.readingFontSizeSp.roundToInt()} pt",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.accent
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onReadingFontSizeChange((settings.readingFontSizeSp - 1f).coerceIn(15f, 32f)) },
                                    enabled = settings.readingFontSizeSp > 15f,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("settings_font_size_decrease")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Remove,
                                        contentDescription = "Smaller text",
                                        tint = if (settings.readingFontSizeSp > 15f) colors.mainText else colors.line
                                    )
                                }
                                Slider(
                                    value = settings.readingFontSizeSp,
                                    onValueChange = { onReadingFontSizeChange(it.roundToInt().toFloat()) },
                                    valueRange = 15f..32f,
                                    steps = 16,
                                    colors = SliderDefaults.colors(
                                        thumbColor = colors.accent,
                                        activeTrackColor = colors.accent,
                                        inactiveTrackColor = colors.line
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics {
                                            contentDescription = "Reading text size, ${settings.readingFontSizeSp.roundToInt()} points"
                                        }
                                        .testTag("reading_font_size_slider")
                                )
                                IconButton(
                                    onClick = { onReadingFontSizeChange((settings.readingFontSizeSp + 1f).coerceIn(15f, 32f)) },
                                    enabled = settings.readingFontSizeSp < 32f,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("settings_font_size_increase")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Larger text",
                                        tint = if (settings.readingFontSizeSp < 32f) colors.mainText else colors.line
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            val previewFamily = if (settings.readingFont == ReadingFont.LITERATA) {
                                LiterataFontFamily
                            } else {
                                PoppinsFontFamily
                            }
                            Text(
                                text = "A quiet reading room with a steady, clear voice.",
                                style = TextStyle(
                                    fontFamily = previewFamily,
                                    fontSize = settings.readingFontSizeSp.sp,
                                    lineHeight = (settings.readingFontSizeSp * 1.6f).sp
                                ),
                                color = colors.mainText
                            )
                        }
                    }
                }
            }

            // Voice & Skip controls
            item {
                Column {
                    SectionLabel("Listening")
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            val activeVoiceName = playbackState.availableVoices.firstOrNull {
                                it.id == settings.selectedVoiceId || it.id == playbackState.activeVoiceId
                            }?.displayName
                            val voiceSubtitle = if (activeVoiceName != null) {
                                "$activeVoiceName • ${String.format("%.1fx", settings.speechSpeed)}"
                            } else {
                                "${String.format("%.1fx", settings.speechSpeed)} speed"
                            }
                            SettingsNavRow(
                                icon = Icons.Rounded.GraphicEq,
                                title = stringResource(R.string.voice_and_speed),
                                subtitle = voiceSubtitle,
                                onClick = { showVoiceSheet = true },
                                testTag = "settings_voice_speed_row"
                            )
                            HorizontalDivider(color = colors.line)
                            val skipSummary = buildList {
                                val c = settings.defaultSkipChoices
                                if (c.skipHeadersFooters) add("Headers")
                                if (c.skipPageNumbers) add("Page numbers")
                                if (c.skipFootnotes) add("Footnotes")
                                if (c.skipTables) add("Tables")
                            }.joinToString(", ").ifEmpty { "Reading all lines" }
                            SettingsNavRow(
                                icon = Icons.Rounded.Tune,
                                title = stringResource(R.string.what_to_skip),
                                subtitle = skipSummary,
                                onClick = { showSkipSheet = true },
                                testTag = "settings_skip_choices_row"
                            )
                            HorizontalDivider(color = colors.line)
                            CalmSwitchRow(
                                title = stringResource(R.string.keep_screen_on),
                                subtitle = "Active only while listening in Page or Text view",
                                checked = settings.keepScreenOnWhileListening,
                                onCheckedChange = onKeepScreenOnChange,
                                testTag = "settings_keep_screen_on_switch"
                            )
                        }
                    }
                }
            }

            // Storage
            item {
                val totalBytes = documents.sumOf { it.fileSizeBytes }
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionLabel("${stringResource(R.string.storage_title)} (${formatFileSize(totalBytes)})")
                        if (documents.isNotEmpty()) {
                            TextButton(
                                onClick = { showRemoveAllConfirm = true },
                                modifier = Modifier.testTag("settings_remove_all_button")
                            ) {
                                Text(stringResource(R.string.remove_all), color = colors.error)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (documents.isEmpty()) {
                            Text(
                                text = "No PDFs stored on this phone.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.softText,
                                modifier = Modifier.padding(16.dp)
                            )
                        } else {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                documents.forEachIndexed { idx, doc ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = doc.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.mainText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = formatFileSize(doc.fileSizeBytes),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.softText
                                            )
                                        }
                                        IconButton(
                                            onClick = { docPendingRemove = doc },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("settings_remove_doc_${doc.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Remove ${doc.name}",
                                                tint = colors.softText
                                            )
                                        }
                                    }
                                    if (idx < documents.lastIndex) {
                                        HorizontalDivider(color = colors.line)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // About
            item {
                Column {
                    SectionLabel(stringResource(R.string.about_title))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Pagetalk 1.0",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.mainText
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.about_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.softText
                            )
                        }
                    }
                }
            }
        }
    }

    if (showVoiceSheet) {
        VoiceAndSpeedSheet(
            settings = settings,
            playbackState = playbackState,
            onSpeedChange = onSpeechSpeedChange,
            onPitchChange = onSpeechPitchChange,
            onPauseLengthChange = onPauseLengthChange,
            onVoiceSelect = onVoiceSelect,
            onPlaySample = onPlayVoiceSample,
            onSleepTimerSelect = onSleepTimerSelect,
            onDismiss = { showVoiceSheet = false }
        )
    }

    if (showSkipSheet) {
        SkipChoicesSheet(
            title = stringResource(R.string.what_to_skip),
            choices = settings.defaultSkipChoices,
            userSkippedCount = 0,
            onChoicesChange = onDefaultSkipChoicesChange,
            onBringBackSkippedLines = null,
            onDismiss = { showSkipSheet = false }
        )
    }

    docPendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { docPendingRemove = null },
            containerColor = colors.card,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.remove_confirm_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.mainText
                )
            },
            text = {
                Text(
                    text = target.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.softText
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveDocument(target)
                        docPendingRemove = null
                    }
                ) {
                    Text(stringResource(R.string.action_remove), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { docPendingRemove = null }) {
                    Text(stringResource(R.string.action_cancel), color = colors.softText)
                }
            }
        )
    }

    if (showRemoveAllConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveAllConfirm = false },
            containerColor = colors.card,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.remove_all_confirm),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.mainText
                )
            },
            text = {
                Text(
                    text = "This removes all PDF copies and saved bookmarks from Pagetalk.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.softText
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveAllDocuments()
                        showRemoveAllConfirm = false
                    }
                ) {
                    Text(stringResource(R.string.action_remove), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveAllConfirm = false }) {
                    Text(stringResource(R.string.action_cancel), color = colors.softText)
                }
            }
        )
    }
}

@Composable
private fun ThemeChoiceCard(
    label: String,
    bg: Color,
    card: Color,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = LocalPagetalkColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.card,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colors.accent else colors.line
        ),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = "$label theme"
            }
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .padding(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(card)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) colors.accent else colors.mainText
            )
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalPagetalkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.mainText
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.softText
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.softText
        )
    }
}
