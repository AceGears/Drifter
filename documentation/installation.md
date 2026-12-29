# Installing Drifter on a phone

This is a preview build for trying out, not a finished app. It has been run by automatic
tests on an Android emulator; **it has not been run on a phone before yours.** Expect
faults, and please say what you find.

Needs Android 8.0 or later.

## Install

1. On the phone, open this link in the browser:
   `https://github.com/AceGears/Drifter/releases/download/latest-debug/drifter-debug.apk`
2. The browser downloads `drifter-debug.apk` and may warn that the file can be harmful;
   that warning is shown for every app file from outside the Play Store. Choose to keep it.
3. Open the downloaded file. The first time, Android says the browser is not allowed to
   install apps and offers **Settings**: open it, turn on **Allow from this source**, go
   back, and choose **Install**.
4. Play Protect may ask whether to scan or install an app it does not know. Either answer
   is fine; choose **Install anyway** if it asks.
5. Open **Drifter**.

You can turn "Allow from this source" off again afterwards (Settings → Apps → the browser
→ Install unknown apps).

## Installing a newer build

**Uninstall the build you have first.** Every build is signed with a different throwaway
key, so Android refuses to install a new one over an old one ("App not installed" or "a
conflicting package"). Uninstalling removes Drifter's settings, playlists, favourites,
lyrics you typed and editing projects. It does not remove your music, your videos, or
anything Drifter exported or recorded: those are ordinary files in Music/Drifter and
Movies/Drifter.

A fixed signing key would let builds update in place. It has not been set up.

## What Drifter asks for, and when

Nothing is asked when the app starts. Each permission is asked the first time you use the
thing that needs it, and saying no only switches that thing off.

| Android asks | When | Without it |
|---|---|---|
| Music and audio | You press "Allow access" on the Music tab | The Music Player and the Music Editor's library list stay empty; a sound file can still be picked by hand |
| Photos and videos | You press "Allow access" on the Video tab | The video library stays empty; a video file can still be picked by hand in the Video Editor |
| Notifications | Your first export or screen recording | It still runs; you see no progress outside the app |
| Microphone | You press Record in the voice recorder, or record the screen or a video with sound | No sound is recorded |
| Camera | You open the video recorder | The video recorder cannot be used |
| Screen capture ("Start recording or casting?") | Every time you start a screen recording | Nothing is recorded |

On Android 14 and later, choosing "Select photos and videos" instead of "Allow all" shows
Drifter only the videos you ticked.

Android's page of all permissions for Drifter also lists two that you are never asked
about: **view network connections** and **run at startup**. Drifter did not ask for them;
they come with the library that draws home-screen widgets. Drifter has no internet
permission and no network code, and an automatic test confirms that Android refuses it a
network connection. See "Privacy" in `known-limitations.md`.

## The home-screen widget

1. Press and hold an empty place on the home screen, choose **Widgets**, find **Drifter**.
2. Drag it out. Its settings open: choose its look, then **Save**.
3. Press and hold the widget and drag its edges to resize it: 2 × 1, 4 × 1, 2 × 2, 4 × 2
   and 4 × 4 each have their own layout.

The widget shows "Tap to choose music" until something has been played.

## Removing Drifter

Settings → Apps → Drifter → Uninstall, or press and hold its icon and choose Uninstall.
Your music, videos, exports and recordings stay. To remove those too, delete the folders
Music/Drifter and Movies/Drifter with a file manager.

## Telling what went wrong

The most useful report says: the phone and its Android version, what you pressed, what you
expected, and what happened instead. The list of things to try, in order, is at the end of
`feature-completion.md`.
