# Final delivery: what was asked for and what there is

Updated 2026-12-29 (UTC), at the end of the fifteen phases of the specification
(`product-spec.md`, section 23). Every line of the specification's deliverables list is
here with its true state.

**Read this first.** Drifter today is a working first version of the four modes, not the
complete product the specification describes. It builds, it is tested on an Android
emulator, and the owner has run it on a phone, from which there is one report so far (wrong covers, fixed). The specification asks for "fully functional"
editors with dozens of tools each; what exists is the core of each editor, real and
tested as far as an emulator allows, with most of the advanced tools not built. Nothing in
the app is a placeholder: what is not built is absent, not faked.

States used:

- **Delivered**: it exists and does what the line asks.
- **First version**: it exists and works as far as tested, but covers only part of what
  the specification lists for it; the missing part is named.
- **Not delivered**: it does not exist, with the reason.

"Tested" always means by the automatic tests described in `testing-report.md`: unit tests,
and tests on Android emulators (versions 8.0 to 16 since the gap fixes that followed; see
`roadmap.md`). On a phone one fault has been reported and fixed; nothing has been confirmed there.

## The list

| # | Deliverable | State | What backs it; what is missing |
|---|---|---|---|
| 1 | Complete Android Studio project | **Delivered** | 21 Gradle modules, version catalog, wrapper; opens in Android Studio; builds in CI on every push |
| 2 | Fully functional Kotlin source code | **First version** | 136 Kotlin source files (and 32 of tests), no placeholders or simulated features (`CLAUDE.md` §2). "Fully functional" is true of what is built, not of the whole specification: see lines 6–9 |
| 3 | Native processing source code where applicable | **Not delivered: not applicable so far** | There is no native (C/C++) code. Audio processing is Kotlin; video goes through Android's codecs and Media3. Native code would come with an FFmpeg-based decoder or stabilisation, neither built |
| 4 | Original Drifter application branding | **Delivered** | Name treatment, mark, adaptive and monochrome launcher icon, 44 original icons, 12 palettes; nothing copied (`third-party-licenses.md`, "Original work"). Rendered and inspected off-device, never seen on a phone |
| 5 | Complete four-mode navigation system | **Delivered** | Four tabs in the fixed order, swipe between them, a history per mode. Order, opening, rebuild and rotation tested on the emulator (`LaunchSmokeTest`) |
| 6 | Fully functional Music Player | **First version** | Library, playback, queue, background service, equalizer and effects, sleep timer, speed and pitch, A–B repeat, lyrics, carousel home, Now Playing, search, playlists, Android Auto browsing. Scan, search, play, pause and Now Playing tested end to end on the emulator. A fade between tracks (out, then in) is built and its rules tested, unheard; loudness between tracks from ReplayGain tags is built and measured on the emulators. A track's details can be edited in Drifter (the file is not written), tested through the screen. Missing: a crossfade with both tracks heard at once, parametric equalizer, writing tags into files, multi-select, and more (`CLAUDE.md` §28, items 4–5) |
| 7 | Fully functional Music Editor | **First version** | One track: waveform, selection, trim, cut, silence, duplicate, copy and paste, reverse, volume, normalize, fades, tempo, pitch and an equalizer for the whole sound, markers, smoothed cuts, other sounds joined to the end, one sound mixed under the whole, undo, preview, export (M4A, FLAC, WAV). Decode and export tested sample-exactly on the emulator; tempo, pitch, the equalizer, smoothing, joining and the mix measured there, never heard. Missing, and it is still much of the specification's list: more than two sounds at once, effects other than the equalizer, long crossfades, MP3 (no encoder on Android) and OGG output |
| 8 | Fully functional Video Player | **First version** | Library, player, gestures, subtitles (tracks and files), picture sizes, speed, A–B repeat, picture in picture. Listing and playing tested on the emulator. Playlists, and a subtitle file's timing kept with its video, both tested through the screen. Missing: picture enhancement, background audio, screenshots, chapters, frame stepping, seek previews |
| 9 | Fully functional Video Editor | **First version** | One track of clips: add, split, trim, mute, duplicate, reorder, remove, undo, picture shape, joined export; per clip volume, sound fades, speed, turn, flip and crop; fades through black or white between clips and at the end; text on the picture; a preview that plays the export's own description, moved one picture at a time. Each tool is measured on exported frames or samples on the emulator. Missing, and it is still much of the specification's list: extra tracks and layers, images, transitions in which two clips are seen at once, picture effects, fonts and animated text, colour, stabilisation, keyframes |
| 10 | Comprehensive media library management | **First version** | Music: tracks, albums, artists, genres, folders, favourites, playlists (with M3U import and export), duplicates, hidden tracks, excluded folders. Video: tabs, folders, search, sort, hidden, favourites. Video playlists (one kind of list, also for "custom collections"), tested through the screen. Track details edited and albums renamed in Drifter. Missing: writing tags into files, custom artwork, file operations, batch actions |
| 11 | Professional audio enhancement system | **First version** | Software 10-band equalizer with presets, preamp, bass, treble, balance, width, mono, limiter; the maths is unit-tested (15 tests). Loudness between tracks from the files' ReplayGain tags, measured on the emulators. Never heard. Missing: parametric equalizer, virtual surround, per-output presets |
| 12 | Real-time audio visualizers | **First version** | All twelve styles, driven by the sound actually played; analysis unit-tested on tones (27 tests), the moving styles' arithmetic too (7), and each style drawn by a test into a picture of its own. The visualizer can have the screen to itself (opening, closing and its words for resting are tested). Never seen by anyone. Missing: settings for particle density and rotation speed |
| 13 | Functional lyrics system | **First version** | Embedded, imported `.lrc`/`.txt` and typed lyrics, synchronised scrolling, offset. Parsing unit-tested; the screen untested. Missing: automatic pickup of `.lrc` files beside the audio, fonts |
| 14 | Functional subtitle system | **First version** | Text tracks in the video and SRT, WebVTT, ASS/SSA and MicroDVD files, delay, encodings, appearance. Parsers unit-tested; nothing shown on a screen in a test. Missing: picture subtitles, fonts, two at once |
| 15 | Voice Recorder | **Delivered, untested on any device** | WAV or M4A, pause, level meter, background recording, recovery after a kill. Only its file logic is unit-tested: the emulator has no usable microphone |
| 16 | Video Recorder | **Delivered, untested on any device** | CameraX: front and rear, sizes, focus, zoom, exposure, light, pause. No test: needs a camera |
| 17 | Screen Recorder | **First version, untested on any device** | Full screen with optional microphone, sizes, frame rates, countdown, pause. Missing: sound from other apps, floating controls, touch marks |
| 18 | Text-to-Speech system | **Delivered, untested on any device** | Uses the phone's own speech engine and only voices that work without a network; makes a WAV or M4A. Text splitting and voice choice unit-tested; no speech has been made |
| 19 | Audio and video conversion tools | **First version** | Video to MP4 (H.264, or H.265 where the phone can), resized, re-encoded or sound only as M4A; sound to M4A, MP3 (Drifter's own encoder, a first version), FLAC or WAV. H.264, M4A, MP3, FLAC and WAV tested on the emulator. Missing: OGG, MKV, WebM, batch conversion |
| 20 | Non-destructive editing system | **Delivered** | Projects only point at their sources; every edit returns a new project; originals are opened for reading only. Tested: originals unchanged after edit and export (`EditAndExportEndToEndTest`) |
| 21 | Reliable project saving and recovery | **Delivered** | Atomic saves with the previous good save kept. Tested on the emulator: a damaged save falls back to the one before (`ProjectStoreTest`) |
| 22 | Functional background export system | **Delivered** | Queue in the database, foreground service, real progress, cancel, history, validation of the finished file. Two exports run end to end through it on the emulator. The notification and running in the background are untested |
| 23 | All 12 premium themes | **First version** | Twelve palettes with their own shapes and motion, all passing the AA contrast check; six of them with a moving ambience behind the four modes (scan lines, aurora, water, embers, stars, grain), faint by a tested rule and checked for contrast. Missing: ambience behind the other screens. Never seen on a screen |
| 24 | Complete personalization system | **First version** | Themes, chosen accent colour, corner roundness, carousel styles, visualizer settings, widget settings, performance modes, theme ambience on or off, a background picture of the user's under a shade that keeps the words readable, a text size of Drifter's own on top of the phone's, looks saved under a name, and the first look gone back to in one step. Missing: a font of Drifter's own |
| 25 | Fully functional Android home-screen widgets | **Delivered, on an emulator only** | One resizable widget with five layouts (2 × 1 to 4 × 4) and per-widget settings. Tested in a test host: draws at three sizes, shows the title, Play starts playback. Never placed on a real launcher |
| 26 | Accessibility implementation | **First version** | Spoken names on controls, no state by colour alone, non-gesture alternatives, contrast checked, reduced motion. Tested: no label cut off at 200 % font size on the four first screens. Not met: high-contrast mode, 48 dp widget buttons, keyboard navigation. Never tried with TalkBack |
| 27 | Security implementation | **Delivered** | No internet permission (checked in the built app and on the emulator, where Android refuses it a socket), no logging, immutable pending intents, size-capped parsers, exported components checked against a list in CI. Two library permissions kept and documented |
| 28 | Performance optimizations | **Designed, not measured** | Design choices and performance modes are in `performance-report.md`. No measurement of any kind exists |
| 29 | Comprehensive CLAUDE.md | **Delivered** | 28 sections, current to this phase |
| 30 | Project documentation | **Delivered** | `README.md` and the `documentation` folder (this file, the completion, testing and performance reports, known limitations, formats, licences, installing, building) |
| 31 | Automated tests | **Delivered** | 684 unit tests and 150 emulator tests on ten Android versions, all passing, run on every push |
| 32 | Debug APK | **Delivered** | Built by CI on every push to `main` and published at the link in `installation.md` |
| 33 | Release build configuration | **Delivered, unsigned** | Minified and resource-shrunk; compiles in CI, and on the emulator it installs, starts without crashing and shows its four tabs (nothing more of it is tested). No signing key exists: the owner deferred it, and how to add one is in `build-and-release.md` |
| 34 | Installation instructions | **Delivered** | `installation.md` |
| 35 | Build and compilation instructions | **Delivered** | `build-and-release.md` |
| 36 | Media format compatibility matrix | **Delivered** | `format-compatibility.md`; each row marked tested on the emulator, expected but untested, or not available. Most rows are "expected" |
| 37 | Third-party dependency and license documentation | **Delivered** | `third-party-licenses.md` |
| 38 | Performance and testing reports | **Delivered** | `testing-report.md`; `performance-report.md`, which reports that nothing was measured and how to measure |
| 39 | Verified feature completion report | **Delivered** | `feature-completion.md`: every feature with Implementation, Testing and Verification; "verified" only where a test that ran proves it |
| 40 | Documented known limitations | **Delivered** | `known-limitations.md` |

## Counted

Of 40 lines: 23 delivered (five of them with the caveat written in their state: untested
on any device, on an emulator only, or unsigned), 15 as a first version with the missing
part named, 1 designed but not measured, 1 not applicable so far. None is marked delivered
on the strength of code alone where a test could have been run and was not.

## What stands between this and the specification

In the order the specification ranks its priorities:

1. **A phone.** Everything about real hardware and everything judged by eye and ear is
   unknown. The checklist is at the end of `feature-completion.md`.
2. **The editors' tools.** The Music Editor and Video Editor have their foundations
   (non-destructive projects, undo, preview, export), their cuts and a first set of tools
   (video: clip volume, fades, speed, turn, flip, crop, fades between clips, text; sound:
   tempo and pitch, FLAC). Extra tracks, effects, overlapping transitions, colour and the
   rest are still the largest body of unbuilt work, and several need the project model
   extended first.
3. **The players' remaining features** (crossfade, ReplayGain, picture enhancement,
   playlists for video, tag editing).
4. **Looks**: theme ambience, four visualizer styles, custom backgrounds and fonts.
5. **Measurement** of everything in `performance-report.md`.

The full ordered list is `CLAUDE.md` §28.
