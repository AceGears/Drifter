# Known limitations

Updated 2026-12-30 (UTC). `roadmap.md`, stage D, sorts everything below into what can still be
fixed from here, what needs a phone or a person, and what waits for a decision.

## About this build

- **The app has run on emulators, and on the owner's phone, from which there is one
  report so far** (2026-12-31: every song of a folder showed the same cover; fixed, see
  the music library below). Nothing else on a phone has been confirmed. It was written in a workspace with
  no Android SDK; GitHub Actions compiles it and starts it on emulators of Android 8.0, 9,
  10, 11, 12, 13, 14, 15, 16 and 17 (and once more on a small 320 dp screen), running 157 tests
  on each: it launches, plays a sound and a video, edits and exports both, draws its widget. What an emulator cannot show is everything about real
  hardware (Bluetooth, microphone, camera, real decoders and encoders, real launchers) and
  everything a person judges (how it looks, sounds and feels). Expect bugs on first use on
  a phone, of those kinds.
- **All four modes exist, two of them as first versions.** The Music Editor works on one
  sound (other sounds joined to it, one more under it) and the Video Editor on one track
  of clips. Built for sound: cutting, fades, tempo and pitch, an equalizer, smoothing at
  cuts, joining, a sound under the edit. Built for video: trim, split, order, volume,
  fades, speed, turn, mirror, crop, fades through black or white between clips, text.
  Not built, and still much of the specification's list: more tracks, effects, colour,
  transitions that show two clips at once, keyframes.
- The toolchain is the stable one of December 2026 (see `CLAUDE.md` §5), with two
  deliberate exceptions: Kotlin 2.4.21, not 2.5.0 (four weeks old when this was done), and
  Room 2.8.5, not the new Room 3. The app still targets Android 16 (API 36); it is built
  against Android 17's SDK and its tests pass on an Android 17 emulator (see below).
