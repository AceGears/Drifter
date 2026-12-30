# Building, installing and releasing

## What you need

- JDK 17 or 21.
- Android SDK with platform 36 and build-tools 35 or newer (Android Studio installs both).
- Internet access for the first build: Gradle downloads itself (9.6.0) and the libraries
  from `dl.google.com`, `repo.maven.apache.org` and `plugins.gradle.org`.

## Build on GitHub (no computer needed)

`.github/workflows/build.yml` runs on every push and on demand. Any step that fails stops
the run, and nothing is published:

1. Static checks: project structure, the privacy guards (no logging, no network code, no
   `INTERNET` permission in our manifests) and the contrast of every theme.
2. The unit tests of the pure modules.
3. Builds `app-debug.apk`, then runs the Android modules' unit tests.
4. Builds the minified release APK (unsigned; proves R8 and the keep rules, nothing more;
   it is not uploaded).
5. Android Lint over every module. Errors fail the run; the full report is printed in the
   log under `===== LINT REPORT =====`.
6. Checks the merged manifests of both builds against the list in
   `tools/check-manifest.py`: no forbidden permission, no permission or exported component
   that is not listed there with its reason.
7. Uploads the debug APK as the artifact **drifter-debug-apk**.
8. On a push to `main`, publishes the debug APK as the public pre-release
   **latest-debug**, replacing the previous one.

A new library that brings a permission or an exported component will fail step 6. That is
intended: read what it adds, then list it with its reason or remove it.

A second set of jobs, **emulator (…)**, runs beside the first, one for each of Android
8.0, 9, 10, 12, 13, 14, 15 and 16 and one on a small screen: each starts an emulator with a
phone-sized screen (`tools/run-emulator-tests.sh`: the Android SDK's own `sdkmanager`,
`avdmanager`, `emulator` and `adb`, nothing else) and runs the instrumentation tests of
`:app` and `:media:export` on it. Its log lists every test under
`===== INSTRUMENTATION TEST RESULTS =====`, then anything the tests wrote down under
`===== TEST REPORTS =====`; then it builds the minified release, signs it with the
throwaway debug key the Android tools made on that machine (only so that the emulator will
install it; it is not kept or published) and walks through it from outside
(`tools/minified-walk.py`: a sound listed, played and paused, the four modes and Settings
opened), checking that it does not crash and
shows its four tabs (`===== MINIFIED BUILD: DOES IT START =====`); then, if anything
failed, crashes from the emulator's log.
**This job is allowed to fail without failing the run or holding back the APK**, because an
emulator that will not start is not a fault in the app. So a green run does not by itself
mean the tests passed: look at the emulator job. The first job does make sure the tests
compile.

To get the APK on a phone, open this link and then open the downloaded file:
`https://github.com/AceGears/Drifter/releases/download/latest-debug/drifter-debug.apk`
Android asks once for permission to install from that source.

Builds of other branches are not published; their APK is under Actions → the run →
Artifacts → `drifter-debug-apk` (needs a GitHub sign-in, and unzipping).

**Updating:** each CI build is signed with a freshly generated debug key, so Android
refuses to install a new build over an old one. Uninstall the previous Drifter first
(this clears its settings, playlists and favourites). A stable debug key would remove
this; none is configured yet.

## Build in Android Studio

1. File → Open → the project folder. Let it sync.
2. Run ▶ with a device connected, or Build → Build APK(s).

## Build from a terminal

```
./gradlew :core:common:test        # pure unit tests
./gradlew :app:assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug        # install on a connected device
```

## Checks that need no Android SDK

```
tools/verify-pure.sh        # compile and test :core:model and :core:common offline
python3 tools/static-check.py
python3 tools/check-contrast.py
python3 tools/render-icons.py   # writes tools/out/icons.svg
```

After a build, `python3 tools/check-manifest.py` (or `… release`) prints every permission
and component of the merged manifest and fails on anything unlisted.

## Instrumentation tests

On a Linux machine with the Android SDK and KVM, and no emulator already running:

```
tools/run-emulator-tests.sh                 # Android 14, a Pixel 6's screen
EMULATOR_API=33 tools/run-emulator-tests.sh        # 26, 28, 29, 31, 33, 34, 35 and 36 run in CI
EMULATOR_DEVICE=none tools/run-emulator-tests.sh   # the emulator's own 320 dp wide screen
```

With a phone or emulator already connected: `./gradlew :app:connectedDebugAndroidTest
:media:export:connectedDebugAndroidTest`. The tests make their own media, put a few files
named "Drifter test …" into Music/DrifterTest, Movies/DrifterTest, Music/Drifter and
Movies/Drifter, and remove them again by that name; they also allow the app to read media
and to post notifications, and change the font size for one test and set it back to 100 %.
On a phone you use, expect those side effects.

`verify-pure.sh` expects a Gradle distribution at `/opt/gradle`; set `GRADLE_LIB` to the
`lib` folder of any Gradle 8.x install otherwise.

## Release build

The release build type is minified and resource-shrunk. No signing key is in the
repository and none should be.

1. Create a keystore once and keep it outside the project:
   `keytool -genkeypair -v -keystore drifter.jks -alias drifter -keyalg RSA -keysize 4096 -validity 10000`
2. Build: `./gradlew :app:assembleRelease`, then sign with `apksigner`, or add a
   `signingConfigs` block that reads the keystore path and passwords from
   `~/.gradle/gradle.properties` or environment variables (never from a committed file).
3. Before any public release: decide the final `applicationId` (it cannot change later),
   raise `versionCode`, run the device checklist in `feature-completion.md`.

CI builds the release variant unsigned on every push, so it is known to compile and to
survive minification, and the emulator job installs it (signed with a throwaway debug key
for that purpose only) and walks through it: a sound on the phone is listed, played and
paused, and the four modes and Settings are opened. Nothing else about the minified
app has been tested. A release for other people needs your own key, as above.
