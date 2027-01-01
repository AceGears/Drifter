package com.acegears.drifter.media.export

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioExportSettings
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.testing.TestMedia
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What this Android's own reader makes of the title, artist and album in a sound file, for words in
 * several alphabets. Android 8.0 was seen to garble an album in Japanese beside an artist with an
 * accent in an MP3 that ffprobe and Android 9 to 17 read rightly; this asks every version the
 * same of more words, in the form Drifter writes (an ID3 tag of version 2.3, two bytes a letter)
 * and in one it does not write (version 2.4, UTF-8), before anything is changed.
 */
@RunWith(AndroidJUnit4::class)
class SoundDetailsReadTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rate = 44_100
    private val channels = 2
    private val frames = rate / 2
    private val pcm = PcmStore(context)
    private lateinit var source: File

    private val words = listOf(
        "mixed" to SoundTags("Morning song", "Ana Café", "夜の歌"),
        "western" to SoundTags("Déjà vu", "Édith Piaf", "Café del Mar"),
        "one-word" to SoundTags("Björk", "", ""),
        "japanese" to SoundTags("夜の歌", "夜", "歌"),
        "cyrillic" to SoundTags("Песня", "Иван", "Утро"),
        "two-latin" to SoundTags("José", "Łódź", "Plain"),
    )

    @Before
    fun makeTheSource() = runBlocking {
        pcm.clear()
        source = TestMedia.scratch(context, "details-tone.wav")
        TestMedia.writeWav(source, TestMedia.toneSamples(frames, rate, channels), rate, channels)
        when (val result = pcm.open(Uri.fromFile(source).toString())) {
            is DecodeResult.Ok -> Unit
            is DecodeResult.Failed -> throw AssertionError("decode failed: ${result.message}")
        }
    }

    private fun project(format: AudioFormat, tags: SoundTags) = Project(
        id = "details-test",
        name = "Details",
        kind = ProjectKind.AUDIO,
        createdAtMs = 0,
        updatedAtMs = 0,
        clips = listOf(Clip("source", Uri.fromFile(source).toString(), "details-tone.wav", 500, 0, 500)),
        audio = AudioExportSettings(bitrateKbps = 192, format = format, tags = tags),
        audioEdit = AudioEditor.initial(rate, channels, frames.toLong()),
    )

    @Test
    fun whatThisAndroidReadsFromAFilesDetails() = runBlocking {
        val plain = TestMedia.scratch(context, "details-plain.mp3")
        val made = AudioEditExporter(pcm).run(project(AudioFormat.MP3, SoundTags()), plain) {}
        assertTrue("MP3 export: $made", made is ExportOutcome.Done)
        val sound = plain.readBytes()
        assertEquals("a file without details begins with its sound", 0xFF.toByte(), sound[0])

        val said = mutableListOf<String>()
        for ((name, tags) in words) {
            val written = TestMedia.scratch(context, "details-$name-23.mp3")
            written.writeBytes(SoundTagWriter.id3(tags) + sound)
            val other = TestMedia.scratch(context, "details-$name-24.mp3")
            other.writeBytes(id3v24(tags) + sound)
            val flac = TestMedia.scratch(context, "details-$name.flac")
            val outcome = AudioEditExporter(pcm).run(project(AudioFormat.FLAC, tags), flac) {}
            val fromFlac = if (outcome is ExportOutcome.Done) read(flac, tags) else "not made ($outcome)"
            said += "$name: 2.3 ${read(written, tags)}; 2.4 ${read(other, tags)}; flac $fromFlac"
        }
        TestMedia.writeReport(context, "details-as-android-reads-them.txt", said.joinToString("\n"))
        // Not a judgement: the line is the finding, and a skipped test's reason is in every job's log.
        assumeTrue("DETAILS READ " + said.joinToString(" | "), false)
    }

    /**
     * How this Android's own writer lays an M4A file out, and whether details put into the file's
     * index afterwards (as iTunes has them) are read and leave the sound as it was. Drifter writes
     * no details into M4A files: this is asked before that is designed.
     */
    @Test
    fun howThisAndroidLaysOutAnM4aFileAndWhetherDetailsPutInAreRead() = runBlocking {
        val plain = TestMedia.scratch(context, "details-plain.m4a")
        val made = AudioEditExporter(pcm).run(project(AudioFormat.M4A, SoundTags()), plain) {}
        assertTrue("M4A export: $made", made is ExportOutcome.Done)
        val bytes = plain.readBytes()
        val top = boxes(bytes, 0, bytes.size)
        val index = top.firstOrNull { it.kind == "moov" }
        val inside = index?.let { boxes(bytes, it.at + 8, it.at + it.size) }.orEmpty()
        var said = "M4A LAYOUT " + top.joinToString(" ") { "${it.kind}:${it.size}" } +
            " / index holds " + inside.joinToString(" ") { "${it.kind}:${it.size}" }

        if (index != null && top.last() === index) {
            val tags = words.first().second
            val kept = ByteArrayOutputStream()
            for (part in inside) if (part.kind != "udta") kept.write(bytes, part.at, part.size)
            val details = m4aDetails(tags)
            val tagged = TestMedia.scratch(context, "details-tagged.m4a")
            tagged.writeBytes(
                bytes.copyOfRange(0, index.at) + box("moov", kept.toByteArray() + details),
            )
            val problem = ExportCheck.problem(tagged, expectPicture = false)
            val before = pcm.open(Uri.fromFile(plain).toString())
            val after = pcm.open(Uri.fromFile(tagged).toString())
            val sound = if (before is DecodeResult.Ok && after is DecodeResult.Ok) {
                val a = ShortArray((before.audio.frames * before.audio.channels).toInt())
                val b = ShortArray((after.audio.frames * after.audio.channels).toInt())
                before.audio.openSource().use { it.read(0, before.audio.frames.toInt(), a) }
                after.audio.openSource().use { it.read(0, after.audio.frames.toInt(), b) }
                if (a.contentEquals(b)) "sound the same (${before.audio.frames} frames)" else "SOUND DIFFERS"
            } else {
                "not decoded ($before, $after)"
            }
            said += " / with details: read ${read(tagged, tags)}; check ${problem ?: "ok"}; $sound"
        } else {
            said += " / the index is not last: nothing put in"
        }
        TestMedia.writeReport(context, "m4a-layout.txt", said)
        assumeTrue(said, false)
    }

    private class Box(val kind: String, val at: Int, val size: Int)

    /** The boxes between two places of an MP4 file; it stops at one whose stated size cannot be. */
    private fun boxes(bytes: ByteArray, from: Int, to: Int): List<Box> {
        val found = mutableListOf<Box>()
        var at = from
        while (at + 8 <= to) {
            val stated = number(bytes, at)
            val size = if (stated == 0L) (to - at).toLong() else stated
            // A size of one means a length of eight bytes follows; no file here is that large.
            if (size < 8 || at + size > to) {
                found += Box(String(bytes, at + 4, 4, Charsets.ISO_8859_1) + "?", at, (to - at))
                break
            }
            found += Box(String(bytes, at + 4, 4, Charsets.ISO_8859_1), at, size.toInt())
            at += size.toInt()
        }
        return found
    }

    private fun number(bytes: ByteArray, at: Int): Long =
        (0 until 4).fold(0L) { sum, i -> (sum shl 8) or (bytes[at + i].toLong() and 0xFF) }

    private fun box(kind: String, payload: ByteArray): ByteArray {
        val size = payload.size + 8
        return ByteArray(4) { (size shr (8 * (3 - it))).toByte() } + kind.toByteArray(Charsets.ISO_8859_1) + payload
    }

    /** A title, artist and album as iTunes keeps them in an MP4 file's index. Drifter does not write this yet. */
    private fun m4aDetails(tags: SoundTags): ByteArray {
        val list = ByteArrayOutputStream()
        for ((kind, text) in listOf("\u00A9nam" to tags.title, "\u00A9ART" to tags.artist, "\u00A9alb" to tags.album)) {
            if (text.isEmpty()) continue
            // Kind of value 1: UTF-8 text; then four bytes for a language, none.
            list.write(box(kind, box("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + text.toByteArray(Charsets.UTF_8))))
        }
        val handler = box(
            "hdlr",
            ByteArray(8) + "mdirappl".toByteArray(Charsets.ISO_8859_1) + ByteArray(9),
        )
        return box("udta", box("meta", ByteArray(4) + handler + box("ilst", list.toByteArray())))
    }

    /** "ok", or for each of title, artist and album what came back instead, letter by letter as numbers. */
    private fun read(file: File, tags: SoundTags): String {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(file.path)
            val got = listOf(
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
            )
            val want = listOf(tags.title, tags.artist, tags.album)
            if (got.indices.all { same(got[it], want[it]) }) {
                "ok"
            } else {
                got.indices.joinToString(" ") { "${"TAL"[it]}=${if (same(got[it], want[it])) "ok" else codes(got[it])}" }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            "not read (${e.javaClass.simpleName})"
        } finally {
            reader.release()
        }
    }

    private fun same(got: String?, want: String) = if (want.isEmpty()) got.isNullOrEmpty() else got == want

    private fun codes(text: String?): String =
        text?.map { "%04X".format(it.code) }?.joinToString(",", "[", "]") ?: "nothing"

    /** The same details as an ID3 tag of version 2.4 with UTF-8 text. Drifter does not write this form. */
    private fun id3v24(tags: SoundTags): ByteArray {
        val body = ByteArrayOutputStream()
        for ((id, text) in listOf("TIT2" to tags.title, "TPE1" to tags.artist, "TALB" to tags.album)) {
            if (text.isEmpty()) continue
            val data = byteArrayOf(3) + text.toByteArray(Charsets.UTF_8)
            body.write(id.toByteArray(Charsets.US_ASCII))
            body.write(syncsafe(data.size))
            body.write(byteArrayOf(0, 0))
            body.write(data)
        }
        return "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(4, 0, 0) + syncsafe(body.size()) + body.toByteArray()
    }

    private fun syncsafe(value: Int) = ByteArray(4) { ((value shr (7 * (3 - it))) and 0x7F).toByte() }
}
