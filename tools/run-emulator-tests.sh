#!/usr/bin/env bash
# Starts an Android emulator and runs the instrumentation tests on it.
#
# Used by the "emulator" job in .github/workflows/build.yml, and usable on any Linux machine
# with the Android SDK, KVM and no emulator already running:
#
#     tools/run-emulator-tests.sh
#
# Only the Android SDK's own tools are used (sdkmanager, avdmanager, emulator, adb).
# EMULATOR_API chooses the Android version (default 34).
set -euo pipefail

API="${EMULATOR_API:-34}"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[ -n "$SDK" ] || { echo "ANDROID_HOME is not set"; exit 2; }
TOOLS="$SDK/cmdline-tools/latest/bin"
[ -x "$TOOLS/sdkmanager" ] || TOOLS="$(dirname "$(find "$SDK/cmdline-tools" -name sdkmanager | head -1)")"
ADB="$SDK/platform-tools/adb"
AVD="drifter-test"
# avdmanager and the emulator do not agree on where virtual devices live unless told.
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"

# sdkmanager asks to accept licences; `yes` answers. `yes` ends with a broken pipe, which
# is not a failure, so only the tool's own result is passed on.
answering_yes() {
    set +o pipefail
    yes 2> /dev/null | "$@"
    local status=${PIPESTATUS[1]}
    set -o pipefail
    return "$status"
}

echo "::group::Install the emulator and a system image"
answering_yes "$TOOLS/sdkmanager" --licenses > /dev/null || true
# A download can arrive damaged; it is tried again before giving up.
for attempt in 1 2 3; do
    if answering_yes "$TOOLS/sdkmanager" --install emulator platform-tools > /dev/null; then break; fi
    [ "$attempt" -lt 3 ] || { echo "the emulator could not be installed"; exit 2; }
    echo "installing the emulator failed (attempt $attempt); trying again"
    sleep 10
done
IMAGE=""
# The test image first (small, made for this), then the plain ones. Newer Android versions
# are named with a minor number ("android-37.0").
for platform in "$API" "$API.0"; do
    for flavour in aosp_atd default google_apis google_atd; do
        candidate="system-images;android-$platform;$flavour;x86_64"
        if answering_yes "$TOOLS/sdkmanager" --install "$candidate" > /dev/null 2>&1; then
            IMAGE="$candidate"
            break 2
        fi
    done
done
if [ -z "$IMAGE" ]; then
    echo "no x86_64 system image for API $API could be installed; the SDK offers:"
    "$TOOLS/sdkmanager" --list 2> /dev/null | grep "system-images;android-$API" | awk '{print $1}' | sort -u || true
    exit 2
fi
echo "System image: $IMAGE"
# An ordinary phone's screen. Without a device the emulator is 320 dp wide, narrower than
# any phone Drifter will meet. EMULATOR_DEVICE=none asks for exactly that, on purpose.
DEVICE="${EMULATOR_DEVICE:-pixel_6}"
if [ "$DEVICE" = "none" ] || ! echo no | "$TOOLS/avdmanager" create avd --force --name "$AVD" --package "$IMAGE" --device "$DEVICE"; then
    echo "Using the emulator's default (small) screen"
    echo no | "$TOOLS/avdmanager" create avd --force --name "$AVD" --package "$IMAGE"
fi
# How much memory an app may use. Left unsaid, the Android 10 image gave every app 16 MB
# (found when the tests ran out of it there: "growth limit 16777216"), which no phone Drifter
# supports does: Android's compatibility rules ask at least 112 MB of a phone with this
# screen, and a Pixel 6 gives 256 MB.
for config in "${ANDROID_AVD_HOME:-$HOME/.android/avd}/$AVD.avd/config.ini"; do
    if [ -f "$config" ]; then
        echo "vm.heapSize=256" >> "$config"
    else
        echo "no AVD settings file at $config: the app's memory limit is left as the image has it"
    fi
done
"$SDK/emulator/emulator" -list-avds
echo "::endgroup::"

echo "::group::Start the emulator"
"$SDK/emulator/emulator" -accel-check || true
"$SDK/emulator/emulator" -avd "$AVD" -no-window -gpu swiftshader_indirect -no-snapshot -noaudio \
    -no-boot-anim -camera-back none -camera-front none -memory 3072 -cores 2 > emulator.log 2>&1 &
EMULATOR_PID=$!
WATCHER_PID=""
stop_emulator() {
    [ -z "$WATCHER_PID" ] || kill "$WATCHER_PID" > /dev/null 2>&1 || true
    "$ADB" emu kill > /dev/null 2>&1 || true
    sleep 2
    kill "$EMULATOR_PID" > /dev/null 2>&1 || true
}
trap stop_emulator EXIT

