package com.acegears.drifter.media.playback

import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.acegears.drifter.media.dsp.PlayFade

/**
 * A player whose sound goes down before a pause takes effect and comes up after Play, when
 * a length is set ([lengthMs], thousandths of a second; 0 is none and then this is [player]
 * as it is). The fade is the player's volume, moved on the player's own thread: the sound
 * on its way through the audio processors is heard up to a second later, so a fade made
 * there would come after the pause it belongs to.
 *
 * Only what is asked through this player fades (the screens, the widget, the notification,
 * a headset's button). What [exo] does by itself (another app takes the sound, headphones
 * are pulled out) and what is asked of [exo] directly is at once, as before.
 *
 * The volume asked for through [setVolume] is kept apart from the fade and is what
 * [getVolume] says. Whenever no fade is running the player's volume is exactly that
 * volume: a fade always ends there, also when it is cut short.
 */
class PauseFadePlayer(player: Player, private val exo: ExoPlayer, private val lengthMs: () -> Int) : ForwardingPlayer(player) {
    private class Fade(val from: Float, val to: Float, val startedAtMs: Long, val lengthMs: Int, val thenPause: Boolean)

    private val handler = Handler(exo.applicationLooper)
    private val tick = Runnable { step() }
    private var wanted = exo.volume
    private var beforeMute = 1f
    private var level = 1f
    private var fade: Fade? = null

    override fun getVolume(): Float = wanted

    override fun setVolume(volume: Float) {
        wanted = volume.coerceIn(0f, 1f)
        apply()
    }

    override fun mute() {
        if (wanted == 0f) return
        beforeMute = wanted
        setVolume(0f)
    }

    override fun unmute() {
        if (wanted == 0f) setVolume(beforeMute)
    }

    override fun play() = setPlayWhenReady(true)

    override fun pause() = setPlayWhenReady(false)

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        val length = PlayFade.tidy(lengthMs())
        val goingDown = fade?.thenPause == true
        if (!playWhenReady) {
            when {
                goingDown -> Unit
                // Nothing is heard (not started, loading, held back, or turned down to nothing): there is nothing to fade.
                !exo.isPlaying || !PlayFade.worthIt(length, wanted, level) -> {
                    settle()
                    super.setPlayWhenReady(false)
                }
                else -> start(to = 0f, length, thenPause = true)
            }
        } else {
            when {
                // Play while the sound is still going down: it comes back up from where it is and never stops.
                goingDown -> start(to = 1f, length, thenPause = false)
                // Going on in the middle of a track. A track that is only now being loaded starts at full loudness.
                length > 0 && !exo.playWhenReady && exo.playbackState == Player.STATE_READY && wanted > 0f -> {
                    handler.removeCallbacks(tick)
                    level = 0f
                    apply()
                    super.setPlayWhenReady(true)
                    start(to = 1f, length, thenPause = false)
                }
                else -> super.setPlayWhenReady(true)
            }
        }
    }

    override fun stop() {
        settle()
        super.stop()
    }

    override fun release() {
        handler.removeCallbacks(tick)
        fade = null
        super.release()
    }

    private fun start(to: Float, length: Int, thenPause: Boolean) {
        handler.removeCallbacks(tick)
        fade = Fade(level, to, SystemClock.uptimeMillis(), length, thenPause)
        step()
    }

    private fun step() {
        val running = fade ?: return
        level = PlayFade.levelAt(running.from, running.to, SystemClock.uptimeMillis() - running.startedAtMs, running.lengthMs)
        if (level != running.to) {
            apply()
            handler.postDelayed(tick, TICK_MS)
            return
        }
        fade = null
        if (running.thenPause) {
            // Silent now: the pause, and then the volume back where it belongs for whatever plays next.
            apply()
            super.setPlayWhenReady(false)
            level = 1f
        }
        apply()
    }

    /** Ends a fade where it is: no pause of its own to come, the volume as asked for. */
    private fun settle() {
        handler.removeCallbacks(tick)
        fade = null
        level = 1f
        apply()
    }

    private fun apply() {
        exo.volume = wanted * PlayFade.gain(level)
    }

    private companion object {
        const val TICK_MS = 10L
    }
}
