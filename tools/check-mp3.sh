#!/usr/bin/env bash
# Asks an independent decoder (ffmpeg's) what it makes of MP3 files written by Drifter's own encoder:
# for several sounds, rates, channel counts and bit rates the file is decoded and set against the sound
# it was made from. Needs ffmpeg and numpy; run tools/verify-pure.sh first (it compiles the encoder).
# Not run in CI: it is the check that the files are MP3 files to somebody else's decoder.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GRADLE_LIB="${GRADLE_LIB:-/opt/gradle/lib}"
OUT="$ROOT/tools/out"
WORK="$OUT/mp3check"
[ -d "$OUT/main" ] || { echo "run tools/verify-pure.sh first"; exit 1; }
rm -rf "$WORK" && mkdir -p "$WORK/classes"
jar() { ls "$GRADLE_LIB"/$1 2>/dev/null | head -1; }
STDLIB="$(jar 'kotlin-stdlib-[0-9]*.jar')"
COMPILER_CP="$(jar 'kotlin-compiler-embeddable-*.jar'):$STDLIB:$(jar 'kotlin-script-runtime-*.jar'):$(jar 'kotlin-reflect-*.jar'):$(jar 'kotlin-daemon-embeddable-*.jar'):$(jar 'kotlinx-coroutines-core-jvm-*.jar'):$(jar 'trove4j-*.jar'):$(jar 'annotations-[0-9]*.jar')"
java -Xmx1g -cp "$COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
  -cp "$STDLIB:$OUT/main" -d "$WORK/classes" "$ROOT/tools/mp3check/Mp3Check.kt" 2>&1 | grep -v -e '^Picked up' -e 'warning: unable to find kotlin-' || true

failed=0
check() { # sound rate channels kbps wanted-dB [level-slack [lag [weighing]]]
  local name="$1-$2-$3ch-$4k${8:+-weighed}"
  # ONLY=attacks tools/check-mp3.sh runs the cases whose name holds that word.
  case "$name" in *"${ONLY:-}"*) ;; *) return ;; esac
  python3 "$ROOT/tools/mp3check/compare.py" make "$1" "$2" "$3" "$WORK/$name.raw"
  java -cp "$STDLIB:$OUT/main:$WORK/classes" Mp3CheckKt "$WORK/$name.raw" "$WORK/$name.mp3" "$2" "$3" "$4" ${8:-} > "$WORK/$name.time" 2>&1 | grep -v '^Picked up' || true
  if ! ffmpeg -v error -nostdin -y -i "$WORK/$name.mp3" -f s16le -acodec pcm_s16le "$WORK/$name.dec" 2> "$WORK/$name.err" || [ -s "$WORK/$name.err" ]; then
    echo "FAILED $name: the decoder complained: $(head -c 300 "$WORK/$name.err")"; failed=1; return
  fi
  if result=$(python3 "$ROOT/tools/mp3check/compare.py" compare "$WORK/$name.raw" "$WORK/$name.dec" "$3" "$5" "${6:-0.02}" "${7:--1}" "$2" "$1"); then
    echo "ok     $name: $result"
  else
    echo "FAILED $name: $result (wanted $5 dB)"; failed=1
  fi
}
# The encoder is 528 samples late and a decoder 529: a steady tone is compared at that place.
check tone   44100 2 128 30 0.02 1057
check tone   48000 1 320 45 0.02 1057
check chord  44100 2 128 20
check chord  44100 2 192 25
check chord  44100 2 320 35
check chord  32000 2 128 20
check chord  48000 1 128 25
check sweep  44100 2 192 20
check sweep  48000 2 320 30
# Noise at a low rate loses its quietest lines altogether, so it comes back a little quieter.
check noise  44100 2 128 8 0.08
check noise  44100 2 320 15
check noise  32000 1 160 12
check clicks 44100 2 192 12
# Sharp starts out of a quiet tone: the figures to read are how far under the start the error before it
# is, and of that the part more than 9 ms before it, which must be 60 dB under at worst (with long
# windows only it is about 40). The whole sound's figure is low because the bursts are mostly noise.
check attacks 44100 2 128 10 0.06
check attacks 44100 2 192 15 0.05
check attacks 48000 1 320 15 0.05
check music  44100 2 128 15 0.03
check music  44100 2 192 20 0.03
check music  48000 2 320 25 0.03
# The same sound nearly alike on both sides, as most music is mixed: where that says it in fewer bits,
# a frame carries the two sides' sum and difference instead of the sides.
check middle 44100 2 128 15 0.03
check middle 44100 2 192 20 0.03
check middle 48000 2 320 25 0.03
# The same with the error weighed by the model of hearing (off unless asked for): the stream then
# carries scale factors, which a decoder must undo. These come back LESS exact by every figure here;
# they are checked for being read right, not for being better.
check music  44100 2 128 10 0.06 -1 0.7
check chord  44100 2 192 40 0.02 -1 0.7
check noise  44100 2 128 6 0.12 -1 0.7
check tone   48000 1 320 45 0.02 1057 0.7
# At 32 kbit/s nothing above 11 kHz is said: the chord comes back without its highest tone, so quieter.
check chord  44100 1 32 5 0.06
grep -hs "encoded" "$WORK"/noise-44100-2ch-320k.time || true

