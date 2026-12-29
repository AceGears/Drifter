package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
    @Test fun blankTextGivesNothingToSay() {
        assertTrue(SpeechText.chunks("", 100, 600).isEmpty())
        assertTrue(SpeechText.chunks("  \n\n \t ", 100, 600).isEmpty())
    }

    @Test fun paragraphsAreSpokenSeparatelyWithAPauseBetweenThem() {
        val chunks = SpeechText.chunks("First line\nstill the first.\n\n\nSecond paragraph.", 100, 600)
        assertEquals(listOf("First line still the first.", "Second paragraph."), chunks.map { it.text })
        assertEquals(listOf(600L, 0L), chunks.map { it.pauseAfterMs })
    }

    @Test fun windowsAndOldMacLineEndingsAreUnderstood() {
        val chunks = SpeechText.chunks("One.\r\n\r\nTwo.\r\rThree.", 100, 250)
        assertEquals(listOf("One.", "Two.", "Three."), chunks.map { it.text })
        assertEquals(listOf(250L, 250L, 0L), chunks.map { it.pauseAfterMs })
    }

    @Test fun aLongParagraphIsCutBetweenSentencesAndLosesNothing() {
        val text = "Alpha beta gamma. Delta epsilon! Zeta eta theta? Iota kappa."
        val chunks = SpeechText.chunks(text, 36, 600)
        assertEquals(listOf("Alpha beta gamma. Delta epsilon!", "Zeta eta theta? Iota kappa."), chunks.map { it.text })
        assertTrue(chunks.all { it.text.length <= 36 })
        // Only the end of the paragraph gets the paragraph pause, and the last paragraph gets none.
        assertEquals(listOf(0L, 0L), chunks.map { it.pauseAfterMs })
    }

    @Test fun aSentenceLongerThanTheLimitIsCutBetweenWordsAndAWordOnlyAsALastResort() {
        val words = SpeechText.chunks("one two three four five six", 10, 0)
        assertEquals(listOf("one two", "three four", "five six"), words.map { it.text })
        val solid = SpeechText.chunks("abcdefghijklmnopqrstuvwxyz", 10, 0)
        assertEquals(listOf("abcdefghij", "klmnopqrst", "uvwxyz"), solid.map { it.text })
    }

    @Test fun settingsAreHeldToWhatAnEngineAccepts() {
        val wild = SpeechSettings(rate = 9f, pitch = -1f, volume = 3f, paragraphPauseMs = 99_000).sanitized()
        assertEquals(SpeechSettings(rate = 2f, pitch = 0.5f, volume = 1f, paragraphPauseMs = 5_000), wild)
        val broken = SpeechSettings(rate = Float.NaN, pitch = Float.NaN, volume = Float.NaN, paragraphPauseMs = -4).sanitized()
        assertEquals(SpeechSettings(rate = 1f, pitch = 1f, volume = 1f, paragraphPauseMs = 0), broken)
    }

    @Test fun aPauseIsAWholeNumberOfSoundFrames() {
        assertEquals(0L, SpeechAudio.silenceBytes(0, 24_000, 1))
        assertEquals(24_000L, SpeechAudio.silenceBytes(500, 24_000, 1))
        assertEquals(88_200L * 2, SpeechAudio.silenceBytes(1_000, 44_100, 2))
        // 333 ms at 22 050 Hz is 7342.65 frames: rounded down to whole frames of two bytes.
        assertEquals(7_342L * 2, SpeechAudio.silenceBytes(333, 22_050, 1))
    }
}

class SpeechVoicesTest {
    private fun voice(name: String, tag: String, language: String, network: Boolean = false, missing: Boolean = false) =
        RawVoice(name, tag, language, network, missing)

    private val raw = listOf(
        voice("fr-x-b", "fr-FR", "French (France)"),
        voice("en-x-b", "en-US", "English (United States)"),
        voice("en-x-a", "en-US", "English (United States)"),
        voice("en-x-net", "en-US", "English (United States)", network = true),
        voice("de-x-a", "de-DE", "German (Germany)", missing = true),
        voice("en-gb-a", "en-GB", "English (United Kingdom)"),
    )

    @Test fun onlyVoicesThatWorkOnThePhoneAreOfferedAndTheRestAreCounted() {
        val offer = SpeechVoices.offer(raw)
        assertEquals(listOf("en-gb-a", "en-x-a", "en-x-b", "fr-x-b"), offer.voices.map { it.id })
        assertEquals(1, offer.onlineLeftOut)
        assertEquals(1, offer.notInstalledLeftOut)
    }

    @Test fun voicesAreNumberedWithinTheirLanguage() {
        val offer = SpeechVoices.offer(raw)
        assertEquals(listOf("Voice 1", "Voice 1", "Voice 2", "Voice 1"), offer.voices.map { it.label })
        assertEquals(listOf("English (United Kingdom)", "English (United States)", "French (France)"), offer.languages)
    }

