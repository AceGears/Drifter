# Feature completion report

Updated 2026-12-30 (UTC), after spec phase 15, the last, and the first batch of the roadmap's stage D. All fifteen phases are done, each as a first version with its gaps named; `final-delivery.md` sets the result against the specification's list of deliverables.

**How to read this.** "Implementation" says whether the code exists. "Testing" says what was
run. "Verification" says whether there is a recorded result proving it works.

**The project builds.** Every push is compiled by GitHub Actions, which runs the unit tests
and publishes a debug APK (first green run: 52416923919; phase 5: 52431953493; phase 6: 52435241214; phase 7: 52439644837; phase 8: 52443457126; phase 9: 52447336239; phase 10: 52451632088; phase 11: 52456601306; phase 12: 52459748940; phase 13: 52465899908; phase 14: 52477675695; phase 15: 52484932154). From phase 13 each run also builds the minified release APK, runs Android Lint and checks the merged manifests.
**The app runs in CI on emulators of Android 8.0, 9, 10, 12, 13, 14, 15 and 16, and on a
small screen**, where 37 instrumentation tests start it and use it (see "Phase 14" and
"After the phases: gap fixes"). "Verified on an emulator" below means Android 14 unless
that last section says more. **Nothing has been run on a phone.** "Builds"
means the code compiles, not that it works; "verified on an emulator" means a test that ran
there asserts it, on Android's own software codecs and a generic device, not on a phone's. The words used are defined in
`CLAUDE.md` §25.

## Summary