- No performance, battery, memory or thermal figure has been measured.
- The minified release build is known to compile, install and get through a short walk
  on the emulators: a sound is put on the phone, the app is started, the sound is listed,
  played (Android's own record of media sessions says so) and paused at a media key, each of
  the four modes and Settings is opened,
  and a crash is looked for after every step
  (on all eleven emulator jobs, Android 8.0 to 17 and the small screen). Nothing else of it is tested: no editing, no export, no recording, no
  video played, no widget. The instrumentation tests cannot run against it. Only debug
  builds are published, and only they are tested further.
- **Open question, Android 16:** in the tests, a press of Back has four times left the
  queue's sheet open, each time after the full-screen visualizer had been opened and
  closed earlier, and never before that screen existed. Three times a further press
  closed it; the fourth time (2026-12-31) three presses five seconds apart all did
  nothing and the test failed, in a run that passed before and after. Whether a
  person can meet this, or only the test harness, is not known; the test now also
  writes down which window Android says has the focus when it happens. A test that
  does only this, eight times a run, has not made it happen. It has since happened a
  fifth and a sixth time (2027-01-01). The sixth time a Back key sent through
  Android's own input did nothing either, while a press outside the sheet closed
  it. By the sheet's own source that is what a sheet does that has been asked for
  and has not come up on screen; the test now looks for exactly that. **If that is
  what happens and a person can meet it, it would look like this on a phone with
  Android 16: the queue is asked for, nothing appears, Back does nothing, and a
  touch anywhere puts it right.** There is no signing key, so no release build can be handed out.
- The automatic tests use the emulator's software codecs and generic devices: they say
  nothing about a real phone's decoders, encoders or launcher. On Android 9, 41 of the 157
  tests are skipped and on Android 8.0 45 (those that play, edit or export a file from the
  media library, because the tests put files there in a way that needs Android 10; on 8.0
  also those that need a FLAC decoder in the player, and one that gets no frame to measure).
- **Android 17: works as the app is built, but must not be "targeted" yet.** On an Android
  17 emulator all 157 tests pass. Drifter declares Android 16 as the version it was made
  for. When the export engine's tests were built declaring Android 17 instead, every
  video export on Android 17 failed to decode its source (codec error 14); declared as
  Android 16, the same tests pass. Which rule of Android 17 is behind that is not known.
  Until it is, the target stays at Android 16.
- No test uses the recorders, text-to-speech or picture in picture, and the tests that
  open the equalizer, the lyrics, the subtitle options and the Video Editor do one thing
  each there, not everything.

## Music Player

- With shuffle on, "Play next" plays next and tracks added to the queue are placed
  among those still to come. The ordering is tested as arithmetic, and on the emulators
  the player itself went on to a sound added to play next, three times running.
- Very large libraries are loaded as whole lists, not paged. Expected to be acceptable to
  tens of thousands of tracks; not measured.
- Genre, album artist, bitrate and disc number are only available from MediaStore on
  Android 11 and newer. On Android 8–10 the Genres tab is empty and says why.
- A track shows the cover in its own file (MP3, FLAC, M4A and whatever else Android's
  own reader finds a picture in). A track without one shows its album's picture, as
  Android keeps it, only if the file names an album; a song with neither shows none,
  also where a cover image lies in its folder. An album's picture is Android's: for a
  folder of songs without an album tag that is one of the songs' covers. Covers are
  read from the files as rows come on screen and kept in memory only, so a long list
  scrolled fast shows them a moment late; how late on a phone is not measured.
  Outside Drifter (Android Auto's lists, a Bluetooth display) a track without a cover
  of its own still gets its album's picture. Custom artwork cannot be chosen.
- Settings' search looks in the names, descriptions and headings as they are written
  on the screen, and in a few more words for the rows without a name (themes, accent,
  corners). It knows no other words for a thing: "dark mode" does not find the
  themes. With the keyboard open the list is short; the keyboard's search key closes it.
- The library is "all music MediaStore lists, minus excluded folders". Choosing specific
  folders to include is not implemented.
- Formats: Drifter plays what Media3 ExoPlayer plays without extensions. WMA, APE, AIFF,
  DSD and MIDI are not supported; ALAC, AC-3, E-AC-3 and DTS depend on the device's
  decoders. See `documentation/format-compatibility.md`.
- A queue row is moved by its arrows or by holding it and dragging. While a row is
  carried the others do not make room: a line shows where it will land. How the
  hold and the drag feel under a finger has not been tried on a phone (the
  emulators' test injects the touches). A video playlist's videos and the Video
  Editor's clips are still ordered by buttons only.
- The ten carousel styles were written without ever being seen on a screen. Expect some to
  need tuning (overlap, rotation direction, the reflection).
- Audio enhancement works on 16-bit mono and stereo audio. Surround and high-resolution
  output play, but unprocessed. There is no virtual surround or parametric equalizer
  yet, and presets are not per output device.
- Loudness between tracks (Settings) uses the ReplayGain figures already in your files
  and nothing else: Drifter does not measure a file, so one that no tagging program has
  been over plays as it is, and it never writes the figures into a file. A quiet track
  is turned up only as far as its tagged peak allows, and not at all when the file gives
  no peak. It is measured on the emulators with FLAC files, with the figures as FLAC comments
  and as an ID3 tag of the kind MP3 files carry; M4A tags are read by the same rules
  but no test has played such a file, no MP3 file itself has been played by a test, and an MP3 whose figures
  are only in its LAME header or an APE tag is not seen. Like the equalizer it works on
  16-bit mono and stereo sound. Nobody has heard it.
- Bookmarks are for the music player's tracks only (not videos), fifty a track at
  most. The player's
  own buttons do not step from one to the next. They are kept in Drifter by the
  track's id: other apps do not see them, they do not survive a reinstall, and a file
  that Android lists anew under another id starts without them. The place kept is
  where the screen last knew the player to be, which while playing can be up to
  half a second behind.
- The fade at pause and play (Settings, off to one second, off by default) moves the
  player's volume in steps of a hundredth of a second. On the emulators the player
  was seen to go on for the fade's length with its volume going down, to pause, and
  to come up again from silence at Play; **nobody has heard it**, so whether the
  steps can be heard, or a click at either end, is not known. A pause takes effect
  one fade later than it was asked for. It does not apply when another app takes the
  sound, when headphones are unplugged, at the sleep timer's end (which has its own
  fade) or to a track that is only now being loaded. For a second and a half after
  Pause is pressed in Drifter the screens say "paused" whatever the player does.
- The fade between tracks (Settings, 0 to 12 seconds) is a fade out and a fade in: the
  ending track goes down, then the next comes up. The two are never heard at once, so
  it is not what is usually called a crossfade. Its curve and its rules are tested as
  arithmetic, and on the emulator a track was seen to go on playing across a join with
  the fade on; **nobody has heard it**, and whether the last moments of a track line up
  with the length the phone reports for it (they may differ by a fraction of a second)
  is not known. It works on the same sound the equalizer does (16-bit mono and stereo),
  is counted in the track's own time (shorter at a faster playback speed), and does not
  fade when playback is paused or started.
- The sleep timer stops if the app process is killed while paused.
- Lyrics files (.lrc) sitting beside the music are not picked up automatically: Android
  does not let a music app read non-media files there without all-files access. Import
  them, or use lyrics embedded in the file. Embedded lyrics are found when a track first
  plays, not during the library scan.
- Imported playlists match tracks by full path, then by file name if exactly one track has
  that name. Relative paths cannot be resolved because the picker does not reveal where
  the playlist file lives.
- Hiding a track hides it inside Drifter only. Deleting, renaming and moving files are
  not implemented.
- A track's details (title, artist, album artist, genre, year, track number) can be
  changed from its menu, **in Drifter only**: the file is not touched, so other apps
  show what the file says, and so does Drifter after it is reinstalled. An album is
  renamed as a whole from its own screen (the pencil), also in Drifter only; one track
  cannot be moved to another album. Artwork cannot be changed, and tracks are edited
  one at a time. A track that
  is in the queue is given its new details at once, also while it plays (on the
  emulators the playing track took a new title without stopping); the notification and
  the widget show what the player has, and have not been looked at. If Android gives a
  file a new id (after it is moved, or the phone's media index is rebuilt) the edit no
  longer finds it, as with favourites. An edit needs the file to be readable in the
  phone's library at that moment; when it is not, Drifter says so and changes nothing.
- Settings are not searchable yet.
- While something is queued, the music home shows the queue. A queued track whose file
  has been deleted stays in the queue until its turn, when it is skipped.
- The system is told not to back up or transfer Drifter's data (see `CLAUDE.md` §18).

## Video Player

- Never run on a phone. On the emulator a video was listed, opened and played; the layout
  of the controls, every gesture, subtitles on screen and picture-in-picture are untried.
- A video does not keep playing with the screen off or the app in the background; it pauses.
  Picture-in-picture is the way to keep it going while using another app.
- Android 14 and later: when you choose "Select photos and videos" and tick only some,
  Drifter lists those, says so, and offers to change the selection. The rule behind it is
  tested; the screens are not (the tests cannot take a permission away again), so this
  has not been seen working.
- "Movies" is every video of 40 minutes or more; Drifter has no way to know what a film is.
- Continue-watching applies to the video you open and to one reached with next or
  previous. A video that follows by itself when the one before ends starts from its
  beginning.
- The seek bar and the sideways swipe move the picture when you let go, not while dragging,
  and there is no thumbnail preview.
- A subtitle file's lines follow the player's position, which is refreshed twenty times a
  second while a file is shown, so a line can appear up to 0.05 s late. (It was five
  times a second, 0.2 s.) Not measured.
- Built-in subtitles are shown as plain text in Drifter's style. Picture subtitles (PGS,
  VobSub) are not shown, and built-in subtitles cannot be delayed.
- A subtitle file has to be chosen by hand once per video: Android does not let an app look
  for it beside the video. ASS/SSA files lose their
  styling and positioning.
- If a video's sound is in a format the phone cannot decode (AC-3 and DTS are common in
  MKV files), the picture plays silently and the player says so.
- The brightness gesture starts from 50% the first time, because an app cannot read the
  system brightness reliably. Brightness returns to the system's setting on leaving.
- Thumbnails are the system's, fetched as you scroll and kept in memory only.
- On the Android 10 emulator the Back key did not close the subtitle options while they
  were open over a video (it did on Android 12 to 17); a tap beside them closes them. Not
  understood yet.
- No picture adjustments (brightness, contrast, colour), no chapters or audio delay yet.
- Steps of one frame (the two buttons beside the sleep timer) go by the frame rate the
  file states, or thirty a second when it states none; a file whose frames are not
  evenly spaced can show the same picture twice or skip one. A step back is slower
  than a step forward on most phones (the player has to decode from an earlier point).
  The player's place after a step is tested; the picture on screen is not.
- A picture saved from the video is the frame nearest the player's place, read from the
  file at the file's own size, as a JPEG in Pictures/Drifter (on Android 8 and 9 in
  Drifter's own Pictures folder, which the gallery does not list). It is the video's
  picture, not the screen's: zoom, the fit chosen and subtitles are not in it. HDR
  videos are saved as the phone converts them. There is no PNG choice.
- The video player's sleep timer pauses the video when its time is up; it does not
  fade the sound out first, does not close the player or turn the screen off, and ends
  when the player is closed. Lengths are eight fixed ones from five minutes to two hours.
- Video playlists: a video can be in a playlist once; the order is changed with Move up
  and Move down, not by dragging; videos are added one at a time, from each video's
  menu; a playlist cannot be saved as a file or brought in from one. There is no
  separate "collection": a playlist is the one kind of list. A video that is deleted,
  hidden or in a folder left out stays in its playlists unseen, and is back in its place
  when it is back in the library; if Android gives a file a new id (after it is moved
  or the phone's media index is rebuilt) Drifter no longer knows it as the same video,
  and it is gone from its playlists, as its saved place and favourite are.
- The timing of a subtitle file is kept for each video and comes back with the file.
  Subtitles stored inside a video cannot be re-timed at all.
- Formats: see `documentation/format-compatibility.md`. WMV and OGV (Theora) do not play.

## Music Editor and voice recorder

- Never run on a phone. On the emulator a sound was decoded, edited and exported exactly
  as WAV and as M4A; how the waveform looks, its gestures, the preview by ear, a phone's
  own encoder and the recorder are all untried.
- One track, with one more sound under it. No mixing desk of several tracks, no effects
  but the equalizer. These are still much of the specification's list.
- Markers (a hundred a sound at most, one to a place) are put at the playhead only: to
  mark a place, move the playhead there first; a marker cannot be dragged. A marker
  goes with its sound, so cutting a part out removes the markers in it (Undo brings
  them back). They are kept in the project and are not written into an exported
  file. On the waveform they are lines without their names; the names are in the
  list under it. How the lines look on a phone is not seen.
- The sound under an edit (music under a voice) is one file: where it starts, how loud,
  whether it repeats and whether its ends fade. It cannot be cut, moved in pieces or
  lowered only where the voice speaks, and there is no third sound. It is not drawn in
  the waveform and Normalize does not count it; together with the edit it is held at
  full loudness, which can be heard as roughness if both are loud. What is added is
  measured on the emulator; **nobody has listened to a mix**.
- Other sounds can be joined, at the end only (cut and paste move them afterwards); a
  file cannot be taken out of a project again except by Undo. The first sound decides
  the project's sample rate and channels: one added at another rate is converted as it
  is read, a mono one fills both channels, a stereo one in a mono project is mixed to
  one. The conversion's length, pitch and loudness are measured on the emulator;
  **nobody has listened to it**, and a better file added to a lesser one is brought down
  to it. At most 16 sounds, each up to 30 minutes.
- Choosing a sound to join shows the library's list in the editor's place; coming back,
  the waveform is zoomed out again.
- The equalizer is for the whole sound, not for a part of it, and is the player's: ten
  bands, bass, treble and a level. Its effect on loudness is measured on the emulator;
  **nobody has listened to it**. It is not drawn: the waveform shows the sound before
  the equalizer, tempo and pitch. A band raised past full loudness is bent (soft
  limiting), which can be heard as roughness on loud material; Level makes room.
- Tempo and pitch are set for the whole sound, not for a part of it. The result's length
  and pitch are measured on the emulator; **how it sounds has not been heard by anyone**:
  the method (overlapping short pieces) can leave a slight flutter on held notes and
  soften sharp attacks, more so the further from the recorded speed. Whether a slow
  phone keeps up while previewing is not known; the export does not depend on it.
- The waveform, the times beside it and the selection stay in the sound's own time when
  a tempo is set; the line under the tools says how long the result is.
- Normalize measures the edit's own sound before the sound under it, tempo, pitch and
  the equalizer; after those the loudest moment can be higher and is then held at the
  limit.
- Opening a sound decodes it to working storage first: about 10 MB per minute of stereo.
  Sounds longer than 30 minutes are refused for now. Surround sound is opened as its front
  left and right channels only.
- The sample rate and channel count of the source are kept; they cannot be converted.
- Cuts are smoothed in a new project (the switch is beside the cutting tools): the last
  5 ms before a join are crossed over into what the source holds before the next piece,
  so up to 5 ms of what was cut away is heard, faded. Measured on the emulator as "no
  step"; not heard by anyone. With the switch off, edits are exact to the sample and a
  cut in a loud passage can click. Projects made before the switch existed have it off.
- A fade applied over an earlier fade is drawn as a straight line between its end values,
  which is close to, but not exactly, the two fades multiplied.
- The playhead shown during preview is corrected for the sound still in the output buffer,
  but can be off by a few hundredths of a second. Dragging the playhead slider while
  playing restarts playback at each step.
- A project is tied to the exact files it was made from. If one of them cannot be read
  (moved, renamed, deleted, access lost) or has changed, the editor names it and the
  file can be chosen again. It is taken only if it decodes to exactly the same kind
  and length, to the frame: a file that was re-encoded or trimmed since cannot be
  taken, and two different sounds of exactly the same kind and length cannot be told
  apart. The check and the export after it are tested on emulators; pressing
  Android's chooser and what the screen does next are not. An export that was queued
  before the file moved fails with the reason: the project has to be opened once to
  choose the file (from the Music Editor's list or from Exports, which open it the
  same way).
- Export is M4A (AAC), MP3, FLAC (exact, about half the size of WAV) or 16-bit WAV. A title,
  an artist and an album are written into every kind (into an M4A file after Android's own
  writer has finished it: should a phone's writer lay its file out in a way Drifter does not
  understand, the file is kept without them and the export's row says so; no emulator's does);
  no file is given a year, a genre or a track number. A cover picture goes into MP3, FLAC and M4A files (a WAV file has no place for one); it is a small copy made when the picture is chosen, so changing the picture afterwards does not change it, Android's own reader gives it back from all three kinds on every emulator; nobody has looked at one in a player on a phone. Android does not read a WAV file's details;
  other programs do. An MP3 whose details have any letter beyond plain English carries
  them as an ID3 tag of version 2.4, because Android misreads the older form; a player
  that knows only version 2.3 shows no details for such a file. If the phone's encoder refuses a sound, the export fails and
  suggests WAV. An M4A file (an export's or a voice recording's) begins with 46 ms of silence, as
  any AAC file does, and ends with up to 0.12 s of it: Drifter feeds the phone's
  encoder silence after the sound, because before Android 16 that encoder keeps the sound's last
  23 to 70 ms to itself otherwise (they were missing from every M4A file until 2027-01-01). The
  file does not say where the sound begins and ends, so a player plays the silences (saying so in the
  file was tried: Android 16 then cuts the sound's last 12 ms off again and on Android 9 no sound
  came out of such a file, so it is left out). A video export's sound lost its last 23 to 70 ms on
  Android 8.0 to 15 in the same way (measured on every emulator on 2027-01-01) and is now followed by
  the same silence, so a video file's sound is up to 0.1 s longer than its picture (the end of the
  sound is in the file on every emulator, Android 8.0 to 17, measured on sound exported from a video
  project). FLAC is measured on every emulator from Android 8.0 to 17.
- **MP3 files are made by Drifter's own encoder, and it is a first one.** Constant bit
  rate, 128 to 320 kbit/s, from sound at 32, 44.1 or 48 kHz (another rate is refused
  with the reason). It does not weigh the bits by what the ear hears (that is built
  and switched off: by nearly every figure that can be measured without ears it makes
  the files less exact, and whether it sounds better nobody has heard); it does keep
  the spare bits of easy frames for hard ones, gives a sharp start the format's
  short windows so that its error is not heard before it, says two sides that are
  alike as their sum and difference, and below 224 kbit/s leaves out what is above 16 to
  18.5 kHz, as MP3 encoders commonly do. At the same bit rate its files will sound worse than a mature
  encoder's, most on noisy sound at 128 kbit/s; the higher rates are
  where it is at its best. ffmpeg's decoders and Android's read its files without
  complaint and give the sound back (figures in the testing report). **Nobody has
  listened to one.** The file has no Info frame: a player works its length out from
  its size, the sound begins about a fortieth of a second in and up to as much
  silence follows it; a sound shorter than a tenth of a second is given silence up to
  four frames, so that players know the file for an MP3. Its speed on a phone is not
  measured. Whether MP3 may be sold everywhere without a licence is a lawyer's
  question (the best-known licensing programme ended in 2017).
  No OGG output yet.
- The Music Editor's level meter moves once for each block of sound (about twenty
  times a second) and calls three samples in a row at full scale clipping. It does
  not measure loudness as the ear weighs it, and there is no meter for each track.
  Whether it is in step with the ear on a phone, where Bluetooth adds a delay the
  phone does not report, has not been seen; a test reads its figures, not its bars.
