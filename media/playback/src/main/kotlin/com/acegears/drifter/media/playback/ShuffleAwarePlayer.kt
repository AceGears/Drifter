package com.acegears.drifter.media.playback

import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.acegears.drifter.core.common.ShuffleOrders
import kotlin.random.Random

/**
 * The player the media session talks to. It is the ExoPlayer, except for where tracks
 * added while shuffle is on end up in the shuffled order: ExoPlayer puts them anywhere,
 * also before the track that is playing. Here "play next" plays next, and tracks added
 * to the queue are spread over what is still to come.
 */
internal class ShuffleAwarePlayer(private val exo: ExoPlayer) : ForwardingPlayer(exo) {

    override fun addMediaItem(mediaItem: MediaItem) = adding(exo.mediaItemCount) { super.addMediaItem(mediaItem) }

    override fun addMediaItem(index: Int, mediaItem: MediaItem) = adding(index) { super.addMediaItem(index, mediaItem) }

    override fun addMediaItems(mediaItems: List<MediaItem>) = adding(exo.mediaItemCount) { super.addMediaItems(mediaItems) }

    override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) = adding(index) { super.addMediaItems(index, mediaItems) }

    private inline fun adding(index: Int, add: () -> Unit) {
        val countBefore = exo.mediaItemCount
        val currentBefore = exo.currentMediaItemIndex
        add()
        val added = exo.mediaItemCount - countBefore
        // An empty queue has no track to come after; without shuffle the queue's own order is used.
        if (added <= 0 || countBefore == 0 || !exo.shuffleModeEnabled) return
        val firstNew = index.coerceIn(0, countBefore)
        val order = shuffledOrder() ?: return
        val current = exo.currentMediaItemIndex
        val fixed = if (firstNew == currentBefore + 1) {
            ShuffleOrders.playNext(order, current, firstNew, added)
        } else {
            ShuffleOrders.queueLater(order, current, firstNew, added, Random.Default)
        }
        if (!fixed.contentEquals(order)) exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(fixed, Random.nextLong()))
    }

    /** The queue places in the order shuffle plays them, read back from the player's timeline. */
    private fun shuffledOrder(): IntArray? {
        val timeline = exo.currentTimeline
        val order = IntArray(timeline.windowCount)
        var place = timeline.getFirstWindowIndex(/* shuffleModeEnabled = */ true)
        var filled = 0
        while (place != C.INDEX_UNSET && filled < order.size) {
            order[filled++] = place
            place = timeline.getNextWindowIndex(place, Player.REPEAT_MODE_OFF, /* shuffleModeEnabled = */ true)
        }
        return if (filled == order.size && place == C.INDEX_UNSET) order else null
    }
}
