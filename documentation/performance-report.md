# Performance report

Updated 2026-12-29 (UTC).

## Result

**Nothing has been measured.** There is no figure for frame rate, start-up time, memory,
processor or graphics load, battery use, heat, export speed or behaviour with a large
library. Drifter has run only on an emulator inside a build server, driven by tests; an
emulator with software graphics says nothing true about any of these. Every target in
section 16 of the specification is therefore **unverified**, and nothing in this
repository should be read as claiming otherwise.

The times printed beside the automatic tests (an export of a few seconds of 320 × 240
video taking a few seconds, for instance) are not measurements of the app: they include
the test's own waiting, on a machine unlike a phone.

## What was done instead

### Designed for

These are choices in the code made with the targets in mind. Whether they are enough is
exactly what has not been measured.

| Area | Choice |
|---|---|
| Library scanning | Incremental: only rows that changed are written; the scan runs off the main thread |
| Lists | Lazy lists with stable keys and content types everywhere |
| Playback position | Polled twice a second, only while playing, and read only by the components that show it |
| Saving the queue | Writes are merged; at most one is waiting |
| Artwork and video stills | Decoded at the size shown, held in caches bounded by bytes (12 MB for timeline stills) |
| Decoding, file and database work | On background threads. Exception: Media3's Transformer must be driven from the main thread; its encoding work is not on it |
| Visualizers | The sound is analysed only while a visualizer is on screen; frames redraw without recomposing; the part that runs on the audio thread is written to allocate nothing and wait for nothing |
| Exports and recordings | In foreground services that stop when the work ends; the export wake lock has a time limit |
| Working files | In the app's cache, listed with their size on the Exports screen, removable there |

### Checked by reading the code (phase 13)

Main-thread disk and codec work, unbounded caches, full-size bitmap decoding, wake locks
and services that could outlive their work were searched for. Nothing needed changing.
Two things are known and left: before Android 8.1 (timeline stills) and Android 10 (library
thumbnails) a video frame is decoded at full size and then scaled down.

### Performance modes

Settings → Performance offers Automatic, Battery saver, Balanced and High performance. The
rule that decides is unit-tested (9 tests); that a chosen mode is remembered is tested on
the emulator. What the modes do, in full:

- whether the music visualizers run at every screen frame, every second frame, or not at
  all;
- whether screens move or only fade.

They also react to the phone's own battery saver, to Android's report of how hot the phone
is (Android 10 and later), and to an export or recording being in progress. **They do not
change audio or video quality, preview resolution, encoders or the number of things done
at once.** Whether they save any battery has not been measured.

## How to measure on a phone

None of this needs a computer except where `adb` is named. Developer options are turned on
by tapping Settings → About phone → Build number seven times.

| Question | How |
|---|---|
| Is scrolling smooth? | Developer options → **Profile HWUI rendering** → "On screen as bars". Scroll the music library and swipe the carousel: bars above the green line are frames that took too long. Or, with a computer: `adb shell dumpsys gfxinfo com.acegears.drifter framestats` after using a screen, and read "Janky frames" |
| How long does it take to start? | `adb shell am start -W -n com.acegears.drifter/com.acegears.drifter.app.MainActivity` after a force-stop, and read "TotalTime" |
| How much memory? | `adb shell dumpsys meminfo com.acegears.drifter`, once on the music home, once with Now Playing and a visualizer, once in the Video Editor: read "TOTAL PSS" |
| Battery while playing music with the screen off | Charge fully, `adb shell dumpsys batterystats --reset`, play for an hour unplugged, then `adb shell dumpsys batterystats com.acegears.drifter` and read "Estimated power use". Or simply note the battery percentage before and after |
| Does it get hot? | Export a long video and record the screen for ten minutes; note whether the phone warms and whether Settings → Performance → Automatic removed the visualizer (it should when Android reports the phone as warm) |
| A large library | Note how long the first scan takes with your whole collection (the Music tab shows "Looking for music" until it ends), and whether the Tracks list scrolls freely afterwards |
| Export speed | Export a one-minute 1080p video at "Balanced" and time it |

Figures from any of these, with the phone's model and Android version, are what would turn
"unverified" into something else.
