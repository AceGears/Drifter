#!/usr/bin/env bash
# Compiles the pure modules (:core:model, :core:common, :media:dsp) and runs their JUnit tests WITHOUT Gradle
# dependency resolution, using the Kotlin compiler and JUnit that ship inside a
# Gradle distribution. For machines that cannot reach Maven repositories.
# On a normal machine use:  ./gradlew :core:common:test
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GRADLE_LIB="${GRADLE_LIB:-/opt/gradle/lib}"
OUT="$ROOT/tools/out"
rm -rf "$OUT" && mkdir -p "$OUT/main" "$OUT/test"

jar() { ls "$GRADLE_LIB"/$1 2>/dev/null | head -1; }
STDLIB="$(jar 'kotlin-stdlib-[0-9]*.jar')"
COMPILER_CP="$(jar 'kotlin-compiler-embeddable-*.jar'):$STDLIB:$(jar 'kotlin-script-runtime-*.jar'):$(jar 'kotlin-reflect-*.jar'):$(jar 'kotlin-daemon-embeddable-*.jar'):$(jar 'kotlinx-coroutines-core-jvm-*.jar'):$(jar 'trove4j-*.jar'):$(jar 'annotations-[0-9]*.jar')"
JUNIT_CP="$(jar 'junit-4*.jar'):$(jar 'hamcrest-core-*.jar')"

kotlinc() {
  java -Xmx1g -cp "$COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 "$@" 2>&1 \
    | grep -v -e '^Picked up' -e 'warning: unable to find kotlin-' || true
}

MAIN_SRC=$(find "$ROOT/core/model/src/main" "$ROOT/core/common/src/main" "$ROOT/media/dsp/src/main" -name '*.kt')
TEST_SRC=$(find "$ROOT/core/common/src/test" "$ROOT/media/dsp/src/test" -name '*.kt')

echo "== compile main"
kotlinc -cp "$STDLIB" -d "$OUT/main" $MAIN_SRC
echo "== compile tests"
# Tests see what the modules keep internal, as they do under Gradle.
kotlinc -cp "$STDLIB:$OUT/main:$JUNIT_CP" -Xfriend-paths="$OUT/main" -d "$OUT/test" $TEST_SRC

CLASSES=$(cd "$OUT/test" && find . -name '*Test.class' | sed 's#^\./##; s#\.class$##; s#/#.#g' | sort)
[ -n "$CLASSES" ] || { echo "no test classes compiled"; exit 1; }
echo "== run tests"
java -cp "$STDLIB:$OUT/main:$OUT/test:$JUNIT_CP" org.junit.runner.JUnitCore $CLASSES 2>&1 | grep -v '^Picked up'
exit "${PIPESTATUS[0]}"