    @Test fun theVoiceUsedIsTheOneAskedForThenTheEnginesThenThePhonesLanguage() {
        val offer = SpeechVoices.offer(raw)
        assertEquals("fr-x-b", SpeechVoices.pick(offer, wanted = "fr-x-b", engineDefault = "en-x-a", deviceLocaleTag = "en-GB")?.id)
        assertEquals("en-x-b", SpeechVoices.pick(offer, wanted = "gone", engineDefault = "en-x-b", deviceLocaleTag = "fr-FR")?.id)
        assertEquals("en-gb-a", SpeechVoices.pick(offer, wanted = null, engineDefault = "en-x-net", deviceLocaleTag = "en-GB")?.id)
        // No voice for Canada: another English voice is nearer than French.
        assertEquals("en-gb-a", SpeechVoices.pick(offer, wanted = null, engineDefault = null, deviceLocaleTag = "en-CA")?.id)
        assertEquals("en-gb-a", SpeechVoices.pick(offer, wanted = null, engineDefault = null, deviceLocaleTag = "ja-JP")?.id)
        assertNull(SpeechVoices.pick(SpeechVoices.offer(emptyList()), null, null, "en-US"))
    }
}

class CapturePlanTest {
    @Test fun aScreenRecordingKeepsTheScreensShapeAndIsNeverEnlarged() {
        assertEquals(FrameSize(1080, 2400), CapturePlan.screenSize(1080, 2400, 0))
        assertEquals(FrameSize(720, 1600), CapturePlan.screenSize(1080, 2400, 720))
        assertEquals(FrameSize(1080, 2400), CapturePlan.screenSize(1080, 2400, 1440))
        // Landscape: the shorter side is the height.
        assertEquals(FrameSize(1600, 720), CapturePlan.screenSize(2400, 1080, 720))
        // Odd sizes become even, as encoders require.
        assertEquals(FrameSize(1080, 2340), CapturePlan.screenSize(1081, 2341, 0))
    }

    @Test fun sizesOnOfferAreBelowTheScreenAndLargeScreensStartAtFullHd() {
        assertEquals(listOf(0, 1080, 720, 480), CapturePlan.screenShortSides(1440, 3120))
        assertEquals(listOf(0, 720, 480), CapturePlan.screenShortSides(1080, 2400))
        assertEquals(listOf(0), CapturePlan.screenShortSides(480, 800))
        assertEquals(1080, CapturePlan.defaultScreenShortSide(1440, 3120))
        assertEquals(0, CapturePlan.defaultScreenShortSide(1080, 2400))
    }

    @Test fun sixtyFramesIsOfferedOnlyWhereTheScreenShowsThem() {
        assertEquals(listOf(30), CapturePlan.frameRates(60f).filter { it == 30 })
        assertEquals(listOf(30, 60), CapturePlan.frameRates(60f))
        assertEquals(listOf(30, 60), CapturePlan.frameRates(120f))
        assertEquals(listOf(30), CapturePlan.frameRates(50f))
    }

    @Test fun theBitrateGrowsWithSizeFrameRateAndQualityWithinLimits() {
        val base = CapturePlan.screenBitrate(1080, 2400, 30, ExportQuality.MEDIUM)
        assertEquals(ExportPlan.videoBitrate(1080, 2400, VideoCodec.H264, ExportQuality.MEDIUM), base)
        assertEquals(base * 2, CapturePlan.screenBitrate(1080, 2400, 60, ExportQuality.MEDIUM))
        assertTrue(CapturePlan.screenBitrate(1080, 2400, 30, ExportQuality.HIGH) > base)
        assertTrue(CapturePlan.screenBitrate(1080, 2400, 30, ExportQuality.LOW) < base)
        assertEquals(CapturePlan.MAX_SCREEN_BITRATE, CapturePlan.screenBitrate(3840, 2160, 60, ExportQuality.HIGH))
    }
}

class RecordingClockTest {
    @Test fun timeRunsOnlyWhileRecording() {
        val started = RecordingClock(startedAt = 1_000)
        assertEquals(0L, started.elapsed(1_000))
        assertEquals(4_000L, started.elapsed(5_000))
        val paused = started.pause(5_000)
        assertEquals(4_000L, paused.elapsed(9_000))
        val resumed = paused.resume(9_000)
        assertEquals(4_000L, resumed.elapsed(9_000))
        assertEquals(6_500L, resumed.elapsed(11_500))
    }

    @Test fun pausingTwiceOrResumingWhenRunningChangesNothing() {
        val paused = RecordingClock(startedAt = 0).pause(2_000)
        assertEquals(paused, paused.pause(7_000))
        val running = RecordingClock(startedAt = 0)
        assertEquals(running, running.resume(3_000))
        // A clock that goes backwards never shows a negative time.
        assertEquals(0L, RecordingClock(startedAt = 5_000).elapsed(1_000))
    }
}
