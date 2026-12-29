package com.acegears.drifter.media.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.acegears.drifter.core.common.EmbeddedLyrics
import com.acegears.drifter.core.common.NowPlayingSnapshot
import com.acegears.drifter.core.common.QueueSnapshot
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.model.RepeatMode
import com.acegears.drifter.media.library.LyricsRepository
import com.acegears.drifter.media.library.MusicRepository
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns the one ExoPlayer and its media session. Everything else (the UI, widgets, the
 * notification, Bluetooth and headset buttons, Android Auto) controls playback through the
 * session, so there is a single source of truth for what is playing.
 */
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var repository: MusicRepository
    @Inject lateinit var preferences: UserPreferencesRepository
    @Inject lateinit var queueStore: QueueStore
    @Inject lateinit var audioEffects: AudioEffectsController
    @Inject lateinit var lyrics: LyricsRepository
    @Inject lateinit var nowPlaying: NowPlayingStore
    @Inject lateinit var visualizerTap: VisualizerTap

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null

    /** False until the saved queue has been put back; nothing is saved before that. */
    private var restored = false
    private var startedTrackId = -1L
    private var consecutiveErrors = 0
    private var periodicSave: Job? = null
    private val browser by lazy { LibraryBrowser(repository) }

    /** The last folder of tracks a media browser listed; see onSetMediaItems. */
    private var lastTrackParent: String? = null

    override fun onCreate() {
        super.onCreate()
        // The effects processor sits in front of ExoPlayer's own speed and pitch processing.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf<AudioProcessor>(EffectsAudioProcessor(audioEffects, visualizerTap)))
                .build()
        }
        player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(playerListener)

        // Controllers reach the player through a wrapper that keeps "play next" true under shuffle.
        val builder = MediaLibrarySession.Builder(this, ShuffleAwarePlayer(player), sessionCallback)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            builder.setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    launch,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }
        session = builder.build()

        val notifications = DefaultMediaNotificationProvider.Builder(this).build()
        notifications.setSmallIcon(R.drawable.ic_stat_drifter)
        setMediaNotificationProvider(notifications)

        scope.launch { restoreState() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing when the app is swiped away mid-song; stop if nothing is playing.
        if (!player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        nowPlaying.publish(nowPlaying.snapshot.value?.paused())
        saveQueue()
        periodicSave?.cancel()
        session?.release()
        session = null
        player.removeListener(playerListener)
        player.release()
        scope.cancel()
        super.onDestroy()
    }

    // State restore and save

    private suspend fun restoreState() {
        val prefs = preferences.preferences.first()
        player.shuffleModeEnabled = prefs.shuffle
        player.repeatMode = prefs.repeatMode.toPlayer()
        player.playbackParameters = PlaybackParameters(prefs.playbackSpeed, prefs.playbackPitch)
        val saved = queueStore.restore()
        // A controller may have started something while the queue was loading; that wins.
        if (saved != null && player.mediaItemCount == 0) {
            // Deliberately not prepared: restoring must not start playback or post a notification.
            player.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs)
        }
        restored = true
        publishNowPlaying()
    }

    /** Tells widgets and anything else outside the player what is playing now. */
    private fun publishNowPlaying() {
        val item = player.currentMediaItem
        if (item == null) {
            nowPlaying.publish(null)
            return
        }
        val metadata = item.mediaMetadata
        val reported = player.duration
        nowPlaying.publish(
            NowPlayingSnapshot(
                trackId = item.trackId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                album = metadata.albumTitle?.toString().orEmpty(),
                artworkUri = metadata.artworkUri?.toString().orEmpty(),
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0),
                durationMs = if (reported != C.TIME_UNSET && reported > 0) reported else item.knownDurationMs,
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode.toModel(),
            ),
        )
    }

    private fun saveQueue() {
        if (!restored) return
        val count = player.mediaItemCount
        if (count == 0) {
            queueStore.save(null)
            return
        }
        val ids = ArrayList<Long>(count)
        for (index in 0 until count) ids += player.getMediaItemAt(index).trackId
        queueStore.save(
            QueueSnapshot(
                ids = ids,
                index = player.currentMediaItemIndex.coerceIn(0, count - 1),
                positionMs = player.currentPosition.coerceAtLeast(0),
            ),
        )
    }

    private fun markStartedIfNeeded() {
        val id = player.currentMediaItem?.trackId ?: return
        if (id < 0 || id == startedTrackId) return
        startedTrackId = id
        scope.launch { repository.recordPlayStarted(id) }
    }

    private val playerListener = object : Player.Listener {

        override fun onEvents(player: Player, events: Player.Events) {
            val worthShowing = events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_METADATA_CHANGED,
            )
            if (worthShowing && restored) publishNowPlaying()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val finished = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (finished && startedTrackId >= 0) {
                val completedId = startedTrackId
                scope.launch { repository.recordPlayCompleted(completedId) }
            }
            startedTrackId = -1
            if (player.isPlaying) markStartedIfNeeded()
            saveQueue()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            periodicSave?.cancel()
            if (isPlaying) {
                markStartedIfNeeded()
                periodicSave = scope.launch {
                    while (isActive) {
                        delay(SAVE_INTERVAL_MS)
                        saveQueue()
                        // Also moves the progress bar on widgets, every ten seconds while playing.
                        publishNowPlaying()
                    }
                }
            } else {
                saveQueue()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> consecutiveErrors = 0
                Player.STATE_ENDED -> {
                    if (startedTrackId >= 0) {
                        val completedId = startedTrackId
                        startedTrackId = -1
                        scope.launch { repository.recordPlayCompleted(completedId) }
                    }
                    saveQueue()
                }
                else -> Unit
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            // The file's own metadata becomes available here; keep any lyrics it carries.
            val id = player.currentMediaItem?.trackId ?: return
            val text = findEmbeddedLyrics(tracks) ?: return
            scope.launch { lyrics.storeEmbedded(id, text) }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveQueue()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (restored) scope.launch { preferences.setShuffle(shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (restored) scope.launch { preferences.setRepeatMode(repeatMode.toModel()) }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            // The visualizers time each moment of sound by how long a sample lasts at this speed.
            visualizerTap.speed = playbackParameters.speed
            if (restored) scope.launch { preferences.setPlaybackSpeedAndPitch(playbackParameters.speed, playbackParameters.pitch) }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Usually a file that was deleted or cannot be decoded. Move on rather than stall,
            // but give up after a few failures in a row so a broken queue cannot spin forever.
            consecutiveErrors++
            if (consecutiveErrors <= MAX_CONSECUTIVE_ERRORS && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    // Session

    private val sessionCallback = object : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val allowed = controller.packageName == packageName ||
                controller.isTrusted ||
                session.isMediaNotificationController(controller) ||
                session.isAutoCompanionController(controller) ||
                session.isAutomotiveController(controller)
            return if (allowed) super.onConnect(session, controller) else MediaSession.ConnectionResult.reject()
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future { resolve(mediaItems).toMutableList() }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val saved = queueStore.restore() ?: throw UnsupportedOperationException("No saved queue")
            MediaSession.MediaItemsWithStartPosition(
                saved.tracks.map { it.toMediaItem() },
                saved.index,
                saved.positionMs,
            )
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            // A browser such as Android Auto asks to play one track by id. Queue the rest of
            // the list it was picked from, so that next and previous do something.
            val single = mediaItems.singleOrNull()
            val parent = lastTrackParent
            val fromBrowser = single != null && single.localConfiguration == null && single.requestMetadata.mediaUri == null
            if (fromBrowser && parent != null) {
                val siblings = browser.tracksOf(parent)
                val index = siblings?.indexOfFirst { it.id.toString() == single.mediaId } ?: -1
                if (siblings != null && index >= 0) {
                    return@future MediaSession.MediaItemsWithStartPosition(siblings.map { it.toMediaItem() }, index, C.TIME_UNSET)
                }
            }
            val resolved = resolve(mediaItems)
            val index = if (startIndex == C.INDEX_UNSET) startIndex else startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
            MediaSession.MediaItemsWithStartPosition(resolved, index, startPositionMs)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(this@PlaybackService.browser.root(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val all = this@PlaybackService.browser.children(parentId)
            if (all == null) {
                LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            } else {
                if (all.firstOrNull()?.mediaMetadata?.isPlayable == true) lastTrackParent = parentId
                val size = pageSize.coerceAtLeast(1)
                val from = (page.coerceAtLeast(0).toLong() * size).coerceAtMost(all.size.toLong()).toInt()
                val to = (from + size).coerceAtMost(all.size)
                LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            val item = this@PlaybackService.browser.item(mediaId)
            if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
    }

    /** Gives controller-supplied items their playable URI back. Unknown ids are dropped. */
    private suspend fun resolve(items: List<MediaItem>): List<MediaItem> {
        val lookups = items
            .filter { it.localConfiguration == null && it.requestMetadata.mediaUri == null }
            .mapNotNull { it.mediaId.toLongOrNull() }
        val byId = if (lookups.isEmpty()) emptyMap() else repository.tracksByIds(lookups).associateBy { it.id }
        return items.mapNotNull { item ->
            val requested = item.requestMetadata.mediaUri
            when {
                item.localConfiguration != null -> item
                requested != null -> item.buildUpon().setUri(requested).build()
                else -> byId[item.mediaId.toLongOrNull()]?.toMediaItem()
            }
        }
    }

    private companion object {
        const val SAVE_INTERVAL_MS = 10_000L
        const val MAX_CONSECUTIVE_ERRORS = 5
    }
}

private val LYRICS_COMMENT_KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS")

/** Lyrics carried in the file's tags (ID3 USLT, Vorbis comments, MP4 lyrics atom), if any. */
internal fun findEmbeddedLyrics(tracks: Tracks): String? {
    for (group in tracks.groups) {
        for (trackIndex in 0 until group.length) {
            val metadata = group.getTrackFormat(trackIndex).metadata ?: continue
            for (entryIndex in 0 until metadata.length()) {
                val found = when (val entry = metadata.get(entryIndex)) {
                    is VorbisComment -> entry.value.takeIf { entry.key.uppercase() in LYRICS_COMMENT_KEYS }
                    is TextInformationFrame -> entry.values.firstOrNull().takeIf { entry.id == "USLT" }
                    is BinaryFrame -> if (entry.id == "USLT") EmbeddedLyrics.parseUslt(entry.data) else null
                    else -> null
                }
                if (!found.isNullOrBlank()) return found
            }
        }
    }
    return null
}

internal fun RepeatMode.toPlayer(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
}

internal fun Int.toModel(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    else -> RepeatMode.OFF
}
