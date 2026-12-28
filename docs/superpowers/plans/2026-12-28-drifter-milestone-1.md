# Drifter Milestone 1 (spec phases 1–4) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A multi-module Android project whose Music Player scans the device library and plays it in the background, inside the four-mode shell with themes and working settings.

**Architecture:** Clean Architecture + MVVM + unidirectional flow. Pure logic in JVM modules; Room mirrors MediaStore; one Media3 `MediaLibraryService`; Compose UI talks to it through a `MediaController` wrapper.

**Tech Stack:** Kotlin 2.2.20, AGP 8.13.2, Gradle 8.14.3, Compose BOM 2025.10.00 (Material 3), Media3 1.8.0, Room 2.8.2, DataStore 1.1.7, Hilt 2.57.2 (KSP 2.2.20-2.0.4), Coil 3.3.0, coroutines 1.10.2, JUnit 4.13.2.

**Spec:** `documentation/product-spec.md`; design: `docs/superpowers/specs/2026-12-28-drifter-design.md`.

## Global Constraints

- applicationId and package root `com.acegears.drifter`; minSdk 26; compileSdk 36; targetSdk 36; JVM target 17.
- Bottom bar: exactly four destinations in this order — Music Player, Music Editor, Video Player, Video Editor.
- No placeholder buttons, simulated processing, demo libraries or nonfunctional settings. Every visible control does its job or is absent.
- No network permission. No analytics. No account.
- Original media is never modified in this milestone.
- A feature is "verified" only with a test result. Android code not yet compiled is "implemented, uncompiled".
- Pure modules (`:core:model`, `:core:common`) must compile with Kotlin 2.0.21 as well (local verification compiler).

## Review Focus

1. Storage permission denied or revoked mid-session → library shows an explanation and a retry, never a crash or an endless spinner.
2. A track deleted outside the app while queued → playback skips it and the library drops it on next scan; saved queue restores without the missing id.
3. Tracks with empty/`<unknown>` metadata → shown as "Unknown artist/album", sortable, searchable by file name.
4. Process death with a paused queue → queue, index and position restored; nothing auto-plays.
5. Malformed playlist or lyrics text (BOM, CRLF, junk lines, huge timestamps) → parsed leniently, never throws. (Covered by tests in Task 2.)

---

### Task 1: Project skeleton

