# Feature completion report

Updated 2026-12-29 (UTC), after spec phase 6. Phases 1–6 are written; phases 7–15 are not.

**How to read this.** "Implementation" says whether the code exists. "Testing" says what was
run. "Verification" says whether there is a recorded result proving it works.

**The project builds.** Every push is compiled by GitHub Actions, which runs the unit tests
and publishes a debug APK (first green run: 52416923919; phase 5: 52431953493; phase 6: 52435241214).
**Nothing has been run on a device or emulator**, so no Android behaviour is verified yet:
"builds" means the code compiles, not that it works. The words used are defined in
`CLAUDE.md` §25.

## Summary

| Area | Implementation | Testing | Verification |
|---|---|---|---|
| Music playback | Partial (playback, queue, background, equalizer and effects, sleep timer, pitch, A–B repeat, lyrics, carousel, Android Auto browsing; no crossfade or ReplayGain) | Unit tests for the audio maths and parsers | Audio maths verified; nothing verified on a device |
| Music editing | Pending | — | — |
| Video playback | Pending | — | — |
| Video editing | Pending | — | — |
| Home-screen widgets | Implemented, builds (one resizable widget with five layouts, per-widget settings) | Unit tests for the saved now-playing state only | Unverified: never placed on a home screen |
| Recording systems | Pending | — | — |
| Export systems | Pending | — | — |
| Themes and customization | Partial (12 palettes, shapes, motion profiles, Adaptive Artwork follows the playing track; no ambience, no custom themes) | Contrast script, colour-picking tests | Palettes verified for contrast only |

## Verified by tests

`tools/verify-pure.sh` → `OK (66 tests)` on 2026-12-29 (Kotlin 2.0.21); the same tests run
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
| Theme ambience (embers, stars, …) | Pending (phase 12); themes declare it but nothing draws it | — | — |
| Adaptive Artwork theme | Implemented, builds: accent follows the playing track's artwork, kept readable | Colour logic: 7 tests | Colour logic verified; on-device look unverified |
| Four-destination bottom bar in the specified order | Implemented, builds | None | Unverified |
| Swipe between modes | Implemented, builds | None | Unverified |
| Independent history and scroll restoration per mode | Implemented, builds | None | Unverified |
| Optional navigation labels, haptics, animated transitions, reduced motion, animations off | Implemented, builds | None | Unverified |
| Customisable navigation indicators / appearance | Pending | — | — |
| Splash screen | Partial: system splash with brand background and icon; no custom animation | — | Device-dependent |

## Phase 3 — scanning, storage, database, metadata

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| MediaStore audio scan, no file copying | Implemented, builds | None | Device-dependent |
| Incremental, asynchronous sync into Room | Implemented, builds | Diff logic: 3 tests | Diff verified; database writes unverified |
| Automatic rescan when files change | Implemented, builds | None | Device-dependent |
| Manual rescan | Implemented, builds | None | Unverified |
| Excluded folders, minimum track length | Implemented, builds | Folder matching: 3 tests | Matching verified; end to end unverified |
| Multiple user-selected music directories | Pending (library is everything MediaStore lists, minus exclusions) | — | — |
| Embedded artwork | Partial: uses the system's album art; per-file extraction pending | — | Device-dependent |
| Settings persistence | Implemented, builds | None | Unverified |

## Phase 4 — music playback engine and library management

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Play, pause, previous, next, seek | Implemented, builds | None | Unverified |
| Shuffle, repeat off/all/one | Implemented, builds | None | Unverified |
| Playback speed (0.5×–2×) | Implemented, builds | None | Unverified |
| Independent pitch (±4 semitones) | Implemented, builds; not saved between sessions | None | Unverified |
| Gapless playback | ExoPlayer default behaviour, nothing added | None | Device-dependent |
| Queue: play next, add, reorder (buttons), remove, clear | Implemented, builds | None | Unverified |
| Queue drag-and-drop reorder | Pending | — | — |
| Queue and position restored after process death | Implemented, builds | Snapshot logic: 4 tests | Logic verified; end to end unverified |
| Background playback, media notification, lock screen | Implemented, builds (Media3 defaults) | None | Device-dependent |
| Audio focus, pause on headphone unplug | Implemented, builds | None | Device-dependent |
| Bluetooth / wired headset buttons | Media3 session defaults | None | Device-dependent |
| Android Auto | Implemented, builds: see phase 6 | Browse ids: 3 tests | Device-dependent |
| Play history (recently played, most played) | Implemented, builds | None | Unverified |
| Sleep timer (fades out, then pauses) | Implemented, builds | None | Unverified |
| A–B repeat | Implemented, builds | None | Unverified |
| Crossfade, fade-in/out on play and pause, volume normalization / ReplayGain, bookmarks, auto-resume | Pending | — | — |
| Library: tracks, albums, artists, genres, folders | Implemented, builds | None | Unverified |
| Album artists, composers as browse categories | Pending (data is stored) | — | — |
| Favorites, recently added | Implemented, builds | None | Unverified |
| Track sorting (5 orders) | Implemented, builds | Sort keys: 4 tests | Keys verified |
| Custom grouping, advanced filtering | Pending | — | — |
| Search with history | Implemented, builds | None | Unverified |
| Playlists: create, rename, delete, add, remove | Implemented, builds | None | Unverified |
| Playlist import/export (M3U, M3U8) | Implemented, builds | Parse/write/match: 9 tests | Text handling verified; file I/O unverified |
| Duplicate detection | Implemented, builds | 3 tests | Detection verified; dialog unverified |
| Hidden tracks (hide, show again) | Implemented, builds | None | Unverified |
| Track details | Implemented, builds | None | Unverified |
| Mini player (art, title, artist, controls, progress, swipe, expand) | Implemented, builds | None | Unverified |
| Mini player dismiss control | Pending | — | — |
| Now Playing (basic) | Implemented, builds | None | Unverified |
| Multi-select and batch operations | Pending | — | — |
| Tag editing, custom artwork, rename/move/share/delete files | Pending (needs write access flows) | — | — |
| Recently edited | Pending (needs the editor) | — | — |

