# Testing report

Updated 2026-12-30 (UTC). The figures here are from the CI run on the commit that carries this text; the last full set read was run RUNID on commit e0e0b78 plus one small-screen fix.

## In one paragraph

Drifter is tested in three ways, all automatic, all on every push: 530 unit tests of its
pure logic; 118 instrumentation tests that start the real app and use it, on emulators of
ten Android versions (8.0 to 17) and on a small screen; and a set of build checks (lint,
the minified build, the app's final permissions).
All pass. **It has never run on a phone, nobody has looked at or listened to it, and
nothing about its performance has been measured.** What the tests prove is that things
happen; not that they look, sound or feel right, and not that they happen on real
hardware.

## 1. Unit tests: 530, all passing

Run by `./gradlew :core:common:test :media:dsp:test` in CI (Kotlin 2.4.21) and by
`tools/verify-pure.sh` without Gradle (Kotlin 2.0.21). They cover the logic that needs no
Android: the table of areas and counts is in `feature-completion.md` under "Verified by
tests". In short:

| Area | Tests |
|---|---|
| Music library (diffing, folders, sorting, duplicates, duration text, playlists, M3U) | 23 |
| Edited track details: an edit laid over a track, the form it starts from, only what differs from the file kept, empty and retyped fields meaning "as in the file", numbers refused in words, long text cut, what was edited said in words; an album's new name laid over its tracks with the album left the same album, and what counts as a new name | 11 |
| Lyrics, queue and now-playing snapshots, Android Auto ids, shuffle order after an add | 27 |
| Equalizer and effects maths | 15 |
| The fade between tracks: its curve, when a track follows another, streams announced without sound, sound left untouched where nothing fades | 14 |
| Loudness from tags: gains and peaks as taggers write them and what is not one, Opus's figures, which figure each mode takes, no turning up past the peak or without one, the limits; the glide from one loudness to another | 20 |
| Colours: artwork accents, chosen accents on every theme | 11 |
| Video player logic (resume, placement, the visible picture, gestures, subtitles, labels) | 36 |
| Sleep timer: when it ends, what is left, said in minutes rounded up and then in seconds; no minutes is no timer; the lengths offered and their names | 4 |
| Video playlists: names tidied and refused in words, a video added once, taken out, moved and stopped at the ends, what is shown of a list, how a playlist counts its videos | 7 |
| Projects, undo, file format, export sums, file names | 28 |
| Sound editing (edits, renderer, waveform, WAV, project format) | 22 |
| Video timeline and export picture size; which blocks of a long timeline are in or near the view | 22 |
| A step of one frame forward and back at any frame rate, stopping at the first and last frame; the name of a picture saved from a video | 6 |
| Recording and speech logic | 16 |
| Sound analysis and visualizer smoothing | 27 |
| Where the moving visualizers are at a clock's reading: particles spread round the circle and flying out, a record's turn and its running up and down, waves of light; the twelve styles' saved names | 7 |
| Where a theme's ambience is at a clock's reading: the scattering, embers rising and swaying and starting again, stars that twinkle out of step and never go out, aurora bands in the upper half that drift slowly and lie one under another, ripples that widen and fade, the scan line's sweep, grain that holds for a moment and is elsewhere the next; the largest opacity and the strength held to 0..1 | 8 |
| The shade over a background picture: the picture alone at none and the background at all of it, channel by channel; none for a picture like the background or no picture; most of it for a white picture under light text and for a black one under dark text; the worst part decides; on all twelve themes and six kinds of random picture the rule holds at the shade given and at every deeper one, and two steps less breaks it; no theme hides its worst picture by more than 0.95; all of it when the colours fail by themselves. The part of a picture that fills an area: whole when the shapes agree, the same lost from both sides or from top and foot, always inside the picture | 13 |
| Drifter's own text size: four sizes with the phone's own among them; a saved figure taken to the nearest; laid on the phone's size; together never past twice the normal size, and a phone already past it left as it is; never below 0.7 by Drifter's doing; each size in words | 6 |
| Saved looks: a name tidied and kept to its length; a name that is empty or taken refused with its reason, a look's own name allowed; a name that is offered always free; looks added, renamed and removed, nothing changed by a name that cannot be used or a place that is not there; no more than twelve; the look in use found, every part counting; a picture's access given back only when neither the background nor a saved look refers to it; the list back from its text as it was; damaged text giving what can be read and never failing; too many or twice-named looks repaired on reading | 10 |
| The search in Settings: nothing typed finds everything; capitals, accents and the signs between words make no difference; every word must be found, in any order, a part of a word is enough; a word typed twice counts once; the field kept to one line of sixty characters; the words said when nothing is found; a setting found shown under its heading and headings with nothing found left out; rows that belong together found and shown together; a heading's own word finds everything under it; words of two different settings find neither | 13 |
| A track's picture address: an album's is Android's own and an album without an id has none; a track's is its album's with the track named in it, and gives the track and the album back; two tracks of one album have two addresses; a track without an album still has one; other addresses name no track and are left as they are | 6 |
| Performance policy; small rules; fitting a label; media access; high-contrast colours | 28 |
| Video Editor tools: clip volume, fades, speed, turn, flip, crop; transitions; text | 64 |
| Music Editor tools: the FLAC opening, length and a block written plainly; tempo and pitch (stretcher, resampler, the edit's length, the file format); smoothing at cuts; the equalizer on an edit and its words; joined files (parts, the joined source and its conversions, the joined outline, the file format); a second sound under the edit (its ranges, the mix, repeat, fades, the limit, the file format, its words) | 86 |

New pure logic is written test-first: the test is written, seen to fail, then made to pass.

## 2. Instrumentation tests on emulators: 118, all passing

Run by `tools/run-emulator-tests.sh` in CI's `emulator` jobs, one per row below, each with
a Pixel 6's screen (1080 × 2400) unless it says otherwise, software rendering and software
codecs:

| Emulator | System image | Passed | Skipped | Minified build starts |
|---|---|---|---|---|
| Android 8.0 (API 26) | default | 80 | 38 | yes |
| Android 9 (API 28) | default | 84 | 34 | yes |
| Android 10 (API 29) | default | 118 | 0 | yes |
| Android 11 (API 30) | ATD | 118 | 0 | yes |
| Android 12 (API 31) | ATD | 118 | 0 | yes |
| Android 13 (API 33) | ATD | 118 | 0 | yes |
| Android 14 (API 34) | ATD | 118 | 0 | yes |
| Android 15 (API 35) | ATD | 118 | 0 | yes |
| Android 16 (API 36) | ATD | 118 | 0 | yes |
| Android 17 (API 37) | ATD | 118 | 0 | yes |
| Android 14, 320 dp wide screen | ATD | 118 | 0 | yes |

No test failed on any of them. The 33 skipped on Android 9 are the ones that put a file into the
phone's media library and play, edit or export it: the tests add files the Android 10 way.
On Android 8.0 four more are skipped: three that need a FLAC decoder in the player (there from
Android 8.1) and the fade at a project's end, where that Android gives the test no frame to measure.

The tests install the debug build and start the real application. The media they
use is made on the spot: a 440 Hz tone as a WAV file, and a picture of changing brightness
encoded with the emulator's H.264 encoder.

| Test class | Tests | What is asserted |
|---|---|---|
| `LaunchSmokeTest` | 4 | The app starts; four tabs in the fixed order; each opens its first screen; the open tab survives the screen being rebuilt and the phone being turned |
| `InstalledAppTest` | 4 | No `INTERNET` permission in Android's record of the installed app; Android refuses the app an internet socket; exactly five components reachable by other apps; one widget registered, with its settings screen, never polling |
| `DatabaseTest` | 6 | A version 1 database migrated to version 7 with its data, passing Room's schema validation; a version 4 database with a video's saved place and favourite in it migrated to version 7 with that row whole and "no delay", and the new column written by itself; a version 5 database with a favourite in it migrated to version 7, where an edit is kept, replaced whole and removed; a version 6 database with an edited track in it migrated to version 7, where an album's name is kept, replaced and removed by itself; a video playlist keeps its order, is rewritten without gaps, is listed by name, and is deleted without taking another playlist or anything remembered about a video; the export queue's ordering and restart rules |
| `PreferencesTest` | 1 | Settings are saved and read back |
| `PlaybackServiceTest` | 1 | The media service accepts the app and plays nothing unasked |
| `MusicEndToEndTest` | 6 | A sound on the phone is scanned, shown, found by search, played (the player's position advances), paused (it holds); Now Playing opens; the full-screen visualizer opens in its place (Now Playing's queue button is gone), says why it rests and names what plays, closes with Back and, opened again, with its own button; the queue opens; a widget shows the title and its Play button starts playback. Second: with a fade between tracks of two seconds set, the track is made to follow itself and playback moved near its end; it starts again and goes on playing, without an error, with time passing (the fade itself is not heard by a test). Third: from a search result's menu the track is given a new title and artist; the result shows them; search finds it by the new title and by the new artist; the edit screen says "Edited in Drifter: title and artist."; "As in the file" brings the file's title back and the artist is no longer found. Fourth: the library's own reading of the phone, into a database of the test's, lists the test file; with an edit kept for it (a title and a year) and its row written again, the row has the edited title and year, the file's own artist and length, and sorts by the edited title; without the edit the file's title is back; with a name kept for its album the row carries that name and the same album id, and without it the files' name. Fifth: the tone's album is opened from the Albums tab and given a new name; its heading and the album list show the name, with the track still in it; opened again, the rename screen says it was renamed and "As in the files" brings the files' name back in both places. Sixth: while the tone plays (made to follow itself) it is given a new title from a search result's menu; the player carries the new title, is still playing the one item, without an error and with time passing; "As in the file" gives the player the file's title back, still playing |
| `VideoEndToEndTest` | 9 | A video on the phone is listed with its length, opens, plays; the subtitle options open from the controls and close; Back returns to the library. Second: from a video's menu a new playlist is made with that video in it (shown ticked); the Playlists tab lists it with "1 video"; opened, it shows the video, which plays from there; taken out, the playlist is empty; deleted after its question, it is gone and the video is still in the library. Third: with a subtitle file kept for the video (written by the test where a chosen file is kept), the player reads it, its timing is set half a second later, the player is left, and on opening the video again the file and "0.5 s later" are both there; the timing is reset and the file forgotten. Fourth: the sleep timer's button opens its choices; with 15 minutes chosen the button says "Stops in 15 min"; with Off chosen it says the timer is off. Fifth: in a player of the test's own, built as the app builds its one, a timer of a second and a half pauses the playing video where it is (not at its end, and time stands still after); a timer taken off before it is over pauses nothing. Sixth: a step of one frame from the player's buttons pauses the playing video. Seventh: in a player of the test's own, three steps forward from one second land where the rule says (a tenth of a second on), a step back lands a frame earlier, the video stays paused, and a step back at the start stays at the start. Eighth: a picture saved at one second and one at six seconds are two new JPEG files in Pictures/Drifter named after the video and the moment, 320 × 240, the first dark and the second light (the test's video grows brighter); the same moment saved again is one more file, and the video's own file is unchanged. Ninth: "Save picture" in the player pauses the video, and the player says where the picture went; the file is there |
| `EditAndExportEndToEndTest` | 7 | Music Editor: open a library song, duplicate it, export WAV; the new file is in Music/Drifter, twice as long, exact in size; the original unchanged. Again with the tempo set to twice (by its slider, undone and redone): the screen says how long the result is and the exported file is half as long, exact in size. Again with the equalizer: one of its settings and a slider, applied; the screen says it in words; Flat takes it off and Undo brings it back; smoothing is switched off and undone; the export is as long as the sound. Again with two library sounds of different kinds: the second is chosen from the library's list inside the editor and joined; the screen says what the edit is made of and how long it is; Undo and Redo take the sound away and bring it back; the export is the two lengths together, exact in size. Again with the second sound put under the first: the screen says what is under and the length does not change; its level is set by a slider, repeat is switched on and the fades off, each said in words; Remove takes it away and Undo brings it back; the export is as long as the first sound, exact in size. Video: trim a second off each end, export; the new file is in Movies/Drifter at the cut length; the original unchanged. Third: Export is pressed, then Home; the file still arrives in the library with the right length |
| `AmbienceDrawingTest` | 2 | Each of the six kinds of ambience is drawn into a picture of the test's own in its theme's colours: it draws at least a hundred points, is another picture a second and a half later and the same picture at the same clock, and no point is covered by more than the rule (0.16, one step of 255 allowed for rounding); a theme without ambience draws nothing |
| `AccessibilityTreeTest` | 1 | The first screen is read the way a screen reader reads it (Android's accessibility tree through `UiAutomation`, not Compose's test tree): each of the four tabs is told of, has a place on the screen that is not empty, and is told as visible |
| `TrackArtworkTest` | 1 | Three silent MP3 files made by the test are put in one folder: two with covers of their own in their tags (one red, one blue), one without, none naming an album. Read by the library's own classes into a database of the test's, the three are one album to Android; each has a picture address of its own; and what the app's image loader gives for each address (the way every screen loads a picture) is red for the first, blue for the second and nothing for the third. Skipped on Android 8.0 and 9 |
| `BackdropTest` | 3 | Three picture files made by the test (bright, dark, half white and half black) are read by the app's loader (a copy 256 across gives the samples); for each of the twelve themes the picture that fights its text gets at least half the shade, the one that suits it at most a fifth, the half-and-half one about as much as the worse; each is drawn at its shade over the theme's background into a picture of the test's own, and at every point drawn both texts have at least 4.5 and the accent at least 3, and no point is see-through. A picture of three upright bands fills a square area with its middle band, unstretched, and with all of the shade nothing of it is left. A file 3000 across is read at 600 to 1500 in its own shape; a file that is not there and a file of words are not read, and Settings' own question about them gets the same answer |
| `SettingsTest` | 11 | Settings' search: a word of a description in capitals and a part of a name find that one setting under its heading, with no other heading; the name of one choice finds the whole setting, every choice and its note; words no setting has are said back with an offer of the whole list, which brings it; the field's own button clears it; and Settings opened again shows everything. The look in use is saved under a name typed into the dialog and is marked as the one in use; with another theme and the largest text size chosen it is no longer marked; taking it up brings the first theme and the phone's text size back together; it is renamed, then deleted after a question that says the picture's file is not touched, and the look in use stays as it was. With "Largest (130 %)" chosen for Drifter's text size the words of a row are at least 1.15 times as high as before, still so and still chosen after a rebuild, and exactly as high as before once put back; the Background picture row says none is chosen and offers to choose one, with nothing to remove; with the Cybernetic theme chosen through Settings, the screen behind the Music Editor's home is read as a picture: switching "Theme ambience" off changes more than a hundredth of the screen's points, and switching it on again gives the first picture back (fewer than a tenth as many points differ); the switch starts on, is switched off, is still off after a rebuild, and is switched on again; tab labels off and on take effect at once and survive a rebuild; a performance mode is chosen and remembered; high contrast is switched on, survives a rebuild with the app still drawing, and is switched off; the fade between tracks is set to four seconds by its slider, is still four after a rebuild, and is set back; "Every track equally loud" is chosen, is still chosen after a rebuild, and is set back |
| `LoudnessTagsTest` | 3 | Two FLAC files made in the test hold the same tone; one is tagged as 12 dB too loud. Played one after the other through the music player's own sound path, with "every track equally loud" the tagged one is heard at a quarter of the level (within 0.012 of 0.092) and the untagged one after it as recorded (0.366); with the setting off both are heard as recorded. Third: the same figures written as an ID3 tag in front of the file (the kind MP3 files carry, names in lower case) turn the track down to the same quarter. Skipped on Android 8.0, where the player has no FLAC decoder |
| `WidgetRenderTest` | 3 | The widget draws its controls at the smallest, wide and largest sizes in a test host |
| `LargeTextWithMediaTest` | 2 | At 200 % font size, with a sound open: Now Playing, the queue, the equalizer (switched on), the lyrics and the sound editor; with a video open: the video player paused, its speed, subtitle and sleep-timer sheets, the Video Editor with a clip selected and each of its six panels. Each is scrolled through without touches; none of Drifter's own text may be cut off (a track's artist line and the test's file names may), and every screen must have been reached |
| `LargeTextTest` | 3 | At 200 % font size none of Drifter's own text is cut off: on the four first screens; and, scrolled through from top to bottom, on Settings and on the exports list; and on the voice recorder, text-to-speech and the screen recorder, each opened from its mode's home |
| `ShuffleEndToEndTest` | 1 | Seven sounds are put on the phone; four are queued and played with shuffle on; three times a sound is added after the playing one, as "Play next" does, and the player told to go on: each time it goes to the added sound (left to chance, about one time in five) |
| `MoreScreensTest` | 8 | From Now Playing the equalizer opens with its switch and curve, and lyrics typed with time stamps are saved and shown as lines without the stamps. In the Video Editor: a project is made from a library video, its clip split at the playhead, the split undone and redone, and the project is listed after closing; the preview plays (its clock leaves zero and no failure is shown); and the clip tools are used through the screen (double speed halves the project's length; turn, mirror, crop and reset; half volume), the preview plays the changed clip, and the export arrives as a new file of three seconds with the original untouched; and a transition is chosen for a clip (through black, a length, through white at that length), the preview plays the project with it, and a cut takes it away; and words are typed onto a clip, placed at the top, coloured, changed to other words, played in the preview and removed; and a message (Split pressed with the playhead at the very start) is closed with its own button, the clip uncut; and a project of four clips at the largest zoom draws the first clip and not the last with the playhead at the start, the last and not the first with it at the end, and the first again when it comes back |
| `ProjectStoreTest` | 4 | Save and read back; fall back to the previous save when the newest is damaged; report a project with no readable file; delete every file; refuse an id that is not Drifter's |
| `VisualizerDrawingTest` (`:feature:visualizer`) | 4 | At a full screen's size (540 by 1100, with the middle space the full-screen visualizer leaves) every one of the eleven styles is drawn across more than half the width, and the full screen's words are what they should be (nothing with a picture, the reason while resting, a line of its own for Pulsing artwork). Each of the eleven styles that draw on a surface is drawn into a picture of the test's own from made-up figures: after two seconds of loud sound it has drawn something, and after five seconds of silence the picture is another one. Particles, Rotating vinyl and Light waves are another picture a third of a second later with the sound unchanged. A record says it is still turning just after the sound ends, has come to rest twenty seconds later, and then stays as it is |
| `SoundExportTest` | 15 | WAV decoded sample-exactly with a correct waveform outline; the working copy reused; WAV export sample-exact; FLAC export smaller than WAV, saying its own length, and decoded by Android back to exactly the samples; at twice the tempo half the frames, still 440 Hz and as loud; an octave up the same frames at 880 Hz; with the 1 kHz band at -12 dB a 1 kHz tone comes out a quarter as loud and still 1 kHz; a cut from a crest to a trough is a step of nearly the whole height without smoothing and no steeper than the tone with it, and nothing but the 5 ms before the cut differs; M4A export reopened as AAC with the right rate, channels and length; a mono sound at half the rate joined to the stereo one: the first exact, the second at the right length and pitch, as loud, the same in both channels; a joined file that has changed refused by name; a mono sound put under the second half of the stereo one at half its level: the first half exact, and what is added to each channel after it is that sound's pitch at half its height, the same in both; a changed sound under the edit refused by name; a changed source refused; a non-sound file reported; the export check rejects empty and broken files |
| `VideoExportTest` | 4 | The generated source is what it claims; a trimmed clip exports at its cut length; two clips of different shapes join into one 16:9 picture; a sound-only export of a silent video fails with a reason |
| `ClipToolsExportTest` | 8 | The Video Editor's clip tools, measured on the exported file. A picture with four quarters of four brightnesses is exported and a frame read back: as drawn; with the left half cropped (half as wide, only the left quarters left); turned a quarter (upright, the quarters moved clockwise); mirrored; turned and mirrored as seen. Double and half speed give half and double the length, for picture and for sound. Half and double volume give half and double the measured loudness; a fade is quiet at the clip's ends and full in the middle |
| `TransitionExportTest` | 4 | Frames of an export read back at chosen moments. With a fade through black between two clips the bright quarter is dimmer half way into the fade, nearly black on both sides of the join, and bright again after; with a fade through white the dark quarter is nearly white at the join; a transition after the last clip darkens the project's end; without a transition the join is a straight cut. The second clip starts part way into its file, which is what shows that the fade follows the project's clock |
| `ClipTextExportTest` | 3 | Large letters are put over one quarter of a still picture and the brightness of that part of exported frames is read back: white letters over the dark quarter make it brighter during the text's time and not before or after, while another quarter does not change; a text on a second clip shows at its own clip's time; black letters over the bright quarter make it darker |

After the tests, the same job installs the **minified** build and walks through it from
outside (`tools/minified-walk.py`, through `adb` alone): a sound is put on the phone, the app is started, the sound is listed, played (Android's own record of media sessions says so) and paused at a media key, each of the four modes and Settings is opened, and a crash is looked for after every step.
Result: on all eleven emulator jobs, Android 8.0 to 17 and the small screen. Nothing else of the minified build is tested, and the
instrumentation tests cannot run against it (they reach into classes minifying removes).

The emulator job is allowed to fail without failing the run, so that an emulator that
will not start cannot hold back the APK. Its result therefore has to be read in its own
log, under `===== INSTRUMENTATION TEST RESULTS =====`.

## 3. Checks on every build

| Check | What it guards | Result |
|---|---|---|
| `tools/static-check.py` | Project structure; no logging, network classes or web views in the code; no `INTERNET` permission in Drifter's manifests | 0 errors |
| `tools/check-contrast.py` | Text contrast of all 12 themes (WCAG AA); for the six with an ambience, primary text (7), secondary text (4.5) and the accent (3) also over the background mixed 0.16 towards each colour the ambience is drawn in | 0 failures; tightest over an ambience: secondary text at 5.26 (Cybernetic) |
| Kotlin compiler | Warnings | 0 |
| `:app:assembleRelease` | The minified build compiles: R8 with every library's keep rules | Builds |
| `:app:lintDebug` | Android Lint over every module; errors fail the build | 0 errors, 6 warnings (listed in `feature-completion.md`, phase 13) |
| `tools/check-manifest.py` | The built app's final permissions and exposed components, debug and release, against a written list | Both pass |

## 4. What testing found

| Found by | What | Outcome |
|---|---|---|
| `LargeTextWithMediaTest`, 320 dp screen (2026-12-30) | At the largest font size the Video Editor's controls were taller than the screen: the tools' row and the panels below it were off the screen and nothing scrolled, so a clip's tools could not be reached at all | The controls scroll where they would leave the picture less than 96 dp; on other screens nothing changes |
| `LargeTextWithMediaTest`, Android 10 to 14 (2026-12-30) | An eight-second clip's label "0:08" did not fit its block in the timeline at the largest font size and lost its end | A label that does not fit its block is left out; the length is in the block's spoken description and the selected clip's line |
| `LargeTextWithMediaTest`, every emulator (2026-12-30) | With a file that names no artist, "Unknown artist" and the artist-and-album line are shortened in the mini player, Now Playing and the queue | Left as it is and said: that line stands where names stand and is one line by design |
| The same test's failure message (2026-12-30) | The Video Editor's home described the editor as it was before its tools: "Not built yet: effects, transitions, text and overlays, speed…" | The text says what the editor does now |
| `LargeTextTest`'s new check, 320 dp screen (2026-12-30) | At the largest font size the explanation under "Screen recorder" on the Video Editor's home lost its end: it was allowed four lines and needed five | The explanations under the editors' home rows have no line limit |
| The whole run, Android 10 (2026-12-30) | A test's preparation failed with `OutOfMemoryError` ("growth limit 16777216"), every test after it too, and the run hung: that emulator image gave an app 16 MB, where a phone with this screen must give at least 112 MB, and the tests had grown past it | The script now states the memory in the emulator's settings and prints what Android reports (a 576 MB heap; 192 MB for an ordinary app on the images that set a limit). Not a defect in the app; whether the app's memory grows more than it should over a long session is not measured |
| **The owner, on a phone (2026-12-31): the first report from one** | Every song of a folder of 54 was listed with the same cover. A track's picture was its album's, and Android makes one album of a folder of songs that name none | A track's picture is now the cover in its own file. `TrackArtworkTest` was written first and failed on every emulator from Android 10 on (nine jobs) for that reason |
| `SettingsTest`, the new fade slider, every emulator (2026-12-30) | A step slider in Settings that is set in one step, as a screen reader or a switch does ("set value"), showed the new value and saved the old one: the row handed over a number worked out when it was last drawn. A finger was not affected. It held for every step slider in Settings (artwork size, spacing, the video and look sliders) | **Fixed**: the value is read at the moment of letting go. The other sliders that act on letting go already did so |
| The Video Editor's preview, Android 10 and 11, four times in about fifteen runs (2026-12-30) | After several edits in a row the preview did not play: twice nothing moved after Play, with no error (Android 10, clip tools test); once the player reported `ERROR_CODE_TIMEOUT` (Android 10, the text test) and once `ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED` (Android 11, clip tools test), and did not play again when asked. No build concerned had touched the editor. The errors are raised inside Media3's `CompositionPlayer`; why is not known | **Remedied, cause open.** The preview replaces a player that fails by itself with a new one at the same place, at most twice running, then shows the library's own reason; Play after an error starts a new player; a player silent six seconds after Play is replaced once |
| Merged-manifest check (phase 13) | A developer preview screen, exported, in debug builds | Removed |
| Merged-manifest check (phase 13) | Two permissions added by the widget library (`ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`) | Kept at first; removed once the widget tests ran on every Android version and passed without them |
| Export tests on Android 15 and 16 (first run there) | **No export ever started on Android 15 or 16**: the foreground-service type was dropped by the support library's helper and Android refused the start, silently. Present since phase 8 | Fixed; both export tests pass on 15 and 16 |
| Export test on Android 10 (first run there) | A saved video was listed as 0:00 long | A scan is asked for; the length arrives |
| FLAC test on Android 8.0, three runs | That Android's encoder gives the sound without the block that must open the file; that Android opens no FLAC file whose description is marked as the last block; and the encoder never gives the last, shorter block of the sound (1570 frames were missing from the test's half second) | Drifter writes the opening itself from the first frame's heading, ending in an empty padding block, and writes the end of the sound itself as uncompressed blocks. The test passes there now: every sample comes back |
| Second-sound test on the small screen, first run | The press on Level did nothing: the message saying the sound had been put under lay over the foot of the screen, where that button is, and under the tests it stayed (Android keeps messages up longer while an accessibility service is connected) | A real nuisance for someone using such a service on a small phone, so adding a sound no longer shows a message: what the edit is made of and what is under it, with any conversion, is said in the editor's own lines, which stay |
| Preferences test on Android 14, once (2026-12-30) | "Nothing else moved" was false: between the test's two readings the app itself had cleared the saved "now playing" (the player saving a moment after an earlier test emptied its queue). And because that setting holds a character XML refuses, Gradle could not read its own results, so the job seemed to have run nothing | A fault in the test, not the app: it now leaves out the two settings the running app writes. The summary script takes such characters out, so a failure like this is shown as one failure |
| Export-after-leaving test, small screen, once (2026-12-29) | A video export started before pressing Home had not arrived in the library three minutes later. The same build's job, run again, passed in five seconds, as did every run before and the other nine emulators in that run | **Cause unknown.** Nothing in that change touched video export. Recorded, not explained: if it comes back, the export service's start as the app leaves the screen is where to look |
| Tempo test on the small screen | The press on Tempo did nothing: scrolling to a button in a sideways row does not scroll the page it is in | The test scrolls the page first. Not a fault in the app: a person scrolls |
| `LargeTextTest` on a 320 dp screen | At the largest font size two tab labels were cut again | Labels step down until the widest fits |
| Merged-manifest check (toolchain upgrade) | Media3 1.11 adds an exported activity for Android's Bluetooth | Kept: only the system can start it; listed with its reason |
| `LargeTextTest` on a 320 dp screen (toolchain upgrade) | With the new Compose, the Video tab's explanation lost its last lines | Message panels scroll when they do not fit |
| Export-engine tests on the Android 17 emulator | Every video export failed in the decoder (codec error 14). Three temporary tests ruled out the clip's length and whether a screen was in front; what differed from the app was the Android version the tests declared (17; the app declares 16) | The tests now declare 16 and pass. **Recorded as a block on raising the app's target to Android 17** |
| `ClipTextExportTest`, first run | The letters were drawn at the right place and time, but brightened the measured part by 37, where the test asked for 40: thin letters cover less than was guessed | The threshold is set from the measurement (25), and says so |
| The clip tools test, first run | It looked for the clip's description while a tool panel was open, where it was not shown | A real gap: the description (which clip, and what has been done to it) now stays in view under every panel |
| One Android 9 run | The tests gave no output for twenty minutes; stopped by hand, the re-run passed. Cause unknown | The script now stops a test run after 25 minutes and prints the last tests the emulator reports |
| `LargeTextTest` on Settings (new) | At 200 % three theme names were cut; on a small screen two settings names as well | They wrap |
| `LargeTextTest` on Android 17, with a video still in the library | At 200 % a video's size and length line was cut in the grid | It wraps |
| `VideoEndToEndTest` on Android 10 (new step) | With the subtitle options open over a video, no window had focus and a Back key press did not close them | **Open.** A tap beside the sheet closes it; recorded in `known-limitations.md` |
| The new tests against each other | The music home shows the queue while there is one, so a test that left music queued hid the library from the next | Tests empty the queue; noted that a queued track whose file is deleted stays queued until skipped |
| `SettingsTest` on Android 8.0 (toolchain upgrade) | The test found two Settings buttons (the pager had the next tab ready) | The test presses the first; not a fault in the app |
| Android Lint (phase 13) | 3 errors, 68 warnings | 0 errors, 6 warnings |
| Source audit (phase 13) | Equalizer preset deleted by a 24 dp cross, without asking | Full-size button with a confirmation |
| `LargeTextTest` (phase 14) | At 200 % font size the tabs "Audio edit" and "Video edit" both showed only their first word | Tab labels stop growing at 130 % |
| `LargeTextTest` (phase 14) | At 200 % font size row titles on both editors' home screens ended in "…" | They wrap, up to three lines |
| Emulator tests (phase 14) | Crashes | None |

Tests also failed for reasons of their own during phase 14 (a tap landing on the mini
player's Previous button on a 320 dp wide screen; an earlier export's "Saved" mistaken for
the new one; a hosted widget drawing its smallest layout until given a size). Each was a
fault in a test, corrected in the test.

## 5. What is not tested, and why

| Not tested | Why |
|---|---|
| Anything on a phone | No phone has been available to the development; the owner has the APK |
| How anything looks or sounds | Automatic tests cannot judge; nobody has seen the screen |
| Voice recorder, video recorder, text-to-speech | The emulator has no usable microphone, camera or speech engine |
| Screen recorder | Needs Android's consent dialog, which a test cannot answer, and a screen worth recording |
| Bluetooth, headphone unplugging, audio focus, calls interrupting, headset buttons | Hardware |
| Gapless playback, crossfade (not built), the equalizer by ear, visualizer timing, how any visualizer looks | Needs ears, eyes or measuring equipment; the app's own visualizers rest during the tests because the emulator's animations are off (their drawing is run by a test of its own) |
| Hardware decoding and encoding, HDR, 4K, files from real cameras and phones | The emulator's codecs are software and small |
| MP3, AAC, OGG, Opus playback; H.265; subtitles of any kind on screen | No test file is generated for them yet (WAV and FLAC are played; see `format-compatibility.md`) |
| Picture in picture, the music playlists' pages, the ten carousel styles, the video recorder | No test opens them yet; their logic is unit-tested where it is pure |
| The widget on a real launcher; its buttons other than Play | Only a test host was used |
| Android Auto | Needs a car or the Desktop Head Unit |
| TalkBack, keyboard and controller use | Needs a device and a person |
| Font sizes in dialogs, export setup, the video recorder, the music library's inner pages, the widget's settings | Not yet surveyed |
| Android 8–13, 15 and 16; tablets, foldables, small phones | One emulator configuration is run; an early run happened to use a 320 dp wide screen, where the tests of that time passed |
| The queue restored after the app is killed | A test cannot kill its own process; rebuilding the screen is tested instead |
| The minified build beyond the walk through it (editing, export, recording, video, widgets) | The instrumentation tests build the app's and the libraries' classes themselves, and minifying removes what the app does not use; keeping all of that would not be the app that is published |
| Performance, memory, battery, heat, start-up time, large libraries | Nothing measured: see `performance-report.md` |

## 6. How to repeat it

- Unit tests: `./gradlew :core:common:test :media:dsp:test`, or `tools/verify-pure.sh`.
- Emulator tests: `tools/run-emulator-tests.sh` on Linux with the Android SDK and KVM.
- On a phone already connected: `./gradlew :app:connectedDebugAndroidTest
  :media:export:connectedDebugAndroidTest`. Read "Instrumentation tests" in
  `build-and-release.md` first: the tests add and remove a few files named "Drifter test …"
  and change the font size for a moment.
- By hand: the numbered checklist at the end of `feature-completion.md`.
