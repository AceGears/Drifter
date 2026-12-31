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
exit $failed
