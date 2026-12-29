# Known limitations

Updated 2026-12-29 (UTC).

## About this build

- **The app builds but has never been run.** It was written in a workspace with no
  Android SDK; GitHub Actions compiled it and produced the debug APK. Nothing has run on a
  device or emulator, so every behaviour that depends on Android is unverified. Expect
  runtime bugs on first use.
- **One of the four modes is not built.** The Video Editor shows a "Not built yet" screen
  and contains no controls. The Music Editor is a first, single-track version.
- **The toolchain is one generation behind** on purpose (see `CLAUDE.md` §6).
- No performance, battery, memory or thermal figure has been measured.

## Music Player

- "Play next" does not place the track next when shuffle is on: ExoPlayer's default
  shuffle order inserts new items at a random point. A custom shuffle order fixes this.
- Very large libraries are loaded as whole lists, not paged. Expected to be acceptable to
  tens of thousands of tracks; not measured.
- Genre, album artist, bitrate and disc number are only available from MediaStore on
  Android 11 and newer. On Android 8–10 the Genres tab is empty and says why.
- Album artwork is whatever the system's media library provides for the album. Embedded
  per-track artwork and custom artwork are not read yet.
- The library is "all music MediaStore lists, minus excluded folders". Choosing specific
  folders to include is not implemented.
- Formats: Drifter plays what Media3 ExoPlayer plays without extensions. WMA, APE, AIFF,
  DSD and MIDI are not supported; ALAC, AC-3, E-AC-3 and DTS depend on the device's
  decoders. See `documentation/format-compatibility.md`.
- Queue reordering is by up/down buttons; drag and drop is not implemented.
- The ten carousel styles were written without ever being seen on a screen. Expect some to
  need tuning (overlap, rotation direction, the reflection).
- Audio enhancement works on 16-bit mono and stereo audio. Surround and high-resolution
  output play, but unprocessed. There is no crossfade, ReplayGain, virtual surround or
  parametric equalizer yet, and presets are not per output device.
- Pitch is not remembered between sessions. The sleep timer stops if the app process is
  killed while paused.
- Lyrics files (.lrc) sitting beside the music are not picked up automatically: Android
  does not let a music app read non-media files there without all-files access. Import
  them, or use lyrics embedded in the file. Embedded lyrics are found when a track first
  plays, not during the library scan.
- Imported playlists match tracks by full path, then by file name if exactly one track has
  that name. Relative paths cannot be resolved because the picker does not reveal where
  the playlist file lives.
- Hiding a track hides it inside Drifter only. Deleting, renaming, moving and tag editing
  are not implemented.
- Settings are not searchable yet.
- The system is told not to back up or transfer Drifter's data (see `CLAUDE.md` §18).

## Video Player

- Never run on a device: the layout of the controls, every gesture and picture-in-picture
  are untried.
- A video does not keep playing with the screen off or the app in the background; it pauses.
  Picture-in-picture is the way to keep it going while using another app.
- When Android offers "Select photos and videos" and you choose only some, Drifter treats
  that as no access. It needs access to all videos.
- "Movies" is every video of 40 minutes or more; Drifter has no way to know what a film is.
- Continue-watching applies to the video you open. Videos reached with next/previous, or
  that follow automatically, start from their beginning.
- The seek bar and the sideways swipe move the picture when you let go, not while dragging,
  and there is no thumbnail preview.
- Subtitle timing follows the player's position, which is refreshed five times a second, so
  a line can appear up to 0.2 s late.
- Built-in subtitles are shown as plain text in Drifter's style. Picture subtitles (PGS,
  VobSub) are not shown, and built-in subtitles cannot be delayed.
- A subtitle file has to be chosen by hand once per video: Android does not let an app look
  for it beside the video. Its timing delay is not remembered. ASS/SSA files lose their
  styling and positioning.
- If a video's sound is in a format the phone cannot decode (AC-3 and DTS are common in
  MKV files), the picture plays silently and the player says so.
- The brightness gesture starts from 50% the first time, because an app cannot read the
  system brightness reliably. Brightness returns to the system's setting on leaving.
- Thumbnails are the system's, fetched as you scroll and kept in memory only.
- No picture adjustments (brightness, contrast, colour), no screenshots, chapters,
  frame-by-frame stepping, sleep timer, video playlists or audio delay yet.
- Formats: see `documentation/format-compatibility.md`. WMV and OGV (Theora) do not play.

## Music Editor and voice recorder

- Never run on a device. The waveform, the gestures, preview playback, the encoder and the
  recorder are all untried.
- One sound at a time. No multi-track mixing, no joining of several files, no effects, no
  speed or pitch change, no markers. These are most of the specification's list.
