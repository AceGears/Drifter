import com.acegears.drifter.core.common.Mp4Details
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
 * Arguments: a folder, and in it in.flac (any FLAC file), which is given the details as tagged.flac,
 * and last.m4a and first.m4a (M4A files with their index behind and ahead of the sound), which are
 * given them as tagged-last.m4a and tagged-first.m4a, and then also told where their sound begins
 * and ends (trimmed-last.m4a and trimmed-first.m4a).
 */
fun main(args: Array<String>) {
    val folder = File(args[0])
    val tags = SoundTags("Morning song", "Ana Café", "夜の歌")
    val rate = 44_100
    val pcm = ShortArray(rate * 2) { (8_000 * sin(2 * PI * 440 * (it / 2) / rate)).toInt().toShort() }

    // Three tags: other letters (a tag of version 2.4 in UTF-8), plain letters (version 2.3, a byte a letter),
    // and a title long enough that its length takes more than one of the seven-bit bytes.
    val mp3s = listOf(
        "tagged.mp3" to tags,
        "tagged-plain.mp3" to SoundTags("Morning song", "Ana", "First"),
        "tagged-long.mp3" to SoundTags(title = "歌".repeat(SoundTagWriter.MAX_LENGTH)),
    )
    for ((name, said) in mp3s) {
        File(folder, name).outputStream().use { out ->
            out.write(SoundTagWriter.id3(said))
            val encoder = Mp3Encoder(rate, 2, 128)
            encoder.encode(pcm, rate) { bytes, count -> out.write(bytes, 0, count) }
            encoder.finish { bytes, count -> out.write(bytes, 0, count) }
        }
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

    for (name in listOf("last", "first")) {
        val m4a = File(folder, "$name.m4a").readBytes()
        val top = Mp4Details.boxes(m4a, 0, m4a.size) ?: error("$name.m4a is not a row of boxes")
        val plan = Mp4Details.plan(top) ?: error("$name.m4a has no one index")
        check(plan.soundFollows == (name == "first")) { "$name.m4a: its index is not where its name says (${top.map { it.kind }})" }
        val from = plan.index.at.toInt()
        val to = (plan.index.at + plan.index.size).toInt()
        val index = Mp4Details.index(m4a.copyOfRange(from, to), tags, plan.soundFollows) ?: error("$name.m4a's index could not be given its details")
        File(folder, "tagged-$name.m4a").outputStream().use { out ->
            out.write(m4a, 0, from)
            out.write(index)
            out.write(m4a, to, m4a.size - to)
        }
        // The same file told where its sound begins and ends: 2048 frames in, for half a second.
        val trimmed = Mp4Details.trimmed(index, 2_048, 22_050, 44_100, plan.soundFollows) ?: error("$name.m4a's index could not be given its edits")
        File(folder, "trimmed-$name.m4a").outputStream().use { out ->
            out.write(m4a, 0, from)
            out.write(trimmed)
            out.write(m4a, to, m4a.size - to)
        }
    }
}
