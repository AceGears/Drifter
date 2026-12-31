package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RelinkTest {
    private val first = AudioPart("content://old/one", "one.wav", 44_100, 2, 88_200)
    private val second = AudioPart("content://old/two", "two.wav", 22_050, 1, 11_025)
    private val music = AudioPart("content://old/music", "music.m4a", 48_000, 2, 480_000)

    private fun project(parts: List<AudioPart>, under: AudioPart? = null) = Project(
        id = "p", name = "A sound", kind = ProjectKind.AUDIO, createdAtMs = 1, updatedAtMs = 2,
        clips = listOf(Clip("c", parts.first().uri, parts.first().name, 2_000, 0, 2_000)),
        audioEdit = AudioEdit(
            sampleRate = 44_100, channels = 2, sourceFrames = 110_250,
            segments = listOf(AudioSegment(0, 40_000), AudioSegment(60_000, 110_250)),
            parts = parts, under = under?.let { UnderTrack(it, startFrame = 4_410) },
        ),
    )

    @Test
    fun aFileChosenAgainTakesTheOldOnesPlaceAndNothingElseChanges() {
        val before = project(listOf(first, second), under = music)
        val after = AudioSources.relinked(before, second, "content://new/two", "two (moved).wav")
        val edit = after.audioEdit!!
        assertEquals(listOf(first, second.copy(uri = "content://new/two", name = "two (moved).wav")), edit.parts)
        // The cuts, the sound under it and everything else are as they were.
        assertEquals(before.audioEdit!!.segments, edit.segments)
        assertEquals(before.audioEdit!!.under, edit.under)
        assertEquals(before.clips, after.clips)
        assertEquals(before.copy(audioEdit = edit), after)
    }

    @Test
    fun theFirstFileIsAlsoTheProjectsClip() {
        val after = AudioSources.relinked(project(listOf(first, second)), first, "content://new/one", "one-b.wav")
        assertEquals("content://new/one", after.audioEdit!!.parts[0].uri)
        assertEquals("content://new/one", after.clips[0].sourceUri)
        assertEquals("one-b.wav", after.clips[0].sourceName)
        // What the clip says of the sound's length and the part used stays.
        assertEquals(2_000, after.clips[0].sourceDurationMs)
    }

    @Test
    fun aFileJoinedTwiceIsChosenAgainOnceForBothPlaces() {
        val after = AudioSources.relinked(project(listOf(first, second, first)), first, "content://new/one", "one.wav")
        assertEquals(listOf("content://new/one", "content://old/two", "content://new/one"), after.audioEdit!!.parts.map { it.uri })
    }

    @Test
    fun theSoundUnderTheEditIsChosenAgainTheSameWay() {
        val after = AudioSources.relinked(project(listOf(first), under = music), music, "content://new/music", "music.m4a")
        assertEquals("content://new/music", after.audioEdit!!.under!!.part.uri)
        assertEquals(4_410, after.audioEdit!!.under!!.startFrame)
        assertEquals(listOf(first), after.audioEdit!!.parts)
    }

    @Test
    fun aProjectFromBeforeFilesCouldBeJoinedHasItsClipChanged() {
        val old = project(listOf(first)).let { it.copy(audioEdit = it.audioEdit!!.copy(parts = emptyList())) }
        val part = AudioSources.of(old).single()
        val after = AudioSources.relinked(old, part, "content://new/one", "one.wav")
        assertEquals("content://new/one", after.clips[0].sourceUri)
        assertEquals("content://new/one", AudioSources.of(after).single().uri)
    }

    @Test
    fun aFileTheProjectDoesNotHaveChangesNothing() {
        val before = project(listOf(first, second))
        assertSame(before, AudioSources.relinked(before, music, "content://new/music", "music.m4a"))
        val video = Project(id = "v", name = "A video", kind = ProjectKind.VIDEO, createdAtMs = 1, updatedAtMs = 2)
        assertSame(video, AudioSources.relinked(video, first, "content://new/one", "one.wav"))
    }

    @Test
    fun aChosenFileFitsOnlyWhenItIsExactlyTheSoundTheEditWasMadeFrom() {
        assertNull(AudioSources.misfit(first, sampleRate = 44_100, channels = 2, frames = 88_200))
        val longer = AudioSources.misfit(first, 44_100, 2, 132_300)
        assertEquals("This is not the same sound: it is 0:03 long, and the one this project was made from is 0:02 long.", longer)
        val rate = AudioSources.misfit(first, 48_000, 2, 96_000)
        assertEquals("This is not the same sound: it is 48 kHz stereo, and the one this project was made from is 44.1 kHz stereo.", rate)
        val mono = AudioSources.misfit(first, 44_100, 1, 88_200)
        assertEquals("This is not the same sound: it is 44.1 kHz mono, and the one this project was made from is 44.1 kHz stereo.", mono)
    }

    @Test
    fun aSoundOfTheSameLengthToTheSecondButNotToTheFrameIsSaidSo() {
        val nearly = AudioSources.misfit(first, 44_100, 2, 88_201)
        assertTrue(nearly, nearly == "This is not the same sound: it is 1 frame longer than the one this project was made from.")
        val shorter = AudioSources.misfit(first, 44_100, 2, 88_100)
        assertEquals("This is not the same sound: it is 100 frames shorter than the one this project was made from.", shorter)
    }

    @Test
    fun theFileWantedIsSaidByNameKindAndLength() {
        assertEquals("\"one.wav\" (44.1 kHz stereo, 0:02 long)", AudioSources.wanted(first))
        assertEquals("\"two.wav\" (22.05 kHz mono, 0:00 long)", AudioSources.wanted(second))
        assertEquals("a sound (48 kHz stereo, 0:10 long)", AudioSources.wanted(music.copy(name = "")))
    }
}
