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
- Local-first: no account, no ads, no analytics, no network permission.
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
  User state (favourites, play counts, hidden flags, playlists) is in separate tables keyed
  by track id, so a rescan never destroys it.

## 4. Project structure

| Module | Kind | Contents |
|---|---|---|
| `:app` | Android app | Application, `MainActivity`, `DrifterRoot` (pager, bottom bar, overlays) |
| `:core:model` | Kotlin/JVM | `Track`, `Album`, `AppMode`, … |
| `:core:common` | Kotlin/JVM | `LibraryDiffer`, `FolderFilter`, `SortKeys`, `DuplicateFinder`, `TimeFormat`, `M3u`, `PlaylistMatcher`, `LrcParser`, `EmbeddedLyrics`, `DominantColor`, `AccentColors`, `QueueSnapshot`, `NowPlayingSnapshot`, `BrowseIds`, `VideoResume`, `VideoLibrary`, `VideoFrame`, `VideoGestures`, `SubtitleParser`, `SubtitleTrack`, `SubtitleText`, `Project`, `ProjectEditor`, `EditHistory`, `Timeline`, `TimelineLayout`, `ProjectCodec`, `MiniJson`, `ExportPlan`, `FileNames`, `AudioEdit`, `AudioEditor`, `AudioRenderer`, `AudioAnalysis`, `PeakBuilder`, `EditedWaveform`, `Wav`, `SpeechText`, `SpeechVoices`, `CapturePlan`, `RecordingClock` + tests |
| `:core:designsystem` | Android lib | `ThemeSpec`, `ThemeCatalog` (12 themes), `DrifterTheme`, `DrifterIcons`, `Artwork`, `BackStack`, shared components |
| `:core:database` | Android lib | Room database, DAOs, entity ↔ model mappers |
| `:core:datastore` | Android lib | `UserPreferences`, `UserPreferencesRepository` |
| `:media:dsp` | Kotlin/JVM | `BiquadDesign`, `EffectChain`, `EffectSettings`, `EqPresets`, `Fft`, `AudioAnalyzer`, `VisualizerSmoother`, `VisualizerStyle` + tests |
| `:media:library` | Android lib | `MediaStoreAudioSource`, `LibrarySyncer`, `MusicRepository`, `LyricsRepository`, `VideoRepository` |
| `:media:playback` | Android lib | `PlaybackService`, `QueueStore`, `PlayerConnection`, `AudioEffectsController`, `EffectsAudioProcessor`, `VisualizerTap`, `NowPlayingStore`, `LibraryBrowser`, `VideoPlayerController`, `ProjectPreview` |
| `:media:export` | Android lib | `ProjectStore`, `ExportEngine` (Transformer), `ExportCoordinator`, `ExportService`, `ExportRepository`, `MediaOutput`, `PcmStore` (decoder and cache), `EditPlayer`, `AudioEditExporter`, `VoiceRecorder`, `RecorderService`, `RecordingSaver` |
| `:media:capture` | Android lib | `SpeechMaker` (text-to-speech), `ScreenRecorder`, `ScreenRecorderService` |
| `:feature:musicplayer` | Android lib | Carousel home, library, search, mini player, Now Playing, queue, equalizer, lyrics |
| `:feature:settings` | Android lib | Settings screen |
| `:feature:widgets` | Android lib | `DrifterWidget` (Glance), widget actions, `WidgetSettings`, `WidgetConfigActivity`, `WidgetUpdater` |
| `:feature:videoplayer` | Android lib | `VideoMode` (library), `VideoPlayerScreen`, controls, sheets, gesture layer, subtitle overlay, `VideoPip` |
| `:feature:export` | Android lib | `ExportSetupScreen`, `ExportsScreen` and their view models |
| `:feature:musiceditor` | Android lib | `MusicEditorMode` (home, library picker), `AudioEditorScreen`, `WaveformView`, `RecorderScreen` and their view models |
| `:feature:videoeditor` | Android lib | `VideoEditorMode` (home), `VideoPicker`, `VideoEditorScreen`, `VideoEditorControls`, `TimelineStrip`, `VideoSources` and their view models |
| `:feature:capture` | Android lib | `TextToSpeechScreen`, `ScreenRecorderScreen`, `CameraRecorderScreen` (CameraX lives in its view model) |
| `:feature:visualizer` | Android lib | `rememberMusicVisualizer`, `MusicVisualizer`, `VisualizerSurface` (the drawing of every style) |

There are no empty modules.

## 5. Technology stack

