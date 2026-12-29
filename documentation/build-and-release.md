# Building, installing and releasing

## What you need

- JDK 17 or 21.
- Android SDK with platform 36 and build-tools 35 or newer (Android Studio installs both).
- Internet access for the first build: Gradle downloads itself (8.14.3) and the libraries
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
survive minification. It has never been installed or run: nothing is known about whether
the minified app works.
