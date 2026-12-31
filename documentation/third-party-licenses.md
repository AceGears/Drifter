# Third-party dependencies and licences

Updated 2026-12-29. Versions are those in `gradle/libs.versions.toml`. Licences are as the
projects publish them; re-check each before a public release, and add the generated notices
to the app (an in-app licences screen does not exist yet).

| Dependency | Used for | Licence |
|---|---|---|
| Kotlin standard library, kotlinx.coroutines | Language, concurrency | Apache-2.0 |
| AndroidX Core, Activity, Lifecycle | Platform support | Apache-2.0 |
| Jetpack Compose (UI, Foundation, Animation, Material 3) | All UI | Apache-2.0 |
| AndroidX Media3 (ExoPlayer, Session, Common) | Playback and media session | Apache-2.0 |
| AndroidX Media3 (Transformer, Effect, Muxer) | Exporting: trimming, resizing, re-encoding | Apache-2.0 |
| AndroidX Room | Library database | Apache-2.0 |
| AndroidX DataStore | Settings, per-widget settings | Apache-2.0 |
| AndroidX Glance (appwidget) | Home-screen widget | Apache-2.0 |
| AndroidX CameraX (core, camera2, lifecycle, video, view) | Video recorder: preview and recording | Apache-2.0 |
| Dagger / Hilt | Dependency injection | Apache-2.0 |
| Coil 3 | Artwork loading | Apache-2.0 |
| Guava (via Media3 and kotlinx-coroutines-guava) | `ListenableFuture`, which Media3 and CameraX return | Apache-2.0 |
| JUnit 4 (tests only) | Unit tests | EPL-1.0 |

Build tools (not shipped in the app): Android Gradle Plugin, Kotlin Gradle plugin, KSP —
Apache-2.0; Gradle — Apache-2.0.

## Used only by the tests

These are compiled into the test programs that run on the emulator, never into Drifter.

| Dependency | Used for | Licence |
|---|---|---|
| AndroidX Test (core, runner, JUnit extension) | Running instrumentation tests | Apache-2.0 |
| Espresso core | The Back key in tests; required by Compose's test library | Apache-2.0 |
| Compose UI test (JUnit 4) | Finding and pressing things on screen in tests | Apache-2.0 |

## The MP3 format's own figures

Drifter's MP3 encoder (`core/common/.../mp3`) is Drifter's own code; no other encoder's or
decoder's code is in it. The fixed tables every MP3 file must be made with (the Huffman
codes, the 512-point window, the band edges) are those of the standard, ISO/IEC 11172-3.
The codes and the window were written into `Mp3Tables.kt` by a script from the tables of PDMP3
(the band edges of long and short windows stand in `Mp3Format.kt` and agree with its), a decoder its
author, Krister Lagerström, placed in the public domain (github.com/technosaurus/PDMP3).
On patents: Technicolor's and Fraunhofer's MP3 licensing programme ended on 23 April 2017.
Whether anything else applies where the app is sold is a lawyer's question and is not
answered here.

## Not used

No analytics, advertising, crash-reporting or networking library is included. No FFmpeg
build is included; if one is added later its licence (LGPL or GPL depending on how it is
configured) changes what Drifter must publish and must be decided before integration.

## Original work

The Drifter name treatment, mark, launcher icon, icon set and theme palettes in this
repository were created for this project. No third-party artwork, fonts or icon packs are
bundled.
