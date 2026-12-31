import com.acegears.drifter.core.common.mp3.Mp3Encoder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * For tools/check-mp3.sh: reads raw 16-bit little-endian sound and writes it as an MP3 file with
 * Drifter's encoder, so that an independent decoder can be asked what it makes of the file.
 * Arguments: input.raw output.mp3 sampleRate channels kbps [weighing]. Not part of the app.
 */
fun main(args: Array<String>) {
    val raw = File(args[0]).readBytes()
    val sampleRate = args[2].toInt()
    val channels = args[3].toInt()
    val samples = ShortArray(raw.size / 2)
    ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
    val encoder = Mp3Encoder(sampleRate, channels, args[4].toInt(), if (args.size > 5) args[5].toFloat() else 0f)
    val started = System.nanoTime()
    File(args[1]).outputStream().buffered().use { out ->
        val frames = samples.size / channels
        var done = 0
        val piece = ShortArray(4096 * channels)
        while (done < frames) {
            val now = minOf(4096, frames - done)
            System.arraycopy(samples, done * channels, piece, 0, now * channels)
            encoder.encode(piece, now) { bytes, count -> out.write(bytes, 0, count) }
            done += now
        }
        encoder.finish { bytes, count -> out.write(bytes, 0, count) }
    }
    val seconds = (System.nanoTime() - started) / 1e9
    println("encoded %.1f s of sound in %.2f s".format(samples.size / channels / sampleRate.toDouble(), seconds))
}
