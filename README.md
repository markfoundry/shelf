# Shelf

An iOS-style App Library for Android. Apps are grouped into category folders, with Suggestions, Recently Added, a Work folder and an A to Z search.

The main use is as a normal app next to One UI Home. Open it from its "App Library" icon in the dock, from the side key, or from a Quick Settings tile. Shelf also has its own home screen (HomeActivity). That part is optional and never needed for the App Library.

No network code. Three permissions: QUERY_ALL_PACKAGES, PACKAGE_USAGE_STATS (only with your OK in Settings) and REQUEST_DELETE_PACKAGES (the Uninstall menu item).

## Build

There is no system Java. Use the JDK that ships with Android Studio:

```
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew --offline :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
tools/check-release-permissions.sh
```

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release APK (R8, signed with the debug key): `app/build/outputs/apk/release/app-release.apk`
- `tools/check-release-permissions.sh` fails unless the release APK asks for exactly the three permissions.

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

## How to revert

Nothing to revert unless you chose Shelf as the home app. Shelf never changes the default home by itself.

If you did choose it:
- On the phone: Settings > Apps > Choose default apps > Home app > One UI Home.
- Or uninstall Shelf. Android falls back to One UI Home.
- Or with adb: list the home apps, then pick One UI Home:

```
adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME
adb shell cmd package set-home-activity <the One UI Home component from the list>
```

To remove the Quick Settings tile: edit Quick Settings and drag "App Library" out. Uninstalling Shelf removes it too.

## Your data

All in Shelf's private folder (`files/`), plain text, written whole with AtomicFile:
- `overrides.txt`: your "Change category" choices (`p <package> <category>`).
- `launches.txt`: when you opened what (for Suggestions without usage access).
- `layout.txt`: the home screen, only if Shelf was used as the home app. `layout.txt.prev` is kept by "Reset home layout".
- A file Shelf cannot read or parse is renamed to `<name>.bad` (or `<name>.bad.<time>`) and Shelf starts fresh for that file. Nothing is ever written over it.

## Feed an export back into table.txt

The grouping comes from `app/src/main/assets/grouping/table.txt` (format at the top of the file). Your choices on the phone always win over the table.

1. On the phone: Shelf Settings > Uncategorised apps (or All apps and categories) > Export > Share or Copy. Send the text to the chat.
2. "Uncategorised apps" export: a header (`# shelf other-export v1`, then table version, model, SDK, date, counts), then one line per app in Other: `package, label, platform category, installer, system|user, owner|work`, separated by tabs. For each app pick a category and add `p <package> <category>` under that category's section in `table.txt`.
3. "My category choices" export: already table lines (`p <package> <category>   # label`). Paste them as they are.
4. "All apps" export: the same columns plus category and reason. Use it to find wrong guesses, then fix them with `p` lines, an `x <prefix> <category>` line for a brand family, or a word on a `k` line.
5. Bump `version` at the top of `table.txt`, run the build above (the tests parse the table and print grouping reports to `app/build/grouping-report-*.txt`), and install.
6. Apps you already moved by hand keep your choice. To let the new table decide, use "Reset to automatic" in Change category.

## Emulator (development only)

The scripts and checks assume the AVD `stax_test` on `emulator-5556`:

```
a() { ~/Library/Android/sdk/platform-tools/adb -s emulator-5556 "$@"; }
a emu avd name                                   # must print stax_test
tools/stubs/make-stubs.sh install                # 60 stub apps for a realistic app list
a shell am start -W -n com.markfoundry.shelf/.LibraryActivity    # cold start time (TotalTime)
a shell appops set com.markfoundry.shelf GET_USAGE_STATS allow   # usage access
a shell cmd uimode night yes                     # dark mode (no to undo)
a shell settings put system font_scale 1.3       # large text (1.0 to undo)
a shell cmd overlay enable com.android.internal.systemui.navbar.threebutton    # 3-button navigation
a shell cmd overlay disable com.android.internal.systemui.navbar.threebutton
a shell cmd overlay enable com.android.internal.systemui.navbar.gestural
a shell settings put global animator_duration_scale 0   # animations off (1 to undo)
```

- Work profile: `a shell pm create-user --profileOf 0 --managed ShelfWork`, `a shell am start-user -w <id>`, `tools/stubs/make-stubs.sh install --user <id> --only-work`. Pause it with the Quick Settings "Work apps" tile. Remove it with `a shell pm remove-user <id>`.
- Quick Settings tile: `a shell cmd statusbar add-tile com.markfoundry.shelf/.LibraryTileService`. `cmd statusbar click-tile` does nothing after a force-stop; tap the tile instead.
- Debug builds only: `--ez shelf.fault true` on the LibraryActivity start arms one view fault (the screen falls back to the last good snapshot, nothing crashes). `--ez shelf.refresh true` recomputes Suggestions now.
- Optional home screen on the emulator: `a shell cmd package set-home-activity com.markfoundry.shelf/.HomeActivity`; back to the Pixel launcher with `com.google.android.apps.nexuslauncher/.NexusLauncherActivity`.
- Clean up: `tools/stubs/make-stubs.sh uninstall` (it only removes the stub packages).

Phone checks: `docs/PHONE-CHECKLIST.md`. Plan: `docs/PLAN.md`. History: `docs/PROGRESS.md`.

## Licence

(c) 2026 Priyanshu Garg, under the [PolyForm Strict License 1.0.0](LICENSE): personal and other noncommercial use is fine. Sharing it or changing it is not, unless the owner agrees.
