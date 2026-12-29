#!/usr/bin/env python3
"""Checks the app's merged manifest: what the installed app really asks for and exposes.

Libraries add their own permissions and components when the manifests are merged, so the
manifests in this repository do not tell the whole story. This reads the merged result
(after `./gradlew :app:assembleDebug`) and fails if it contains a permission or an exported
component that is not listed here with its reason. Adding to these lists is a decision:
write down why.

    tools/check-manifest.py            check the debug build's merged manifest
    tools/check-manifest.py release    check the release build's (after :app:assembleRelease)
    tools/check-manifest.py FILE.xml   check that manifest
"""
import glob
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"

# Never allowed, whatever asks for it. Drifter is offline.
FORBIDDEN = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_WIFI_STATE",
    "android.permission.READ_PHONE_STATE",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.READ_CONTACTS",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
    "android.permission.SYSTEM_ALERT_WINDOW",
    "com.google.android.gms.permission.AD_ID",
    # Added by WorkManager (through the widget library) and removed in the app's manifest.
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.RECEIVE_BOOT_COMPLETED",
}

# Permission -> why the app has it.
PERMISSIONS = {
    "android.permission.READ_MEDIA_AUDIO": "list the music library (asked in the Music tab)",
    "android.permission.READ_MEDIA_VIDEO": "list the video library (asked in the Video tab)",
    "android.permission.READ_MEDIA_VISUAL_USER_SELECTED": "Android 14+: the user may give Drifter only the videos they choose",
    "android.permission.READ_EXTERNAL_STORAGE": "the same two, on Android 12 and earlier (maxSdk 32)",
    "android.permission.FOREGROUND_SERVICE": "playback, exports and recording continue outside the app",
    "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK": "music playback service",
    "android.permission.FOREGROUND_SERVICE_DATA_SYNC": "export service before Android 15",
    "android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING": "export service on Android 15+",
    "android.permission.FOREGROUND_SERVICE_MICROPHONE": "voice recorder and screen recorder with microphone",
    "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION": "screen recorder",
    "android.permission.WAKE_LOCK": "keep the processor awake while playing or exporting",
    "android.permission.POST_NOTIFICATIONS": "export progress and the screen recorder's Stop (asked just in time)",
    "android.permission.RECORD_AUDIO": "voice recorder; sound for screen and camera recordings (asked just in time)",
    "android.permission.CAMERA": "video recorder (asked when it is opened)",
}

# Suffixes of permissions an app defines for itself (not Android permissions).
OWN_PERMISSION_SUFFIXES = (".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",)

# Exported component -> why it is exported. A component guarded by a system permission
# (only the system can hold it) is reported but allowed.
EXPORTED = {
    "com.acegears.drifter.app.MainActivity": "launcher",
    "com.acegears.drifter.media.playback.PlaybackService": "media session for the system, Bluetooth and Android Auto; "
                                                             "controllers are checked in onConnect",
    "androidx.media3.session.MediaButtonReceiver": "headset or car play button resumes playback",
    "com.acegears.drifter.feature.widgets.DrifterWidgetReceiver": "the launcher updates the widget",
    "com.acegears.drifter.feature.widgets.WidgetConfigActivity": "the launcher opens the widget's settings",
}
# (component, action): the system finds the component by this intent filter.
REQUIRED_ACTIONS = [
    ("com.acegears.drifter.media.playback.PlaybackService", "androidx.media3.session.MediaLibraryService"),
    ("com.acegears.drifter.media.playback.PlaybackService", "android.media.browse.MediaBrowserService"),
    ("androidx.media3.session.MediaButtonReceiver", "android.intent.action.MEDIA_BUTTON"),
    ("com.acegears.drifter.feature.widgets.DrifterWidgetReceiver", "android.appwidget.action.APPWIDGET_UPDATE"),
]
SYSTEM_ONLY_PERMISSIONS = {
    "android.permission.BIND_JOB_SERVICE",
    "android.permission.BIND_REMOTEVIEWS",
    "android.permission.DUMP",
    # Media3's BluetoothValidationActivity (since 1.11): Android 16 and 17's Bluetooth
    # looks for an activity like it before it offers an app's media to a car or headset.
    # Only apps built into the system hold this permission, and the activity ends at once.
    "android.permission.BLUETOOTH_PRIVILEGED",
}


