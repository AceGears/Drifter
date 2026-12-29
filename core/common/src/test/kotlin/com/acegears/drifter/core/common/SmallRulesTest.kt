package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Small rules that other tests only reached by way of something larger. */
class SmallRulesTest {
    private fun clip(id: String) =
        Clip(id = id, sourceUri = "content://media/video/$id", sourceName = "$id.mp4", sourceDurationMs = 60_000, startMs = 0, endMs = 60_000)

    private val twoClips = Project("p", "Holiday", ProjectKind.VIDEO, 1, 2, clips = listOf(clip("a"), clip("b")))

    @Test fun mutingAClipChangesOnlyThatClip() {
        val muted = ProjectEditor.setMuted(twoClips, "b", true)
        assertFalse(muted.clips[0].muted)
        assertTrue(muted.clips[1].muted)
        assertEquals(twoClips.clips[0], muted.clips[0])
        assertEquals(twoClips, ProjectEditor.setMuted(muted, "b", false))
    }

    @Test fun mutingThatChangesNothingReturnsTheSameProject() {
        assertSame(twoClips, ProjectEditor.setMuted(twoClips, "a", false))
        assertSame(twoClips, ProjectEditor.setMuted(twoClips, "no-such-clip", true))
    }

    @Test fun pictureSizesAreNamedAsPeopleKnowThem() {
        assertEquals("Same as the source", ExportPlan.shortSideLabel(0))
        assertEquals("720p", ExportPlan.shortSideLabel(720))
        assertEquals("4K (2160p)", ExportPlan.shortSideLabel(2160))
    }

    @Test fun aTimeInAnEditedSoundBecomesAFrameInsideIt() {
        val oneSecond = AudioEditor.initial(sampleRate = 44_100, channels = 2, sourceFrames = 44_100)
        assertEquals(0L, oneSecond.frameAt(0))
        assertEquals(22_050L, oneSecond.frameAt(500))
        assertEquals(44_100L, oneSecond.frameAt(1_000))
        // Before the start and past the end are held at the ends.
        assertEquals(0L, oneSecond.frameAt(-250))
        assertEquals(44_100L, oneSecond.frameAt(90_000))
        assertEquals(1_000L, oneSecond.durationMs)
    }

    @Test fun folderPathsAreComparedWithoutCaseSlashesOrSpacesAtTheEnds() {
        assertEquals("/storage/emulated/0/music", FolderFilter.normalize("  /Storage/Emulated/0/Music/ "))
        assertEquals("/storage/emulated/0/music", FolderFilter.normalize("/storage/emulated/0/music"))
        assertEquals("c:/music/rock", FolderFilter.normalize("C:\\Music\\Rock\\"))
        assertEquals("", FolderFilter.normalize("/"))
    }

    @Test fun textOnAnAccentIsWhicheverOfDarkAndLightReadsBetter() {
        assertEquals(AccentColors.DARK_TEXT, AccentColors.textOn(0xFFFFFF))
        assertEquals(AccentColors.LIGHT_TEXT, AccentColors.textOn(0x000000))
        for (accent in AccentColors.PRESETS + listOf(0x808080, 0xFF0000, 0x0000FF, 0x00FF00)) {
            val chosen = AccentColors.textOn(accent)
            val other = if (chosen == AccentColors.DARK_TEXT) AccentColors.LIGHT_TEXT else AccentColors.DARK_TEXT
            assertTrue(DominantColor.contrast(chosen, accent) >= DominantColor.contrast(other, accent))
            // One of the two always reads: there is no colour on which both fail.
            assertTrue("accent %06X".format(accent), DominantColor.contrast(chosen, accent) >= 4.5)
        }
    }
}
