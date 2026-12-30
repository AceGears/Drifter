#!/usr/bin/env python3
"""Walks through the minified (release) build on a running emulator, from outside the app.

The instrumentation tests cannot run against the minified build: they build the app's own
classes and the libraries' (a player, a database, a media controller) themselves, and
minifying removes from the app whatever the app itself does not use. Keeping all of that
would no longer be the app that is published. So this does what a person with the phone in
hand would do first, through `adb` alone: it puts a sound on the phone, starts the app,
sees the sound listed, plays and pauses it, opens each of the four modes and Settings, and
looks for a crash after every step.

Usage: minified-walk.py   (ADB may name the adb to use; the app must be installed)
Exit status 0 when every step that could be taken passed.
"""
import math
import os
import re
import struct
import subprocess
import sys
import tempfile
import time
import wave
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB", "adb")
PACKAGE = "com.acegears.drifter"
ACTIVITY = PACKAGE + "/com.acegears.drifter.app.MainActivity"
TITLE = "Drifter test minified tone"
ON_PHONE = "/sdcard/Music/" + TITLE + ".wav"
PAUSE = float(os.environ.get("WALK_PAUSE", "2"))
TABS = ["Music", "Audio edit", "Video", "Video edit"]


class Failed(Exception):
    pass


def adb(*args, timeout=60):
    """What an adb command printed; an empty string when it failed or took too long."""
    try:
        done = subprocess.run([ADB, *args], capture_output=True, text=True, timeout=timeout, errors="replace")
        return done.stdout
    except (subprocess.TimeoutExpired, OSError):
        return ""


def shell(command, timeout=60):
    return adb("shell", command, timeout=timeout)


class Node:
    def __init__(self, text, described, bounds):
        self.text, self.described, self.bounds = text, described, bounds
        # On the Android 12 and 13 emulators the dump names Drifter's four tabs but gives them
        # no place at all ([0,0][0,0]); everything else on the screen has one.
        self.placed = bounds != (0, 0, 0, 0)

    def middle(self):
        left, top, right, bottom = self.bounds
        return (left + right) // 2, (top + bottom) // 2


# The window's width and where it ends at the foot, from the last dump read.
window = (1080, 2400)


def parse(dump):
    """The nodes of a `uiautomator dump` that have words or a spoken description and are on the screen."""
    nodes = []
    try:
        root = ET.fromstring(dump)
    except ET.ParseError:
        return nodes
    global window
    width = None
    for element in root.iter("node"):
        text = element.get("text") or ""
        described = element.get("content-desc") or ""
        found = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", element.get("bounds") or "")
        if not found:
            continue
        bounds = tuple(int(part) for part in found.groups())
        if width is None:
            # The first node is the window, and as wide as the screen: what lies beside it (the
            # next tab's screen, kept ready) is not on the screen and cannot be pressed. Its
            # height is not taken: on Android 12 and 13 it ends above the system's bar at the
            # foot, under which Drifter's own tabs are drawn.
            width = bounds[2]
            window = (bounds[2], bounds[3])
        node = Node(text, described, bounds)
        x, y = node.middle()
        if (text or described) and (not node.placed or (0 <= x <= width and y >= 0 and bounds[2] > bounds[0] and bounds[3] > bounds[1])):
            nodes.append(node)
    return nodes


def screen():
    # Taken away first: a dump that fails (the screen never came to rest) must not be read as the one before.
    shell("rm -f /sdcard/drifter-window.xml")
    shell("uiautomator dump /sdcard/drifter-window.xml", timeout=40)
    global last_dump
    last_dump = shell("cat /sdcard/drifter-window.xml 2>/dev/null")
    return parse(last_dump)


last_dump = ""


