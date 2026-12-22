package app.sona.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand

private const val TAG = "SonaPlayback"

/** Foreground media playback service backed by ExoPlayer + a MediaSession. */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var exo: ExoPlayer? = null

    // The service is the ONLY owner of skip-on-error: it is the one component alive while music
    // plays with the app swiped away. After handling a bad file it tells connected controllers
    // (custom command), so the UI shows the right title and outcome without keeping its own
    // counter or guessing from batched player state, which has already moved on by then.
    private val skipPolicy = ErrorSkipPolicy()

    private val errorSkipListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) skipPolicy.onReady()
        }

        override fun onPlayerError(error: PlaybackException) {
            val player = exo ?: return
            // Read BEFORE seeking: this is still the item that failed.
            val title = player.currentMediaItem?.mediaMetadata?.title?.toString() ?: "unknown"
            Log.w(TAG, "Unplayable item \"$title\"", error)
            val skip = skipPolicy.onError(player.hasNextMediaItem())
            if (skip) {
                // No play(): prepare() keeps playWhenReady, so a paused player stays paused
                // and a playing queue carries on.
                player.seekToNextMediaItem()
                player.prepare()
            }
            session?.broadcastCustomCommand(
                SessionCommand(ACTION_PLAYBACK_ERROR, Bundle.EMPTY),
                Bundle().apply {
                    putString(EXTRA_FAILED_TITLE, title)
                    putBoolean(EXTRA_STOPPED, !skip)
                },
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exo = player
        player.addListener(errorSkipListener)
        // Media3 1.2.1 sets no session activity by default (checked in the library source:
        // the notification's content intent is session.getSessionActivity(), null unless set),
        // so without this a tap on the media notification opens nothing.
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val builder = MediaSession.Builder(this, SonaPlayer(player, skipPolicy))
        if (launch != null) {
            builder.setSessionActivity(
                PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        }
        session = builder.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exo
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.release()
        exo?.release()
        session = null
        exo = null
        super.onDestroy()
    }
}

/**
 * The player the session (and so the UI, the notification and headset buttons) talks to.
 * Two fixes live here so they cover every client:
 *  - Shuffle plays every song once: whenever shuffle is on and a queue is set, or shuffle is
 *    switched on, the current song is first in the shuffle order and the rest follow.
 *  - Moving to another song after an error stopped playback (player IDLE) also prepares the
 *    player, otherwise the title changes but nothing plays until Play is pressed.
 * Internal skipping by the service calls the ExoPlayer directly and so bypasses all of this.
 */
private class SonaPlayer(
    private val exo: ExoPlayer,
    private val skipPolicy: ErrorSkipPolicy,
) : ForwardingPlayer(exo) {

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        super.setMediaItems(mediaItems, startIndex, startPositionMs)
        onNewQueue()
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
        super.setMediaItems(mediaItems, resetPosition)
        onNewQueue()
    }

    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        super.setShuffleModeEnabled(shuffleModeEnabled)
        if (shuffleModeEnabled) shuffleFromCurrent()
    }

    private fun onNewQueue() {
        skipPolicy.reset() // a fresh queue gets a fresh skip budget
        if (exo.shuffleModeEnabled) shuffleFromCurrent()
    }

    private fun shuffleFromCurrent() {
        val count = exo.mediaItemCount
        if (count == 0) return
        exo.setShuffleOrder(DefaultShuffleOrder(shuffleOrderStartingAt(count, exo.currentMediaItemIndex), System.nanoTime()))
    }

    override fun seekToNext() = navigate(retrySameItem = false) { super.seekToNext() }
    override fun seekToNextMediaItem() = navigate(retrySameItem = false) { super.seekToNextMediaItem() }
    override fun seekToPrevious() = navigate(retrySameItem = false) { super.seekToPrevious() }
    override fun seekToPreviousMediaItem() = navigate(retrySameItem = false) { super.seekToPreviousMediaItem() }
    override fun seekToDefaultPosition() = navigate(retrySameItem = true) { super.seekToDefaultPosition() }
    override fun seekToDefaultPosition(mediaItemIndex: Int) = navigate(retrySameItem = true) { super.seekToDefaultPosition(mediaItemIndex) }
    override fun seekTo(positionMs: Long) = navigate(retrySameItem = true) { super.seekTo(positionMs) }
    override fun seekTo(mediaItemIndex: Int, positionMs: Long) = navigate(retrySameItem = true) { super.seekTo(mediaItemIndex, positionMs) }

    private fun navigate(retrySameItem: Boolean, seek: () -> Unit) {
        val before = exo.currentMediaItemIndex
        seek()
        val moved = exo.currentMediaItemIndex != before
        if (moved) skipPolicy.reset() // the user chose another song: fresh skip budget
        if (exo.playbackState == Player.STATE_IDLE && exo.mediaItemCount > 0 && (moved || retrySameItem)) {
            exo.prepare() // keeps playWhenReady: paused stays paused, playing resumes
        }
    }
}