def main() -> int:
    wanted = sys.argv[1] if len(sys.argv) > 1 else "debug"
    if wanted.endswith(".xml"):
        paths = [wanted]
    else:
        paths = [p for p in glob.glob("app/build/intermediates/merged_manifest*/**/AndroidManifest.xml", recursive=True)
                 if f"/{wanted}/" in p]
    if not paths:
        print(f"check-manifest: no merged manifest found for '{wanted}'; build it first (./gradlew :app:assembleDebug)")
        return 2
    path = sorted(paths)[0]
    root = ET.parse(path).getroot()
    package = root.get("package", "")
    problems = []

    print(f"Merged manifest: {path}")
    print("Permissions:")
    for element in root.iter("uses-permission"):
        name = element.get(ANDROID + "name", "")
        limit = element.get(ANDROID + "maxSdkVersion")
        note = PERMISSIONS.get(name)
        own = name.endswith(OWN_PERMISSION_SUFFIXES)
        shown = name + (f" (up to SDK {limit})" if limit else "")
        if name in FORBIDDEN:
            problems.append(f"forbidden permission {name}")
            print(f"  FORBIDDEN  {shown}")
        elif note or own:
            print(f"  ok         {shown}: {note or 'defined by this app to guard its own receivers'}")
        else:
            problems.append(f"permission {name} is not on the list in tools/check-manifest.py")
            print(f"  UNLISTED   {shown}")

    print("Components:")
    application = root.find("application")
    for kind in ("activity", "activity-alias", "service", "receiver", "provider"):
        for element in ([] if application is None else application.findall(kind)):
            name = element.get(ANDROID + "name", "")
            if name.startswith("."):
                name = package + name
            exported = element.get(ANDROID + "exported")
            has_filter = element.find("intent-filter") is not None
            guard = element.get(ANDROID + "permission")
            if exported == "true" or (exported is None and has_filter):
                if name in EXPORTED:
                    print(f"  exported   {kind} {name}: {EXPORTED[name]}")
                elif guard in SYSTEM_ONLY_PERMISSIONS:
                    print(f"  exported   {kind} {name}: only to the system (requires {guard})")
                else:
                    problems.append(f"{kind} {name} is exported and not on the list in tools/check-manifest.py")
                    print(f"  UNLISTED   {kind} {name} exported" + (f" (requires {guard})" if guard else ""))
            else:
                print(f"  private    {kind} {name}")

    # Things that must be there. Lint cannot see these across modules, so they are checked here.
    def actions_of(component_name):
        found = set()
        for kind in ("activity", "service", "receiver"):
            for element in ([] if application is None else application.findall(kind)):
                if element.get(ANDROID + "name", "") == component_name:
                    for action in element.iter("action"):
                        found.add(action.get(ANDROID + "name"))
        return found

    for component_name, action in REQUIRED_ACTIONS:
        if action in actions_of(component_name):
            print(f"  required   {component_name} answers {action}")
        else:
            problems.append(f"{component_name} no longer answers {action}")
    if application is not None:
        if application.get(ANDROID + "allowBackup") != "false":
            problems.append("allowBackup is not false")
        if application.get(ANDROID + "usesCleartextTraffic") == "true":
            problems.append("usesCleartextTraffic is true")
        if application.get(ANDROID + "debuggable") == "true" and "debug" not in path.lower():
            problems.append("a build that is not the debug build is debuggable")

    queries = root.find("queries")
    if queries is not None:
        print("Can see other apps that:")
        for intent in queries.findall("intent"):
            for action in intent.findall("action"):
                print(f"  handle {action.get(ANDROID + 'name')}")
        for item in queries.findall("package"):
            print(f"  are named {item.get(ANDROID + 'name')}")

    if problems:
        print(f"\n{len(problems)} problem(s):")
        for problem in problems:
            print(f"  {problem}")
        return 1
    print("\nNo forbidden or unlisted permissions, no unlisted exported components.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