def left_out(names):
    """For a failure's message: where the dump has [names] that were not taken as on the screen, and the window's own size."""
    try:
        root = ET.fromstring(last_dump)
    except ET.ParseError:
        return "the last dump could not be read (%d characters)" % len(last_dump)
    every = list(root.iter("node"))
    window = every[0].get("bounds") if every else "none"
    named = ["%s %s" % (e.get("text") or e.get("content-desc"), e.get("bounds")) for e in every
             if (e.get("text") or e.get("content-desc")) in names]
    return "window %s, %d nodes in all; by name in the dump: %s" % (window, len(every), "; ".join(named) or "none")


def words(nodes):
    return " | ".join(sorted({node.text or node.described for node in nodes}))


def find(nodes, exactly=None, holding=None, placed=False):
    """The first node whose words or description are [exactly] that, or hold [holding]; with [placed], only one that has a place on the screen."""
    for node in nodes:
        if placed and not node.placed:
            continue
        for said in (node.text, node.described):
            if exactly is not None and said == exactly:
                return node
            if holding is not None and said and holding in said:
                return node
    return None


def crashed():
    log = adb("logcat", "-d", timeout=60)
    at = log.find("FATAL EXCEPTION")
    while at != -1:
        part = log[at:at + 4000]
        if PACKAGE in part:
            return part
        at = log.find("FATAL EXCEPTION", at + 1)
    return ""


def wait_for(what, found, seconds=40):
    """Looks at the screen until [found] accepts it; what was accepted is given back."""
    deadline = time.time() + seconds
    nodes = []
    while True:
        nodes = screen()
        result = found(nodes)
        if result:
            return result
        crash = crashed()
        if crash:
            raise Failed("the app crashed while waiting for %s:\n%s" % (what, crash))
        if time.time() >= deadline:
            raise Failed("waited %d s for %s. On screen: %s" % (seconds, what, words(nodes) or "(nothing could be read)"))
        time.sleep(PAUSE)


def tap(node):
    if node.placed:
        x, y = node.middle()
    elif node.text in TABS:
        # A tab the dump gave no place: pressed where the bar's items lie, each a quarter of
        # the width, a little above the window's foot. The step after it sees whether it took.
        width, foot = window
        x, y = int((TABS.index(node.text) + 0.5) * width / 4), int(foot * 0.97)
    else:
        raise Failed("\"%s\" is named on the screen but has no place there to press" % (node.text or node.described))
    shell("input tap %d %d" % (x, y))


def step(done):
    crash = crashed()
    if crash:
        raise Failed("the app crashed after: %s\n%s" % (done, crash))
    if not shell("pidof " + PACKAGE).strip():
        raise Failed("the app is no longer running after: " + done)
    print("  ok: " + done, flush=True)


