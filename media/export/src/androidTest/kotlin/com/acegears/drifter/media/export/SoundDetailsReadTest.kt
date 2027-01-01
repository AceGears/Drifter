package com.acegears.drifter.media.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.AudioEditor
import com.acegears.drifter.core.common.AudioExportSettings
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Mp4Details
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.common.SoundCovers
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.testing.TestMedia
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What this Android's own reader makes of the title, artist and album in the sound files Drifter
 * writes, for words in several alphabets. It is the reader the phone's media library and other
 * players go by, and it guesses: a valid MP3 tag of the older kind with two bytes a letter came
 * back wrong from every Android from 8.0 to 17 for "Björk" alone (this test's first form asked
 * each version). So the words here are the ones that went wrong, and more.
 */
@RunWith(AndroidJUnit4::class)
class SoundDetailsReadTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rate = 44_100
    private val channels = 2
    private val pcm = PcmStore(context)

    private val words = listOf(
        "mixed" to SoundTags("Morning song", "Ana Café", "夜の歌"),
        "western" to SoundTags("Déjà vu", "Édith Piaf", "Café del Mar"),
        "one-word" to SoundTags("Björk", "", ""),
        "japanese" to SoundTags("夜の歌", "夜", "歌"),
        "cyrillic" to SoundTags("Песня", "Иван", "Утро"),
        "two-latin" to SoundTags("José", "Łódź", "Plain"),
        // As long as a detail can be, which in an MP3's tag takes a length of more than one byte.
        "long" to SoundTagWriter.tidy(SoundTags("Déjà vu 夜の歌 Łódź Песня ".repeat(8), "Plain", "")),
    )

    @Before
    fun clear() {
        runBlocking { pcm.clear() }
    }

    /** A tone of [seconds] as a sound file, decoded, and a Music Editor project of the whole of it. */
    private suspend fun project(name: String, seconds: Double, format: AudioFormat, tags: SoundTags): Project {
        val frames = (rate * seconds).toInt()
        val source = TestMedia.scratch(context, "details-$name.wav")
        TestMedia.writeWav(source, TestMedia.toneSamples(frames, rate, channels), rate, channels)
        val uri = Uri.fromFile(source).toString()
        when (val result = pcm.open(uri)) {
            is DecodeResult.Ok -> Unit
            is DecodeResult.Failed -> throw AssertionError("decode failed: ${result.message}")
        }
        val length = (seconds * 1000).toLong()
        return Project(
            id = "details-test",
            name = "Details",
            kind = ProjectKind.AUDIO,
            createdAtMs = 0,
            updatedAtMs = 0,
            clips = listOf(Clip("source", uri, source.name, length, 0, length)),
            audio = AudioExportSettings(bitrateKbps = 192, format = format, tags = tags),
            audioEdit = AudioEditor.initial(rate, channels, frames.toLong()),
        )
    }

    @Test
    fun androidReadsTheDetailsOfAnMp3AnM4aAndAFlacFileInEveryAlphabet() = runBlocking {
        // Every file is looked at before anything is said, so that one run says all of it.
        val misread = mutableListOf<String>()
        for ((name, tags) in words) {
            for (format in listOf(AudioFormat.MP3, AudioFormat.M4A, AudioFormat.FLAC)) {
                val file = TestMedia.scratch(context, "details-$name.${format.extension}")
                val outcome = AudioEditExporter(pcm).run(project("short", 0.5, format, tags), file) {}
                assertTrue("$name as $format: $outcome", outcome is ExportOutcome.Done)
                val read = read(file, tags)
                if (read != "ok") misread += "$name as $format: $read"
            }
        }
        assertTrue(misread.joinToString(" | "), misread.isEmpty())
    }

    /** A picture as a phone would make it: a JPEG from Android's own encoder. */
    private fun jpeg(width: Int, height: Int): ByteArray {
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (x in 0 until width) for (y in 0 until height) picture.setPixel(x, y, Color.rgb(x * 255 / width, y * 255 / height, 90))
        val out = ByteArrayOutputStream()
        assertTrue(picture.compress(Bitmap.CompressFormat.JPEG, 90, out))
        picture.recycle()
        return out.toByteArray()
    }

    /** The picture Android's own reader finds in a file, as the bytes it was put in as; null when it finds none. */
    private fun picture(file: File): ByteArray? {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(file.path)
            reader.embeddedPicture
        } finally {
            reader.release()
        }
    }

    /**
     * A cover picture goes into an MP3, a FLAC and an M4A export and comes back from Android's
     * own reader as the very JPEG that went in, of the size Drifter read from it; the words
     * beside it are still read, and the sound is what it is without a cover. An M4A file is
     * given its cover on both of the layouts the phone's writer makes. A WAV file takes none.
     */
    @Test
    fun aCoverPictureComesBackFromEveryKindOfFileThatCarriesOne() = runBlocking {
        val jpeg = jpeg(300, 200)
        val cover = SoundCovers.of(jpeg)
        assertNotNull("Android's own JPEG was not taken for a cover", cover)
        assertEquals(300 to 200, cover!!.width to cover.height)
        val tags = words[0].second
        // Every file is looked at before anything is said, so that one run says all of it.
        val wrong = mutableListOf<String>()
        fun look(what: String, file: File) {
            ExportCheck.problem(file, expectPicture = false)?.let { wrong += "$what: $it" }
            val found = picture(file)
            when {
                found == null -> wrong += "$what: Android finds no picture in it"
                !found.contentEquals(jpeg) -> wrong += "$what: Android gives a picture of ${found.size} bytes, not the ${jpeg.size} that went in"
                else -> BitmapFactory.decodeByteArray(found, 0, found.size).let { seen ->
                    if (seen == null || seen.width != 300 || seen.height != 200) wrong += "$what: the picture is ${seen?.width} by ${seen?.height}"
                }
            }
            val read = read(file, tags)
            if (read != "ok") wrong += "$what: $read"
        }

        // MP3 and FLAC give the same sound whenever they are made: with a cover and without are compared.
        for (format in listOf(AudioFormat.MP3, AudioFormat.FLAC)) {
            val plain = TestMedia.scratch(context, "cover-plain.${format.extension}")
            val covered = TestMedia.scratch(context, "cover.${format.extension}")
            assertTrue(AudioEditExporter(pcm).run(project("short", 0.5, format, tags), plain) {} is ExportOutcome.Done)
            val outcome = AudioEditExporter(pcm).run(project("short", 0.5, format, tags), covered, cover) {}
            assertTrue("$format with a cover: $outcome", outcome is ExportOutcome.Done && outcome.note.isEmpty())
            look("$format", covered)
            if (!sound(plain).contentEquals(sound(covered))) wrong += "$format: the sound is not what it is without a cover"
        }

        // M4A through the export, and then by itself on both layouts, where the very same sound is there before and after.
        val exported = TestMedia.scratch(context, "cover.m4a")
        val outcome = AudioEditExporter(pcm).run(project("short", 0.5, AudioFormat.M4A, tags), exported, cover) {}
        assertTrue("M4A with a cover: $outcome", outcome is ExportOutcome.Done && outcome.note.isEmpty())
        look("M4A", exported)
        for ((name, seconds) in listOf("short" to 0.5, "long" to 30.0)) {
            val file = TestMedia.scratch(context, "cover-$name.m4a")
            assertTrue(AudioEditExporter(pcm).run(project(name, seconds, AudioFormat.M4A, SoundTags()), file) {} is ExportOutcome.Done)
            val before = sound(file)
            val lengthBefore = length(file)
            assertTrue("the $name M4A file was left as it was", M4aDetails.write(file, tags, cover))
            look("M4A, $name", file)
            if (!before.contentEquals(sound(file))) wrong += "M4A, $name: the sound changed"
            if (lengthBefore != length(file)) wrong += "M4A, $name: length $lengthBefore became ${length(file)}"
            // A cover alone, in the place of the words and the cover: the picture is still the one.
            assertTrue(M4aDetails.write(file, SoundTags(), cover))
            if (picture(file)?.contentEquals(jpeg) != true) wrong += "M4A, $name: a cover without words did not come back"
        }

        // A WAV file has no place for a picture: the export is done all the same, without a note, and the sound is the sound.
        val plainWav = TestMedia.scratch(context, "cover-plain.wav")
        val wav = TestMedia.scratch(context, "cover.wav")
        assertTrue(AudioEditExporter(pcm).run(project("short", 0.5, AudioFormat.WAV, tags), plainWav) {} is ExportOutcome.Done)
        val wavOutcome = AudioEditExporter(pcm).run(project("short", 0.5, AudioFormat.WAV, tags), wav, cover) {}
        assertTrue("WAV with a cover: $wavOutcome", wavOutcome is ExportOutcome.Done && wavOutcome.note.isEmpty())
        if (!plainWav.readBytes().contentEquals(wav.readBytes())) wrong += "WAV: the file is not what it is without a cover"

        assertTrue(wrong.joinToString(" | "), wrong.isEmpty())
    }

    /**
     * Details put into an M4A file after the phone's writer has finished it: a short file, whose
     * index that writer leaves ahead of the sound, and a longer one, whose index it leaves behind.
     * This is what an M4A export does last; here it is done by itself, twice over, on both layouts.
     */
    @Test
    fun detailsPutIntoAnM4aFileAreReadAndTheSoundIsWhatItWas() = runBlocking {
        val first = words[0].second
        val second = words[5].second
        val layouts = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        for ((name, seconds) in listOf("short" to 0.5, "long" to 30.0)) {
            val file = TestMedia.scratch(context, "details-$name.m4a")
            val outcome = AudioEditExporter(pcm).run(project(name, seconds, AudioFormat.M4A, SoundTags()), file) {}
            assertTrue("$name M4A export: $outcome", outcome is ExportOutcome.Done)
            val bytes = file.readBytes()
            val top = Mp4Details.boxes(bytes, 0, bytes.size)
            val plan = top?.let { Mp4Details.plan(it) }
            layouts += "$name: ${top?.joinToString(" ") { "${it.kind}:${it.size}" }}"
            assertNotNull("the $name file's layout is not understood (${layouts.last()})", plan)
            val before = sound(file)
            val lengthBefore = length(file)

            // Once, then again with other words: the second takes the first's place.
            for (tags in listOf(first, second)) {
                assertTrue("the $name file was left as it was", M4aDetails.write(file, tags))
                ExportCheck.problem(file, expectPicture = false)?.let { wrong += "$name: $it" }
                val read = read(file, tags)
                if (read != "ok") wrong += "$name read: $read"
                if (!before.contentEquals(sound(file))) wrong += "$name: the sound changed"
                if (lengthBefore != length(file)) wrong += "$name: length $lengthBefore became ${length(file)}"
            }
            layouts[layouts.size - 1] += if (plan!!.soundFollows) " (index ahead of the sound)" else " (index behind the sound)"
        }
        assertTrue("$wrong; $layouts", wrong.isEmpty())
        // Both ways of putting them in were gone: one moves the sound and renames its places, one adds at the end.
        assertTrue("$layouts", layouts.any { "ahead" in it } && layouts.any { "behind" in it })
    }

    @Test
    fun aFileThatIsNotUnderstoodIsLeftAsItIs() = runBlocking {
        val tags = words[0].second
        val whole = TestMedia.scratch(context, "details-whole.m4a")
        val outcome = AudioEditExporter(pcm).run(project("short", 0.5, AudioFormat.M4A, SoundTags()), whole) {}
        assertTrue("M4A export: $outcome", outcome is ExportOutcome.Done)
        val bytes = whole.readBytes()
        val odd = listOf(
            // Cut off inside its last box, not boxes at all, and with its index twice.
            "cut" to bytes.copyOf(bytes.size - 5),
            "other" to ByteArray(4_000) { (it * 7).toByte() },
            "twice" to bytes + Mp4Details.boxes(bytes, 0, bytes.size)!!.first { it.kind == "moov" }.let { bytes.copyOfRange(it.at.toInt(), (it.at + it.size).toInt()) },
        )
        for ((name, content) in odd) {
            val file = TestMedia.scratch(context, "details-$name.m4a")
            file.writeBytes(content)
            assertTrue("$name: details were put in", !M4aDetails.write(file, tags))
            assertTrue("$name: the file changed", content.contentEquals(file.readBytes()))
            assertTrue("$name: something was left beside it", file.parentFile!!.list()!!.none { it.startsWith(file.name) && it != file.name })
        }
        // And with nothing to say, a good file is not touched at all.
        assertTrue(M4aDetails.write(whole, SoundTags()))
        assertTrue(bytes.contentEquals(whole.readBytes()))
    }

    /** A file's sound as Android's decoder gives it. */
    private suspend fun sound(file: File): ShortArray {
        pcm.clear()
        val audio = when (val result = pcm.open(Uri.fromFile(file).toString())) {
            is DecodeResult.Ok -> result.audio
            is DecodeResult.Failed -> throw AssertionError("${file.name} was not decoded: ${result.message}")
        }
        val samples = ShortArray((audio.frames * audio.channels).toInt())
        audio.openSource().use { it.read(0, audio.frames.toInt(), samples) }
        return samples
    }

    /** How long Android's reader says a file is. */
    private fun length(file: File): String? {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(file.path)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
        } finally {
            reader.release()
        }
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
}