deadline=$((SECONDS + 900))
until [ "$("$ADB" shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = "1" ]; do
    if ! kill -0 "$EMULATOR_PID" 2> /dev/null; then
        echo "The emulator stopped before Android started:"
        tail -n 60 emulator.log
        exit 1
    fi
    if [ "$SECONDS" -ge "$deadline" ]; then
        echo "Android did not start within 15 minutes:"
        tail -n 60 emulator.log
        exit 1
    fi
    sleep 5
done
# On the images up to Android 10 the emulator hands the memory setting over through a service
# that starts beside Android's own first process. When that process is the quicker one it
# keeps the built-in 16 MB for every app, whatever the setting reads afterwards (seen once
# with the setting in place: "heap 576m" here and "growth limit 16777216" in the tests).
# Starting Android's processes again makes them read it. Needs root, which these images give.
api="$("$ADB" shell getprop ro.build.version.sdk | tr -d '\r')"
# Becoming root starts the phone's own adb service again. Until that is back the phone is
# "offline", and `adb root` may say it failed though it took effect, or have failed and left
# the phone offline for a moment all the same. (Seen once, on Android 9: the script went
# on at once, every command after it met "device offline", and no test ran.) So the answer
# of `adb root` is not gone by: the phone is waited for, and then asked who we are.
answers() { timeout 20 "$ADB" shell true > /dev/null 2>&1; }
wait_until_it_answers() {
    local until=$((SECONDS + $1))
    until answers; do
        [ "$SECONDS" -ge "$until" ] && return 1
        sleep 2
    done
}
# Who the phone says we are ("0" is root); empty while it does not answer.
who() { timeout 20 "$ADB" shell id -u 2> /dev/null | tr -d '\r' || true; }
# Waits, for at most $2 seconds, until we are root ($1 = yes) or no longer root ($1 = no).
wait_for_root() {
    local until=$((SECONDS + $2)) id
    while true; do
        id="$(who)"
        if [ "$1" = "yes" ] && [ "$id" = "0" ]; then return 0; fi
        if [ "$1" = "no" ] && [ -n "$id" ] && [ "$id" != "0" ]; then return 0; fi
        [ "$SECONDS" -ge "$until" ] && return 1
        sleep 2
    done
}
if [ "${api:-99}" -le 29 ]; then
    timeout 60 "$ADB" root > /dev/null 2>&1 || true
    if wait_for_root yes 60; then
        "$ADB" shell setprop sys.boot_completed 0 || true
        "$ADB" shell stop || true
        sleep 3
        "$ADB" shell start || true
        again=$((SECONDS + 300))
        until [ "$("$ADB" shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = "1" ] \
            && timeout 20 "$ADB" shell pm path android > /dev/null 2>&1; do
            if [ "$SECONDS" -ge "$again" ]; then
                echo "Android did not come back within 5 minutes of its processes being started again:"
                tail -n 40 emulator.log
                exit 1
            fi
            sleep 5
        done
        timeout 60 "$ADB" unroot > /dev/null 2>&1 || true
        wait_for_root no 60 || echo "Still root after asking not to be: the tests run as root on this emulator"
        echo "Android's processes were started again, so that they read the memory setting"
    else
        echo "Could not become root on this image: an app's memory is as the first start left it"
    fi
    if ! wait_until_it_answers 180; then
        echo "The emulator does not answer after the attempt to become root:"
        tail -n 40 emulator.log
        exit 1
    fi
fi
echo "Screen: $("$ADB" shell wm size | tr -d '\r'), $("$ADB" shell wm density | tr -d '\r')"
echo "Memory an app may use: heap $("$ADB" shell getprop dalvik.vm.heapsize | tr -d '\r'), growth limit $("$ADB" shell getprop dalvik.vm.heapgrowthlimit | tr -d '\r') (empty: the image does not say)"
echo "Android $("$ADB" shell getprop ro.build.version.release | tr -d '\r') (API $("$ADB" shell getprop ro.build.version.sdk | tr -d '\r')) started after ${SECONDS}s"
"$ADB" shell input keyevent 82 || true
# Tests wait for the interface to be idle; animations only make that slower and less certain.
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
    "$ADB" shell settings put global "$scale" 0
done
"$ADB" logcat -c || true
echo "::endgroup::"

# An app of the emulator's own that stops answering gets a dialog from Android that lies over
# Drifter until somebody presses it, and every test that looks at the screen then fails (seen
# once, Android 10: the launcher, "Quickstep isn't responding", 27 tests and the minified walk).
# Android names such a dialog's window after the app; a watcher sends that app away, which takes
# its dialog with it. Drifter itself is never touched: if it hangs or crashes, that is to be seen.
watch_for_stuck_apps() {
    while sleep 10; do
        stuck=$(timeout 20 "$ADB" shell dumpsys window 2> /dev/null | tr -d '\r' \
            | sed -n 's/.*mCurrentFocus=.*Application \(Not Responding\|Error\): \([A-Za-z0-9_.]*\).*/\2/p' | head -n 1) || true
        case "$stuck" in
            "" | com.acegears.drifter*) ;;
            *)
                echo "WATCHER: $stuck had stopped answering on the emulator and its dialog lay over the screen; it was stopped"
                timeout 20 "$ADB" shell am force-stop "$stuck" > /dev/null 2>&1 || true
                ;;
        esac
    done
}
watch_for_stuck_apps &
WATCHER_PID=$!