**Files:** `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, wrapper, `.gitignore`, `.github/workflows/build.yml`, `CLAUDE.md`, per-module `build.gradle.kts`.

- [ ] Version catalog with the Tech Stack versions above.
- [ ] Root build: plugins `apply false`; Kotlin `jvmTarget = 17` and opt-ins for all subprojects.
- [ ] CI workflow: JDK 17, `./gradlew test :app:assembleDebug`, upload `app-debug.apk`.
- [ ] `CLAUDE.md` with the 28 sections the spec lists.

### Task 2: Pure core (TDD, verified locally)

**Files:** `core/model/src/main/kotlin/.../Models.kt`; `core/common/src/main/kotlin/.../{LibraryDiffer,FolderFilter,SortKeys,DuplicateFinder,TimeFormat,M3u,Lrc,QueueSnapshot}.kt`; matching `*Test.kt` under `core/common/src/test`.

**Produces:**
- `data class Track(id: Long, uri: String, title, artist, album, albumArtist, genre, composer: String, albumId: Long, durationMs: Long, trackNumber: Int, discNumber: Int, year: Int, sizeBytes: Long, mimeType: String, folderPath: String, fileName: String, dateAddedSec: Long, dateModifiedSec: Long, bitrate: Int, artworkUri: String)`
- `LibraryDiffer.diff(existing: Collection<TrackStamp>, scanned: List<Track>): LibraryDiff(toUpsert, toDeleteIds, unchanged)`
- `FolderFilter.isExcluded(folderPath: String, excludedRoots: Collection<String>): Boolean`
- `SortKeys.sortKey(text: String): String`, `SortKeys.NATURAL: Comparator<String>`
- `DuplicateFinder.find(tracks: List<Track>, toleranceMs: Long = 2000): List<List<Track>>`
- `TimeFormat.duration(ms: Long): String`
- `M3u.parse(text): List<M3uEntry>`, `M3u.write(entries): String`, `M3u.resolve(baseDir, location): String`
- `LrcParser.parse(text): Lyrics`, `Lyrics.activeIndex(positionMs, userOffsetMs = 0): Int`
- `QueueSnapshot(ids, index, positionMs)`, `QueueSnapshot.encode(): String`, `QueueSnapshot.decode(text): QueueSnapshot?`

- [ ] Write failing tests for each unit (values in the test files).
- [ ] Implement; run `tools/verify-pure.sh`; expected: all tests pass, exit 0.

### Task 3: Design system and branding

**Files:** `core/designsystem/.../{DrifterTheme,ThemeSpec,ThemeCatalog,Tokens,DrifterIcons,Components}.kt`; `app/src/main/res/{drawable,mipmap-anydpi-v26,values}`.

**Produces:** `enum ThemeId` (12 ids), `ThemeCatalog.spec(id): ThemeSpec`, `@Composable DrifterTheme(spec, content)`, `LocalDrifterTokens`, `DrifterIcons.*: ImageVector`, adaptive + monochrome launcher icon.

- [ ] Icons authored as SVG path data; render a contact sheet in headless Chrome and look at it.
- [ ] Contrast check: body text on surface ≥ 4.5:1 for every theme (script in `tools/`).

### Task 4: Storage and library

**Files:** `core/database/.../{DrifterDatabase,Entities,TrackDao,PlaylistDao,UserStateDao,DatabaseModule}.kt`; `core/datastore/.../{UserPreferences,UserPreferencesRepository,DataStoreModule}.kt`; `media/library/.../{MediaStoreAudioSource,LibrarySyncer,MusicRepository,LibraryModule,Mappers}.kt`.

**Produces:** `MusicRepository` flows (`tracks(sort)`, `albums()`, `artists()`, `genres()`, `folders()`, `favorites()`, `recentlyAdded()`, `recentlyPlayed()`, `mostPlayed()`, `playlists()`, `tracksFor(CollectionRef)`, `search(query)`), commands (`rescan()`, `setFavorite`, `setHidden`, playlist CRUD, `recordPlay`), `scanState: StateFlow<ScanState>`.

### Task 5: Playback

**Files:** `media/playback/.../{PlaybackService,QueueStore,MediaItems,PlayerConnection,PlaybackUiState,PlaybackModule}.kt`, module manifest.

**Produces:** `PlayerConnection.state: StateFlow<PlaybackUiState>` and commands `playTracks(tracks, startIndex)`, `playNext(track)`, `addToQueue(tracks)`, `togglePlayPause()`, `next()`, `previous()`, `seekTo(ms)`, `setShuffle(on)`, `cycleRepeat()`, `setSpeed(speed)`, `skipTo(index)`, `moveQueueItem(from, to)`, `removeQueueItem(index)`.

### Task 6: App shell and screens

**Files:** `app/.../{DrifterApp,MainActivity,DrifterRoot,ModeStatusScreen}.kt`, manifest; `feature/musicplayer/.../{MusicMode,MusicRoute,LibraryViewModel,LibraryHome,CollectionScreen,TrackRow,SearchScreen,MiniPlayer,NowPlayingScreen,QueueSheet,PermissionGate}.kt`; `feature/settings/.../{SettingsScreen,SettingsViewModel}.kt`.

### Task 7: Verification and report

- [ ] `tools/verify-pure.sh` green.
- [ ] `tools/static-check.sh`: XML well-formed, every `libs.*` alias resolves in the catalog, every module in `settings.gradle.kts` has a build file, no unresolved in-project imports.
- [ ] Update `documentation/feature-completion.md`, `CLAUDE.md`.

## Execution

Native, in the authoring session: the owner asked for implementation without repeated approvals.
