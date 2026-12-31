# Roadmap

Written 2026-12-29 (UTC), after the specification's fifteen phases, on the owner's
instruction: "Fix all known gaps and limitations, then continue to build 1-4". This is the
order of work and the state of each part. `known-limitations.md` stays the list of what is
true of the app today; this file says what is being done about it.

Every limitation falls into one of three kinds:

- **Fixable here** — code or tests that CI and the emulators can check. These are worked
  through below.
- **Needs a phone or a person** — nothing written here can settle it: how things look and
  sound, real decoders and encoders, Bluetooth, microphone and camera, launchers, TalkBack,
  every measurement of speed, battery, memory and heat. They stay listed as limitations
  until someone has tried them, and are not marked done by any amount of code.
- **Needs the owner** — a signing key (asked once; the answer was to finish the app first).

## Stage A — gaps (before any new building)

| Step | What | State |
|---|---|---|
| A1 | The two permissions the widget library's WorkManager adds are removed; the manifest check forbids them | done, see below |
| A1 | Emulator tests on Android 8.0, 9, 10, 12, 13, 14, 15, 16 and on a small screen, not Android 14 alone | done, see below |
| A1 | "Play next" plays next with shuffle on; tracks added to the queue land after the playing one | done (logic verified; player wiring builds) |
| A1 | Pitch is remembered between sessions | done (builds) |
| A1 | A video reached with next/previous continues where it was left | done (builds) |
| A1 | Picture-in-picture grows out of the video's place on screen | done (logic verified; builds) |
| A2 | Toolchain to current stable: AGP 9.5.3, Gradle 9.6.0, Kotlin 2.4.21, Compose 1.13, Media3 1.11.2 and the rest (`CLAUDE.md` §5, §6). `CompositionPlayer` is now usable | done |
| A3 | Android 17: why two export-engine tests failed on its emulator | found: they were built targeting Android 17. The app (target 16) passes all 38 tests there. Raising the target is blocked until the decoder failure it brings is understood |
| A3 | A test that leaves the app during an export | done; passes on Android 10 to 17 |
| A3 | Move off the APIs the new libraries deprecate (sliders, tab rows, sheet state, test rules, Transformer's sequence builder, two Media3 overrides) | done: 0 warnings, all tests pass |
| A3 | Database version 5: saved subtitle delay, video playlists' tables | done in C3.3. What else stage C needs in the database comes with the code that uses it |
| A3 | Android 14 "selected photos and videos" access handled | done (rule verified; screens build) |
| A3 | Voice search ("Play … on Drifter") | pending |
| A3 | Tests that open the Video Editor, equalizer, lyrics, subtitle options; largest-font check on Settings and Exports | done; they found cut theme names, cut settings names on a small screen, and a Back key that does not close a sheet over video on Android 10 |
| A3 | Largest-font check on the remaining screens | pending |
| A3 | Instrumentation tests against the minified build, not only starting it | closed another way (D1.11): the tests cannot run against it; it is walked through from outside |
| A3 | Settings search; queue drag and drop; custom shuffle done above | done (2026-12-31) |
| A3 | A high-contrast option | done (colours verified; switch verified on emulators; looks unseen) |
| A3 | Widget buttons at 48 dp | not done: needs a launcher to look at (see `known-limitations.md`) |
| A3 | Performance modes that reach preview quality and export effort, once there is a cheaper way to offer | with C1 |

### Stage C1 in steps (Video Editor tools)

| Step | What | State |
|---|---|---|
| C1.1 | Rules for clip volume, sound fades, speed, turn, flip and crop: model, editing functions, timeline arithmetic, project file, export canvas | done: 21 unit tests |
| C1.2 | Export applies them: `Crop`, `ScaleAndRotateTransformation` (a flip is a scale of −1), `EditedMediaItem.Builder.setSpeed`, and Drifter's own `ClipGainProcessor` (Media3's `GainProcessor` wraps round above a gain of one) | done: 8 emulator tests measure the exported picture and sound, passing on Android 8.0 to 17 |
| C1.3 | Preview shows them, and the editor has controls. `ProjectPreview` now plays the same composition as the export through Media3's `CompositionPlayer`; panels for speed, sound (volume, fades) and picture (turn, mirror, flip, crop by four sliders, reset) | done: the preview plays on the Android 10 to 17 emulators; a test sets the tools through the screen and exports a clip at double speed. Not exercised on Android 8.0 and 9 (the editor tests cannot add their video there) |
| C1.4 | Transitions between clips: fade through black, fade through white, 0.2 to 4 s, per join, and at the project's end; rules, composition, a panel | done: 14 unit tests; 4 emulator tests measure exported frames (Android 9 to 17; on 8.0 three of the four, the fourth gets no frame to look at); a test through the screen. A crossfade, slide, wipe and the like need overlapping sequences: not built |
| C1.5 | Text on the picture: words on a clip, with when they show, where, size and colour; rules, composition (`ClipTextOverlay`), a panel | done: 15 unit tests; 3 emulator tests measure exported frames (drawn where put, only during its time, on a later clip at that clip's time, in its colour); a test through the screen types, changes and removes words. Fonts, animation, dragging on the picture and text across a join are not built |

### Stage C2 in steps (Music Editor tools)

The Music Editor's rules are one renderer (`AudioRenderer`) used by preview, export and
measuring, so a tool is built there once. Each step: rules test-first, then the export
measured on the exported samples, then the control with a test through the screen.

| Step | What | State |
|---|---|---|
| C2.1 | FLAC output: lossless, by the phone's encoder, with the sound's length written into the file afterwards | done: 12 unit tests; an emulator test exports an edit as FLAC, reads the length from the file, decodes it with Android and compares every sample; measured on every emulator from Android 8.0 to 17 |
| C2.2 | Tempo and pitch of the whole edited sound: tempo without changing pitch, pitch without changing tempo, as a last stage so the cuts and their positions stay as they are | done: 19 unit tests (a stretcher and a resampler, pure); 2 emulator tests measure the exported samples (twice the tempo: half as long at the same pitch; an octave up: as long, twice as high); a test through the screen sets the tempo, undoes and redoes it and exports. Not built: a speed for one part only. Not known: how it sounds to an ear, and whether a slow phone keeps up in the preview |
| C2.3 | Effects that keep the length: the player's equalizer chain applied to an edit; smoothing (a short crossfade) at cuts | done: 23 unit tests; 2 emulator tests measure exported samples (the 1 kHz band at -12 dB makes a 1 kHz tone a quarter as loud; a cut from crest to trough has no step); a test through the screen sets the equalizer from one of its settings and a slider, takes it off, undoes, and switches smoothing. Not built: other effects, an equalizer for a part only. Not known: how either sounds to an ear |
| C2.4 | Joining files: an edit made of several sources, which the model (one source) must be extended for | done: 18 unit tests; 2 emulator tests on exported samples (a mono sound at half the rate joined to a stereo one comes out at the right length and pitch in both channels, with the first sound exact; a joined file that has changed is refused by name); a test through the screen adds a second library sound, undoes, redoes and exports. Not built: adding anywhere but at the end, removing a file, relinking. Not known: how a converted sound sounds |
| C2.5 | A second track mixed under the first (music under a voice) | done: 14 unit tests; an emulator test on exported samples (from where the second sound is put, what is added to each channel is that sound at its level, and before it nothing changes; a changed file is refused by name); a test through the screen puts a library sound under the first, sets its level, repeat and fades, removes it, undoes and exports. It is one sound under the whole, not a mixing desk. Not known: how the mix sounds |
| — | MP3 output | done as a first version, by an encoder written for Drifter at the owner's word (2026-12-31): constant bit rate, spare bits carried between frames, short windows for sharp starts, sum-and-difference stereo, read back by ffmpeg's and Android's decoders; not listened to |
| — | OGG (Opus) output | possible on Android 10 and later with the phone's encoder once C2.2's resampler exists (Opus wants 48 kHz); after C2.2 |

### Stage C3 in steps (player features)

The player's sound goes through one processor of Drifter's own, which Media3 tells where
in which track each stream begins. What changes loudness per track (a fade, ReplayGain)
is built there, as pure rules first. What needs stored data comes with one database
version.

| Step | What | State |
|---|---|---|
| C3.1 | Fade between tracks: a track played to its end goes down over its last seconds and the next comes up, 0 to 12 s; exact to the sample in the player's processor | done: 14 unit tests (the curve, when a track "follows", streams announced without sound); a setting with a test (set by its slider, remembered); an emulator test plays a track that follows itself with the fade set and sees it go on playing. **What is heard is not measured**: the emulator cannot listen. Not built: a crossfade in which two tracks are heard at once (needs a second player), fades on pause and play |
| C3.2 | Loudness between tracks from the files' ReplayGain tags: off, every track, every album; read as the player announces each track, applied from its first sample; never turned up past full scale | done: 20 unit tests (reading the figures, the factor, the glide); a setting with a test (chosen, remembered); **measured on the emulators**: of two FLAC files with the same tone, the one tagged -12 dB is heard at a quarter and the next as recorded, and with the setting off both as recorded. Tested with FLAC only: MP3 and M4A tags go through the same code but no test file carries them. Not built: a preamp, measuring files without figures |
| C3.3 | Database version 5, hand-written migration: video playlists (which are also the specification's custom collections) and a subtitle file's timing kept with its video | done: 7 unit tests (names, add, take out, move, what is shown, the summary); the migration tested from a version 1 and from a version 4 file with data; a playlist made from a video's menu, played from, emptied and deleted through the screen; the timing set, the player left, and found again, through the screen (Android 10 to 17). Not built: dragging to reorder, adding several videos at once, a video twice in one playlist, saving a playlist as a file |
| C3.4 | Track details edited in Drifter (title, artist, album artist, genre, year, track number), kept in the app's database (version 6) and shown in every list, group and search; the files are not written | done: 9 unit tests (the overlay, what counts as an edit, numbers refused in words); the migration tested from versions 1, 4 and 5; through the screen a track is given a new title and artist, shows them, is found by them in search, and is put back (Android 10 to 17); the library's own reading of the phone keeps an edit when the file's row is written again. Not built: the album's name, artwork, editing several tracks at once, writing the details into the file |
| C3.5a | An album renamed as a whole in Drifter (by Android's album id; database version 7): the album list, the open album's heading and search follow; tracks, their order and artwork unchanged; no file written | done: 2 unit tests; the migration tested from version 6; an album renamed, listed and opened under the new name and put back, through the screen (Android 10 to 17); the library's own reading of the phone keeps the name when a track's row is written again. Not built: moving one track to another album, artwork |
| C3.5b | A sleep timer for the video player: a chip that says what is left, a sheet with Off and eight lengths; the video is paused when it is over; closing the player ends it | done, verified on the emulators |
| C3.5c | Steps of one frame in the video player, forward and back; a playing video is paused first | done, verified on the emulators (the player's place; not the picture on screen) |
| C3.5d | A picture saved from the video player to Pictures/Drifter as a new JPEG, read from the file at its own size; said in the player | done, verified on the emulators (the moment told by the picture's brightness; never written over) |
| — | Writing tags into the music files themselves | not built: it overwrites the user's files, which the rules allow only with an explicit yes each time, and needs writers for three tag formats. C3.4 gives the edit without touching a file; the owner can ask for the files to be written |

### Stage C4 in steps (looks)

Nothing here can be looked at from this workspace. Each step is rules test-first, then the
drawing, then a test that draws into a picture of its own and measures what can be measured.

| Step | What | State |
|---|---|---|
| C4.1 | The four remaining visualizer styles: Cybernetic, Particles, Rotating vinyl, Light waves | done: 7 unit tests; 3 emulator tests draw all eleven drawn styles (each draws, follows the sound; the moving ones move; a record stops). Never seen |
| C4.2 | Theme ambience: scan lines, aurora, water, embers, stars and grain behind the four modes of the six themes that name one; never more than 0.16 of the background; a setting; resting under the visualizers' rules | done: 8 unit tests; the contrast script checks text over each ambience; 4 emulator tests (each kind draws, moves and stays within the rule; the app's own layer is on screen behind a mode and goes when switched off; the switch is remembered). Never seen by anyone |
| C4.3 | A background picture of the user's behind the four modes: chosen in Android's chooser, only read, under the smallest shade at which text keeps 4.5 and the accent 3 over every part of it; in the ambience's place; not in high contrast | done: 13 unit tests (the rule on all twelve themes; the crop); 4 emulator tests (every theme's shade for a bright, a dark and a half-and-half picture made by the test, and what is drawn measured point by point; crop to fill; a large and an unreadable file; the Settings row). Not reached by a test: the chooser, and so the app's own layer with a picture chosen. Never seen by anyone |
| C4.4a | A text size of Drifter's own (85, 100, 115, 130 %) on top of the phone's font size, together never past twice the normal size | done: 6 unit tests; an emulator test that the words on screen really are larger, that the choice is remembered and that it is put back. Widgets and notifications keep the phone's size |
| C4.4b | The visualizer with the screen to itself, opened from Now Playing in its place, closed by its button or Back, saying why when nothing moves | done: an emulator test draws every style at a full screen's size; the end-to-end test opens it, reads why it rests (animations are off on the emulator) and the name of what plays, and closes it both ways. Never seen moving on a screen |
| C4.4c | Saved looks: the theme, accent, corners, ambience, text size and background picture kept under a name; taken up in one step, renamed, deleted | done: 10 unit tests (names, the limit of twelve, the look in use, lenient text, when a picture's access may be given back); an emulator test saves the look in use, changes theme and text size, takes the look up again and sees both back, renames it and deletes it. Stage C4 is done |

## Stage D — the known problems and limitations, sorted (30 December)

The owner asked for every known problem and limitation to be fixed before building goes
on. `known-limitations.md` was read through and each entry put in one of three lists.
Only the first list can be worked off from here; it comes before the rest of stage C.

### D1 — can be fixed from here

| Step | What | State |
|---|---|---|
| D1.1 | The record itself: `known-limitations.md` said things that were no longer true (skipped tests, Android 17 "not tested", a subtitle file's timing "not remembered", the Video Editor described as it was before its tools) | done |
| D1.2 | A track in the queue takes its new details when it or its album is edited, also while it plays | done, verified on the emulators |
| D1.3 | Android 11 as an emulator run | done |
| D1.4 | A subtitle file's lines up to 0.2 s late: the position is published twenty times a second while a file is shown (0.05 s) | done, builds (not measured) |
| D1.5 | Loudness figures in an ID3 tag (the kind MP3 files carry) measured, not only FLAC comments | done, verified on the emulators (Android 8.1 and later) |
| D1.6 | Music Editor: the waveform's zoom kept when the library's list was shown in its place; the playhead slider moved once, when let go, while the sound plays | done, builds |
| D1.7 | The largest-font check on more screens | done: the voice recorder, text-to-speech, the screen recorder; and with a sound or a video open Now Playing, the queue, the equalizer, the lyrics, the sound editor, the video player and its sheets, the Video Editor and its panels. It found three things, all fixed (D1.7b to d). Left: dialogs, export setup, the video recorder, the music library's inner pages |
| D1.7b | On a small screen at the largest font size the Video Editor's controls were taller than the screen and the lowest could not be reached | done: they scroll where the picture would be left less than a strip |
| D1.7c | A clip's length label in the timeline lost its end in a narrow block | done: left out where it does not fit (the length is in the clip's spoken description and its line under the timeline) |
| D1.7d | The Video Editor's home said transitions, text and speed were not built | done |
| D1.8 | "Play next" under shuffle shown to be obeyed by the real player, not only by the ordering rule | done, verified on the emulators |
| D1.8c | The Android 10 emulator gave the app 16 MB of memory (the tests ran out of it); the script now states the memory and every job's log says what Android reports | done |
| D1.8d | On a narrow screen at the largest font size the explanations under the editors' home rows lost their end (found by the new font check) | done |
| D1.8b | The Video Editor's preview failing by itself on emulators (nothing after Play; a timeout; a drawing failure): a new player takes the failed one's place, at most twice running | done as a remedy; the cause inside the library is not known |
| D1.9 | The Video Editor's timeline draws every clip; only those in view should be | done: only the clips on screen or within a screen's width of it are drawn; verified on the emulators with a timeline several screens long |
| D1.10 | Rounded widget corners on Android 8 to 11 (shape drawables) | done another way (2026-12-31): the rounded background is a picture drawn by Drifter in the widget's colour and opacity, because a tinted shape cannot be see-through there; the Play button's disc likewise. The corners are looked at by a test in a widget host on the emulators; a real launcher has not been seen |
| D1.11 | The instrumentation tests against the minified build, not only starting it | done another way: the tests build the app's and the libraries' classes themselves, which minifying removes, so they cannot run against it without keeping what would make it another app. Instead every emulator job walks through the minified build from outside: a sound is put on the phone, the app is started, the sound is listed, played (Android's own record of media sessions says so) and paused at a media key, each of the four modes and Settings is opened, and a crash is looked for after every step (on all eleven emulator jobs, Android 8.0 to 17 and the small screen) |
| D1.12 | A message at the foot of the screen lies over a page's lowest buttons and stays long with an accessibility service on | done another way: every message has a button that closes it, and a new one takes the place of one still showing; verified on the emulators. A picture saved from a video is said in the player itself. The other successes (added to a playlist, playing next) are still messages |
| D1.13 | Features the limitations list names as missing and the roadmap already holds: the video player's sleep timer, frame stepping and saved still (C3.5b to d), settings search, queue drag and drop, project thumbnails, embedded artwork | the player's three, a search in Settings and each track's own cover (the last reported from the owner's phone) dragging a row of the queue and a picture beside each saved project are done (2026-12-31) |

### D2 — needs a phone or a person (nothing here can be closed from this workspace)

Everything marked "never run on a phone", "nobody has heard" or "has not been seen":
real decoders, encoders, cameras, microphones, Bluetooth and launchers; how every
screen, carousel, visualizer and widget looks; how fades, tempo, the equalizer and a
mix sound; TalkBack, keyboard and controller use; every figure for speed, battery,
memory and heat; the widget's size thresholds and its buttons under 48 dp; the
selected-videos screens (a test cannot take a permission away); the Back key over
the subtitle options on Android 10 (seen only through the test tool); the two
failures that happened once or twice and were not explained (an export after leaving
the app, the preview's start on Android 10: a remedy is in, the cause is not known).

### D3 — waits for a decision or for something outside the project

| What | Waits for |
|---|---|
| A signed release, and updates that install over the last build | the owner: a signing key (offered, deferred) |
| Writing edited details into the music files | the owner: it overwrites the user's files and needs Android's per-file consent |
| targetSdk 37 | the cause of the Android 17 decoder failure (`CLAUDE.md` §6) |
| Kotlin 2.5, Room 3 | their own risk; nothing in the app needs them |
| Lyrics files beside the music, a subtitle file found beside its video, system brightness read, one app recorded instead of the screen | Android does not allow them to an app without all-files access or at all |

## Stage B — cannot be done from here

Kept in `known-limitations.md`, each with the reason: everything under "needs a phone or a
person" above; Android's own rules (consent before every screen recording, no reading of
files beside a video or a song without all-files access, six hours of background work a
day on Android 15+); formats Android's decoders do not have. A release signing key and a
stable debug key are the owner's to create or approve.

## Stage C — building, in the owner's order

1. **Video Editor tools**: clip volume and fades, speed, crop/rotate/flip, transitions,
   text. **Done as named** (the five steps in the table above, 2026-12-29), each in the
   rules, the export, the preview and on screen, each measured on exported files. What
   the specification lists beyond them is still not built and stays in `CLAUDE.md` §28
   item 9: more tracks, pictures and slideshows, overlapping transitions, effects and
   colour, keyframes, stabilisation, background music and voice-over, proxies.
2. **Music Editor tools**: joining files, crossfades and smoothing at cuts, effects and
   equalizer, speed and pitch, multi-track mixing, more output formats. **Done as a first
   whole version of each** (the five steps in the table above, 2026-12-30): FLAC; tempo
   and pitch; the equalizer and smoothing at cuts; joining files; one sound under the
   edit. Left, and in `CLAUDE.md` §28 item 8: more than two sounds at once, other
   effects, long crossfades, OGG output (possible). MP3 has since been built
   (Drifter's own encoder, a first version).
3. **Player features**: crossfade, ReplayGain, video playlists, tag editing, and the
   players' other leftovers (§28 items 4–7).
4. **Looks**: theme ambience, the four remaining visualizer styles, a full-screen
   visualizer, custom backgrounds, fonts and saved themes. **Done as a first whole version
   of each but one** (the steps in the table above, 2026-12-30). Left: a font of Drifter's
   own, restoring the defaults in one step, a visualizer timing per sound output, and
   everything about how any of it looks, which nobody has seen.

**After stage C** (the four the owner named, each done as a first version): what can
still be done from here was D1.10 and the rest of D1.13 above, both done; what is left
is the leftovers in `CLAUDE.md` §28, in the specification's own priority order (done from them so far, 2026-12-31: a
sound project's moved file can be chosen again; a fade at pause and play;
bookmarks in the music player; markers in the Music Editor; steps of one frame
in the Video Editor; the time left for a running export; a level meter in the
Music Editor; MP3 files by Drifter's own encoder). Everything in D2 waits
for a phone or a person, everything in D3 for the owner.

Each step ends the way the phases did: pure logic written test-first, every CI job read
(the emulator jobs by their logs), and `feature-completion.md`, `known-limitations.md` and
`CLAUDE.md` brought up to date with what was and was not verified.