- Voice recorder: on Android 8–9 recordings are saved in Drifter's own folder on shared
  storage, not in Music, and are not listed in the music library. M4A recordings are
  encoded after Stop, which takes a moment. Whether stereo recording, 48 kHz and noise
  suppression work depends on the phone.
- A recording that fails part-way (another app takes the microphone, storage fills) stops
  and shows as paused, with what was recorded still there to save.

## Video Editor

- Never run on a phone. On the emulators five tests use the editor's own screen: a
  project is made, split and the split undone; its preview is played; a clip is changed
  with the clip tools, previewed and exported, and the file measured; a transition is
  chosen; words are put on a clip, changed and removed. What a transition, a text and
  each tool do to the picture and the sound is measured in files the export engine
  made. How the timeline and the preview look, and a phone's encoder, are untried.
- One track. No second video layer, images, picture overlays, extra sound tracks,
  background music or voice-over; no effects, colour correction, stabilisation or
  keyframes.
- The preview plays the same description of the clips as the export makes its file
  from, so what it shows and sounds like is what is exported, at a smaller size. It does
  not follow the export's file choices (sound only, no sound, size, codec).
- Text on the picture belongs to one clip and cannot run across a join; at a split it
  ends at the cut. There is one typeface (the phone's own), no bold or italic, no
  background box, no animation, and a text is placed with two sliders or three buttons,
  not by dragging it. At most eight texts a clip, 200 characters each. A transition does
  not fade the text on a clip.
- Transitions between clips are a fade through black or through white, nothing else. A
  crossfade, slide, wipe, zoom or any transition that shows two clips at once is not
  built. Only the picture fades; the sound is faded with the clip's own fades, by hand.
  The preview shows a transition, but no test looks at the preview's picture.
- Video Editor clip tools (speed, volume, fades, turn, mirror, crop): when sound is sped
  up or slowed down its pitch rises or falls with it, and keeping the pitch is not
  offered. A crop is set with four sliders, not by dragging on the picture. Speeds are
  nine fixed steps from 0.25× to 4×. Fades are straight lines of at most five seconds.
- The editor's preview uses a part of the media library that its makers still call
  experimental. It plays on the Android 10 to 17 emulators; on Android 8.0 and 9 it has
  not been run at all, and on a phone neither. It draws at no more than 1280 pixels on
  the long side. Unplugging headphones does not pause it. Any edit reloads it, which
  shows as a short pause.
- After a trim the preview is reloaded and shows the edge that moved; there is no live
  picture while a trim thumb is being dragged.
- Steps of one frame in the editor go by the frame rate each clip's file states, or
  thirty a second when it states none or has not been read yet; a file whose frames
  are not evenly spaced (many phones record so) can show the same picture twice or
  skip one. The playhead's place after a step is tested, also across a join; the
  picture on screen is not, and how quickly the preview shows it on a phone is not
  known. The place is shown to the hundredth of a second, not as a frame number.
- No pinch zoom on the timeline (zoom is by
  buttons), no dragging of clips (they move one place at a time) and no handles on the clips themselves.
- Clips smaller than the exported picture are enlarged to fit it; clips of another shape
  get black bars. A joined export always re-encodes every clip.
- Joining clips with different frame rates, sound formats or HDR depends on the phone's
  decoder and encoder. HDR clips are converted to the standard range when joined (Android
  10 and later; on Android 8–9 a joined HDR clip may fail to export).
- A clip whose file has no sound gets silence when other clips have sound.
- Files chosen with the system picker are kept by reference. Android limits how many such
  references an app may hold (as few as 128 on older versions); beyond that a project may
  ask for a file again after a restart.
- Only the clips on screen or near it are drawn, so a long timeline costs no more than a
  short one to draw; the preview of a project of several hundred clips has not been
  tried. A clip too narrow for its length label (a short clip, a large font) shows
  none: its length is in the line under the timeline when it is selected.
- With the picture above them the editor's controls scroll when they would leave the
  picture less than a strip (a small screen, a large font, a tall panel).
- The project name in the editor's top bar is shortened on narrow screens; tap it to rename.

## Screen recorder, video recorder and text-to-speech

- Never run on a device. All three depend on the phone: its encoders, cameras and installed
  speech engine. Expect differences between phones.
- **Text-to-speech** uses the speech engine installed on the phone; Drifter has no voices of
  its own. Which languages and voices exist, and how good they are, is the engine's doing.
  Voices that need the engine's servers are not offered, because they would send the text
  over the internet; voices not yet downloaded must be added in the engine's settings.
- Speech is saved as 16-bit sound at the rate the engine produces (often 22 or 24 kHz,
  mono). An engine that writes anything else cannot be saved and Drifter says so.
- There is one pause setting, between paragraphs. No per-sentence pauses, no markup, no
  pronunciation fixes. Speech cannot be placed on a video timeline yet.
- **Screen recorder:** sound played by other apps is not recorded, only the microphone.
  There are no floating controls and no touch marks. The picture keeps the shape the screen
  had when recording began: turning the phone gives bars. Recording one app instead of the
  whole screen is something Android's dialog offers from Android 14; Drifter cannot add it.
- Android asks for consent before every screen recording, shows that the screen is being
  captured, and on recent versions ends the capture when the screen locks. Screens that
  apps protect are recorded as black. Drifter works with these rules, not around them.
- A size or frame rate the phone's encoder refuses makes the recording fail to start, with
  a message; choose a smaller size. Screens sharper than full HD start at 1080p for that
  reason.
- Without the notification permission the Stop notification is not shown; stop from the
  recorder screen.
- **Video recorder:** the camera works only while its screen is open. Leaving Drifter ends
  and saves the recording. The camera cannot be switched during a recording. No frame-rate
  or bitrate choice, no stabilisation setting, no pinch zoom (there is a slider).
- A video recording (screen or camera) cut short by the app being killed cannot be played
  or repaired, unlike a voice recording; it is removed at the next start and the recorder
  screen says so.
- Recordings are saved to Movies/Drifter or Music/Drifter; on Android 8–9 to Drifter's own
  folder instead. The folder cannot be chosen.

## Visualizers and themes

- Never seen on a screen. Whether the visualizers look right, move smoothly and keep time
  with the sound is untested; so is their cost in battery.
- The picture is timed from the sound handed to the phone's audio output. What the output
  itself adds (more over Bluetooth) is not known to Drifter: the Timing setting is there to
  correct it by eye, and there is one value for all outputs.
- Visualizers work for ordinary stereo or mono sound. With more than two channels or
  high-resolution output they are absent, as the equalizer is.
- All twelve styles of the specification exist; the last four (Cybernetic, Particles,
  Rotating vinyl, Light waves) were drawn without ever being seen, like the first eight.
  A test draws each into a picture and finds that it draws, follows the sound and, for
  the moving ones, moves; whether any of them looks good is not known. The record of
  Rotating vinyl is a dark disc behind the artwork: it does not turn the artwork
  itself. Particles are 64 dots; their number cannot be set. The visualizer can
  have the screen to itself (a button on Now Playing): Now Playing's controls are not on
  screen while it is open, it does not keep the screen on, and the system bars stay.
  On the emulators it has only ever shown its words for "resting", because animations
  are off there; the drawing at that size is tested apart from the screen. Otherwise
  visualizers appear only on Now Playing, not on the home screen, the mini player
  or the widget.
- With a visualizer in a strip, the artwork is a little smaller; with one round the
  artwork, the artwork steps in to make room.
- Theme ambience (scan lines, aurora, water, embers, stars, grain) is drawn behind the four
  modes only: not behind Now Playing, Settings or any other screen that opens over them.
  It was drawn without ever being seen. Tests find that each kind draws, moves and never
  covers the background by more than 16 %, and that text stays readable over it by the
  numbers; whether it looks like embers or like dirt is not known. Six themes have one;
  the other six have none. Its strength, speed and density cannot be set, only on or off.
  With animations off or reduced motion on it stands still rather than going away.
  On an AMOLED screen a faint layer over the whole screen lights pixels that pure black
  would leave off (Midnight AMOLED has no ambience). What it costs in battery while
  moving has not been measured.
- A chosen accent colour is adjusted where needed to stay readable, so on some themes it is
  lighter or darker than the swatch suggests. The Adaptive Artwork theme ignores it. The
  home-screen widget has its own accent setting and does not follow it.
- A background picture is shown behind the four modes only, cropped to fill the screen
  from its middle (which part is seen cannot be chosen), in place of a theme's ambience,
  and not in high contrast. **How much of it is seen is decided by its worst part for
  the theme**: one bright corner under a dark theme, or one dark corner under Pure
  Light, dims the whole picture; a white picture under a dark theme is covered by about
  four fifths. There is no setting to show more of it at the cost of readable words.
  The promise (text at 4.5 to 1, the accent at 3 to 1) is about a copy of the picture
  256 points across: a brighter detail finer than that, and the in-between colours a
  screen makes when it scales a picture, are not seen by the rule. A picture that is
  moved or deleted, or whose access Android takes back, is no longer shown; Settings
  says so, and it has to be chosen again. It is read at most 1600 points on its long
  side, so on a large screen it is enlarged. A test cannot press Android's chooser:
  the loader, the shade, the drawing and the Settings row are tested, the app's own
  screen with a chosen picture is not. Nobody has seen it.
- Drifter's own text size has four steps (85 to 130 %) and is a factor on the phone's
  font size, not a size of its own: together they stop at twice the normal size, so
  with the phone at its largest "Larger" changes nothing. Widgets, notifications and
  the widget's settings screen keep the phone's size.
- Saved looks: at most twelve. A look refers to its background picture and does not copy
  it, so a look whose picture was moved or deleted comes back without it (Settings then
  says the picture cannot be read). While a saved look refers to a picture, Drifter keeps
  its read access to that picture. A look does not hold the visualizer's style, high
  contrast, the carousel's style or a widget's settings. Looks are not carried to another
  phone and there is no way to share one. Going back to the look Drifter came with is one step;
  settings that are not part of a look are not put back by it.
- No font of Drifter's own.

## Privacy, accessibility and performance

- A message at the foot of the screen (a failed action, "added to a playlist") lies over
  the lowest buttons of a page while it shows, and Android keeps messages up longer
  while an accessibility service is on. Each now has a button that closes it, and a new
  message takes the place of the one showing. The Music Editor's results and a picture
  saved from a video are said in the page instead.
- **The two permissions a library used to add are gone.** The widget library (Glance)
  uses Android's WorkManager, which declares "view network connections" and "run at
  startup"; Drifter's manifest now removes both, and the build fails if either returns.
  The widget tests pass without them on every emulator (Android 8.0 to 17). What that
  cannot show is a real launcher over days: if a widget on a phone ever stops updating
  after a restart until the app is opened, this is the first place to look.
- **Performance modes change decoration only**: whether visualizers and a theme's ambience
  run (and how often) and whether screens move or fade. They do not change video or audio quality, preview
  resolution, encoders or how many things run at once.
- Heat is only known from Android 10 on; on Android 8 and 9 the modes cannot react to it.
- A finished export is checked by opening it and looking for its picture or sound. That
  catches empty and broken files, not a picture that is wrong.
- Accessibility has been checked by reading the code, and at the largest font size by
  tests on most screens (see below). Nothing has been tried with TalkBack, a keyboard or
  a game controller.
- **Tab labels grow with the phone's font size only up to 130 %**, and less on a narrow
  screen (about 115 % at 320 dp): four tabs share the screen's width, and beyond that the
  labels lost their second word. Everything else scales fully.
- High contrast (Settings → Appearance) makes text and outlines pure white or black and
  pulls the chosen theme's colours apart to seven to one. The arithmetic is tested for any
  colours and the switch on the emulators; how it looks has not been seen. A few blended
  colours (the tinted background of a chosen chip, for one) are made from the adjusted
  colours and are not themselves checked. The home-screen widget does not follow it.
- Widget buttons are smaller than the recommended 48 dp in the 2 × 1, 4 × 1, 2 × 2 and
  4 × 2 layouts (36–38 dp) and in the 4 × 4 layout (44 dp). They were left: the rows are
  already as wide as the narrowest widget a launcher may give, and enlarging them without
  a launcher to look at risks buttons falling off the edge.
- "Play … on Drifter" voice search (Assistant, Android Auto) is not built.
- At the largest font size, Drifter's own text is checked by tests on the four first
  screens, Settings, the exports list, the voice recorder, text-to-speech, the screen
  recorder, Now Playing, the queue, the equalizer, the lyrics, the sound editor, the
  video player with its sheets and the Video Editor with its panels, the export setup,
  and eleven dialogs and sheets (a track's details, playlists to add to, bookmarks,
  the lyrics to write, the sound editor's export, tempo and equalizer dialogs, a
  look's name), where every button must also be within reach. Not checked: the other
  dialogs, the video recorder, the music library's inner pages and the widget's
  settings. A track's line of artist and album is one line and is shortened
  when it does not fit, also where it says "Unknown artist".
- Entering picture-in-picture is told where the video is on screen, so that the window
  grows out of it. How that looks has not been seen.

## Exporting and projects

- Exports have run on emulators only (Android 10 to 17 through the screens; the export
  engine itself also on 8.0 and 9), with Android's software encoders. Which sizes, codecs
  and bitrates a phone's encoder accepts is decided by the phone; where it refuses,
  Drifter asks for the nearest it supports, and otherwise reports the failure.
- The time left that a running export states is an estimate from its average pace so
  far, in minutes. Nothing is said in the first seconds or while the finished file is
  saved; after a slow start it is too high for a while; a project whose later clips
  are much heavier than its first is underestimated until they are reached. It was
  measured on an emulator's export (see the testing report), not on a phone, and no
  test looks at the row or the notification that show it. Exports still waiting in
  the queue are given no time. The figures are how much of the clips has been read;
  after they reach the end the file is still closed, and the row says "Finishing the
  file" for that time, without a figure.
- Where a phone's decoder does not hand over a clip's last frames, the export ends
  without them, after the library has waited half a second for them. Seen on the
  Android 11 emulator (four frames at every export; the library waits twenty seconds
  there because it takes the device for an emulator). Whether any phone's decoder
  does this is not known.
- If Android refuses to let an export start in the background, the export is marked
  interrupted with that reason and can be run again; it is not retried by itself.
- On Android 10 a saved file's length appears in the library a moment after the file
  does (Drifter has to ask for it to be read).
- One video per export from the Video tab, one sound per export from the Music Editor;
  several clips are joined in the Video Editor.
- Output is MP4 (H.264 or H.265 with AAC sound), M4A (AAC) or, from the Music Editor, WAV, FLAC or MP3.
  No OGG, MKV or WebM output.
- Every export encodes picture and sound anew, also when nothing was changed: nothing is
  copied as it is in the source (a bit rate is always asked for, which makes the encoder
  library encode). This list said until 2027-01-01 that an unchanged video is copied; that
  had never been measured and is not so.
- In the export setup for one video, the part to keep is chosen with a slider and
  one-second buttons, without a preview of the picture. The Video Editor trims with a
  preview and tenth-of-a-second steps.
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
- A saved project is listed with a small picture: a still of a video project's first
  clip as it is in the file (a turn, flip or crop made in the editor is not in it),
  the cover of the song a sound project was made from when that is a song of the
  library. A sound project made from a picked file or a recording, and any project
  whose source has gone, shows its sign. The pictures are read from the files each
  time a list is first shown; how long that takes on a phone is not measured.
- The Video Editor's preview has failed by itself on emulators, about one test run in
  ten, after several edits in a row: nothing moving after Play (Android 10, twice), the
  player reporting that it gave up waiting (Android 10) and a failure to draw the
  picture (Android 11). The cause lies in the part of the media library the preview
  uses and is not known. Drifter now puts a new player in the failed one's place by
  itself, up to twice running, and after that says what failed; pressing Play then
  starts another. Whether a phone ever shows this is not known. Exporting does not
  depend on the preview.

## Widget and Android Auto

- The widget has never been placed on a home screen. Which of the five layouts a launcher
  gets at each size is decided from the width and height it reports; the thresholds
  (200 dp wide, 100 dp and 220 dp tall) are estimates and may be wrong on One UI Home.
- On Android 8–11 the widget's rounded corners and its Play button's disc are pictures
  drawn by Drifter and stretched to the widget, because Android rounds a widget's
  corners itself only from Android 12. Where a launcher gives the widget more room
  than the size its layout was chosen for, the corners are stretched with it and are
  not quite circular. On a real launcher nobody has looked at either.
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