Kotlin 2.2.20 · AGP 8.13.2 · Gradle 8.14.3 · compileSdk/targetSdk 36 · minSdk 26 ·
Jetpack Compose (BOM 2025.08.00, Material 3) · Media3 1.8.0 (ExoPlayer, session, transformer, effect) ·
Room 2.8.0 · DataStore 1.1.7 · Glance appwidget 1.1.1 · CameraX 1.4.2 · Hilt 2.57.2 with KSP 2.2.20-2.0.4 · Coil 3.3.0 ·
coroutines 1.10.2 · JUnit 4.13.2.

## 6. Dependency management

- Every version is in `gradle/libs.versions.toml`. Nothing is versioned in a module.
- This toolchain is deliberately one generation behind (the current AGP is 9.x). It was
  chosen because the first version of the project was written where it could not be
  compiled, and every version here is known to exist and to work with the others.
  **Upgrade to the current stable toolchain is the first task after the first green build.**
- Before adding a dependency: check it is maintained, check its licence, add it to
  `documentation/third-party-licenses.md`.

## 7. Coding standards

- Kotlin official style. No file over ~400 lines; split by responsibility.
- Structured concurrency only: `viewModelScope`, or a `SupervisorJob` scope owned by a
  `@Singleton`. No `GlobalScope`.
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
- Messages (the snackbar) are drawn above the overlays, not inside the scaffold.
- The activity handles orientation and size changes itself (`configChanges`), so rotating
  or entering picture-in-picture does not rebuild it.
- Inside the Music Player: home (carousel) → library (opened at a tab) → collection; search.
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
- A track that fails to play is skipped; after five failures in a row playback stops.
- `PlayerConnection` publishes `PlaybackUiState` and, separately, the position (polled at
  2 Hz only while playing; 20 Hz while an A–B loop is active). It also owns the sleep timer
  and the A–B loop.
- Audio enhancement is software, not hardware effects: `EffectsAudioProcessor` runs
  `EffectChain` (preamp → 10-band EQ → bass/treble shelves → mono/width → balance →
  limiter) inside ExoPlayer's audio sink, ahead of ExoPlayer's own speed/pitch processing.
  It handles 16-bit mono/stereo; anything else passes through unprocessed.
  `AudioEffectsController` holds the settings: the UI writes, the audio thread reads a
  volatile snapshot, and changes are saved 400 ms after the last one.
- The same processor feeds the visualizers: after the effects, the samples go to an
  `AudioAnalyzer` (pure, `:media:dsp`) owned through `VisualizerTap`. This is audio-thread
  code: no allocation, no locks, no waiting. While no visualizer is on screen only the
  analyser's clock is advanced (`skip`), nothing is analysed. See §15.
- Lyrics found in a file's tags are stored when the track first plays; imported and typed
  lyrics live in the `lyrics` table. Audio files are never written.

## 11. Video playback architecture

- `VideoPlayerController` (`@Singleton`, in `:media:playback`) owns a second ExoPlayer,
  separate from the music service. It is created when a video is opened and released when
  the player closes. There is **no service**: video pauses when the activity stops, and
  picture-in-picture is how it keeps playing alongside other apps.
- Screens never see ExoPlayer. They read `state`, `positionMs` (5 Hz while playing, 20 Hz
  during an A–B loop), `cues` and `abRepeat`, call the controller's functions through
  `VideoPlayerViewModel`, and hand over a `SurfaceView` with `attach`/`detach`.
- The video list is **not** in Room. `VideoRepository` reads MediaStore into memory and
  re-reads on change; Room's `video_state` table holds only what the user did (position,
  completed, last played, favourite, hidden, chosen subtitle file), keyed by video id.
- Progress is saved by the controller: on pause, on moving to another video, at the end,
  on close and every 5 s. `VideoResume` (pure, tested) decides where to start and what
  "finished" means.
- Picture size, zoom and pan are one calculation, `VideoFrame.place` (pure, tested); the
  `SurfaceView` is laid out at the resulting rectangle. Never use `graphicsLayer` on it.
- Gestures: `Modifier.videoGestures` (taps, then drags and pinch, in that order so a drag
  cancels a pending tap). The arithmetic is in `VideoGestures` (pure, tested).
- Subtitles are always drawn by Drifter in the user's style (`SubtitleOverlay`): text cues
  from the file's own track arrive through `onCues`; a picked file is parsed by
  `SubtitleParser` and looked up by `SubtitleTrack.activeAt`. Media3's `SubtitleView` is
  not used. Subtitle text never leaves the device.
- Picture-in-picture: `VideoPip` builds the params; `MainActivity` reports the mode through
  `PictureInPictureState` and enters on leave for Android 8–11 (12+ auto-enters).
