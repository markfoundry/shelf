# Phone checklist (S24, One UI 9, Android 17)

Shelf runs as a standalone App Library. One UI Home stays the home app. Do not set Shelf as home for these checks.

## Set up

1. `adb install -r tmp/shelf-final-release.apk` (or the release APK from the build).
2. Put the "App Library" icon in the One UI dock: app drawer, long-press "App Library", drag it into the dock.
3. Side key: Settings > Advanced features > Side button > Double press > Open app > App Library.
4. Quick Settings: pull down twice, pencil (edit), drag "App Library" into the active tiles.
5. Optional: Shelf Settings > Usage access > allow. Suggestions then also learn from apps opened outside Shelf.

## Check (write down anything that fails, with a screenshot)

Opening
- [ ] Each way opens the App Library: dock icon, side key double press, Quick Settings tile (also from the lock screen: it asks to unlock first, then opens).
- [ ] It opens fast with icons drawn. If it feels slow: `adb shell am start -W -n com.markfoundry.shelf/.LibraryActivity` three times after `adb shell am force-stop com.markfoundry.shelf` and send the TotalTime lines.
- [ ] Opening it again (any way) never stacks a second copy: one Back leaves it.

Looks
- [ ] Wallpaper shows behind a scrim. Status bar icons and folder labels are readable on a light wallpaper and on a dark one, in light and in dark mode.
- [ ] Large font (Settings > Display > Font size, near max): no clipped folder titles, search letters or Settings rows.
- [ ] 3-button navigation and gestures both: nothing important hides under the bar. With buttons, a see-through bar sits behind them.
- [ ] Optional: Shelf Settings > Blur the wallpaper. Does it blur? (It may not, in battery saver or if One UI turns blur off.)

Folders, search, menus
- [ ] Tap a folder: it opens; tap outside or Back closes it. Tap an app: it opens once, even on a fast double tap.
- [ ] Tap the search pill: keyboard up, typing filters, Go opens the first hit. Back hides the keyboard, then closes search, then leaves.
- [ ] Drag along the A to Z strip on the right edge: it scrolls the list and does not trigger the system back gesture.
- [ ] Long-press an app: Change category, App info, Uninstall (not for system apps). The pressed icon stays lit above the dim.
- [ ] Change category on one app: it moves now and stays moved after a reboot.
- [ ] Long-press the search pill: "Shelf Settings" opens Settings.

Settings and exports
- [ ] Every row works: Usage access, Category order, Combine Finance, Smallest folder, Blur, Uncategorised apps, All apps and categories, About.
- [ ] Uncategorised apps > Export > Share: the share sheet opens with the text. Copy also works. Send both exports (uncategorised and all apps) to the chat: they drive the next table update.

Work profile (if you have one)
- [ ] Work apps appear only in the Work folder (badged) and in search.
- [ ] Pause work apps from Quick Settings: the icons turn grey. Tapping one shows "Work apps are paused. Turn them on in Quick Settings." (Shelf is not allowed to turn them on while One UI Home is home.)
- [ ] Do Secure Folder or Dual Messenger apps show up in the Work folder or in search? Note what you see.

Robustness
- [ ] Install, update and uninstall an app while the App Library is open: the folders update within a second.
- [ ] Leave it in the background for a day, then open it: it opens normally, no crash.
- [ ] Disable an app in Settings > Apps: it leaves the App Library. Enable it: it comes back.

## If something goes wrong

- Crash or blank screen: `adb logcat -d | grep -E " Shelf |AndroidRuntime" > shelf-log.txt` and send the file.
- Memory kills on Android 17: `adb shell dumpsys activity exit-info com.markfoundry.shelf | head -40`.
- Nothing to revert: One UI Home was never replaced. Uninstall Shelf to remove everything, including the tile.
