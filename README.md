# Drifter

An original, offline, ad-free Android multimedia app: Music Player, Music Editor, Video
Player and Video Editor on one shared engine.

**Status (2026-12-29): all fifteen phases of the specification are done, as a first version. It is not the finished app the specification describes.** The Music Player
(library, playback, equalizer, lyrics, home-screen widget, Android Auto browsing) and the
Video Player (library, player, gestures, subtitles, picture in picture) are written and the
project builds in GitHub Actions. A video can be trimmed, converted or have its sound
extracted. The Music Editor is a first single-track version (waveform editing, tempo, pitch and an equalizer, smoothed cuts, joining
sounds, one sound under another, undo, export to M4A, FLAC or WAV) with a voice recorder. The Video Editor is a first single-track version
(join, split, trim, mute and reorder clips; per clip volume, fades, speed, turn, flip and
crop; fades through black or white between clips; text on the picture; a preview and
undo; exported as one video); more tracks, picture effects and transitions that overlap
two clips are not built. There is a screen recorder, a camera
recorder and text-to-speech using the phone's own speech engine. Now Playing has music
visualizers worked out from the sound being played. Phase 13 was an audit of security,
accessibility and performance by reading the code, with fixes: every build now also
compiles the minified release, runs Android Lint and checks the app's final permissions
and exposed components against a written list. Every build is also started on emulators
of Android 8.0, 9, 10, 11, 12, 13, 14, 15, 16 and 17 and on a small screen, where 126 tests use it
as a person would: it launches, finds,
plays and pauses a sound, plays a video, edits and exports a sound and a video, and draws
its home-screen widget. The owner has run it on a phone and reported one fault from it, since fixed; nothing else there is confirmed, and nothing about its speed,
memory or battery use has been measured. Read these before anything else:

- `documentation/installation.md` — how to put it on a phone.
- `documentation/final-delivery.md` — what the specification asked for and what there is.
- `documentation/feature-completion.md` — every feature: what exists, what was tested,
  what is verified, and a checklist to walk through on a phone.
- `documentation/roadmap.md` — what is being worked on now, and in which order.
- `documentation/known-limitations.md`
- `documentation/testing-report.md` and `documentation/performance-report.md` — what is
  tested and what was found; that nothing has been measured, and how to measure.
- `documentation/format-compatibility.md` — which files play, edit and export.
- `documentation/build-and-release.md` — how to build it and how the checks run.
- `documentation/third-party-licenses.md`
- `CLAUDE.md` — architecture, standards, decisions, and the ordered list of what remains.
- `documentation/product-spec.md` — the full specification this is built from.
