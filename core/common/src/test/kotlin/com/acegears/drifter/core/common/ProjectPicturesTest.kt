package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectPicturesTest {
    private fun clip(uri: String, startMs: Long, endMs: Long) =
        Clip(id = "c$startMs", sourceUri = uri, sourceName = "name", sourceDurationMs = 60_000, startMs = startMs, endMs = endMs)

    private fun video(vararg clips: Clip) = Project(id = "p", name = "A project", kind = ProjectKind.VIDEO, createdAtMs = 1, updatedAtMs = 2, clips = clips.toList())

    private fun sound(vararg uris: String) = Project(
        id = "s", name = "A sound", kind = ProjectKind.AUDIO, createdAtMs = 1, updatedAtMs = 2,
        clips = listOf(clip(uris.first(), 0, 1_000)),
        audioEdit = AudioEdit(
            sampleRate = 44_100, channels = 2, sourceFrames = 44_100, segments = listOf(AudioSegment(0, 44_100)),
            parts = uris.map { AudioPart(it, "name", 44_100, 2, 44_100) },
        ),
    )

    @Test
    fun aVideoProjectsPictureIsItsFirstClipHalfASecondIntoThePartUsed() {
        val project = video(clip("content://media/external/video/media/5", 4_000, 10_000), clip("content://other", 0, 3_000))
        assertEquals(ProjectPicture.Still("content://media/external/video/media/5", 4_500), ProjectPictures.of(project))
    }

    @Test
    fun ofAShortFirstClipItIsTheMiddle() {
        assertEquals(ProjectPicture.Still("file:///a.mp4", 4_200), ProjectPictures.of(video(clip("file:///a.mp4", 4_000, 4_400))))
        assertEquals(ProjectPicture.Still("file:///a.mp4", 0), ProjectPictures.of(video(clip("file:///a.mp4", 0, 0))))
    }

    @Test
    fun aProjectWithoutClipsHasNone() {
        assertEquals(ProjectPicture.None, ProjectPictures.of(video()))
    }

    @Test
    fun aSoundProjectsPictureIsTheCoverOfItsFirstFileWhenThatIsASongOfTheLibrary() {
        val expected = ProjectPicture.Cover(TrackArtwork.ofTrack(albumId = 0, trackId = 77))
        assertEquals(expected, ProjectPictures.of(sound("content://media/external/audio/media/77", "content://media/external/audio/media/78")))
        // The library's songs are also addressed by the part of the storage they are on.
        assertEquals(expected, ProjectPictures.of(sound("content://media/external_primary/audio/media/77")))
    }

    @Test
    fun aSoundProjectMadeFromAnyOtherFileHasNone() {
        for (uri in listOf(
            "content://com.android.providers.media.documents/document/audio%3A77",
            "file:///recordings/voice.wav",
            "content://media/external/video/media/77",
            "content://media/external/audio/media/",
            "content://media/external/audio/media/x7",
            "content://media/external/audio/albums/77",
        )) {
            assertEquals(uri, ProjectPicture.None, ProjectPictures.of(sound(uri)))
        }
    }

    @Test
    fun aSoundOnlyProjectFromBeforeSoundEditsGoesByItsFirstClip() {
        val old = Project(id = "o", name = "Old", kind = ProjectKind.AUDIO, createdAtMs = 1, updatedAtMs = 2,
            clips = listOf(clip("content://media/external/audio/media/9", 0, 5_000)))
        assertEquals(ProjectPicture.Cover(TrackArtwork.ofTrack(0, 9)), ProjectPictures.of(old))
    }
}
