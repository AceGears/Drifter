package com.acegears.drifter.media.playback

import android.content.Context
import androidx.media3.common.Metadata
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.acegears.drifter.media.dsp.ReplayGain
import com.acegears.drifter.media.dsp.TrackLoudness

/**
 * The music player's sound path: Drifter's own processor (loudness between tracks, effects,
 * the fade between tracks, the visualizers' ear) in front of ExoPlayer's speed and pitch, and
 * each track's loudness figures read from its tags on the way in.
 */
class DrifterRenderers(
    context: Context,
    private val effects: AudioEffectsController,
    private val tap: VisualizerTap,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        val processor = EffectsAudioProcessor(effects, tap)
        val sink = DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf<AudioProcessor>(processor))
            .build()
        return LoudnessTagSink(sink, processor)
    }
}

/**
 * Sits in front of the player's sink to read one thing as it goes by. Each time the sound of
 * a track is about to arrive the player tells the sink the track's format, which carries the
 * file's tags, and which track it is; the processor is told the same track again when that
 * sound reaches it, and looks its loudness up then. The sound itself is not touched here.
 */
private class LoudnessTagSink(
    sink: AudioSink,
    private val processor: EffectsAudioProcessor,
) : ForwardingAudioSink(sink) {

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        processor.noteLoudness(audioSinkConfig.mediaPeriodId?.periodUid, readLoudness(audioSinkConfig.format.metadata))
        super.configure(audioSinkConfig)
    }
}

/** The loudness figures in a file's tags: Vorbis comments (FLAC, Ogg), ID3 (MP3), MP4's free-form entries. */
internal fun readLoudness(metadata: Metadata?): TrackLoudness {
    if (metadata == null) return TrackLoudness.NONE
    val reader = ReplayGain.Reader()
    for (index in 0 until metadata.length()) {
        when (val entry = metadata.get(index)) {
            is VorbisComment -> reader.take(entry.key, entry.value)
            is TextInformationFrame -> {
                val name = entry.description
                val value = entry.values.firstOrNull()
                if (entry.id == "TXXX" && name != null && value != null) reader.take(name, value)
            }
            is InternalFrame -> reader.take(entry.description, entry.text)
        }
    }
    return reader.result()
}
