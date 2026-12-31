# Media format compatibility

Updated 2026-12-29. Each row is one of three things:

- **Tested on the emulator**: an automatic test did it on an Android 14 emulator (software
  codecs, a generic device) and checked the result. Listed in the next section. This is not
  a phone: a phone's hardware decoders and encoders are different programs.
- **Expected**: what this build should do, from what Media3 ExoPlayer 1.11.2 reads without
  optional extensions and which decoders Android itself provides. **Not tested anywhere.**
- **Does not play / not available**: there is no code path for it.

Terms: a *container* is the file wrapper, a *codec* is the encoding inside it. A file
plays only if ExoPlayer can read the container **and** a decoder for the codec exists.

## Tested on the emulator

| What | How it was checked | Test |
|---|---|---|
| WAV (16-bit PCM, 44.1 kHz stereo) found by the library scan and **played** | The player reports playing and its position advances | `MusicEndToEndTest` |
| WAV **decoded for editing** | Every sample equals the file's | `SoundExportTest` |
| **Export to WAV** from the Music Editor | Sample-exact against the source; reopened: rate, channels, length | `SoundExportTest`, `EditAndExportEndToEndTest` |
| **Export to M4A (AAC)** from the Music Editor | Reopened: AAC, 44.1 kHz, stereo, length within one AAC block | `SoundExportTest` |
| MP4 with H.264 picture (no sound) listed and **played** | The player reports playing | `VideoEndToEndTest` |
| **Export to MP4 (H.264)**: one clip trimmed | Reopened: picture size and cut length | `VideoExportTest`, `EditAndExportEndToEndTest` |
| **Export to MP4 (H.264)**: two clips of different shapes joined | Reopened: one 16:9 picture, summed length | `VideoExportTest` |
| A file that is not media | Reported with a message, no crash | `SoundExportTest` |

Everything below that is not in this table is "expected", not tested: that includes MP3,
AAC, FLAC, OGG and Opus playback, every video codec but H.264, H.265 export, AAC sound in
a video export, subtitles, and all recording.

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

## Video playback

Containers (the file type):

| Container | Read by ExoPlayer | Expected | Notes |
|---|---|---|---|
| MP4, M4V, MOV, 3GP | Yes | Plays, by codec | |
| MKV, WebM | Yes | Plays, by codec | |
| AVI | Yes | Plays, by codec | Old MPEG-4 and MP3 content usually plays; unusual codecs do not |
| TS, MTS, M2TS | Yes | Plays, by codec | |
| MPEG, MPG, VOB (MPEG program stream) | Yes | Device-dependent | Needs an MPEG-2 video decoder, which many phones lack |
| FLV | Yes | Plays, by codec | |
| WMV / ASF | No | Does not play | No extractor |
| OGV | Container yes, Theora video no | Does not play | |

Video codecs (what is inside):

| Codec | Decoder | Expected |
|---|---|---|
| H.264 / AVC | Every Android device | Plays |
| H.265 / HEVC | Nearly all current phones (hardware) | Plays; 10-bit and very high resolutions are device-dependent |
| VP8, VP9 | Android | Plays |
| AV1 | Newer phones and Android versions | Device-dependent |
| MPEG-4 Part 2 (DivX/Xvid style) | Most devices | Usually plays |
| MPEG-2 | Some devices | Device-dependent |
| VC-1 / WMV, Theora | Not in Android | Does not play |

Resolution, frame rate and HDR: 4K is device-dependent, 8K rarely works on a phone. HDR10,
HDR10+ and Dolby Vision need both a decoder and a screen that support them; where they do
not, the video may play with wrong-looking colours or not at all. Drifter does no tone
mapping of its own.

Decoding: the device's preferred decoder (normally hardware) is used; if it fails to start,
the next decoder the device offers is tried. There is no bundled software decoder.

Sound inside a video follows the audio table above. When the picture is playable and the
sound is not, the video plays silently and the player says why.

## Subtitles

