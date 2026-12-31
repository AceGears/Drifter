package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp3ExportTest {
    private fun project(rate: Int, channels: Int, seconds: Int, audio: AudioExportSettings) = Project(
        id = "p",
        name = "Song",
        kind = ProjectKind.AUDIO,
        createdAtMs = 0,
        updatedAtMs = 0,
        clips = listOf(Clip("s", "content://media/audio/1", "song.flac", seconds * 1000L, 0, seconds * 1000L)),
        audioEdit = AudioEditor.initial(rate, channels, rate.toLong() * seconds),
        audio = audio,
    )

    @Test fun mp3IsAFileTypeOfItsOwn() {
        assertEquals("mp3", AudioFormat.MP3.extension)
        assertEquals("audio/mpeg", AudioFormat.MP3.mimeType)
        assertEquals("MP3 (plays almost anywhere)", AudioFormat.MP3.label)
        // The types a project was saved with before keep their names.
        assertEquals(listOf("M4A", "WAV", "FLAC", "MP3"), AudioFormat.entries.map { it.name })
    }

    @Test fun eachFileTypeOffersItsOwnBitRates() {
        assertEquals(ExportPlan.AUDIO_BITRATES_KBPS, ExportPlan.audioBitrates(AudioFormat.M4A))
        assertEquals(listOf(128, 160, 192, 224, 256, 320), ExportPlan.audioBitrates(AudioFormat.MP3))
        // The exact types have no rate to choose.
        assertEquals(emptyList<Int>(), ExportPlan.audioBitrates(AudioFormat.WAV))
        assertEquals(emptyList<Int>(), ExportPlan.audioBitrates(AudioFormat.FLAC))
    }

    @Test fun aRateChosenForOneTypeIsBroughtToTheNearestOfAnother() {
        assertEquals(192, ExportPlan.fitBitrate(AudioFormat.MP3, 192))
        assertEquals(128, ExportPlan.fitBitrate(AudioFormat.MP3, 96))
        assertEquals(192, ExportPlan.fitBitrate(AudioFormat.MP3, 200))
        assertEquals(320, ExportPlan.fitBitrate(AudioFormat.MP3, 512))
        // Half way between two: the higher.
        assertEquals(160, ExportPlan.fitBitrate(AudioFormat.MP3, 144))
        assertEquals(256, ExportPlan.fitBitrate(AudioFormat.M4A, 224))
        // Where there is nothing to choose the figure is left alone.
        assertEquals(77, ExportPlan.fitBitrate(AudioFormat.WAV, 77))
    }

    @Test fun anMp3IsEstimatedByItsRateAndLength() {
        val bytes = ExportPlan.estimateBytes(project(44_100, 2, 60, AudioExportSettings(192, AudioFormat.MP3)))
        // A minute at 192 kbit/s is 1.44 million bytes.
        assertTrue("$bytes", bytes in 1_400_000L..1_500_000L)
    }

    @Test fun aSoundAnMp3CannotHoldIsRefusedBeforeTheExport() {
        assertNull(ExportPlan.audioRefusal(project(44_100, 2, 10, AudioExportSettings(192, AudioFormat.MP3))))
        assertNull(ExportPlan.audioRefusal(project(48_000, 1, 10, AudioExportSettings(192, AudioFormat.MP3))))
        assertEquals(
            "MP3 files can be made from sound at 32, 44.1 or 48 kHz. This sound is at 22.05 kHz. Choose M4A, FLAC or WAV.",
            ExportPlan.audioRefusal(project(22_050, 2, 10, AudioExportSettings(192, AudioFormat.MP3))),
        )
        // The other types take what an edit can be.
        assertNull(ExportPlan.audioRefusal(project(22_050, 2, 10, AudioExportSettings(192, AudioFormat.M4A))))
        assertNull(ExportPlan.audioRefusal(project(22_050, 2, 10, AudioExportSettings(192, AudioFormat.WAV))))
    }

    @Test fun theTypeIsKeptInTheProjectFile() {
        val saved = project(44_100, 2, 10, AudioExportSettings(256, AudioFormat.MP3))
        val read = ProjectCodec.decode(ProjectCodec.encode(saved)) as ProjectDecodeResult.Ok
        assertEquals(AudioExportSettings(256, AudioFormat.MP3), read.project.audio)
    }
}
