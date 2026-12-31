package com.acegears.drifter.media.export

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.acegears.drifter.core.common.AudioEdit
import com.acegears.drifter.core.common.EditOutput
import com.acegears.drifter.media.dsp.Level
import com.acegears.drifter.media.dsp.LevelMeter
import com.acegears.drifter.media.dsp.LevelTimeline
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Plays an edit as it stands, straight from the renderer, so what is heard is exactly what
 * an export would write. One instance per editor screen; call [release] when done.
 */
class EditPlayer @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    // Another app (or Drifter's own music player) taking the sound stops the preview.
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
        .build()

    private var audio: EditSound? = null
    private var edit: AudioEdit? = null
    private var worker: Thread? = null

    @Volatile private var stopRequested = false

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _position = MutableStateFlow(0L)

    /** Where the preview is, in frames of the edited sound. */
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _level = MutableStateFlow(Level.SILENT)

    /**
     * How loud what is being heard is: of the block the sound card is in, not of the one just
     * handed over, falling as a meter's bars do. Silent while nothing plays; clipping heard in
     * a preview stays said after it until the next one starts or the edit changes.
     */
    val level: StateFlow<Level> = _level.asStateFlow()

    /** Sets what is played. Changing it stops a preview that is running. */
    fun load(audio: EditSound, edit: AudioEdit) {
        pause()
        _level.value = Level.SILENT
        this.audio = audio
        this.edit = edit
        _position.value = _position.value.coerceIn(0, edit.frames)
    }

    /** Moves the playhead. A running preview stops; the caller starts it again if it should go on. */
    fun seek(frame: Long) {
        pause()
        _position.value = frame.coerceIn(0, edit?.frames ?: 0)
    }

    /**
     * Plays from the current position to [until] (the end by default). With [loopFrom] set,
     * playback returns there each time it reaches [until], until paused.
     */
    fun play(until: Long = Long.MAX_VALUE, loopFrom: Long = -1) {
        val audio = audio ?: return
        val edit = edit ?: return
        pause()
        val end = until.coerceAtMost(edit.frames)
        var start = _position.value
        if (start >= end) start = if (loopFrom >= 0) loopFrom else 0
        if (end - start <= 0) return
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        stopRequested = false
        _level.value = Level.SILENT
        _isPlaying.value = true
        worker = thread(name = "drifter-edit-preview") { playLoop(audio, edit, start, end, loopFrom) }
    }

    fun pause() {
        stopRequested = true
        worker?.let { if (it !== Thread.currentThread()) it.join(JOIN_TIMEOUT_MS) }
        worker = null
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    fun release() = pause()

    private fun playLoop(audio: EditSound, edit: AudioEdit, start: Long, end: Long, loopFrom: Long) {
        val channelMask = if (edit.channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val minBuffer = AudioTrack.getMinBufferSize(edit.sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        var opened: AudioTrack? = null
        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(edit.sampleRate)
                        .setChannelMask(channelMask)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBuffer, BLOCK_FRAMES * edit.channels * 2 * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            opened = track
            audio.openSource().use { source ->
                // What is played is the edit at its tempo and pitch, as it will be exported. The
                // playhead stays in the edit's own frames, where cutting and selecting happen.
                val speed = edit.speed
                val renderer = EditOutput(edit, source, source.under)
                val block = ShortArray(BLOCK_FRAMES * edit.channels)
                val playEnd = speed.toOutput(end)
                val playLoop = if (loopFrom >= 0) speed.toOutput(loopFrom) else -1L
                var position = speed.toOutput(start)
                var written = 0L
                val handedOver = LevelTimeline()
                var shown = Level.SILENT
                track.play()
                while (!stopRequested) {
                    if (position >= playEnd) {
                        if (playLoop < 0 || playLoop >= playEnd) break
                        position = playLoop
                    }
                    val got = renderer.render(position, minOf(BLOCK_FRAMES.toLong(), playEnd - position).toInt(), block)
                    if (got <= 0) break
                    // Blocks until the sound card has taken the samples, which paces this loop.
                    if (track.write(block, 0, got * edit.channels) < 0) break
                    position += got
                    written += got
                    // What has been handed over is ahead of what has been heard by the buffer's length.
                    val unheard = (written - track.playbackHeadPosition.toLong()).coerceIn(0, written)
                    _position.value = speed.toSource(position - unheard).coerceAtLeast(if (loopFrom >= 0) minOf(start, loopFrom) else start)
                    // The meter shows the block that is being heard; this loop comes round once a block.
                    handedOver.add(written, LevelMeter.measure(block, got, edit.channels))
                    shown = LevelMeter.settle(shown, handedOver.at(written - unheard), got * 1000L / edit.sampleRate)
                    _level.value = shown
                }
                if (!stopRequested) {
                    // Let what is still in the buffer be heard before closing.
                    track.stop()
                    Thread.sleep(TAIL_MS)
                    _position.value = if (loopFrom >= 0) loopFrom else end
                } else {
                    val unheard = (written - track.playbackHeadPosition.toLong()).coerceIn(0, written)
                    _position.value = speed.toSource(position - unheard).coerceIn(0, edit.frames)
                }
            }
        } catch (_: IllegalStateException) {
            // The sound output could not be opened or was taken away; the preview simply ends.
        } catch (_: IllegalArgumentException) {
            // A sample rate this phone's output does not accept.
        } catch (_: UnsupportedOperationException) {
            // The same, reported differently by some phones.
        } catch (_: java.io.IOException) {
            // The decoded sound was cleared from working storage while playing.
        } catch (_: InterruptedException) {
            // Asked to end while waiting for the last of the sound.
        } finally {
            try {
                opened?.pause()
                opened?.flush()
            } catch (_: IllegalStateException) {
                // Already stopped.
            }
            opened?.release()
            _level.value = Level.SILENT.copy(clipped = _level.value.clipped)
            _isPlaying.value = false
        }
    }

    private companion object {
        const val BLOCK_FRAMES = 2048
        const val JOIN_TIMEOUT_MS = 1_000L
        const val TAIL_MS = 200L
    }
}
