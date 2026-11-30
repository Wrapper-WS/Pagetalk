package com.example.audio

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.db.HeadingEntity
import com.example.data.db.SentenceEntity
import com.example.data.model.PauseLength
import com.example.data.model.SkipChoices
import com.example.data.model.SleepTimerOption
import com.example.data.model.UserSettings
import com.example.data.model.VoiceOption
import com.example.data.repository.DocumentRepository
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class SpeechPlaybackController(
    private val context: Context,
    private val documentRepository: DocumentRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var offlineVoicesRaw: List<Voice> = emptyList()
    private var activeSentences: List<SentenceEntity> = emptyList()
    private var activeHeadings: List<HeadingEntity> = emptyList()
    private var activeSkipChoices: SkipChoices = SkipChoices()
    private var detectedLanguageTag: String? = null
    private var currentSettings: UserSettings = UserSettings()

    private var queuedUpToIndex: Int = -1
    private var playbackGeneration: Long = 0L
    private var volumeScale: Float = 1.0f
    private var sleepFadeOriginalStreamVolume: Int? = null
    private var pausedByTransientFocusLoss: Boolean = false
    private var noisyReceiverRegistered: Boolean = false
    private var progressSaveJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null

    private var serviceStateListener: (() -> Unit)? = null

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                pauseInternal(abandonFocus = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (_state.value.isPlaying) {
                    pausedByTransientFocusLoss = true
                    // Keep focus listener active so Android delivers AUDIOFOCUS_GAIN when the call ends
                    pauseInternal(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    play()
                }
            }
        }
    }

    private val audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(audioAttributes)
        .setAcceptsDelayedFocusGain(false)
        .setOnAudioFocusChangeListener(focusChangeListener)
        .build()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (_state.value.isPlaying) {
                    pause()
                }
            }
        }
    }

    init {
        initTts()
    }

    fun setServiceStateListener(listener: (() -> Unit)?) {
        serviceStateListener = listener
    }

    fun refreshVoices() {
        if (tts == null) {
            initTts()
        } else {
            loadOfflineVoices()
        }
    }

    private fun initTts() {
        runCatching { tts?.shutdown() }
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setAudioAttributes(audioAttributes)
                tts?.setOnUtteranceProgressListener(utteranceListener)
                loadOfflineVoices()
                _state.update { it.copy(ttsReady = true) }
            } else {
                _state.update { it.copy(ttsReady = false, hasOfflineVoices = false) }
            }
        }
    }

    private fun loadOfflineVoices() {
        val engine = tts ?: return
        val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        // Strict offline filter: never list network-dependent or not-installed voices
        val offline = allVoices.filter { voice ->
            !voice.isNetworkConnectionRequired &&
                !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }.sortedWith(
            compareBy<Voice> { it.locale.displayName }.thenBy { it.name }
        )

        offlineVoicesRaw = offline

        // Group by friendly language display name: e.g. "English (Nigeria), voice 2"
        val counters = mutableMapOf<String, Int>()
        val options = offline.map { voice ->
            val group = buildFriendlyLanguageGroup(voice.locale)
            val idx = (counters[group] ?: 0) + 1
            counters[group] = idx
            VoiceOption(
                id = voice.name,
                displayName = "$group, voice $idx",
                languageGroup = group,
                localeTag = voice.locale.toLanguageTag()
            )
        }

        val hasOffline = options.isNotEmpty() || runCatching {
            val res = engine.isLanguageAvailable(Locale.getDefault())
            res >= TextToSpeech.LANG_AVAILABLE
        }.getOrDefault(false)

        val chosenId = currentSettings.selectedVoiceId
        var droppedNotice: String? = null
        var resolvedVoiceId = chosenId

        if (chosenId.isNotBlank() && offline.none { it.name == chosenId }) {
            if (offline.isNotEmpty()) {
                resolvedVoiceId = offline.first().name
                droppedNotice = "Your chosen voice is not available, so we switched to another one."
            }
        } else if (resolvedVoiceId.isBlank() && offline.isNotEmpty()) {
            val defaultLocale = Locale.getDefault()
            resolvedVoiceId = offline.firstOrNull {
                it.locale.language == defaultLocale.language
            }?.name ?: offline.first().name
        }

        _state.update {
            it.copy(
                hasOfflineVoices = hasOffline,
                availableVoices = options,
                activeVoiceId = resolvedVoiceId,
                voiceDroppedNotice = droppedNotice ?: it.voiceDroppedNotice
            )
        }
        applyVoiceAndProsody()
    }

    fun clearVoiceDroppedNotice() {
        _state.update { it.copy(voiceDroppedNotice = null) }
    }

    fun clearNeedsVoiceInstall() {
        _state.update { it.copy(needsVoiceInstall = false) }
    }

    fun applySettings(settings: UserSettings) {
        val voiceChanged = currentSettings.selectedVoiceId != settings.selectedVoiceId
        val speedOrPitchChanged =
            currentSettings.speechSpeed != settings.speechSpeed ||
                currentSettings.speechPitch != settings.speechPitch
        currentSettings = settings

        if (voiceChanged) {
            if (settings.selectedVoiceId.isNotBlank() &&
                offlineVoicesRaw.isNotEmpty() &&
                offlineVoicesRaw.none { it.name == settings.selectedVoiceId }
            ) {
                val fallback = offlineVoicesRaw.first().name
                _state.update {
                    it.copy(
                        activeVoiceId = fallback,
                        voiceDroppedNotice = "Your chosen voice is not available, so we switched to another one."
                    )
                }
            } else {
                _state.update { it.copy(activeVoiceId = settings.selectedVoiceId) }
            }
        }

        applyVoiceAndProsody()

        // If actively playing and user adjusted speed/pitch/voice, seamlessly restart current sentence
        if ((voiceChanged || speedOrPitchChanged) && _state.value.isPlaying) {
            restartFromCurrentSentence()
        }
    }

    fun loadDocument(
        documentId: Long,
        title: String,
        sentences: List<SentenceEntity>,
        headings: List<HeadingEntity>,
        skipChoices: SkipChoices,
        detectedLanguage: String?,
        initialOrderIndex: Int
    ) {
        val isSameDoc = _state.value.documentId == documentId
        activeSentences = sentences
        activeHeadings = headings
        activeSkipChoices = skipChoices
        detectedLanguageTag = detectedLanguage

        val targetVisibleIdx = if (isSameDoc && _state.value.isPlaying) {
            val currentOrder = _state.value.currentSentenceOrderIndex
            sentences.indexOfFirst { it.orderIndex >= currentOrder }
                .takeIf { it >= 0 }
                ?: sentences.lastIndex.coerceAtLeast(0)
        } else {
            sentences.indexOfFirst { it.orderIndex >= initialOrderIndex }
                .takeIf { it >= 0 }
                ?: 0
        }

        val current = sentences.getOrNull(targetVisibleIdx)
        val heading = current?.let { SentenceFilter.resolveHeadingForSentence(headings, it.orderIndex) }.orEmpty()

        _state.update {
            it.copy(
                documentId = documentId,
                documentTitle = title,
                currentHeading = heading,
                currentVisibleIndex = targetVisibleIdx,
                currentSentenceOrderIndex = current?.orderIndex ?: 0,
                currentPageNumber = current?.pageNumber ?: 0,
                totalVisibleSentences = sentences.size
            )
        }

        if (!isSameDoc) {
            applyVoiceAndProsody()
        }
        serviceStateListener?.invoke()
    }

    fun updateActiveSentences(
        sentences: List<SentenceEntity>,
        headings: List<HeadingEntity>,
        skipChoices: SkipChoices
    ) {
        val wasPlaying = _state.value.isPlaying
        val currentOrder = _state.value.currentSentenceOrderIndex
        activeSentences = sentences
        activeHeadings = headings
        activeSkipChoices = skipChoices

        val newIdx = sentences.indexOfFirst { it.orderIndex >= currentOrder }
            .takeIf { it >= 0 }
            ?: sentences.lastIndex.coerceAtLeast(0)
        val current = sentences.getOrNull(newIdx)
        val heading = current?.let { SentenceFilter.resolveHeadingForSentence(headings, it.orderIndex) }.orEmpty()

        _state.update {
            it.copy(
                currentHeading = heading,
                currentVisibleIndex = newIdx,
                currentSentenceOrderIndex = current?.orderIndex ?: 0,
                currentPageNumber = current?.pageNumber ?: it.currentPageNumber,
                totalVisibleSentences = sentences.size
            )
        }

        if (wasPlaying) {
            if (sentences.isEmpty()) {
                pause()
            } else {
                restartFromCurrentSentence()
            }
        }
        serviceStateListener?.invoke()
    }

    fun play() {
        if (activeSentences.isEmpty()) return
        if (tts == null) return

        // Re-check offline voice availability right before playback
        loadOfflineVoices()
        if (!_state.value.hasOfflineVoices) {
            _state.update { it.copy(needsVoiceInstall = true) }
            return
        }

        val focusResult = audioManager.requestAudioFocus(audioFocusRequest)
        if (focusResult != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return

        pausedByTransientFocusLoss = false
        restoreStreamVolumeAfterFade()
        registerNoisyReceiver()
        volumeScale = 1.0f
        applyVoiceAndProsody()

        // Mark playing BEFORE connecting/notifying Media3 so MediaSessionService enters foreground cleanly
        _state.update { it.copy(isPlaying = true, needsVoiceInstall = false) }
        ensureMediaSessionConnected()
        restartFromCurrentSentence()
        startPeriodicProgressSaving()
        serviceStateListener?.invoke()
    }

    fun pause() {
        pausedByTransientFocusLoss = false
        pauseInternal(abandonFocus = true)
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        playbackGeneration++
        tts?.stop()
        if (abandonFocus) {
            abandonAudioFocus()
        }
        unregisterNoisyReceiver()
        stopPeriodicProgressSaving()
        volumeScale = 1.0f
        restoreStreamVolumeAfterFade()

        _state.update {
            it.copy(
                isPlaying = false,
                wordRange = WordHighlightRange()
            )
        }
        persistCurrentPosition()
        serviceStateListener?.invoke()
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun nextSentence() {
        if (activeSentences.isEmpty()) return
        val nextIdx = (_state.value.currentVisibleIndex + 1).coerceAtMost(activeSentences.lastIndex)
        jumpToVisibleIndex(nextIdx, autoPlay = _state.value.isPlaying)
    }

    fun previousSentence() {
        if (activeSentences.isEmpty()) return
        val prevIdx = (_state.value.currentVisibleIndex - 1).coerceAtLeast(0)
        jumpToVisibleIndex(prevIdx, autoPlay = _state.value.isPlaying)
    }

    fun nextParagraph() {
        if (activeSentences.isEmpty()) return
        val curIdx = _state.value.currentVisibleIndex
        val curPara = activeSentences.getOrNull(curIdx)?.paragraphIndex ?: return
        val nextIdx = activeSentences.indexOfFirst { it.paragraphIndex > curPara }
            .takeIf { it >= 0 }
            ?: activeSentences.lastIndex
        jumpToVisibleIndex(nextIdx, autoPlay = _state.value.isPlaying)
    }

    fun previousParagraph() {
        if (activeSentences.isEmpty()) return
        val curIdx = _state.value.currentVisibleIndex
        val curPara = activeSentences.getOrNull(curIdx)?.paragraphIndex ?: return
        val startOfCurrent = activeSentences.indexOfFirst { it.paragraphIndex == curPara }
        val targetIdx = if (curIdx > startOfCurrent && startOfCurrent >= 0) {
            startOfCurrent
        } else {
            val prevPara = activeSentences.lastOrNull { it.paragraphIndex < curPara }?.paragraphIndex
            if (prevPara != null) {
                activeSentences.indexOfFirst { it.paragraphIndex == prevPara }.coerceAtLeast(0)
            } else {
                0
            }
        }
        jumpToVisibleIndex(targetIdx, autoPlay = _state.value.isPlaying)
    }

    fun jumpToOrderIndex(orderIndex: Int, autoPlay: Boolean) {
        val visibleIdx = activeSentences.indexOfFirst { it.orderIndex >= orderIndex }
            .takeIf { it >= 0 }
            ?: return
        jumpToVisibleIndex(visibleIdx, autoPlay)
    }

    fun jumpToVisibleIndex(visibleIdx: Int, autoPlay: Boolean) {
        if (activeSentences.isEmpty()) return
        val safeIdx = visibleIdx.coerceIn(0, activeSentences.lastIndex)
        val sentence = activeSentences[safeIdx]
        val heading = SentenceFilter.resolveHeadingForSentence(activeHeadings, sentence.orderIndex)

        _state.update {
            it.copy(
                currentVisibleIndex = safeIdx,
                currentSentenceOrderIndex = sentence.orderIndex,
                currentPageNumber = sentence.pageNumber,
                currentHeading = heading,
                wordRange = WordHighlightRange(sentence.orderIndex, 0, 0)
            )
        }
        persistCurrentPosition()

        if (autoPlay) {
            if (!_state.value.isPlaying) {
                play()
            } else {
                restartFromCurrentSentence()
            }
        } else if (_state.value.isPlaying) {
            restartFromCurrentSentence()
        }
        serviceStateListener?.invoke()
    }

    fun jumpToProgressFraction(fraction: Float) {
        if (activeSentences.isEmpty()) return
        val idx = (fraction.coerceIn(0f, 1f) * activeSentences.lastIndex).toInt()
        jumpToVisibleIndex(idx, autoPlay = _state.value.isPlaying)
    }

    fun readCurrentAgain() {
        jumpToVisibleIndex(_state.value.currentVisibleIndex, autoPlay = true)
    }

    fun playVoiceSample(voiceId: String) {
        val engine = tts ?: return
        val wasPlaying = _state.value.isPlaying
        if (wasPlaying) pause()

        val selected = offlineVoicesRaw.firstOrNull { it.name == voiceId }
        if (selected != null) {
            engine.voice = selected
        }
        engine.setSpeechRate(currentSettings.speechSpeed)
        engine.setPitch(currentSettings.speechPitch)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        engine.speak(
            "Pagetalk reads your PDFs calmly and clearly without internet.",
            TextToSpeech.QUEUE_FLUSH,
            params,
            "sample_${System.nanoTime()}"
        )
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        volumeScale = 1.0f
        restoreStreamVolumeAfterFade()

        _state.update {
            it.copy(
                sleepTimerOption = option,
                sleepTimerRemainingSeconds = option.minutes?.takeIf { m -> m > 0 }?.times(60)
            )
        }

        val minutes = option.minutes ?: return
        if (minutes <= 0) {
            // END_OF_SECTION is handled in onSentenceFinished when the next heading arrives
            return
        }

        sleepTimerJob = scope.launch {
            var remaining = minutes * 60
            while (isActive && remaining > 5) {
                _state.update { it.copy(sleepTimerRemainingSeconds = remaining) }
                delay(1000L)
                remaining--
            }

            // Gentle 5-second smooth fade-out (10 steps x 500ms) even mid-sentence
            if (isActive && remaining > 0) {
                val steps = remaining * 2
                val originalVol = runCatching {
                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                }.getOrNull()
                if (originalVol != null && originalVol > 0 && _state.value.isPlaying) {
                    sleepFadeOriginalStreamVolume = originalVol
                }

                for (step in steps downTo 1) {
                    if (!isActive) break
                    val displaySec = (step + 1) / 2
                    _state.update { it.copy(sleepTimerRemainingSeconds = displaySec) }
                    if (_state.value.isPlaying) {
                        val factor = (step.toFloat() / steps.toFloat()).coerceIn(0.05f, 1.0f)
                        volumeScale = factor
                        val baseVol = sleepFadeOriginalStreamVolume
                        if (baseVol != null && baseVol > 0) {
                            val targetVol = (baseVol * factor).toInt().coerceIn(0, baseVol)
                            runCatching {
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            }
                        }
                    }
                    delay(500L)
                }
            }

            if (isActive) {
                _state.update {
                    it.copy(
                        sleepTimerOption = SleepTimerOption.OFF,
                        sleepTimerRemainingSeconds = null
                    )
                }
                if (_state.value.isPlaying) {
                    // Stop TTS first, give audio buffer a brief moment to clear, then restore volume
                    playbackGeneration++
                    tts?.stop()
                    delay(120L)
                    pause()
                } else {
                    restoreStreamVolumeAfterFade()
                }
            }
        }
    }

    private fun restoreStreamVolumeAfterFade() {
        val original = sleepFadeOriginalStreamVolume ?: return
        sleepFadeOriginalStreamVolume = null
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0)
        }
    }

    fun createInstallVoiceIntent(): Intent {
        return Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
    }

    private fun restartFromCurrentSentence() {
        val engine = tts ?: return
        playbackGeneration++
        engine.stop()
        val currentIdx = _state.value.currentVisibleIndex
        queuedUpToIndex = currentIdx - 1
        enqueueLookahead(playbackGeneration, anchorIndex = currentIdx)
    }

    private fun enqueueLookahead(gen: Long, anchorIndex: Int) {
        val engine = tts ?: return
        if (!_state.value.isPlaying || gen != playbackGeneration) return
        val lookaheadWindow = 3
        val targetEnd = (anchorIndex + lookaheadWindow - 1).coerceAtMost(activeSentences.lastIndex)

        while (queuedUpToIndex < targetEnd) {
            val nextIdx = queuedUpToIndex + 1
            val sentence = activeSentences[nextIdx]
            val prevSentence = if (nextIdx > 0) activeSentences[nextIdx - 1] else null

            // Add short natural pause before headings or between paragraphs
            if (prevSentence != null) {
                val pauseMs = when {
                    sentence.isHeading -> 450L
                    prevSentence.isHeading -> 350L
                    sentence.paragraphIndex != prevSentence.paragraphIndex -> currentSettings.pauseLength.millis
                    else -> 0L
                }
                if (pauseMs > 0L) {
                    engine.playSilentUtterance(
                        pauseMs,
                        TextToSpeech.QUEUE_ADD,
                        "pause_${gen}_$nextIdx"
                    )
                }
            }

            val spokenText = if (activeSkipChoices.readWebLinksInFull) {
                sentence.spokenTextFullLinks
            } else {
                sentence.text
            }

            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeScale)
            }
            val utteranceId = "s_${gen}_${nextIdx}_${sentence.orderIndex}"
            engine.speak(spokenText, TextToSpeech.QUEUE_ADD, params, utteranceId)
            queuedUpToIndex = nextIdx
        }
    }

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val parsed = parseUtteranceId(utteranceId) ?: return
            val (gen, visibleIdx, orderIdx) = parsed
            scope.launch {
                if (gen != playbackGeneration) return@launch
                val sentence = activeSentences.getOrNull(visibleIdx) ?: return@launch
                val heading = SentenceFilter.resolveHeadingForSentence(activeHeadings, sentence.orderIndex)
                _state.update {
                    it.copy(
                        currentVisibleIndex = visibleIdx,
                        currentSentenceOrderIndex = orderIdx,
                        currentPageNumber = sentence.pageNumber,
                        currentHeading = heading,
                        wordRange = WordHighlightRange(orderIdx, 0, 0)
                    )
                }
                enqueueLookahead(gen, anchorIndex = visibleIdx)
                serviceStateListener?.invoke()
            }
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            val parsed = parseUtteranceId(utteranceId) ?: return
            val (gen, _, orderIdx) = parsed
            scope.launch {
                if (gen != playbackGeneration) return@launch
                _state.update {
                    it.copy(wordRange = WordHighlightRange(orderIdx, start, end))
                }
            }
        }

        override fun onDone(utteranceId: String?) {
            val parsed = parseUtteranceId(utteranceId) ?: return
            val (gen, visibleIdx, _) = parsed
            scope.launch {
                if (gen != playbackGeneration || !_state.value.isPlaying) return@launch

                val nextIdx = visibleIdx + 1
                // Handle "End of this section" sleep timer cleanly
                if (_state.value.sleepTimerOption == SleepTimerOption.END_OF_SECTION) {
                    val nextSentence = activeSentences.getOrNull(nextIdx)
                    if (nextSentence == null || nextSentence.isHeading) {
                        _state.update {
                            it.copy(
                                sleepTimerOption = SleepTimerOption.OFF,
                                sleepTimerRemainingSeconds = null
                            )
                        }
                        pause()
                        return@launch
                    }
                }

                if (nextIdx >= activeSentences.size) {
                    pause()
                } else {
                    enqueueLookahead(gen, anchorIndex = nextIdx)
                }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            scope.launch {
                if (_state.value.isPlaying) pause()
            }
        }
    }

    private fun parseUtteranceId(id: String?): Triple<Long, Int, Int>? {
        if (id == null || !id.startsWith("s_")) return null
        val parts = id.split("_")
        if (parts.size != 4) return null
        val gen = parts[1].toLongOrNull() ?: return null
        val visibleIdx = parts[2].toIntOrNull() ?: return null
        val orderIdx = parts[3].toIntOrNull() ?: return null
        return Triple(gen, visibleIdx, orderIdx)
    }

    private fun applyVoiceAndProsody() {
        val engine = tts ?: return
        engine.setSpeechRate(currentSettings.speechSpeed.coerceIn(0.5f, 3.0f))
        engine.setPitch(currentSettings.speechPitch.coerceIn(0.7f, 1.3f))

        val preferredId = currentSettings.selectedVoiceId.ifBlank { _state.value.activeVoiceId }
        val userChosenVoice = offlineVoicesRaw.firstOrNull { it.name == preferredId }

        val targetVoice = when {
            // If user did not explicitly pin a voice and document language is detected, prefer matching offline voice
            currentSettings.selectedVoiceId.isBlank() && !detectedLanguageTag.isNullOrBlank() -> {
                offlineVoicesRaw.firstOrNull { it.locale.language == detectedLanguageTag }
                    ?: userChosenVoice
                    ?: offlineVoicesRaw.firstOrNull()
            }
            userChosenVoice != null -> userChosenVoice
            else -> offlineVoicesRaw.firstOrNull()
        }

        if (targetVoice != null) {
            runCatching { engine.voice = targetVoice }
        }
    }

    private fun buildFriendlyLanguageGroup(locale: Locale): String {
        val lang = locale.getDisplayLanguage(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
        val country = locale.getDisplayCountry(Locale.ENGLISH)
        return if (country.isNotBlank()) "$lang ($country)" else lang
    }

    private fun startPeriodicProgressSaving() {
        progressSaveJob?.cancel()
        progressSaveJob = scope.launch {
            while (isActive && _state.value.isPlaying) {
                delay(4000L)
                persistCurrentPosition()
            }
        }
    }

    private fun stopPeriodicProgressSaving() {
        progressSaveJob?.cancel()
        progressSaveJob = null
    }

    fun persistCurrentPosition() {
        val st = _state.value
        if (st.documentId <= 0L) return
        scope.launch(Dispatchers.IO) {
            documentRepository.saveProgress(
                docId = st.documentId,
                page = st.currentPageNumber,
                sentenceIndex = st.currentSentenceOrderIndex
            )
        }
    }

    private fun ensureMediaSessionConnected() {
        if (mediaControllerFuture != null) {
            serviceStateListener?.invoke()
            return
        }
        runCatching {
            val token = SessionToken(context, ComponentName(context, PagetalkMediaService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            mediaControllerFuture = future
            future.addListener(
                {
                    serviceStateListener?.invoke()
                },
                ContextCompat.getMainExecutor(context)
            )
        }
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        ContextCompat.registerReceiver(
            context,
            becomingNoisyReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { context.unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun abandonAudioFocus() {
        runCatching { audioManager.abandonAudioFocusRequest(audioFocusRequest) }
    }
}