| Area | Implementation | Testing | Verification |
|---|---|---|---|
| Music playback | Partial (playback, queue, background, equalizer and effects, sleep timer, pitch, A–B repeat, lyrics, carousel, Android Auto browsing, a fade between tracks, loudness from ReplayGain tags; no overlapping crossfade) | Unit tests for the audio maths and parsers. On an emulator: a sound put on the phone is scanned, listed, found by search, played, its position advances, it pauses; Now Playing and the queue open; the playback service accepts the app and starts silent | Audio maths verified; that journey **verified on an Android 14 emulator**; nothing on a phone. Not tested anywhere: Bluetooth, headphones, audio focus, gapless, equalizer by ear, lyrics on screen, visualizers on screen |
| Music editing | Partial (one track: waveform, selection, trim, cut, silence, duplicate, copy/paste, reverse, volume, normalize, fades, undo, preview, tempo, pitch and an equalizer for the whole sound, smoothed cuts, other sounds joined to the end, one sound mixed under the whole, export to M4A/FLAC/WAV; no mixing desk of tracks, other effects, MP3) | Unit tests for every edit, the renderer, waveform peaks, WAV files. On an emulator: decode a WAV sample-exactly, export an edit as WAV (sample-exact) and M4A (reopened and measured); through the screen: open a library song, duplicate it, export, find the new file twice as long with the original untouched | That logic verified; decode, export and that journey **verified on an emulator**; nothing on a phone. Not tested: preview by ear, the waveform gestures, the voice recorder |
| Video playback | Partial (library, player, gestures, subtitles, picture in picture, playlists; no picture enhancement, background audio, screenshots, chapters) | Unit tests for resume rules, picture placement, gesture maths, subtitle parsing. On an emulator: a video put on the phone is listed with its length, opens, plays, and Back returns to the library | That logic verified; that journey **verified on an emulator**; nothing on a phone. Not tested: gestures, subtitles on screen, picture in picture, HDR, real cameras' files |
| Video editing | Partial (one track of clips: add, split, trim, mute, duplicate, reorder, remove, undo, preview, picture shape, joined export; per clip volume, fades, speed, turn, flip, crop; fades through black or white; text on the picture; no extra tracks, images, overlapping transitions, picture effects, colour, stabilisation) | Unit tests for the timeline, the clip tools, transitions and text. On an emulator: trimmed and joined exports reopened; every clip tool, transition and text measured on exported frames or samples; the editor's screen used by tests (preview plays, tools, transition, text, split and undo) | That logic verified; exports and the tools **verified on an emulator** (stage C1 below has each); the preview's picture is looked at by no test; nothing on a phone |
| Home-screen widgets | Implemented, builds (one resizable widget with five layouts, per-widget settings) | Unit tests for the saved now-playing state. On an emulator: the widget is registered with its settings screen; placed in a host at three sizes it draws its controls; with a sound queued it shows the title and its Play button starts playback | **Verified on an emulator** in a test host; never placed on a real launcher, so sizes, corners and looks on a home screen are unverified |
| Recording systems | Partial (voice recorder; screen recorder with microphone sound; camera recorder; text-to-speech to a sound file; no internal sound, floating controls or touch marks) | Unit tests for WAV headers, speech text splitting, voice choice, recording sizes and bitrates, the recording clock | That logic verified; nothing run anywhere (the emulator has no microphone, camera or speech engine worth testing against); all device-dependent |
| Export systems | Partial (a video or several joined clips: trim, resize, picture shape, re-encode, or sound only; queue, progress, cancel, history, background service; no audio-file conversion, batch setup, MP3/FLAC output) | Unit tests for projects, the project file format, undo, export sums, file names. On an emulator: project files saved, backed up and recovered from a damaged save; the export queue's database rules; both editors' export journeys end to end through the export service, with the new file found in the phone's library | That logic verified; the pipeline (queue, service, encoders, saving, validation) **verified on an emulator** for WAV, M4A and H.264; nothing on a phone, where the encoders are different |
| Themes and customization | Partial (12 palettes, shapes, motion profiles, Adaptive Artwork, a chosen accent colour and corner roundness, twelve music visualizers, a moving ambience behind the modes in six themes, a background picture of the user's, a text size of Drifter's own, saved looks; no font of Drifter's own) | Contrast script; unit tests for colour picking, chosen accents on every theme, the sound analyser and the visualizer smoothing | Palettes and chosen accents verified for contrast; the analyser verified on test tones; a setting changed in Settings takes effect and is remembered (**emulator**); nothing judged by eye |
| Privacy, accessibility, performance | Audited by reading the code, with fixes (phase 13); performance modes that govern decoration only; finished exports are opened before they are saved | In CI on every push: merged-manifest check, Android Lint (0 errors), minified release build, privacy guards; unit tests for the performance policy. On an emulator: Android's own record of the installed app has no INTERNET permission, Android refuses the app a network socket, only the five intended components are open to other apps; at 200 % font size no label of Drifter's on the four first screens is cut off | Those **verified on an emulator**; nothing measured (speed, memory, battery, heat); nothing tried with TalkBack |

## Verified by tests

`tools/verify-pure.sh` → `OK (684 tests)` on 2027-01-01 (Kotlin 2.0.21); the same tests run
under Gradle with Kotlin 2.2.20 in CI on every push.

| Logic | Tests |
|---|---|
| Library diff (incremental scan decides inserts, updates, deletes) | 3 |
| Excluded-folder matching | 3 |
| Sort keys and natural ordering | 4 |
| Duplicate detection | 3 |
| Duration formatting | 1 |
| M3U / M3U8 parse, write, path resolution | 5 |
| Playlist-to-library matching | 4 |
| LRC lyrics parsing and active-line lookup | 5 |
| Queue snapshot encode/decode and pruning of deleted tracks | 4 |
| Equalizer filter design (peaking, low shelf, high shelf responses) | 3 |
| Effects chain: bypass exactness, band gain, preamp, balance, mono, width, limiter, mono streams, reset | 9 |
| Effect settings and preset encoding, clamping | 3 |
| Embedded lyrics (ID3 USLT) decoding in four text encodings | 5 |
| Artwork accent colour: picking, contrast, readability adjustment | 7 |
| Now-playing snapshot (what widgets show): encode/decode, bad input, progress, paused copy | 4 |
| Android Auto browse ids: build, parse, reject unknown | 3 |
| Video resume rules: where to start, when a video counts as finished, progress | 4 |
| Video labels: resolution names, file sizes | 2 |
| Video library: sorting by five keys, folders, search, movie rule | 4 |
| Picture placement: fit, fill, stretch, original, forced ratios, zoom and pan limits | 7 |
| Player gesture maths: tap zones, swipe-to-seek distance, brightness/volume levels | 4 |
| Subtitle files: SRT, WebVTT, ASS/SSA, MicroDVD, format detection, ordering | 7 |
| Subtitle timing: which cues show at a position, with a delay | 2 |
| Subtitle text encodings: byte-order marks, UTF-8 detection, chosen encoding | 3 |
| Project edits: trim, split, add, remove, move, duplicate, rename, timeline lookup | 8 |
| Undo and redo history | 4 |
| JSON reader and writer for Drifter's own files | 3 |
| Project file format: round trip, unknown fields, newer format refused, damaged files, repair of bad clip times | 5 |
| Export sums: sizes on offer, output dimensions, bitrates, size estimates | 5 |
| Export file names: unsafe characters, suggestions, never reusing a taken name | 3 |
| Sound edits: delete, keep, silence, insert silence, duplicate, copy/paste, reverse, amplify, fades, clamping, joining pieces, stereo | 12 |
| Sound renderer and loudness peak | 2 |
| Waveform peaks and their mapping through an edit | 2 |
| WAV header: write, read, reject others, length cap | 3 |
| Music Editor projects: file format round trip, format 1 still opens, exact WAV size | 3 |
| Video timeline: clip start times, place ↔ time, the clip under a time, split at a time, move, insert, snapping to joins | 8 |
| Timeline drawing: block widths with a minimum, time ↔ distance both ways, empty project | 3 |
| Export picture: shared size for joined clips, chosen shape, largest-clip size, even sides, long-side cap, unknown sizes, which sizes are offered, bitrate, saved with the project | 9 |
| Text for speech: paragraphs and pauses, line endings, cutting long text between sentences and words, settings limits, length of a pause in samples | 7 |
| Speech voices: only on-phone voices offered, numbering, which voice is used | 3 |
| Screen recording sums: picture size, sizes and frame rates on offer, bitrate | 4 |
| Recording clock: time runs only while recording | 2 |
| Fourier transform: impulse, a tone in its bin | 2 |
| Sound analyser: tones land in the right band at the right height, silence, bass and treble told apart, stereo, transients, waveform; frames stamped with the time they are heard (bursts, pause, double speed, seek, track change without a gap) | 13 |
| Visualizer smoothing: quick rise, slow fall, sensitivity, peak marks, settling; grouping bands into bars; saved style names | 8 |
| Chosen accent colours: readable on every theme's surfaces and able to carry readable text, for every hue; untouched when already readable | 4 |
| Performance policy: what each mode allows on a calm, saving, warm, hot or busy phone | 9 |
| Small rules reached only through larger tests before: muting a clip, size labels, times to frames, folder paths, text colour on an accent | 6 |
| The sound analyser while no visualizer is shown (skipped sound keeps the clock, a half window is dropped, speed); effect settings forced into range | 4 |
| Shuffle order after an add: play next straight after the playing track, queued tracks spread over what is still to come, a misfit order left alone | 6 |
| The visible part of a placed picture (picture-in-picture's source rectangle) | 3 |
| Fitting a label by font scale: unchanged when it fits, in proportion when not, a floor | 4 |
| Access to videos: what to ask for on each Android version; all, a selection (Android 14+) or none | 4 |
| High-contrast colours: seven to one for text, surfaces and accents on any dark or light theme; colours that already read well untouched | 5 |

Also checked by script: all 12 theme palettes meet WCAG AA text contrast
(`tools/check-contrast.py`, 0 failures); all 44 icons and the launcher icon were rendered
and looked at (`tools/render-icons.py`).

## Phase 1 — research, architecture, setup

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Multi-module Gradle project, version catalog, wrapper | Implemented | CI build | Verified: builds in CI |
| CI workflow that builds the debug APK | Implemented | Ran | Verified: run 52416923919 produced the APK |
| `CLAUDE.md` | Done | — | — |
| Research on reference apps (Samsung Music, Poweramp, VLC, CapCut, …) | Pending: only toolchain versions were looked up | — | — |
| Toolchain versions | All resolve and compile together | CI build | Verified |

## Phase 2 — branding, design system, navigation

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| App mark, adaptive + monochrome launcher icon, notification icon | Implemented | Rendered and inspected | Appearance checked off-device; launcher behaviour device-dependent |
| Original icon set (44 icons) | Implemented | Rendered and inspected | Paths verified to draw; in-app rendering unverified |
| 12 theme palettes, per-theme corner radius and motion profile | Implemented, builds | Contrast script | Contrast verified |
| Theme ambience (scan lines, aurora, water, embers, stars, grain) | Implemented behind the four modes; see phase 12 | 8 unit tests; emulator: AmbienceDrawingTest, SettingsTest | Drawing and the switch verified on an emulator; never seen |
| Adaptive Artwork theme | Implemented, builds: accent follows the playing track's artwork, kept readable | Colour logic: 7 tests | Colour logic verified; on-device look unverified |
| Four-destination bottom bar in the specified order | Implemented, builds | Emulator: LaunchSmokeTest | Verified on an emulator |
| Swipe between modes | Implemented, builds | Emulator: each tab tapped | Tapping verified on an emulator; swiping unverified |
| Independent history and scroll restoration per mode | Implemented, builds | Emulator: rebuild and rotation | The open mode surviving a rebuild and a rotation verified on an emulator; per-mode history and scroll unverified |
| Optional navigation labels, haptics, animated transitions, reduced motion, animations off | Implemented, builds | Emulator: SettingsTest | Labels off and on verified on an emulator; the rest unverified |
| Customisable navigation indicators / appearance | Pending | — | — |
| Splash screen | Partial: system splash with brand background and icon; no custom animation | — | Device-dependent |

## Phase 3 — scanning, storage, database, metadata

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| MediaStore audio scan, no file copying | Implemented, builds | Emulator: MusicEndToEndTest (one file) | Verified on an emulator for one file; large libraries device-dependent |
| Incremental, asynchronous sync into Room | Implemented, builds | Diff logic: 3 tests; emulator: first scan | Diff verified; a first scan into the database verified on an emulator |
| Automatic rescan when files change | Implemented, builds | None | Device-dependent |
| Manual rescan | Implemented, builds | None | Unverified |
| Excluded folders, minimum track length | Implemented, builds | Folder matching: 3 tests | Matching verified; end to end unverified |
| Multiple user-selected music directories | Pending (library is everything MediaStore lists, minus exclusions) | — | — |
| Embedded artwork | Partial: uses the system's album art; per-file extraction pending | — | Device-dependent |
| Settings persistence | Implemented, builds | Emulator: PreferencesTest, SettingsTest | Verified on an emulator |

## Phase 4 — music playback engine and library management

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Play, pause, previous, next, seek | Implemented, builds | Emulator: MusicEndToEndTest | Play and pause verified on an emulator (position advances, then holds); previous, next and seek unverified |
| Shuffle, repeat off/all/one | Implemented, builds | None | Unverified |
| Playback speed (0.5×–2×) | Implemented, builds | None | Unverified |
| Independent pitch (±4 semitones) | Implemented, builds; not saved between sessions | None | Unverified |
| Gapless playback | ExoPlayer default behaviour, nothing added | None | Device-dependent |
| Queue: play next, add, remove, clear | Implemented, builds | None | Unverified |
| Queue: a row moved by its arrows, or by holding and dragging it | A copy of the held row under the finger, a line where it will land, the list moving under a row held at its edge; one move in the player when let go | 7 unit tests; `QueueOrderTest` on the emulators (Android 10 and later) | Verified on an emulator |
| Queue and position restored after process death | Implemented, builds | Snapshot logic: 4 tests | Logic verified; end to end unverified |
| Background playback, media notification, lock screen | Implemented, builds (Media3 defaults) | Emulator: the service starts and accepts the app | Device-dependent |
| Audio focus, pause on headphone unplug | Implemented, builds | None | Device-dependent |
| Bluetooth / wired headset buttons | Media3 session defaults | None | Device-dependent |
| Android Auto | Implemented, builds: see phase 6 | Browse ids: 3 tests | Device-dependent |
| Play history (recently played, most played) | Implemented, builds | None | Unverified |
| Sleep timer (fades out, then pauses) | Implemented, builds | None | Unverified |
| A–B repeat | Implemented, builds | None | Unverified |
| Fade-in and fade-out at play and pause, off to one second (Settings; off by default) | Implemented, builds: the player's volume goes down before a pause takes effect and comes up after Play; Play during the fade turns it round | 7 unit tests. Emulator: PauseFadeTest (2), SettingsTest | When the pause takes effect, what the volume does on the way and after, the screen saying paused from the press, and the setting being kept: verified on an emulator. Unheard |
| Bookmarks: a place in the playing track kept with an optional name, gone back to, renamed, removed (Now Playing → Bookmarks) | Implemented, builds | 6 unit tests. Emulator: BookmarkEndToEndTest, DatabaseTest | Verified on an emulator, Android 10 to 17 (the table and its migration on every version) |
| Crossfade (two tracks heard at once), auto-resume | Pending. A fade between tracks without overlap and loudness from ReplayGain tags are built: stage C3 below | — | — |
| Library: tracks, albums, artists, genres, folders | Implemented, builds | None | Unverified |
| Album artists, composers as browse categories | Pending (data is stored) | — | — |
| Favorites, recently added | Implemented, builds | None | Unverified |
| Track sorting (5 orders) | Implemented, builds | Sort keys: 4 tests | Keys verified |
| Custom grouping, advanced filtering | Pending | — | — |
| Search with history | Implemented, builds | Emulator: a track found by a word from its name | Finding verified on an emulator; history unverified |
| Playlists: create, rename, delete, add, remove | Implemented, builds | None | Unverified |
| Playlist import/export (M3U, M3U8) | Implemented, builds | Parse/write/match: 9 tests | Text handling verified; file I/O unverified |
| Duplicate detection | Implemented, builds | 3 tests | Detection verified; dialog unverified |
| Hidden tracks (hide, show again) | Implemented, builds | None | Unverified |
| Track details | Implemented, builds | None | Unverified |
| Mini player (art, title, artist, controls, progress, swipe, expand) | Implemented, builds | Emulator: MusicEndToEndTest | Title, pause and opening Now Playing verified on an emulator; swipe unverified |
| Mini player dismiss control | Pending | — | — |
| Now Playing (basic) | Implemented, builds | Emulator: opens, names the artwork, opens the queue | Opening and the queue verified on an emulator; its controls unverified |
| Multi-select and batch operations | Pending | — | — |
| Tag editing | Details edited in Drifter, not in the file: stage C3 below. Writing tags into files: not built | — | — |
| Custom artwork, rename/move/share/delete files | Pending (needs write access flows) | — | — |
| Recently edited | Pending (needs the editor) | — | — |

## Phase 5 — carousel, Now Playing, lyrics, equalizer

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Music home with track artwork carousel, synced to the play queue | Implemented, builds | Emulator: shows the track and plays it | Showing a track and Play verified on an emulator; the carousel's look and sync unverified |
| Ten carousel styles | Implemented, builds | None | Unverified: the transforms have never been seen on a screen and will need tuning |
| Carousel settings: style, artwork size, spacing, one-track-per-swipe, reflection | Implemented, builds | None | Unverified |
| Carousel animation speed and intensity settings, per-style shadow settings | Pending | — | — |
| 10-band graphic equalizer, 11 presets, custom presets | Implemented | Filter and chain: 12 tests; emulator: `EqualizerSoundTest`, `EqualizerScreenTest` | **Verified on every emulator**: a band turned down quietens its own pitch in the player's sound and leaves another alone; on the screen a band, a ready-made setting, Reset and a setting of one's own saved, chosen again and deleted. Nobody has listened to it |
| Preamp, bass, treble, balance, stereo width, mono, clipping protection | Implemented | Chain tests; emulator: `EqualizerSoundTest` | Audio maths verified; **preamp and balance verified on every emulator** in the player's sound; bass, treble, width, mono and the limiter there are not measured |
| Frequency response curve | Implemented, builds | None | Unverified |
| Parametric equalizer, virtual surround, loudness enhancement, per-output-device presets (ReplayGain: stage C3 below) | Pending | — | — |
| Sample rate, bitrate and audio output information | Partial: bitrate and format in track details only | — | — |
| High-resolution output | Not supported with effects: the effects path is 16-bit; other formats play unprocessed | — | Device-dependent |
| Now Playing: accent colours from artwork | Implemented, builds | Colour logic: 7 tests | Unverified on device |
| Now Playing: lyrics, equalizer, speed, pitch, sleep timer, A–B repeat, queue, favorite | Implemented, builds | None | Unverified |
| Now Playing: swipe to change track, track information, metadata editing, visualizer and Music Editor shortcuts | Pending | — | — |
| Lyrics: embedded (ID3, Vorbis comment, MP4), imported .lrc/.txt, typed or pasted | Implemented, builds | Parser: 5 tests, USLT: 5 tests | Parsing verified; extraction from real files device-dependent |
| Lyrics: synchronised scrolling, highlighted line, tap a line to seek, timing offset, text size, full screen, editing | Implemented, builds | Active-line logic tested | Unverified |
| Lyrics: automatic pickup of .lrc files beside the audio file | Blocked by Android storage rules without broader file access; import is the supported path | — | — |
| Lyrics: font choice | Pending | — | — |

## Phase 6 — widgets and background playback

One widget, "Drifter player", resizable from 2 × 1 to 4 × 4. It picks one of five layouts
from the space the launcher gives it.

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Layouts for 2 × 1, 4 × 1, 2 × 2, 4 × 2, 4 × 4; resizable both ways | Implemented, builds | Emulator: WidgetRenderTest at three sizes | Three of the five layouts drawn in a test host on an emulator; real launchers device-dependent |
| Artwork, title, artist, play/pause, previous, next, tap to open Drifter | Implemented, builds | Emulator: MusicEndToEndTest | Title shown and Play starting playback verified on an emulator; the other buttons unverified |
| Favorite, shuffle, repeat (4 × 2 and 4 × 4 only) | Implemented, builds | Emulator: drawn | Drawn (verified on an emulator); pressing them unverified |
| Playback progress (4 × 2 and 4 × 4) | Partial: moves when playback changes and every 10 s while playing, not continuously | None | Unverified |
| Buttons work when the app is closed: they start the player and resume the saved queue | Implemented, builds | None | Device-dependent (Android's rules for starting playback from the background) |
| Shows the last track after the app is killed or the phone restarts | Implemented, builds | Snapshot logic: 4 tests | Logic verified; end to end unverified |
| Updates on track, play state, theme and favorite changes; no polling | Implemented, builds | Emulator: the button becomes Pause after Play | Play-state update verified on an emulator; the others unverified |
| Several widgets, each with its own settings | Implemented, builds | None | Unverified |
| Settings per widget: theme (same as app, dark, light), background opacity, artwork on/off, artwork shape, accent (theme, from artwork, five colours), corners, larger text, compact, which of shuffle/repeat/favorite to show | Implemented, builds | None | Unverified |
| Settings screen with a preview that follows every setting | Implemented, builds. The preview is drawn by the settings screen at the 4 × 2 size; it is not the launcher's rendering | None | Unverified |
| Missing artwork shows a note icon | Implemented, builds | None | Unverified |
| Rounded widget corners and round play button on Android 8–11 | The widget's background and the Play button's disc are pictures drawn by Drifter in the widget's own colour and opacity, where Android cannot round a widget itself | 4 unit tests; `WidgetCornersTest` on the emulators (the corners; the button's disc is not looked at) | Verified on an emulator (the corners); implemented, builds (the disc) |
| Android Auto: browse Tracks, Albums, Artists, Playlists, Favorites, Recently played; choosing a track queues the list it is in | Implemented, builds | Browse ids: 3 tests | Device-dependent: needs Android Auto or the Desktop Head Unit |
| Android Auto voice search | Pending | — | — |
| Background playback, notification, lock screen | From phase 4, unchanged | None | Device-dependent |
| Testing on One UI Home and stock launchers (spec §21.5) | Not done: needs a device | — | — |

## Phase 7 — Video Player

The Video tab lists the videos on the device; choosing one opens a full-screen player.
Everything below is **implemented, builds** and unverified on a device unless it says
otherwise.

### Library (spec §7.1)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| All videos, Continue watching, Folders, Favorites, Recently added, Recently played, Completed | Implemented, builds | Sorting, folders: unit tests. Emulator: a video put on the phone is listed with its length | Sorting and folder logic verified; listing verified on an emulator; the other tabs unverified |
| Movies | Partial: Drifter cannot tell what a film is; the tab lists videos of 40 minutes or more | Rule tested | That logic verified; on screen unverified |
| Search by title, file name, folder name | Implemented, builds. No advanced filters | Unit tests | That logic verified; on screen unverified |
| Sort by name, date added, duration, resolution, size, either direction | Implemented, builds | Unit tests | That logic verified; on screen unverified |
| Grid and list layouts; folder view | Implemented, builds | None | Unverified |
| Thumbnails | Implemented, builds: the system's thumbnail for each video, kept in memory only | None | Unverified |
| Hidden videos (hide, list, show again) | Implemented, builds | None | Unverified |
| Folders left out of the library (exclude from a folder's menu, re-include in Settings) | Implemented, builds | Folder matching tested in phase 3 | That logic verified; on screen unverified |
| Video details | Implemented, builds | None | Unverified |
| Library follows changes on the device | Implemented, builds | None | Unverified |
| Custom collections and video playlists | One kind of list, a playlist: stage C3 below | — | — |
| Recorded and edited videos, choosing specific folders to include, custom thumbnails, multi-select and batch actions | Pending | — | — |

### Player (spec §7.3, §7.5)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Play/pause, previous/next within the list the video was chosen from | Implemented, builds | Emulator: VideoEndToEndTest | Opening and playing a video verified on an emulator; pause, previous and next unverified |
| Skip back/forward by 5–30 s (setting) | Implemented, builds | None | Unverified |
| Seek bar | Implemented, builds. The picture jumps when the thumb is released, not while dragging; no thumbnail preview | None | Unverified |
| Continue from where a video was left; "finished" near the end | Implemented, builds | Rules: unit tests | That logic verified; on screen unverified |
| Speed 0.25×–3× with pitch kept | Implemented, builds (ExoPlayer's own time-stretching) | None | Unverified |
| A–B repeat, loop one video | Implemented, builds | None | Unverified |
| Audio track selection; subtitle track selection | Implemented, builds | None | Unverified |
| Picture size: Fit, Fill, Stretch, Original size, 16:9, 4:3; pinch to zoom up to 4× and pan | Implemented, builds | Placement: unit tests | That logic verified; on screen unverified |
| Rotation: automatic, landscape, portrait | Implemented, builds | None | Unverified |
| Screen lock against touches | Implemented, builds | None | Unverified |
| Controls fade in and out, hide after 2–10 s (setting), return on touch | Implemented, builds | None | Unverified |
| System bars and the app's bottom bar hidden while playing; screen kept on | Implemented, builds | None | Unverified |
| Picture in picture, with a play/pause button on the window; automatic on leaving (setting) | Implemented, builds | Device-dependent | Device-dependent |
| Hardware decoding with fallback to another decoder if one fails to start | Implemented, builds (Media3 decoder fallback) | Device-dependent | Device-dependent |
| Clear messages for unplayable files and for sound the device cannot decode | Implemented, builds | None | Unverified |
| Music pauses when a video starts | By audio focus | Device-dependent | Device-dependent |
| Favorite from the player | Implemented, builds | None | Unverified |
| Sleep timer in the video player: eight lengths or off; what is left said on its button; the video paused when it is over | `SleepTimer` verified (4 unit tests); verified on an emulator through the screen and in a player of the test's own | None | Unverified |
| One frame forward or back from the player's buttons; a playing video is paused first | `FrameStep` verified (4 unit tests); verified on an emulator: the player's place after each step, and the pause through the screen | The picture on screen is not looked at | Unverified |
| A picture saved from the video as a new JPEG in Pictures/Drifter, at the file's own size; the player says where it went | Verified on an emulator: two moments told apart by brightness, names, size, never written over, the video unchanged; through the screen | Device-dependent (the phone's decoder; HDR) | Unverified |
| Chapters, thumbnail preview while seeking, audio delay, background audio for video, draggable floating controls, mouse hover, link to the Video Editor | Pending | — | — |

### Gestures (spec §7.4)

| Gesture | Implementation | Testing | Verification |
|---|---|---|---|
| Tap shows/hides controls; double tap left/right skips, centre plays/pauses | Implemented, builds | Zones: unit test | That logic verified; on screen unverified |
| Sideways swipe seeks (a full-width swipe is 90 s) | Implemented, builds | Distance: unit tests | That logic verified; on screen unverified |
| Up/down on the left: brightness; on the right: volume | Implemented, builds | Level maths: unit test | That logic verified; on screen unverified |
| Pinch zooms; press and hold plays at 2× | Implemented, builds | None | Unverified |
| Feedback shown for each gesture; each can be switched off in Settings | Implemented, builds | None | Unverified |
| Assigning a different action to a gesture | Pending | — | — |

### Subtitles (spec §7.6)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Subtitle tracks inside the video, when they are text | Implemented, builds | None | Unverified |
| Subtitle files: SRT, WebVTT, ASS/SSA, MicroDVD `.sub` | Implemented, builds. ASS/SSA styling and positions are dropped; text only | Parsers: 7 unit tests | That logic verified; on screen unverified |
| The file chosen for a video is remembered for that video | Implemented, builds | None | Unverified |
| Timing delay (±, in 0.1 s and 0.5 s steps) | For subtitle files only; kept for each video with its file (stage C3 below) | Unit test for the lookup; `VideoEndToEndTest` sets it, leaves and finds it again | **Verified on an emulator** that it is set, kept and brought back; that the words appear at the shifted time is unverified |
| Text encoding: automatic, or one of 13 chosen by hand | Implemented, builds | Unit tests | That logic verified; on screen unverified |
| Appearance: size, four colours, dark outline, background darkness, height above the bottom | Implemented, builds | None | Unverified |
| Finding a subtitle file next to the video automatically | Blocked by Android storage rules without all-files access; choose the file once instead | — | Blocked |
| Picture subtitles (PGS, VobSub, DVB) | Not shown | — | — |
| Font choice, outline colour, two subtitles at once, export, translation | Pending. Nothing is ever sent off the device | — | — |

### Picture enhancement (spec §7.7)

All pending: brightness, contrast, saturation, sharpness, hue, gamma, colour temperature,
noise reduction, upscaling, presets.

## Phase 8 — projects and exporting

The groundwork both editors will stand on, with one thing a user can do with it today:
export a video from the Video tab (its menu → "Trim, convert or extract sound").
Everything is **implemented, builds** and unverified on a device unless it says otherwise.

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Non-destructive projects: clips point at source files; trim, split, move, duplicate, mute | Implemented, builds. Projects of several clips are made in the Video Editor (phase 10) | 8 unit tests | That logic verified; on screen unverified |
| Undo and redo | Implemented, builds (in export setup) | 4 unit tests | That logic verified; on screen unverified |
| Automatic saving | Implemented, builds: saved shortly after each change and when leaving | Emulator: an edit made through the screen appeared as a project | That an edit is saved as a project verified on an emulator; the delay unverified |
| Versioned project files | Implemented, builds | 5 unit tests | That logic verified; on screen unverified |
| Project recovery | Implemented, builds: saves are atomic and the previous save is kept; a damaged file falls back to it and says so | Format handling tested; the file swapping is not. Emulator: ProjectStoreTest (4) | Verified on an emulator: a damaged save falls back to the one before, and the good backup is kept |
| Recent projects, continue, rename, duplicate, delete (never touches media) | Implemented, builds | Emulator: ProjectStoreTest | Save, read back and delete verified on an emulator; rename, duplicate and the screen unverified |
| Missing source detection and relinking | Implemented, builds: says the file is gone and lets you choose it again | None | Unverified |
| Storage used by projects and working files; removing working files | Implemented, builds | None | Unverified |
| A small picture beside each saved project | A still of a video project's first clip, the cover of the song a sound project was made from, the project's sign otherwise; read from the source each time, nothing stored. On both editors' homes and in Exports | 6 unit tests; `ProjectPictureTest` on the emulators (the rule and the reader; the rows themselves are not looked at by a test) | Verified on an emulator (the reader); implemented, builds (the rows) |
| Manual save, "save as new project" | Pending (duplicate covers the last in part) | — | — |
| Export a video: choose the part, picture size, H.264 or H.265, three quality levels, keep or drop the sound | Implemented, builds (Media3 Transformer) | Sums tested; no export run. Emulator: a trim exported through the screen and through the engine | Trimming to H.264 verified on an emulator; resizing, H.265 and the quality choices unverified |
| Extract the sound of a video as M4A (AAC) at 96–320 kbit/s | Implemented, builds. The sound is followed by a little silence for the encoder's sake: without it the last 23 to 70 ms were missing on Android 8.0 to 15 | Emulator: a silent video fails with a reason; `VideoSoundEndsTest` (a project's sound from one clip, two joined and one made quieter) | Verified on every emulator, Android 8.0 to 17, that the end of the sound is in the file, for projects whose clips are sound files; unverified for a video file that has sound |
| Real progress, cancel, queue of several exports | Implemented, builds | Emulator: DatabaseTest | Queue order rules verified on an emulator; the progress display and cancel unverified |
| Exporting in the background with a progress notification and a completion notice | Implemented, builds (foreground service, wake lock) | Device-dependent. Emulator: two exports through the service | The export service ran two exports end to end on an emulator; the background and the notification are device-dependent |
| Output is always a new file: Movies/Drifter or Music/Drifter, or a place you choose | Implemented, builds. Android 8–9 always ask where to save | Emulator: EditAndExportEndToEndTest | Verified on an emulator (Android 14) for Movies/Drifter and Music/Drifter, originals unchanged; a chosen document unverified |
| Estimated output size | Implemented, builds: a rough figure, labelled as such | Unit tests | That logic verified; on screen unverified |
| Copy without re-encoding when nothing needs changing | Pending. Every export encodes picture and sound anew: a bit rate is always asked for, and that alone makes Transformer encode (read in Media3 1.11.2's source on 2027-01-01; this row said until then that Transformer copies by itself, which was never measured) | — | — |
| Hardware encoding with fallback to the nearest supported settings | Transformer's default encoder selection with fallback | Device-dependent | Device-dependent |
| Export history; run an export again; exports cut short are marked interrupted | Implemented, builds | Emulator: DatabaseTest; the list shows a saved export | Marking rules and the saved entry verified on an emulator; "export again" unverified |
| Play an exported file in its player | Implemented, builds. Sound files only when saved to Music/Drifter | None | Unverified |
| No watermark, logo or branding added | Nothing in the pipeline draws on the picture | By construction | By construction; no exported picture has been looked at |
| Audio-file conversion (OGG out; bit depth; metadata; artwork) | Pending. WAV, FLAC and MP3 out: see stage C2 | — | — |
| Time left for a running export, on its row and in its notification, in minutes; nothing said before there is enough to go by | Implemented, builds | 9 unit tests. Emulator: ExportEstimateTest (the estimate against a real export's time) | The rule and its words verified (also "Finishing the file" once the figures are at the end); the estimate measured on eleven emulators; that the row and the notification show it is unverified |
| Frame rate, exact bitrate fields, HDR choice, batch setup, 8K presets | Pending | — | — |
| Joining several clips | Implemented, builds (phase 10, below) | Picture-size sums tested; no export run. Emulator: VideoExportTest | Two clips of different shapes joined and reopened on an emulator, at engine level; through the editor's screen unverified |
| Transitions, effects, text | Pending | — | — |

## Phase 9 — Music Editor and voice recorder

The Music Editor tab opens a song from the library, any sound file, or a new recording in a
waveform editor. Everything is **implemented, builds** and unverified on a device unless it
says otherwise. This is a first, single-track editor; the spec's list is far longer and the
gaps are named below.

### Home and workspace (spec §6.1, §6.2)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Open from the music library (with search), open any audio file, voice recorder, recent projects, link to exports | Implemented, builds | Emulator: opened from the library through the screen | Opening from the library verified on an emulator; search, files and a video's sound unverified |
| Waveform of the edited sound | Implemented, builds: drawn from min/max peaks of 256-frame buckets | Peaks and mapping: unit tests. Emulator: peaks of a decoded WAV | Peaks verified, also on sound decoded on an emulator; the drawing unverified |
| Selection by dragging, with movable edges; playhead by tapping | Implemented, builds | None | Unverified |
| Pinch to zoom, two-finger scroll; zoom buttons and a scroll slider | Implemented, builds | None | Unverified |
| Sliders for the playhead and the selection (no gesture needed) | Implemented, builds | None | Unverified |
| Timecode to a tenth of a second | Implemented, builds | None | Unverified |
| Preview playback of the edit as it stands; loop the selection or the whole | Implemented, builds: rendered live from the edit, the same code path as export | Renderer: unit tests | That logic verified; on screen unverified |
| Undo and redo; automatic saving; reopening a project | Implemented, builds | History and file format: unit tests | That logic verified; on screen unverified |
| Original file never changed | The source is opened for reading only; edits live in the project | By construction. Emulator: source size compared after edit and export | Verified on an emulator |
| A project whose file was moved, renamed, deleted or changed: the editor names the file and it can be chosen again, taken only if it is exactly the same sound | Implemented, builds | 9 unit tests. Emulator: SoundRelinkTest, MissingSoundTest | The check, the refusals and the export after it verified on an emulator, and that the screen names the file and offers the choice; choosing in Android's chooser and what the screen does next unverified |
| Markers: named places in the sound that stay with it through cuts and pastes; put at the playhead, stepped between, renamed, removed, undone, drawn on the waveform, saved with the project (not written into exports) | Implemented, builds | 12 unit tests. Emulator: SoundMarkersTest | Verified on an emulator, Android 8.0 to 17 (the waveform's lines are not looked at by a test) |
| A level meter for the preview: peak and mean a side, the peak in figures, clipping said in words and kept after the preview | Implemented, builds | 11 unit tests. Emulator: SoundLevelTest | Verified on an emulator (its figures and words; the bars' drawing is not looked at) |
| Multi-track timeline, a meter for each track, track controls, snapping, original/edited comparison | Pending | — | — |

### Tools (spec §6.3)

| Tool | Implementation | Testing | Verification |
|---|---|---|---|
| Trim to selection, cut out, delete, split by cutting, duplicate, copy and paste, insert silence, silence a range | Implemented, builds | Unit tests. Emulator: Duplicate through the screen; a cut through the exporter | Logic verified; those two verified on an emulator; the other buttons unverified |
| Reverse | Implemented, builds | Unit tests | That logic verified; on screen unverified |
| Volume up/down (±24 dB), amplify, reduce | Implemented, builds; output is clipped at full scale, not wrapped | Unit tests | That logic verified; on screen unverified |
| Normalize (loudest moment to 1 dB under full scale) | Implemented, builds | Peak measurement: unit test | That logic verified; on screen unverified |
| Fade in, fade out (straight-line) | Implemented, builds. A fade over an earlier fade is approximated | Unit tests | That logic verified; on screen unverified |
| Merge or join several files, crossfade, remove silence, rearrange by dragging, loop audio | Pending | — | — |
| Compression, limiting, noise gate, volume envelopes, custom fade curves | Pending | — | — |
| Speed, tempo and pitch | Pending | — | — |
| Equalizer, echo, reverb, chorus, distortion, flanger, delay, noise reduction, voice effects, filters, effect presets | Pending | — | — |
| Multi-track mixing, pan, mute/solo, ducking, master effects | Pending | — | — |

### Export and conversion (spec §6.5)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Export the edit as M4A (AAC, 96–320 kbit/s) or WAV (16-bit) | Implemented, builds: runs in the export queue and service, with progress, cancel and history | WAV header and exact size: unit tests. Emulator: SoundExportTest; WAV through the screen | Verified on an emulator: WAV sample-exact, M4A reopened as AAC with the right rate and channels. **The end of every M4A file was missing on Android 8.0 to 15** (23 to 70 ms by the sound's length: the phone's encoder keeps it unless sound follows; asked of every emulator). The export now feeds silence after the sound, and the end is there: verified on every emulator from Android 8.0 to 17 (M4aEndsTest, three sounds) |
| Saved as a new file in Music/Drifter; on Android 8–9 you choose the place | Implemented, builds | Emulator: EditAndExportEndToEndTest | Verified on an emulator (Android 14); Android 8–9 unverified |
| Converting a file without editing | Works by opening it and exporting; there is no separate converter or batch conversion | — | Unverified |
| A cover picture in an exported MP3, FLAC or M4A file (not WAV): chosen in the export dialog, kept with the project as a small JPEG of Drifter's own making, removable | Implemented: `SoundCovers`, the picture frame, block and entry verified (15 unit tests) and read back by ffprobe and ffmpeg from all three kinds | Unit tests; `tools/check-mp3.sh`; emulator: `SoundDetailsReadTest`, `CoverPictureTest`, `ProjectStoreTest` | **Verified on every emulator**, Android 8.0 to 17: Android's own reader gives the cover's very bytes back from MP3, FLAC and M4A exports, a chosen picture becomes a JPEG of a cover's size (a small one keeps its size, after a fix), the cover goes with its project. The chooser and the dialog's row are not reached by a test; nobody has looked at one in a player on a phone |
| A title, an artist and an album written into an exported file of any kind (MP3, M4A, FLAC, WAV), asked for in the export dialog and kept with the project | Implemented, builds. An MP3's tag is ID3 2.3 for plain English letters and 2.4 in UTF-8 for any other: the first form (2.3, two bytes a letter) was read wrongly by Android itself, "Björk" alone on every version from 8.0 to 17. An M4A file is given them after the phone's writer has finished it; a file that is not understood is kept as it is and the export's row says so | 20 unit tests; ffprobe reads them back from all four kinds (`tools/check-mp3.sh`). Emulator: SoundExportTest, SoundDetailsReadTest | Verified on emulators of Android 8.0 to 17: Android's own reader gives seven sets of words back from MP3 and FLAC exports, and from M4A files given their details by the code the export now calls (both layouts the phone's writer uses, sound to the sample). The M4A export itself with details (seven sets of words) and files that are not understood left as they are: verified on all eleven. The note on an export's row is not reached by a test |
| OGG output; sample-rate or channel conversion; bit depth; a cover picture, year, genre or track number in the output | Pending (FLAC and MP3: stage C2 below) | — | — |

### Voice recorder (spec §6.4)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Record from the microphone as 16-bit WAV at 16, 44.1 or 48 kHz, mono or stereo | Implemented, builds. Falls back to mono, and says so, where stereo is refused | Device-dependent | Device-dependent |
| Save as WAV or M4A (encoded after recording; WAV is kept if encoding fails) | Implemented, builds | Device-dependent | Device-dependent |
| Pause and resume, timer, level meter, moving outline of recent loudness | Implemented, builds | None | Unverified |
| Automatic file name (date and time); saved to Music/Drifter | Implemented, builds. Android 8–9: saved in Drifter's own folder on shared storage | None | Unverified |
| Optional noise suppression | Implemented, builds: the phone's own, offered only where the phone has it | Device-dependent | Device-dependent |
| Recording continues in the background, with a notification | Implemented, builds (microphone foreground service) | Device-dependent | Device-dependent |
| Recovery after an interruption | Implemented, builds: the file is written as it goes; one cut short is finished and saved at the next start | Header repair logic: unit tests | That logic verified; on screen unverified |
| Open the recording in the editor | Implemented, builds | None | Unverified |
| Bitrate choice for M4A (fixed at 128 kbit/s), choosing the save location | Pending | — | — |

## Phase 10 — Video Editor

The Video Editor tab makes a project from library videos or files and opens it in a
workspace: a preview, the clips on a timeline, and tools for the selected clip. Everything
is **implemented, builds** and unverified on a device unless it says otherwise. This is a
first version on **one track**; most of spec §8 is not built, and the gaps are named.

### Home (spec §8.1)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Create a new project from library videos (ticked in order, with search) | Implemented, builds | None | Unverified |
| Create a new project from files (system picker, several at once) | Implemented, builds | None | Unverified |
| Recent and saved projects; continue one | Implemented, builds | None | Unverified |
| Quick tool: trim or convert one video | Implemented, builds (opens the export setup from phase 8) | None | The export screen it opens is verified on an emulator, reached from the video library; this entry itself unverified |
| Export history | Implemented, builds ("Exports and projects") | Emulator: the list shows a saved export | Verified on an emulator |
| Import images, screen recorder, video recorder, text-to-speech | Pending (phase 11 for the recorders and text-to-speech) | — | — |

### Workspace (spec §8.2)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Preview of the project as it stands | Implemented, builds: the clips played in order by an ordinary player, each cut to its part, muted clips silent, each fitted in the export's picture shape. It is not a render of the export; joins may hitch for a moment in the preview | None | Unverified |
| Timeline with a still per clip, widths by length, playhead | Implemented, builds | Layout sums: 3 unit tests | That logic verified; on screen unverified |
| Timeline scrolling and zoom | Implemented, builds: sideways scroll; seven zoom steps by buttons. No pinch | None | Unverified |
| Playhead positioning | Tap a clip, the position slider, or one picture back and forward (two buttons under the slider, with the place to the hundredth of a second; by each clip's own file's frame rate, across joins) | Position sums and `TimelineFrames`: unit tests. Emulator: EditorFrameStepTest | Verified on an emulator: the playhead's place after each step. The picture on screen is not looked at |
| Snapping | The position slider settles on joins between clips | 1 unit test | That logic verified; on screen unverified |
| Undo and redo | Implemented, builds (100 steps; the name and export settings are not steps) | 4 unit tests (phase 8) | That logic verified; on screen unverified |
| Automatic saving | Implemented, builds: saved shortly after each change and on leaving | Emulator: an edit made through the screen appeared as a project | That an edit is saved as a project verified on an emulator; the delay unverified |
| Crash recovery | Implemented, builds: atomic saves with a backup (phase 8); the open project is reopened after Android restarts the app | Format handling tested | That logic verified; on screen unverified |
| Usable on a small phone, upright or on its side | Implemented, builds: on its side the controls sit beside the picture | Never seen on a screen | Unverified |
| Several tracks; video, image, text and overlay layers; audio waveforms; drag-and-drop arranging; clip handles on the timeline; keyframes; full-screen preview; before/after; preview resolution; proxy files | Pending | — | — |

### Tools (spec §8.3)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Trim a clip | Implemented, builds: two-thumb slider plus 0.1 s and 1 s steps; the preview shows the edge that moved | Unit tests. Emulator: a trimmed export | Logic and a trimmed export verified (emulator); the editor's slider unverified |
| Split at the playhead | Implemented, builds | Unit tests | That logic verified; on screen unverified |
| Merge and join videos | Implemented, builds: clips play and export in timeline order | No export run. Emulator: VideoExportTest | A joined export verified on an emulator at engine level; the editor's screen unverified |
| Duplicate, rearrange (one place earlier or later), remove a clip | Implemented, builds | Unit tests | That logic verified; on screen unverified |
| Cut a middle part out | Split twice, remove the middle clip | Unit tests for the parts | That logic verified; on screen unverified |
| Mute a clip; drop all sound; sound-only export | Implemented, builds | Emulator: a sound-only export of a silent video fails with a reason | That failure verified on an emulator; muting and dropping sound unverified |
| Change aspect ratio: 16:9, 9:16, 1:1, 4:3, 3:4, 4:5, 21:9 or the first clip's | Implemented, builds: clips are fitted whole inside the shape with black bars | 9 unit tests. Emulator: a 16:9 joined export | Sums verified; 16:9 verified on an emulator; the other shapes unverified |
| Add clips to an open project (library or files) | Implemented, builds | Unit test for the insert | That logic verified; on screen unverified |
| Replace the file of a clip whose video has gone missing | Implemented, builds | None | Unverified |
| Reverse, freeze frame, loop, images and slideshows, frame extraction | Pending | — | — |
| Crop, rotate, flip, reposition, zoom and pan, borders, background colour or blur, custom sizes | Pending | — | — |
| Speed, slow motion, ramps, pitch-preserving sound | Pending | — | — |
| Clip volume, fades, background music, voice-over, extra sound tracks, noise reduction, ducking, normalize | Pending | — | — |

### Not started (spec §8.4–§8.9)

Logo and object removal, stabilisation, colour correction and visual effects, transitions,
text, captions and overlays, text-to-speech: all pending.

### Export (spec §8.12)

Joined projects use the phase 8 export screen and queue. New here: several clips are
written as one file in one picture size (the largest clip's, or a smaller one chosen), in
the chosen shape; very bright (HDR) clips are brought to the standard range when joined
(Android 10 and later). No export has been run.

## Phase 11 — screen recorder, video recorder, text-to-speech

Three tools reached from the Video Editor tab (text-to-speech also from the Music Editor
tab). Everything is **implemented, builds** and unverified on a device; all of it depends on
the phone's hardware, encoders and installed speech engine.

### Text-to-speech (spec §8.9)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Text input (typed or pasted, up to 100 000 characters) | Implemented, builds | None | Unverified |
| Language and voice selection from the phone's speech engine | Implemented, builds: only voices the engine makes on the phone | 3 unit tests for the choice | That logic verified; on screen unverified |
| Voices needing a network or a download are identified | Implemented, builds: they are counted and named as left out, not offered | Unit test | That logic verified; on screen unverified |
| Speed, pitch, loudness | Implemented, builds. Loudness is applied by Drifter to saved files, because engines apply it only when speaking aloud | Limits: unit test | That logic verified; on screen unverified |
| Listen before saving | Implemented, builds | None | Unverified |
| Paragraph splitting, adjustable pause between paragraphs | Implemented, builds | 5 unit tests | That logic verified; on screen unverified |
| Make a sound file (WAV or M4A) in Music/Drifter, with progress and cancel | Implemented, builds | Joining sums: unit test; no file made | That logic verified; never run |
| Open the result in the Music Editor | Implemented, builds | None | Unverified |
| Direct insertion on a video timeline | Pending: the Video Editor has no sound tracks yet | — | — |
| Offline use | By construction: Drifter has no `INTERNET` permission (checked in the merged manifest in CI) and never picks an online voice | Emulator: InstalledAppTest | Verified on an emulator: the installed app has no INTERNET permission and Android refuses it a socket |

### Screen recorder (spec §8.10)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Full-screen recording to MP4 (H.264) in Movies/Drifter | Implemented, builds (MediaProjection, MediaRecorder, foreground service) | No recording made | Unverified |
| Recording one app | Offered by Android's own consent dialog on Android 14 and later; Drifter adds nothing | Device-dependent | Device-dependent |
| Picture size (screen, 1080p, 720p, 480p), 30 or 60 frames a second, three quality levels | Implemented, builds | 4 unit tests for the sums | That logic verified; on screen unverified |
| Microphone sound | Implemented, builds; permission asked when a recording with sound is started | None | Unverified |
| Sound from other apps (internal audio), alone or mixed with the microphone | Pending | — | — |
| Countdown (none, 3 s, 5 s), pause and resume, running time | Implemented, builds | Clock: 2 unit tests | That logic verified; on screen unverified |
| Notification with Stop; recording continues outside Drifter | Implemented, builds | None | Unverified |
| Consent every time; protected screens stay black | Android's own behaviour; Drifter does not work around it | By construction | By construction; not tested |
| Play the result; open it in the Video Editor | Implemented, builds | None | Unverified |
| Floating controls, touch indicators, following rotation, choosing the save folder | Pending. The recording keeps the shape the screen had at the start | — | — |

### Video recorder (spec §8.11)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Front and rear camera, switching between recordings | Implemented, builds (CameraX) | None | Unverified |
| Recording size (4K, 1080p, 720p, 480p as the camera supports) | Implemented, builds | None | Unverified |
| Autofocus, tap to focus, brightness (exposure), zoom slider, light (torch) | Implemented, builds | None | Unverified |
| Sound on or off; timer; pause and resume | Implemented, builds | None | Unverified |
| Upright and sideways recording | Implemented, builds: follows the screen's rotation when recording starts | None | Unverified |
| Saved to Movies/Drifter; play it or open it in the Video Editor | Implemented, builds | None | Unverified |
| Frame rate, bitrate, stabilisation, pinch to zoom, switching camera while recording | Pending | — | — |

## Phase 12 — visualizers, theme options, ambience

Everything is **implemented, builds** and has never been seen on a screen. The analysis of
the sound is unit-tested on test tones; how it looks, how well it keeps time with the sound
and what it costs in battery are unmeasured.

### Music visualizers (spec §13)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Driven by the sound actually being played | Implemented, builds: Drifter's own audio processor hands the samples (after the equalizer) to an analyser. No microphone, no recording permission, no canned animation | 13 unit tests on tones | That logic verified; on screen unverified |
| Responds to frequency, bass, middle, treble, loudness and transients | Implemented, builds: 48 bands from 40 Hz to 16 kHz on a decibel scale, three band summaries, loudness, a transient figure, the waveform | Unit tests | That logic verified; on screen unverified |
| In time with the sound | Implemented, builds: each moment is stamped with the time it is heard, worked out from the samples, across pauses, seeks, speed changes and gapless track changes; a Timing setting covers what the phone's audio output adds | Clock: unit tests. Never compared with real sound | That logic verified; never run |
| Frequency spectrum, digital bars, waveform (in a strip under the artwork) | Implemented; verified on an emulator that each draws and follows the sound | Drawn by a test into a picture of its own | Never seen |
| Circular spectrum, radial waveform, audio pulse, bass-reactive light (round the artwork) | Implemented; verified on an emulator that each draws and follows the sound | Drawn by a test into a picture of its own | Never seen |
| Pulsating artwork | Implemented, builds | None | Unverified |
| Cybernetic (in a strip), particles and a rotating vinyl record (round the artwork), light waves (in a strip) | Implemented: `VisualizerMotion` verified (7 unit tests); verified on an emulator that each draws, follows the sound and moves | Drawn by a test into a picture of its own | Never seen |
| Settings: style, sensitivity, smoothing, bar count, accent or spectrum colours, timing | Implemented, builds | Smoothing and grouping: 8 unit tests | That logic verified; on screen unverified |
| Frequency range, particle density, rotation speed, glow, background opacity, hiding the artwork, full screen, rendering quality | Pending | — | — |
| Fallback when the sound cannot be analysed (surround, high-resolution output) | Implemented, builds: the visualizer is simply absent | None | Unverified |
| Rests when it should | Implemented, builds: no analysis unless a visualizer is on screen; off with animations off, reduced motion, battery saver, or Drifter in the background; stops redrawing once the picture has settled after a pause | None | Unverified |

### Themes and personalisation (spec §11)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Accent colour: the theme's own, ten ready-made, or any hue | Implemented, builds; applies to every screen except under the Adaptive Artwork theme | 4 unit tests: every hue on every theme's three surfaces meets 4.5 : 1, with readable text on it | That logic verified; on screen unverified |
| Corner radius: the theme's own or four fixed levels | Implemented, builds | None | Unverified |
| Twelve themes, light/dark follow-the-system, animation on/off, reduced motion, haptics | Earlier phases | Contrast script: 12 themes, 0 failures. Emulator: SettingsTest | Contrast verified; a setting taking effect at once and being remembered verified on an emulator; looks unverified |
| A text size of Drifter's own: 85, 100, 115 or 130 % on top of the phone's font size, together never past twice the normal size | Implemented: `TextSize` verified (6 unit tests); verified on an emulator that the words are larger, that it is remembered and put back | Unit tests; emulator: `SettingsTest` | Verified on an emulator. Widgets and notifications keep the phone's size |
| The visualizer with the screen to itself, from Now Playing; says why when nothing moves | Implemented; verified on an emulator that it opens in Now Playing's place, says why it rests and what plays, and closes by its button and by Back; every style drawn at that size by a test | Emulator: `MusicEndToEndTest`, `VisualizerDrawingTest` | Opening, closing and the resting words verified on an emulator; never seen moving on a screen |
| Saved custom themes: the theme, accent, corners, ambience, text size and background picture kept under a name (at most twelve), taken up in one step, renamed, deleted | Implemented: `SavedLooks` verified (10 unit tests); verified on an emulator that a look is saved, taken up again with theme and text size back together, renamed and deleted | Unit tests; emulator: `SettingsTest` | Verified on an emulator. A look refers to its picture and copies nothing |
| Background colours, typography (a font), artwork shapes, button and icon styles, transparency, blur, navigation layout, animation speed | Pending | — | — |
| Go back to the look Drifter came with, in one step (theme, accent, corners, ambience, text size, no background picture; saved looks are kept; it asks first) | Implemented | Emulator: `SettingsTest` | Verified on every emulator, Android 8.0 to 17: the theme and the text size come back together and the button is then offered no longer; a background picture's part is not reached |

### Motion and ambience (spec §12)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Music-reactive effects | The visualizers above, including the bass-reactive light behind the artwork | See above | Unverified |
| Suspend invisible effects; reduced-motion and animations-off respected | Implemented, builds | None | Unverified |
| Ambience per theme: scan lines (Cybernetic), aurora, water (Oceanic), embers, stars (Celestial), grain (Retro Vinyl), behind the four modes; never more than 16 % of the background; on/off in Settings; stands still with animations off, reduced motion or a resting performance plan; not drawn in high contrast | Implemented: `AmbienceMotion` verified (8 unit tests); contrast over each ambience checked by script; verified on an emulator that each kind draws, moves and keeps to the rule, that the app's layer is on screen behind a mode and goes when switched off, and that the switch is remembered | Unit tests; contrast script; emulator: `AmbienceDrawingTest` (2), `SettingsTest` (2) | Never seen. Not built: ambience behind the overlays, floating particles and ambient lighting as kinds of their own, a strength setting |
| A background picture of the user's behind the four modes: chosen in Android's chooser, only read (never copied or changed), read access kept and given back on removal; cropped to fill; under the smallest shade of the theme's colour at which text keeps 4.5 and the accent 3 over every part of the picture; in the ambience's place; not in high contrast; Settings says which picture, or that it can no longer be read | Implemented: `BackdropShade` and `BackdropCrop` verified (13 unit tests, all twelve themes); verified on an emulator that the loader reads a picture, that every theme's shade keeps the rule at every point drawn, that the picture fills and is not stretched, that an unreadable file is refused, and that Settings shows the row | Unit tests; emulator: `BackdropTest` (3), `SettingsTest` (1) | Never seen. The chooser cannot be pressed by a test, so the app's own screen with a chosen picture is unverified. Not built: choosing the part shown, a setting for the shade, a picture behind the overlays |
| Card tilt, animated playback buttons, icon transformations | Pending | — | — |

## Phase 13 — security, accessibility, performance

An audit of the source with fixes, plus three new checks in CI. **No device was involved**:
nothing here was seen, heard, timed or tried with TalkBack. Every "checked" below means
"checked by reading the code or by a tool in CI".

### Security and privacy (spec §17)

| Item | What was done | Result |
|---|---|---|
| No internet permission | `tools/check-manifest.py` reads the **merged** manifest of the debug and the release build in CI and fails on `INTERNET` and nine other permissions | **Verified in CI**: absent from both |
| Permissions libraries add | Same check lists every permission; anything not on its written list fails the build | Found `ACCESS_NETWORK_STATE` and `RECEIVE_BOOT_COMPLETED`, added by WorkManager (used by Glance widgets). Kept and listed with reasons; not removable without a device test. The documents used to say "no network permission"; they now say what is true (Removed since; see "After the phases") |
| Exported components | Same check; every exported component must be on the list with its reason | Found Compose's preview activity exported in debug builds (the published APK is a debug build). **Fixed**: the unused dependency is gone. The rest are the five intended ones and three that only the system can call |
| Required intent filters, backup off, no cleartext | Same check | Verified in CI |
| PendingIntents | All eight creation sites read | All immutable; none can be redirected |
| Broadcast receivers | Both registered receivers read | Both not exported |
| Files shared with other apps | Searched for `FileProvider` and URI grants | None; Drifter only takes read permission it is given |
| Logging | Searched; then made a rule in `tools/static-check.py` (runs in CI) | No log call anywhere; a new one fails CI. Also fails on network classes and web views |
| Parsed files | Size caps and failure paths of playlists, subtitles, lyrics, project files, the JSON reader, the sound cache | All capped and all fail closed; regular expressions are bounded. No change needed |
| Finished exports validated | **New**: `ExportCheck` opens the working file before it is saved; an empty or unplayable file, or one missing the picture or sound asked for, fails the export | Implemented, builds; never run |
| Minified release build | `./gradlew :app:assembleRelease` added to CI, blocking | **Builds** (R8 with the libraries' own keep rules; no rule had to be added). Unsigned, not published, **never run** |
| Android Lint | `:app:lintDebug` over all modules added to CI, blocking on errors | First report: 3 errors, 68 warnings, 4 hints. Now 0 errors, 6 warnings. See below |

Lint findings and what became of them:

- Fixed: the screen recorder's module did not itself declare the microphone permissions its
  service type needs (they came from another module); an SDK check lint could not follow in
  `MediaOutput`; four boxed integer states; an obsolete resource folder name.
- False alarm, switched off with the reason written beside it: "missing media browser
  intent filter" (lint reads one module's manifest; the filter is in another and is now
  asserted in the merged manifest).
- Real gap, not fixed, check switched off until it is: no voice search for Android Auto.
- Switched off as noise: reminders that newer library versions exist (the toolchain is
  pinned on purpose), style suggestions, a free-space suggestion that would make the
  pre-export check less cautious.
- Left as warnings: attributes that only newer Android versions read (intended);
  picture-in-picture without a source rectangle; no handling of Android 14's "selected
  photos" access; the media service is exported without a permission (by design: it checks
  callers itself).

### Accessibility (spec §18)

| Item | What was done | Result |
|---|---|---|
| Controls without a spoken role | Every `clickable` read | Six rows that act as buttons now say so |
| Touch targets | Sizes under 48 dp searched | **Fixed**: the equalizer's "delete preset" was a 24 dp cross inside a chip that also deleted without asking. It is now a full-size button with a confirmation. Not fixed: widget buttons are 36–44 dp in the smaller layouts |
| Custom-drawn views | Waveform, timeline, carousel, response curve, visualizers | Each has a description and a non-gesture alternative, or is hidden as decoration. No change needed |
| Sliders | All 14 checked by script | All have a spoken name |
| State by colour alone | Selected and active states read | Each also has a tick, a glyph, a label or a spoken state. No change needed |
| Text at large font sizes | Fixed heights around text searched | None found around text; **not tried on a screen** |
| High-contrast mode | — | Pending. The themes pass AA; there is no separate mode |
| Keyboard and controller navigation | — | Not designed, not tried |
| TalkBack | — | **Not tried**: needs a device |

### Performance, battery, thermal (spec §16)

| Item | What was done | Result |
|---|---|---|
| Performance modes | **New**: Automatic, Battery saver, Balanced, High performance in Settings. The decision is `PerformancePolicy` (9 unit tests): the mode, the phone's battery saver, Android's thermal status and "an export or recording is running" decide whether visualizers run at full rate, half rate or not at all, and whether the interface drops movement | Policy **verified** by tests; the rest implemented, builds. The modes change decoration only: not codecs, preview quality or thread counts |
| Thermal awareness | Through the same policy, from Android 10 | Implemented, builds; no phone has been warm near it |
| Effects reduced during exports and recording | Through the same policy (voice and screen recorder, exports) | Implemented, builds |
| Main-thread work | Decoding, file reads and codec work searched | All on background threads except Media3 Transformer, which must be driven from the main thread. No change needed |
| Caches and bitmaps | All caches and decode sites read | Byte-bounded; decoded at display size (before Android 8.1/10 a video still is decoded whole, then scaled) |
| Wake locks and services | All read | The export wake lock has a time limit; each service stops when its work ends |
| Measurements: frame rate, start-up, memory, battery, heat, large libraries | — | **None.** No figure exists for anything |

### Housekeeping

Seven screen files over the project's 400-line guideline were split by responsibility
(settings rows, the queue sheet, Now Playing extras, video library screens, playlists,
player overlays, editor dialogs). No behaviour changed.

## Phase 14 — testing

**The app now runs.** Until this phase no line of Drifter had executed on Android. A job in
CI now starts an Android 14 emulator (a Pixel 6's screen, Android's own SDK tools, no
third-party action), installs the debug build and runs instrumentation tests against the
real application: its database, its settings, its media service, Android's decoders and
encoders, Media3's Transformer, and the screens themselves through the Compose test
interface. Media for the tests is generated on the spot (a tone as WAV, a moving-brightness
picture encoded with the emulator's H.264 encoder); nothing is downloaded.

Last run: 52477675695, emulator job: **37 passed, 0 failed, 0 skipped**.

What this is not: a phone. The emulator has software codecs, no Bluetooth, no real
speaker, microphone or camera, no speech engine, no launcher worth judging looks on, and
nobody watching the screen. A test that passes says the thing happened; it does not say it
looked or sounded right.

### What ran, and what each test asserts

| Test | Asserts | Result |
|---|---|---|
| Launch: four modes | The app starts; four tabs in the fixed order, left to right; each opens its first screen; the open mode survives the activity being rebuilt and the phone being turned | Passed (4) |
| Installed app | Android's record of the installed app has no `INTERNET` permission and none of five broad ones; **Android refuses the app an internet socket**; exactly five components are open to other apps; one widget is registered, with its settings screen and no polling | Passed (4) |
| Database | A version 1 database is migrated to version 4 by the app's own migrations, passes Room's schema validation, and keeps its data; exports run oldest first; unfinished ones are marked after a restart | Passed (2) |
| Preferences | Settings written to storage are read back; nothing else changes | Passed (1) |
| Playback service | The service accepts the app as a controller and plays nothing unasked | Passed (1) |
| Music, end to end | A WAV put into the phone's library is scanned, shown on the music home, found by search, played; the player reports playing and its position advances; pause holds the position; Now Playing and the queue open and close; **a widget shows the title and its Play button starts playback**, then shows Pause | Passed (1) |
| Video, end to end | An MP4 put into the library is listed with its length, opens in the player, plays, and Back returns to the library | Passed (1) |
| Edit and export, end to end | Music Editor: a library song is opened, selected, duplicated and exported as WAV; the new file is in Music/Drifter, twice as long, byte-exact in size; the original is unchanged. Video: a clip is trimmed by a second at each end and exported; the new file is in Movies/Drifter at the cut length; the original is unchanged | Passed (2) |
| Settings | Turning tab labels off takes effect at once, survives a rebuild, and can be turned back; a performance mode can be chosen and is remembered | Passed (2) |
| Widget drawing | Placed in a host at the smallest, wide and largest sizes, the widget draws the controls of that layout | Passed (3) |
| Largest font size | At 200 % font size, no text of Drifter's own on the four first screens is shortened or cut off | Passed (1), after two fixes below. Since then also the screens with a sound or a video open (`LargeTextWithMediaTest`) and eleven dialogs and sheets, where every control must also be within reach (`LargeTextDialogsTest`: one fault found on the 320 dp screen, a bookmark's row, fixed) |
| Project files | Save and read back; a damaged save falls back to the one before, and saving again keeps the good backup; a project with no readable file says so; delete removes every file; an id that is not ours is never written | Passed (4) |
| Sound decode and export | A WAV decodes to exactly its samples with a correct waveform outline; a second open reuses the working copy; an edit exported as WAV is sample-exact; as M4A it reopens as AAC with the right rate, channels and length; a changed source is refused; a file that is not sound is reported, not crashed on; the export check rejects empty and broken files | Passed (7) |
| Video export | A trimmed clip exports at its cut length and size; two clips of different shapes join into one 16:9 picture of the summed length; a sound-only export of a silent video fails with a reason | Passed (4) |

### What the tests found

- **Tab labels lost their second word at the largest font size**: "Audio edit" and "Video
  edit" both showed as a bare first word, so two tabs read "Video". Fixed: tab labels now
  grow with the font size only up to 130 %.
- **Row titles on both editors' home screens were shortened with an ellipsis at the largest
  font size.** Fixed: they wrap to as many as three lines.
- Nothing crashed. Every other failure during the phase was a mistake in a test, and each
  was a lesson about the app worth keeping: on a 320 dp wide screen the middle of the mini
  player is its Previous button; the exports list keeps earlier exports; a widget draws its
  smallest layout until its host gives it a size.

### Written but not able to run here, and not written

| Item (spec §21) | State |
|---|---|
| Voice recorder, screen recorder, video recorder, text-to-speech | No test: the emulator has no usable microphone, camera or speech engine, and the screen recorder needs Android's consent dialog. Device-dependent |
| Bluetooth, headphone unplugging, audio focus, calls interrupting | Cannot be tested without hardware |
| Gapless playback, crossfade, equalizer by ear, visualizer timing | No test; needs ears or measuring equipment. Visualizers were off during the tests (they rest when system animations are off) |
| Hardware decoding, HDR, high resolutions, real cameras' files | Emulator codecs are software and small |
| Video Editor screen (timeline, preview), subtitles on screen, gestures, picture in picture, lyrics screen, equalizer screen | No test opens them yet |
| Android Auto | Not tested; the browse tree's ids are unit-tested |
| The widget on a real launcher; its other buttons | Only drawing and Play were tested, in a test host |
| TalkBack, keyboard, controller | Needs a device and a person |
| Memory, CPU, GPU, battery, heat, start-up time, large libraries, macrobenchmarks | **Nothing measured** |
| Process death and restoring the queue after a force-stop | A test cannot kill its own process; rebuilding the activity is tested instead |
| Other Android versions, other screen sizes | (Since run: see "After the phases". At phase 14:) only Android 14 at 1080 × 2400; one earlier run happened to use a 320 dp wide screen and the same tests passed there |
| The minified release build | Compiles; every emulator job installs it and walks through it from outside: a sound is put on the phone, the app is started, the sound is listed, played (Android's own record of media sessions says so) and paused at a media key, each of the four modes and Settings is opened, and a crash is looked for after every step (on all eleven emulator jobs, Android 8.0 to 17 and the small screen). Its other features are not tested |

## Phase 15 — final builds, documentation, delivery

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Deliverables set against the specification's list | `final-delivery.md`: 40 lines, each with its state | Each "delivered" re-read against a file or a test | — |
| Testing report | `testing-report.md` | Counts checked against the test sources and the CI log | — |
| Performance report | `performance-report.md`: says that nothing was measured, and how to measure | — | — |
| Installation instructions | `installation.md` | Not followed on a phone by anyone yet | Unverified |
| Format matrix | `format-compatibility.md`: each row tested on the emulator, expected, or not available | The "tested" rows are the emulator tests | Eight rows verified on an emulator; the rest expected |
| This report | A Verification column in every feature table; "verified" re-read against tests that ran | — | — |
| Minified release build | Unsigned; no key exists (deferred by the owner) | Compiles in CI; installed and started on the emulator, where it shows its four tabs | Starting verified on an emulator; nothing else |
| Version name | `0.1.0-preview` | — | — |

## Device checklist for the owner

Items 1, 2, 3, 6 (part), 13 (part), and the export journeys are now also run automatically
on an emulator (phase 14). A phone is still the only place to judge how any of it looks,
sounds and feels, and the only place for Bluetooth, the microphone, the camera and speech.

Once an APK exists, these are the first things to try, in order:

1. Launch. Four tabs in order; swipe between them; each shows its own home screen.
2. Music tab → Allow access → the library fills. Note how long the first scan takes.
3. Tap a track: sound, mini player, notification, lock-screen controls.
4. Lock the phone and switch apps: playback continues.
5. Headphones out: playback pauses. Bluetooth buttons: play/pause/next/previous work.
6. Now Playing: seek, shuffle, repeat, speed, favorite, queue (move, remove, clear).
7. Force-stop the app and reopen: the queue is back, paused, at the same position.
8. Settings: each theme; labels off; animations off; exclude a folder and watch it leave.
9. Playlists: create, add tracks, export, delete, import the exported file.
10. Music home: swipe the carousel; try each of the ten styles in Settings. Say which look
    wrong: none has been seen on a screen yet.
11. Equalizer: turn it on, pick Bass boost, move a band while music plays; the change
    should be immediate. Try balance and mono with headphones.
12. Lyrics: play a file with embedded lyrics; import an .lrc; tap a line; adjust timing.
13. Sleep timer (5 minutes), pitch, A–B repeat, and the Adaptive Artwork theme.
14. Widget: add "Drifter player" from the home screen's widget list. Save its settings,
    then resize it through 2 × 1, 4 × 1, 2 × 2, 4 × 2 and 4 × 4. Say which sizes look wrong.
15. Widget controls with Drifter open, in the background, and swiped away from recents:
    play/pause, next, previous, favorite, shuffle, repeat. After swiping the app away, the
    first press of play is the one most likely to fail.
16. Add a second widget with different settings; restart the phone; both should still
    show the last track.
17. Video tab → Allow access → the videos appear with thumbnails. Try the tabs, sort, grid
    and list, search, a folder, hide a video and show it again.
18. Play a video: sound and picture, the seek bar, skip buttons, speed, picture size, rotate,
    lock. Close it part-way and reopen: it should continue from there.
19. Gestures: double tap left/right/centre, swipe sideways, swipe up/down on each side,
    pinch, press and hold. Say which feel wrong; none has been tried on a screen.
20. Subtitles: a video with built-in subtitles; then choose an .srt file. Change the delay
    and, in Settings, the size and colour.
21. Press home while a video plays: it should shrink to a floating window with a play/pause
    button. Tap it to return.
22. Try the largest and oddest files you have (4K, HEVC, MKV with AC-3 sound, AVI). Note
    which fail and what the message says.
23. Export: in the Video tab open a video's menu → "Trim, convert or extract sound". Keep
    10 seconds, 720p, Export. Watch the progress in Exports and projects and in the
    notification; press Play when it finishes; find the file in Movies/Drifter.
24. Export again as "Sound only"; play it; find it in Music/Drifter.
25. Start a long export and cancel it. Start another, swipe Drifter away from recents, and
    see whether it finishes. Start one, force-stop Drifter, reopen: it should say
    "Interrupted" and offer "Export again".
26. In Exports and projects: continue a project, rename, duplicate and delete one. Move the
    source video in a file manager, continue its project: it should ask for the file.
27. Music Editor: open a song from the library. Check the waveform, drag a selection, play
    it, loop it. Try each tool and Undo/Redo. Listen for clicks at cuts and for clipping
    after Louder. Close, reopen the project from Recent projects: the edits should be there.
28. Export the edit as M4A and as WAV; play both from Exports and projects.
29. Voice recorder: record, pause, resume, stop. Find the file in Music/Drifter. Record
    with the screen off and with Drifter in the background. Start a recording, force-stop
    Drifter, reopen: a "Recovered recording" should appear.
30. Open a long file (20 minutes or more) in the editor and say how long it takes and
    whether scrolling and zooming stay smooth.
31. Android Auto, if available: Drifter in the media apps, the six categories, play an
    album. A sideloaded build appears only after "Unknown sources" is switched on in
    Android Auto's developer settings.
32. Video Editor tab → "New project from your videos": tick three videos, of different
    shapes if you have them. The editor opens: play, tap clips, drag the position slider.
    Say whether the picture, the timeline and the tools fit on the screen, upright and on
    its side.
33. Split a clip at the playhead; trim one with the slider and the step buttons; mute one;
    duplicate, move and remove clips; Undo and Redo through all of it. Watch for the preview
    showing the wrong moment after an edit, and for sound on a muted clip.
34. Change Shape to 9:16 and 1:1: the black frame in the preview should change and each
    clip sit inside it whole.
35. Export the project (720p). Play the result: clips in order, cuts where you made them,
    muted parts silent, bars where shapes differ, sound in step with the picture across
    joins. This is the step most likely to fail; note the message if it does.
36. Close the editor and reopen the project from Recent projects. With the editor open,
    switch to another app for a while and return. Move one source video in a file manager,
    reopen the project: the clip should be outlined in red with "Replace file" on offer.
37. Text-to-speech (Video Editor or Music Editor tab): type two paragraphs, choose a
    language and voice, change speed and pitch, Listen. Save as WAV and as M4A; find both in
    Music/Drifter and play them; check the pause between paragraphs and that quieter
    "Loudness" gives a quieter file. Say what the screen shows if no voices appear.
38. Screen recorder: Start, agree in Android's dialog, watch the countdown, leave Drifter,
    do something, stop from the notification. Play the result: picture sharp, in step, no
    black frames. Repeat with the microphone on, at 720p, at 60 frames, and with Pause.
    Note what happens when the screen locks or the phone is turned while recording.
39. Video recorder: allow the camera; record with the rear and the front camera, upright
    and sideways; try zoom, tap to focus, brightness, the light, pause and resume. Check
    the saved video is upright and has sound. Press home while recording: what was recorded
    should be saved.
40. From each recorder press "Edit in the Video Editor" and check the recording opens as a
    project; from text-to-speech press "Edit this sound".
41. Start a screen recording and force-stop Drifter; reopen: the recorder should say that a
    recording cut short was removed.
42. Now Playing with music playing: a row of bars under the artwork should move with the
    music. Watch whether it is in time (clap-like sounds are easiest to judge); if the
    picture runs ahead or behind, change Settings → Visualizer → Timing and say what value
    fits, on the speaker and on Bluetooth.
43. Settings → Visualizer: try each style, the bar counts, sensitivity, smoothing and the
    spectrum colours. Say which styles look wrong. Pause: the picture should settle and
    stop. Seek, skip to the next track and change the speed: it should stay in time.
44. Turn on battery saver, or Reduced motion: the visualizer should disappear.
45. Settings → Appearance: choose accent colours on a dark theme and on Pure Light; move
    the colour-wheel slider; change Corners. Check buttons, sliders and switches stay
    readable in every case.
46. Settings → Performance: with music playing on Now Playing, choose Battery saver (the
    visualizer disappears, screens fade instead of sliding), Balanced (it moves a little
    less smoothly) and High performance. In Automatic, start an export and return to Now
    Playing: the visualizer should be gone until the export ends.
47. Equalizer: save a preset, select it, press "Delete preset": a question appears first.
48. Turn on TalkBack and walk each tab: say which controls are unnamed, unreachable or
    confusing. Set the system font size to its largest: say where text is cut off.
49. Android's app info → Permissions → All permissions: besides media, microphone, camera
    and notifications it lists "view network connections" and "run at startup". Both come
    from the widget library (see known limitations). Say if you want them removed; that
    needs a check that widgets still work afterwards.
50. Settings → Display → Font size at its largest: the four tab labels should still be
    whole (they stop growing at 130 %); the rows on the Music Editor and Video Editor
    home screens should wrap, not end in "…". Say where else text is cut off: only the
    four first screens were checked automatically.

## After the phases: gap fixes, round 1 (2026-12-29)

The owner asked for the known gaps to be fixed before more is built; the plan is
`roadmap.md`. This round widened the testing first, because a gap that tests can find is
cheaper than one a user finds.

**What the wider testing found** (CI run 52532108262, the first on nine emulators):

| Where | Finding | Fix | Verification |
|---|---|---|---|
| Android 15 and 16 | **No export ever started.** The export service asked for the `mediaProcessing` foreground type through the support library's helper, which drops types newer than Android 14; Android refused the start and the refusal was swallowed. Present since phase 8 | The service starts itself with the platform call on Android 15+; a refused start now marks waiting exports "interrupted" with the reason | **Verified on emulators**: both export tests pass on Android 15 and 16 (run 52535559423) |
| Android 10 | A saved video was listed as 0:00 long | A scan of the saved file is asked for; the test waits for the length | **Verified on an emulator** (Android 10): the length arrives. Not separated: whether the scan request or the waiting made the difference |
| 320 dp screen, largest font | "Audio edit" and "Video edit" tab labels cut | Labels step down until the widest of the four fits (`TextFit`) | **Verified on an emulator**: `LargeTextTest` passes on the small screen |

**What was changed besides**

| Change | Implementation | Testing | Verification |
|---|---|---|---|
| WorkManager's `ACCESS_NETWORK_STATE` and `RECEIVE_BOOT_COMPLETED` removed from the app | App manifest removes them; the manifest check forbids them; CI names the WorkManager version (2.7.1) | `InstalledAppTest` asserts the installed app does not hold them; the three widget tests run without them | **Verified on emulators** (Android 8.0 to 16): widgets draw and their buttons work. Not verified: a real launcher, or a widget across a restart |
| Emulator runs on Android 8.0, 9, 10, 12, 13, 15, 16 and a small screen, beside Android 14 | One CI job each | 37 tests each; 33 on Android 8.0 and 9 (four skipped: they need Android 10 to put a file in the library) | All nine jobs passed in run 52535559423 |
| "Play next" under shuffle; queued tracks land after the playing one | `ShuffleOrders` (pure) and `ShuffleAwarePlayer` round the service's player | 6 unit tests for the ordering | Ordering **verified**; the player wiring is **implemented, builds** (the music test passes through the wrapper but does not use shuffle) |
| Pitch remembered between sessions | Saved with speed | None of its own | **Implemented, builds** |
| A video reached with next/previous continues where it was left | `VideoPlayerController.step` | None of its own | **Implemented, builds** |
| Picture-in-picture's source rectangle | `VideoFrame.visible` (pure), `PictureInPictureState.sourceRect` | 3 unit tests for the rectangle | Rectangle **verified**; the effect is **device-dependent** (it is an animation) |

Checks after this round: 244 unit tests pass (locally and in CI), 0 Kotlin warnings, Lint 0
errors and 5 warnings, both merged manifests pass with the two permissions forbidden, the
minified build starts on all nine emulators.

## After the phases: toolchain upgrade (2026-12-29)

Roadmap stage A2. The versions are in `CLAUDE.md` §5; what was deliberately not taken
(Kotlin 2.5.0, Room 3, targetSdk 37) and why is in §6.

| Step | Result |
|---|---|
| Build system: AGP 8.13.2 → 9.5.3, Gradle 8.14.3 → 9.6.0, Kotlin 2.2.20 → 2.4.21, KSP → 2.3.16, Hilt → 2.60.1 | Built and passed everything at the first attempt (run 52542014226): 244 unit tests, lint, both manifests, 37 tests on nine emulators |
| Libraries: Compose 1.13 / Material 3 1.5, Media3 1.11.2, Room 2.8.5, DataStore 1.3.0, Glance 1.2.0, CameraX 1.7.0, Lifecycle 2.11.1, Coil 3.5.0, coroutines 1.11.0; compileSdk 37.1 | Compiled at once. Four things to settle (below); after them run 52548333008: build job green, all tests pass on Android 8.0 to 16 and the small screen |
| An Android 17 emulator added | 35 of 37 pass; two export-engine tests fail, cause not found. **Not verified on Android 17** |

Settled in the library step: Media3's new system-only Bluetooth activity listed in the
manifest check; message panels made to scroll (text was cut on the small screen with the
new Compose); one test steadied; the emulator script taught the new system-image names.

Left by the upgrade, all recorded in `known-limitations.md` and `roadmap.md`: about fifty
deprecation warnings from the new libraries (there were none before); the Android 17
failures; `CompositionPlayer` is now usable but not yet used.

Not re-verified by this upgrade, because no test covers them: everything marked
"implemented, builds" in the tables above. The new libraries compile with that code; that
is all that is known.

## After the phases: gap fixes, round 2 (2026-12-29)

| Change | Implementation | Testing | Verification |
|---|---|---|---|
| Deprecated APIs replaced (sliders, tab rows, queue sheet, test rules, the export engine's hand-over to Transformer, two Media3 overrides) | One slider wrapper and one range-slider wrapper in the design system; the rest in place | Every existing test, on ten emulators | 0 compiler warnings (were 50); all tests pass (run 52566394871; see `testing-report.md`). Sliders, tab rows and the queue sheet themselves are opened by few tests: **implemented, builds**, except where a test passes through them |
| An export goes on after leaving the app | A foreground service; the export is queued from the view model's scope, so it does not need the screen it was asked from (2026-12-31: it did, and was lost when the screen stood still) | Test: Export, Home at once, nothing of the screen looked at again, then the file is looked for in the library | **Verified on emulators**, Android 10 to 17 |
| Why exports failed on Android 17 in the engine's tests | They were built declaring Android 17; they now declare 16, as the app does | Three temporary tests told the causes apart, then were removed | All 38 tests pass on the Android 17 emulator. Raising the app's target to Android 17 is **blocked**: it brings a decoder failure not yet understood |
| An export failure carries the encoder library's own words | `ExportOutcome.Failed.technical` | Used by the tests' messages | Not shown, stored or logged |
| CI steadier | Wrapper download timeout 60 s; the emulator's install is retried | Two jobs had failed on downloads | Seen to pass since; a download can still fail |

## After the phases: gap fixes, round 3 (2026-12-29)

| Change | Implementation | Testing | Verification |
|---|---|---|---|
| Tests for screens none opened | `MoreScreensTest`; a step in `VideoEndToEndTest` | Equalizer and lyrics from Now Playing; a Video Editor project made, split, undone, redone and listed; the subtitle options | **Verified on emulators** (Android 10 to 17 and the small screen) for what each does; these screens' other functions remain "implemented, builds" |
| Large-text check on Settings and Exports | `LargeTextTest`, second test, scrolling through both | Found theme names and, on a small screen, settings names cut | Fixed (they wrap); **verified on emulators** |
| High contrast | Settings → Appearance; `HighContrast` (pure), `ThemeSpec.highContrast()` | 5 unit tests for any colours; `SettingsTest` switches it on, rebuilds, switches it off | Colours **verified**; the switch **verified on emulators**; how it looks unseen |
| Android 14+: only chosen videos | `MediaAccess` (pure), a note with Change above the Video tab's library, the editor's picker | 4 unit tests | Rule **verified**; screens **implemented, builds** (a test cannot take a permission away) |
| Widget buttons at 48 dp | Not done | | Needs a launcher: reason in `known-limitations.md` |
| Settings search | A field above the list; every word typed must be in a setting's name, description or heading; rows of one setting are found together; a heading stays only over something found; "nothing found" says what was looked for and offers the whole list | 13 unit tests; `SettingsTest` on the emulators | Verified on an emulator |
| Each track's own cover | The cover in the track's file is what its row, Now Playing, the queue, the mini player, the carousel, the widget and the Adaptive Artwork theme show; the album's picture only for a file that has none and names an album | 6 unit tests; `TrackArtworkTest` on the emulators (Android 10 and later). Reported from the owner's phone, not yet seen fixed there | Verified on an emulator |
| Queue drag and drop | A row of the queue is held and dragged to its place; the arrows stay | 7 unit tests; `QueueOrderTest` | Verified on an emulator |

Found and left open: on the Android 10 emulator, Back does not close the subtitle options
over a video. Found and noted: a queued track whose file is deleted stays queued until it
is skipped.

## Stage C1: Video Editor tools (begun 2026-12-29)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Clip volume, sound fades, speed, turn, flip, crop: the rules | `Clip`, `ProjectEditor`, `ClipSound`, `ClipLook`, `Timeline`, `ProjectCodec`, `ExportPlan` (all pure) | 25 unit tests: ranges, fades that never overlap and are refitted when a clip shortens, no fade left at a split, timeline times under speed, shown size after crop and turn, a flip as seen on a turned picture, the export canvas, saving and loading, old files, repair of bad values | **Verified** as rules |
| The same in an export | `ExportEngine` (Media3 `Crop`, `ScaleAndRotateTransformation`, `setSpeed`), `ClipGainProcessor` (own: volume and fades by `ClipSound.gainAtUs`, held at the limit instead of wrapped) | `ClipToolsExportTest`, 8 tests on every emulator: picture size and which way round after crop, turn, flip; length after speed; loudness after volume and in a fade | **Verified on emulators** (Android 8.0 to 17). Sound follows speed in pitch too |
| The same in the preview | `ProjectPreview` on Media3's `CompositionPlayer`, given the composition `ProjectComposition` builds for the export; `ExportPlan.previewFrame` (3 unit tests) | `MoreScreensTest`: the preview plays a project, and plays it again after speed and volume are changed | **Verified on emulators** (Android 10 to 17) that it plays and keeps time. That the picture and sound in the preview match the export rests on both being built by the same code; the preview's picture itself is not looked at by a test. Not run on Android 8.0 and 9 |
| Controls for them | `ClipToolPanels`: speed (nine steps), sound (volume, fade in, fade out), picture (turn left and right, mirror, flip upside down, crop by four sliders, reset); crop and flips are given as seen (`ClipLook.cropAsSeen`, 5 unit tests; `flipAsSeen`); the clip's line says what was done (`ClipLook.summary`, 2 unit tests) | `MoreScreensTest.theClipToolsChangeTheClipAndWhatIsExported`: through the screen, then exported; the file is three seconds for a six-second clip at double speed | **Verified on emulators** (Android 10 to 17) for speed end to end and for the other controls changing the project; fades have a control but no test through the screen. Looks unseen |
| Transitions: fade through black, fade through white | `Transition` on the clip before the join, `Transitions.pictureFades`, `PictureFade.shadeAt` (pure); `PictureFadeEffect` in `ProjectComposition`; `TransitionPanel` | 14 unit tests (half on each side, the project's end, never more than half a clip, moving and splitting clips, saving, bad values); `TransitionExportTest`, 4 tests on exported frames; `MoreScreensTest` chooses one through the screen and plays the preview | **Verified on emulators** in the export (Android 9 to 17; on 8.0 without the project's-end case) and for the control changing the project. In the preview: plays, picture not looked at. **Partial** against the specification's list: crossfade, slide, push, zoom, rotation, wipe, blur, dissolve, flash and their settings are not built |
| Text on a clip | `ClipText` on the clip, `ProjectEditor.addText` / `changeText` / `removeText`, `ClipTexts.sanitize` (pure); `ClipTextOverlay` in `ProjectComposition`; `TextPanel` | 15 unit tests (ranges, caps, following the clip through trim, speed, split, move, copy; saving; bad values); `ClipTextExportTest`, 3 tests on exported frames; `MoreScreensTest` types, places, colours, changes and removes words through the screen and plays the preview | **Verified on emulators** in the export (Android 8.0 to 17) and for the control changing the project. In the preview: plays, picture not looked at; how the letters look is unseen. **Partial** against the specification's list: animated text, titles and lower thirds as styles, captions and subtitle import, fonts and custom fonts are not built |

## Stage C2: Music Editor tools (begun 2026-12-29)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Export an edit as FLAC | `AudioEditExporter.writeFlac` (the phone's encoder through MediaCodec); `Flac` (pure): the opening block read, written where the encoder gives none, the length written in, and on Android 8.0 the last block written plainly | 12 unit tests; `SoundExportTest`: the file says its length, is smaller than WAV, and Android decodes it back to exactly the samples | **Verified on an emulator**: measured on every emulator from Android 8.0 to 17. Never on a phone |
| Tempo of the whole sound, at the same pitch (0.5 to 2 times) | `SoundSpeed` on the `AudioEdit`; `SpeedRenderer` and `EditOutput` (pure); used by the preview player and every export; `Project.durationMs` and the size estimate follow | 19 unit tests (with pitch); `SoundExportTest`: at twice the tempo half the frames, 440 Hz kept, as loud; through the screen: set by the slider, undone, redone, exported half as long | Length, pitch and loudness **verified on an emulator**. How it sounds: unverified, nobody has heard it. Preview speed on a phone: unmeasured |
| Pitch of the whole sound, at the same tempo (±12 semitones) | The same | `SoundExportTest`: an octave up gives the same frames at 880 Hz. The Pitch dialog itself is not pressed by a test (it is the Tempo dialog's code with other numbers) | Result **verified on an emulator**; the control unverified; by ear unverified |
| Equalizer for the whole sound (ten bands, bass, treble, level; the player's settings to start from) | `AudioEdit.tone`, `AudioEditor.setTone`, `ToneRenderer` on the player's `EffectChain`, `EditTone` (pure); `ToneDialog`; Flat | 11 unit tests; `SoundExportTest`: the 1 kHz band at -12 dB makes a 1 kHz tone a quarter as loud; through the screen: a setting and a slider applied, said in words, taken off, undone, exported | Loudness **verified on an emulator**; the dialog verified for one setting and one slider; by ear unverified |
| Smoothing at cuts (5 ms, a switch; on in new projects) | `AudioEdit.smoothCuts`, `CutSmoother` in `AudioRenderer` (pure); a chip beside the cutting tools | 12 unit tests; `SoundExportTest`: a cut from crest to trough has no step and only the 5 ms before it differ; through the screen: on in a new project, switched off, undone | **Verified on an emulator** as "no step"; by ear unverified |
| Joining other sounds to the end (from the library's list or a file; any rate, mono or stereo; up to 16) | `AudioPart`, `AudioSources`, `AudioEditor.appendSource`, `JoinedSource`, `JoinedPeaks` (pure); `EditSound`, `PcmStore.openEdit`; "From your library" and "A sound file" in the editor | 18 unit tests; `SoundExportTest`: a mono half-rate sound joined to a stereo one, measured; a changed file refused by name; through the screen: a second library sound added, undone, redone, exported | Length, pitch, loudness and channels **verified on an emulator**; the library route verified through the screen; the file picker route unverified (Android's own picker); by ear unverified |
| A second sound under the edit: where it starts, its level, repeat, faded ends | `UnderTrack`, `AudioEditor.setUnder`, `UnderMixer` in `EditOutput` (pure); `EditSound` opens and checks its file; "Under: from your library", "Under: a sound file", Level, Start at playhead, Repeat, Fade ends, Remove | 14 unit tests; `SoundExportTest`: what is added from its start is that sound at its level in both channels, nothing before it; a changed file refused; through the screen: put under, level, repeat, fades, removed, undone, exported | The mix **verified on an emulator**; the library route and those controls verified through the screen; "Start at playhead" and the file picker route unverified; by ear unverified |
| MP3 output by Drifter's own encoder: constant bit rate, 128 to 320 kbit/s, from sound at 32, 44.1 or 48 kHz, one or two channels; another rate refused in the dialog with the reason | Implemented, builds | 40 unit tests; ffmpeg's decoders by hand (`tools/check-mp3.sh`). Emulator: SoundExportTest (Android's decoder reads the tone back; a refused rate) | Verified on an emulator and against ffmpeg as a file that decodes to the sound. How it sounds is unverified: a first encoder, nobody has listened |
| MP3: a sharp start (a drum, a click, a sound that is there at once) is given the format's short windows, and what lies before it a finer step | Implemented, builds | 9 of those unit tests; ffmpeg: the error more than 9 ms before a burst is 72 dB under it at worst at 128 kbit/s (38 with long windows only) | Verified as a stream and by measurement; not listened to |
| MP3: two sides that are alike are said as their sum and difference, frame by frame, where that takes fewer bits | Implemented, builds | 5 of those unit tests; ffmpeg: a music-like sound nearly alike on both sides is 25 dB a band above its error at 128 kbit/s (20 side by side). Emulator: SoundExportTest asserts that its file is mostly such frames before Android's decoder reads it | Verified as a stream and by measurement; not listened to |
| MP3: the error weighed by what the ear hears (a model of hearing and the format's scale factors) | Built and switched off: nothing in the app asks for it | 8 unit tests; ffmpeg reads the files rightly | Verified as a stream; measured less exact with it on average and on a music-like sound; whether it sounds better needs ears, so it stays off |
| OGG (Opus) output | Not built; possible on Android 10 and later with the phone's encoder | — | — |

## Stage C3: player features (begun 2026-12-30)

| Feature | Implementation | Testing | Verification |
|---|---|---|---|
| Fade between tracks, 0 to 12 seconds: the ending track goes down, the next comes up; a chosen or skipped-to track starts full | `TrackFades`, `JoinFader` (pure, `:media:dsp`); `EffectsAudioProcessor` applies it per stream from what Media3 says of the stream's track and position; `UserPreferences.trackFadeSeconds`; a slider in Settings | 14 unit tests; `SettingsTest`: set by the slider, remembered, set back; `MusicEndToEndTest`: with the fade set, a track that follows itself goes on playing without an error | The curve and rules verified; the setting **verified on an emulator**; that playback survives a join with the fade on **verified on an emulator**; **what is heard is unverified** (no test can listen, nobody has) |
| Loudness between tracks from ReplayGain tags: off, every track equally loud, every album equally loud | `ReplayGain`, `GainRamp` (pure, `:media:dsp`); tags read in `DrifterRenderers`' sink wrapper from the format the player hands over, kept by track; applied in `EffectsAudioProcessor` from a stream's first sample; `UserPreferences.replayGainMode`; three choices in Settings | 20 unit tests; `SettingsTest`: chosen, remembered, set back; `LoudnessTagsTest`: a FLAC tagged -12 dB heard at a quarter, the untagged one after it as recorded, both as recorded with the setting off | The rules verified; the setting and the measured loudness **verified on an emulator** (Android 9 to 17; FLAC files). MP3 and M4A tags: implemented, builds, no test file. **Unheard** |
| Measuring the loudness of files that have no figures; a preamp for this alone | Not built | — | — |
| Video playlists (the specification's playlists and custom collections): named lists in the user's order; made from the Playlists tab or a video's menu; played in order; move up and down, take out, rename, delete | `VideoPlaylists` (pure); database version 5 (`video_playlists`, `video_playlist_items`, migration 4 to 5); `VideoPlaylistRepository`; `VideoPlaylistScreens` | 7 unit tests; `DatabaseTest` (migration from versions 1 and 4, order, deletion); `VideoEndToEndTest` makes, opens, plays from, empties and deletes one through the screen | **Verified on an emulator** (Android 10 to 17). Rename and Move through the screen: implemented, builds, the rules verified |
| A subtitle file's timing kept with its video | `video_state.subtitle_delay_ms`; written on every change, read with the file | `DatabaseTest`; `VideoEndToEndTest` | **Verified on an emulator** |
| Dragging to reorder a playlist, adding several videos at once, saving a video playlist as a file | Not built | — | — |
| A track's details edited in Drifter: title, artist, album artist, genre, year, track number; shown in every list, group and search; "As in the file" puts them back; the file is never written | `TrackEdits` (pure); database version 6 (`track_edits`, migration 5 to 6); the overlay in `LibrarySyncer` and `MusicRepository.setTrackEdit`; `TrackEditDialog` from a track's menu | 9 unit tests; `DatabaseTest`; `MusicEndToEndTest`: edited, shown, found by search and put back through the screen, and kept when the library writes the file's row again | **Verified on an emulator** (Android 10 to 17). Album artist, genre, year and track number through the screen: implemented, builds, the rules verified |
| An album renamed as a whole in Drifter: the album list, the open album's heading and search follow; the album stays one album with its artwork; "As in the files" puts the name back | `TrackEdits.apply(…, albumTitle)` (pure); database version 7 (`album_edits`, migration 6 to 7); `MusicRepository.setAlbumTitle`; `AlbumRenameDialog` from the album's screen | 2 unit tests; `DatabaseTest`; `MusicEndToEndTest`: renamed, listed, opened and put back through the screen, and kept when a track's row is written again | **Verified on an emulator** (Android 10 to 17) |
| Moving one track to another album, artwork, several tracks at once, writing the details into the file | Not built | — | — |
| Crossfade in which two tracks are heard at once | Not built: needs a second player kept in step with the first | — | — |