- Opening a sound decodes it to working storage first: about 10 MB per minute of stereo.
  Sounds longer than 30 minutes are refused for now. Surround sound is opened as its front
  left and right channels only.
- The sample rate and channel count of the source are kept; they cannot be converted.
- Edits are exact to the sample, but there is no smoothing at cut points, so a cut in the
  middle of a loud passage can click. A short fade either side hides it.
- A fade applied over an earlier fade is drawn as a straight line between its end values,
  which is close to, but not exactly, the two fades multiplied.
- The playhead shown during preview is corrected for the sound still in the output buffer,
  but can be off by a few hundredths of a second. Dragging the playhead slider while
  playing restarts playback at each step.
- A project is tied to the exact file it was made from. If the file changes or cannot be
  read, the project says so and cannot be opened; there is no relinking for sound projects
  yet.
- Export is M4A (AAC) or 16-bit WAV. No MP3, FLAC or OGG; no tags or artwork are written.
  If the phone's AAC encoder refuses a sample rate, the export fails and suggests WAV.
- Voice recorder: on Android 8–9 recordings are saved in Drifter's own folder on shared
  storage, not in Music, and are not listed in the music library. M4A recordings are
  encoded after Stop, which takes a moment. Whether stereo recording, 48 kHz and noise
  suppression work depends on the phone.
- A recording that fails part-way (another app takes the microphone, storage fills) stops
  and shows as paused, with what was recorded still there to save.

## Exporting and projects

- No export has ever been run: this code was compiled, not tried. Which sizes, codecs and
  bitrates a phone's encoder accepts is decided by the phone; where it refuses, Drifter
  asks for the nearest it supports, and otherwise reports the failure.
- Only one video per export from the Video tab, and one sound per export from the Music
  Editor. There is no way yet to join clips.
- Output is MP4 (H.264 or H.265 with AAC sound), M4A (AAC) or, from the Music Editor, WAV.
  No MP3, FLAC, OGG, MKV or WebM output.
- Trimming re-encodes the video. A video is copied without re-encoding only when its
  length, size and format are all left as they are.
- The part to keep is chosen with a slider and one-second buttons, without a preview of the
  picture. Precise, previewed trimming comes with the Video Editor.
- The size estimate is rough. The quality levels are bitrate targets worked out for 30
  frames a second; there are no fields for an exact bitrate or frame rate.
- HDR videos: what happens when the chosen format cannot carry HDR depends on the phone.
- An export needs about twice the size of the result in free space while it runs, because
  the file is written to working storage and then copied to where it is kept.
- Android 15 and later stop this kind of background work after six hours in a day; an
  export still running then is marked interrupted.
- If the app is killed during an export, the export is lost and marked interrupted; it can
  be run again from the list but does not resume where it stopped.
- "Export again" always saves to Drifter's own folder, also when the first run went to a
  place you chose. On Android 8–9 it is not available; start a new export instead.
- Without the notification permission an export still runs, but its progress notification
  is not shown.
- A sound file saved to a place you chose can only be played from the exports list if that
  place is part of the music library.
- Projects have no thumbnails, and a project is one clip with its export settings.

## Widget and Android Auto

- The widget has never been placed on a home screen. Which of the five layouts a launcher
  gets at each size is decided from the width and height it reports; the thresholds
  (200 dp wide, 100 dp and 220 dp tall) are estimates and may be wrong on One UI Home.
- On Android 8–11 the widget and its play button have square corners, whatever the corner
  setting says. Rounded widget corners need Android 12.
- The progress bar moves when playback changes and every 10 seconds while playing, not
  smoothly. Standard widgets cannot animate continuously.
- When Drifter is not running, a widget button first has to start the player and wait for
  the saved queue (up to 4 seconds; after that the press is dropped). Starting playback
  this way depends on Android allowing it after a widget tap, which is documented but has
  not been tried on a device.
- The preview in widget settings is drawn by the settings screen, at one size. It follows
  every setting but is not the launcher's rendering.
- Shuffle, repeat and favorite appear only at 4 × 2 and 4 × 4.
- A new widget shows "Tap to choose music" until something has been played once.
- Android Auto: browsing only, no voice search. Categories, artists and playlists have no artwork; albums and tracks do.
  A sideloaded build is hidden by Android Auto until "Unknown sources" is enabled in its
  developer settings.

## Platform limits that will remain

- Reading the library needs the audio permission; without it the Music tab can only
  explain and ask.
- Media notifications, lock-screen controls and Bluetooth behaviour are drawn by the
  system and differ between Android versions and One UI releases.
