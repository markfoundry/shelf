# Shelf: build plan

Shelf is a personal Android launcher for one phone, a Samsung Galaxy S24 (SM-S921E, One UI, Android 15 or 16, Owner profile user 0 plus a Work profile user 10). Its centrepiece is an iOS-style App Library: every app, sorted automatically into category tiles, one swipe past the last home page. The home screen exists because a launcher must be the HOME app. It stays simple.

This document is the whole brief. The builder cannot ask questions. Where a choice belongs to the owner, the recommended answer is built and the choice is listed in section 8.

## 0. Hard rules for the builder

- Only device: the emulator `emulator-5556` (AVD `stax_test`, Android 15, API 35, arm64, 1080x2400, 420 dpi). Pass `-s emulator-5556` on every adb call. Check `adb -s emulator-5556 emu avd name` prints `stax_test` before the first use in a session. Never start or use the AVD `spindle_test`. Never touch a real phone.
- Leave the emulator as found at the end of each session: restore the home app (5.2), uninstall the stubs, remove the work profile. Never touch `in.stax.stax`, `com.markfoundry.keyboard`, `com.priyanshu.tideline`.
- Paths: adb `/Users/priyanshu.garg/Library/Android/sdk/platform-tools/adb`, SDK `/Users/priyanshu.garg/Library/Android/sdk` (platforms 34, 35, 36; build-tools 36.0.0). There is no system Java: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` for Gradle and for `apksigner`.
- Never modify `/Users/priyanshu.garg/markLab/keyboard`. Reading it and copying its Gradle wrapper files is fine (same owner).
- Scratch files only in `/Users/priyanshu.garg/markLab/shelf/tmp/` (gitignored). Never `/tmp`. No git commits or pushes unless the owner asks.
- No code copied from Launcher3, Lawnchair, Niagara or any other launcher. Ideas only.
- No network code. No `INTERNET` permission. Grouping never calls out.
- Shell is zsh: an unquoted `$VAR` holding several words is not split. Use a function, for example `a() { /Users/priyanshu.garg/Library/Android/sdk/platform-tools/adb -s emulator-5556 "$@"; }`.

## 1. Scope

### v1 must-haves
Library (the first thing built, M1 and M2):
- Last page of the pager. Search bar on top. Below it a 2-column grid of rounded tiles: Suggestions, Recently Added, then one tile per non-empty category.
- A tile holds a 2x2 slot grid. Up to 4 apps: 4 big icons. 5 or more: 3 big icons, and slot 4 is a mini cluster of the next 4 apps as small icons. Tap a big icon: launch. Tap the mini cluster, the tile background or the tile title: open the category panel (all apps of the category, 4 columns, with labels, scrollable). Suggestions never expands (always exactly 4 big icons).
- Tap the search bar: full A to Z list (icon plus label rows, section letters, side index strip), keyboard up, typing filters live, Enter launches the first hit.
- Auto-grouping engine, user overrides, the "Other" assignment screen with text export (section 3).
- Long-press on a Library icon: Add to Home (greyed "On Home" when already there), Change category, App info, Uninstall.

Home (kept simple, M3):
- Pages of a 4x6 flow grid, a 4-slot dock, page dots (last dot is a small grid glyph for the Library). The dock and dots fade out as the pager enters the Library page.
- Flow layout like iOS: icons always pack in reading order, no gaps, no free placement. A page is an ordered list.
- Long-press an icon: menu with Remove from Home, App info, Uninstall. Keep the finger down and move past slop: the menu closes and a drag starts. Drag reorders within a page, across pages (hold at the screen edge 600 ms) and in or out of the dock.
- Long-press empty space: Wallpaper (fires `Intent.ACTION_SET_WALLPAPER`), Shelf Settings.
- Swipe down on a home page: opens the same search overlay as the Library search bar.
- Home button (new HOME intent while Shelf is already in front): close any overlay, else animate to page 1.
- New apps go to the Library only (default). A setting can append them to the last home page instead.
- First-run seeding. Dock: the default dialer, SMS app, browser and camera, resolved by intent, in that order, skipping any that do not resolve. Page 1: up to 20 apps from the ordered list in `assets/seed.txt` that are installed (start it with: Gallery or Photos, Play Store, Settings, Clock, Calendar, Gmail, Maps, YouTube, WhatsApp, Instagram, Chrome if not in dock, Contacts, Notes, Calculator, My Files, Spotify, GPay, PhonePe, Slack, Shelf Settings). Everything else lives in the Library only. Settings has "Add all apps to Home" for the full iOS look.
- Settings screen (own activity, also has a launcher icon named "Shelf Settings" so it can be reached from any launcher): Set as default home app, Usage access (with current state), New apps go to (Library only / Home), Category order (By use / Fixed), Combine Finance with Productivity, Uncategorised apps, All apps and categories, Add all apps to Home, Reset home layout, About (version, table version, counts per layer).

### v1.1 (after the owner has used v1 on the phone)
- App shortcuts in the long-press menu (`LauncherApps.getShortcuts`, only works while Shelf is the default home).
- Pin requests (`ACTION_CONFIRM_PIN_SHORTCUT`), so "Add to Home screen" from Chrome works.
- Drag from the Library straight onto a home page. Hide a home page. Wallpaper parallax.
- Import a pasted table update from the clipboard in Settings.

### Deferred, one reason each
- Widgets: needs `AppWidgetHost`, bind-permission flow, cell spans, resize, id persistence. It also breaks the simple flow layout. Largest single feature of any launcher.
- Notification badges: needs a `NotificationListenerService` and another special access.
- Home-screen folders: the Library already does the grouping, and folders double the drag logic.
- Icon packs and themed icons: cosmetic, and themed (monochrome) icons need per-app fallbacks.
- Private Space apps: needs `ACCESS_HIDDEN_PROFILES`, and Samsung phones use Secure Folder instead.
- Landscape and tablets: the phone is used in portrait. The activity is locked to portrait.

## 2. Architecture

### Toolkit decision
Plain framework Views in Kotlin. No AndroidX, no Compose, no coroutines. Dependencies: Kotlin stdlib, JUnit 4 for tests. Reasons: (1) it matches the keyboard project exactly, so the build files are a copy; (2) a home app is restarted often, and a View app with no libraries cold-starts fastest; (3) the hard parts (pager with drag across pages, custom tiles) need custom touch code in either toolkit, and in Views that code is direct; (4) the lists are small (about 200 apps), so `ListView` and `GridView` are enough.
Escape hatch: if the A to Z list or the pager cannot hold 60 fps on the emulator after one honest optimisation pass, the builder may set `android.useAndroidX=true` and add only `androidx.recyclerview` and/or `androidx.dynamicanimation`. Say so in the README and update the hygiene test on purpose.

### Build files
Copy from the keyboard and adjust: `settings.gradle.kts` (rootProject.name "shelf"), root `build.gradle.kts` (AGP 9.0.1, Kotlin 2.3.20), `gradle.properties` (same six lines), `gradle/wrapper/*`, `gradlew`. `app/build.gradle.kts`: namespace and applicationId `com.markfoundry.shelf`, minSdk 30, compileSdk 36, targetSdk 36, Java 17, `isMinifyEnabled = true` for release, and the keyboard's signing rule reduced to: `keystore.properties` present uses it, absent signs release with the debug key and prints a warning. Drop the bundle guard and the `launcherIcon` property. Source root `app/src/main/kotlin`. Build: `./gradlew :app:assembleDebug :app:testDebugUnitTest`, release `./gradlew :app:assembleRelease`.

### Packages and files (`com.markfoundry.shelf`)
```
ShelfApp.kt            Application. Owns AppRepository and IconCache.
HomeActivity.kt        The HOME activity. Insets, back, home-press, hosts PagerLayout and DragLayer.
SettingsActivity.kt    Settings list. AssignActivity.kt: Other / All apps lists, reassign, export.
group/  PURE KOTLIN, no android.* imports
  Category.kt  AppFacts.kt  GroupingTable.kt (parser)  Tokenizer.kt  GroupingEngine.kt  Overrides.kt  Exporter.kt
model/  PURE KOTLIN
  AppKey.kt  AppEntry.kt  LibraryBuilder.kt (tiles and ordering)  HomeLayout.kt (flow ops)  LayoutCodec.kt
  LaunchLog.kt  UsageScorer.kt  SearchRanker.kt  Seeder.kt
data/   Android side
  AppRepository.kt (LauncherApps load, callbacks, snapshot publish)  SignalCollector.kt  UsageSource.kt
  Store.kt (AtomicFile read and write)  IconLoader.kt  IconCache.kt  Profiles.kt  Launcher.kt (start, app info, uninstall)
ui/
  PagerLayout.kt  HomePageView.kt  DockView.kt  PageDots.kt  IconView.kt  DragLayer.kt  DragController.kt  PopupMenuView.kt
  library/LibraryPageView.kt  CategoryTileView.kt  CategoryPanelView.kt  SearchOverlayView.kt  AzIndexView.kt
  Motion.kt (durations, interpolators, a 30-line spring)  Theme.kt (colours, sizes)  Insets.kt
```
Rule: everything in `group/` and `model/` is tested on the JVM. Android classes turn platform objects into plain data (`AppFacts`) before calling in.

### Data model
- `AppKey(packageName, className, userSerial)`. `userSerial` from `UserManager.getSerialNumberForUser` (stable across reboots). Flat form `pkg/cls#serial`.
- `AppEntry(key, label, facts: AppFacts, category, reason, firstInstallTime, isSystem, isWork, isPaused)`.
- `AppFacts(packageName, label, platformCategory: Int, isGameFlag, isSystem, signals: Set<String>, installer: String?)`.
- `Snapshot(apps: List<AppEntry>, library: LibraryState, layout: HomeLayout, version: Int)`: immutable, built on the model thread, posted to the main thread. Views only ever render a snapshot.

### Storage: small text files, not SQLite
All data is a few hundred short rows, read whole at start and written whole on change. Line-based text is diffable, pastes into a chat, and parses in JVM tests (`org.json` is stubbed in unit tests, so avoid it). Files in `filesDir`, written through `android.util.AtomicFile`, tab-separated, first line `v1`:
- `layout.txt`: `grid 4 6`, then `d <appkey>` lines for the dock and `h <page> <appkey>` lines in order.
- `overrides.txt`: `p <package> <category>` lines (same syntax as the bundled table).
- `launches.txt`: append-only `<epochMs> <appkey>`. Compact to the newest 3000 lines when it passes 4000.
- Settings and the cached category order: framework `SharedPreferences`.
A layout entry whose app is missing is kept for a paused or unavailable profile and dropped for an uninstalled package. Corrupt or unknown-version file: rename to `*.bad`, start fresh, never crash.

### Threading
- One `HandlerThread` "shelf-model" owns all mutable state: load, regroup, layout edits, file writes. `LauncherApps.registerCallback(cb, modelHandler)` delivers there.
- Icons: a 2-thread executor. Main thread: views, touch, animation only. No disk or Binder calls on the main thread except `startMainActivity`.

### Icons
- Load with `LauncherActivityInfo.getIcon(densityDpi)`. Render once into an `ARGB_8888` bitmap at 60 dp (56 dp in the dock is the same bitmap). One shape for all icons: a rounded square, corner radius 22.5% of the side (iOS-like).
- `AdaptiveIconDrawable`: draw background then foreground layers scaled so the 72/108 safe zone fills the bitmap, clipped to the shape. Legacy icon: if its four corner pixels are opaque, draw full-bleed and clip; else draw at 82% on a plate (#F2F2F7 light, #2C2C2E dark).
- Work badge: `PackageManager.getUserBadgedIcon(drawable, user)` on the finished bitmap, so the system badge is used. Paused or suspended: draw through a greyscale `ColorMatrix` at 60% alpha.
- `IconCache`: `LruCache<AppKey, Bitmap>` with a 48 MB cap. Order of loading: dock and current page, then Suggestions and Recently Added, then the rest. Views show a neutral plate until the bitmap arrives and then fade it in over 120 ms. Mini-cluster icons draw the same bitmap scaled down. Invalidate an entry on `onPackageChanged`.
- Disk cache (`cacheDir/icons/<hash>.webp`, keyed by key plus `lastUpdateTime`) only if M6 measures cold start to full icons above 500 ms.

### Pager, Library scroll, gestures
- `PagerLayout`: custom `ViewGroup`, children are N `HomePageView` plus one `LibraryPageView`. Horizontal paging with `VelocityTracker` and `OverScroller`, snap to page, 30% rubber band at both ends. Only the current page and its neighbours are attached for drawing.
- `HomePageView` and `DockView`: custom ViewGroups laying out `IconView`s. `IconView` is one custom View that draws bitmap and label itself (cached `StaticLayout`, single line, ellipsis). No nested layouts.
- `LibraryPageView`: a `ScrollView` holding the search bar and a custom 2-column tile grid. `CategoryTileView` is one View that draws its plate, 3 to 4 big icons and the mini cluster, and does its own hit testing. About 15 tiles, so no recycling is needed.
- `CategoryPanelView`: framework `GridView`, 4 columns. `SearchOverlayView`: `EditText` plus `ListView` plus `AzIndexView` (a custom strip, touch maps y to a letter and calls `setSelection`).
- Touch arbitration lives in `PagerLayout.onInterceptTouchEvent`. After touch slop: mostly horizontal means page scroll. Mostly vertical and downward, on a home page, starting below the status bar means open search (the overlay follows the finger, commits past 25% of the height or on a fling). On the Library page vertical moves belong to its ScrollView. A long-press (400 ms, no move past slop) belongs to the icon. Once a drag starts, `DragLayer` takes every event until up or cancel.
- Drag: own `DragLayer` (top-level `FrameLayout`), not `startDragAndDrop`. It draws the lifted bitmap at 1.1x under the finger. `DragController` asks `HomeLayout` for the insert index under the finger; other icons shift with 150 ms translations. Drop commits one layout edit on the model thread. Cancel restores the snapshot. A page that overflows pushes its last icon to the next page (create one if needed). Empty pages are removed on drop, except page 1.

### Animation list (cheap: only translation, scale, alpha, all on views with hardware layers during the run)
- Icon press: scale to 0.92 in 80 ms, back with the spring. Launch: `ActivityOptions.makeClipRevealAnimation` from the icon bounds, plus `sourceBounds`.
- Tile to panel: the panel scales and fades from the tile's bounds to its final rect, 250 ms, decelerate; the rest of the Library dims to 40%. Close is the reverse, 200 ms.
- Page dots: the active dot cross-fades and scales with the pager's scroll fraction. Dock and dots fade with the fraction of the Library page on screen.
- Search overlay: slides down with the finger, A to Z rows fade in. Popup menu: scale from the icon with a 150 ms overshoot. Drag shifts: 150 ms.
- Respect "remove animations": if `Settings.Global.ANIMATOR_DURATION_SCALE` is 0, all of the above are instant.

### Visual style
- iOS-inspired. Tiles: 24 dp corner plates, white at 22% alpha in light, black at 28% in dark, title under the tile in 13 sp medium. Search bar: a 44 dp pill. Home labels 12 sp with a soft shadow.
- Light and dark follow the system (`uiMode`). Label colour over the wallpaper follows `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)` and `WallpaperColors.HINT_SUPPORTS_DARK_TEXT` (API 31; below that use white with shadow). Re-read on `addOnColorsChangedListener`.
- Wallpaper: theme parent `@android:style/Theme.DeviceDefault.Wallpaper.NoTitleBar`, `windowShowWallpaper=true`, transparent `windowBackground`. No permission is needed to show it.
- Library background: a scrim over the wallpaper (black 35% dark, white 30% light), alpha tied to the pager fraction every frame. Blur is optional and only when safe: API 31+, `WindowManager.isCrossWindowBlurEnabled()` true, then set `FLAG_BLUR_BEHIND` and `blurBehindRadius` (about 40 px) once the Library page has settled, and clear it when leaving. Listen with `addCrossWindowBlurEnabledListener` (battery saver turns blur off). Never change the radius per frame. If it drops frames or does not blur the wallpaper, ship the scrim only. The emulator reports `ro.surface_flinger.supports_background_blur=1`, so this can be tried there; One UI is unknown.
- Edge to edge: enforced for targetSdk 35+ on Android 15 and with no opt-out on 16. On API 30 to 34 call `window.setDecorFitsSystemWindows(false)` and make both bars transparent. Apply `WindowInsets` by hand: status bar and cutout inset on top of pages and the Library, navigation or gesture inset under the dock. Set `isNavigationBarContrastEnforced = false`.

## 3. The grouping engine

### Categories (13)
`social`, `productivity`, `finance`, `utilities`, `creativity`, `entertainment`, `shopping` (shown as "Shopping & Food"), `travel`, `reading` ("Information & Reading"), `health` ("Health & Fitness"), `games`, `education`, `other`.
Why: these are the iOS App Library categories with two deliberate changes. (1) Finance is split out of "Productivity & Finance", because an Indian phone carries 10 to 20 bank, UPI and broker apps and they would bury mail and docs. A setting merges it back. (2) There is no separate "Photo & Video": iOS files Camera and Photos under Creativity, and a split gives two thin tiles. Phone, Messages and Contacts go to Social, browsers, stores and system tools to Utilities, weather to Information & Reading, music to Entertainment, as on iOS.

### Layers, first match wins
`GroupingEngine.classify(facts, table, overrides): Result(category, reason)`. `reason` names the layer and the matching rule. It is shown on the assignment screen and in exports.
1. `override`: the owner's choice, keyed by package name, applies to every profile.
2. `table`: exact package match in the bundled table.
3. `prefix`: longest matching package prefix in the bundled table.
4. `platform`: `ApplicationInfo.category`. GAME and the legacy `FLAG_IS_GAME` map to games, AUDIO and VIDEO to entertainment, IMAGE to creativity, SOCIAL to social, NEWS to reading, MAPS to travel, PRODUCTIVITY to productivity, ACCESSIBILITY (API 31) to utilities. The value comes from the manifest or from the installer's category hint. One refinement: a `platform` result of productivity is weak. If layer 6 would say finance, use finance.
5. `signal`: what the app can do, found locally by `SignalCollector` with `PackageManager.queryIntentActivities` and `queryIntentServices` (no network). Signals and targets: `browser` (VIEW https with BROWSABLE) utilities; `dialer` (ACTION_DIAL), `sms` (SENDTO smsto), `contacts`, `messaging` (CATEGORY_APP_CONTACTS, _MESSAGING) social; `email`, `calendar` (CATEGORY_APP_EMAIL, _CALENDAR) productivity; `music` (CATEGORY_APP_MUSIC) entertainment; `gallery`, `camera` (CATEGORY_APP_GALLERY, STILL_IMAGE_CAMERA) creativity; `maps` (CATEGORY_APP_MAPS) travel; `weather` (API 31) reading; `fitness` (API 33) health; `calculator`, `files`, `market`, `home` (CATEGORY_HOME), `ime` (InputMethod service), `vpn` (VpnService) utilities. If an app has several signals, use this priority: dialer, sms, messaging, contacts, email, calendar, camera, gallery, music, maps, fitness, weather, then the utilities ones. Collect signals for the owner profile only. A work copy reuses the facts of the same package in the owner profile when present.
6. `keyword`: tokens from the label (split on non-alphanumerics and camelCase, lower-case) and from the package name (split on `.` and `_`, dropping `com org net in co io app apps android mobile google samsung sec microsoft`). Each category has a word list; a word ending in `*` is a prefix match, others are whole-token matches. Score 3 per label hit and 1 per package hit. Highest score wins, ties go to the earlier category in the list above. Minimum score 1.
7. `system`: any system app (`FLAG_SYSTEM`) still unmatched goes to utilities.
8. `other`.

### Bundled table: `app/src/main/assets/grouping/table.txt`
```
# shelf grouping table. First line is the version. Blank lines and lines starting with # are ignored. Fields are separated by spaces or tabs.
version 1
p com.whatsapp social                    # p = exact package
x com.samsung.android.game. games        # x = package prefix, longest wins
k finance bank* pay upi wallet invest*   # k = keyword list for a category
```
The parser rejects (with line numbers) an unknown kind or category and a duplicate `p` or `x` key. A unit test parses the shipped file. A package name in the table that is wrong or not installed never matches anything, so it costs nothing: the builder must not spend time verifying names online.

Starter `p` entries (the builder converts each list to `p` lines):
- social: com.whatsapp, com.whatsapp.w4b, org.telegram.messenger, org.thoughtcrime.securesms, com.instagram.android, com.instagram.barcelona, com.facebook.katana, com.facebook.orca, com.facebook.lite, com.twitter.android, com.snapchat.android, com.linkedin.android, com.reddit.frontpage, com.discord, com.pinterest, com.truecaller, com.google.android.apps.messaging, com.samsung.android.messaging, com.google.android.dialer, com.samsung.android.dialer, com.samsung.android.app.contacts, com.google.android.contacts, com.google.android.apps.tachyon, com.tinder, com.bumble.app, co.hinge.app, in.mohalla.sharechat, com.quora.android, org.joinmastodon.android, xyz.blueskyweb.app, com.tumblr
- productivity: com.google.android.gm, com.microsoft.office.outlook, com.samsung.android.email.provider, com.google.android.calendar, com.samsung.android.calendar, com.google.android.apps.docs, com.google.android.apps.docs.editors.docs, com.google.android.apps.docs.editors.sheets, com.google.android.apps.docs.editors.slides, com.google.android.keep, com.samsung.android.app.notes, com.samsung.android.app.reminder, com.google.android.apps.tasks, com.microsoft.office.word, com.microsoft.office.excel, com.microsoft.office.powerpoint, com.microsoft.office.officehubrow, com.microsoft.teams, com.microsoft.todos, com.microsoft.skydrive, com.Slack, us.zoom.videomeetings, com.google.android.apps.meetings, com.google.android.apps.dynamite, notion.id, com.todoist, com.ticktick.task, com.adobe.reader, com.dropbox.android, com.linear, com.atlassian.android.jira.core, com.github.android, com.trello, com.evernote, md.obsidian, com.asana.app, com.anthropic.claude, com.openai.chatgpt, com.google.android.apps.bard, com.microsoft.copilot, ai.perplexity.app.android
- finance: com.google.android.apps.nbu.paisa.user, com.phonepe.app, net.one97.paytm, in.org.npci.upiapp, com.dreamplug.androidapp, com.sbi.lotusintouch, com.sbi.SBIFreedomPlus, com.snapwork.hdfc, com.csam.icici.bank.imobile, com.axis.mobile, com.msf.kbank.mobile, com.idfcfirstbank.optimus, com.epifi.paisa, money.jupiter, com.zerodha.kite3, com.zerodha.coin, com.nextbillion.groww, com.upstox.pro, in.indwealth, com.msf.angelmobile, com.fivepaisa.trade, com.mobikwik_new, com.freecharge.android, com.naviapp, com.paypal.android.p2pmobile, com.samsung.android.spay, com.google.android.apps.walletnfcrel, com.bankofbaroda.mconnect, com.rblbank.mobank, com.moneycontrol, com.smartspends
- utilities: com.android.settings, com.sec.android.app.clockpackage, com.google.android.deskclock, com.sec.android.app.popupcalculator, com.google.android.calculator, com.sec.android.app.myfiles, com.google.android.apps.nbu.files, com.android.chrome, com.sec.android.app.sbrowser, org.mozilla.firefox, com.brave.browser, com.microsoft.emmx, com.duckduckgo.mobile.android, com.google.android.googlequicksearchbox, com.android.vending, com.sec.android.app.samsungapps, com.samsung.android.lool, com.sec.android.app.voicenote, com.samsung.android.oneconnect, com.samsung.android.app.tips, com.samsung.android.voc, com.samsung.android.bixby.agent, com.samsung.android.app.routines, com.samsung.android.goodlock, com.samsung.android.scloud, com.samsung.android.app.watchmanager, com.samsung.knox.securefolder, com.sec.android.easyMover, com.google.android.apps.translate, com.google.ar.lens, com.google.android.apps.chromecast.app, com.google.android.apps.authenticator2, com.azure.authenticator, com.authy.authy, com.x8bit.bitwarden, com.onepassword.android, com.jio.myjio, com.myairtelapp, com.mventus.selfcare.activity, com.termux, com.nordvpn.android, com.wireguard.android, com.tailscale.ipn, com.digilocker.android, in.gov.umang.negd.g2c, com.markfoundry.shelf, com.markfoundry.keyboard
- creativity: com.sec.android.app.camera, com.google.android.GoogleCamera, com.sec.android.gallery3d, com.google.android.apps.photos, com.google.android.apps.photosgo, com.niksoftware.snapseed, com.adobe.lrmobile, com.adobe.psmobile, com.adobe.scan.android, com.canva.editor, com.lemon.lvoverseas, com.camerasideas.instashot, com.picsart.studio, com.vsco.cam, com.sec.android.app.vepreload, com.samsung.android.arzone, com.sec.penup, com.nexstreaming.app.kinemasterfree, com.figma.mirror, com.gopro.smarty, com.bandlab.bandlab
- entertainment: com.netflix.mediaclient, com.amazon.avod.thirdpartyclient, in.startv.hotstar, com.jio.media.ondemand, com.sonyliv, com.graymatrix.did, com.disney.disneyplus, com.crunchyroll.crunchyroid, com.google.android.youtube, com.google.android.apps.youtube.music, com.google.android.videos, com.spotify.music, com.jio.media.jiobeats, com.gaana, com.bsbportal.music, com.apple.android.music, com.amazon.mp3, com.sec.android.app.music, com.samsung.android.tvplus, com.samsung.android.video, com.bt.bms, tv.twitch.android.app, com.audible.application, com.soundcloud.android, org.videolan.vlc, com.mxtech.videoplayer.ad, com.shazam.android, com.imdb.mobile
- shopping: com.amazon.mShop.android.shopping, in.amazon.mShop.android.shopping, com.flipkart.android, com.myntra.android, com.meesho.supply, com.ril.ajio, com.fsn.nykaa, in.swiggy.android, com.application.zomato, com.grofers.customerapp, com.zeptoconsumerapp, com.bigbasket.mobileapp, com.Dominos, com.tatadigital.tcp, com.jpl.jiomart, com.ebay.mobile, com.alibaba.aliexpresshd, com.samsung.ecomm.global.in, com.snapdeal.main, com.olx.southasia, com.lenskart.app, com.urbanclap.urbanclap, com.ubercab.eats, com.dunzo.user
- travel: com.google.android.apps.maps, com.google.earth, com.waze, com.mmi.maps, com.ubercab, com.olacabs.customer, com.rapido.passenger, in.juspay.nammayatri, com.blusmart.rider, com.makemytrip, com.goibibo, com.cleartrip.android, com.yatra.base, com.ixigo.train.ixitrain, cris.org.in.prs.ima, com.confirmtkt.lite, com.whereismytrain.android, in.redbus.android, com.airbnb.android, com.booking, com.agoda.mobile.consumer, com.oyo.consumer, com.tripadvisor.tripadvisor, in.goindigo.android, net.skyscanner.android.main
- reading: com.google.android.apps.magazines, com.amazon.kindle, com.google.android.apps.books, flipboard.app, com.medium.reader, com.nis.app, com.toi.reader.activities, com.et.reader.activities, com.eterno, bbc.mobile.news.ww, com.guardian, com.nytimes.android, org.wikipedia, com.substack.app, com.samsung.android.app.spage, com.sec.android.daemonapp, com.accuweather.android, com.cricbuzz.android, com.july.cricinfo, com.goodreads, com.devhd.feedly
- health: com.sec.android.app.shealth, com.google.android.apps.fitness, com.google.android.apps.healthdata, com.strava, com.fitbit.FitbitMobile, fit.cure.android, com.healthifyme.basic, com.aranoah.healthkart.plus, com.pharmeasy.app, com.practo.fabric, com.apollo.patientapp, com.calm.android, com.getsomeheadspace.android, com.nike.plusgps, com.myfitnesspal.android, com.garmin.android.apps.connectmobile, com.whoop.android, com.ouraring.oura, org.iggymedia.periodtracker, nic.goi.aarogyasetu
- games: com.samsung.android.game.gamehome, com.google.android.play.games, com.valvesoftware.android.steam.community, com.scee.psxandroid, com.microsoft.xboxone.smartglass, com.supercell.clashofclans, com.supercell.clashroyale, com.kiloo.subwaysurf, com.king.candycrushsaga, com.pubg.imobile, com.tencent.ig, com.dts.freefireth, com.activision.callofduty.shooter, com.mojang.minecraftpe, com.ludo.king, com.chess, com.roblox.client, com.miHoYo.GenshinImpact, com.nianticlabs.pokemongo, com.innersloth.spacemafia, com.halfbrick.fruitninjafree, com.rovio.baba, com.ea.gp.fifamobile, com.gameloft.android.ANMP.GloftA9HM
- education: com.duolingo, org.khanacademy.android, com.google.android.apps.classroom, com.byjus.thelearningapp, com.unacademyapp, org.coursera.android, com.udemy.android, org.edx.mobile, com.linkedin.android.learning, co.brainly, com.microblink.photomath, com.sololearn, com.ted.android, com.quizlet.quizletandroid, com.ichi2.anki, com.memrise.android.memrisecompanion, com.babbel.mobile.android.en

Starter `x` entries: `com.samsung.android.game.` games, `com.supercell.` games, `com.king.` games, `com.rovio.` games, `com.ea.gp.` games, `com.gameloft.` games, `com.zerodha.` finance, `com.google.android.apps.docs.` productivity, `com.microsoft.office.` productivity, `com.adobe.` creativity.

Starter `k` lists (tune them against the fixture in 5.1):
- finance: bank* pay payments upi wallet money invest* stock* trading mutual loan* credit insurance finance demat broker* tax crypto
- social: chat messenger messages social dating community sms dialer contacts phone
- productivity: mail email calendar notes docs office tasks todo pdf meet* drive sheets slides
- utilities: settings clock calculator files browser vpn launcher keyboard recorder flashlight cleaner wifi bluetooth remote backup qr translate authenticator
- creativity: camera photo* gallery editor draw* paint design collage studio
- entertainment: music video tv player movie* radio podcast* stream* fm
- shopping: shop* mart cart food grocery delivery pizza restaurant* deals fashion
- travel: travel trip* flight* hotel* cab* taxi ride* metro rail* train* bus maps navigation airline* airways parking fastag
- reading: news read* book* magazine weather wiki* times daily cricket score*
- health: health fit* workout yoga medit* doctor pharmacy medic* sleep steps diet gym
- games: game* puzzle racing ludo rummy poker chess casino saga clash
- education: learn* course* school class* study tutor* exam* language dictionary university academy

### Overrides and the assignment screen (how the table improves)
- "Change category" (long-press menu) and `AssignActivity` both write `overrides.txt` and regroup at once. An override survives uninstall and reinstall. "Reset to automatic" removes it.
- `AssignActivity` has two tabs. "Uncategorised": apps whose reason is `other`. "All apps": every app with its category and reason, filter box on top. Tap a row: category picker (12 categories plus Reset).
- Export, both as a share sheet (`ACTION_SEND`, text/plain) and "Copy to clipboard". Two exports:
  - "Export uncategorised": header lines `# shelf other-export v1`, `# table=<version> model=<Build.MODEL> sdk=<n> date=<yyyy-mm-dd> apps=<total> other=<count>`, then one line per app: `package<TAB>label<TAB>platformCategory<TAB>installer<TAB>system|user<TAB>profile`.
  - "Export my overrides": ready-to-paste table lines `p <package> <category>   # <label>`. The owner pastes either text into a chat and a later agent folds it into `table.txt` and bumps `version`.
- "All apps" also has "Export everything" (same columns plus category and reason) for auditing wrong guesses, which matter as much as "Other".

### Library content and ordering (all deterministic, all in `LibraryBuilder`, pure Kotlin)
- Launch log: every launch made through Shelf is appended to `launches.txt`. Always on, no permission.
- Score of an app at time `now`: sum over its launches in the last 14 days of `0.5 ^ (ageDays / 3) * tod`, where `tod` is 2.0 if the launch's time of day is within 90 minutes of `now`'s, else 1.0.
- Usage access (optional): when `AppOpsManager.unsafeCheckOpNoThrow(OPSTR_GET_USAGE_STATS, uid, pkg)` is `MODE_ALLOWED`, `UsageSource` reads `ACTIVITY_RESUMED` events for the last 7 days (the system keeps events only a few days), collapses consecutive repeats of one package, drops Shelf itself and packages with no launcher entry, and feeds them to the same scorer in place of the launch log for the owner profile. `UsageStatsManager` only reports the calling user, so work-profile apps always use the launch log. A null result (user locked) or no access: launch log only. Nothing in the UI breaks either way; Settings shows "Usage access: off, suggestions use launches from Shelf only".
- Suggestions: top 4 by score, excluding dock apps and paused apps. Fewer than 4 scored apps: fill from `seed.txt` order, then alphabetically. Recomputed when the Library becomes visible, at most once per 10 minutes, never while it is on screen.
- Recently Added: the 12 newest non-system apps by `LauncherActivityInfo.getFirstInstallTime()`, newest first. Tile shows 3 big plus cluster; the panel shows all 12.
- Category tiles: empty categories are hidden. Order "By use": by the sum of member scores, recomputed at most once per day (first Library open after 04:00) and cached, so tiles do not jump around. Ties and "Fixed" mode: the category list order above. `other` is always last. With "Combine Finance with Productivity" on, finance members render inside a tile titled "Productivity & Finance".
- Inside a tile and panel: score descending, then label (locale `Collator`), then package, then userSerial. The same comparator everywhere.
- A to Z list: label by `Collator`, sections by first letter, `#` for the rest. Search rank: label starts with query, then a word in the label starts with it, then label contains it, then package contains it; ties by score.

### Work profile, live updates, hidden entries
- Load: for each `LauncherApps.getProfiles()` user, `getActivityList(null, user)`. Skip the synthesized "app details" entries (class name `android.app.AppDetailsActivity`; confirm the name on the emulator with a stub that has no launcher activity but requests a permission).
- Work apps: same categories and the same tiles as personal apps, shown with the system work badge. The same package in both profiles appears twice. Overrides are per package, so both copies move together.
- Work profile paused (`UserManager.isQuietModeEnabled(user)`): icons greyed; a tap calls `UserManager.requestQuietModeEnabled(false, user)` (allowed for the default launcher), else shows a toast.
- `LauncherApps.Callback` on the model thread: `onPackageAdded`, `onPackageChanged` (reload that package, drop its icon), `onPackageRemoved` (drop from apps and from the layout), `onPackagesAvailable` and `onPackagesUnavailable`, `onPackagesSuspended` and `onPackagesUnsuspended`. Each one rebuilds the snapshot; the views diff by `AppKey`.
- A receiver registered in code for `ACTION_MANAGED_PROFILE_ADDED`, `_REMOVED`, `_AVAILABLE`, `_UNAVAILABLE`, `_UNLOCKED` and `ACTION_LOCALE_CHANGED` triggers a full reload. Also reload in `onStart` if more than 6 hours passed, as a safety net.

## 4. Manifest and permissions
```xml
<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />
<uses-permission android:name="android.permission.PACKAGE_USAGE_STATS" tools:ignore="ProtectedPermissions" />
<uses-permission android:name="android.permission.REQUEST_DELETE_PACKAGES" />
<queries><intent><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent></queries>
<application android:allowBackup="false" android:enableOnBackInvokedCallback="true" android:label="Shelf" android:icon="@mipmap/ic_launcher" android:supportsRtl="true" ...>
  <activity android:name=".HomeActivity" android:exported="true" android:launchMode="singleTask" android:clearTaskOnLaunch="true"
      android:stateNotNeeded="true" android:resumeWhilePausing="true" android:taskAffinity="" android:excludeFromRecents="true"
      android:screenOrientation="portrait" android:windowSoftInputMode="adjustNothing" android:theme="@style/HomeTheme"
      android:configChanges="keyboard|keyboardHidden|navigation|orientation|screenSize|screenLayout|smallestScreenSize|uiMode|density|fontScale|locale|layoutDirection">
    <intent-filter>
      <action android:name="android.intent.action.MAIN" />
      <category android:name="android.intent.category.HOME" />
      <category android:name="android.intent.category.DEFAULT" />
    </intent-filter>
  </activity>
  <activity android:name=".SettingsActivity" android:exported="true" android:label="Shelf Settings">
    <intent-filter><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter>
  </activity>
  <activity android:name=".AssignActivity" android:exported="false" />
</application>
```
- `QUERY_ALL_PACKAGES`: the signal layer and seeding query other apps through `PackageManager`, which Android 11+ filters. The official docs do not say that `LauncherApps` alone is exempt, so both this permission and the MAIN/LAUNCHER `<queries>` entry are declared. Play policy is irrelevant: the app is sideloaded.
- `PACKAGE_USAGE_STATS`: optional Suggestions source. Declaring it only makes Shelf appear in Settings > Usage access; the owner turns it on there.
- `REQUEST_DELETE_PACKAGES`: needed to fire the uninstall confirmation (`ACTION_DELETE`).
- Nothing else. No `INTERNET`, no storage, no notification access. Haptics use `View.performHapticFeedback` (no permission).
- Handling `configChanges` ourselves means no recreation on dark-mode or font changes: `onConfigurationChanged` must re-read theme colours and rebuild views.
- Default home: on API 29+ use `RoleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)` with `startActivityForResult`; if the role is unavailable or the result is not OK, open `Settings.ACTION_HOME_SETTINGS`. Show the state with `RoleManager.isRoleHeld`.
- Usage access button: `Settings.ACTION_USAGE_ACCESS_SETTINGS` (try with `package:` data first, fall back without).
- Back: with targetSdk 36 on Android 16, `onBackPressed` is never called. Register one `OnBackInvokedCallback` at `PRIORITY_DEFAULT` for the life of the activity (API 33+) and override `onBackPressed` for API 30 to 32, both calling the same `handleBack()`: close popup menu, cancel drag, close search, close category panel, go from the Library or page N to page 1, else do nothing. The home activity must never finish.
- `ReleaseHygieneTest` (JVM, same idea as the keyboard's): parse `AndroidManifest.xml` and assert the permission list is exactly the three above, `allowBackup` is false, `HomeActivity` has MAIN + HOME + DEFAULT and is exported, `AssignActivity` is not exported; assert `gradle.properties` has `android.useAndroidX=false`; parse the shipped `table.txt`. Add the manifest, `gradle.properties` and `src/main/assets` as test inputs as the keyboard does. Add `tools/check-release-permissions.sh` (aapt2 dump of the release APK, same three names).

## 5. Test plan

### 5.1 JVM unit tests (`./gradlew :app:testDebugUnitTest`)
- `GroupingTableTest`: parse good file; reject unknown kind, unknown category, duplicate key; shipped file parses, has at least 150 `p` lines and a `k` line for 12 categories.
- `GroupingEngineTest`: each layer in isolation; precedence (override beats table beats prefix beats platform beats signal beats keyword beats system); the weak-productivity refinement; longest prefix; label hit outweighs package hit; tie order; `reason` strings. A fixture `src/test/resources/fixture_apps.tsv` of at least 60 rows (package, label, platformCategory, signals, system, expected category) mixing table hits, unknown Indian bank and food apps, games with only the flag, and nonsense names. Target: all rows pass, and no more than 5% of the non-nonsense rows land in `other`.
- `TokenizerTest`, `OverridesTest` (round trip, reset), `ExporterTest` (exact text of the three exports).
- `LibraryBuilderTest`: tile slots for 1, 4, 5, 7 and 30 apps; hidden empty categories; `other` last; finance merge; comparator stability; daily order cache; Recently Added picks and order; Suggestions with and without data, dock exclusion, time-of-day boost, 10-minute throttle.
- `HomeLayoutTest`: insert, move within and across pages, overflow cascade, dock full, remove, empty-page cleanup, package removed. `LayoutCodecTest`: round trip, corrupt file, unknown version. `SeederTest`. `SearchRankerTest`. `LaunchLogTest` (compaction). `ReleaseHygieneTest`.

### 5.2 Emulator scenarios (emulator-5556 only)
Setup and teardown (verified on this emulator during planning):
```sh
a() { /Users/priyanshu.garg/Library/Android/sdk/platform-tools/adb -s emulator-5556 "$@"; }
a emu avd name                                                       # must print stax_test
a install -r app/build/outputs/apk/debug/app-debug.apk
a shell cmd package set-home-activity com.markfoundry.shelf/.HomeActivity
a shell input keyevent KEYCODE_HOME
a shell appops set com.markfoundry.shelf GET_USAGE_STATS allow        # or "default" to test without access
# teardown, always:
a shell cmd package set-home-activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity
```
Stub apps: write `tools/stubs/make-stubs.sh` plus `tools/stubs/stubs.tsv` (package, label, colour, appCategory or `-`, isGame, extra). No Gradle and no code is needed. Proven during planning: an APK whose manifest has `android:hasCode="false"` and an activity named `android.app.Activity` with the MAIN/LAUNCHER filter builds in under a second, installs and launches. Per row the script writes a manifest, `res/values/c.xml` (the colour), a vector foreground (pick one of a few shapes by row number) and `res/mipmap-anydpi-v26/ic.xml` (adaptive icon), then runs from build-tools 36.0.0: `aapt2 compile --dir res -o res.zip`, `aapt2 link -I $SDK/platforms/android-35/android.jar --manifest AndroidManifest.xml -o u.apk res.zip`, `zipalign -f 4 u.apk a.apk`, `apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android --out s.apk a.apk`, and `adb install -r`. Work in `tmp/stubs/`. Commands: `make-stubs.sh install [--user N]`, `make-stubs.sh uninstall` (removes exactly the packages in the tsv), and it skips any package already present on the device (`pm path`).
About 60 rows: 25 with real package names from the table (for example `com.whatsapp`, `com.phonepe.app`, `in.swiggy.android`; they are absent from the emulator, so they install cleanly), 15 invented names with `android:appCategory` set, 12 invented names that only keywords can place (label "Bharat Coop Bank", "Metro Rail Tickets"), 5 nonsense names that must land in Other, 1 with `android:isGame="true"`, 1 with no launcher activity but a permission (the synthesized-entry check), 1 whose icon is a plain vector drawable instead of an adaptive icon (the legacy icon path).
Work profile (proven during planning, user id was 10): `a shell pm create-user --profileOf 0 --managed ShelfWork`, `a shell am start-user -w 10`, `make-stubs.sh install --user 10` for 8 rows, pause with `a shell cmd user set-quiet-mode --enable 10` if that command exists on the image (else skip the paused check), remove with `a shell pm remove-user 10`.
Checks, each by `a shell uiautomator dump` plus `a exec-out screencap -p > tmp/shots/<name>.png` and reading the screenshot:
1. Home shows the wallpaper, dock, page 1 seeded; bars are transparent; nothing sits under the status bar or the gesture bar.
2. Swipe left to the Library: tiles in two columns, Suggestions and Recently Added first, each stub in the expected tile, Other holds the 5 nonsense stubs.
3. Tap a big icon: the stub opens (`dumpsys activity activities | grep topResumedActivity`). Tap a mini cluster: the panel opens; back closes it; back again returns to page 1; back on page 1 does nothing and the activity is not recreated (same `ActivityRecord` hash).
4. Search: tap the bar, type `swi`, the Swiggy stub is first, Enter launches it. Swipe down on home opens the same overlay. Index strip jumps.
5. Long-press menus on home, dock, Library. Add to Home, Remove from Home, App info, Uninstall (the system dialog appears).
6. Drag with `a shell input draganddrop x1 y1 x2 y2 1500` (or `input swipe` with a long duration after a motionevent hold): reorder, cross-page, into the dock. Then `am force-stop` and HOME: the layout survived.
7. Live updates: with the Library on screen, install a stub (appears in Recently Added and its category within 2 s) and uninstall it (gone from Library and home).
8. Change category on a nonsense stub, see it move; `am force-stop`; still moved. AssignActivity lists the other four; export text matches the format (`a shell cmd clipboard` is not reliable: read it from a debug `Log.d` behind `BuildConfig.DEBUG`).
9. Usage access off: Suggestions shows 4 apps and Settings says off. Launch three stubs from Shelf several times: they enter Suggestions after the throttle (a debug-only intent extra may bypass the 10 minutes). Access on: no crash, list still sane.
10. Work profile: 8 badged stubs in the right tiles; launch one; pause the profile: greyed.
11. Dark mode (`a shell cmd uimode night yes`), font scale 1.3 (`a shell settings put system font_scale 1.3`), 3-button navigation (`a shell cmd overlay enable com.android.internal.systemui.navbar.threebutton`), each with a screenshot; restore all three afterwards.
12. Jank: `a shell dumpsys gfxinfo com.markfoundry.shelf reset`, swipe pages and scroll the Library 10 times, `dumpsys gfxinfo`: janky frames under 5% on the emulator.

### 5.3 What cannot be proven without the real S24
- Recents and gesture navigation with a non-Samsung home app: smoothness of swipe-home, swipe-up-and-hold, quick switch, and whether One UI honours our launch animation.
- Grouping quality on the real app list (the only measure that matters): share of apps in Other and wrong guesses. The exports exist for this.
- Usage access on One UI: the settings path, and whether the data matches the emulator's shape.
- The real Work profile (managed by a real policy app): badge look, pause behaviour, any policy that hides apps.
- Secure Folder entries, Samsung system app labels and package names, Samsung's icon shapes.
- Performance and memory on the real GPU, cold start after One UI kills the process, blur support, battery.
- Samsung extras that talk to One UI Home only: Edge panels, Finder, Good Lock Home Up, widgets on the stock home.

## 6. Milestones
Each ends with: unit tests green, debug APK installed on emulator-5556, the listed checks done, screenshots in `tmp/shots/`, emulator restored.
- M0 Skeleton. Gradle project as in section 2, manifest as in section 4, `HomeActivity` showing the wallpaper and a plain scrolling list of all apps from `LauncherApps` that launch on tap, `SettingsActivity` with the default-home button. Done when: `assembleDebug`, `assembleRelease` and `testDebugUnitTest` pass; the release APK installs with plain `adb install -r`; `set-home-activity` makes HOME open Shelf; back and HOME never finish the activity; `ReleaseHygieneTest` and `tools/check-release-permissions.sh` pass.
- M1 Grouping engine, pure Kotlin. All of `group/`, the shipped `table.txt` with every starter entry, the fixture, and the tests of 5.1 for group. Done when: tests green, the 5% target holds, and the M0 list now shows `category (reason)` beside each app on the emulator with the stubs installed (`tools/stubs` is built in this milestone).
- M2 App Library UI over real installed apps. `LibraryBuilder`, icons and cache, `PagerLayout` with one placeholder home page plus the Library page, tiles, category panel, search overlay with A to Z and index, launch, edge-to-edge and insets, light and dark, scrim. Done when: checks 2, 3, 4, 11, 12 pass. Ordering uses the launch log only; Suggestions may be the seed fallback.
- M3 Home. Pages, dock, dots, flow layout, seeding, long-press menus on all surfaces, drag, swipe-down search, home-press rule, layout persistence, Add to Home and Remove from Home. Done when: checks 1, 5, 6 pass and `HomeLayoutTest`, `LayoutCodecTest`, `SeederTest` are green.
- M4 Live data. Launch log scoring, Suggestions, Recently Added, usage access source with graceful fallback, `LauncherApps.Callback` and profile broadcasts, work profile badge and paused state, category order by use with the daily cache. Done when: checks 7, 9, 10 pass.
- M5 Settings, assignment, polish. Full Settings list, `AssignActivity` with both tabs and three exports, Change category from the long-press menu, finance merge, all animations in the list, optional blur with its guard, wallpaper-colour label contrast. Done when: check 8 passes, every Settings row works, animations hold check 12, and the README (build, install, emulator commands, how to feed an export back into the table) is written.
- M6 Hardening. Every `LauncherApps` and `startMainActivity` call guarded (`SecurityException`, `ActivityNotFoundException`, `IllegalStateException` for a locked profile, null lists); a top-level guard so a bad snapshot shows the last good one instead of crashing (a crashing home app locks the owner out of the phone); process-death restore (`am force-stop`, `am kill` with "Don't keep activities" on); corrupt-file recovery tested by writing garbage with `run-as`; cold start measured (`am start -W`, icons complete under 500 ms, else add the disk cache); release build with R8 checked end to end on the emulator; APK checks (permissions script, `apksigner verify`, size); a "what to test on the S24" checklist in `docs/PHONE-CHECKLIST.md` copied from 5.3.

## 7. Risks and unknowns, ranked
1. One UI gestures and Recents with a third-party home app. Known: gesture navigation works with third-party launchers since One UI 2.5; the Recents screen and gesture animations are still drawn by Samsung's own components, so One UI Home must stay installed and enabled; third-party launchers cannot get the icon-to-app open and close animation; users and launcher developers (Niagara) report lag or a plain "shrink to centre" animation when swiping home. Unknown: how bad it is on this S24 and One UI version. If it bites: nothing in Shelf can fix it. Fallbacks, in order: try 3-button navigation; try Good Lock Home Up gesture settings; ship a v1.1 "Library only" mode where One UI Home stays the default and Shelf's Library opens from an icon or an Edge panel shortcut. Keep `LibraryPageView` free of any dependency on `PagerLayout` so that mode is cheap.
2. Grouping quality on the real phone. The starter table is from memory and Samsung or Indian apps may be missing or misnamed. If it bites: that is what the exports are for. One round of "export, paste, update table" should take Other under 5%. Ask the owner for the export on day one.
3. A crash in the home app makes the phone hard to use. Mitigation: M6 guards, and Settings is a separate launcher activity. The owner can always switch back in Settings > Apps > Default apps > Home app. Put that sentence in the README.
4. `ApplicationInfo.category` is rarely set, and it is unknown how often the Play Store supplies a hint. If it bites: layers 5 and 6 carry the load; grow the keyword lists from the export.
5. Custom pager and drag bugs (no library underneath). Mitigation: pure-Kotlin `HomeLayout` with tests, drag commits a single edit, cancel restores the snapshot. If smoothness fails: the AndroidX escape hatch in section 2.
6. Work profile on the real phone may behave unlike the emulator's bare managed profile (policy, cross-profile limits). If it bites: work apps still launch from the stock launcher; treat as a v1.1 fix with the phone in hand.
7. Blur on One UI may be off, slow, or not reach the wallpaper. Scrim-only is the default look, so nothing depends on it.
8. Secure Folder: reports say its apps do not appear in third-party launchers; only the Secure Folder entry app may show. Not handled in v1. Private Space is not requested.
9. Samsung's "Home screen only" (Settings > Home screen > Home screen layout) belongs to One UI Home and has no effect on Shelf. It is the stock fallback if the owner goes back: all apps on pages, no drawer, no categories.
10. Target SDK 36 rules on Android 16: no edge-to-edge opt-out and no `onBackPressed`. Both are designed in from M0, and the emulator is API 35, so behaviour that differs only on 16 is first seen on the phone.

## 8. Open questions for the owner (the recommendation is what gets built)
1. Name: keep "Shelf", package `com.markfoundry.shelf`. Recommended: yes.
2. Home grid: 4 columns x 6 rows, dock of 4. Alternative 5x6. Recommended: 4x6 (iOS look, bigger targets).
3. Finance as its own category, with a switch to merge it into "Productivity & Finance" as on iOS. Recommended: separate.
4. No separate "Photo & Video": camera, gallery and editors sit in Creativity as on iOS. Recommended: keep merged.
5. First run: one seeded page plus the dock, everything else in the Library only. Alternative: all apps spread over home pages like a new iPhone ("Add all apps to Home" does this later). Recommended: one page.
6. New apps go to the Library only. Recommended: yes (setting exists).
7. Category tiles ordered by use, re-ranked at most once a day. Alternative: fixed order. Recommended: by use.
8. Swipe down on home opens app search (not the notification shade). Recommended: search, as on iOS.
9. Light and dark follow the system; no separate Shelf theme. Recommended: follow the system.
10. Blur behind the Library when the phone supports it. Recommended: on when safe, scrim otherwise.
11. Grant Usage access for better Suggestions. Recommended: yes; it is read on the phone only and Shelf has no network permission.
12. Work apps mixed into the same tiles with a badge, not a separate "Work" tile. Recommended: mixed.
13. Hide the "app info only" entries of apps that have no launcher icon. Recommended: hide.
14. If Recents or gestures feel bad on One UI: accept, or switch to the "Library only" companion mode (risk 1). Recommended: decide after a day on the phone.

## 9. Sources
- LauncherApps (getActivityList, getProfiles, hidden profiles, shortcuts, pin requests, callbacks): https://developer.android.com/reference/android/content/pm/LauncherApps
- Package visibility and QUERY_ALL_PACKAGES: https://developer.android.com/training/package-visibility/declaring and https://developer.android.com/training/package-visibility
- UsageStatsManager (special access, events kept a few days, null when locked): https://developer.android.com/reference/android/app/usage/UsageStatsManager
- ApplicationInfo.category and CATEGORY_ constants: https://developer.android.com/reference/android/content/pm/ApplicationInfo#category
- RoleManager.ROLE_HOME: https://developer.android.com/reference/android/app/role/RoleManager
- Android 15 changes for targetSdk 35 (edge-to-edge enforced): https://developer.android.com/about/versions/15/behavior-changes-15
- Android 16 changes for targetSdk 36 (no edge-to-edge opt-out, predictive back on, onBackPressed not called): https://developer.android.com/about/versions/16/behavior-changes-16
- Window blur (cross-window blur, blur behind): https://developer.android.com/reference/android/view/WindowManager.LayoutParams#setBlurBehindRadius(int)
- WallpaperColors hints: https://developer.android.com/reference/android/app/WallpaperColors
- AppWidgetHost (deferred): https://developer.android.com/reference/android/appwidget/AppWidgetHost
- Apple, "Find your apps in App Library" (reach, tiles, small icons expand, search and A to Z, App Library Only): https://support.apple.com/guide/iphone/find-your-apps-in-app-library-iph87abad19a/ios
- App Library overviews (Suggestions, Recently Added, categories): https://www.macworld.com/article/234405/how-to-use-the-app-library-on-your-iphone.html and https://tidbits.com/2020/09/09/ios-14s-app-library-the-faq/
- One UI 2.5 enables gestures for third-party launchers: https://www.gsmarena.com/samsung_one_ui_25_will_enable_gesture_navigation_for_third_party_launchers-news-42112.php
- Third-party launchers on One UI, limits explained by Niagara's developer: https://www.androidauthority.com/third-party-launchers-one-ui-3527788
- Niagara report of a redraw delay with gesture navigation: https://niagaralauncher.featurebase.app/p/gesture-navigation-home-screen-redraw-delay-1-sec-lag-returning
- Samsung community threads on third-party launcher gestures: https://us.community.samsung.com/t5/Discussions/3rd-party-launcher-gesture-navigation/td-p/2697456 and https://eu.community.samsung.com/t5/samsung-lounge/third-party-launchers-amp-one-ui/td-p/4009663
- Secure Folder and third-party launchers, One UI 8 change: https://www.androidauthority.com/samsung-fix-secure-folder-flaw-3577852 and https://www.sammobile.com/news/one-ui-8-fixes-samsung-secure-folder-major-security-flaw/
- Local checks made on emulator-5556 on 2026-12-19: no-code stub APK builds, installs and launches; `pm create-user --profileOf 0 --managed` creates user 10 and `adb install --user 10` works; current home is `com.google.android.apps.nexuslauncher/.NexusLauncherActivity`; `supports_background_blur=1`.

## 10. Lead addendum (overrides earlier sections where they differ)

- Build runs. Run A = M0, M1, M2. Run B = M3, M4. Run C = M5, M6. Each run ends by writing `docs/PROGRESS.md` (done, verified with screenshot paths, deviations from this plan, known bugs, what the next run must read first), copying the source tree to `tmp/snap-M<n>/` (no `build/`, no `.gradle/`), and leaving the emulator restored. A later run reads PROGRESS.md before anything else.
- Standalone Library, built in M2 (not later): a second exported activity `LibraryActivity`, label "App Library", `MAIN` + `LAUNCHER`, wallpaper theme, hosting `LibraryPageView` alone (search bar, tiles, category panel, A to Z search, launch). It is a normal activity: Back closes the panel or search first, then finishes it. Its long-press menu has no home-screen actions. This lets the owner use the Library on the S24 without making Shelf the default home. Keep `LibraryPageView` free of any dependency on `PagerLayout`. `ReleaseHygieneTest` then asserts HomeActivity, LibraryActivity and SettingsActivity are exported with the right filters, AssignActivity is not exported, and the permission list is unchanged.
- Versions (AGP, Kotlin, Gradle wrapper, JUnit, compile and target SDK) are copied verbatim from the keyboard's root `build.gradle.kts`, `app/build.gradle.kts` and `gradle/wrapper/gradle-wrapper.properties`, not from this text. Try `./gradlew --offline` first.
- Every recommendation in section 8 counts as decided. Do not stop to ask. Record a deviation in PROGRESS.md.
- Emulator jank numbers (check 12) are advisory only. A bad `gfxinfo` number alone never triggers the AndroidX escape hatch; visible stutter after one optimisation pass does.