## Phase 5 — carousel, Now Playing, lyrics, equalizer

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Music home with track artwork carousel, synced to the play queue | Implemented, builds | None | Unverified |
| Ten carousel styles | Implemented, builds | None | Unverified: the transforms have never been seen on a screen and will need tuning |
| Carousel settings: style, artwork size, spacing, one-track-per-swipe, reflection | Implemented, builds | None | Unverified |
| Carousel animation speed and intensity settings, per-style shadow settings | Pending | — | — |
| 10-band graphic equalizer, 11 presets, custom presets | Implemented, builds | Filter and chain: 12 tests | Audio maths verified; in-app sound unverified |
| Preamp, bass, treble, balance, stereo width, mono, clipping protection | Implemented, builds | Chain tests | Audio maths verified |
| Frequency response curve | Implemented, builds | None | Unverified |
| Parametric equalizer, virtual surround, loudness enhancement, ReplayGain, per-output-device presets | Pending | — | — |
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
| Layouts for 2 × 1, 4 × 1, 2 × 2, 4 × 2, 4 × 4; resizable both ways | Implemented, builds | None | Device-dependent: launchers report sizes differently, One UI Home included |
| Artwork, title, artist, play/pause, previous, next, tap to open Drifter | Implemented, builds | None | Unverified |
| Favorite, shuffle, repeat (4 × 2 and 4 × 4 only) | Implemented, builds | None | Unverified |
| Playback progress (4 × 2 and 4 × 4) | Partial: moves when playback changes and every 10 s while playing, not continuously | None | Unverified |
| Buttons work when the app is closed: they start the player and resume the saved queue | Implemented, builds | None | Device-dependent (Android's rules for starting playback from the background) |
| Shows the last track after the app is killed or the phone restarts | Implemented, builds | Snapshot logic: 4 tests | Logic verified; end to end unverified |
| Updates on track, play state, theme and favorite changes; no polling | Implemented, builds | None | Unverified |
| Several widgets, each with its own settings | Implemented, builds | None | Unverified |
| Settings per widget: theme (same as app, dark, light), background opacity, artwork on/off, artwork shape, accent (theme, from artwork, five colours), corners, larger text, compact, which of shuffle/repeat/favorite to show | Implemented, builds | None | Unverified |
| Settings screen with a preview that follows every setting | Implemented, builds. The preview is drawn by the settings screen at the 4 × 2 size; it is not the launcher's rendering | None | Unverified |
| Missing artwork shows a note icon | Implemented, builds | None | Unverified |
| Rounded widget corners and round play button on Android 8–11 | Not available: the platform supports this for widgets from Android 12 | — | — |
| Android Auto: browse Tracks, Albums, Artists, Playlists, Favorites, Recently played; choosing a track queues the list it is in | Implemented, builds | Browse ids: 3 tests | Device-dependent: needs Android Auto or the Desktop Head Unit |
| Android Auto voice search | Pending | — | — |
| Background playback, notification, lock screen | From phase 4, unchanged | None | Device-dependent |
| Testing on One UI Home and stock launchers (spec §21.5) | Not done: needs a device | — | — |

## Phases 7–15

All pending: the whole Video Player, shared
editing/project/export infrastructure, the whole Music Editor and voice recorder, the whole
Video Editor, screen and camera recorders, text-to-speech, theme ambience and customisation,
visualizers, performance measurement, instrumentation and UI tests, release build
verification.

## Device checklist for the owner

Once an APK exists, these are the first things to try, in order:

1. Launch. Four tabs in order; swipe between them; the last three say "Not built yet".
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
17. Android Auto, if available: Drifter in the media apps, the six categories, play an
    album. A sideloaded build appears only after "Unknown sources" is switched on in
    Android Auto's developer settings.
