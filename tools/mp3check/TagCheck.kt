import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.common.Wav
import com.acegears.drifter.core.common.mp3.Mp3Encoder
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * For tools/check-mp3.sh: writes an MP3, a WAV and a FLAC file with a title, an artist and an
 * album in them, as Drifter's exports carry them, for another program to read back.
 * Arguments: a folder, and in it in.flac (any FLAC file), which is given the details as tagged.flac.
 */
fun main(args: Array<String>) {
    val folder = File(args[0])
    val tags = SoundTags("Morning song", "Ana Café", "夜の歌")
    val rate = 44_100
    val pcm = ShortArray(rate * 2) { (8_000 * sin(2 * PI * 440 * (it / 2) / rate)).toInt().toShort() }

    File(folder, "tagged.mp3").outputStream().use { out ->
        out.write(SoundTagWriter.id3(tags))
        val encoder = Mp3Encoder(rate, 2, 128)
        encoder.encode(pcm, rate) { bytes, count -> out.write(bytes, 0, count) }
        encoder.finish { bytes, count -> out.write(bytes, 0, count) }
    }

    File(folder, "tagged.wav").outputStream().use { out ->
        val details = SoundTagWriter.wavInfo(tags)
        out.write(Wav.header(rate, 2, pcm.size * 2L, details.size))
        val bytes = ByteArray(pcm.size * 2)
        for (i in pcm.indices) {
            bytes[i * 2] = pcm[i].toByte()
            bytes[i * 2 + 1] = (pcm[i].toInt() shr 8).toByte()
        }
        out.write(bytes)
        out.write(details)
    }

    val flac = File(folder, "in.flac").readBytes()
    val length = SoundTagWriter.flacOpeningLength(flac) ?: error("in.flac has no opening")
    val opening = SoundTagWriter.flacOpening(flac.copyOf(length), tags) ?: error("in.flac's opening could not be given its details")
    File(folder, "tagged.flac").outputStream().use { out ->
        out.write(opening)
        out.write(flac, length, flac.size - length)
    }
}