# The details an exported file carries (title, artist, album): written by Drifter's code into an MP3, a WAV
# and a FLAC file (one ffmpeg made, given the details afterwards as an export is), read back by ffprobe.
if [ -z "${ONLY:-}" ] || [ "${ONLY:-}" = "details" ]; then
  java -Xmx1g -cp "$COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
    -cp "$STDLIB:$OUT/main" -d "$WORK/classes" "$ROOT/tools/mp3check/TagCheck.kt" 2>&1 | grep -v -e '^Picked up' -e 'warning: unable to find kotlin-' || true
  mkdir -p "$WORK/details"
  ffmpeg -v error -nostdin -y -f lavfi -i "sine=frequency=440:duration=1" -metadata title="ffmpeg's own" "$WORK/details/in.flac"
  # Two M4A files of ffmpeg's, as the phone's writer leaves one (the index behind the sound) and as one made
  # for the web is (the index ahead): Drifter's code puts the details into each one's index.
  ffmpeg -v error -nostdin -y -f lavfi -i "sine=frequency=440:duration=1" -c:a aac -b:a 128k -movflags -faststart -f mp4 "$WORK/details/last.m4a"
  ffmpeg -v error -nostdin -y -f lavfi -i "sine=frequency=440:duration=1" -c:a aac -b:a 128k -movflags +faststart -f mp4 "$WORK/details/first.m4a"
  java -cp "$STDLIB:$OUT/main:$WORK/classes" TagCheckKt "$WORK/details" 2>&1 | grep -v '^Picked up' || true
  for kind in mp3 wav flac; do
    file="$WORK/details/tagged.$kind"
    read_back="$(ffprobe -v error -show_entries format_tags=title,artist,album -of default=noprint_wrappers=1 "$file" 2>&1 | sed 's/^TAG:ALBUM=/TAG:album=/; s/^TAG:ARTIST=/TAG:artist=/; s/^TAG:TITLE=/TAG:title=/' | sort | tr '\n' ';')"
    complaint="$(ffmpeg -v warning -nostdin -y -i "$file" -f s16le -acodec pcm_s16le "$WORK/details/$kind.dec" 2>&1 | grep -v -e 'Estimating duration' -e 'Guessed Channel Layout' || true)"
    if [ "$read_back" = "TAG:album=夜の歌;TAG:artist=Ana Café;TAG:title=Morning song;" ] && [ -z "$complaint" ]; then
      echo "ok     details in a $kind file: $read_back"
    else
      echo "FAILED details in a $kind file: read back \"$read_back\" $complaint"; failed=1
    fi
  done
  # An MP3's tag in plain letters (version 2.3) and one whose title is as long as a detail can be.
  long_title="$(printf '歌%.0s' $(seq 1 120))"
  for pair in "plain|TAG:album=First;TAG:artist=Ana;TAG:title=Morning song;" "long|TAG:title=$long_title;"; do
    which="${pair%%|*}"; wanted="${pair#*|}"
    file="$WORK/details/tagged-$which.mp3"
    read_back="$(ffprobe -v error -show_entries format_tags=title,artist,album -of default=noprint_wrappers=1 "$file" 2>&1 | sort | tr '\n' ';')"
    complaint="$(ffmpeg -v warning -nostdin -y -i "$file" -f s16le -acodec pcm_s16le "$WORK/details/mp3-$which.dec" 2>&1 | grep -v -e 'Estimating duration' || true)"
    version="$(head -c 4 "$file" | tail -c 1 | od -An -tu1 | tr -d ' ')"
    if [ "$read_back" = "$wanted" ] && [ -z "$complaint" ] && cmp -s "$WORK/details/mp3-$which.dec" "$WORK/details/mp3.dec"; then
      echo "ok     details in an mp3 file, $which (ID3 2.$version): read back rightly; the sound is the same"
    else
      echo "FAILED details in an mp3 file, $which (ID3 2.$version): read back \"$read_back\" $complaint"; failed=1
    fi
  done
  # The FLAC file's sound is what it was before it was given its details.
  ffmpeg -v error -nostdin -y -i "$WORK/details/in.flac" -f s16le -acodec pcm_s16le "$WORK/details/in.dec"
  if cmp -s "$WORK/details/in.dec" "$WORK/details/flac.dec"; then echo "ok     the FLAC file's sound is unchanged"; else echo "FAILED the FLAC file's sound changed"; failed=1; fi
  for place in last first; do
    file="$WORK/details/tagged-$place.m4a"
    read_back="$(ffprobe -v error -show_entries format_tags=title,artist,album -of default=noprint_wrappers=1 "$file" 2>&1 | sort | tr '\n' ';')"
    complaint="$(ffmpeg -v warning -nostdin -y -i "$file" -f s16le -acodec pcm_s16le "$WORK/details/m4a-$place.dec" 2>&1 || true)"
    ffmpeg -v error -nostdin -y -i "$WORK/details/$place.m4a" -f s16le -acodec pcm_s16le "$WORK/details/m4a-$place-in.dec"
    if [ "$read_back" = "TAG:album=夜の歌;TAG:artist=Ana Café;TAG:title=Morning song;" ] && [ -z "$complaint" ] && cmp -s "$WORK/details/m4a-$place.dec" "$WORK/details/m4a-$place-in.dec" && [ -s "$WORK/details/m4a-$place.dec" ]; then
      echo "ok     details in an m4a file with its index $place: $read_back; the sound is unchanged"
    else
      echo "FAILED details in an m4a file with its index $place: read back \"$read_back\" $complaint"; failed=1
    fi
  done
  # A cover picture beside the details: ffprobe finds one picture of the cover's size, marked as a cover, the
  # words are still read, what ffmpeg takes out is the very file that went in, and the sound is what it was.
  for pair in "covered.mp3:mp3.dec" "covered.flac:in.dec" "covered-last.m4a:m4a-last-in.dec" "covered-first.m4a:m4a-first-in.dec"; do
    name="${pair%%:*}"; plain="${pair##*:}"
    file="$WORK/details/$name"
    seen="$(ffprobe -v error -select_streams v -show_entries stream=codec_name,width,height:stream_disposition=attached_pic -of default=noprint_wrappers=1 "$file" 2>&1 | tr '\n' ';')"
    # (A FLAC file's comments are named in capitals.)
    words="$(ffprobe -v error -show_entries format_tags=title,artist,album -of default=noprint_wrappers=1 "$file" 2>&1 | sed 's/^TAG:\([A-Za-z]*\)=/TAG:\L\1=/' | sort | tr '\n' ';')"
    ffmpeg -v error -nostdin -y -i "$file" -map 0:v -c copy -f image2 "$WORK/details/$name.jpg" 2>/dev/null || true
    ffmpeg -v error -nostdin -y -i "$file" -vn -f s16le -acodec pcm_s16le "$WORK/details/$name.dec" 2>/dev/null || true
    if [ "$seen" = "codec_name=mjpeg;width=40;height=24;DISPOSITION:attached_pic=1;" ] && [ "$words" = "TAG:album=夜の歌;TAG:artist=Ana Café;TAG:title=Morning song;" ] \
        && cmp -s "$WORK/details/$name.jpg" "$WORK/details/cover.jpg" && cmp -s "$WORK/details/$name.dec" "$WORK/details/$plain" && [ -s "$WORK/details/$name.dec" ]; then
      echo "ok     a cover in $name: one picture of 40 x 24 marked as the cover, taken out byte for byte; words and sound as without it"
    else
      echo "FAILED a cover in $name: saw \"$seen\", words \"$words\", picture $(cmp -s "$WORK/details/$name.jpg" "$WORK/details/cover.jpg" && echo same || echo differs), sound $(cmp -s "$WORK/details/$name.dec" "$WORK/details/$plain" && echo same || echo differs)"; failed=1
    fi
  done
fi
exit $failed
