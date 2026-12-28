# Feature completion report

Updated 2026-12-28, end of milestone 1 (spec phases 1–4).

**How to read this.** "Implementation" says whether the code exists. "Testing" says what was
run. "Verification" says whether there is a recorded result proving it works. Nothing below
has been compiled as an Android app or run on a device or emulator, so no Android feature is
verified. The words used are defined in `CLAUDE.md` §25.

## Summary

| Area | Implementation | Testing | Verification |
|---|---|---|---|
| Music playback | Partial (core playback, queue, background; no crossfade, EQ, sleep timer) | None | Unverified |
| Music editing | Pending | — | — |
| Video playback | Pending | — | — |
| Video editing | Pending | — | — |
| Home-screen widgets | Pending | — | — |
| Recording systems | Pending | — | — |
| Export systems | Pending | — | — |
| Themes and customization | Partial (12 palettes, shapes, motion profiles; no ambience, no custom themes) | Contrast script | Palettes verified for contrast only |

## Verified by tests run on 2026-12-28

`tools/verify-pure.sh` → `OK (32 tests)`.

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

Also checked by script: all 12 theme palettes meet WCAG AA text contrast
(`tools/check-contrast.py`, 0 failures); all 38 icons and the launcher icon were rendered
and looked at (`tools/render-icons.py`).

## Phase 1 — research, architecture, setup

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Multi-module Gradle project, version catalog, wrapper | Implemented, uncompiled | Static check of catalog aliases and module graph | Unverified (never built) |
| CI workflow that builds the debug APK | Implemented | None | Unverified (never run) |
| `CLAUDE.md` | Done | — | — |
| Research on reference apps (Samsung Music, Poweramp, VLC, CapCut, …) | Pending: only toolchain versions were looked up | — | — |
| Toolchain versions | Confirmed to exist by web lookup (AGP 8.13.2, KSP 2.2.20-2.0.4, Hilt 2.57.2); others from memory | — | Unverified until first build |

## Phase 2 — branding, design system, navigation

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| App mark, adaptive + monochrome launcher icon, notification icon | Implemented | Rendered and inspected | Appearance checked off-device; launcher behaviour device-dependent |
| Original icon set (38 icons) | Implemented | Rendered and inspected | Paths verified to draw; in-app rendering unverified |
| 12 theme palettes, per-theme corner radius and motion profile | Implemented, uncompiled | Contrast script | Contrast verified |
| Theme ambience (embers, stars, …) | Pending (phase 12); themes declare it but nothing draws it | — | — |
| Adaptive Artwork theme | Partial: neutral palette only, does not yet follow artwork (phase 5) | — | — |
| Four-destination bottom bar in the specified order | Implemented, uncompiled | None | Unverified |
| Swipe between modes | Implemented, uncompiled | None | Unverified |
| Independent history and scroll restoration per mode | Implemented, uncompiled | None | Unverified |
| Optional navigation labels, haptics, animated transitions, reduced motion, animations off | Implemented, uncompiled | None | Unverified |
| Customisable navigation indicators / appearance | Pending | — | — |
| Splash screen | Partial: system splash with brand background and icon; no custom animation | — | Device-dependent |

## Phase 3 — scanning, storage, database, metadata

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| MediaStore audio scan, no file copying | Implemented, uncompiled | None | Device-dependent |
| Incremental, asynchronous sync into Room | Implemented, uncompiled | Diff logic: 3 tests | Diff verified; database writes unverified |
| Automatic rescan when files change | Implemented, uncompiled | None | Device-dependent |
| Manual rescan | Implemented, uncompiled | None | Unverified |
| Excluded folders, minimum track length | Implemented, uncompiled | Folder matching: 3 tests | Matching verified; end to end unverified |
| Multiple user-selected music directories | Pending (library is everything MediaStore lists, minus exclusions) | — | — |
| Embedded artwork | Partial: uses the system's album art; per-file extraction pending | — | Device-dependent |
| Settings persistence | Implemented, uncompiled | None | Unverified |

## Phase 4 — music playback engine and library management

| Item | Implementation | Testing | Verification |
|---|---|---|---|
| Play, pause, previous, next, seek | Implemented, uncompiled | None | Unverified |
| Shuffle, repeat off/all/one | Implemented, uncompiled | None | Unverified |
| Playback speed (0.5×–2×) | Implemented, uncompiled | None | Unverified |
| Independent pitch | Pending | — | — |
| Gapless playback | ExoPlayer default behaviour, nothing added | None | Device-dependent |
| Queue: play next, add, reorder (buttons), remove, clear | Implemented, uncompiled | None | Unverified |
| Queue drag-and-drop reorder | Pending | — | — |
| Queue and position restored after process death | Implemented, uncompiled | Snapshot logic: 4 tests | Logic verified; end to end unverified |
| Background playback, media notification, lock screen | Implemented, uncompiled (Media3 defaults) | None | Device-dependent |
| Audio focus, pause on headphone unplug | Implemented, uncompiled | None | Device-dependent |
| Bluetooth / wired headset buttons | Media3 session defaults | None | Device-dependent |
| Android Auto | Partial: session is browsable (flat track list); full tree in phase 6 | None | Device-dependent |
| Play history (recently played, most played) | Implemented, uncompiled | None | Unverified |
| Crossfade, sleep timer, fades, normalization, A–B repeat, bookmarks, auto-resume | Pending (phase 5) | — | — |
| Library: tracks, albums, artists, genres, folders | Implemented, uncompiled | None | Unverified |
| Album artists, composers as browse categories | Pending (data is stored) | — | — |
| Favorites, recently added | Implemented, uncompiled | None | Unverified |
| Track sorting (5 orders) | Implemented, uncompiled | Sort keys: 4 tests | Keys verified |
| Custom grouping, advanced filtering | Pending | — | — |
| Search with history | Implemented, uncompiled | None | Unverified |
| Playlists: create, rename, delete, add, remove | Implemented, uncompiled | None | Unverified |
| Playlist import/export (M3U, M3U8) | Implemented, uncompiled | Parse/write/match: 9 tests | Text handling verified; file I/O unverified |
| Duplicate detection | Implemented, uncompiled | 3 tests | Detection verified; dialog unverified |
| Hidden tracks (hide, show again) | Implemented, uncompiled | None | Unverified |
| Track details | Implemented, uncompiled | None | Unverified |
| Mini player (art, title, artist, controls, progress, swipe, expand) | Implemented, uncompiled | None | Unverified |
| Mini player dismiss control | Pending | — | — |
| Now Playing (basic) | Implemented, uncompiled | None | Unverified |
| Multi-select and batch operations | Pending | — | — |
| Tag editing, custom artwork, rename/move/share/delete files | Pending (needs write access flows) | — | — |
| Recently edited | Pending (needs the editor) | — | — |

## Phases 5–15

All pending: carousel home and its ten styles, full Now Playing with adaptive colour,
lyrics screens (the parser is done and tested), equalizer and audio enhancement, widgets,
the whole Video Player, shared editing/project/export infrastructure, the whole Music
Editor and voice recorder, the whole Video Editor, screen and camera recorders,
text-to-speech, theme ambience and customisation, visualizers, performance measurement,
instrumentation and UI tests, release build verification.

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
