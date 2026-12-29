# Known limitations

Updated 2026-12-29 (UTC).

## About this build

- **The app builds but has never been run.** It was written in a workspace with no
  Android SDK; GitHub Actions compiled it and produced the debug APK. Nothing has run on a
  device or emulator, so every behaviour that depends on Android is unverified. Expect
  runtime bugs on first use.
- **Three of the four modes are not built.** Music Editor, Video Player and Video Editor
  show a "Not built yet" screen and contain no controls.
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

## Platform limits that will remain

- Reading the library needs the audio permission; without it the Music tab can only
  explain and ask.
- Media notifications, lock-screen controls and Bluetooth behaviour are drawn by the
  system and differ between Android versions and One UI releases.
