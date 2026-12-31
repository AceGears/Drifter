package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MarkersTest {
    private val rate = 1_000
    private val plain = AudioEditor.initial(rate, 1, 10_000)

    private fun marked(vararg at: Pair<Long, String>): AudioEdit = at.fold(plain) { edit, (frame, name) -> AudioEditor.addMarker(edit, frame, name) }

    private fun places(edit: AudioEdit) = edit.markers.map { it.frame to it.label }

    @Test
    fun aMarkerIsKeptAtItsPlaceWithItsNameTidiedAndTheListInTheSoundsOrder() {
        val edit = marked(6_000L to "  Second   verse ", 2_000L to "", 99_999L to "End", -5L to "Start")
        assertEquals(listOf(0L to "Start", 2_000L to "", 6_000L to "Second verse", 10_000L to "End"), places(edit))
        assertEquals(Markers.LABEL_MAX, AudioEditor.addMarker(plain, 5, "x".repeat(300)).markers.single().label.length)
    }

    @Test
    fun aSecondMarkerAtTheSamePlaceIsRefusedAndSoIsOneTooMany() {
        val edit = marked(2_000L to "Verse")
        assertSame(edit, AudioEditor.addMarker(edit, 2_000, "Again"))
        assertEquals("There is already a marker here: Verse.", Markers.refusal(edit, 2_000))
        assertNull(Markers.refusal(edit, 2_001))
        val full = (0 until Markers.MAX).fold(plain) { e, i -> AudioEditor.addMarker(e, i * 10L, "") }
        assertEquals(Markers.MAX, full.markers.size)
        assertSame(full, AudioEditor.addMarker(full, 9_999, "One more"))
        assertEquals("A sound can have ${Markers.MAX} markers. Remove one to add another.", Markers.refusal(full, 9_999))
    }

    @Test
    fun aMarkerIsRenamedAndRemovedByItsPlace() {
        val edit = marked(2_000L to "Verse", 6_000L to "Chorus")
        assertEquals(listOf(2_000L to "Bridge", 6_000L to "Chorus"), places(AudioEditor.renameMarker(edit, 2_000, " Bridge ")))
        assertEquals(listOf(6_000L to "Chorus"), places(AudioEditor.removeMarker(edit, 2_000)))
        // A place without a marker changes nothing.
        assertSame(edit, AudioEditor.renameMarker(edit, 3_000, "Nothing"))
        assertSame(edit, AudioEditor.removeMarker(edit, 3_000))
        assertSame(edit, AudioEditor.renameMarker(edit, 2_000, "Verse"))
    }

    @Test
    fun whereSoundIsCutAwayItsMarkersGoWithItAndThoseAfterMoveUp() {
        val edit = marked(1_000L to "Before", 3_000L to "At the cut's start", 4_000L to "Inside", 5_000L to "At its end", 8_000L to "After", 10_000L to "End")
        val cut = AudioEditor.delete(edit, 3_000, 5_000)
        assertEquals(8_000, cut.frames)
        // A marker belongs to the sound that begins at it: the one at the cut's end is now at the cut.
        assertEquals(listOf(1_000L to "Before", 3_000L to "At its end", 6_000L to "After", 8_000L to "End"), places(cut))
    }

    @Test
    fun keepingOnlyAStretchKeepsItsMarkersAndTheEnd() {
        val edit = marked(1_000L to "Before", 3_000L to "First kept", 4_000L to "Inside", 5_000L to "First dropped", 10_000L to "End")
        val kept = AudioEditor.keep(edit, 3_000, 5_000)
        assertEquals(2_000, kept.frames)
        assertEquals(listOf(0L to "First kept", 1_000L to "Inside", 2_000L to "End"), places(kept))
    }

    @Test
    fun whatIsPutInMovesTheMarkersFromThereOn() {
        val edit = marked(1_000L to "Before", 3_000L to "Here", 8_000L to "After")
        val silence = AudioEditor.insertSilence(edit, 3_000, 500)
        assertEquals(listOf(1_000L to "Before", 3_500L to "Here", 8_500L to "After"), places(silence))
        val clip = AudioEditor.copy(edit, 0, 2_000)
        val pasted = AudioEditor.paste(edit, clip, 3_000)
        assertEquals(listOf(1_000L to "Before", 5_000L to "Here", 10_000L to "After"), places(pasted))
    }

    @Test
    fun aRepeatedStretchKeepsItsMarkersOnceAndMovesWhatFollows() {
        val edit = marked(3_000L to "Start", 4_000L to "Inside", 5_000L to "Next", 8_000L to "After")
        val twice = AudioEditor.duplicate(edit, 3_000, 5_000)
        assertEquals(12_000, twice.frames)
        assertEquals(listOf(3_000L to "Start", 4_000L to "Inside", 7_000L to "Next", 10_000L to "After"), places(twice))
    }

    @Test
    fun whatDoesNotChangeTheLengthLeavesTheMarkersWhereTheyAre() {
        val edit = marked(3_000L to "Start", 4_000L to "Inside", 8_000L to "After")
        val expected = places(edit)
        assertEquals(expected, places(AudioEditor.silence(edit, 3_000, 5_000)))
        assertEquals(expected, places(AudioEditor.amplify(edit, 3_000, 5_000, 0.5f)))
        assertEquals(expected, places(AudioEditor.fadeOut(edit, 3_000, 5_000)))
        assertEquals(expected, places(AudioEditor.setSmoothCuts(edit, true)))
    }

    @Test
    fun inAStretchPlayedBackwardsTheMarkersAreMirroredAndTheOneAtItsStartStays() {
        val edit = marked(1_000L to "Before", 3_000L to "Start", 3_500L to "Early", 4_800L to "Late", 5_000L to "Next")
        val backwards = AudioEditor.reverse(edit, 3_000, 5_000)
        assertEquals(listOf(1_000L to "Before", 3_000L to "Start", 3_200L to "Late", 4_500L to "Early", 5_000L to "Next"), places(backwards))
    }

    @Test
    fun theMarkerBeforeAndAfterAPlaceAreFound() {
        val markers = marked(2_000L to "A", 6_000L to "B").markers
        assertNull(Markers.before(markers, 2_000))
        assertEquals("A", Markers.before(markers, 2_001)?.label)
        assertEquals("A", Markers.before(markers, 6_000)?.label)
        assertEquals("B", Markers.before(markers, 9_000)?.label)
        assertEquals("A", Markers.after(markers, 0)?.label)
        assertEquals("B", Markers.after(markers, 2_000)?.label)
        assertNull(Markers.after(markers, 6_000))
    }

    @Test
    fun aMarkerIsCalledByItsNameOrItsPlace() {
        assertEquals("Chorus", Markers.title(AudioMarker(65_300, "Chorus"), rate))
        assertEquals("At 1:05.3", Markers.title(AudioMarker(65_300, ""), rate))
        assertEquals("Chorus, at 1:05.3", Markers.spoken(AudioMarker(65_300, "Chorus"), rate))
        assertEquals("Marker at 1:05.3", Markers.spoken(AudioMarker(65_300, ""), rate))
    }

    @Test
    fun markersAreSavedWithTheProjectAndAProjectWithoutThemOpens() {
        val edit = marked(2_000L to "Verse \"one\"", 6_000L to "")
        val project = Project(
            id = "p", name = "Marked", kind = ProjectKind.AUDIO, createdAtMs = 1, updatedAtMs = 2,
            clips = listOf(Clip("c", "content://a/1", "a.wav", 10_000, 0, 10_000)), audioEdit = edit,
        )
        val text = ProjectCodec.encode(project)
        val back = (ProjectCodec.decode(text) as ProjectDecodeResult.Ok).project
        assertEquals(edit.markers, back.audioEdit!!.markers)
        assertEquals(project, back)

        // A file from before markers has none; one whose markers are out of place is repaired, not refused.
        val before = (ProjectCodec.decode(ProjectCodec.encode(project.copy(audioEdit = plain))) as ProjectDecodeResult.Ok).project
        assertEquals(emptyList<AudioMarker>(), before.audioEdit!!.markers)
        val odd = text.replace("\"at\":2000", "\"at\":999999").replace("\"at\":6000", "\"at\":-4")
        val repaired = (ProjectCodec.decode(odd) as ProjectDecodeResult.Ok).project
        assertEquals(listOf(0L to "", 10_000L to "Verse \"one\""), repaired.audioEdit!!.markers.map { it.frame to it.label })
    }
}
