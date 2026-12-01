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
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.db.HeadingEntity
import com.example.data.db.SentenceEntity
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
    companion object {
        private const val TAG = "PagetalkVoice"
        private const val LOOKAHEAD_AHEAD_COUNT = 2
        private const val MIN_SAVE_INTERVAL_MS = 3000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    // Single TextToSpeech instance for the entire app process, created once.
    private var tts: TextToSpeech? = null
    private var ttsInitialized = false
    private var offlineVoicesRaw: List<Voice> = emptyList()
    private var activeSentences: List<SentenceEntity> = emptyList()
    private var activeHeadings: List<HeadingEntity> = emptyList()
    private var activeSkipChoices: SkipChoices = SkipChoices()
    private var detectedLanguageTag: String? = null
    private var currentSettings: UserSettings = UserSettings()
    private var hasAppliedInitialSettings: Boolean = false

    // Strict playback session counter & active utterance tracking
    private var playbackCounter: Long = 0L
    private var queuedUpToVisibleIndex: Int = -1
    private val queuedOrderIndices = mutableSetOf<Int>()
    private var currentlySpeakingUtteranceId: String? = null
    private var currentlySpeakingOrderIndex: Int = -1

    private var volumeScale: Float = 1.0f
    private var sleepFadeOriginalStreamVolume: Int? = null
    private var pausedByTransientFocusLoss: Boolean = false
    private var noisyReceiverRegistered: Boolean = false
    private var progressSaveJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null

    // Quiet save throttling state (never exposed to UI or observers)
    private var lastSavedDocId: Long = -1L
    private var lastSavedPage: Int = -1
    private var lastSavedOrderIndex: Int = -1
    private var lastSavedElapsedMs: Long = 0L

    private var serviceStateListener: (() -> Unit)? = null

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                Log.d(TAG, "AudioFocus: AUDIOFOCUS_LOSS -> pause")
                pausedByTransientFocusLoss = false
                pauseInternal(abandonFocus = true, requester = "AudioFocus.loss")
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (_state.value.isPlaying) {
                    Log.d(TAG, "AudioFocus: transient loss ($change) -> pause keeping focus listener")
                    pausedByTransientFocusLoss = true
                    pauseInternal(abandonFocus = false, requester = "AudioFocus.transientLoss")
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (pausedByTransientFocusLoss && !_state.value.isPlaying) {
                    Log.d(TAG, "AudioFocus: AUDIOFOCUS_GAIN after transient pause -> resume")
                    pausedByTransientFocusLoss = false
                    play(requester = "AudioFocus.gainResume")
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
                    Log.d(TAG, "Hardware: ACTION_AUDIO_BECOMING_NOISY -> pause")
                    pause(requester = "Hardware.becomingNoisy")
                }
            }
        }
    }

    init {
        initTtsOnce()
    }

    fun setServiceStateListener(listener: (() -> Unit)?) {
        serviceStateListener = listener
    }

    fun refreshVoices() {
        if (tts == null) {
            initTtsOnce()
        } else {
            loadOfflineVoices(applyProsodyIfIdle = !_state.value.isPlaying)
        }
    }

    private fun initTtsOnce() {
        if (tts != null) return
        Log.d(TAG, "Creating single TextToSpeech instance")
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsInitialized = true
                tts?.setAudioAttributes(audioAttributes)
                tts?.setOnUtteranceProgressListener(utteranceListener)
                Log.d(TAG, "TextToSpeech initialized successfully")
                loadOfflineVoices(applyProsodyIfIdle = true)
                _state.update { it.copy(ttsReady = true) }
            } else {
                ttsInitialized = false
                Log.w(TAG, "TextToSpeech initialization failed with status=$status")
                _state.update { it.copy(ttsReady = false, hasOfflineVoices = false) }
            }
        }
    }

    private fun loadOfflineVoices(applyProsodyIfIdle: Boolean) {
        val engine = tts ?: return
        val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val offline = allVoices.filter { voice ->
            !voice.isNetworkConnectionRequired &&
                !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }.sortedWith(
            compareBy<Voice> { it.locale.displayName }.thenBy { it.name }
        )

        offlineVoicesRaw = offline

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
        if (applyProsodyIfIdle) {
            applyVoiceAndProsody()
        }
    }

    fun clearVoiceDroppedNotice() {
        _state.update { it.copy(voiceDroppedNotice = null) }
    }

    fun clearNeedsVoiceInstall() {
        _state.update { it.copy(needsVoiceInstall = false) }
    }

    fun applySettings(settings: UserSettings) {
        val isInitial = !hasAppliedInitialSettings
        hasAppliedInitialSettings = true

        val voiceChanged = !isInitial && currentSettings.selectedVoiceId != settings.selectedVoiceId
        val speedOrPitchChanged = !isInitial && (
            currentSettings.speechSpeed != settings.speechSpeed ||
                currentSettings.speechPitch != settings.speechPitch
            )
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

        if (!_state.value.isPlaying || voiceChanged || speedOrPitchChanged) {
            applyVoiceAndProsody()
        }

        // Only restart active speech when the user explicitly changed speed, pitch, or voice.
        if ((voiceChanged || speedOrPitchChanged) && _state.value.isPlaying) {
            Log.d(TAG, "applySettings: user changed voice/speed/pitch while playing -> restarting current sentence")
            restartFromCurrentSentence(requester = "Settings.prosodyChanged")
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
        val currentlyPlayingSameDoc = isSameDoc && _state.value.isPlaying

        if (!isSameDoc && _state.value.isPlaying) {
            Log.d(TAG, "loadDocument: switching doc $documentId while previous doc was playing -> pausing previous")
            pause(requester = "LoadDocument.switchDoc")
        }

        activeSentences = sentences
        activeHeadings = headings
        activeSkipChoices = skipChoices
        detectedLanguageTag = detectedLanguage

        val targetVisibleIdx = if (currentlyPlayingSameDoc) {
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

        Log.d(
            TAG,
            "loadDocument(docId=$documentId, sameDoc=$isSameDoc, playingSame=$currentlyPlayingSameDoc, " +
                "sentences=${sentences.size}, targetIdx=$targetVisibleIdx, orderIdx=${current?.orderIndex ?: 0})"
        )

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

        if (currentlyPlayingSameDoc) {
            // Remap queued index safely without interrupting active speech
            remapQueuePointerForUpdatedList(targetVisibleIdx)
            enqueueLookahead(playbackCounter, anchorIndex = targetVisibleIdx, requester = "LoadDocument.topUp")
        } else if (!isSameDoc) {
            applyVoiceAndProsody()
        }
        notifyServiceStateChanged()
    }

    /**
     * Called ONLY when the document's readable sentences, headings, or skip rules actually change
     * (never on position saves). Never stops or restarts TTS if the currently spoken sentence is still valid.
     */
    fun updateActiveSentences(
        sentences: List<SentenceEntity>,
        headings: List<HeadingEntity>,
        skipChoices: SkipChoices
    ) {
        val wasPlaying = _state.value.isPlaying
        val currentOrder = _state.value.currentSentenceOrderIndex
        val prevSentence = activeSentences.firstOrNull { it.orderIndex == currentOrder }
        val prevSpoken = prevSentence?.let { spokenTextFor(it, activeSkipChoices) }

        activeSentences = sentences
        activeHeadings = headings
        activeSkipChoices = skipChoices

        val exactMatchIdx = sentences.indexOfFirst { it.orderIndex == currentOrder }
        val newIdx = if (exactMatchIdx >= 0) {
            exactMatchIdx
        } else {
            sentences.indexOfFirst { it.orderIndex > currentOrder }
                .takeIf { it >= 0 }
                ?: sentences.lastIndex.coerceAtLeast(0)
        }
        val newCurrent = sentences.getOrNull(newIdx)
        val newSpoken = newCurrent?.let { spokenTextFor(it, skipChoices) }
        val currentSentenceStillIntact =
            exactMatchIdx >= 0 && prevSpoken != null && prevSpoken == newSpoken

        val heading = newCurrent?.let { SentenceFilter.resolveHeadingForSentence(headings, it.orderIndex) }.orEmpty()

        _state.update {
            it.copy(
                currentHeading = heading,
                currentVisibleIndex = newIdx,
                currentSentenceOrderIndex = newCurrent?.orderIndex ?: 0,
                currentPageNumber = newCurrent?.pageNumber ?: it.currentPageNumber,
                totalVisibleSentences = sentences.size
            )
        }

        if (wasPlaying) {
            if (sentences.isEmpty()) {
                Log.d(TAG, "updateActiveSentences: readable list became empty -> pause")
                pause(requester = "UpdateSentences.empty")
            } else if (currentSentenceStillIntact) {
                // Current sentence is unchanged (e.g. background prep appended more pages or later lines changed).
                // Keep speaking smoothly with ZERO interruption; just remap queue pointer and top up if needed.
                Log.d(
                    TAG,
                    "updateActiveSentences: current sentence orderIdx=$currentOrder intact " +
                        "(total=${sentences.size}) -> continuing without restart"
                )
                remapQueuePointerForUpdatedList(newIdx)
                enqueueLookahead(playbackCounter, anchorIndex = newIdx, requester = "UpdateSentences.topUp")
            } else {
                // The currently spoken sentence itself was skipped/hidden or its spoken link mode changed.
                Log.d(
                    TAG,
                    "updateActiveSentences: current sentence orderIdx=$currentOrder changed/removed -> " +
                        "moving cleanly to orderIdx=${newCurrent?.orderIndex}"
                )
                restartFromCurrentSentence(requester = "UpdateSentences.currentRemovedOrChanged")
            }
        }
        notifyServiceStateChanged()
    }

    private fun remapQueuePointerForUpdatedList(currentVisibleIdx: Int) {
        val maxQueuedOrder = queuedOrderIndices.maxOrNull()
        queuedUpToVisibleIndex = if (maxQueuedOrder != null) {
            activeSentences.indexOfLast { it.orderIndex <= maxQueuedOrder }
                .coerceAtLeast(currentVisibleIdx)
        } else {
            currentVisibleIdx
        }
    }

    fun play(requester: String = "User.play") {
        if (activeSentences.isEmpty()) {
            Log.d(TAG, "Ignored play($requester): activeSentences is empty")
            return
        }
        if (tts == null || !ttsInitialized) {
            Log.w(TAG, "Ignored play($requester): TextToSpeech not ready")
            return
        }

        // Strict guard against duplicate play commands while already playing
        if (_state.value.isPlaying) {
            Log.d(
                TAG,
                "Ignored play($requester): already playing counter=$playbackCounter " +
                    "orderIdx=${_state.value.currentSentenceOrderIndex}"
            )
            return
        }

        if (offlineVoicesRaw.isEmpty()) {
            loadOfflineVoices(applyProsodyIfIdle = true)
        }
        if (!_state.value.hasOfflineVoices) {
            Log.w(TAG, "play($requester): no offline voices available")
            _state.update { it.copy(needsVoiceInstall = true) }
            return
        }

        val focusResult = audioManager.requestAudioFocus(audioFocusRequest)
        if (focusResult != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            Log.w(TAG, "play($requester): audio focus request denied ($focusResult)")
            return
        }

        Log.d(
            TAG,
            "play($requester): starting from visibleIdx=${_state.value.currentVisibleIndex} " +
                "orderIdx=${_state.value.currentSentenceOrderIndex}"
        )

        pausedByTransientFocusLoss = false
        restoreStreamVolumeAfterFade()
        registerNoisyReceiver()
        volumeScale = 1.0f
        applyVoiceAndProsody()

        // Mark playing BEFORE connecting Media3 so MediaSessionService enters foreground cleanly
        _state.update { it.copy(isPlaying = true, needsVoiceInstall = false) }
        ensureMediaSessionConnected()
        restartFromCurrentSentence(requester = requester)
        startPeriodicProgressSaving()
        notifyServiceStateChanged()
    }

    fun pause(requester: String = "User.pause") {
        pausedByTransientFocusLoss = false
        pauseInternal(abandonFocus = true, requester = requester)
    }

    private fun pauseInternal(abandonFocus: Boolean, requester: String) {
        val wasPlaying = _state.value.isPlaying
        playbackCounter++
        queuedOrderIndices.clear()
        queuedUpToVisibleIndex = -1
        currentlySpeakingUtteranceId = null
        currentlySpeakingOrderIndex = -1

        Log.d(
            TAG,
            "pause($requester, abandonFocus=$abandonFocus, wasPlaying=$wasPlaying) -> counter=$playbackCounter, tts.stop()"
        )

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
        persistCurrentPosition(force = true)
        notifyServiceStateChanged()
    }

    fun togglePlayPause(requester: String = "User.togglePlayPause") {
        if (_state.value.isPlaying) {
            pause(requester = requester)
        } else {
            play(requester = requester)
        }
    }

    fun nextSentence(requester: String = "User.nextSentence") {
        if (activeSentences.isEmpty()) return
        val nextIdx = (_state.value.currentVisibleIndex + 1).coerceAtMost(activeSentences.lastIndex)
        jumpToVisibleIndex(nextIdx, autoPlay = _state.value.isPlaying, requester = requester)
    }

    fun previousSentence(requester: String = "User.previousSentence") {
        if (activeSentences.isEmpty()) return
        val prevIdx = (_state.value.currentVisibleIndex - 1).coerceAtLeast(0)
        jumpToVisibleIndex(prevIdx, autoPlay = _state.value.isPlaying, requester = requester)
    }

    fun nextParagraph(requester: String = "User.nextParagraph") {
        if (activeSentences.isEmpty()) return
        val curIdx = _state.value.currentVisibleIndex
        val curPara = activeSentences.getOrNull(curIdx)?.paragraphIndex ?: return
        val nextIdx = activeSentences.indexOfFirst { it.paragraphIndex > curPara }
            .takeIf { it >= 0 }
            ?: activeSentences.lastIndex
        jumpToVisibleIndex(nextIdx, autoPlay = _state.value.isPlaying, requester = requester)
    }

    fun previousParagraph(requester: String = "User.previousParagraph") {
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
        jumpToVisibleIndex(targetIdx, autoPlay = _state.value.isPlaying, requester = requester)
    }

    fun jumpToOrderIndex(orderIndex: Int, autoPlay: Boolean, requester: String = "User.jumpOrder") {
        val visibleIdx = activeSentences.indexOfFirst { it.orderIndex >= orderIndex }
            .takeIf { it >= 0 }
            ?: return
        jumpToVisibleIndex(visibleIdx, autoPlay = autoPlay, requester = requester)
    }

    fun jumpToVisibleIndex(
        visibleIdx: Int,
        autoPlay: Boolean,
        requester: String = "User.jumpVisible"
    ) {
        if (activeSentences.isEmpty()) return
        val safeIdx = visibleIdx.coerceIn(0, activeSentences.lastIndex)
        val sentence = activeSentences[safeIdx]

        // Guard against duplicate play command targeting the exact sentence already being spoken
        if (autoPlay &&
            _state.value.isPlaying &&
            sentence.orderIndex == currentlySpeakingOrderIndex &&
            requester != "User.readSentenceAgain"
        ) {
            Log.d(
                TAG,
                "Ignored jumpToVisibleIndex($requester): already speaking orderIdx=${sentence.orderIndex}"
            )
            return
        }

        // Guard against no-op cursor jump while paused
        if (!autoPlay && !_state.value.isPlaying && _state.value.currentVisibleIndex == safeIdx) {
            return
        }

        val heading = SentenceFilter.resolveHeadingForSentence(activeHeadings, sentence.orderIndex)

        Log.d(
            TAG,
            "jumpToVisibleIndex($requester, visibleIdx=$safeIdx, orderIdx=${sentence.orderIndex}, " +
                "autoPlay=$autoPlay, wasPlaying=${_state.value.isPlaying})"
        )

        _state.update {
            it.copy(
                currentVisibleIndex = safeIdx,
                currentSentenceOrderIndex = sentence.orderIndex,
                currentPageNumber = sentence.pageNumber,
                currentHeading = heading,
                wordRange = WordHighlightRange(sentence.orderIndex, 0, 0)
            )
        }
        persistCurrentPosition(force = false)

        if (autoPlay) {
            if (!_state.value.isPlaying) {
                play(requester = requester)
            } else {
                restartFromCurrentSentence(requester = requester)
            }
        } else if (_state.value.isPlaying) {
            restartFromCurrentSentence(requester = requester)
        }
        notifyServiceStateChanged()
    }

    fun jumpToProgressFraction(fraction: Float, requester: String = "User.scrub") {
        if (activeSentences.isEmpty()) return
        val idx = (fraction.coerceIn(0f, 1f) * activeSentences.lastIndex).toInt()
        if (idx == _state.value.currentVisibleIndex) return
        jumpToVisibleIndex(idx, autoPlay = _state.value.isPlaying, requester = requester)
    }

    fun readCurrentAgain(requester: String = "User.readSentenceAgain") {
        jumpToVisibleIndex(_state.value.currentVisibleIndex, autoPlay = true, requester = requester)
    }

    fun playVoiceSample(voiceId: String) {
        val engine = tts ?: return
        if (_state.value.isPlaying) {
            pause(requester = "VoiceSample.pausePlayback")
        }

        val selected = offlineVoicesRaw.firstOrNull { it.name == voiceId }
        if (selected != null) {
            runCatching { engine.voice = selected }
        }
        engine.setSpeechRate(currentSettings.speechSpeed)
        engine.setPitch(currentSettings.speechPitch)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val sampleId = "sample-${++playbackCounter}"
        Log.d(TAG, "speak(sample, id=$sampleId, counter=$playbackCounter, mode=QUEUE_FLUSH, requester=VoiceSample)")
        engine.speak(
            "Pagetalk reads your PDFs calmly and clearly without internet.",
            TextToSpeech.QUEUE_FLUSH,
            params,
            sampleId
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
            return
        }

        sleepTimerJob = scope.launch {
            var remaining = minutes * 60
            while (isActive && remaining > 5) {
                _state.update { it.copy(sleepTimerRemainingSeconds = remaining) }
                delay(1000L)
                remaining--
            }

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
                    playbackCounter++
                    tts?.stop()
                    delay(120L)
                    pause(requester = "SleepTimer.expired")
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

    /**
     * Explicit flush + start from the current sentence. Called ONLY on explicit play, jump,
     * prosody/voice change, or when the currently spoken sentence itself was removed by skip controls.
     */
    private fun restartFromCurrentSentence(requester: String) {
        val engine = tts ?: return
        val newCounter = ++playbackCounter
        queuedOrderIndices.clear()
        currentlySpeakingUtteranceId = null
        currentlySpeakingOrderIndex = -1

        val currentIdx = _state.value.currentVisibleIndex.coerceIn(0, activeSentences.lastIndex.coerceAtLeast(0))
        queuedUpToVisibleIndex = currentIdx - 1

        Log.d(
            TAG,
            "restartFromCurrentSentence(requester=$requester, counter=$newCounter, startVisibleIdx=$currentIdx) -> tts.stop()"
        )
        engine.stop()
        enqueueLookahead(counter = newCounter, anchorIndex = currentIdx, requester = requester)
    }

    /**
     * Queues the current sentence (if not yet queued) plus at most LOOKAHEAD_AHEAD_COUNT (2)
     * upcoming sentences using QUEUE_ADD exclusively. Never flushes and never queues the same
     * orderIndex twice within a playback counter.
     */
    private fun enqueueLookahead(counter: Long, anchorIndex: Int, requester: String) {
        val engine = tts ?: return
        if (!_state.value.isPlaying || counter != playbackCounter) return
        if (activeSentences.isEmpty()) return

        val targetEnd = (anchorIndex + LOOKAHEAD_AHEAD_COUNT).coerceAtMost(activeSentences.lastIndex)

        while (queuedUpToVisibleIndex < targetEnd) {
            val nextIdx = queuedUpToVisibleIndex + 1
            queuedUpToVisibleIndex = nextIdx
            val sentence = activeSentences.getOrNull(nextIdx) ?: break

            // Guarantee each sentence orderIndex is spoken at most once per playback session counter
            if (!queuedOrderIndices.add(sentence.orderIndex)) {
                Log.d(
                    TAG,
                    "Skipped duplicate queue for orderIdx=${sentence.orderIndex} (counter=$counter, requester=$requester)"
                )
                continue
            }

            val prevSentence = if (nextIdx > 0) activeSentences[nextIdx - 1] else null
            if (prevSentence != null && nextIdx > anchorIndex) {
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
                        "p-$counter-${sentence.orderIndex}"
                    )
                }
            }

            val spokenText = spokenTextFor(sentence, activeSkipChoices)
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeScale)
            }
            val utteranceId = "s-$counter-${sentence.orderIndex}"
            val preview = spokenText.take(32)
            Log.d(
                TAG,
                "speak(orderIdx=${sentence.orderIndex}, visibleIdx=$nextIdx, id=$utteranceId, " +
                    "counter=$counter, mode=QUEUE_ADD, requester=$requester, text=\"$preview\")"
            )
            engine.speak(spokenText, TextToSpeech.QUEUE_ADD, params, utteranceId)
        }
    }

    private fun spokenTextFor(sentence: SentenceEntity, skipChoices: SkipChoices): String {
        return if (skipChoices.readWebLinksInFull) {
            sentence.spokenTextFullLinks
        } else {
            sentence.text
        }
    }

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val parsed = parseUtteranceId(utteranceId) ?: return
            val (counter, orderIdx) = parsed
            scope.launch {
                if (counter != playbackCounter || !_state.value.isPlaying) {
                    Log.d(
                        TAG,
                        "cb.onStart IGNORED (id=$utteranceId, counter=$counter, activeCounter=$playbackCounter, playing=${_state.value.isPlaying})"
                    )
                    return@launch
                }
                val visibleIdx = activeSentences.indexOfFirst { it.orderIndex == orderIdx }
                val sentence = activeSentences.getOrNull(visibleIdx) ?: return@launch

                currentlySpeakingUtteranceId = utteranceId
                currentlySpeakingOrderIndex = orderIdx
                Log.d(TAG, "cb.onStart ACCEPTED (id=$utteranceId, orderIdx=$orderIdx, visibleIdx=$visibleIdx, counter=$counter)")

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
                enqueueLookahead(counter = counter, anchorIndex = visibleIdx, requester = "Callback.onStart")
                notifyServiceStateChanged()
            }
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            val parsed = parseUtteranceId(utteranceId) ?: return
            val (counter, orderIdx) = parsed
            scope.launch {
                if (counter != playbackCounter ||
                    utteranceId != currentlySpeakingUtteranceId ||
                    !_state.value.isPlaying
                ) {
                    return@launch
                }
                Log.v(TAG, "cb.onRangeStart (id=$utteranceId, orderIdx=$orderIdx, range=$start..$end)")
                // Display-only update: NEVER triggers speak, stop, save, or MediaSession updates.
                _state.update {
                    it.copy(wordRange = WordHighlightRange(orderIdx, start, end))
                }
            }
        }

        override fun onDone(utteranceId: String?) {
            val parsed = parseUtteranceId(utteranceId) ?: return
            val (counter, orderIdx) = parsed
            scope.launch {
                if (counter != playbackCounter ||
                    utteranceId != currentlySpeakingUtteranceId ||
                    !_state.value.isPlaying
                ) {
                    Log.d(
                        TAG,
                        "cb.onDone IGNORED (id=$utteranceId, counter=$counter, activeCounter=$playbackCounter, " +
                            "activeId=$currentlySpeakingUtteranceId, playing=${_state.value.isPlaying})"
                    )
                    return@launch
                }

                val visibleIdx = activeSentences.indexOfFirst { it.orderIndex == orderIdx }
                Log.d(TAG, "cb.onDone ACCEPTED (id=$utteranceId, orderIdx=$orderIdx, visibleIdx=$visibleIdx, counter=$counter)")

                val nextIdx = visibleIdx + 1
                if (_state.value.sleepTimerOption == SleepTimerOption.END_OF_SECTION) {
                    val nextSentence = activeSentences.getOrNull(nextIdx)
                    if (nextSentence == null || nextSentence.isHeading) {
                        Log.d(TAG, "cb.onDone: End of section sleep timer reached -> pause")
                        _state.update {
                            it.copy(
                                sleepTimerOption = SleepTimerOption.OFF,
                                sleepTimerRemainingSeconds = null
                            )
                        }
                        pause(requester = "SleepTimer.endOfSection")
                        return@launch
                    }
                }

                if (visibleIdx < 0 || nextIdx >= activeSentences.size) {
                    Log.d(TAG, "cb.onDone: Reached end of document -> pause")
                    pause(requester = "Callback.endOfDocument")
                } else {
                    enqueueLookahead(counter = counter, anchorIndex = nextIdx, requester = "Callback.onDone")
                }
            }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            // Stopped / interrupted by us (pause, jump, flush) must NEVER advance or restart playback.
            Log.d(
                TAG,
                "cb.onStop (id=$utteranceId, interrupted=$interrupted, activeCounter=$playbackCounter) -> no-op"
            )
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            val parsed = parseUtteranceId(utteranceId)
            scope.launch {
                val isCurrent = parsed != null &&
                    parsed.first == playbackCounter &&
                    utteranceId == currentlySpeakingUtteranceId &&
                    _state.value.isPlaying
                Log.w(
                    TAG,
                    "cb.onError (id=$utteranceId, errorCode=$errorCode, isCurrent=$isCurrent, activeCounter=$playbackCounter)"
                )
                if (isCurrent) {
                    pause(requester = "Callback.onError($errorCode)")
                }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            onError(utteranceId, TextToSpeech.ERROR)
        }
    }

    private fun parseUtteranceId(id: String?): Pair<Long, Int>? {
        if (id == null || !id.startsWith("s-")) return null
        val parts = id.split("-")
        if (parts.size != 3) return null
        val counter = parts[1].toLongOrNull() ?: return null
        val orderIdx = parts[2].toIntOrNull() ?: return null
        return counter to orderIdx
    }

    private fun applyVoiceAndProsody() {
        val engine = tts ?: return
        engine.setSpeechRate(currentSettings.speechSpeed.coerceIn(0.5f, 3.0f))
        engine.setPitch(currentSettings.speechPitch.coerceIn(0.7f, 1.3f))

        val preferredId = currentSettings.selectedVoiceId.ifBlank { _state.value.activeVoiceId }
        val userChosenVoice = offlineVoicesRaw.firstOrNull { it.name == preferredId }

        val targetVoice = when {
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
                delay(MIN_SAVE_INTERVAL_MS)
                persistCurrentPosition(force = false)
            }
        }
    }

    private fun stopPeriodicProgressSaving() {
        progressSaveJob?.cancel()
        progressSaveJob = null
    }

    /**
     * Quietly persists reading/listening position at most every 3 seconds (or immediately on pause/exit).
     * Never alters playback or highlight state.
     */
    fun persistCurrentPosition(force: Boolean = true) {
        val st = _state.value
        if (st.documentId <= 0L) return

        val now = SystemClock.elapsedRealtime()
        val unchanged = st.documentId == lastSavedDocId &&
            st.currentPageNumber == lastSavedPage &&
            st.currentSentenceOrderIndex == lastSavedOrderIndex

        if (unchanged) return
        if (!force && (now - lastSavedElapsedMs) < MIN_SAVE_INTERVAL_MS) return

        lastSavedDocId = st.documentId
        lastSavedPage = st.currentPageNumber
        lastSavedOrderIndex = st.currentSentenceOrderIndex
        lastSavedElapsedMs = now

        val docId = st.documentId
        val page = st.currentPageNumber
        val orderIdx = st.currentSentenceOrderIndex
        scope.launch(Dispatchers.IO) {
            documentRepository.saveProgress(
                docId = docId,
                page = page,
                sentenceIndex = orderIdx
            )
        }
    }

    private fun notifyServiceStateChanged() {
        serviceStateListener?.invoke()
    }

    private fun ensureMediaSessionConnected() {
        if (mediaControllerFuture != null) {
            notifyServiceStateChanged()
            return
        }
        runCatching {
            val token = SessionToken(context, ComponentName(context, PagetalkMediaService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            mediaControllerFuture = future
            future.addListener(
                {
                    notifyServiceStateChanged()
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
