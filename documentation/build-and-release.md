# Building, installing and releasing

## What you need

- JDK 17 or 21.
- Android SDK with platform 36 and build-tools 35 or newer (Android Studio installs both).
- Internet access for the first build: Gradle downloads itself (8.14.3) and the libraries
  from `dl.google.com`, `repo.maven.apache.org` and `plugins.gradle.org`.

## Build on GitHub (no computer needed)

`.github/workflows/build.yml` runs on every push and on demand:

1. Runs the unit tests of the pure modules.
2. Builds `app-debug.apk`.
3. Uploads it as the artifact **drifter-debug-apk**.

To get the APK on a phone: open the repository on GitHub → Actions → the latest "Build"
run → Artifacts → download `drifter-debug-apk`, unzip, open the APK. Android asks once for
permission to install from that source.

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

The release build has not been attempted.
