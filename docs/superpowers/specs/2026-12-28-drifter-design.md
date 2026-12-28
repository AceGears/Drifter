# Drifter — design (milestone 1)

Date: 2026-12-28. Source of truth for requirements: `documentation/product-spec.md`
(the owner's full specification, copied verbatim).

## Intent

Drifter is an original, offline, ad-free Android multimedia app with four modes
(Music Player, Music Editor, Video Player, Video Editor) on a shared engine, with
home-screen widgets, 12 themes and real audio-reactive visualizers. It is meant to
be installed and used every day, not demonstrated. Nothing may be faked, and
nothing may be reported as done unless it was verified.

## Goals, non-goals, anti-goals

- Goal (this milestone, spec phases 1–4): a buildable multi-module project whose
  Music Player scans the device library and plays it in the background with a
  queue, notification and headset/Bluetooth controls; four-mode navigation; theme
  system; settings that all do something.
- Non-goals (this milestone): carousel home, lyrics UI, equalizer, widgets
  (phases 5–6); video; editors; recorders; visualizers.
- Anti-goals (always): placeholder buttons, simulated processing, demo libraries,
  settings that do nothing, features marked verified without a test result.

## Constraints found

- The build workspace cannot reach Google Maven, Maven Central or the Gradle
  plugin portal, and has no Android SDK. Android modules are therefore written
  **uncompiled** until a build route exists (owner allows the hosts, or the
  project builds in GitHub Actions / Android Studio).
- Kotlin 2.0.21 and JUnit 4.13.2 ship inside the local Gradle install, so modules
  with no Android dependency are compiled and unit-tested locally.
- No phone or emulator: every device behaviour stays "unverified" or
  "device-dependent" in the completion report until the owner runs it.

## Approaches

1. **Latest toolchain (AGP 9.5, Kotlin 2.4, newest libraries).** Current, but it
   cannot be compiled here and its build DSL changed substantially (built-in
   Kotlin). High risk of a first build that fails for toolchain reasons.
2. **Conservative, mutually-proven toolchain (chosen).** AGP 8.13.2, Gradle
   8.14.3, Kotlin 2.2.20, KSP 2.2.20-2.0.4, Hilt 2.57.2, compileSdk/targetSdk 36,
   Compose BOM 2025.08.00, Media3 1.8.0, Room 2.8.0. Every version is one that is
   known to exist and to work with the others. Upgrade to the current toolchain
   is a planned task immediately after the first green build.
3. **Single-module app.** Fewest build files, but contradicts the spec's modular
   Clean Architecture and makes local testing of pure logic impossible.

The owner handed over the how ("do not require repeated approval for routine
implementation decisions"), so approach 2 is the builder's call.

## Decisions (builder's calls unless marked)

- Package / applicationId `com.acegears.drifter` (from the owner's GitHub
  organisation; change before first release if another id is wanted).
- minSdk 26 (Android 8.0): adaptive icons, notification channels and
  `MediaStore` behaviour are uniform from there; 2 × 1 through 4 × 4 widgets and
  Media3 all support it. Features needing newer APIs degrade with a stated reason.
- Modules: `:core:model`, `:core:common` (pure Kotlin, tested locally),
  `:core:designsystem`, `:core:database`, `:core:datastore`, `:media:library`,
  `:media:playback`, `:feature:musicplayer`, `:feature:settings`, `:app`.
  Editor/video modules are added in the phase that fills them; no empty modules.
- Navigation: a `HorizontalPager` with exactly four pages under a four-item
  bottom bar. Each mode owns a small saveable back stack (independent history,
  restored after process death). No Navigation-Compose graph: nested `NavHost`s
  inside a pager fight over the system back gesture.
- Playback: one `MediaLibraryService` owning ExoPlayer; UI talks to it only
  through a `MediaController`. Queue, index and position persist in DataStore.
- Library: MediaStore is the source; Room mirrors it for fast grouped queries.
  User state (favorites, play counts, hidden, playlists) lives in separate tables
  so a rescan never destroys it.
- Unbuilt modes show a plain "not built yet" status screen naming the phase.
  They contain no controls.
- Typography uses the system font family for now; a bundled typeface is a phase
  12 decision.

## Left to the builder

Screen composition details, exact token values, query shapes, test names.