| Kind | Shown | Notes |
|---|---|---|
| Text tracks inside the video (SubRip, ASS/SSA, WebVTT, MP4 timed text, TTML) | Yes, as plain text | In Drifter's style; cannot be delayed |
| Closed captions (CEA-608/708) inside the video | Expected | Listed as a subtitle track when ExoPlayer reports one |
| Picture tracks inside the video (PGS, VobSub, DVB) | No | |
| `.srt`, `.vtt`, `.ass`, `.ssa` files | Yes | Read on the device; ASS/SSA text only |
| MicroDVD `.sub` (frame-numbered text) | Yes | Uses the video's frame rate, or a `{1}{1}fps` first line |
| VobSub `.sub`/`.idx`, `.sup` | No | Picture formats |

## Export (what Drifter can write)

| Output | Container | Codecs | Expected | Notes |
|---|---|---|---|---|
| Video | MP4 | H.264 video, AAC sound | Works on every device with an H.264 encoder (all Android phones) | Size and bitrate limits are the encoder's |
| Video | MP4 | H.265 video, AAC sound | Offered only when the phone has an H.265 encoder | |
| Sound only | M4A (MP4 container) | AAC, 96–320 kbit/s | Works on every device | From a video's sound track, or an edit in the Music Editor |
| Sound only | WAV | 16-bit PCM, the source's sample rate and channels | Works on every device | From the Music Editor and the voice recorder; exact, large |
| Sound only | FLAC | 16-bit, the source's sample rate and channels | Works on every device | From the Music Editor; exact, about half of WAV |
| Sound only | MP3 | MPEG-1 layer III, 128–320 kbit/s constant | Works on every device: Drifter's own encoder, no encoder of the phone's | From the Music Editor, for sound at 32, 44.1 or 48 kHz. A first encoder: see `known-limitations.md` |
| OGG, Opus | — | — | Not available | Not built |
| MKV, WebM, AV1, VP9 | — | — | Not available | |

Sources an export can read are the same as playback: if the player cannot decode a file's
picture or sound, the exporter cannot either, and says so.

Clips joined in the Video Editor may differ in container, codec, picture size, shape and
frame rate: each is decoded, fitted into one picture size and encoded again, so the output
is always one MP4 in one format. What decides whether a mix works is each clip's decoder
and the one encoder; nothing has been measured. HDR clips are converted to the standard
range when joined (Android 10 and later).

## Recording (what Drifter records)

| Source | File | Notes |
|---|---|---|
| Voice recorder | WAV (16-bit) or M4A (AAC) | 16, 44.1 or 48 kHz as chosen, mono or stereo |
| Text-to-speech | WAV (16-bit) or M4A (AAC, 128 kbit/s) | Sample rate and channels are the speech engine's, usually 22 or 24 kHz mono |
| Screen recorder | MP4: H.264 picture; AAC sound (mono, 44.1 kHz, 128 kbit/s) when the microphone is on | Size, frame rate and bitrate as chosen, within what the phone's encoder accepts |
| Video recorder | MP4: H.264 picture, AAC sound | Size as chosen from what the camera supports; other settings are CameraX's defaults |

## Video Editor input

Any video the Video Player can play (the video table above) can be a clip, from the
library or picked as a file. A file without a picture track is refused. Images are not
accepted yet.

## Music Editor input

The editor opens whatever the phone can decode to plain samples: the audio table above
applies (MP3, AAC/M4A, FLAC, WAV, OGG Vorbis, Opus, AMR; ALAC, AC-3 and DTS only where the
phone has a decoder). The sound track of a video file can be opened too. More than two
channels are reduced to the front left and right. High-resolution sources are edited at 16
bits.

## How unsupported files behave

They may still appear in the library if Android's media scanner lists them. Playing one
produces a "Could not play …" message and playback moves to the next track; after five
failures in a row it stops. An unplayable video shows the reason on the player with
"Try again", "Next video" and "Close"; nothing is skipped automatically.

## Planned

Evaluate an FFmpeg-based decoder module (ALAC, WMA, APE, AC-3, DTS, AIFF) once licensing
and distribution terms are checked; add the Media3 MIDI module; fill in the edit and export
tables as those modes are built; replace "expected" with results from a test set of real
files, on phones. The emulator tests make their own WAV and H.264 files; adding generated
MP3-free formats the emulator can encode (AAC, Opus, VP8) to them is the cheap next step.