- Decoder: device default with `setEnableDecoderFallback(true)`; no bundled decoders.

## 12. Audio editing architecture

- A Music Editor project is a `Project` of kind AUDIO whose `audioEdit` is set: an
  `AudioEdit` is an ordered list of `AudioSegment`s, each a range of the one decoded source
  (or silence) with a straight-line loudness ramp and a reversed flag. `AudioEditor` (pure,
  tested) holds every operation; each returns a new edit, and neighbouring pieces that play
  as one are joined again so edits do not pile up fragments. Positions are in frames.
- The source is decoded once by `PcmStore` (MediaExtractor + MediaCodec) to 16-bit samples
  in `cacheDir/pcm`, with min/max peaks per 256 frames beside it. The key is the URI plus
  the file's length. Android may clear this cache; the sound is then decoded again.
  `DecodedAudio.openSource()` gives each user its own memory-mapped reader.
- `AudioRenderer` (pure, tested) turns any stretch of an edit into samples. Preview
  (`EditPlayer`, an `AudioTrack` fed from a thread), export (`AudioEditExporter`: WAV
  written directly, M4A through MediaCodec AAC and MediaMuxer) and normalize all use it,
  so what is heard is what is exported.
- `EditedWaveform.columns` maps the source's peaks through the edit for drawing, so the
  waveform follows edits without touching the samples.
- An edit only fits the exact samples it was made from: opening and exporting check the
  sample rate, channel count and frame count and refuse a file that has changed.
- Export of an audio edit goes through the same queue as video (§16); `ExportCoordinator`
  picks `AudioEditExporter` when `project.audioEdit` is set.
- Not built: multi-track, effects, speed/pitch, crossfades, relinking. An effect that
  changes length (speed) will need the segment model extended, not bolted on.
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
- Preview: `ProjectPreview` (`@Singleton`, `:media:playback`), a third ExoPlayer, given the
  clips as a playlist of clipped `MediaItem`s. It is created when a project is shown and
  released when the editor closes. An edit that changes a source or a cut reloads the
  playlist paused; muting does not. Media3's `CompositionPlayer` is **not** used: in 1.8.0
  it is `@RestrictTo(LIBRARY_GROUP)`. Revisit after the toolchain upgrade; it is the way to
  preview effects and transitions.
- The preview is not a render of the export, so the screen reproduces what the export adds:
  the black frame is `ExportPlan.canvas(project)` and the `SurfaceView` is laid out inside
  it at the current clip's shape, as `Presentation` will fit it.
- Export: `ExportEngine` gives every clip of a joined project (or of one with a chosen
  shape) `Presentation.createForWidthAndHeight(canvas, LAYOUT_SCALE_TO_FIT)`, forces a
  silent sound track where the first clip has none, turns a muted clip in a sound-only
  export into a gap, and tone-maps HDR to SDR when joining (API 29+). A single clip in its
  own shape goes the phase 8 way and can still be copied without re-encoding.
- Export settings are edited in export setup, which opens above the editor on the same
  project file. `DrifterRoot` hands the project back (`VideoEditorViewModel.adopt`) when
  export setup is left, so the editor's next save does not undo what was changed there.
- Source files: `VideoSources` reads name, length and picture size, checks that files can
  still be read (a missing one is outlined and can be replaced), and makes timeline stills
  (two at a time, 12 MB cache). Picked files are kept by persistable read permission.
- The editor's view model keeps the open project's id in `SavedStateHandle`, so the project
  is reopened after process death.
- Not built: more tracks, images, text, overlays, effects, transitions, speed, transforms,
  clip volume, colour, stabilisation, keyframes, proxies. Effects need a real preview
  (`CompositionPlayer`), and more tracks need the `Project` model extended: `clips` is one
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
  `DrawScope` functions; adding one is an enum entry and a function.
- **Resting.** No acquire → no analysis. Style is OFF when animations are off, reduced
  motion is on, the battery saver is on, or the format cannot be read (not 16-bit mono or
  stereo).
- Not built: theme ambience (embers, stars, particles), a full-screen visualizer, the four
  remaining styles. Particles in quantity would be the first reason to leave Compose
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
  the file. Deleting a project deletes those files only.
