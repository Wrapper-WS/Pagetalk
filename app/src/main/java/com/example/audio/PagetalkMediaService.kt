package com.example.audio

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.PagetalkApplication
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Foreground Media3 MediaSessionService bridging Pagetalk's single SpeechPlaybackController
 * into Android's lock screen, media notification, and wired/Bluetooth headset controls.
 * State updates flow strictly one-way outward; external commands are guarded against duplicates.
 */
@OptIn(UnstableApi::class)
class PagetalkMediaService : MediaSessionService() {

    companion object {
        private const val TAG = "PagetalkVoice"
    }

    private var mediaSession: MediaSession? = null
    private var bridgePlayer: PagetalkBridgePlayer? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as PagetalkApplication
        val controller = app.playbackController

        val player = PagetalkBridgePlayer(Looper.getMainLooper(), controller)
        bridgePlayer = player

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callback = object : MediaSession.Callback {
            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent
            ): Boolean {
                val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                    Log.d(TAG, "MediaButton keyCode=${keyEvent.keyCode}")
                    when (keyEvent.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            controller.play(requester = "MediaButton.PLAY")
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            controller.pause(requester = "MediaButton.PAUSE")
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_HEADSETHOOK -> {
                            controller.togglePlayPause(requester = "MediaButton.PLAY_PAUSE")
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_NEXT,
                        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            controller.nextSentence(requester = "MediaButton.NEXT")
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                        KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            controller.previousSentence(requester = "MediaButton.PREVIOUS")
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_STOP -> {
                            controller.pause(requester = "MediaButton.STOP")
                            return true
                        }
                    }
                }
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(callback)
            .build()

        controller.setServiceStateListener {
            player.notifyExternalStateChanged()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val controller = (application as PagetalkApplication).playbackController
        if (!controller.state.value.isPlaying) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        val app = application as PagetalkApplication
        app.playbackController.setServiceStateListener(null)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        bridgePlayer = null
        super.onDestroy()
    }
}

@OptIn(UnstableApi::class)
private class PagetalkBridgePlayer(
    looper: Looper,
    private val controller: SpeechPlaybackController
) : SimpleBasePlayer(looper) {

    companion object {
        private const val TAG = "PagetalkVoice"
    }

    private val speechAudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
        .build()

    fun notifyExternalStateChanged() {
        invalidateState()
    }

    override fun getState(): State {
        val st = controller.state.value
        val hasDocument = st.documentId > 0L && st.totalVisibleSentences > 0

        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_PLAY_PAUSE)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_BACK)
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_FORWARD)
            .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_STOP)
            .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_GET_METADATA)
            .build()

        val title = st.documentTitle.ifBlank { "Pagetalk" }
        val subtitle = st.currentHeading.ifBlank {
            if (st.totalVisibleSentences > 0) "Page ${st.currentPageNumber + 1}" else "Ready to listen"
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(subtitle)
            .setAlbumTitle("Pagetalk")
            .setDisplayTitle(title)
            .setSubtitle(subtitle)
            .build()

        val totalCount = st.totalVisibleSentences.coerceAtLeast(1)
        val item = MediaItemData.Builder("pagetalk_doc_${st.documentId}")
            .setMediaItem(
                MediaItem.Builder()
                    .setMediaId("pagetalk_doc_${st.documentId}")
                    .setMediaMetadata(metadata)
                    .build()
            )
            .setMediaMetadata(metadata)
            .setDurationUs(totalCount * 4_000_000L)
            .setIsSeekable(true)
            .build()

        val builder = State.Builder()
            .setAvailableCommands(commands)
            .setAudioAttributes(speechAudioAttributes)
            .setSeekBackIncrementMs(4_000L)
            .setSeekForwardIncrementMs(4_000L)
            .setPlayWhenReady(st.isPlaying, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (hasDocument) Player.STATE_READY else Player.STATE_IDLE)
            .setPlaylist(if (hasDocument) listOf(item) else emptyList())
            .setPlaylistMetadata(metadata)
            .setContentPositionMs { st.currentVisibleIndex * 4_000L }

        if (hasDocument) {
            builder.setCurrentMediaItemIndex(0)
        }

        return builder.build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val currentlyPlaying = controller.state.value.isPlaying
        Log.d(TAG, "BridgePlayer.handleSetPlayWhenReady(requested=$playWhenReady, current=$currentlyPlaying)")
        if (playWhenReady && !currentlyPlaying) {
            controller.play(requester = "MediaSession.play")
        } else if (!playWhenReady && currentlyPlaying) {
            controller.pause(requester = "MediaSession.pause")
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int
    ): ListenableFuture<*> {
        Log.d(TAG, "BridgePlayer.handleSeek(command=$seekCommand, posMs=$positionMs)")
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_FORWARD -> controller.nextSentence(requester = "MediaSession.next")
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK -> controller.previousSentence(requester = "MediaSession.previous")
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> {
                val total = controller.state.value.totalVisibleSentences
                if (total > 1) {
                    val totalMs = total * 4_000L
                    val fraction = (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                    controller.jumpToProgressFraction(fraction, requester = "MediaSession.scrub")
                }
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        Log.d(TAG, "BridgePlayer.handleStop")
        if (controller.state.value.isPlaying) {
            controller.pause(requester = "MediaSession.stop")
        }
        return Futures.immediateVoidFuture()
    }
}
