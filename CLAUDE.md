# Drifter — project guide

Read this first. It is kept current at the end of every phase. The owner's full
specification is `documentation/product-spec.md`; where this file and the spec disagree,
the spec wins and this file is wrong.

## 1. Project objectives

Drifter is an original, offline, ad-free Android multimedia app with four modes — Music
Player, Music Editor, Video Player, Video Editor — on one shared media engine, with
home-screen widgets, twelve themes and audio-reactive visualizers. It must be usable every
day, not a demonstration.

## 2. Product requirements (the rules that never bend)

- No placeholder buttons, simulated processing, demo libraries or settings that do nothing.
- A feature is "verified" only with a test result. See §25 for the status vocabulary.
- Local-first: no account, no ads, no analytics, no `INTERNET` permission, no network code
  (§20: two permissions a library would add are removed).
- Original media is never modified unless the user explicitly authorises an overwrite.
- Priority order when things conflict: reliability and data integrity → playback quality →
  editing accuracy → export reliability → widgets → responsiveness → security/privacy →
  battery/thermal → visual consistency → customisation and effects.

## 3. Application architecture

Clean Architecture, MVVM, unidirectional data flow.

```
UI (Compose screens)  →  ViewModel (StateFlow)  →  Repository / PlayerConnection
                                                      ↓                 ↓
                                             Room + DataStore     MediaController
                                                      ↑                 ↓
                                              MediaStore scan     PlaybackService (ExoPlayer)
```

- Pure logic (diffing, sorting, parsing) lives in JVM-only modules and is unit-tested.
- The UI never touches ExoPlayer; it talks to `PlayerConnection`, which wraps a
  `MediaController` connected to the one `PlaybackService`.
- MediaStore is the source of truth for files. Room mirrors it for fast grouped queries.
  User state (favourites, play counts, hidden flags, playlists, bookmarks) is in separate tables keyed
  by track id, so a rescan never destroys it.
- **A track's picture is the cover in its own file.** Android keeps one picture an
  album, and a folder of songs without an album tag is one album to it: every song of
  such a folder was shown with one picture (reported by the owner from a phone, the
  first report from one). A track's `artworkUri` is therefore its album's address
  **with the track named in it** (`TrackArtwork.ofTrack`, pure, tested:
  `…/albumart/<album>?track=<id>`), made where a track's row becomes a `Track`
  (`TrackEntity.toModel`). Drifter's own loaders read the track from it:
  `ArtworkSource.read` (`:core:designsystem`) takes the cover from the file
  (`MediaMetadataRetriever`, the file only read), and the album's picture only when
  the file has no cover **and itself names an album** (without an album tag the
  album is the folder and its picture some other song's). The screens come to it
  through the image loader (`installArtworkLoader`, called first thing in
  `DrifterApplication.onCreate`: a Coil fetcher for such addresses), the widget
  calls it itself. Everything outside Drifter that is handed the address (the
  notification, a car, Bluetooth) opens it as it stands, and Android, which goes by
  the path, gives the album's picture as before; the notification's picture is the
  player's own reading of the file where the file has a cover. An album's picture is
  still Android's. Covers are read anew when a row comes on screen (the loader keeps
  what fits in memory; nothing is kept on disk). **A new place that shows a track's
  picture goes through `Artwork` or `ArtworkSource`, never the address by itself.**
- **Edited track details** (title, artist, album artist, genre, year, track number) are
  user state too: `track_edits`, one row a track, a null column meaning "as the file
  says". They are laid over the file's details by `TrackEdits.apply` (pure, tested) at
  the **one kind of place a track's row in `tracks` is written**: `LibrarySyncer` (any
  row it writes) and `MusicRepository.setTrackEdit` (which reads the file's own details
  from MediaStore afresh, `MediaStoreAudioSource.loadOne`, so that only what differs
  from the file is kept and "As in the file" has something to go back to). `tracks`
  therefore holds what is shown, and every list, group, search, playlist, the widget
  and Android Auto read it without knowing of edits. The queue holds its own copy
  of a track's details: after an edit `PlayerConnection.refresh` replaces the queue's
  items for those tracks (the player takes new details for the same file without
  interrupting what plays; Now Playing, the notification and the widget follow the
  player). Not seen: Android and other apps (the file is never written).
  **Anything new that writes `tracks` must lay the edits over the row.**
- **An album is renamed as a whole** (`album_edits`: Android's album id and the name
  given), not through a track: `TrackEdits.apply(track, edit, albumTitle)` lays the name
  over the album name of each of its tracks at the same places, and
  `MusicRepository.setAlbumTitle` rewrites the album's listed tracks from its files read
  afresh (`MediaStoreAudioSource.loadAlbum`). The album id is not touched, so it stays
  one album with its tracks and its artwork; the album list (which takes an album's name
  from its tracks), the open album's heading (taken from its tracks, not from the route
  it was opened by) and search follow. A single track cannot be moved to another album.

## 4. Project structure