- Exporting: `ExportRepository.enqueue` stores the request (the project as JSON, the file
  name, an optional destination document) as a `QUEUED` row in the `exports` table and
  starts `ExportService`. The service (foreground; `mediaProcessing` on Android 15+,
  `dataSync` before; wake lock; not exported) calls `ExportCoordinator.runQueue`, which
  runs rows oldest first: free-space check → `ExportEngine` (Media3 Transformer, on the
  main thread, progress polled twice a second) writes to `cacheDir/export-tmp` →
  `MediaOutput` copies it into a new MediaStore entry (`Movies/Drifter`, `Music/Drifter`,
  pending until complete) or into the document the user created → the row becomes `DONE`,
  `FAILED`, `CANCELLED` or `INTERRUPTED`.
- A project of several clips, or one with a chosen picture shape, is exported in one
  picture size, `ExportPlan.canvas` (pure, tested): the first clip's shape or the chosen
  one, as large as the largest clip or the smaller size chosen, even sides, long side at
  most 3840.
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
  until Save.
- Widgets are created by the system, not Hilt: dependencies come from `WidgetEntryPoint`.
- Artwork is decoded on IO at no more than 360 px and shaped in software; it is fitted,
  never cropped, except that the circle shape shows the centred square.
- Android Auto: `LibraryBrowser` serves the browse tree (ids in `BrowseIds`); when Auto asks
  to play one track, `onSetMediaItems` queues the list that track was browsed from.

## 18. Storage management

- Read access only, through MediaStore (`READ_MEDIA_AUDIO` and `READ_MEDIA_VIDEO`, or
  `READ_EXTERNAL_STORAGE` up to Android 12), each asked for by the mode that needs it. No
  broad storage permission.
- A subtitle file is opened through the system picker; Drifter keeps read access to that
  one document (persistable URI permission) so it can be reopened with the video.
- Writing: only new files, from an export or a recording. Either a new MediaStore entry in
  `Movies/Drifter` or `Music/Drifter` (Android 10+, no permission needed), or a document
  the user created with the system picker. No write-storage permission is requested.
- Private storage: `filesDir/projects` (project files), `filesDir/recordings` (a voice
  recording in progress), `filesDir/captures` (a screen or camera recording in progress),
  `cacheDir/export-tmp` (the export being written), `cacheDir/pcm` (sounds decoded for
  editing) and `cacheDir/tts` (speech being made, removed when done). `export-tmp` and
  `pcm` are "working files" on the Exports screen and can be removed there.
- Files are never copied; a `Track` carries the content URI of the original.
- Playlist import/export uses the Storage Access Framework, so no extra permission.
- System backup and device transfer are switched off: rows are keyed by this device's
  MediaStore ids. A portable backup is a later feature.

## 19. Performance requirements

Targets are in spec §16. **None has been measured.** Design choices made for them so far:
incremental scan (only changed rows are written), position updates isolated to the
components that show them, list keys and content types on every lazy list, queue writes
conflated, visualizers that analyse only while shown and redraw without recomposing.

## 20. Security requirements

- No network permission.
- Exported components, each because the system must reach it: the launcher activity; the
  media service (controller allow-list in `onConnect`); Media3's media-button receiver; the
  widget provider and the widget settings activity. The export, recorder and screen
  recorder services are not exported.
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
  broadcast is limited to this package and received by a receiver that is not exported.
  Widget buttons use Glance's own pending intents, which name this app's components.
- SQL parameters always bound; `LIKE` input escaped.
- Imported playlist and subtitle files are size-capped (4 MB) and parsed leniently; a file
  that cannot be read is reported, never guessed at.
- Release build is minified.

## 21. Accessibility requirements

