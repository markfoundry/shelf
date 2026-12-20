<p align="center">
  <img src="docs/brand/icon.png" width="120" alt="Shelf icon">
</p>

<h1 align="center">Shelf</h1>

An iOS-style App Library for Android. Apps are grouped into category folders, with Suggestions, Recently Added, a Work folder and an A to Z search.

The main use is as a normal app next to One UI Home. Open it from its "App Library" icon in the dock, from the side key, or from a Quick Settings tile. Shelf also has its own home screen (HomeActivity). That part is optional and never needed for the App Library.

No network code. Three permissions: QUERY_ALL_PACKAGES, PACKAGE_USAGE_STATS (only with your OK in Settings) and REQUEST_DELETE_PACKAGES (the Uninstall menu item).

## Install on the phone

```
adb install -r app/build/outputs/apk/release/app-release.apk
```

Debug and release are signed with the same debug key, so one can replace the other with `install -r` and the data stays.

## Use it as an App Library (One UI Home stays your home)

- Dock icon: open the One UI app drawer, find "App Library", long-press it, drag it into the dock.
- Side key: Settings > Advanced features > Side button > Double press > Open app > App Library.
- Quick Settings: pull down twice, tap the pencil (edit), drag "App Library" into the active tiles.
- Settings: long-press the search pill at the top of the App Library, then "Shelf Settings". Android may also show it on the App info page of the app. Only one icon is installed: App Library.
- Back closes the search or an open folder first, then leaves the App Library.
- Paused work apps cannot be turned on from Shelf while One UI Home is the home app (Android allows that only to the home app). Shelf shows a note; use the Work switch in Quick Settings.

## Optional: Shelf as the home app

Shelf Settings > Default home app. Shelf then also shows its own home screen with a dock and pages, and swiping left opens the App Library.

## Your data

All in Shelf's private folder (`files/`), plain text, written whole with AtomicFile:
- `overrides.txt`: your "Change category" choices (`p <package> <category>`).
- `launches.txt`: when you opened what (for Suggestions without usage access).
- `layout.txt`: the home screen, only if Shelf was used as the home app. `layout.txt.prev` is kept by "Reset home layout".
- A file Shelf cannot read or parse is renamed to `<name>.bad` (or `<name>.bad.<time>`) and Shelf starts fresh for that file. Nothing is ever written over it.

Phone checks: `docs/PHONE-CHECKLIST.md`. Plan: `docs/PLAN.md`. History: `docs/PROGRESS.md`.

## Licence

(c) 2026 Priyanshu Garg, under the [PolyForm Strict License 1.0.0](LICENSE): personal and other noncommercial use is fine. Sharing it or changing it is not, unless the owner agrees.