| Module | Kind | Contents |
|---|---|---|
| `:app` | Android app | Application, `MainActivity`, `DrifterRoot` (pager, bottom bar, overlays), `HeavyWorkWatcher` |
| `:core:model` | Kotlin/JVM | `Track`, `Album`, `AppMode`, … |
| `:core:common` | Kotlin/JVM | `PerformancePolicy`, `LibraryDiffer`, `FolderFilter`, `SortKeys`, `TrackEdits`, `DuplicateFinder`, `TimeFormat`, `M3u`, `PlaylistMatcher`, `LrcParser`, `EmbeddedLyrics`, `DominantColor`, `AccentColors`, `QueueSnapshot`, `NowPlayingSnapshot`, `BrowseIds`, `VideoResume`, `VideoLibrary`, `VideoPlaylists`, `VideoFrame`, `VideoGestures`, `SubtitleParser`, `SubtitleTrack`, `SubtitleText`, `Project`, `ProjectEditor`, `EditHistory`, `Timeline`, `TimelineLayout`, `ProjectCodec`, `MiniJson`, `ExportPlan`, `Transitions`, `ClipText`, `FileNames`, `AudioEdit`, `AudioEditor`, `AudioRenderer`, `AudioSources`, `CutSmoothing`, `EditOutput`, `EditTone`, `AudioAnalysis`, `PeakBuilder`, `EditedWaveform`, `Wav`, `Flac`, `SoundTags`, `SoundCover`, `Mp4Details`, `SoundSpeed`, `UnderTrack`, `SpeechText`, `SpeechVoices`, `CapturePlan`, `RecordingClock`, `SleepTimer`, `FrameStep`, `ShuffleOrders`, `TextFit`, `MediaAccess`, `HighContrast`, `AmbienceMotion`, `BackdropShade`, `TextSize`, `SavedLooks`, `SettingsSearch`, `TrackArtwork`, `DragOrder`, `ProjectPictures`, `WidgetPlate`, `Bookmarks`, `Markers`, `TimelineFrames`, `ExportEta`, `mp3/` (`Mp3Encoder` and its parts: Drifter's own MP3 encoder) + tests |
| `:core:designsystem` | Android lib | `ThemeSpec`, `ThemeCatalog` (12 themes), `DrifterTheme`, `DrifterIcons`, `Artwork`, `ArtworkSource` (a track's cover read from its file, and the image loader told of it), `BackStack`, `ProjectThumbnail` (the small picture beside a saved project), `AmbienceLayer` (a theme's moving background), `Backdrop` (a picture of the user's as the background), `CoverPicture` (a chosen picture made into a sound project's cover), `NameAndActions` (a row's name with its buttons beside it or, where they do not fit, under it), shared components |
| `:core:database` | Android lib | Room database, DAOs, entity ↔ model mappers |
| `:core:datastore` | Android lib | `UserPreferences`, `UserPreferencesRepository`, `PerformanceMonitor` |
| `:core:testing` | Android lib | `TestMedia`: sound and video files made on the spot for instrumentation tests, and putting them into the phone's library. Only ever an `androidTestImplementation` dependency; nothing of it is in the app |
| `:media:dsp` | Kotlin/JVM | `BiquadDesign`, `EffectChain`, `EffectSettings`, `EqPresets`, `TrackFades`, `JoinFader`, `PlayFade`, `ReplayGain`, `GainRamp`, `Fft`, `AudioAnalyzer`, `VisualizerSmoother`, `VisualizerStyle`, `VisualizerMotion`, `LevelMeter` + tests |
| `:media:library` | Android lib | `MediaStoreAudioSource`, `LibrarySyncer`, `MusicRepository`, `LyricsRepository`, `BookmarkRepository`, `VideoRepository`, `VideoPlaylistRepository`, `VideoStills` |
| `:media:playback` | Android lib | `PlaybackService`, `DrifterRenderers` (the player's sound path), `ShuffleAwarePlayer`, `PauseFadePlayer`, `QueueStore`, `PlayerConnection`, `AudioEffectsController`, `EffectsAudioProcessor`, `VisualizerTap`, `NowPlayingStore`, `LibraryBrowser`, `VideoPlayerController` |
| `:media:export` | Android lib | `ProjectStore`, `ExportEngine` (Transformer), `ProjectComposition`, `ClipGainProcessor`, `TailSilenceProcessor`, `ClipTextOverlay`, `ProjectPreview` (CompositionPlayer), `ExportCoordinator`, `ExportService`, `ExportRepository`, `MediaOutput`, `ExportCheck`, `PcmStore` (decoder and cache), `EditSound`, `EditPlayer`, `AudioEditExporter`, `FlacDetails`, `M4aDetails`, `VoiceRecorder`, `RecorderService`, `RecordingSaver` |
| `:media:capture` | Android lib | `SpeechMaker` (text-to-speech), `ScreenRecorder`, `ScreenRecorderService` |
| `:feature:musicplayer` | Android lib | Carousel home, library, search, mini player, Now Playing, queue, bookmarks, equalizer, lyrics, `TrackEditDialog` |
| `:feature:settings` | Android lib | Settings screen, its rows put together with the words each is found by (`SettingsList`), its search |
| `:feature:widgets` | Android lib | `DrifterWidget` (Glance), widget actions, `WidgetSettings`, `WidgetConfigActivity`, `WidgetUpdater` |
| `:feature:videoplayer` | Android lib | `VideoMode` (library), `VideoPlaylistScreens`, `VideoPlayerScreen`, controls, sheets, gesture layer, subtitle overlay, `VideoPip` |
| `:feature:export` | Android lib | `ExportSetupScreen`, `ExportsScreen` and their view models |
| `:feature:musiceditor` | Android lib | `MusicEditorMode` (home, library picker), `AudioEditorScreen`, `EditorMarkers`, `PreviewLevel`, `WaveformView`, `RecorderScreen` and their view models |
| `:feature:videoeditor` | Android lib | `VideoEditorMode` (home), `VideoPicker`, `VideoEditorScreen`, `VideoEditorControls`, `FrameStepRow`, `ClipToolPanels`, `ClipTextPanel`, `TimelineStrip`, `VideoSources` and their view models |
| `:feature:capture` | Android lib | `TextToSpeechScreen`, `ScreenRecorderScreen`, `CameraRecorderScreen` (CameraX lives in its view model) |
| `:feature:visualizer` | Android lib | `rememberMusicVisualizer`, `MusicVisualizer`, `VisualizerSurface` (the drawing of every style), `FullScreenVisualizer` |

There are no empty modules.

## 5. Technology stack

Kotlin 2.4.21 · AGP 9.5.3 (Kotlin built in) · Gradle 9.6.0 · compileSdk 37.1 · targetSdk 36 ·
minSdk 26 · Jetpack Compose (BOM 2026.11.01: Compose 1.13, Material 3 1.5) · Media3 1.11.2
(ExoPlayer, session, transformer, effect) · Room 2.8.5 · DataStore 1.3.0 · Glance appwidget
1.2.0 (WorkManager 2.7.1) · CameraX 1.7.0 · Lifecycle 2.11.1 · Hilt 2.60.1 with KSP 2.3.16 ·
Coil 3.5.0 · coroutines 1.11.0 · JUnit 4.13.2. Tests only: AndroidX Test (ext-junit 1.3.0,
runner 1.7.0, core 1.7.0), Espresso 3.7.0, Compose UI test.

## 6. Dependency management

- Every version is in `gradle/libs.versions.toml`. Nothing is versioned in a module.
- The toolchain was brought to the stable versions of December 2026 in one upgrade, in
  two CI steps so that a failure could be placed: first the build system (AGP, Gradle,
  Kotlin, KSP, and Hilt, whose Gradle plugin needs AGP 9), then the libraries with
  compileSdk 37.1 (which Compose 1.13 requires). Versions were taken from the libraries'
  own release pages, not from memory.
- Deliberately not the newest: **Kotlin 2.4.21, not 2.5.0** (2.5.0 was four weeks old and
  whether KSP 2.3.16 and Hilt 2.60.1 read it had not been established); **Room 2.8.5, not
  Room 3** (`androidx.room3`, a new artifact and a migration of its own); **targetSdk 36**
  (raising it changes behaviour and wants an Android 17 emulator run first).
- With AGP 9 the Android modules apply no Kotlin plugin: Kotlin is built in, and its
  version is that of the newest Kotlin Gradle plugin on the build's classpath, which the
  `kotlin-jvm` and `kotlin-compose` plugins in the root build file bring.
- **Do not raise targetSdk to 37 before the cause of this is known:** built to target 37
  (which a library module's tests are by default under AGP 9: target = compileSdk), every
  video export on the Android 17 emulator failed in the decoder, `MediaCodec` error 14,
  whether or not a screen was in front and whatever the clip's length; targeting 36, all
  pass. `media/export/build.gradle.kts` therefore sets `testOptions.targetSdk = 36`. A new
  module with instrumentation tests must do the same.
- The APIs the new libraries deprecated are no longer used (0 Kotlin warnings). Sliders
  go through `Slider` and `RangeSlider` in `:core:designsystem` (same parameters as
  Material's old ones, built on its state overloads): **import those, not Material's**.
- Before adding a dependency: check it is maintained, check its licence, add it to
  `documentation/third-party-licenses.md`.

## 7. Coding standards

- Kotlin official style. No file over ~400 lines; split by responsibility. (Still over,
  each one cohesive: `Visualizer.kt`, `VideoPlayerController.kt`, `PlaybackService.kt`,
  `AudioEdit.kt`, `VideoPlayerControls.kt`, `VideoEditorViewModel.kt`.)
- Structured concurrency only: `viewModelScope`, or a `SupervisorJob` scope owned by a
  `@Singleton`. No `GlobalScope`.
- **What must finish once it was asked for** (queueing an export, saving) is started in
  a view model's or a singleton's scope, never in a screen's `rememberCoroutineScope`
  or a `LaunchedEffect`: a screen's scope ends with the screen. A screen's scope is
  for what only serves the screen (an animation, opening what a chooser returned,
  showing a result). Audited 2026-12-31, all seven screen scopes and every effect:
  the export start (§16) and the widget settings' Save (§17) were the two that had
  to change.
- Errors are handled where they can be explained to the user; nothing is swallowed
  silently. Cancellation is never caught.
- Comments explain why, or a constraint the code cannot show. No comments that restate code.
- Pure modules must also compile with Kotlin 2.0.21 (see §22).

## 8. UI/UX design principles

- All colours, shapes, spacing and motion come from `:core:designsystem`. Screens use
  `MaterialTheme`, `Spacing`, `LocalMotion`, `DrifterIcons`; no ad-hoc values.
- Every icon button has a 48 dp target and a spoken description (`DrifterIconButton`).
- Artwork is fitted, never cropped or stretched (`Artwork`, `ContentScale.Fit`).
- Empty, loading, denied and failed states are designed states (`MessagePanel`).
- A destructive action asks first and says exactly what is and is not removed.

## 9. Navigation architecture

- `DrifterRoot` holds a `HorizontalPager` with exactly four pages and a four-item
  `NavigationBar`, in the fixed order Music Player, Music Editor, Video Player, Video Editor.
- Each mode owns a `BackStack` (saveable list of route strings): independent history,
  restored after process death; screen scroll state is kept per route.
- Now Playing, Settings, Equalizer, Lyrics, Exports, the Video Editor, export setup, the
  voice recorder, text-to-speech, the screen recorder, the video recorder, the sound editor
  and the video player are overlays above the pager, kept
  as a stack so one can open over another. They are drawn in the order written in
  `DrifterRoot`, so an overlay that opens from another must be declared after it (the
  Video Editor opens from Exports and opens export setup). While any is open, swiping
  between modes is disabled and the system back gesture closes the top one. The video
  player takes back itself (it has a screen lock and must save and release on leaving), and
  so does the Video Editor (it closes its own panels first).
- Starting an export from export setup also closes the Video Editor beneath it, because the
  exports list it leads to is drawn below the editor.
- The recorders and text-to-speech (`RecordingOverlays`) close themselves before opening an
  editor with what they made. The video recorder also closes before the video player opens:
  the camera's picture and the player's are both window surfaces and must not be stacked.
- Messages (the snackbar) are drawn above the overlays, not inside the scaffold. A new one
  takes the place of one still showing, and each has a button that closes it
  (`SnackbarHostState.say` in `DrifterRoot`): Android keeps a message up much longer
  while an accessibility service is on, and it lies over the foot of the screen.
- The activity handles orientation and size changes itself (`configChanges`), so rotating
  or entering picture-in-picture does not rebuild it.
- Inside the Music Player: home (carousel) → library (opened at a tab) → collection; search.
- **Settings has a search.** `SettingsSearch` and `SettingsFilter` (pure, tested): every
  word typed must be in a setting's name, description or heading, as a word or part
  of one, whatever the capitals, accents and signs; rows that are one setting (a
  name, its choices, a note) are found and shown together; a heading stays only over
  something found. The screen's rows are put together in a `SettingsList`, which
  takes **every row with the words it is found by**: `switchRow`, `infoRow`,
  `actionRow` and `stepSliderRow` use the very name and description they draw, a
  row drawn its own way (`row`, `rows`) says its words, and `together { }` makes
  several rows one setting. **A new setting is added through these, never as a bare
  `item`**, so it cannot be on the screen and out of the search's reach. What is
  typed is not saved or sent anywhere; it is forgotten when Settings is left.
- Navigation-Compose is not used: nested `NavHost`s inside a pager compete for the back
  gesture.
- Future editors must disable pager swiping while a timeline or waveform is being touched
  (`userScrollEnabled` on the pager is the single switch).

## 10. Audio playback architecture

- `PlaybackService` (`MediaLibraryService`) owns one ExoPlayer: audio focus handled,
  pause on headphones unplugged, partial wake lock while playing.
- Controllers that are not this app, not the system notification/Auto, and not trusted by
  the system are rejected in `onConnect`.
- Queue, index and position are saved through `QueueStore` (conflated writes to DataStore)
  on track change, pause, queue edits and every 10 s while playing. On start the queue is
  restored **unprepared**: nothing plays and no notification appears until the user acts.
- The session is given `ShuffleAwarePlayer`, a `ForwardingPlayer` round the ExoPlayer, not
  the ExoPlayer itself: ExoPlayer puts tracks added under shuffle anywhere in the shuffled
  order, also before the playing one. After every add the wrapper reads the order back
  from the timeline and sets a corrected one (`ShuffleOrders`, pure, tested): an add at
  "current + 1" plays next, any other add is spread over what is still to come. The
  service itself keeps using the ExoPlayer directly.
- Speed and pitch are saved together when either changes and restored at start.
- A track that fails to play is skipped; after five failures in a row playback stops.
- **The queue's order** is changed in its sheet two ways: a row's arrows, and holding a
  row and dragging it. Held, the row is drawn as a copy under the finger over the
  list, a line shows where it will land, the list moves under a row held near its
  top or bottom, and letting go is one `moveMediaItem` in the player (nothing is
  reordered on screen before that). `DragOrder` (pure, tested) says where it lands
  (the place of the row its middle is over, among the rows on screen as the list
  lays them out), where the line lies and how fast the list moves. **The gesture is
  taken on the list, not on a row** (`detectDragGesturesAfterLongPress` on the
  `LazyColumn`): a row scrolled out of sight is let go of by the list, and a drag
  that began on it would end with it. The list's own scrolling gives the gesture
  up when the first small move after the hold is taken; a first move longer than
  the touch slop in one step would be a scroll.
- `PlayerConnection` publishes `PlaybackUiState` and, separately, the position (polled at
  2 Hz only while playing; 20 Hz while an A–B loop is active). It also owns the sleep timer
  and the A–B loop.
- Audio enhancement is software, not hardware effects: `EffectsAudioProcessor` runs
  `EffectChain` (preamp → 10-band EQ → bass/treble shelves → mono/width → balance →
  limiter) inside ExoPlayer's audio sink, ahead of ExoPlayer's own speed/pitch processing.
  It handles 16-bit mono/stereo; anything else passes through unprocessed.
  `AudioEffectsController` holds the settings: the UI writes, the audio thread reads a
  volatile snapshot, and changes are saved 400 ms after the last one.
  Measured on every emulator (run of e934e11). `EqualizerSoundTest` plays a 1 kHz
  tone through `DrifterRenderers` with a controller of its own and reads the level
  where the visualizers listen: switched off, or on with everything at nought, the
  sound is as recorded; the 1 kHz band at -12 dB makes it a quarter as loud, the
  62 Hz band leaves it alone, and so does the same band with the equalizer
  switched off; the preamp at -6 dB halves it; the balance full to one side
  silences the other. `EqualizerScreenTest` goes through the screen: a band's
  slider, a ready-made setting and which one is marked, Reset, leaving and coming
  back, and a setting of one's own saved under a name, chosen again and deleted
  after its question. Not measured: bass and treble, width and mono (the mix the
  visualizers hear does not show them), the limiter, and the app's own player
  with the screen's settings in one go (the two tests meet at the controller).
- **Fade between tracks.** `TrackFades` and `JoinFader` (pure, `:media:dsp`, tested): a
  track played to its end goes down over its last seconds (0 to 12, never more than a
  quarter of the track) and the one that follows comes up over its first; a track chosen,
  skipped to or seeked in starts full. The two are **not** heard at once: one player
  plays one track at a time, so this is a fade out and a fade in, not a crossfade (that
  needs a second player kept in step). It runs in `EffectsAudioProcessor`, after the
  effects and before the visualizers' tap, and is exact to the sample because Media3
  1.11 tells a processor at every flush which track the stream belongs to and where in
  it the stream begins (`AudioProcessor.StreamMetadata`: timeline, period, position;
  the track's length from the timeline, or from the library when the player has none
  yet). **The player flushes more than once before a stream's first sound, and after a
  seek first with position 0**: a stream through which nothing passed is forgotten, and
  "follows" is decided against the last stream that carried sound. Sound that needs
  neither effects nor a fade still passes bit for bit. Fades are in the track's own
  time: at another playback speed they are heard shorter or longer.
- **Fade at pause and play** (Settings, off to one second; off by default). `PlayFade`
  (pure, `:media:dsp`, tested): a level that moves in a straight line with the clock,
  the loudness its square, and a fade caught part-way turns round from where it is
  and takes only its share of the length. It is **the player's volume**, not gain in
  the audio processor: sound in the processors is heard up to a second later, so a
  fade made there would come after its pause. `PauseFadePlayer` (a `ForwardingPlayer`
  round `ShuffleAwarePlayer`; it is what the session is given) moves the volume on
  the player's thread every 10 ms: at a pause the sound goes down and the player is
  paused when it is silent, with the volume put back straight after; Play in the
  middle of a track starts from silence and comes up; Play while the sound is going
  down turns it round and the player never stops. A track that is only now being
  loaded (chosen, skipped to) starts full; nothing fades where nothing is heard
  (loading, or the volume already at nothing, as the sleep timer leaves it). The
  volume asked for through the session is kept apart (`getVolume` says that one),
  and **whenever no fade runs the player's volume is exactly that volume**. Only
  what comes through the session fades (screens, widget, notification, headset
  button); what ExoPlayer does itself (another app takes the sound, headphones
  pulled out) and what the service asks of the player directly is at once.
  **The screens say "paused" from the press**: a controller says paused at once by
  itself and is then told the player still plays, which would flip the button
  twice. `PlayerConnection` therefore takes a pause it asked for as done for 1.5 s
  (`shownPlaying`), publishes again when that is over, and forgets it at any Play it
  asks for; a second press in that time means Play. The widget and the
  notification follow the player itself and change once, when it has stopped.
  Measured by `PauseFadeTest`. Nobody has heard it.
- **Loudness between tracks (ReplayGain).** Off, every track equally loud, or every
  album (`GainMode`, Settings). `ReplayGain` (pure, `:media:dsp`, tested) reads the
  figures a tagging program wrote (track and album gain and peak; Opus's R128 gains,
  moved 5 dB to the same mark) and turns them into one factor: each mode takes its own
  figure and the other when its own is missing; a track is turned up only as far as its
  peak allows below full scale, and not at all when the file gives no peak; a file
  without figures is left as it is. Drifter measures nothing and writes no file.
  **How the figure gets to the sound:** `DrifterRenderers` (the one place the player's
  sound path is built) wraps the sink in a `ForwardingAudioSink`; the player's
  `configure(AudioSinkConfig)` carries the track's format, whose metadata are the
  file's tags (Vorbis comments, ID3 `TXXX`, MP4 free-form entries), and the track's
  period; the figures are kept by period, because the sound of the track before may
  still be on its way, and looked up when the processor is told a stream of that
  period begins (`onFlush`). The factor applies from the stream's first sample
  (`GainRamp.jump`), ahead of the effects so the limiter sees the final loudness; a
  change of the setting while a track plays is moved to over a twentieth of a second.
  Like the effects it works on 16-bit mono and stereo only. Measured by
  `LoudnessTagsTest`: two FLAC files of the same tone, one tagged -12 dB, played one
  after the other through `DrifterRenderers` in a player of the test's own; the first is
  heard at a quarter, the second as recorded, and with the setting off both as recorded.
  Not built: a preamp of its own, measuring files that have no figures, MP3 files whose
  figures are only in a LAME header or an APE tag.
- The same processor feeds the visualizers: after the effects, the samples go to an
  `AudioAnalyzer` (pure, `:media:dsp`) owned through `VisualizerTap`. This is audio-thread
  code: no allocation, no locks, no waiting. While no visualizer is on screen only the
  analyser's clock is advanced (`skip`), nothing is analysed. See §15.
- **Bookmarks.** A place in a track kept with a name if one is given (`track_bookmarks`,
  database version 8: an id of its own, the track's id, the place, the name, when it
  was made; `BookmarkRepository` in `:media:library`). `Bookmarks` (pure, tested): a
  name tidied and kept to 60 characters; the place kept inside the track; called by
  its name or "At 1:35"; listed in the track's order; a second one within a second
  of one that is there is refused with the reason, and so is the fifty-first. Now
  Playing's Bookmarks chip (it counts them) opens a sheet for the track that plays:
  a field for a name, a button that says the place it will keep, the list; a press
  on one moves the player there and closes the sheet; Rename asks for the name (an
  empty one means it is called by its place again; `BookmarkDao.rename`, one UPDATE);
  Remove asks first. The view
  model follows the playing track's id (`PlaybackViewModel.bookmarks`). They are
  user state like favourites: kept by track id, untouched by a rescan, never
  written into the file. Measured by `BookmarkEndToEndTest` and `DatabaseTest`.
  Not built: bookmarks for videos, moving to the
  next or previous one from the player's own buttons.
- Lyrics found in a file's tags are stored when the track first plays; imported and typed
  lyrics live in the `lyrics` table. Audio files are never written. **Removing lyrics
  asks first** (until 2027-01-01 one press in the screen's menu removed what had been
  typed or imported, against §8; found by reading the screen for its test), and says
  that lyrics inside the file come back when it is next played. The line being sung
  is shown by colour and weight and told to a screen reader (`selected`).
  `LyricsScreenTest` (written, **not yet run**): the sung line follows the player's
  place, Earlier and Later move the timing by half seconds and say so, a press on a
  line plays from it, edited lyrics take the old ones' place, removing asks and can
  be called off.

## 11. Video playback architecture

- `VideoPlayerController` (`@Singleton`, in `:media:playback`) owns a second ExoPlayer,
  separate from the music service. It is created when a video is opened and released when
  the player closes. There is **no service**: video pauses when the activity stops, and
  picture-in-picture is how it keeps playing alongside other apps.
- Screens never see ExoPlayer. They read `state`, `positionMs` (5 Hz while playing, 20 Hz
  during an A–B loop and while a subtitle file is shown, `setFineTiming`), `cues` and `abRepeat`, call the controller's functions through
  `VideoPlayerViewModel`, and hand over a `SurfaceView` with `attach`/`detach`.
- The video list is **not** in Room. `VideoRepository` reads MediaStore into memory and
  re-reads on change; Room's `video_state` table holds only what the user did (position,
  completed, last played, favourite, hidden, chosen subtitle file and that file's timing),
  keyed by video id.
- Progress is saved by the controller: on pause, on moving to another video, at the end,
  on close and every 5 s. `VideoResume` (pure, tested) decides where to start and what
  "finished" means. Next and previous (`step`) look up the target's saved place first and
  seek there; a video that follows by itself starts from its beginning.
- **Playlists.** A video playlist is a named list of video ids in the user's order
  (`video_playlists`, `video_playlist_items`; `VideoPlaylistRepository`; rules in
  `VideoPlaylists`, pure, tested). It is what the specification calls both a playlist and
  a custom collection: there is one kind. Every change (add, take out, move) works out
  the new list and writes it back whole in one transaction, one change at a time, so
  places are always 0, 1, 2 …. A video that is not in the library for now (deleted,
  hidden, in a folder left out) keeps its place and is not shown; the playlist says how
  many are missing. Playing from a playlist hands the player that list, so next and
  previous follow it. Made from the Playlists tab or a video's menu, whose dialog is
  ticks that act at once (what was done shows in the tick; no message). Deleting asks
  and deletes the list only.
- **Sleep timer.** `SleepTimer` (pure, tested: when it ends, what is left, in words;
  the clock is handed in). `VideoPlayerController.setSleepTimer(timer)` runs it: when
  it is over the video is paused (not closed, no fade); closing the player ends it; a
  new one replaces the old. The player's chip says what is left, anew every second
  while one runs; its sheet offers Off and eight lengths from five minutes to two
  hours. The music player's own timer (`PlayerConnection`) is older and separate.
- **One frame at a time.** `FrameStep` (pure, tested) gives the place just inside the
  next or the previous frame from the file's frame rate (thirty a second when the file
  does not say), stopping at the first and the last. `VideoPlayerController.stepFrame`
  pauses and seeks there (seeks are exact). Which picture is then on screen is not
  looked at by a test.
- **A picture saved from the video.** `VideoStills` (`:media:library`) reads the frame
  at the player's place from the video file itself (`MediaMetadataRetriever`, the
  frame nearest the moment, at the file's own size and the right way up), not off the
  screen, and writes it as a new JPEG named by `FileNames.still` (title and moment to
  the millisecond): to Pictures/Drifter through MediaStore (Android 10 and later;
  Android picks a free name), before that to Drifter's own Pictures folder. The player
  pauses first and says in its own controls where the picture went, until the video
  plays again. The video is only read; zoom, subtitles and the picture's fit on screen
  are not in the saved picture.
- **A subtitle file's timing is kept with its video** (`video_state.subtitle_delay_ms`):
  written whenever it is changed, read back with the file when the video opens, set to
  none when another file is chosen or the file is forgotten. Subtitles inside the video
  cannot be re-timed, so there is nothing to keep for them.
- Picture size, zoom and pan are one calculation, `VideoFrame.place` (pure, tested); the
  `SurfaceView` is laid out at the resulting rectangle. Never use `graphicsLayer` on it.
- Gestures: `Modifier.videoGestures` (taps, then drags and pinch, in that order so a drag
  cancels a pending tap). The arithmetic is in `VideoGestures` (pure, tested).
- Subtitles are always drawn by Drifter in the user's style (`SubtitleOverlay`): text cues
  from the file's own track arrive through `onCues`; a picked file is parsed by
  `SubtitleParser` and looked up by `SubtitleTrack.activeAt`. Media3's `SubtitleView` is
  not used. Subtitle text never leaves the device.
- Picture-in-picture: `VideoPip` builds the params; `MainActivity` reports the mode through
  `PictureInPictureState` and enters on leave for Android 8–11 (12+ auto-enters). The
  player screen keeps `PictureInPictureState.sourceRect` at the visible part of the
  picture in window pixels (`VideoFrame.visible`, pure, tested), which goes into the
  params as the source rectangle hint.
- Decoder: device default with `setEnableDecoderFallback(true)`; no bundled decoders.

## 12. Audio editing architecture

- A Music Editor project is a `Project` of kind AUDIO whose `audioEdit` is set: an
  `AudioEdit` is an ordered list of `AudioSegment`s, each a range of the edit's source
  (or silence) with a straight-line loudness ramp and a reversed flag. The source is the
  edit's sound files one after another, read as one long sound (see Joining below). `AudioEditor` (pure,
  tested) holds every operation; each returns a new edit, and neighbouring pieces that play
  as one are joined again so edits do not pile up fragments. Positions are in frames.
- The source is decoded once by `PcmStore` (MediaExtractor + MediaCodec) to 16-bit samples
  in `cacheDir/pcm`, with min/max peaks per 256 frames beside it. The key is the URI plus
  the file's length. Android may clear this cache; the sound is then decoded again.
  `DecodedAudio.openSource()` gives each user its own memory-mapped reader.
- `AudioRenderer` (pure, tested) turns any stretch of an edit into samples, and
  `EditOutput` (pure, tested) is the edit as it is heard: the renderer's sound brought to
  the edit's tempo and pitch and then put through its equalizer. Both are a `SoundStream`. Preview (`EditPlayer`, an
  `AudioTrack` fed from a thread) and export (`AudioEditExporter`: WAV written directly,
  M4A through MediaCodec AAC and MediaMuxer, FLAC through MediaCodec) use `EditOutput`,
  so what is heard is what is exported. Normalize measures the plain renderer.
- **Tempo and pitch.** An `AudioEdit` carries a `SoundSpeed` (tempo 0.5 to 2, pitch ±12
  semitones) for the **whole** finished sound, applied as a last stage: cuts, selections
  and the waveform stay in the sound's own frames (`edit.frames`), and only what is heard
  and exported has the new length (`edit.outputFrames`; `Project.durationMs` and the size
  estimate use it). `SpeedRenderer` (pure, tested) stretches by overlap-add (30 ms pieces
  lined up by correlation) and then resamples with a windowed sinc; at plain speed it
  passes samples through untouched. `EditPlayer` plays output frames and reports the
  playhead in edit frames (`SoundSpeed.toSource` / `toOutput`). Measured by
  `SoundExportTest` (twice the tempo: half the frames at 440 Hz; an octave up: the same
  frames at 880 Hz). Its speed on a phone is not measured.
- **Equalizer.** An `AudioEdit` carries a `tone`: the player's `EffectSettings`
  (`:media:dsp`, which `:core:common` now uses), of which an edit keeps the ten bands, bass,
  treble and level; balance, mono and width are forced off and the limiter on
  (`AudioEditor.setTone`), and a tone that changes nothing is none. `ToneRenderer` runs
  the player's `EffectChain` over the sped sound, last, so a band acts on what is heard.
  The filters remember: a stretch asked for straight after the last one goes on, any
  other start is given a run-up of 16 384 frames first (within two steps of 65 536 of
  the true value, tested). `EditTone.inWords` says it on screen. Measured by
  `SoundExportTest` (the 1 kHz band at -12 dB makes a 1 kHz tone a quarter as loud).
- **Smoothing at cuts.** With `AudioEdit.smoothCuts`, `CutSmoother` crosses the last
  5 ms before every join over into what the source holds just before the next piece
  (just after it for a piece played backwards; nothing for silence or the source's edge),
  at that piece's starting loudness. The length stays, the next piece is untouched, and
  pieces that continue each other come out exactly as before. A new project has it on;
  one saved before it existed stays off. Measured by `SoundExportTest` (a step of the
  whole height becomes no steeper than the tone itself).
- **FLAC.** The phone's encoder gives the opening block in one of three ways (in the
  output format, as a set-up buffer, or, on Android 8.0, not at all: frames only);
  `AudioEditExporter.writeFlac` handles each, building the opening itself from the first
  frame's heading where there is none (`Flac.header`, `Flac.frameBlockSize`, pure,
  tested), and afterwards writes the sound's length into the file (`Flac.setTotalFrames`).
  **The stream's description must not be marked as the last block**: Android 8.0 knows a
  FLAC file by its first eight bytes with that mark cleared (`Flac.wrap` ends the opening
  with an empty padding block instead). That encoder also never gives the sound's last,
  shorter block: the exporter counts what comes back and writes the rest itself as
  uncompressed blocks (`Flac.plainFrame`, checked against ffmpeg's decoder once, by hand).
- **MP3, by Drifter's own encoder.** Android has no MP3 encoder, and the owner asked for
  one of Drifter's own, not a third party's (2026-12-31: everything original, so that
  the app can be sold). `Mp3Encoder` (`:core:common`, package `mp3`, pure, tested):
  16-bit sound at 32, 44.1 or 48 kHz, one or two channels, into MPEG-1 layer III at a
  constant bit rate (128 to 320 kbit/s offered). `Mp3Analysis` is the standard's
  32-band filter bank, the transform over each band (with the format's four windows,
  see below) and the butterflies between bands; `Mp3Frame` finds, by halving, the one quantiser step for all of a
  frame's granules that is the finest whose codes fit the frame, so the error is the
  same everywhere in it and a quiet channel beside a loud one gets few bits, not half
  (`Mp3Granule` quantises and lays the codes out); `Mp3Huffman` picks for each of three
  stretches the table that says it in the fewest bits. **Spare bits of easy frames are
  kept for hard ones** (the format's bit reservoir): `Mp3Stream` pours all frames'
  codes as one run into the frames' rooms, so a frame's codes may begin up to 511
  bytes before it, and a frame is written out once its room is filled, a frame or
  two later. The rule is Drifter's own: a frame is said as exactly, for its loudness
  (`Mp3Frame.level`), as the frames before it; one that needs more than its own room
  draws on what was saved; one that needs less still uses its room; what is missing
  from a full reserve is saved a quarter at a time, never more than a fifth of a
  frame. **A first try that let easy frames save freely starved the two frames after
  every loud start (26 steps coarser; found with ffmpeg, 7 dB lost on steady sound):
  do not let a frame use less than its room except towards the reserve.** A file has
  at least four frames (`MIN_FRAMES`: ffmpeg wants two in a row and Android four
  before taking a file for an MP3). At the lower bit rates what is too high for most
  ears to miss is left out, so that the bits go to what is heard
  (`Mp3Format.highestHertz`, by the bits there are for each channel: 16 kHz at
  128 kbit/s in stereo, 17.5 at 160, 18.5 at 192, 20 from 224).
  **A sharp start is given short windows.** A long window says a steady sound in the
  fewest bits, but a block's error lies over all of it: before a drum or a click it
  was heard where nothing was yet, up to 26 ms early. `Mp3Attack` (pure, tested; the
  rule is Drifter's own) looks at the filter bank's samples in thirds of a granule
  (192 samples): a third holds a sharp start when it is twice as loud as the third
  before it and six times as loud as the loudest of the six before that (the
  loudest, so that a low tone or two tones that beat start nothing), and the same is
  asked of the sound above 1.4 kHz alone, where a click is that a bass would hide.
  `Mp3Blocks` says which window each block gets (long, the one that leads in, three
  short ones, the one that leads back; a block between two sharp starts stays
  short), each channel for itself; the encoder looks one granule ahead for it, with
  nothing added to the file's delay. Short windows' lines are sent band by band and
  window by window, with two Huffman stretches whose edge the format fixes.
  **What is before a start is not said with the start's step:** within a frame that
  holds one, a first granule quieter than the second is said finer, four steps
  short of its own loudness (`Mp3Granule.lead`), and of three short windows one
  that lies before a louder one is said finer in the format's units of eight steps
  (`windowGain`), never finer than its own loudness asks. Short windows get a step
  three coarser, which makes their error as loud as the long windows' beside them.
  The very beginning of a sound that is there at once is a sharp start too.
  Measured through ffmpeg on bursts of noise out of a quiet tone (`attacks` in
  `tools/check-mp3.sh`): the error more than 9 ms before a burst was 38 dB under the
  burst at worst with long windows only (128 kbit/s; 37 at 192), 58 and 61 with
  short windows and one step, and is 72 and 74 with the finer steps before the
  start; those finer steps cost the bursts themselves 2 dB (band by band 37 dB at
  128 kbit/s against 39 without them, 31 with long windows only). The check fails
  under 60 dB. Not built: long windows kept below short ones (mixed blocks).
  **Two sides that are alike are said as their sum and their difference.** Most
  music is mixed nearly the same on both sides; said side by side, the same sound
  is paid for twice. For a frame whose two sides have the same windows the encoder
  quantises both ways at the step the frame would get and takes the way that needs
  fewer bits (`Mp3Encoder.frame`): a decoder adds and subtracts the two channels
  again, and the sides' error for a given step is the same either way, so fewer
  bits at that step means a finer step in the end. Frame by frame; a frame whose
  sides have different windows, or where one side is silent or the sides have
  little in common, stays side by side. Every frame of a two-channel file says in
  its heading that its sides may be joined, and each whether its own are. Measured
  through ffmpeg on a music-like sound nearly alike on both sides (`middle`): band
  by band 25 dB above its error at 128 kbit/s where it was 20 side by side, 29 for
  26 at 192 and 37 for 34 at 320; no other test sound lost more than 0.1 dB. Not
  built: the format's other way of joining sides (intensity stereo).
  **Every line of it was written for
  Drifter; the fixed tables are the format's own** (`Mp3Tables`: the Huffman codes and
  the 512-point window of ISO/IEC 11172-3, written out by a script from a
  public-domain decoder's tables, the codes turned from decoding trees into code and
  length; the tests check that each is a whole prefix code). **Do not copy another
  encoder's code into it.** **Weighing by ear is built and left off.** `Mp3Hearing`
  (pure, tested) is a small model of hearing in its textbook form (pitch on the Bark
  scale, what a sound hides near its own pitch, more above than below, and the
  quietest sound an ear picks up), and from it the format's scale factors: how much
  each band is amplified before it is quantised so that its error is smaller where
  less can hide; `Mp3Granule` writes them and the format's own emphasis of the upper
  bands, and ffmpeg undoes them rightly. It is asked for with `Mp3Encoder`'s
  `weighing` (0 to 1) and **nothing in the app asks for it**: decoded by ffmpeg, the
  test sounds came back less exact with it, on average over them at every strength
  tried (0.15 to 0.7) as a whole, band by band and in the worst band, and a
  music-like sound at every bit rate (at 128 kbit/s 21.9 dB a band without, 14.0
  with); a few single figures were higher (a lone tone at 320 kbit/s, the worst band
  of noise). Such a model is
  expected to lower those figures and to sound better all the same; that can only be
  judged by ear. **Do not switch it on by default before somebody has listened to
  both.** What it does not do: an Info
  frame (a player works the length out
  from the size, and the sound begins 1057 samples in: 528 of the encoder's and 529
  of any decoder's). Sound at another rate is refused in the export dialog with the
  reason (`ExportPlan.audioRefusal`); a rate chosen for M4A is brought to the nearest
  MP3 can be made at (`ExportPlan.fitBitrate`). Checked by decoders that had no part
  in it: `tools/check-mp3.sh` (ffmpeg's two decoders, on the build machine, by hand:
  twenty-seven files of different sounds, rates and bit rates, four of them weighed; no
  complaint, the level within 2 %, noise at
  128 kbit/s 5 % quieter; tones, chords and sweeps at 128 kbit/s and more 50 to 78 dB
  above the error, noise 13 dB at 128 kbit/s and 22 dB at 320, clicks over a tone
  29 dB at 192 kbit/s (measured against the whole sound: what is above 18.5 kHz is
  left out there; with nothing left out it was 42 dB, and 34 before the reservoir);
  a music-like sound (chords with overtones that die away, a beat of noise bursts, a
  hiss) 21 dB above its error at 128 kbit/s, 24 at 192 and 25 at 320, and band by
  band 22, 28 and 38 dB on average;
  a full-scale square wave, silence, a sound of ten
  samples, thirty seconds of noise, drum rolls and a lone click decoded without
  complaint, the two decoders within one step of each other) and
  `SoundExportTest` on the emulators
  (Android's decoder gives the tone back at its pitch and level on each side, on
  every emulator from Android 8.0 to 17; the file begins with short windows, and
  the test asserts that most of its frames are sum and difference). **Nobody has
  listened to one.** Its speed on a phone is not measured (four seconds of stereo in
  0.3 s on the build machine).
- **Details in an exported file.** A title, an artist and an album (`SoundTags`) are
  asked for in the export dialog and written into the new file, whatever its kind:
  an MP3 gets an ID3 tag in front of its sound, a FLAC file a block of comments
  straight after its description, a WAV file a list after its sound that the file's
  own length counts in, an M4A file a box in its index as iTunes keeps them.
  `SoundTagWriter` and `Mp4Details` (pure, tested) make the bytes and tidy the words
  (no line breaks, 120 letters at most). The details are kept in the project
  (`audio` in the project file: optional fields, no new format number) and offered
  again at the next export; the title offered first is the project's name. They are
  the user's words: saved in the project and the file, never logged. Only ever
  written into a new file of Drifter's own making, never into a file of the user's.
  **Which ID3 tag, and why.** Details in plain English letters make a tag of
  version 2.3 with a byte a letter: the form the oldest players read, and nothing
  in it to guess at. **Any other letter makes the whole tag one of version 2.4 in
  UTF-8.** The first form was 2.3 with two bytes a letter, which is as valid and
  which ffprobe reads rightly; Android does not. Its reader (`ID3.cpp`) narrows a
  two-byte detail whose letters each fit one byte, and then one guess at an
  alphabet is made for title, artist and album together
  (`CharacterEncodingDetector`; both read in Android's source). Found by the
  emulator test on Android 8.0 (an album in Japanese beside an artist with an
  accent came back as nonsense), then asked of every emulator with six sets of
  words in both forms (run of ee6c79a): in the 2.3 form "Björk" alone came back
  as "Bj" and a Chinese letter on **every** Android from 8.0 to 17, and "José"
  beside "Łódź" wrong on all of them; in the 2.4 form every set came back right
  on all eleven, and so did FLAC's comments. **Do not go back to two bytes a
  letter.** The price: a player that knows only version 2.3 shows no details for
  a file whose details have other letters.
  **FLAC and M4A get theirs after the phone's own code has finished the file.** For
  FLAC the phone's encoder hands its opening over in three ways and none has a place
  for details, so `FlacDetails` reads the finished working file's opening, puts the
  comments in the place of any the encoder wrote (the description is never marked as
  the last block: Android 8.0) and writes the file anew with the sound untouched. An
  M4A file is put together by Android's `MediaMuxer`, which has no place for them
  either: `M4aDetails` reads the file's outermost boxes, gives its index (`moov`)
  the details (`Mp4Details.index`: what was there is kept in order, details that
  were there are replaced, the new ones stand last) and writes the file anew.
  **The phone's writer lays a file out two ways** (asked of every emulator): a
  short file, whose index fits the three kilobytes the writer keeps free at the
  front, has the index ahead of the sound; a longer one has it at the end; from
  Android 11 the sound's box states its length in eight bytes. Behind the sound a
  longer index moves nothing; ahead of it, every place the index names (`stco`,
  `co64`) is moved by what the index grew. **A title never costs the export:** a
  file laid out in a way that is not understood (no index, two, one in pieces, or
  boxes that do not add up), or whose new copy cannot be written, is kept exactly as
  the writer made it, and the export is done with a note (`ExportOutcome.Done.note`,
  kept in the row's `message` and shown after "Saved" on the Exports screen): "Its
  title, artist and album could not be put into the file." The new copy takes the
  old one's place in one step (a rename), so there is a whole file at every moment.
  Read back by ffprobe from all four kinds (`tools/check-mp3.sh`, its last lines:
  accented and Japanese letters, a tag in plain letters, a title as long as one can
  be, M4A files with the index first and last, FLAC and M4A sound unchanged).
  Measured on every emulator from Android 8.0 to 17 (run of 4afc9c4): Android's own
  reader gives back seven sets of words (those that went wrong, and a title of 120
  letters) from MP3 and FLAC exports; details put into a half-second and a
  thirty-second M4A (the two layouts, met on every version) are read, replaced by
  others and read again, with the sound the same to the sample and the length
  unchanged (`SoundDetailsReadTest`, `SoundExportTest`). In the run of ba6eda5, on
  all eleven: the same seven sets through an M4A **export** are read rightly, and
  a file cut short, one that is no MP4 and one with two indexes are left byte for
  byte as they were, with nothing left beside them. **Not reached by a test: the
  note** (no emulator's writer makes a file `M4aDetails` refuses; that it is
  stored is tested in `DatabaseTest`).
  Android does not read a WAV file's details; other programs do. Not built: a
  year, genre or track number in any.
- **A cover picture in an exported file.** The export dialog's Cover picture row
  opens Android's chooser; `makeCoverJpeg` (`:core:designsystem`, through Coil, so
  the right way up) reads the chosen picture once and makes **a JPEG of Drifter's
  own** of it: the longer side 1000 points at most and never made larger
  (`SoundCovers.fitted`, pure, tested), on white where it was see-through. That
  JPEG is kept **beside the project's file** (`ProjectStore.setCover`,
  `<id>.cover.jpg`; replaced in one step, copied with a duplicated project, deleted
  with the project), and the project says only that it has one (`audio.cover`, an
  optional field, no new format number). The picture chosen is only read and no
  access to it is kept. `SoundCovers.of` (pure, tested) takes bytes for a cover
  only if they are a JPEG that states its size before its picture data (2 MB at
  most), and reads width, height and bits a point from the JPEG's own heading;
  nothing else can make a `SoundCover`. Into the files: an MP3's tag gets a picture
  frame (`APIC`, front cover) after the words, a FLAC file's opening a picture
  block after its comments with the size read from the JPEG, an M4A file's index a
  `covr` entry; the same code as the words (`SoundTagWriter`, `Mp4Details`,
  `FlacDetails`, `M4aDetails`), also when there are no words. **A WAV file has no
  place for one** and the dialog says so. `ExportCoordinator` reads the cover when
  the export runs, not when it was asked for: a project deleted or given another
  cover since is exported as it is then, and a cover that was wanted and is gone
  is said in the export's note. Checked by programs that had no part in it
  (`tools/check-mp3.sh`): in all three kinds ffprobe finds one picture of the
  cover's size marked as the cover, ffmpeg takes out the very bytes that went in,
  and words and sound are as without it. On the emulators, all eleven (run of
  e7e175d): Android's own reader gives the same bytes back from MP3, FLAC and M4A
  exports (`SoundDetailsReadTest`), the cover goes with its project
  (`ProjectStoreTest`), a large picture becomes a JPEG of a cover's size and what
  is no picture gives none (`CoverPictureTest`). **That run's third
  `CoverPictureTest` failed on every emulator and was right to: a picture of 200
  by 100 points came back 1000 by 500.** The image loader's default is the size
  asked for *exactly*, so a small picture was enlarged to it; `makeCoverJpeg` now
  asks with `Precision.INEXACT` (the size is the most, not a must), and the test
  passes on all eleven (run of 957e309): a small picture keeps its size and what
  was see-through is white.
  The chooser and the dialog's row are not reached by a test.
- **The end of an M4A file.** `writeM4a` (the Music Editor's M4A export and the voice
  recorder's) feeds the phone's AAC encoder `M4A_TAIL_FRAMES` (4096) of silence after
  the sound. **Without it the end of every M4A file was missing**, since the M4A
  export existed: found when a test expected half a second to come back whole and
  21 504 of 22 050 frames did on Android 11 to 15, then asked of every emulator with
  a burst at a sound's very start and very end (run of 4f131a4). The answer, the
  same on each: the sound begins 2050 frames into what is decoded (the encoder
  holds it back by 2048), and **from Android 8.0 to 15 the encoder does not hand
  over what is still inside it when it is told the sound has ended**: the last
  burst was not there at all. By the sound's length, 23 to 46 ms of its end were
  missing on Android 8.0 to 10 (a last part block is filled up there) and 46 to
  70 ms on 11 to 15 (it is dropped too); measured: 36 and 59 ms of half a second. Android 16
  and 17 hand everything over, and Android's own history names the fault (bug
  375055097). With 8192 frames of silence after the burst it came back on all
  eleven. 4096 is the 2048 held back, up to 1023 that fill the last block, and a
  block to spare. The price: the file is longer than the sound by 23 to 116 ms of
  silence at its end (least on Android 11 to 15, most on 16 and 17), on top of the
  46 ms before its start that any AAC file has. **Do not take the silence away
  because a newer Android does not need it**: which encoder a phone has is not
  known beforehand. `M4aEndsTest` asserts, for three sounds (two lengths in
  stereo at 44.1 kHz, one in mono at 48 kHz), that the last burst lies where the
  sound's length puts it and that no more than the silence and two blocks follow:
  passed on all eleven emulators (run of 3d257d6). The exports list and
  the project still say the sound's own length.
  **A Video Editor export's sound lost its end the same way, and is mended the
  same way.** Its sound goes to the same encoder through Media3's Transformer,
  not through `writeM4a`. Asked of every emulator with the same bursts as a
  project's sound (run of 0c595cb): on Android 8.0 to 15 the last burst did not
  come back, from one clip of either length and from two clips joined; on 16
  and 17 it did. (From Android 11 such a file says 1600 frames of the start are
  the encoder's, and a decoder drops them.) `TailSilenceProcessor` hands on the
  sound it is given and, when that has ended, `M4A_TAIL_FRAMES` of silence.
  Where it goes was read in Media3 1.11.2's source: joined clips get it once,
  through the composition's own audio processors, which the mixed sound passes
  last and whose end is the sound's end (`AudioGraph`); one clip, which is
  handed to Transformer by itself and so has no composition of ours, carries it
  last among its own processors, whose last output is taken up before the clip
  counts as ended (`AudioGraphInput`). **Two things Media3's pipeline does that
  the processor is written for:** it says "the end" on every pass, not once;
  and it may say it while the last sound handed out has not been read yet, and
  the base class would write the silence into that very buffer. The silence is
  therefore a buffer of its own, given once (`TailSilenceProcessorTest`). Never
  in the preview, and a clip without sound gets no sound track from it. The
  price: a video file's sound is up to 0.1 s longer than its picture.
  `VideoSoundEndsTest` asserts, for one clip of each length, two joined and one
  made quieter (a second processor before the silence), that the last burst
  lies where the sound's length puts it: passed on all eleven emulators (run of
  9456758), and so did a trimmed video without sound that must get no sound
  track from it.
  **A file does not say where its sound is, and must not.** Rules and a writer
  for a list of edits in the track (leave out so many frames, then so long; in
  the history at 2b6cb95: `Mp4Details.trimmed`, `M4aDetails.trim`) were built
  and asked of every emulator before anything used them (`M4aEditsTest`, a
  question; run of 2b6cb95). ffmpeg and ffprobe read such a file rightly. On
  Android 10 to 15 and 17 the extractor then names the encoder's 2048 frames
  and the padding, and a decoder gives exactly the sound (22 050 frames of
  22 050; 30 000 of 30 001); Android 8.0 takes no notice of the edits. **On
  Android 16 the extractor names too much padding, by the sound's last part
  block (546 of 22 050 frames, 12 ms; 305 of 30 001), and the sound's end is
  cut off again; on Android 9 Drifter's decoder got no sound at all** (almost
  certainly out of the file with the edits: the same export without them
  decodes there in the same run). A file is played on other phones than the
  one that made it, so there is no Android on which writing the edits is safe.
  **Do not write a list of edits into an M4A file.** The code was taken out
  again. The price: a player plays the silences (46 ms before the sound, up to
  0.12 s after it).
- **Level meter.** Under the transport, the preview's level: a bar a side filled to
  the mean level with a line at the peak, on a scale of even steps in decibels from
  -60 to full scale, and under it the louder side's peak in figures. `LevelMeter`
  (pure, `:media:dsp`, tested): peak and mean of a block side by side (one channel is
  shown on both), clipping as three samples in a row at full scale in one channel (a
  sound brought up to exactly full scale touches it once a wave and is not clipped),
  bars that go up at once and come down at 24 dB a second. `LevelTimeline` keeps the
  level of each block handed to the sound card with the frame it ends at, so that
  **what is shown is the block being heard, not the one just written**; clipping once
  heard stays said (in words, not by colour alone) after the preview has ended, until
  the next one starts or the edit changes. `EditPlayer` measures each block it writes
  and publishes `level`; `PreviewLevel` reads it by itself, so only that row is drawn
  again. It measures the preview, which is what an export writes. Measured by
  `SoundLevelTest`. Not built: loudness as the ear weighs it (LUFS), a meter for each
  track or for the sound under the edit by itself.
- `EditedWaveform.columns` maps the source's peaks through the edit for drawing, so the
  waveform follows edits without touching the samples.
- **Joining.** An edit's files are its `parts` (`AudioPart`: uri, name, and the rate,
  channels and frames it decoded to); `AudioSources.of(project)` gives them, and for a
  project from before joining it is the project's one clip. The first file decides the
  edit's rate and channels. `AudioEditor.appendSource` adds a file after everything: the
  source grows by the file's length at the edit's rate and a piece playing it goes at
  the end (at most 16 files). Nothing else in the model changed: pieces still count
  frames in one source. `JoinedSource` (pure, tested) reads the files as that source,
  bringing each to the edit's format as it is read (one channel fills both, two are
  mixed into one, another rate goes through a windowed-sinc filter narrowed to what the
  new rate can hold); nothing converted is stored. `JoinedPeaks` joins the outlines.
  `EditSound` (`:media:export`) holds the decoded files and opens that source;
  `PcmStore.openEdit` decodes and checks every file. In the view model adding is an edit
  like any other, and the sound for each set of files met is kept so that undo and redo
  across an added file find it. Measured by `SoundExportTest` (a mono sound at half the
  rate joined to a stereo one: right length, right pitch, both channels, the first
  sound exact).
- **A second sound under the first.** An edit can carry an `UnderTrack`: one more file
  (an `AudioPart`), the edit frame it starts at, its level (0 to 2), whether it repeats
  to the edit's end and whether its ends fade over half a second. It lies on the edit's
  clock: cutting the edit moves what is over it, not it, and it never makes the edit
  longer. `UnderMixer` (pure, tested) adds it to the pieces `AudioRenderer` put together,
  before tempo and the equalizer, and holds the sum at full scale. `EditOutput` takes
  the track's sound already at the edit's format (`OpenedSound.under`, read through
  `JoinedSource` like a joined file) and refuses to be made without it when the edit has
  a track. It is one track of one file: not a mixing desk. The waveform and Normalize
  do not see it. Measured by `SoundExportTest` (what is added to each channel from the
  track's start is the second sound at its level; before it nothing changes).
- An edit only fits the exact samples it was made from: opening and exporting check each
  file's sample rate, channel count and frame count and refuse one that has changed,
  by name when there are several.
- **A file that is not where it was can be chosen again.** When one file is why a
  project cannot be opened (moved, renamed, deleted, access lost, changed),
  `PcmStore.openEdit` says which (`EditSoundResult.Failed.part`) and the editor names
  it (`AudioSources.wanted`: name, kind, length) with a button that opens Android's
  chooser. `PcmStore.relink` decodes the chosen file and takes it only when it is
  exactly the sound the edit was made from (`AudioSources.misfit`, pure, tested:
  the same rate, channels and frames; otherwise the reason in words, by kind, by
  length, or by frames when the lengths would read the same).
  `AudioSources.relinked` (pure, tested) then names the new address everywhere the
  project named the old one (a file joined twice, the sound under the edit, the
  project's clip) and changes nothing else; the view model saves the project and
  opens it, and a project with several files gone asks for the next. Read access to
  the chosen document is kept as for any picked file. Failing to open, and a
  refused file, change nothing in the saved project; the files are only read.
  Measured by `SoundRelinkTest` (a moved file taken, three others refused, the
  export exact) and `MissingSoundTest` (the screen); the chooser itself and the
  view model's step after it are not reached by a test.
- **Markers.** An `AudioEdit` carries `markers` (`AudioMarker`: a frame of the edit and
  a name, which may be empty; at most 100, one to a frame, kept in order). `Markers`
  (pure, tested) holds the rules, and `AudioEditor` moves them in the edits that move
  sound: **a marker belongs to the sound that begins at it.** Cut that sound away and
  the marker goes; what lies after a cut moves up with its sound (a marker at the
  cut's end lands at the cut, one at the sound's very end stays the end); a paste,
  inserted silence or a duplicate moves those from the place on; reversing a part
  mirrors those strictly inside it; silence, loudness and fades leave them. They
  are part of the edit, so Undo takes a marker's adding, naming and removing back
  like any change, and they are saved in the project file (`markers` inside
  `audioEdit`: an optional field, no new format number; repaired on load). The
  editor's Markers row (`EditorMarkers.kt`) puts one at the playhead (refused with
  the reason where one already is), steps the playhead to the one before or after,
  and lists each with Rename and Remove; a press on one moves the playhead there.
  The waveform draws each as a line with a small flag. Markers are in edit frames,
  like cuts: tempo does not move them. **They are not in an exported file** (no
  cue points or chapters are written). Measured by `SoundMarkersTest`.
- Export of an audio edit goes through the same queue as video (§16); `ExportCoordinator`
  picks `AudioEditExporter` when `project.audioEdit` is set.
- Not built: more than the one sound under an edit (a mixing desk of tracks), cutting or
  moving that sound except by its start, lowering it by itself where the voice speaks,
  adding a file anywhere but at the end, removing a file from a
  project, effects other than the equalizer (compression, reverb, noise removal), an equalizer or a speed for one part only, long crossfades,
  OGG output. A speed for a part of the sound would need
  the segment model extended; the whole-sound speed deliberately did not touch it.
- `CancellationException` is an `IllegalStateException`. Any `catch (IllegalStateException)`
  around suspending MediaCodec work must rethrow cancellation first (see `PcmStore`).

## 13. Video editing architecture

- A Video Editor project is a `Project` of kind VIDEO with no `audioEdit`: its `clips` in
  order are the timeline. There is **one track**; a join is a straight cut. Every change is
  a `ProjectEditor` or `Timeline` function (pure, tested) that returns a new project;
  `VideoEditorViewModel.edit` pushes it on `EditHistory`, autosaves and reloads the preview.
  The name and the export settings (including the picture shape) are changed outside undo.
- Timeline times are milliseconds from the start of the first clip. `Timeline` converts
  between them and a place in a clip; `TimelineLayout` converts between them and distance
  on screen, block by block, because a short clip is drawn wider than its length.
  `TimelineLayout.inView` says which blocks are on screen or within a screen's width of
  it: `TimelineStrip` draws only those, with the width of the rest kept as space, so
  the row's length, the playhead's place and the scrolling are as if all were drawn. A
  block's length label is left out where the block is too narrow for it. Under the
  picture the controls scroll when they would leave the picture less than 96 dp.
- Preview: `ProjectPreview` (`@Singleton`, `:media:export`) plays **the same description
  of the clips as the export**: `ProjectComposition` builds each clip (cut, speed, gain,
  crop, flips, turn, fit) for both, and the preview hands the sequence to Media3's
  `CompositionPlayer` (public behind `@ExperimentalApi` in 1.11.2; lint's opt-in check is
  off in these modules). What is seen and heard in the editor is therefore what the
  export will make. Differences, all deliberate: the preview ignores the export's file
  choices (sound only, no sound, size, codec), and draws into `ExportPlan.previewFrame`
  (the export's shape, long side at most 1280). The player does not report a picture
  size, so the screen lays the `SurfaceView` out at `PreviewState.frame`; bars are drawn
  by the player inside it. Positions are timeline times. Every `EditedMediaItem` for the
  player needs `setDurationUs` (the source's length). Any change to the clips or the
  frame reloads the composition, paused, at the same time; `clearVideoSurfaceView` must be
  given the very view that was set (the player throws otherwise). It is created when a
  project is shown and released when the editor closes.
- **The preview player is replaced when it fails by itself** (`ProjectPreview.replace`).
  `CompositionPlayer` has been seen to fail in three ways on emulators after a project
  was loaded again following several edits, never on the same test twice running:
  nothing at all after Play (Android 10, twice), `ERROR_CODE_TIMEOUT` (Android 10: one
  of its inner players did not let go of the picture or did not end in the time the
  library allows, 2 s and 0.5 s) and `ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED`
  (Android 11). After either error it did not play again when asked to. So: an error
  that is not about a file or its format puts a new player in the old one's place, at
  the same project and place, at most twice running before the error is shown (with
  the library's own reason); Play after an error always starts a new player; and a
  player that has not begun six seconds after Play is replaced once
  (`watchTheStart`), the screen saying so if that does not help. The cause inside the
  library is not known; these are remedies.
- Export: `ExportEngine` gives every clip of a joined project (or of one with a chosen
  shape) `Presentation.createForWidthAndHeight(canvas, LAYOUT_SCALE_TO_FIT)`. One clip is
  handed to Transformer by itself (`start(EditedMediaItem, path)`): its own tracks decide
  what the file holds. **Every export encodes picture and sound anew, also where
  nothing was changed:** a bit rate is always asked for, and that alone makes
  Transformer encode (read in Media3 1.11.2: `DefaultEncoderFactory.audioNeedsEncoding`,
  `videoNeedsEncoding`). Until 2027-01-01 comments and documents said an untouched clip
  is copied without re-encoding; that was never measured and the source says
  otherwise. The sound is followed by silence for the encoder's sake (§12). Several clips
  are an `EditedMediaItemSequence` whose track types are stated (sound and picture, or one
  of them), which is what makes a muted clip or a file without sound into silence; a
  muted clip in a sound-only export is a gap; HDR is tone-mapped to SDR when joining (API
  29+). An `ExportOutcome.Failed` carries `technical` (the library's error name, message
  and the codec's own error) beside the user's message; it is for tests and diagnosis and
  is not shown, stored or logged.
- Export settings are edited in export setup, which opens above the editor on the same
  project file. `DrifterRoot` hands the project back (`VideoEditorViewModel.adopt`) when
  export setup is left, so the editor's next save does not undo what was changed there.
- Source files: `VideoSources` reads name, length and picture size, checks that files can
  still be read (a missing one is outlined and can be replaced), and makes timeline stills
  (two at a time, 12 MB cache). Picked files are kept by persistable read permission.
- The editor's view model keeps the open project's id in `SavedStateHandle`, so the project
  is reopened after process death.
- **Clip tools (stage C1).** A `Clip` carries volume, sound fades, speed, quarter turns,
  flips and a crop; `ProjectEditor` sets each within its range (`sanitize` repairs a clip
  on every edit and on load). The picture's order is fixed in `ClipLook`: crop (of the
  picture as it is in the file), then flips, then the turn. The screen speaks of the
  picture **as seen**: `flipAsSeen`, `setCropAsSeen` / `ClipLook.cropAsSeen` translate.
  `ProjectComposition` applies them: `Crop` (`ClipLook.cropEdges`), one
  `ScaleAndRotateTransformation` (scale −1 for a flip, `ClipLook.counterClockwiseDegrees`),
  then the fit into the canvas (`ExportPlan.canvas` is the shown size and exists also for
  a single clip whose look is changed); `setSpeed(ConstantSpeed)` (picture and sound are
  re-timed; pitch follows speed); `ClipGainProcessor` for volume and fades. A clip's audio
  processors get sound that is already cut, 16-bit and at the clip's speed, so samples
  counted there are timeline time from the clip's start. Media3's own `GainProcessor` is
  not used: above a gain of one it wraps samples round. Measured by `ClipToolsExportTest`.
  `Clip.durationMs` is the length on the timeline (speed applied); `sourceSpanMs` is how
  much of the file is used.
- **Transitions.** A clip carries `transitionAfter` (`Transition`: cut, fade through
  black, fade through white; 0.2 to 4 s): how the picture gets from it to the next clip,
  or, after the last clip, how the project ends. It belongs to the clip and moves with
  it; a split leaves a cut at the new join. `Transitions.pictureFades` (pure, tested)
  turns them into a fade at each clip's start and end (half the length on either side of
  a join, the whole length at the project's end, never more than half of a clip), and
  `PictureFade.shadeAt` gives the shade at a moment. `PictureFadeEffect` (a Media3
  `RgbMatrix`, added after the fit so the bars go with the picture) draws it. **An
  effect's frame time is the time in the whole project**, in Transformer and in the
  player alike, so an effect that follows a clip's own time takes the clip's start
  (`Timeline.starts`) off first. Only the picture fades; sound fades are the clip's own.
  Measured by `TransitionExportTest`. A crossfade, slide, wipe or anything else in which
  two clips are seen at once needs two overlapping sequences and is not built.
- **Text.** A clip carries `texts` (`ClipText`: words, from and to counted from the
  clip's start on the timeline, the place of its middle and a line's height as fractions
  of the frame, a colour; at most eight a clip, 200 characters each). A text belongs to
  its clip: it moves and goes with it, keeps to the same picture when the clip's start is
  trimmed, keeps to the same part of the clip when its speed changes, and at a split goes
  to the piece it starts in and ends at the cut (`ProjectEditor`, tested). It cannot span
  a join. `ClipTextOverlay` (a Media3 `BitmapOverlay` in an `OverlayEffect`, added last,
  so a transition does not fade it) draws the words once at the size the frame turns out
  to have (`configure`) and is transparent outside its time. Measured by
  `ClipTextExportTest`. The words are the user's: drawn and saved in the project, never
  logged.
- The controls (`ClipToolPanels`, `ClipTextPanel`): one panel at a time below the timeline (`ClipPanel`:
  trim, speed, sound, picture, transition, text), closed by Done or Back. Words are typed
  into a field and set with a button, so a sentence is one undo step. A slider there follows the finger
  and makes its edit when let go, so one drag is one undo step. The selected clip's line
  under the panel says in words what has been done to it (`ClipLook.summary`). **A new
  tool goes into the rules, the composition and a measuring test before it gets a control.**
- **One picture at a time.** Under the transport, two buttons and between them the
  playhead's place to the hundredth of a second (`FrameStepRow`). `TimelineFrames`
  (pure, tested) says where a step goes: the pictures are those of the clips' own
  files, so a frame of a clip at twice the speed lasts half as long on the timeline,
  a clip that begins inside a frame begins with the rest of it, at a join the next
  picture is the next clip's first, and the steps stop at the project's first and
  last picture; for one plain clip it is `FrameStep`'s rule place for place. A
  file's frame rate is what the file states (`VideoSources.frameRate`,
  `MediaExtractor`, read once a file when the project is shown or changed; thirty a
  second for a file that does not say or has not been read yet).
  `VideoEditorViewModel.stepFrame` pauses (`ProjectPreview.pauseHere`, which asks
  the player where it is when it was playing) and seeks; seeks are exact.
  **While the preview stands still the playhead is where it was put**
  (`ProjectPreview.put`): the player's own report can be of a seek before the last
  one, which would take a second quick step from the wrong picture. Measured by
  `EditorFrameStepTest` (the playhead's place after each step, across a join and
  back); which picture is on screen is not looked at by a test.
- Not built: more tracks, images, picture overlays, effects, transitions that overlap two clips, colour,
  fonts and animated text, text across a join, placing a text by dragging it,
  stabilisation, keyframes, proxies, keeping the pitch at another speed, crop handles on
  the picture. More tracks need the `Project` model extended: `clips` is one
  sequence.

## 14. Recording architecture

- Voice: `VoiceRecorder` (`@Singleton`) reads `AudioRecord` on its own thread and appends
  16-bit samples to a WAV file in `filesDir/recordings`, whose header already states the
  format. Stop rewrites the header with the true length, optionally encodes to M4A, saves
  to Music/Drifter through `MediaOutput`, then deletes the private copy. A file left behind
  by a kill is repaired from its length and saved at the next start (`recoverAfterRestart`).
- `RecorderService` (foreground, type microphone, not exported) exists only to keep the
  microphone while Drifter is in the background; it stops when the recorder is idle.
- The microphone permission is asked for when Record is pressed.
- `RecordingSaver` (`:media:export`) is the one way a recording reaches the user: a WAV to
  Music/Drifter (as it is or encoded to M4A), an MP4 to Movies/Drifter, through
  `MediaOutput`; before Android 10 to Drifter's own folder on shared storage. The private
  copy is deleted only after that succeeded.
- Screen: `ScreenRecorder` (`@Singleton`, `:media:capture`) holds the state and drives
  `MediaProjection` → `VirtualDisplay` → `MediaRecorder` (surface source, H.264, optional
  microphone as AAC). The order Android demands: the screen launches the system consent
  dialog; with its result `ScreenRecorder.start` starts `ScreenRecorderService`; the service
  calls `startForeground` (type `mediaProjection`, plus `microphone` when used) and only
  then `ScreenRecorder.begin`, which obtains the projection, registers its callback and
  creates the display. The consent result is kept in memory, never in an intent extra.
  Countdown, pause, resume and the clock (`RecordingClock`, pure) are in `ScreenRecorder`;
  the notification's Stop and the projection's own `onStop` both end in `stop()`.
- Camera: CameraX in `CameraRecorderViewModel` (`:feature:capture`): `Preview` +
  `VideoCapture<Recorder>` bound to the activity's lifecycle while the screen shows, so no
  service and no camera foreground-service permission. Leaving the screen or the app ends
  the recording, which CameraX still finalises into a playable file.
- Video recordings are written to `filesDir/captures`. An MP4 cut short by a kill has no
  index and cannot be repaired: `RecordingSaver.clearLeftovers` removes such files at start
  and the recorder screen reports the count.
- Text-to-speech: `SpeechMaker` (`@Singleton`, `:media:capture`) wraps Android's
  `TextToSpeech`, connected while its screen is open. `SpeechVoices` (pure) offers only
  voices that need no network and are installed; an online voice is never selected, so
  text does not leave the phone through Drifter's doing. `SpeechText` (pure) cuts the text
  into pieces; for a file each piece is synthesised to `cacheDir/tts`, then the pieces,
  the paragraph pauses and the loudness are combined into one WAV and saved through
  `RecordingSaver`. The manifest's `<queries>` entry for `TTS_SERVICE` is what lets Android
  11+ show Drifter the installed engines.
- Not built: internal (app) sound capture, floating controls, touch marks, following
  rotation while screen recording; frame rate, bitrate and stabilisation for the camera.

## 15. Rendering architecture

Compose draws everything; there is no custom GPU rendering. The one frame-by-frame
renderer is the music visualizer:

- **Analysis** (`AudioAnalyzer`, pure, tested): 1024-sample windows of the played sound →
  Hann window → FFT → 48 bands, equal steps in pitch from 40 Hz to 16 kHz, on a decibel
  scale tilted 3 dB per octave; plus loudness, peak, bass/mid/treble, a transient figure
  and a 128-point waveform. Frames go into a ring of preallocated `AnalysisFrame`s; the
  writer publishes a volatile sequence number last, the reader copies and checks it, so
  neither thread waits.
- **Timing.** Sound reaches the player in bursts, well before it is heard. Each frame is
  stamped with when it is heard, counted from the samples (and the playback speed) from an
  anchor: start or seek → heard at once; pause → behind what was queued. ExoPlayer also
  flushes processors where nothing is discarded (gapless track change, speed change; checked
  in `DefaultAudioSink` 1.8.0): after a `reset` the analyser waits 200 ms to see whether a
  refill burst follows (a seek) and otherwise carries the queue length over. The reader asks
  for the frame at "now minus the Timing setting", which stands for the output latency
  Drifter cannot know. Both sides use `System.nanoTime` (Compose's frame time is the same
  clock).
- **Drawing** (`:feature:visualizer`): `rememberMusicVisualizer` runs one `withFrameNanos`
  loop while a visualizer is shown, music plays (or the picture is still settling) and the
  lifecycle is started. It reads the frame, steps `VisualizerSmoother` (pure, tested) and
  bumps a frame counter. `VisualizerSurface` and the artwork's `graphicsLayer` read that
  counter in the draw phase, so a frame redraws without recomposition. Styles are plain
  `DrawScope` functions (`drawVisualizer`); adding one is an enum entry and a function.
- **The moving styles** (particles, rotating vinyl, light waves) are drawn from two
  clocks `MusicVisualizer` keeps: one that runs faster the louder the sound is, and a
  record's, which runs up to speed with sound and slows to a stop without it. Where
  everything is at a clock's reading is `VisualizerMotion` (pure, tested), which
  remembers nothing: no particle objects, nothing allocated per frame. Cybernetic is
  the spectrum drawn both ways from a middle line. All twelve styles of the
  specification exist. `VisualizerDrawingTest` (the module's own instrumentation
  tests) draws each into a picture of its own from made-up figures.
- **Resting.** No acquire → no analysis. Style is OFF when animations are off, reduced
  motion is on, the performance plan says so (§19), or the format cannot be read (not
  16-bit mono or stereo). At half rate the loop skips every second screen frame.
- **Theme ambience.** Six themes ask for a background of their own (`ThemeSpec.ambience`:
  scan lines for Cybernetic, aurora, water for Oceanic, embers, stars for Celestial,
  grain for Retro Vinyl). Where every ember, star, band, ripple and speck is at a
  clock's reading is `AmbienceMotion` (pure, `:core:common`, tested), which remembers
  nothing. `drawAmbience` (`:core:designsystem`) draws a kind in the theme's own
  colours, **all of it into one layer laid on at `AmbienceMotion.MAX_OPACITY` (0.16)**,
  so no overlap of marks covers the background by more; `tools/check-contrast.py`
  checks primary text (7), secondary text (4.5) and the accent (3) over each such
  theme's background mixed that far towards every colour a mark may have. A new kind
  or a higher figure must keep that script green. `AmbienceLayer` is the first thing
  in `DrifterRoot`'s box, behind the modes, which are see-through; every overlay is
  opaque, so it is never over a video or the camera's picture. Its frame clock runs
  only while it may move: it **stands still** (drawn, no frames asked for) when
  animations are off, reduced motion is on, the performance plan rests decoration
  (§19; at half rate it redraws every second frame) or an overlay is open, and it is
  **not drawn** in high contrast or with Settings' "Theme ambience" off (on by
  default: it is part of those themes, faint by rule, and rests by itself). On the
  emulators animations are off, so the app's own layer stands still there; that it
  moves is tested on the drawing (`AmbienceDrawingTest`).
- **A background picture.** Settings → Appearance → Background picture: the user
  chooses a picture in Android's own chooser; Drifter keeps read access to that one
  document and stores its address (`UserPreferences.backgroundPicture`), and gives the
  access back when the picture is removed or replaced. The picture is only read,
  never copied or changed. `loadBackdrop` (`:core:designsystem`, through Coil, so the
  right way up) reads it no larger than a screen needs (long side at most 1600) and
  takes the colours of a copy 256 across. **The shade:** `BackdropShade.needed` (pure,
  tested on all twelve themes' colours) is the smallest share of the theme's
  background colour over the picture, in hundredths and one more for the screen's own
  rounding, from which on primary and secondary text keep 4.5 and the accent 3 over
  **every** sample; the picture's worst part decides for the whole of it, so a white
  picture under a dark theme is covered by about four fifths and a dark one not at
  all. Colours that fail on the plain background get all of it (the picture is not
  shown). `BackdropLayer` draws the picture's middle cropped to fill
  (`BackdropCrop`, pure, tested), then the shade, where the ambience is drawn and **in
  its place** (the two together would be more than the words were checked against);
  it is hidden until the shade is known and again whenever the theme's colours change
  (the Adaptive Artwork accent changes with the track). Not drawn in high contrast.
  A picture that can no longer be read draws nothing and Settings says so
  (`backdropName` asks the same question the loader does). What the rule does not
  see: a detail finer than a 256th of the picture's width, and colours the screen
  makes between two neighbouring points when it scales the picture. Text on cards
  and bars is not affected: they are not see-through.
- **The visualizer with the screen to itself.** A button on Now Playing puts
  `FullScreenVisualizer` (`:feature:visualizer`) **in the place of** Now Playing's own
  content, not over it, so nothing under it can be pressed or read out; its own
  button or Back (a `BackHandler` in Now Playing, which is asked before the root's)
  brings Now Playing back. It draws the style in use with the same `VisualizerSurface`
  and the same frame loop over everything between that button and the name of what
  plays; the round styles go round a middle space (`FULL_SCREEN_INSET` of the shorter
  side). Where no style is in use it says why in the picture's place
  (`MusicVisualizer.resting`: none chosen, the performance plan, animations off,
  reduced motion, a format that cannot be read; Pulsing artwork has no picture of
  its own and says so). It does not keep the screen on and hides no system bars.
- **A text size of Drifter's own.** `TextSize` (pure, tested): 85, 100, 115 or 130 %
  laid on the phone's font size; together never past twice the normal size (what
  Android itself offers and what the large-text tests cover), never below 0.7 by
  Drifter's doing, and at 100 % exactly the phone's. `DrifterTheme` applies it once,
  through `LocalDensity`'s font scale, so everything given in sp inside the theme
  follows, dialogs and sheets included. Not reached: widgets, notifications and the
  widget's settings screen, which keep the phone's size.
- **Saved looks.** A look (`Look`, `:core:common`) is what makes up how Drifter looks:
  theme, chosen accent, corners, ambience on or off, text size and the background
  picture's address. `SavedLooks` (pure, tested) holds the rules: names tidied, and
  refused with a reason when empty or taken; at most twelve; which saved look is
  exactly the look in use; the list as text (`MiniJson`; what cannot be read is
  dropped or falls back, nothing fails). They are one string in DataStore
  (`UserPreferences.savedLooks`, no database change); taking one up is **one write**
  (`UserPreferencesRepository.applyLook`), so half a look is never shown. **A look
  refers to its picture and copies nothing**, so Drifter's read access to a picture
  is given back only when neither the background nor any saved look refers to it
  (`SavedLooks.mayGiveBack`; every place that lets go of a picture asks it:
  `SettingsViewModel.giveBackIfUnused`). A look whose picture can no longer be read
  is taken up all the same, and the Background picture row says the picture cannot
  be read. **The look Drifter came with is gone back to in one step** (a button
  under the saved looks, offered while the look in use is not that one; it asks
  first): `SettingsViewModel.restoreFirstLook` takes up `UserPreferences().look`,
  the look of settings nobody has changed, in the same one write, and gives a
  background picture's access back by the same rule. Saved looks are kept.
  Measured by `SettingsTest` on every emulator.
  Settings → Appearance → Saved looks. **A new part of the look (a new
  appearance setting) belongs in `Look`, `applyLook`, the codec and `UserPreferences.look`.**
- Not built: a font of Drifter's own, a visualizer
  timing per sound output. The
  Particles style draws 64 dots; many more would be the first reason to leave Compose
  `Canvas` for a shader or a `SurfaceView`.

## 16. Projects and the export pipeline

- A `Project` (pure, `:core:common`) is an ordered list of `Clip`s, each a reference to a
  source URI plus the part used, and the export settings. Every edit is a function in
  `ProjectEditor` that returns a new project; `EditHistory` gives undo and redo. Editing
  never opens, copies or writes a source file.
- `ProjectCodec` writes a project as JSON with a `format` number (`MiniJson`, also pure).
  Unknown fields are ignored, unknown values fall back, a higher format is refused, and
  out-of-range clip times are repaired on load. **Bump `FORMAT` and keep reading the old
  one whenever the meaning of a field changes.**
- `ProjectStore` keeps one file per project in `filesDir/projects`: written to a temporary
  file, synced, then swapped in, with the previous good save kept as `.bak` and used when
  the newest is damaged. `autosave` debounces 800 ms; `flush` before anything depends on
  the file. A sound project's cover picture is a file of its own beside it (§12).
  Deleting a project deletes those files only.
- **A saved project is listed with a small picture** (the two editors' homes and
  Exports). `ProjectPictures.of` (pure, tested) says what it is taken from: for a
  video project its first clip's file, half a second into the part used (the middle
  of a shorter one); for a sound project the cover of its first file, when that is a
  song of the phone's library (its picture address, §3); otherwise nothing, and the
  project's sign is drawn as before. `ProjectThumbnail` (`:core:designsystem`) draws
  it, fitted; `projectStill` reads the still small from the file itself (the frame
  nearest the moment that a decoder can start from, two files open at a time, a
  2 MB cache in memory). **Nothing is kept in the project or beside it and nothing
  is written**: a source that has gone gives no picture and the sign stands in. The
  still is the file's picture: a clip's turn, flip and crop are not in it.
- **An export is started from the view model's scope** (`ExportSetupViewModel.export`,
  `AudioEditorViewModel.export`, each with a callback for the screen), never from a
  screen's `rememberCoroutineScope`: before it is queued the project is saved, which
  can take most of a second, and a screen's scope ends when the screen is left. If
  Android refuses the service (`ExportRepository.startService`: from Android 12 an app
  out of sight for more than a few seconds may not start one) the export is marked
  interrupted with the reason instead of left waiting.
- Exporting: `ExportRepository.enqueue` stores the request (the project as JSON, the file
  name, an optional destination document) as a `QUEUED` row in the `exports` table and
  starts `ExportService`. The service (foreground; `mediaProcessing` on Android 15+,
  `dataSync` before; wake lock; not exported) calls `ExportCoordinator.runQueue`, which
  runs rows oldest first: free-space check → `ExportEngine` (Media3 Transformer, on the
  main thread, progress polled twice a second) writes to `cacheDir/export-tmp` →
  `MediaOutput` copies it into a new MediaStore entry (`Movies/Drifter`, `Music/Drifter`,
  pending until complete) or into the document the user created → the row becomes `DONE`,
  `FAILED`, `CANCELLED` or `INTERRUPTED`. Between the engine and the copy, `ExportCheck`
  opens the working file with `MediaExtractor`: an empty file, one that will not open, or
  one without the picture or sound asked for fails the export instead of being saved.
- **Time left.** A running export says how long it still has: on its row of the
  Exports screen ("Exporting, 42%, about 3 minutes left") and in its notification.
  `ExportEta` (pure, tested) works it out from the figures the engines report and a
  clock that only runs forward: the rest at the pace kept since the first figure,
  an average over the whole export so far. **Nothing is said before there is enough
  to go by** (five seconds of figures and two points gained), nothing while the
  finished file is being saved, and an export that stands still is given more time,
  never less. It is said in minutes ("less than a minute left", "about 3 minutes
  left", from an hour on to the nearest five minutes), so the words change far less
  often than the figure. `ExportCoordinator` keeps the pace of the running export
  (`ExportProgress.leftMs`); nothing is stored, and an export run again starts its
  count again. A running export whose figures
  have reached the end and which has not ended says "Finishing the file" ("Finishing"
  in the notification) and its bars keep moving: the figures are the reading side's
  (how much of the clips has been decoded), and the file is closed after that.
  Measured by `ExportEstimateTest` on a real export: every estimate given is set against how long the figures really took to reach the end, and each must be within three times of it, two seconds either way. In the run of 2026-12-31 (the nine emulators that write a report) the export's figures took 6 to 10 s on seven, 17 s on Android 10 and 19 s on Android 11, and what was said was within half a second of the truth wherever it was said (half way on the two slow ones: 9.1 s for 9.0 and 9.5 s for 10.0; at nine tenths everywhere within 0.4 s).
  That the row and the notification show it is not reached by a test (exports on
  the emulators through the screen are over in seconds); their words are
  `ExportEta.line` and `ExportEta.brief`, which are.
- A project of several clips, or one with a chosen picture shape, is exported in one
  picture size, `ExportPlan.canvas` (pure, tested): the first clip's shape or the chosen
  one, as large as the largest clip or the smaller size chosen, even sides, long side at
  most 3840.
- `ExportService` calls the platform's `startForeground` itself on Android 15+:
  `ServiceCompat.startForeground` masks the type to those Android 14 knew, which drops
  `mediaProcessing`, and a start without a type is refused. (Found by the emulator tests on
  Android 15 and 16, where no export ever started.) **Do not pass a type newer than
  Android 14 through `ServiceCompat`.** A refused start marks the waiting exports
  `INTERRUPTED` with the reason (`ExportCoordinator.abandonQueue`); nothing waits silently.
- On Android 10 `MediaOutput` asks for a scan of the file it published, so that its length
  is listed; Android 11+ scan on publishing.
- An export never overwrites: MediaStore picks a free name, and a chosen document is one
  the system picker created for this export. Nothing draws on the picture.
- Cancel cancels the engine's coroutine, which calls `Transformer.cancel()`; the partial
  file is deleted. On app start, rows still `QUEUED`/`RUNNING` from before are marked
  `INTERRUPTED` (`recoverAfterRestart`) and can be run again from their stored request.
- The exact Transformer API for 1.8.0 was checked against the library's source at that tag
  (cloned to a scratch directory) before writing `ExportEngine`. Do the same before using
  any Media3 API not already in the code: guessing costs a CI round trip.

## 17. Widget architecture

- One widget, `DrifterWidget` (Glance, `SizeMode.Responsive`), with five layouts chosen
  from `LocalSize`: 2 × 1, 4 × 1, 2 × 2, 4 × 2, 4 × 4. Adding a size means adding a layout
  here, not a second provider.
- **What it shows** comes from `NowPlayingStore`: `PlaybackService` publishes a
  `NowPlayingSnapshot` on every player event and every 10 s while playing; the store keeps
  it in memory and saves it to DataStore, so a widget drawn in a fresh process (after a
  restart, or with the app closed) shows the last track, paused.
- **What its buttons do** goes through `PlayerConnection`, the same media controller the
  screens use, from Glance `ActionCallback`s. `withPlayer` waits for the connection and for
  the service's saved queue before acting. Media3's `MediaButtonReceiver` is declared only
  for headset/car "play" resumption: on Android 8+ it drops every key except play, so it
  must not be used for widget buttons.
- `WidgetUpdater` (started in `DrifterApplication.onCreate`) redraws all widgets when the
  snapshot, the app theme or the favourites change. No polling, no alarms,
  `updatePeriodMillis` is 0.
- Settings are per widget instance, in that instance's Glance preferences state
  (`WidgetSettings.from` / `writeTo`). `WidgetConfigActivity` edits them; nothing is applied
  until Save, whose two steps (keeping the settings, drawing the widget again) finish
  also when the screen is closed at that moment (`NonCancellable`).
- Widgets are created by the system, not Hilt: dependencies come from `WidgetEntryPoint`.
- **Round corners before Android 12.** Android rounds a widget's corners itself only
  from Android 12 (Glance's `cornerRadius` does nothing before). On Android 8 to 11
  `WidgetFrame` therefore gives the widget no background colour: it lays a picture of
  the rounded shape, in the widget's own colour and opacity, under everything else
  and stretches it to the widget (`roundedPlate`); the filled Play button's disc is
  drawn the same way. `WidgetPlate` (pure, tested) says how large and how round: as
  fine as the screen up to two points a dp, the longer side 400 points at most (a
  widget's pictures are sent to the launcher whole at every update), the corners
  never more than half the shorter side. A tinted shape drawable was not used: before
  Android 12 a tint through a widget's views mixes a see-through colour with the
  shape's own instead of showing through. Measured by `WidgetCornersTest` in a widget host on every emulator: the background is solid to the middle of every edge and nothing is drawn in the four corners. Not seen on a real launcher.
- Artwork is decoded on IO at no more than 360 px and shaped in software; it is fitted,
  never cropped, except that the circle shape shows the centred square.
- Android Auto: `LibraryBrowser` serves the browse tree (ids in `BrowseIds`); when Auto asks
  to play one track, `onSetMediaItems` queues the list that track was browsed from.

## 18. Storage management

- Read access only, through MediaStore (`READ_MEDIA_AUDIO` and `READ_MEDIA_VIDEO`, or
  `READ_EXTERNAL_STORAGE` up to Android 12), each asked for by the mode that needs it. No
  broad storage permission. From Android 14 the video request also names
  `READ_MEDIA_VISUAL_USER_SELECTED`, so the user may give only chosen videos:
  `MediaAccess` (pure, tested) turns what was granted into ALL, SELECTED or NONE;
  `VideoRepository.access()` reads it; with SELECTED the Video tab lists those videos
  under a note with a Change button, which asks again and so shows Android's chooser.
  Read the result back from Android after asking: with a selection, "all videos" comes
  back refused.
- A subtitle file is opened through the system picker; Drifter keeps read access to that
  one document (persistable URI permission) so it can be reopened with the video. A
  background picture is kept the same way, and that access is given back when the
  picture is removed or replaced (§15).
- Writing: only new files, from an export, a recording or a picture saved from a video
  (Pictures/Drifter). Either a new MediaStore entry in
  `Movies/Drifter` or `Music/Drifter` (Android 10+, no permission needed), or a document
  the user created with the system picker. No write-storage permission is requested.
- Private storage: `filesDir/projects` (project files, and a sound project's cover beside its file), `filesDir/recordings` (a voice
  recording in progress), `filesDir/captures` (a screen or camera recording in progress),
  `cacheDir/export-tmp` (the export being written), `cacheDir/pcm` (sounds decoded for
  editing) and `cacheDir/tts` (speech being made, removed when done). `export-tmp` and
  `pcm` are "working files" on the Exports screen and can be removed there.
- Media files are never copied; a `Track` carries the content URI of the original. The
  one thing kept that was made from a file of the user's is a sound project's cover: a
  small JPEG of the picture chosen (§12).
- Playlist import/export uses the Storage Access Framework, so no extra permission.
- System backup and device transfer are switched off: rows are keyed by this device's
  MediaStore ids. A portable backup is a later feature.

## 19. Performance requirements

Targets are in spec §16. **None has been measured**: there has been no phone, profiler or
benchmark, and the emulator the tests run on says nothing about speed. What exists is
design, and a source audit (phase 13).

- **Performance modes** (Settings → Performance): Automatic, Battery saver, Balanced, High
  performance. `PerformancePolicy.plan(mode, DeviceLoad)` (pure, tested) turns the mode,
  the phone's battery saver, Android's thermal status (Android 10+) and "an export or
  recording is running" into a `PerformancePlan`: whether the visualizer is drawn every
  frame, every second frame or not at all, and whether the interface drops movement.
  `PerformanceMonitor` (`:core:datastore`) listens for the inputs only while something
  collects its `plan`; `HeavyWorkWatcher` (`:app`) tells it about exports and recordings.
  The modes govern **decoration only**. They do not change codecs, bitrates, preview
  quality or thread counts; say so if asked, and extend `PerformancePlan` when they do.
- Design choices made for the targets: incremental scan (only changed rows are written),
  position updates isolated to the components that show them, list keys and content types
  on every lazy list, queue writes conflated, visualizers that analyse only while shown and
  redraw without recomposing, artwork and video stills decoded at the size shown and held
  in byte-bounded caches, decoding and file work on `Dispatchers.IO`.
- Known and left: Media3 Transformer must be driven from the main thread (its encoding is
  not on it); before Android 8.1/10 a video still is decoded at full size and then scaled.

## 20. Security requirements

- **No `INTERNET` permission, in any manifest and in the merged one.** Two checks keep it
  so: `tools/static-check.py` (our manifests; also fails on any log call, network class or
  web view in our code) and `tools/check-manifest.py` (the merged debug and release
  manifests in CI: fails on a forbidden permission, and on any permission or exported
  component not listed in the script with its reason).
- **Permissions that libraries add.** WorkManager, which Glance widgets use, declares
  `ACCESS_NETWORK_STATE` and `RECEIVE_BOOT_COMPLETED`. The app's manifest removes both
  (`tools:node="remove"`) and `tools/check-manifest.py` forbids them. This is safe for the
  WorkManager in the build, 2.7.1 (each CI run's log names the version under "WORKMANAGER
  VERSION"): it only uses the first for work with a network constraint, which Glance does
  not schedule, and the second to reschedule work after a restart, which widgets do not
  need because the launcher asks for a redraw. The widget tests pass without them on every
  emulator. **Check again when Glance or WorkManager is upgraded**: a version that asks
  `JobScheduler` to persist jobs without checking for the boot permission would crash, and
  the widget tests are what would show it.
- Exported components, each because the system must reach it: the launcher activity; the
  media service (controller allow-list in `onConnect`); Media3's media-button receiver; the
  widget provider and the widget settings activity. Libraries add three that only the
  system can call (they require `BIND_JOB_SERVICE`, `BIND_REMOTEVIEWS` or `DUMP`), and
  Media3 1.11 adds `BluetoothValidationActivity`, which Android 16 and 17's Bluetooth looks
  for before offering an app's media to a car; it requires `BLUETOOTH_PRIVILEGED`, which
  only apps built into the system hold, and ends at once. The
  export, recorder and screen recorder services are not exported. Compose's preview
  activity (exported, debug builds only) was removed with its unused dependency.
- Permissions beyond reading media: foreground service (playback; data sync / media
  processing for exports; microphone for recording; media projection for the screen
  recorder), wake lock, notifications (asked when the first export or screen recording
  starts; both run without it), the microphone (asked when a recording with sound is
  started) and the camera (asked when the video recorder is opened).
- The screen is captured only after the user agrees in Android's own dialog, every time,
  and only while the foreground service's notification is showing. Protected windows are
  left black by Android. Captures, camera recordings and speech stay on the phone.
- The app can see one kind of other app: installed speech engines (`<queries>` for
  `TTS_SERVICE`). Text is given only to an engine voice that works without a network.
- Every `PendingIntent` Drifter creates is immutable. The picture-in-picture button's
  broadcast is limited to this package and received by a receiver that is not exported;
  the battery-saver receiver is not exported either. Widget buttons use Glance's own
  pending intents, which name this app's components. There is no `FileProvider` and no URI
  permission is granted to other apps; Drifter only takes read permission it was given.
- **Nothing is logged.** There is no `Log`, `println` or `printStackTrace` in the code, so
  no file path, lyric, subtitle or text typed for speech reaches the system log. Media3's
  own logging (which names a file that will not play, and with `CompositionPlayer` much
  else) is switched off in `DrifterApplication.onCreate` (`Log.setLogLevel(LOG_LEVEL_OFF)`).
  Other libraries and Android itself still log what they log.
- SQL parameters always bound; `LIKE` input escaped.
- Files Drifter parses are size-capped before they are read and parsed leniently: playlists
  and subtitles 4 MB, lyrics 1 MB, project files 8 MB, JSON nesting 64 levels. A file that
  cannot be read is reported, never guessed at. Media files themselves are parsed by
  Android's and Media3's extractors; a failure there is caught and shown.
- Release build is minified; CI builds it (unsigned) on every push, so a missing keep rule
  fails the build, and every emulator job installs it (signed with the machine's throwaway
  debug key, for that only) and walks through it from outside (`tools/minified-walk.py`,
  §22). Beyond that walk the minified app is untested: no editing, no export, no
  recording, no widget. There is no release signing key; none may be committed.

## 21. Accessibility requirements

Spoken descriptions on all controls; state is never shown by colour alone (shuffle and
repeat announce their state, repeat-one changes glyph, the playing queue row is labelled,
a chosen swatch carries a tick); gestures always have a button or accessibility-action
alternative (the waveform and the timeline say so and are operated by labelled sliders and
buttons); every slider has a spoken name; rows that act as buttons say so (`Role.Button`).
Text contrast of every theme is checked by `tools/check-contrast.py` (AA or better; for the
six themes with an ambience also over it at its strongest, §15), and
an accent colour the user chooses is passed through `AccentColors.derive` (pure, tested for
every hue on every theme's surfaces) so it cannot break that; system "remove animations"
is honoured, plus in-app reduced-motion and animations-off settings, which also switch the
visualizers off. Visualizers are decoration and are hidden from screen readers.

Rules learnt in the phase 13 audit:

- `DrifterIconButton` is always 48 dp. Do not pass it a smaller `Modifier.size`: the outer
  size wins and the touch target shrinks with the picture.
- A slider that acts when it is let go must read its value **then**, from state, not
  from a number worked out when it was last drawn: a screen reader's "set value" moves
  and lets go in one step. Settings' step sliders saved the old value that way (found by
  `SettingsTest`, fixed). Test a new slider with `SemanticsActions.SetProgress`.
- A destructive action is a full-size button followed by a question, never a small cross
  inside another control (the equalizer's saved presets were the exception; fixed).
- At the phone's largest font size (200 %) a one-line label loses its end. Found by
  `LargeTextTest` on the four first screens: fixed labels there now wrap (up to three
  lines), and tab labels stop growing at 130 % (`TabLabel`), because four tabs share the
  width; on a narrow screen they step down further until the widest of the four fits
  (`TextFit`, pure, tested; found on the 320 dp emulator). **Do not give Drifter's own words `maxLines = 1`** unless the test still passes;
  names the user supplied (titles, file names) may be shortened, and so may a track's
  line of artist and album, also where it says "Unknown artist".
- `LargeTextWithMediaTest` does the same check with a sound and a video open: Now
  Playing, the queue, the equalizer, the lyrics, the sound editor, the video player
  and its sheets, the Video Editor and each of its panels. Found there: on a small
  screen the Video Editor's controls were taller than the screen and its lowest rows
  could not be reached (they scroll now); a clip's length label lost its end in a
  narrow block (left out there now); the editor's home still said transitions, text
  and speed were not built.
- `LargeTextDialogsTest` asks two things of what opens over a screen at 200 %:
  that Drifter's words fit, and, of a dialog or a sheet, that **every control can
  be reached** (`outOfReach` in `Ui.kt`: each is brought into view as far as what
  is round it scrolls, and is out of reach when less of it can then be seen than a
  touch target, 48 dp each way). A dialog grows with its words; one that has grown
  past the screen without scrolling keeps its lowest buttons where nobody can press
  them. It opens: a track's details to edit, a track's details, the playlists to
  add to, the bookmarks' sheet, a bookmark's name and the question before one is
  removed, the lyrics to write, the sound editor's export, tempo and equalizer
  dialogs, the export setup (words only: it is a screen) and the name for a look.
  Its first run (fd8c352): on the ten emulators of ordinary width nothing of
  Drifter's was cut off and every control could be reached, the sound editor's
  export dialog with its cover row included. **On the 320 dp screen a bookmark's
  row left its name a strip 38 points wide beside Rename and Remove ("At 0:00" cut
  off).** The row is now a `NameAndActions` (`:core:designsystem`): the buttons lie
  beside the name where both fit whole and under it where they do not, by
  measuring, not by the screen or the font. With it, and with two mends to the
  test itself (below, §22), the run of e934e11 found nothing cut off and nothing
  out of reach in any of them on any emulator, the 320 dp screen included (1 to 16
  controls tried in each; the export dialog's sixteen among them). Not checked at
  large sizes: the other dialogs, the video recorder, the music library's inner
  pages, the widget's settings.
- High contrast is a setting (`UserPreferences.highContrast`): `ThemeSpec.highContrast()`
  applies `HighContrast.of` (pure, tested for any colours: text pure white or black,
  surfaces and accents moved apart to seven to one) last, after a chosen or artwork
  accent. Colours blended in `toColorScheme` from the adjusted ones are not checked.
- `LargeTextTest` also scrolls through Settings and the exports list. Found there: theme
  names and (on a small screen) settings names were cut; they wrap now.
- Not met: widget buttons are 36–44 dp in the smaller layouts (left alone: their rows are
  already as wide as the narrowest widget, and there is no launcher to look at); no keyboard or
  controller navigation has been designed or tried. **Nothing has been tried with
  TalkBack or with a keyboard**: that needs a device and a person.

## 22. Testing procedures

- `./gradlew :core:common:test :media:dsp:test` — unit tests for all pure logic.
- `tools/verify-pure.sh` — the same tests on a machine with no access to Maven, using the
  Kotlin compiler and JUnit bundled in a Gradle distribution. Tests see what the modules
  keep `internal`, as they do under Gradle (`-Xfriend-paths`).
- `tools/check-mp3.sh` — after `verify-pure.sh`: MP3 files made by Drifter's encoder are
  decoded by ffmpeg and set against the sounds they were made from (where the sound
  begins, its level, how far above the error as a whole, and band by band as the ear
  divides pitch: the average and the worst band; for bursts out of a quiet tone also
  how far under a burst the error before it is, which fails the check under 60 dB
  further than 9 ms before). Its last cases are encoded with
  the weighing by ear on: they are checked for being read right, not for being
  better. Needs ffmpeg and numpy; not in CI; it takes two minutes.
  **Run it after any change under `core/common/.../mp3`**: the unit tests read the
  stream with a reader of their own, which shares the encoder's tables.
- `tools/static-check.py` — XML well-formedness, version-catalog references, module graph,
  project imports, and the privacy guards (no logging, no network classes, no web view, no
  `INTERNET` permission). Not a compiler. Runs in CI.
- `tools/check-manifest.py [debug|release]` — the merged manifest after a build: forbidden
  and unlisted permissions, unlisted exported components, required intent filters, backup
  off. Runs in CI for both builds. **A new permission or exported component, also one a
  new library brings, fails CI until it is listed there with its reason.**
- `./gradlew :app:lintDebug` — Android Lint over every module; CI fails on errors and
  prints the report. Checks switched off, each with its reason, are in `app/build.gradle.kts`.
- `./gradlew :app:assembleRelease` — the minified build, in CI on every push.
- `tools/check-contrast.py` — theme contrast, also over a theme's ambience (in CI). `tools/render-icons.py` — icon
  contact sheet.
- **Instrumentation tests** (`app/src/androidTest`, `media/export/src/androidTest`,
  `feature/visualizer/src/androidTest`), run by
  `tools/run-emulator-tests.sh` in CI's `emulator` jobs: one per Android version (8.0, 9,
  10, 11, 12, 13, 14, 15, 16, 17; `EMULATOR_API`) and one on a 320 dp screen (`EMULATOR_DEVICE=none`).
  Each is allowed to fail without failing the run: **read each job's log**
  ("INSTRUMENTATION TEST RESULTS"), do not trust the run's tick. 157 tests; on Android 8.0
  and 9 forty-one are skipped, and on 8.0 four more (one gives no frame to measure, three need a FLAC decoder the player has from Android 8.1) (`canAddToLibrary`: the tests put files into the media library
  the Android 10 way). What each asserts is in `documentation/testing-report.md`. After them the same script installs the minified build
  and walks through it ("MINIFIED BUILD: DOES IT START"; its one line of result begins
  "MINIFIED BUILD:"). **The tests themselves cannot run against the minified app**: they
  build the app's and the libraries' classes directly (a player, a database, a media
  controller, Compose's test hooks), and minifying removes from the app what the app
  itself does not use; keeping all of that would no longer be the app that is
  published. So `tools/minified-walk.py` does through `adb` alone what a person would
  do first: a sound is put on the phone, the app is started,
  the sound is listed, played (Android's own record of media sessions says so)
  and paused at a media key, each of the four modes and
  Settings is opened, and a crash is looked for after every step.
  It reads the screen with `uiautomator dump`, which only works while the screen is at
  rest: nothing is read while the sound plays (its progress keeps moving). On Android
  12 and 13 that dump names the four tabs without a place; the script then presses
  where the bar's items lie, and the step after each press sees whether it took. A change to a first screen's heading, the tabs' names, the Play button's
  description or Settings' first words must be made in that script too. It can be tried
  without an emulator against a stand-in for `adb` (`ADB=… WALK_PAUSE=0`). How the tests are written:
  - They start the **real** application (no Hilt test application), so what is tested is
    what is installed. Objects are built directly (`PcmStore(context)`) or reached through
    the screen; there is no test-only entry point in the app.
  - Media is made by `TestMedia` (`:core:testing`), never shipped or downloaded. Files put
    into the phone's library are named "Drifter test …" and removed by that name only.
  - End-to-end tests go through the screen with Compose's test rule and check the result
    where it lands: the player through a `MediaController`, an export as a file in
    MediaStore. Use `waitFor(what) { … }` (`Ui.kt`): when it times out it says what was on
    screen, which is the only view of the emulator there is.
  - The emulator's animations are off, which makes Drifter rest its visualizers: they are
    not exercised. A test that needs them on must not wait for the screen to be idle.
  - Permissions are granted with `pm grant` through `shell()` (`Ui.kt`), which skips a
    permission an Android version does not have instead of throwing.
  - A library module's tests are an app of their own with their own target version (§6),
    and can use what the module keeps `internal`: that is why the visualizers' drawing
    is tested in `:feature:visualizer` itself. A module with such tests is named in three
    places: its build file, `tools/run-emulator-tests.sh` and both test-building steps
    of the workflow.
  - A hold and a drag in a test: `down`, `advanceEventTime` past the long-press time,
    one small `moveBy` (what a finger does first, and what makes a list give up
    scrolling), then the rest in steps, `up` (`QueueOrderTest`).
  - A music file with a cover is made by `TestMedia.writeSilentMp3`: an ID3 tag with a
    title and a picture, then MP3 frames that are a heading and nothing else, which
    Android lists and plays as silence. Two such files in one folder are one album
    to Android (`TrackArtworkTest` says so before it says anything else).
  - A music file with tags is made by `TestMedia.writeFlac` (uncompressed FLAC with
    comments, or with an ID3 tag in front as MP3 files carry them; checked once against ffmpeg): nothing on a phone writes tags. What the
    player's sound path does to a sound is measured by playing through `DrifterRenderers`
    in a player of the test's own and reading a `VisualizerTap` (`LoudnessTagsTest`).
  - A test cannot press Android's file chooser. What a chosen file leads to is tested by
    writing the choice where the app keeps it: a second `Room` connection to the app's own
    `drifter.db` (same migrations), opened once the app has its database open, used for
    one write and closed (`VideoEndToEndTest`, the subtitle file). A video paused by the
    test cannot end under it, and a paused player keeps its controls on screen.
  - What the app's own player does with its volume is heard by a `MediaController` of
    the test's that stays connected and listens (`onVolumeChanged`); whether it has
    paused is read from that controller too, not from one that asked for the pause
    (a controller says "paused" by itself the moment it asks) (`PauseFadeTest`).
  - A saved project for a test is written with a `ProjectStore` of the test's own (it
    is the app's folder; an editor's home reads the folder when its tab is opened)
    and deleted by its id; its sound can be a `file:` address in the app's cache, so
    such a test needs no media library and runs on every version (`MissingSoundTest`).
  - A migration that changes a table is tested from a file in the old shape: the table
    is rebuilt without the new column by plain SQL (old SQLite cannot drop a column), the
    version set back, and the file opened by the app's code (`DatabaseTest`).
  - What the library does with the phone's real files is tested with the library's own
    classes and a database of the test's (`LibrarySyncer(MediaStoreAudioSource(context),
    database, …)` on a second file name): the app's database is not touched and nothing
    waits for the app's own scan. A text field in a dialog is found by its label
    (`hasSetTextAction() and hasText("Title")`) and filled with `performTextReplacement`.
  - A picture's direction is tested with `TestMedia.writeVideo(quadrants = true)` and
    `TestMedia.quarterBrightness`; an exported file's size with `TestMedia.shownSize`
    (Transformer writes an upright picture lying down with a turn recorded in the file).
  - A test run that gives no output is stopped by the script after 25 minutes, which then
    prints the last tests the emulator reports. Twice an Android 9 run hung like that;
    the second time the emulator itself had stopped answering (`adb` waited for ever,
    and the job sat until it was cancelled). The script now asks the emulator whether
    it still answers before asking anything else of it, and ends the job when it does
    not. Why that emulator freezes is not known; the run before and the run after passed.
  - **The emulator's memory for an app is stated by the script** (`vm.heapSize` in the
    AVD's settings; each job's log says "Memory an app may use": a 576 MB heap, and on
    the images from Android 11 on their own limit of 192 MB for an ordinary app). Left
    unsaid, the Android 10 image gave an app 16 MB, which no supported phone does; the
    whole test run lived in that until it grew past it (`OutOfMemoryError` in a test's
    preparation, then in every test after it, then a hang). The Android 8.0 and 9
    images are of the same kind and have no limit of their own either. Android 10 was
    also where the preview's unexplained failures and Android 9 where a hung run were
    seen; whether those came from the lack of memory is not established.
    "OutOfMemoryError" in a job's log: read the limit first. **With the setting in
    place the Android 10 image once gave 16 MB all the same** ("heap 576m" in the
    job's log, "growth limit 16777216" in its tests, in a run that changed only
    documents). The likely reason: on the images up to Android 10 the emulator hands
    the setting over through a service that starts beside Android's first process,
    which keeps the built-in 16 MB when it is the quicker one. The script now becomes
    root on those images, starts Android's processes again once the setting is there,
    and gives root up again; it also says so in capitals when a run's results name
    that limit. This is a remedy for a cause that was reasoned, not observed.
    **Becoming root takes the phone offline for a moment**, and once (Android 9, a run
    that changed only documents) the script went on at once, every command after it
    met "device offline" and no test ran ("Android  (API ) started" in the job's
    log). The script no longer goes by what `adb root` answers: it waits until the
    phone says who we are, both ways, and ends the job with the reason if the phone
    does not come back.
  - A failing test's message can hold characters XML refuses (Drifter's saved settings
    use U+001F); Gradle then cannot read its own results and the job seems to have run
    nothing. `tools/summarize-android-tests.py` takes them out before reading. "Passed 0"
    with "Could not load test results" in the log is a failed test: look for
    "TestRunner: failed" in the job's log.
  - A test that compares all of `UserPreferences` must leave out what the running app
    writes by itself (`nowPlayingSnapshot`, `queueSnapshot`): the player saves them a
    moment after an earlier test ends (`PreferencesTest` failed once on that).
  - **After a test's last look at the screen, the screen's own coroutines stand still.**
    The tests' rule (Compose's v2) runs a composition's coroutines on a
    `StandardTestDispatcher`: what a screen starts with `rememberCoroutineScope` or a
    `LaunchedEffect` only goes on while the test looks at the screen (`waitFor`, a
    click, an assertion). View models, services and `Dispatchers.Main` are not
    affected. This is what `aVideoExportGoesOnAfterLeavingTheApp` failed on: once on
    the small screen, then on Android 12 and 14 in one run (no file after three
    minutes). The screen queued the export in its own scope, and the test waited for
    the words "Exports and projects", which the editors' homes carry too: when a
    neighbouring tab's home happened to be composed the wait was over at once, the
    test pressed Home and polled the library without looking again, and the export
    was never queued (the exports list held no row for it; the test says so now).
    The test now leaves straight after the press; in that form it failed on every
    emulator it ran on until the export was started from the view model's scope
    (§16). **A wait for words that another screen also carries proves nothing**:
    wait for something only the awaited screen has.
  - `theClipToolsChangeTheClipAndWhatIsExported` did fail a second time, on Android
    10 again and in the same way (the preview had not started 90 s after Play, in builds
    that did not touch the editor; about one run in ten). It then failed a third and fourth time
    with the watch in place, and this time with an error on screen: `ERROR_CODE_TIMEOUT`
    on Android 10 (in `wordsArePutOnAClipChangedAndRemoved`) and
    `ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED` on Android 11 (clip tools), both before
    the watch could act, because it left a player with an error alone. The preview now
    replaces a player that reports an error of its own (§13). **If a preview test fails
    again, read the message on screen: after three failures running it carries the
    library's own reason.**
  - A job can fail before any test runs because a download failed (Gradle, the emulator):
    the wrapper's timeout is 60 s and the script retries the emulator's install, but
    "passed 0" in a job means read why, then re-run that job.
  - What Android makes of a file's details is asked of its own reader
    (`MediaMetadataRetriever`), which the media library and other players go by and
    which guesses at alphabets: ffprobe reading a tag rightly says nothing about
    Android (§12). A wrong answer is printed letter by letter as numbers; a log
    garbles the letters themselves.
  - **A finding wanted from every version, before anything is changed, is carried out
    of the emulator in a skipped test's reason** (`assumeTrue(finding, false)`): the
    report files exist only from Android 10, a skipped test's first three lines of
    reason are in every job's log. Keep it to one line. Such a test is a question,
    not a test: it is turned into one that asserts once the answer is read (the
    details' first `SoundDetailsReadTest` asked what each Android reads from two
    forms of tag and how it lays out an M4A file).
  - A picture file for a test is made with `Bitmap.compress` into the app's cache
    folder and handed over as a `file:` address (`BackdropTest`): Coil reads it like a
    chosen document, on every Android version, without the media library.
  - What is on screen can be read as a picture (`captureToImage` on the root, as
    `SettingsTest` does for the ambience): because the emulator's animations are off,
    Drifter's decoration stands still and the same screen gives the same picture twice.
  - What a hosted widget looks like is read with `HostedWidget.picture()`: the views
    lay themselves out again and draw into memory. A host before Android 12 leaves a
    margin round a widget, so a test finds where the widget is drawn before it looks
    at its corners (`WidgetCornersTest`). The rounded corners are in that picture on
    every version, Android's own rounding from Android 12 included.
  - Once (Android 15, a run that added one test elsewhere) `BookmarkEndToEndTest` found
    the bookmark's name field empty and the list unchanged twenty seconds after the
    name was typed and the button pressed: neither had taken, or what was typed was
    lost before the press. It passed on the ten other emulators and in every run
    before. The test now waits to see the name in its field before it presses, so a
    next failure says which of the two it was. Cause not established.
  - A hosted widget's button is pressed with `HostedWidget.press`, which tries for ten
    seconds: once (Android 14, a run that changed only documents) the Play button the
    test had just read was not there to press; a widget is drawn again whenever its
    app says so. Cause not established.
  - Before Back is pressed a second time, wait until what the first press closed is
    seen to be gone (a sheet: its "Close sheet" action is no longer there), not for
    something that is on screen all along. Once, on Android 16, two presses in a row
    closed neither the queue's sheet nor Now Playing; with the wait in place it has
    happened once more (a single press, five runs later, again Android 16 and again
    after the full-screen visualizer had been opened and closed earlier in the test;
    never before that step existed). The test now presses up to three times, five
    seconds apart, fails only if none closes the sheet, and writes a press that did
    nothing into the job's TEST REPORTS (`back-and-the-queue.txt`) with whether the
    activity's window had the focus. **Read that report when it appears**: whether
    this is the harness or the app (a person's Back doing nothing) is not known.
    A fourth time (2026-12-31, Android 16, a run that did not touch the player) all
    three presses left the sheet open and the test failed; the run before and the
    one after passed. The activity's window had no focus each time, which is what a
    sheet in a window of its own would give and so says little; the test now also
    writes down which window Android itself says has the focus (`dumpsys window`).
    `BackAndTheQueueTest` does nothing but this, eight times a run (twice before the
    full-screen visualizer was ever opened, six times after it), and writes every
    round into TEST REPORTS (`back-and-the-queue-rounds.txt`: whether Back closed the
    sheet and how fast, the focused window, and where it did not, whether a key sent
    through `input` or the sheet's own scrim still closed it). In its first two runs (2026-12-31) Back closed the sheet in every round on all nine emulators that write a report, Android 16 included, in 2 to 45 ms.
    A fifth time (2027-01-01, Android 16 again, a run that did not touch the player)
    all three presses did nothing. This time Android's own list was in the message:
    the focused window is named after the activity while the activity's own window
    has no focus, so the focus was in the sheet's window (a dialog is named after
    its activity): **Back reached the sheet and the sheet did not close.** In the
    same run `BackAndTheQueueTest` closed it in every round. When it fails now,
    `MusicEndToEndTest` also says whether a Back key through Android's own input
    or a press outside the sheet still closes it.
    A sixth time (2027-01-01, Android 16, run of e7e175d, which did not touch the
    player), and that answer came with it: **a Back key through Android's own
    input did nothing either, and a press outside the sheet closed it**; the same
    run's `BackAndTheQueueTest` closed it in 6 to 17 ms in every round. Read in
    Material's source (androidx-main; `BottomSheet.kt`, `ModalBottomSheet.kt`,
    `Sheet.kt`): the sheet takes Back only while it counts as visible
    (`PredictiveBackHandler(enabled = … && state.isVisible)`), which is while it
    lies nearer its open place than its hidden one; its dialog swallows a Back
    nobody takes; and the press outside goes another way (`animateToDismiss`),
    which closes a sheet wherever it lies. A sheet is shown by one
    `LaunchedEffect`, once. **So the reading that fits everything seen: the sheet
    was composed and had not come up** (its nodes are there for a test while it
    lies below the screen's foot), and Back did nothing because of that. Not yet
    seen directly. The test now waits, as a person would, until the sheet's
    heading is on the screen (`placeOf` in `Ui.kt`: a node's place in its window,
    unclipped), fails saying so if it has not come up in ten seconds, and writes
    where the heading lay, and whether the keyboard was up (the one thing this
    test does that `BackAndTheQueueTest` does not: it types into the search
    field), beside every press that did nothing; `BackAndTheQueueTest` writes the
    heading's place in every round. In the run of 957e309 Back closed the sheet in
    every round on every emulator and the music test passed; the heading lay at
    its open place each time (on most emulators from 2085 to 2148 in a window
    2400 points high: a queue of one track is a short sheet at the screen's
    foot). That is what "up" reads like. **If the sheet is found not to come up, the
    next question is why its one `show()` did not finish**: whether that is the
    tests' dispatcher or something a person can meet is still not known.
    **The fault has not been made to happen on purpose; its cause is not known.**
  - `uiautomator dump` on the Android 12 and 13 emulators names Drifter's four tabs
    with the bounds [0,0][0,0]. `AccessibilityTreeTest` asks Android itself, as a
    screen reader does (`UiAutomation`), and there the tabs have a place and are
    visible on every version: the empty bounds are that tool's, not the app's.
  - Once (Android 14) the emulator's decoder failed on the test clip
    (`ERROR_CODE_DECODING_FAILED` on the player's screen, with its Try again button)
    in a test that had passed on every run before. A second time (Android 12, run of
    597767c) it was an export: `ClipTextExportTest.aTextHasTheColourItWasGiven` failed
    with `ERROR_CODE_DECODING_FAILED`, the video decoder throwing an
    `IllegalStateException` without a message, in a test that passed on the ten other
    emulators and in every run before. The cause is still not known, and what was
    there to read did not say more. Now it would: `ExportOutcome.Failed.technical`
    names where the innermost exception was thrown (class, function, line), and an
    export that fails in a library test writes what the system logged meanwhile into
    the job's TEST REPORTS (`export-failed-….txt`, `ExportEvidence`). **Read that
    report when it appears.**
  - While something is queued the music home shows the queue: a test that plays music
    calls `emptyTheQueue()` (`Ui.kt`) before and after. `onPlayer { }` is there too.
  - A row far down a lazy list does not exist until scrolled to (`performScrollToNode`);
    at the largest font size or on the small screen that is most rows.
  - A check that scrolls through a screen over a video's picture or a timeline must not
    swipe (a swipe there is a gesture): `cutOffTextScrollingWithoutTouch` (`Ui.kt`) moves
    every list by its own scrolling instead. A survey of many screens notes a screen it
    could not reach and goes on, so that one run says everything (`LargeTextWithMediaTest`).
    A tap on a clip in the timeline moves the playhead to where the tap was.
  - A test that builds a `VideoPlayerController` of its own on a database of its own must
    wait a moment after `close()` before closing that database: closing the player saves
    the video's place on another thread (one run failed on that write).
  - A sheet over the video player: close it with its "Close sheet" action, not Espresso's
    Back (no window has focus there on Android 10).
  - A granted permission cannot be taken away inside a test run (revoking kills the
    process), so "access to selected videos only" has no test.
  - The pager can have the neighbouring tab's screen composed; a node that exists on two
    tabs (a Settings button) must be picked with `onAllNodes(…).onFirst()`.
  - `performScrollTo` moves only the nearest thing that scrolls: for a button in a sideways
    row inside a page that scrolls down, scroll the page first (to a line of its own),
    or the press lands outside the page on a small screen. `bringIntoView` (`Ui.kt`)
    moves everything that scrolls round a node, the nearest first, without a touch.
  - **A node is there for a test wherever it is laid out**, also below its window's
    foot or clipped away: "it exists" is not "a person can see it". `placeOf` says
    where a node lies in its window, unclipped; `outOfReach` lists a dialog's
    controls that cannot be brought on screen. Both go by a window's topmost node,
    which every node of one window shares; only a dialog's or a sheet's window holds
    nothing else (the activity's holds the other tabs and covered screens too).
  - **A dialog that belongs to a row of a list goes when the row is scrolled away.**
    No finger can scroll a list under a dialog; a test that moves every list by its
    own scrolling can, and the dialog that asks for a look's name (a row of
    Settings) was gone before it was looked at, on ten emulators. For a dialog or a
    sheet a test names its window first (`dialogShowing`, before anything moves: a
    lazy row scrolled away is not there to be found either) and moves and reads
    only that window (`cutOffTextScrollingWithoutTouch(window)`, `outOfReach(window)`,
    which also says how many controls it tried, so that a check that looked at
    nothing cannot pass).
  - A message (the snackbar) lies over the foot of the screen, which on the small screen
    is where a page's last buttons are, and under the tests it does not go after a few
    seconds (Android keeps messages up longer while an accessibility service is
    connected, and the test harness is one; 30 s was not enough). Do not press what is
    under one and do not wait for it to go. An action in the Music Editor that succeeds
    says so in the page's own lines, not in a message, for this reason.
  - **What a press in Settings changed is waited for, not looked at once.** A press
    saves the setting and the screen shows what was saved (the row's state comes from
    DataStore), which Compose's "idle" does not wait for. For months the look
    straight after the press was late enough; once, on Android 8.0, a mode just
    pressed was still unchosen. `SettingsTest.settles` waits for the state, and says
    what was on screen if it never comes (which would then be a press that did not
    take, a different fault).
  - After `performScrollToNode` a lazy list stands where it was scrolled to: its first
    rows may be out of sight and so not exist. Back on that screen, wait for the row
    scrolled to, not for the screen's first row (`EditorFrameStepTest` failed once on
    the small screen on exactly that, after every step had been right).
  - **On the Android 11 emulator every video export ends twenty seconds after its
    figures reach the end, and why is known.** `ExportEstimateTest` writes the system's
    own log of an export's last seconds into the test reports when they are more than
    three, and there it stands: `goldfish_avcdec: received EOS`, twenty seconds of
    nothing, then Media3's `ExtTexMgr: Forcing EOS after missing 4 frames for 20000 ms`
    and the export's end. That emulator's H.264 decoder does not hand over its last
    four frames, and Media3 waits for frames a decoder promised: half a second on a
    phone, twenty seconds where it takes the device for an emulator
    (`ExternalTextureManager.SURFACE_TEXTURE_TIMEOUT_MS = isRunningOnEmulator() ? 20_000
    : 500`; the device's name holds "generic"). So every export test there takes 21
    or 42 s (one export or two), which is why that job is always the last to finish;
    on a phone whose decoder does the same the wait is half a second. Nothing in
    Drifter can or should change it. What follows from it and is true of phones too:
    **where a decoder does not deliver its last frames, the export ends without
    them** (four frames here).
  - **A dialog of the emulator's own can lie over the app.** Once (Android 10, a run
    that changed one test) the launcher stopped answering; Android's "Quickstep isn't
    responding" lay over Drifter from then on, 27 tests that look at the screen
    failed ("window Rect(28, 911 - 1052, 1425), 12 nodes" in their messages is that
    dialog) and the minified walk said what was on screen. The script now runs a
    watcher beside the tests: Android names such a dialog's window after the app
    ("Application Not Responding: …"), and the watcher stops that app, which takes
    the dialog away, and says so in the log ("WATCHER:"). It never touches Drifter:
    a hang or crash of its own is to be seen. Many screen tests failing in one job
    with a small window in their messages: look for a dialog first.
  - What a meter reads while a sound plays is checked by keeping every reading on
    the way to the awaited one and judging them all afterwards; a wait that fails
    says what was read (`SoundLevelTest.meterReads`). The Music Editor's preview
    plays on every emulator (the sound card's count moves there).
  - Traps met: the library learns a new file's length a moment after the file appears (wait
    for it); the exports list keeps earlier exports (wait for the file, not for "Saved");
    a hosted widget draws its smallest layout until its view is laid out at a size
    (`HostedWidget`); `performClick` presses a node's middle, which on a narrow screen is
    the mini player's Previous button, and in a bookmark's row its Rename button (the
    test presses the name, `performTouchInput { click(Offset(…)) }`).
- New pure logic is written test-first. A change to a screen's fixed text or to the first
  screens' layout should be followed by reading the emulator job.

## 23. Build instructions

See `documentation/build-and-release.md`; for putting the APK on a phone,
`documentation/installation.md`. Short form: open in Android Studio, or
`./gradlew :app:assembleDebug`. `.github/workflows/build.yml` builds the debug APK on every
push and uploads it as an artifact; pushes to `main` also publish it as the public
`latest-debug` pre-release (direct download link in the build document).

## 24. Release procedures

See `documentation/build-and-release.md`. No signing configuration is committed, and no
signing key exists: the owner deferred it. `versionName` is `0.1.0-preview`.

## 25. Feature implementation status

The full table is `documentation/feature-completion.md`. Vocabulary:

- **verified** — exercised by a test whose result is recorded. Where the test ran on the
  emulator the words are **verified on an emulator**: true of Android 14 with software
  codecs on a generic device, not yet of any phone.
- **implemented, builds** — compiles in CI; no test has run it.
- **partial** — some of the feature exists; the missing part is named.
- **device-dependent** — can only be confirmed on hardware.
- **pending** — not started. **blocked** — cannot proceed, with the reason.

As of 2026-12-31 (UTC), after the fifteen phases and the first round of gap fixes
(`documentation/roadmap.md` is the plan now being worked through; its stage D sorts every
known problem and limitation into fixable from here, needing a phone, and waiting for a decision): every phase is done
**as a first version**. The project builds in CI, debug and minified release; pure logic
is verified (684 tests); Android Lint reports no errors; the app runs in CI on emulators
of Android 8.0, 9, 10, 11, 12, 13, 14, 15, 16 and 17 and on a small screen, where the 157
instrumentation tests pass (116 on Android 9 and 112 on 8.0, the rest skipped) and the minified build
is walked through from outside (on all eleven emulator jobs, Android 8.0 to 17 and the small screen). The toolchain is current (§5); there are no compiler warnings.
**The owner has run a build on a phone and sent one report from it (2026-12-31: every
song of a folder showed one cover; fixed, §3). That is all that is known from a phone:
nothing else there has been confirmed, nothing about performance has been measured, and
most of the specification's editing tools are not built.** `documentation/final-delivery.md` sets all
of this against the specification's list of deliverables, line by line: 23 of 40
delivered, 15 as a first version, and what is missing from each.

## 26. Known limitations

See `documentation/known-limitations.md`.

## 27. Technical decisions

| Decision | Reason |
|---|---|
| Conservative toolchain at first (AGP 8.13.2 / Kotlin 2.2.20), upgraded once the app was tested on emulators | First build had to succeed without a compile loop (it did); the upgrade then had 37 tests on nine emulators to say whether anything broke |
| Kotlin one release behind the newest; Room 2, not Room 3; targetSdk 36 | Each newest one is a risk of its own that the upgrade did not need: a month-old compiler under two annotation processors, a database library migration, and platform behaviour changes without an emulator of that version |
| High contrast as a transformation of whichever theme is chosen, not a thirteenth theme | It keeps the user's theme and accent, and one tested function covers every theme and any accent |
| Android 14's selected-videos access declared and handled | Without the declaration Android gives a temporary, silent version of the same thing; declared, Drifter knows and can say so and offer the chooser again |
| The editor's preview plays the export's own description of the clips, through Media3's experimental `CompositionPlayer` | One description, so the preview cannot drift from the export, and effects, transitions and text will preview without a second implementation. The price: an API that may change with a Media3 upgrade, and a player that is younger than ExoPlayer |
| Media3's logging switched off | Its messages name files; Drifter's rule is that nothing of the user's reaches the system log. The price is a harder diagnosis on a phone: `ExportOutcome.Failed.technical` and the preview's own message are what is left |
| A text belongs to a clip, with times counted from the clip's start | It stays over the picture it was written for when clips are trimmed, moved or removed; a text on the project's own clock would drift off its picture with every edit before it. The price: no text across a join |
| A transition belongs to the clip before the join | It moves with the clip when clips are reordered, needs no list of joins to keep in step with the clips, and the last clip's is the project's ending |
| Transitions drawn per clip as a fade through a colour | One sequence of clips cannot show two clips at once; a fade through black or white needs no overlap, previews through the same composition and can be measured. Overlapping transitions wait for a second sequence |
| Own gain processor for clip volume and fades | Media3's wraps a sample round when a gain above one overflows it; Drifter's holds it at the limit and takes its loudness from the same tested rule as everything else |
| A clip's flips are stored for the picture before its turn | One fixed order (crop, flip, turn) is what the renderer does in one step; the button's meaning "as seen" is one tested function on top |
| Library tests target the app's Android version, not the newest | They are meant to say what the app will do; with the default they said what an app targeting Android 17 does, which is to fail |
| Sliders through the design system's own two functions | Material 3 deprecated the value-holding slider; one wrapper each keeps fourteen call sites as they were and leaves one place to change next time |
| Media3's exported Bluetooth activity kept | It is what lets Android 16 and 17 offer Drifter's music over Bluetooth, and only the system can start it |
| Package `com.acegears.drifter` | From the owner's GitHub organisation; change before first release if wanted |
| minSdk 26 | Adaptive icons, notification channels, stable MediaStore columns |
| Own `BackStack` instead of Navigation-Compose | Four independent histories inside a pager; back-gesture ownership |
| Queue restored unprepared | No surprise playback or notification at launch |
| User state in separate tables, no foreign keys to `tracks` | A rescan or a temporarily missing file must not delete favourites or playlists |
| Two-statement play-count update instead of SQL UPSERT | Android 8–10 ship SQLite older than 3.24 |
| No system backup | MediaStore ids are per device |
| System font | A bundled typeface is a phase 12 decision |
| Software equalizer instead of Android's `audiofx` effects | Identical on every device, testable off-device, no reliance on vendor effect quality |
| Equalizer as horizontal sliders plus a response curve | Standard sliders work with touch, keyboard and screen readers; vertical custom bands would need all of that rebuilt |
| Lyrics kept in the app database, never written into files | Original media is not modified |
| Database version 2 with a hand-written migration | Adds the lyrics table without touching existing rows |
| One resizable widget with five layouts, not five widgets | One entry in the launcher's list; resizing switches layout; one settings model |
| Widget buttons use the media controller, not media-button broadcasts | Media3's receiver ignores next/previous on Android 8+; one playback path for screens and widgets |
| Widget state from a saved snapshot, not a live controller | A widget must draw instantly in a cold process without starting the player |
| Video on its own ExoPlayer, without a service | Music and video have different lifetimes; a video that plays unseen is a later feature, not a default |
| Video list read from MediaStore each time, not mirrored in Room | Far fewer files than music; no sync to get wrong |
| Subtitles parsed and drawn by Drifter, not Media3's `SubtitleView` | One style for every source, a timing delay, encoding choice, and parsers that are unit-tested |
| Database version 3 with a hand-written migration | Adds `video_state` without touching existing rows |
| Projects as JSON files, not Room rows | A project is one document that is saved whole, copied whole and must survive a half-written save; a file with a backup does that simply |
| Own small JSON reader/writer instead of a library | The project format lives in a pure module tested without Android or a compiler plugin |
| Export to a working file, then copy to its destination | Transformer writes to a path; MediaStore and picked documents are streams. Costs twice the space for a moment |
| Export in a foreground service, queue in the database | An export must outlive the screen, and an interrupted one must be visible and repeatable after a restart |
| Database version 4 with a hand-written migration | Adds `exports` without touching existing rows |
| Database version 5 with a hand-written migration | Adds the two video playlist tables and one column (a subtitle file's timing) to `video_state`; existing rows keep everything and get "no delay". Tested from a version 4 file with a row in it |
| Database version 6 with a hand-written migration | Adds `track_edits` without touching existing rows |
| An edit is laid over the file's details when the track's row is written, not when it is read | Every query, group and search already reads `tracks`; one overlay at the two places that write it reaches all of them, and sorting and grouping follow the edited words. Laying it on at read time would have meant every query and both group-by's. The price: the row no longer says what the file says, so putting an edit back needs the file read again, and any new writer of `tracks` must remember the overlay |
| Details are edited in Drifter's database, never written into the music file | "Original media is never modified" is a rule that does not bend; writing tags would also need Android's per-file write request and a tag writer for each format. The price: other apps, and Drifter after a reinstall, show what the file says |
| An album's name is changed for the whole album, not for one track | An album here is Android's album id, which its artwork follows; a track given another album name would either split its album or lose its artwork. A name kept by album id changes what the album is called and nothing about what it is. The price: one track cannot be moved to another album |
| Database version 7 with a hand-written migration | Adds `album_edits` without touching existing rows |
| Database version 8 with a hand-written migration | Adds `track_bookmarks` without touching existing rows. No index: a track's bookmarks are fifty at most and the table a listener's own notes |
| A bookmark is kept in Drifter's database by the track's id, never written into the file | "Original media is never modified", and it is the listener's note, not the file's content. The price: other apps do not see it, it is lost with a reinstall, and a file that Android gives a new id (moved to another storage) starts without its bookmarks |
| A preview that has not begun after Play is replaced by a new player, once | Seen twice on one emulator and never explained; a Play button that does nothing is the worst outcome, and a new player given the same project is cheap. The price: it is a remedy for an unknown cause, and a preview that is merely slow to begin (more than six seconds) is started twice |
| A schema change comes with the code that uses it, not ahead of it | Version 5 could have carried a table for edited track details too; it would have been a table nothing reads. Nothing has been released that a later version 6 would inconvenience: every build is a debug build installed afresh (§28 item 15) |
| One kind of video list, called a playlist, for the specification's "playlists" and "custom collections" | Both are a named set of videos chosen by hand; a second kind that differed only in having no order would be a second screen for the same thing |
| A playlist's videos are written back as a whole list | Places never have gaps or doubles whatever was done, with no renumbering code to get wrong; lists are short. The price: a write per change touches every row of that playlist |
| Tempo and pitch as one last stage over the whole edited sound, not a property of a piece | Cuts, selections, the waveform and every existing edit keep meaning what they meant; one stretcher and one resampler, pure and measured, serve preview and export. The price: no speed for a part only |
| An edit's equalizer is the player's own chain and settings | One equalizer to trust and test; a setting made by ear in the player means the same in the editor. The price: `:core:common` now depends on `:media:dsp` |
| Between tracks a fade out and a fade in, inside the player's own audio processor, not a crossfade with a second player | Exact to the sample, no second player to keep in step, nothing added to what can fail in playback, and its curve is pure and tested. The price: the two tracks are never heard together, which is what "crossfade" usually means, and it is named for what it is |
| ReplayGain figures read from the format the player hands its sink, kept by track, not read from the files by Drifter or stored | No second reading of any file, no table to keep in step with the library, and the figure is there before the track's first sample, also for a track that follows without a gap. The price: it leans on Media3 handing the tags and the track to the sink together (measured by a test, to be read again at a Media3 upgrade), and tags Media3 does not parse are not seen |
| A track is turned up only as far as its tagged peak allows, and never without one | Loudness matching must not add distortion; the equalizer's limiter is only there when the equalizer is on. The price: a quiet file without a peak figure stays quiet |
| The second track is one sound under the whole edit, on the edit's clock, not a list of tracks | It is what "music under a voice" needs, it is whole (start, level, repeat, fades, undo, saved, exported), and it left every other part of the model alone. The price: no third sound, and the music cannot be cut or lowered in places |
| Joined files are one long source that the pieces count frames in, converted as they are read | Every edit, the renderer, smoothing, the waveform and the file format work on joined sounds without knowing of them, and nothing is copied or stored. The price: a file at another rate is filtered each time it is read, and a piece can run across two files |
| The first file decides a joined edit's rate and channels | An edit has one format because a file has one; taking the first means opening a sound never changes it. The price: a better file added later is brought down to the first one's format |
| Smoothing a cut by crossing into what precedes the next piece, inside the piece before | The length never changes, nothing after the cut is altered, and a join that needs no smoothing is left exact. The price: up to 5 ms of what was cut away is heard, faded, before the cut |
| FLAC by the phone's encoder, with the opening checked or written by Drifter | No library to add; the encoder exists on every supported Android. What differs between versions (how the opening arrives, the missing length) is handled in tested pure code |
| MP3 files by an encoder written for Drifter, in pure Kotlin | The owner wants every part original so that the app can be sold, and Android has no MP3 encoder. Pure code is tested off the phone and is the same on every phone. The price: it is a first encoder (constant rate, no weighing by ear), slower than a native one, and Drifter's to maintain |
| The MP3 format's fixed tables taken as figures from a public-domain decoder, by a script | A file is only an MP3 if exactly these figures were used; a public-domain source brings no licence into the app, and they were not typed from memory. Tests and another decoder check them. The price: one source to name (`documentation/third-party-licenses.md`) |
| An MP3 frame is said as exactly, for its loudness, as the frames before it, and saves only towards a full reserve | Without a model of hearing, "as exact for its loudness" is the fairest measure there is of what a frame needs, and it lets a burst draw twice its own room. Saving only towards the reserve, a fifth of a frame at most, keeps any frame from being starved for the sake of a later one. The price: after a burst the next frames are said a little more coarsely until the reserve is back, and a frame is written out a frame or two late |
| The MP3 encoder's weighing by ear is built, tested and left off | Nearly every figure that can be measured here says the files are less exact with it, and the case for it (that the error is moved to where it is not heard) can only be made by ear; shipping it by default on the word of a model nobody has checked would be a claim without a test. Built and checked for being decoded rightly, it is one argument away from being tried. The price: at 128 kbit/s the files have the same error at every pitch, which is where a mature encoder is ahead |
| A sharp start is looked for in the filter bank's own samples, a third of a granule at a time, against the loudest of the 26 ms before | The thirds are exactly what the three short windows divide a block into, so what is found says which block to switch; the loudest, not the average, keeps low tones and beating tones from being taken for starts (tested). The price: a start less than six times as loud as what came just before is not found, and neither is one hidden in pitch below 1.4 kHz under a louder sound |
| What lies before a sharp start is said finer than the start, a little short of its own loudness | Nothing hides an error that comes before its sound, and one step for the frame made the quiet before a burst as wrong as the burst. Short of its own loudness, and in whole units for the short windows, because said as exactly as the burst it took a third of the burst's bits. The price: 2 dB of the burst's own exactness, where it hides its error best |
| The beginning of a sound that is there at once counts as a sharp start | What a player gives before the first sample is heard by players that do not trim it. The price: the first frame of a steady sound is said a little less exactly (a tone at 128 kbit/s 64.5 dB above its error over the file, 66.5 before) |
| An MP3 frame is said as sum and difference when that takes fewer bits at the step it would get, tried on the frame itself | The sides' error for a step is the same either way, so the bits say which way is better, and trying both needs no guess at how alike two sides must be. The price: each two-channel frame is quantised once more (twice where side by side wins), and a frame whose sides have different windows cannot be joined |
| A FLAC file's details are put in after the encoder has finished, by writing the file anew | The phone's encoder gives its opening in three ways; one step on the finished file is the same for all three and leaves that code alone. The price: the working file is copied once more when there are details to write |
| An MP3's details in plain English letters are an ID3 tag of version 2.3, a byte a letter; any other letter makes the tag version 2.4 in UTF-8 | Android is where these files are first listed, and its reader guesses at the alphabet of a 2.3 tag: two bytes a letter, the valid form, came back wrong on every Android from 8.0 to 17 for a single accented word, and UTF-8 in a 2.4 tag right for every set of words tried. Plain letters stay in the oldest form because nothing in them can be guessed wrong. The price: two forms, and a player that knows only 2.3 shows nothing for the second |
| Details are put into an M4A file's index after the phone's writer has finished, and a file that is not understood is left alone | The writer has no place for them, and its file is the sound that was asked for: a title must never cost the export. The index is small and the rest is copied as it is. The price: the working file is written once more, and on a phone whose writer lays files out another way the details are missing, which the export's row says |
| Silence is fed to the AAC encoder after a sound's end, always | Before Android 16 the phone's encoder keeps the last 23 to 70 ms of a sound to itself, and a sound's end matters more than a file that is exact in length. Always, not by Android version: the encoder is the phone's, and a test on every emulator says the silence harms none. The price: up to 0.12 s of silence at the end of an M4A file |
| No list of edits in an M4A file, though it would let players skip the encoder's silences | Measured on every emulator: Android 16 cuts the sound's last part block of such a file, and on Android 9 no sound came out of one at all; a file is played on other phones than the one that made it, so no Android is safe to write it on. The price: 46 ms of silence before the sound and up to 0.12 s after it are played |
| The silence after a video export's sound is one processor in two places: last among one clip's own processors, and among the composition's for joined clips | One clip is handed to Transformer by itself, so that its own tracks decide what the file holds, which leaves no composition of ours to carry the silence; joined clips must get it once, after the last. The price: two places to keep in step with how Transformer is started, and a video file whose sound is up to 0.1 s longer than its picture |
| A sound project's cover is a small JPEG of Drifter's own making, kept beside the project's file; the picture chosen is read once and no access to it is kept | The export runs later, in a service, from a stored request: a file of the project's own is there whatever became of the picture, needs no permission kept and given back across projects, and goes when the project goes. One known form (JPEG, 1000 points at most) goes into every kind of sound file, whatever was chosen. The price: the cover is a copy (about a tenth of a megabyte a project), re-encoded once, and changing the picture afterwards does not change the cover |
| No Info frame in an MP3 for now | Its delay figures are read by two conventions (Media3 takes them as written unless the file names LAME or Lavf as its maker; Android's own decoder also drops its 529 samples), and under a name of our own no figure is right for both. The price: a player works the length out from the size, and the sound is a fortieth of a second late, as in any plain MP3 |
| The level meter shows the block being heard, found by the sound card's own count | Sound is handed over a few blocks before it is heard; a meter of what was just written would run ahead of the ear. The price: it moves once a block (about twenty times a second), not with every screen frame |
| Clipping is three samples in a row at full scale, and stays said after the preview | A normalised sound touches full scale without being cut off, and a flash during a short preview is easily missed. The price: a single cut-off sample is not called clipping |
| Own sample-level audio engine instead of Transformer for sound edits | Fades, reversal, silence and sample-exact cuts, all testable off-device, and one renderer for preview and export |
| Decode the whole source to working storage before editing | Random access to any sample for preview, reversal and waveform; costs space, bounded by a 30-minute limit |
| Record to WAV, convert afterwards | A recording written as plain samples survives a crash and can be repaired from its length |
| Project file format 2 | Adds `audioEdit` and the audio file type; format 1 files still open |
| (Superseded, see above) Video preview with an ExoPlayer playlist, not `CompositionPlayer` | `CompositionPlayer` is library-restricted in Media3 1.8.0; a playlist of clipped items is well-trodden and enough while a join is a straight cut |
| One canvas for joined clips, clips fitted with bars | An encoder has one picture size; fitting whole is the only choice that never loses picture |
| Picture shape added to the project file without a new format number | A new optional field with a default; no existing field changed meaning |
| Export settings stay on the export setup screen, also for editor projects | One place for sizes, codecs and names; the editor hands the project over and takes the settings back |
| CameraX for the video recorder | Preview, recording, pause, focus, zoom and rotation handled by a maintained library; a hand-written Camera2 recorder would be several times the code with more device-specific failure modes |
| `MediaRecorder` for the screen recorder | The simplest reliable path for picture plus microphone; app sound needs `AudioRecord` capture and own muxing, left for later |
| Only on-phone voices for text-to-speech | An online voice would send the user's text to the engine maker's servers; local-first is a rule that does not bend |
| Screen-capture consent kept in memory, not passed in an intent | The token is single-use and sensitive; the service and the recorder share a process |
| Visualizer fed from Drifter's own audio processor, not `android.media.audiofx.Visualizer` | The platform class needs the microphone permission and gives 8-bit data of the mixed output; the processor gives the real samples with no permission |
| Visualizer frames stamped with the time they are heard | Sound is processed up to a second before it plays; stamping by arrival would show the music early |
| Visualizers drawn with Compose `Canvas` | Bars, rings and lines at screen rate are well within it; redraw is driven from the draw phase, not recomposition |
| A chosen accent is adjusted, never refused | Any colour can be picked; contrast is kept by moving it only as far as needed |
| A theme's ambience is drawn into one layer that is laid on at a fixed, small opacity | The rule "never more than 0.16 of the background" then holds whatever is drawn and however marks overlap, and one script can check every theme's text against it. The price: an ambience cannot be made stronger for one theme without a new rule, and a full-screen layer is composited on every frame it moves |
| Theme ambience on by default, and standing still rather than gone when movement is off | The themes are named for it; it is faint by rule and stops by itself with animations off, reduced motion, battery saver, heat or heavy work. Standing still keeps the theme's look without a single frame asked for. The price: with reduced motion a still pattern remains behind the screens until the setting is switched off |
| One shade over the whole background picture, decided by its worst part | Readable words are promised, not hoped for: the figure comes from a tested rule and holds wherever a word happens to lie. The price: one bright corner dims the whole picture, and a picture that fights the theme is mostly covered. A shade that followed the picture from place to place would show more of it and could promise less |
| A background picture takes the ambience's place | Text over each was checked alone; both at once would be a third case nobody checked. The price: no embers over one's own picture |
| The background picture is kept by its address and Android's read permission, never copied | "Original media is never modified" and nothing of the user's is duplicated in Drifter's storage; removing it leaves nothing behind. The price: a picture that is moved or deleted is gone from Drifter too, and Settings can only say so |
| Drifter's text size is a factor on the phone's font size, applied through the density | One place, every text follows, and the phone's own setting keeps working on top of it. Capped at twice the normal size together: that is what the screens were checked at. The price: at 100 % it is the phone's size, not a size of Drifter's choosing, and widgets and notifications are outside it |
| The full-screen visualizer takes Now Playing's place instead of lying over it | Nothing covered stays pressable or readable by a screen reader, and one frame loop serves both. The price: Now Playing's controls are not on screen while it is open |
| Saved looks as one string in DataStore, written by a tested codec, not a database table | They are settings, a dozen at most, read and written whole; a table would have been a migration for a list nothing queries. The price: the list is rewritten on every change, and a damaged string loses what cannot be read of it |
| A saved look refers to its background picture; the read access is kept while anything refers to it | Nothing of the user's is copied into Drifter, and a look stays whole for as long as the picture exists. The price: Drifter holds read access to pictures that are only in saved looks, until those looks are deleted |
| A name that is taken is refused in the dialog; only a name Drifter offers itself gets a number | The user's own word is never changed behind their back. The price: one more thing a dialog can say no to |
| A track's picture address is its album's with the track named in it, not an address of Drifter's own | One string goes everywhere a track's picture went before (the database's mapper, the queue, the saved snapshots, the widget, the session) and nothing outside Drifter has to understand it: Android goes by the path and gives the album's picture as it always did. The price: it leans on Android ignoring what follows the path (tested on the emulators where files can be added), and outside Drifter a track without a cover of its own still gets the album's |
| A track without a cover borrows its album's picture only if its file names an album | Without an album tag the "album" is the folder, and its picture is another song's: that was the fault. The price: such a song shows no picture even where a cover image lies in its folder |
| Every Settings row is handed over with the words it is found by | A setting cannot be drawn without being findable, and the rows with a name and a description are found by exactly what they show. The price: the screen is put together through Drifter's own small builder instead of the list's, and a row drawn its own way has its words written beside it |
| A dragged queue row is a copy over the list, and the player's order changes once, when it is let go | The copy stays under the finger whatever the list does, also while the list scrolls the row's own place out of sight, and the player is asked for one move instead of one for every row passed. The price: the other rows do not make room while the row is carried; a line shows the place instead |
| A project's picture is worked out and read each time it is listed, never stored | A project stays a small text file that refers to its sources, nothing has to be kept in step when a clip is trimmed or replaced, and nothing is left behind when a project is deleted. The price: a file is opened for each project when a list is first shown (two at a time, then from memory), and a project whose source has gone has only its sign |
| Before Android 12 the widget's rounded background is a picture drawn by Drifter, not a tinted shape | The picture carries the exact colour and opacity the widget's settings ask for; a tint laid on a shape through a widget's views cannot be see-through there. The price: a picture is sent with every update of the widget on those versions, and where the widget's place is larger than the size its layout was chosen for, the corners are stretched with it |
| A sound project takes a file chosen again only if it decodes to exactly the rate, channels and frames the edit was made from | An edit counts frames in its files: a sound that is nearly the same would move every cut without saying so, and "original media is never modified" leaves no way to make it fit. The price: a file that was re-encoded, trimmed or re-tagged into another length cannot be taken, and two different sounds of exactly the same kind and length cannot be told apart |
| An export is queued from the view model's scope, with a callback to the screen | Pressing Export is a promise; the screen that took the press may be gone a moment later, and with it anything running in its scope. The price: the view model calls back into a screen that may have left, so the callback may only change state that outlives the screen |
| The fade at pause and play is the player's volume moved by the clock, in the player the session is given | The audio processors work on sound up to a second before it is heard, so only the volume can fade what is heard now; in a wrapper it reaches every pause that is asked for and none the player makes itself. The price: the volume changes in steps of a hundredth of a second, not sample by sample, and a pause takes effect one fade later than it was asked |
| The screens say "paused" from the press, for a second and a half, whatever the player says | The button must not flip back while the sound goes down, and a second press must mean Play. The price: if something else starts the music again within that time, the screens say so only when it is over |
| A marker belongs to the sound that begins at it | One rule says what every edit does to a marker: it goes with its sound when that is cut away and moves with it otherwise, so a marker named "Chorus" is still at the chorus after any cut before it. The price: cutting a part out takes the markers inside it along (Undo brings them back), and a marker cannot be kept at a fixed time |
| Markers live in the edit, identified by their frame | They are undone, redone and saved with the edit without a second history, and no ids have to be kept unique across undo. The price: two markers cannot share a place, and they are not written into exported files |
| A frame step in the editor goes by the clip's own file, not by one rate for the project | A project has no frame rate until it is exported, and a step should show the next picture there is: the file's. One tested rule carries speed, a trimmed start and joins. The price: the figure is the file's stated rate, so a file with unevenly spaced frames can show a picture twice or skip one, and a file not read yet is counted at thirty |
| The paused preview's playhead is where it was put, not where the player says | A step, a slider and a tap all put it somewhere exact; the player's report lags a seek and would undo a quick second step. The price: at the very end the playhead reads the end while the player rests a moment before it |
| The time left for an export is the rest at its average pace since it began, said in minutes | An average over the whole export does not jump with every report, needs nothing remembered but two figures and two times, and is honest about what it is. The price: after a slow start it stays too high for a while, a project whose later clips are much heavier than its first is underestimated until they are reached, and nothing is said in the first seconds |
| Performance modes govern decoration only | That is all that can be offered honestly today: nothing else in the app has a cheaper and a dearer way of being done. A mode that claimed more would be a setting that does nothing |
| The phone's battery saver and a hot phone overrule every mode | The user's choice here is about looks; the phone's state is about the phone |
| WorkManager's two permissions removed | They arrive with Glance and nothing Drifter schedules needs them; kept at first because removal could not be tested, removed once the widget tests ran on emulators of every supported Android version and passed without them |
| Export service starts itself in the foreground on Android 15+, not through `ServiceCompat` | `ServiceCompat` drops foreground-service types newer than Android 14, and a start without a type is refused |
| Shuffle order corrected after an add, in a `ForwardingPlayer`, not a custom `ShuffleOrder` | Only public API (`setShuffleOrder`, `DefaultShuffleOrder(int[], long)`); the wrapper sees the index of the add and the current track, which a shuffle order does not |
| The minified build is walked through from outside by a script, not tested from inside | The tests reach into classes that minifying removes; rules that kept them all would test another app than the one published. A walk through `adb` needs nothing kept and uses the app as a person would. The price: it reaches only what can be done and seen from outside without a file chooser, and it has to be kept in step with the first screens' words |
| One emulator job per Android version | The first run on other versions found a defect that had been there since phase 8 (no export on Android 15+); one version tested is one version known |
| Merged manifest checked against a written list in CI | Libraries add permissions and components silently; the list makes every addition a decision |
| A finished export is opened before it is saved | "The encoder ended without an error" is not "the file plays" |
| Lint fails the build on errors; version-reminder checks are off | Errors are real defects; the toolchain is pinned on purpose (§6) |
| Emulator started by a script of the SDK's own tools, not a third-party action | Nothing new to trust in CI; the same script runs on any Linux machine |
| The emulator job may fail without failing the run | An emulator that will not boot is not a fault in the app and must not hold back the APK; the price is that its log has to be read |
| Instrumentation tests start the real application | A Hilt test application would skip `DrifterApplication.onCreate`, which is part of what has never run |
| Test media generated in the test | No binary files in the repository, no downloads, and the expected length and samples are known exactly |
| Tab labels stop growing at 130 % font size | Four tabs share the width; larger, two of them showed the same first word. Everything else scales fully |

## 28. Remaining development tasks

The fifteen phases are finished; this is what they left. The owner's instruction since
then: fix the gaps, then build the Video Editor's tools, the Music Editor's tools, the
players' features and the looks, in that order. **`documentation/roadmap.md` is the
order of work and says what is done**; the list below is the full inventory, ordered by
when each thing was found. Done so far (stage A1): WorkManager's permissions removed,
emulator runs on Android 8.0 to 16 and a small screen, play next under shuffle, saved
pitch, resume on next/previous video, picture-in-picture's source rectangle. Next: the
toolchain upgrade (item 3) is done too, and most of stage A3 (see the roadmap). Stage C1
(the Video Editor's tools: clip volume, fades, speed, turn, flip, crop, fades between
clips, text) is done. Stage C2 (the Music Editor's tools) is under way: FLAC output,
tempo and pitch, the equalizer on an edit, smoothing at cuts, joining files and a second
sound under the first are done, which is stage C2 as the owner named it (OGG output is
left: possible, not built). Stage C3, the players' features, is under way: the fade
between tracks, loudness from ReplayGain tags, video playlists and the kept subtitle
timing (database version 5), track details edited in Drifter (version 6) and albums
renamed as a whole (version 7), and for the video player a sleep timer, steps of one
frame and a picture saved as a new file are done: stage C3 is done as the owner named it.
Stage D (the known problems that can be fixed from here; see the roadmap) came before the
last of those. Stage C4, the looks, is done as the owner named it: the four remaining
visualizer styles, theme ambience, a background picture of the user's, a text size of
Drifter's own, the visualizer with the screen to itself and saved looks. **With it the
four building stages the owner named are each done as a first version.** What the roadmap
held that could be done from here is done: rounded widget corners on Android 8 to 11
(D1.10) and D1.13 (a search in Settings, each track's own cover, dragging in the
queue and a picture beside each saved project). What is left is the
inventory below, taken in the specification's order of priority. Done from it since:
a sound project's moved file can be chosen again (§12), a fade at pause and play and bookmarks in the music player (§10), markers in the Music Editor (§12), steps of one frame in the Video Editor (§13), the time left for a running export (§16), renaming a bookmark (§10), a level meter for the Music Editor's preview and MP3 files made by Drifter's own encoder (§12; the owner's word of 2026-12-31: build our own, everything original), and in that encoder short windows for sharp starts and two sides said as sum and difference where they are alike; a title, artist and album written into every exported sound file, M4A included (§12), with an MP3's tag in the form Android reads rightly; the end of a sound kept in M4A files and in video exports (§12); the look Drifter came with gone back to in one step (§15); a cover picture in exported MP3, FLAC and M4A files (§12).

1. Done 2026-12-29: first CI build green (github.com/AceGears/Drifter, Actions "Build").
2. Install on a device; walk the checklist in `documentation/feature-completion.md`.
   Expect runtime bugs of the kinds an emulator cannot show (real codecs, Bluetooth,
   microphone, camera, launchers, and everything judged by eye and ear).
3. Done 2026-12-29: toolchain at current stable (§5, §6), deprecated APIs replaced. Left
   from it: Kotlin 2.5; Room 3; targetSdk 37, blocked on the decoder failure in §6.
4. Phase 5 leftovers (play next under shuffle, saved pitch, a fade between tracks and a fade at pause and play are done): a crossfade in which two tracks are heard at once, parametric EQ (loudness from ReplayGain tags is done; measuring untagged files is not), virtual
   surround, per-output presets, Now Playing swipe gestures, carousel fine-tuning settings.
5. Phase 6 leftovers: Android Auto voice search; smoother widget progress (rounded
   widget corners on Android 8–11 are done); widget layout thresholds tuned on real
   launchers.
6. Phase 7 leftovers: picture enhancement (spec §7.7), (video playlists and the kept
   subtitle timing are done; drag-and-drop order and adding several videos at once are not),
   multi-select, background audio for video, chapters,
   thumbnail seek preview, audio delay, subtitle fonts,
   partial media access on Android 14+.
7. Phase 8 leftovers: project thumbnails; multi-clip projects on screen; audio-file
   conversion and more output formats (with phase 9); exact bitrate/frame-rate fields;
   resuming an interrupted export; copying a clip without re-encoding where nothing
   is changed (every export encodes anew, §13).
8. Phase 9 leftovers (most of spec §6.3; FLAC output, tempo and pitch and an equalizer
   for the whole sound, smoothing at cuts, joining files at the end
   one sound mixed under the edit and markers are done): more tracks than that, long crossfades, other effects, compression, a meter for each track; OGG output; for MP3 files mixed blocks, intensity stereo, the lower sample rates, an Info frame, and the weighing by ear switched on once somebody has listened; year, genre and track number in exported files (title, artist and album are done in all four kinds, a cover picture in MP3, FLAC and M4A); (an M4A file that says where its sound begins and ends was tried and dropped: Android 16 and 9 mishandle one, §12); M4A bitrate for recordings (choosing a sound project's moved
   file again is done).
9. Phase 10 leftovers (most of spec §8): more tracks and layers, images and slideshows,
   transitions, effects, text and overlays, speed, crop/rotate/flip, clip volume and fades,
   background music and voice-over, colour, stabilisation, keyframes, pinch
   zoom, drag-and-drop arranging, timeline waveforms, proxies, project thumbnails.
10. Phase 11 leftovers: app (internal) sound in screen recordings, floating controls,
   touch marks, following rotation, save-folder choice; camera frame rate, bitrate,
   stabilisation, pinch zoom, switching while recording; speech on a video timeline,
   per-sentence pauses.
11. Phase 12 leftovers (the four remaining styles, theme ambience, a background picture,
   a text size, the full-screen visualizer, saved looks and going back to the first
   look in one step are done):
   fonts; per-output
   visualizer timing.
12. Phase 13 leftovers: everything that needs a device (TalkBack, keyboard, every
   performance, battery, memory and thermal measurement); performance modes that reach beyond decoration (preview quality, encoder
   choices, thread counts); 48 dp buttons in the small widget layouts (needs a launcher);
   voice search (lint's
   `MissingIntentFilterForMediaSearch` is switched off until it exists).
13. Phase 14 leftovers: tests for picture in picture and for more of what the
   lyrics, subtitle options and Video Editor do (the equalizer is measured, §10); the largest-font-size check on the dialogs
   `LargeTextDialogsTest` does not open and on the pages no test reaches (eleven dialogs, sheets and the export setup are checked, §21); the four library tests on Android 8.0 and 9;
   making the emulator jobs blocking once they have shown themselves steady; everything in spec §21 that needs hardware or
   a person (Bluetooth, headphones, recorders, speech, HDR, real codecs, launchers, Android
   Auto, TalkBack, and every measurement).
14. Phase 15 leftovers: more of the minified build than the walk through it reaches
   (editing, export, recording, widgets; the tests cannot run against it, §22); a release signing key and a signed release (the owner's to create); the
   installation guide followed by someone on a phone.
15. A stable debug signing key for CI (offered, deferred by the owner): until then each new
   build must be installed after uninstalling the previous one.