# The tests take a few minutes. A run that hangs (seen once, on Android 9: no output for
# twenty minutes) is stopped here, so that what follows still prints which test was running.
status=0
timeout --signal=TERM --kill-after=60 25m \
    ./gradlew :app:connectedDebugAndroidTest :media:export:connectedDebugAndroidTest :feature:visualizer:connectedDebugAndroidTest --continue --stacktrace || status=$?
if [ "$status" -eq 124 ] || [ "$status" -eq 137 ]; then
    echo "===== THE TESTS DID NOT FINISH IN 25 MINUTES AND WERE STOPPED ====="
    echo "Last tests the emulator reports:"
    timeout 60 "$ADB" logcat -d 2> /dev/null | grep "TestRunner" | tail -n 6 || true
fi
# An emulator that has stopped answering makes every later question to it wait for ever
# (seen on Android 9: the job sat until its hour was up, and its log was never written).
# Nothing more is asked of one that does not answer.
if ! timeout 30 "$ADB" shell true > /dev/null 2>&1; then
    echo "===== THE EMULATOR NO LONGER ANSWERS ====="
    echo "What the tests reported is below; the test reports, the log and the minified build's start are left out."
    echo "===== INSTRUMENTATION TEST RESULTS ====="
    python3 tools/summarize-android-tests.py || true
    [ "$status" -ne 0 ] || status=1
    exit "$status"
fi

echo "===== INSTRUMENTATION TEST RESULTS ====="
python3 tools/summarize-android-tests.py || true
if grep -rqs "growth limit 16777216" app/build/outputs/androidTest-results app/build/reports/androidTests 2> /dev/null; then
    echo "===== THIS EMULATOR GAVE AN APP ONLY 16 MB: the OutOfMemoryError failures above are the emulator's, not the app's ====="
fi

# Findings the tests wrote down that are not failures (text cut off at the largest font size).
echo "===== TEST REPORTS ====="
"$ADB" shell 'for f in /sdcard/Download/DrifterTest/*.txt; do [ -f "$f" ] && echo "--- $f" && cat "$f" && echo; done' 2> /dev/null || true

"$ADB" logcat -d > logcat.txt 2> /dev/null || true

# The minified (release) build is what would be published one day, and minifying is what
# breaks apps that worked. The instrumentation tests cannot run against it (they reach into
# classes that minifying removes from the app), so it is walked through from outside:
# started, a sound listed, played and paused, each mode and Settings opened. It is signed here with the throwaway debug key the Android tools made on
# this machine, only so that it can be installed on the emulator; it is not kept.
echo "===== MINIFIED BUILD: DOES IT START ====="
minified=0
smoke_minified() {
    ./gradlew :app:assembleRelease --quiet || return 1
    local unsigned tools key=""
    unsigned="$(find app/build/outputs/apk/release -name '*.apk' | head -n 1)"
    tools="$(ls -d "$SDK"/build-tools/* | sort -V | tail -n 1)"
    # The Android tools keep their debug key in one of these places, depending on their version.
    for candidate in "${ANDROID_USER_HOME:-/nonexistent}/debug.keystore" "$HOME/.android/debug.keystore" "$HOME/.config/.android/debug.keystore"; do
        if [ -f "$candidate" ]; then key="$candidate"; break; fi
    done
    [ -n "$unsigned" ] || { echo "the release build left no APK in app/build/outputs/apk/release"; return 1; }
    [ -n "$key" ] || { echo "no debug key on this machine (looked in ~/.android and ~/.config/.android)"; return 1; }
    "$tools/apksigner" sign --ks "$key" --ks-pass pass:android --key-pass pass:android \
        --ks-key-alias androiddebugkey --out minified-smoke.apk "$unsigned" || return 1
    "$ADB" uninstall com.acegears.drifter > /dev/null 2>&1 || true
    "$ADB" install minified-smoke.apk > /dev/null || return 1
    # From here on it is used the way a person would use it first, from outside the app:
    # see tools/minified-walk.py for what is done and why the tests themselves cannot do it.
    local walked=0
    ADB="$ADB" python3 tools/minified-walk.py || walked=1
    "$ADB" logcat -d > logcat-minified.txt 2> /dev/null || true
    return "$walked"
}
smoke_minified || minified=1
"$ADB" uninstall com.acegears.drifter > /dev/null 2>&1 || true
rm -f minified-smoke.apk
[ "$minified" -eq 0 ] || echo "MINIFIED BUILD: FAILED the walk through it."
[ "$status" -ne 0 ] || status=$minified

if [ "$status" -ne 0 ]; then
    echo "===== LOGCAT: crashes and the test runner ====="
    grep -E "AndroidRuntime|FATAL EXCEPTION|TestRunner|Process: com\.acegears|com\.acegears\.drifter.*(Exception|Error)" logcat.txt | tail -n 300 || true
fi
exit "$status"
