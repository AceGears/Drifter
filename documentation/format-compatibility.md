# Media format compatibility

Updated 2026-12-28. **Nothing in this table has been tested on a device.** It records what
this build is expected to do, based on what Media3 ExoPlayer 1.8.0 supports without
optional extensions and on which decoders Android itself provides.

Terms: a *container* is the file wrapper, a *codec* is the audio encoding inside it. A file
plays only if ExoPlayer can read the container **and** a decoder for the codec exists.
Drifter currently only plays audio; there are no editable or export formats yet.

## Audio playback

| Format | Container read | Decoder | Expected | Notes |
|---|---|---|---|---|
| MP3 | Yes | Android | Plays | Gapless when the file carries encoder delay/padding |
| AAC in M4A / MP4 | Yes | Android | Plays | |
| AAC (ADTS, `.aac`) | Yes | Android | Plays | Seeking is approximate |
| FLAC | Yes | Android | Plays | Bit depth above 16 depends on the device |
| WAV (PCM) | Yes | None needed | Plays | |
| OGG Vorbis | Yes | Android | Plays | |
| Opus (in OGG) | Yes | Android | Plays | |
| AMR-NB / AMR-WB | Yes | Android | Plays | |
| Matroska / WebM audio | Yes | By codec | Plays for the codecs above | |
| ALAC (in M4A) | Yes | Not in Android | Device-dependent, usually does not play | Needs a software decoder (FFmpeg extension) |
| AC-3 / E-AC-3 | Yes | Device | Device-dependent | Many phones lack the decoder |
| DTS | Yes | Device | Device-dependent | |
| AIFF | No | — | Does not play | No extractor in ExoPlayer |
| WMA | No | — | Does not play | No ASF extractor |
| APE | No | — | Does not play | |
| DSD (DSF/DFF) | No | — | Does not play | |
| MIDI | Only with the Media3 MIDI module | Software synth | Does not play | Module not included yet |

## How unsupported files behave

They may still appear in the library if Android's media scanner lists them. Playing one
produces a "Could not play …" message and playback moves to the next track; after five
failures in a row it stops.

## Planned

Evaluate an FFmpeg-based decoder module (ALAC, WMA, APE, AC-3, DTS, AIFF) once licensing
and distribution terms are checked; add the Media3 MIDI module; fill in the video, edit
and export tables as those modes are built; replace "expected" with measured results from
a test set of real files.
