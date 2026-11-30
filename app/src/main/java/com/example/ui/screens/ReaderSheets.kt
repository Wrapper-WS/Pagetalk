package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.db.HeadingEntity
import com.example.data.db.SentenceEntity
import com.example.data.model.AppTheme
import com.example.data.model.PauseLength
import com.example.data.model.ReadingFont
import com.example.data.model.SkipChoices
import com.example.data.model.SleepTimerOption
import com.example.data.model.UserSettings
import com.example.ui.components.CalmSegmentedSwitch
import com.example.ui.components.CalmSwitchRow
import com.example.ui.components.FriendlyStateView
import com.example.ui.components.PagetalkBottomSheet
import com.example.ui.components.PagetalkSecondaryButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.formatDuration
import com.example.ui.theme.LocalPagetalkColors
import com.example.ui.viewmodel.SearchHit
import kotlin.math.roundToInt

/**
 * Screen 5: Contents sheet listing headings in order with page numbers, highlighting current section.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentsSheet(
    headings: List<HeadingEntity>,
    currentSentenceOrderIndex: Int,
    onSelectHeading: (HeadingEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPagetalkColors.current
    val activeHeadingId = headings.lastOrNull { it.sentenceIndex <= currentSentenceOrderIndex }?.id

    PagetalkBottomSheet(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.contents_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.mainText
        )
        Spacer(modifier = Modifier.height(14.dp))

        if (headings.isEmpty()) {
            FriendlyStateView(
                icon = Icons.Rounded.FormatListBulleted,
                message = stringResource(R.string.contents_empty)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(headings, key = { it.id }) { heading ->
                    val isCurrent = heading.id == activeHeadingId
                    val startPad = ((heading.level - 1).coerceIn(0, 2) * 14).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCurrent) colors.sentenceHighlight else colors.card)
                            .clickable {
                                onSelectHeading(heading)
                                onDismiss()
                            }
                            .padding(start = 12.dp + startPad, end = 12.dp, top = 12.dp, bottom = 12.dp)
                            .testTag("contents_item_${heading.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = heading.title,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isCurrent) colors.accent else colors.mainText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "${heading.pageNumber + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isCurrent) colors.accent else colors.softText
                        )
                    }
                }
            }
        }
    }
}

/**
 * Screen 6: Voice and speed sheet (Voice grouped by language with Play Sample, Speed, Pitch, Pause length, Sleep timer).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceAndSpeedSheet(
    settings: UserSettings,
    playbackState: PlaybackUiState,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onPauseLengthChange: (PauseLength) -> Unit,
    onVoiceSelect: (String) -> Unit,
    onPlaySample: (String) -> Unit,
    onSleepTimerSelect: (SleepTimerOption) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPagetalkColors.current
    val groupedVoices = playbackState.availableVoices.groupBy { it.languageGroup }

    PagetalkBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = stringResource(R.string.voice_and_speed),
                style = MaterialTheme.typography.titleLarge,
                color = colors.mainText
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Speed (0.5x to 3.0x in 0.1 steps with stepper + slider)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("Speed", modifier = Modifier.padding(bottom = 0.dp))
                val speedText = if ((settings.speechSpeed * 10f) % 1f == 0f) {
                    String.format("%.1fx", settings.speechSpeed)
                } else {
                    String.format("%.2fx", settings.speechSpeed)
                }
                Text(
                    text = speedText,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        val next = ((settings.speechSpeed - 0.1f) * 10f).roundToInt() / 10f
                        onSpeedChange(next.coerceIn(0.5f, 3.0f))
                    },
                    enabled = settings.speechSpeed > 0.51f,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("voice_speed_decrease")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Slower",
                        tint = if (settings.speechSpeed > 0.51f) colors.mainText else colors.line
                    )
                }
                Slider(
                    value = settings.speechSpeed,
                    onValueChange = { raw ->
                        val stepped = (raw * 10f).roundToInt() / 10f
                        onSpeedChange(stepped.coerceIn(0.5f, 3.0f))
                    },
                    valueRange = 0.5f..3.0f,
                    steps = 24,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.line
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = "Reading speed, ${String.format("%.1f", settings.speechSpeed)} times"
                        }
                        .testTag("voice_speed_slider")
                )
                IconButton(
                    onClick = {
                        val next = ((settings.speechSpeed + 0.1f) * 10f).roundToInt() / 10f
                        onSpeedChange(next.coerceIn(0.5f, 3.0f))
                    },
                    enabled = settings.speechSpeed < 2.99f,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("voice_speed_increase")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Faster",
                        tint = if (settings.speechSpeed < 2.99f) colors.mainText else colors.line
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Pitch (0.7 to 1.3)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("Tone", modifier = Modifier.padding(bottom = 0.dp))
                Text(
                    text = String.format("%.1f", settings.speechPitch),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent
                )
            }
            Slider(
                value = settings.speechPitch,
                onValueChange = { raw ->
                    val stepped = (raw * 10f).roundToInt() / 10f
                    onPitchChange(stepped.coerceIn(0.7f, 1.3f))
                },
                valueRange = 0.7f..1.3f,
                steps = 5,
                colors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.line
                ),
                modifier = Modifier
                    .semantics {
                        contentDescription = "Voice tone, ${String.format("%.1f", settings.speechPitch)}"
                    }
                    .testTag("voice_pitch_slider")
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Pause length between paragraphs
            SectionLabel("Pause between paragraphs")
            CalmSegmentedSwitch(
                options = PauseLength.entries.map { it to it.label },
                selected = settings.pauseLength,
                onSelect = onPauseLengthChange,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Sleep timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel(stringResource(R.string.sleep_timer_title), modifier = Modifier.padding(bottom = 0.dp))
                playbackState.sleepTimerRemainingSeconds?.let { secs ->
                    Text(
                        text = formatDuration(secs),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SleepTimerOption.entries.forEach { option ->
                    val selected = playbackState.sleepTimerOption == option
                    FilterChip(
                        selected = selected,
                        onClick = { onSleepTimerSelect(option) },
                        label = { Text(option.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.accent,
                            selectedLabelColor = colors.onAccent,
                            containerColor = colors.elevatedCard,
                            labelColor = colors.mainText
                        ),
                        border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
                        modifier = Modifier.testTag("sleep_chip_${option.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Offline Voices grouped by language
            SectionLabel("Offline voices")
            if (groupedVoices.isEmpty()) {
                Text(
                    text = "Using your phone's built-in voice.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.softText,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                groupedVoices.forEach { (groupName, voices) ->
                    Text(
                        text = groupName,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.softText,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.background,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            voices.forEachIndexed { idx, voice ->
                                val isSelected = voice.id == playbackState.activeVoiceId ||
                                    voice.id == settings.selectedVoiceId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clickable { onVoiceSelect(voice.id) }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = voice.displayName,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (isSelected) colors.accent else colors.mainText,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected voice",
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    IconButton(
                                        onClick = { onPlaySample(voice.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VolumeUp,
                                            contentDescription = "Play sample of ${voice.displayName}",
                                            tint = colors.softText
                                        )
                                    }
                                }
                                if (idx < voices.lastIndex) {
                                    HorizontalDivider(color = colors.line)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 7: Skip choices sheet (used in Settings and inside Reader's "Settings for this PDF").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkipChoicesSheet(
    title: String,
    choices: SkipChoices,
    userSkippedCount: Int,
    onChoicesChange: (SkipChoices) -> Unit,
    onBringBackSkippedLines: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val colors = LocalPagetalkColors.current

    PagetalkBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.mainText
            )
            Spacer(modifier = Modifier.height(12.dp))

            CalmSwitchRow(
                title = stringResource(R.string.skip_headers_footers),
                checked = choices.skipHeadersFooters,
                onCheckedChange = { onChoicesChange(choices.copy(skipHeadersFooters = it)) },
                testTag = "skip_headers_footers_switch"
            )
            HorizontalDivider(color = colors.line)

            CalmSwitchRow(
                title = stringResource(R.string.skip_page_numbers),
                checked = choices.skipPageNumbers,
                onCheckedChange = { onChoicesChange(choices.copy(skipPageNumbers = it)) },
                testTag = "skip_page_numbers_switch"
            )
            HorizontalDivider(color = colors.line)

            CalmSwitchRow(
                title = stringResource(R.string.skip_footnotes),
                checked = choices.skipFootnotes,
                onCheckedChange = { onChoicesChange(choices.copy(skipFootnotes = it)) },
                testTag = "skip_footnotes_switch"
            )
            HorizontalDivider(color = colors.line)

            CalmSwitchRow(
                title = stringResource(R.string.skip_tables),
                checked = choices.skipTables,
                onCheckedChange = { onChoicesChange(choices.copy(skipTables = it)) },
                testTag = "skip_tables_switch"
            )
            HorizontalDivider(color = colors.line)

            CalmSwitchRow(
                title = stringResource(R.string.read_web_links_in_full),
                checked = choices.readWebLinksInFull,
                onCheckedChange = { onChoicesChange(choices.copy(readWebLinksInFull = it)) },
                testTag = "read_web_links_switch"
            )
            HorizontalDivider(color = colors.line)

            CalmSwitchRow(
                title = stringResource(R.string.say_when_picture),
                checked = choices.sayPictureNotice,
                onCheckedChange = { onChoicesChange(choices.copy(sayPictureNotice = it)) },
                testTag = "say_picture_switch"
            )

            if (onBringBackSkippedLines != null && userSkippedCount > 0) {
                Spacer(modifier = Modifier.height(16.dp))
                PagetalkSecondaryButton(
                    text = stringResource(R.string.bring_back_skipped_lines),
                    icon = Icons.Rounded.Restore,
                    onClick = {
                        onBringBackSkippedLines()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "bring_back_skipped_lines_button"
                )
            }
        }
    }
}

/**
 * Screen 8: Find sheet for searching words in the current document, tapping to jump or play.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindInDocumentSheet(
    query: String,
    hits: List<SearchHit>,
    onQueryChange: (String) -> Unit,
    onJumpToSentence: (SentenceEntity, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPagetalkColors.current

    PagetalkBottomSheet(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.find_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.mainText
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search words in this PDF", color = colors.softText) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.softText)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = colors.softText)
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.background,
                unfocusedContainerColor = colors.background,
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = colors.line,
                focusedTextColor = colors.mainText,
                unfocusedTextColor = colors.mainText
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("find_document_input")
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (query.trim().length >= 2 && hits.isEmpty()) {
            FriendlyStateView(
                icon = Icons.Rounded.Search,
                message = stringResource(R.string.no_results)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(hits, key = { it.sentence.id }) { hit ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.background,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onJumpToSentence(hit.sentence, false)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Page ${hit.sentence.pageNumber + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                val highlightedSnippet = buildAnnotatedString {
                                    val preview = hit.matchPreview
                                    val q = query.trim()
                                    val matchIdx = if (q.isNotEmpty()) preview.indexOf(q, ignoreCase = true) else -1
                                    if (matchIdx >= 0) {
                                        append(preview.substring(0, matchIdx))
                                        withStyle(
                                            SpanStyle(
                                                background = colors.sentenceHighlight,
                                                color = colors.accent,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        ) {
                                            append(preview.substring(matchIdx, (matchIdx + q.length).coerceAtMost(preview.length)))
                                        }
                                        append(preview.substring((matchIdx + q.length).coerceAtMost(preview.length)))
                                    } else {
                                        append(preview)
                                    }
                                }
                                Text(
                                    text = highlightedSnippet,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.mainText,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = {
                                    onJumpToSentence(hit.sentence, true)
                                    onDismiss()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Listen from here",
                                    tint = colors.accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Rule 14 & Bookmarks: Long-press sentence sheet with Approved Wording:
 * "Skip lines like this", "Read this again", "Add bookmark".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SentenceLongPressSheet(
    sentence: SentenceEntity,
    onSkipLinesLikeThis: () -> Unit,
    onReadThisAgain: () -> Unit,
    onAddBookmark: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPagetalkColors.current

    PagetalkBottomSheet(onDismiss = onDismiss) {
        Text(
            text = sentence.text,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.softText,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(14.dp))

        SentenceActionRow(
            icon = Icons.Rounded.VisibilityOff,
            label = stringResource(R.string.skip_lines_like_this),
            onClick = {
                onSkipLinesLikeThis()
                onDismiss()
            },
            testTag = "long_press_skip_lines"
        )
        HorizontalDivider(color = colors.line)
        SentenceActionRow(
            icon = Icons.Rounded.Replay,
            label = stringResource(R.string.read_this_again),
            onClick = {
                onReadThisAgain()
                onDismiss()
            },
            testTag = "long_press_read_again"
        )
        HorizontalDivider(color = colors.line)
        SentenceActionRow(
            icon = Icons.Rounded.BookmarkAdd,
            label = stringResource(R.string.add_bookmark),
            onClick = {
                onAddBookmark()
                onDismiss()
            },
            testTag = "long_press_add_bookmark"
        )
    }
}

@Composable
private fun SentenceActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalPagetalkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick)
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.mainText
        )
    }
}

/**
 * In-Reader Reading Appearance bottom sheet for instant font family (Literata/Poppins),
 * text size (15-32 sp), and theme (Night/Paper/Sepia) adjustments while reading.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingAppearanceSheet(
    settings: UserSettings,
    onFontChange: (ReadingFont) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onThemeChange: (AppTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPagetalkColors.current

    PagetalkBottomSheet(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.reading_font_and_size),
            style = MaterialTheme.typography.titleLarge,
            color = colors.mainText
        )
        Spacer(modifier = Modifier.height(16.dp))

        SectionLabel("Font")
        CalmSegmentedSwitch(
            options = listOf(
                ReadingFont.LITERATA to "Literata",
                ReadingFont.POPPINS to "Poppins"
            ),
            selected = settings.readingFont,
            onSelect = onFontChange,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("Text size", modifier = Modifier.padding(bottom = 0.dp))
            Text(
                text = "${settings.readingFontSizeSp.roundToInt()} pt",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onFontSizeChange((settings.readingFontSizeSp - 1f).coerceIn(15f, 32f)) },
                enabled = settings.readingFontSizeSp > 15f,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("reader_font_size_decrease")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Smaller text",
                    tint = if (settings.readingFontSizeSp > 15f) colors.mainText else colors.line
                )
            }
            Slider(
                value = settings.readingFontSizeSp,
                onValueChange = { onFontSizeChange(it.roundToInt().toFloat()) },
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
                    .testTag("reader_font_size_slider")
            )
            IconButton(
                onClick = { onFontSizeChange((settings.readingFontSizeSp + 1f).coerceIn(15f, 32f)) },
                enabled = settings.readingFontSizeSp < 32f,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("reader_font_size_increase")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Larger text",
                    tint = if (settings.readingFontSizeSp < 32f) colors.mainText else colors.line
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        SectionLabel(stringResource(R.string.theme_title))
        CalmSegmentedSwitch(
            options = listOf(
                AppTheme.NIGHT to stringResource(R.string.theme_night),
                AppTheme.PAPER to stringResource(R.string.theme_paper),
                AppTheme.SEPIA to stringResource(R.string.theme_sepia)
            ),
            selected = settings.theme,
            onSelect = onThemeChange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