def make_tone(path, seconds=30, rate=22050):
    with wave.open(path, "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(rate)
        out.writeframes(b"".join(struct.pack("<h", int(9000 * math.sin(2 * math.pi * 440 * n / rate))) for n in range(seconds * rate)))


def put_a_sound_on_the_phone():
    """True when Android lists the sound afterwards. Not being able to is the emulator's matter, not the app's."""
    with tempfile.TemporaryDirectory() as folder:
        tone = os.path.join(folder, "tone.wav")
        make_tone(tone)
        shell("mkdir -p /sdcard/Music")
        adb("push", tone, ON_PHONE, timeout=120)
    # Older Androids are told by a broadcast, newer ones by a call; whichever this one knows.
    shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file://%s'" % ON_PHONE.replace(" ", "%20"))
    shell("content call --uri content://media --method scan_file --arg '/storage/emulated/0/Music/%s.wav'" % TITLE)
    for _ in range(15):
        listed = shell("content query --uri content://media/external/audio/media --projection _display_name")
        if TITLE in listed:
            return True
        time.sleep(PAUSE)
    return False


def playing_by_android():
    """True or False as Android's own record of media sessions says; None when it cannot be read there."""
    record = shell("dumpsys media_session")
    at = record.find(PACKAGE)
    if at == -1:
        return None
    state = re.search(r"state=PlaybackState \{state=(?:[A-Z_]+\()?(\d+)", record[at:at + 3000])
    return None if state is None else state.group(1) == "3"


def walk():
    # What a person would have allowed when asked. An Android that does not have one of them says so and goes on.
    for permission in ("READ_MEDIA_AUDIO", "READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE", "POST_NOTIFICATIONS"):
        shell("pm grant %s android.permission.%s" % (PACKAGE, permission))
    with_sound = put_a_sound_on_the_phone()
    print("  " + ("a sound was put into the phone's library" if with_sound else
                  "this Android did not list the sound that was pushed to it: listing and playing are left out"), flush=True)

    adb("logcat", "-c")
    shell("am start -W -n " + ACTIVITY)
    try:
        wait_for("the four tabs", lambda nodes: all(find(nodes, exactly=tab) for tab in TABS), seconds=60)
    except Failed as failure:
        raise Failed("%s. %s" % (failure, left_out(TABS)))
    step("started and shows its four tabs")

    heard = "not tried"
    if with_sound:
        wait_for("the sound on the music home", lambda nodes: find(nodes, holding=TITLE), seconds=90)
        step("found the sound on the phone and lists it")
        tap(wait_for("a Play button", lambda nodes: find(nodes, exactly="Play", placed=True)))
        # While it plays the screen's progress keeps moving, and a screen that never comes to
        # rest cannot be read from outside. Android's own record of media sessions says
        # whether it plays, and a media key (as a headset sends) pauses it.
        by_android = None
        for _ in range(30):
            by_android = playing_by_android()
            if by_android:
                break
            time.sleep(PAUSE / 2)
        if by_android is False:
            raise Failed("Play was pressed; half a minute later Android's record of media sessions still does not say playing")
        heard = "by Android's own record of media sessions" if by_android else "not checked: that record could not be read on this Android"
        step("plays the sound (%s)" % heard)
        shell("input keyevent 127")
        wait_for("the screen to say it is paused", lambda nodes: find(nodes, exactly="Play") and not find(nodes, exactly="Pause"), seconds=60)
        if playing_by_android():
            raise Failed("the screen says paused; Android's record of media sessions says it is still playing")
        step("pauses it at a media key")

    # What stands at the head of each mode's first screen, whatever the screen's size.
    marks = {"Audio edit": "Music Editor", "Video": "Videos", "Video edit": "Video Editor", "Music": "Search music"}
    for tab in ("Audio edit", "Video", "Video edit", "Music"):
        tap(wait_for("the tab " + tab, lambda nodes: find(nodes, exactly=tab)))
        # Seen on the screen, not only named: the next tab's screen is kept ready beside this one.
        wait_for("the first screen of " + tab, lambda nodes: find(nodes, holding=marks[tab], placed=True))
        step("opens " + tab)
        if tab == "Audio edit":
            # Its first screen has the Settings button in plain sight.
            tap(wait_for("the Settings button", lambda nodes: find(nodes, exactly="Settings", placed=True)))
            wait_for("Settings", lambda nodes: find(nodes, exactly="Appearance", placed=True) and find(nodes, holding="Drifter Signature", placed=True))
            step("opens Settings, which has read the saved settings")
            shell("input keyevent 4")
            wait_for("the tabs after Settings", lambda nodes: all(find(nodes, exactly=name) for name in TABS) and not find(nodes, exactly="Appearance"))
            step("closes Settings with Back")
    return with_sound, heard


def main():
    try:
        with_sound, heard = walk()
    except Failed as failure:
        print("MINIFIED BUILD: the walk through it stopped. " + str(failure))
        return 1
    finally:
        shell("rm -f '%s'" % ON_PHONE)
    if with_sound:
        print("MINIFIED BUILD: installed, started, listed a sound on the phone, played it (%s), paused it at a media key, "
              "opened its four modes and Settings, and did not crash." % heard)
    else:
        print("MINIFIED BUILD: installed, started, opened its four modes and Settings, and did not crash. "
              "No sound could be put on this Android, so listing and playing were not tried.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