Spoken descriptions on all controls; state is never shown by colour alone (shuffle and
repeat announce their state, repeat-one changes glyph, the playing queue row is labelled);
gestures always have a button or accessibility-action alternative; text contrast of every
theme is checked by `tools/check-contrast.py` (AA or better), and an accent colour the user
chooses is passed through `AccentColors.derive` (pure, tested for every hue on every
theme's surfaces) so it cannot break that; system "remove animations" is honoured, plus
in-app reduced-motion and animations-off settings, which also switch the visualizers off.
Visualizers are decoration and are hidden from screen readers.

## 22. Testing procedures

- `./gradlew :core:common:test :media:dsp:test` — unit tests for all pure logic.
- `tools/verify-pure.sh` — the same tests on a machine with no access to Maven, using the
  Kotlin compiler and JUnit bundled in a Gradle distribution.
- `tools/static-check.py` — XML well-formedness, version-catalog references, module graph,
  project imports. Not a compiler.
- `tools/check-contrast.py` — theme contrast. `tools/render-icons.py` — icon contact sheet.
- New pure logic is written test-first. Android behaviour needs instrumentation tests,
  which do not exist yet.

## 23. Build instructions

See `documentation/build-and-release.md`. Short form: open in Android Studio, or
`./gradlew :app:assembleDebug`. `.github/workflows/build.yml` builds the debug APK on every
push and uploads it as an artifact; pushes to `main` also publish it as the public
`latest-debug` pre-release (direct download link in the build document).

## 24. Release procedures

See `documentation/build-and-release.md`. No signing configuration is committed.

## 25. Feature implementation status

The full table is `documentation/feature-completion.md`. Vocabulary:

- **verified** — exercised by a test whose result is recorded.
- **implemented, builds** — compiles in CI; never run on a device or emulator.
- **partial** — some of the feature exists; the missing part is named.
- **device-dependent** — can only be confirmed on hardware.
- **pending** — not started. **blocked** — cannot proceed, with the reason.

As of 2026-12-29 (UTC): phases 1–12 are implemented and build in CI; pure logic is verified
(212 tests). Nothing has run on a device. Phases 13–15 are pending.

## 26. Known limitations

See `documentation/known-limitations.md`.

## 27. Technical decisions

| Decision | Reason |
|---|---|
| Conservative toolchain (AGP 8.13.2 / Kotlin 2.2.20) | First build had to succeed without a compile loop (it did) |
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
| Own sample-level audio engine instead of Transformer for sound edits | Fades, reversal, silence and sample-exact cuts, all testable off-device, and one renderer for preview and export |
| Decode the whole source to working storage before editing | Random access to any sample for preview, reversal and waveform; costs space, bounded by a 30-minute limit |
| Record to WAV, convert afterwards | A recording written as plain samples survives a crash and can be repaired from its length |
| Project file format 2 | Adds `audioEdit` and the audio file type; format 1 files still open |
| Video preview with an ExoPlayer playlist, not `CompositionPlayer` | `CompositionPlayer` is library-restricted in Media3 1.8.0; a playlist of clipped items is well-trodden and enough while a join is a straight cut |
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

## 28. Remaining development tasks

1. Done 2026-12-29: first CI build green (github.com/AceGears/Drifter, Actions "Build").
2. Install on a device; walk the checklist in `documentation/feature-completion.md`.
   Expect runtime bugs: this is the first time any of it runs.
3. Upgrade the toolchain to current stable (deferred by the owner in favour of features).
4. Phase 5 leftovers: crossfade, play/pause fades, ReplayGain, parametric EQ, virtual
   surround, per-output presets, Now Playing swipe gestures, carousel fine-tuning settings.
5. Phase 6 leftovers: Android Auto voice search; smoother widget progress; rounded widget
   corners on Android 8–11 (needs shape drawables); widget layout thresholds tuned on real
   launchers.
6. Phase 7 leftovers: picture enhancement (spec §7.7), video playlists and collections,
   multi-select, background audio for video, screenshots, chapters, frame stepping,
   thumbnail seek preview, audio delay, sleep timer, saved subtitle delay, subtitle fonts,
   partial media access on Android 14+.
7. Phase 8 leftovers: project thumbnails; multi-clip projects on screen; audio-file
   conversion and more output formats (with phase 9); exact bitrate/frame-rate fields;
   estimated time; resuming an interrupted export.
8. Phase 9 leftovers (most of spec §6.3): multi-track mixing, joining files, crossfades,
   effects, equalizer, speed and pitch, compression, markers, level meters; MP3/FLAC/OGG
   output, tags and artwork; relinking sound projects; M4A bitrate for recordings.
9. Phase 10 leftovers (most of spec §8): more tracks and layers, images and slideshows,
   transitions, effects, text and overlays, speed, crop/rotate/flip, clip volume and fades,
   background music and voice-over, colour, stabilisation, keyframes, frame stepping, pinch
   zoom, drag-and-drop arranging, timeline waveforms, proxies, project thumbnails.
10. Phase 11 leftovers: app (internal) sound in screen recordings, floating controls,
   touch marks, following rotation, save-folder choice; camera frame rate, bitrate,
   stabilisation, pinch zoom, switching while recording; speech on a video timeline,
   per-sentence pauses.
11. Phase 12 leftovers: theme ambience (embers, stars, particles); four visualizer styles
   (cybernetic, particles, rotating vinyl, light waves); full-screen visualizer; custom
   backgrounds, fonts, font size, saved custom themes, restore defaults; per-output
   visualizer timing.
12. Next: phase 13, security, accessibility and performance. Then 14–15 as in the spec.
13. A stable debug signing key for CI (offered, deferred by the owner): until then each new
   build must be installed after uninstalling the previous one.
