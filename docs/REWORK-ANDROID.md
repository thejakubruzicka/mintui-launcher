# mintUI launcher rework: built on Android's own infrastructure

Branch `rework/android-infra`, started 2026-12-21. Target: the launcher inside **MintOS 27 Mobile**
(LineageOS 23.2 / Android 16 on the Mi A1, installed by the Mint layer), still usable as an ordinary
home app elsewhere. The look comes **after** this rework. This pass changes how the launcher fits into
Android, not how it looks.

## Why

Up to 5.0 beta 1 the launcher is a small desktop OS inside one activity. It hides the system bars, then
draws its own status bar, notification centre, island, banners, control centre, lock screen, boot
screen, navigation buttons, app switcher, volume HUD and screenshots. It has a window manager (`MWindow`)
that runs the mintUI apps as views inside the launcher, draws its own wallpaper and blur, and keeps the
music player alive only while the launcher lives. On a phone (and in a ROM) all of that duplicates or
fights SystemUI, recents, the task system and the wallpaper service.

## What changes

| Area | Before (5.0 beta 1) | After (rework) |
|---|---|---|
| System bars | Hidden (immersive), own top bar and nav pill | System status and navigation bars stay; edge-to-edge with `WindowInsets` |
| Apps list | `PackageManager.queryIntentActivities` + `QUERY_ALL_PACKAGES` | `LauncherApps`: activity list for every user profile, change callbacks, badged icons, no `QUERY_ALL_PACKAGES` |
| Launching | `startActivity` | `LauncherApps.startMainActivity` with source bounds and a scale-up `ActivityOptions` animation |
| Long-press | Window, Dock, App info, Uninstall | App shortcuts (`LauncherApps.getShortcuts`), App info (`startAppDetailsActivity`), Uninstall, Dock |
| Icons | Re-shaped by the launcher | System adaptive icons, shaped by the system icon mask (mintUI squircle in MintOS) |
| Wallpaper | Drawn by the launcher (`Waves`, own picker, prefs) | The system wallpaper (`windowShowWallpaper`), paging offsets via `WallpaperManager`; the Wallpaper button opens the system picker |
| Glass | Blur from a captured backdrop of the launcher's own layers | Tint, grain and sheen only; real blur returns with the look pass |
| mintUI apps | Views in `MWindow` floating windows inside the launcher | Real activities, each in its own task: they show in recents, split screen and freeform, and get their own icons in the app list |
| Notifications | Own centre, banners, island, replies | SystemUI's shade. The listener now only feeds **notification dots** on icons. Island and shade belong in SystemUI later |
| Control centre, lock, recents, nav, HUD, screenshot | Own versions | Removed: Quick Settings, keyguard, recents, gestures, volume panel and screenshots of the system |
| Music | `MediaPlayer` held by the launcher process | `MusicService`, a foreground `mediaPlayback` service with the media session and notification, so playback survives the app being closed |
| Light/Dark, accent, font | Own settings and bundled Inter | Follow Android: night mode, the system accent (dynamic colour on Android 12+), the system font (Inter in MintOS) |
| mintUI Settings | Mirrors many Android settings (display, battery, sound, storage, users, DND) | Keeps what is mintUI's own (name, home screen, dock, weather, keyboard, updates, about) and links to Android Settings for the rest |
| SDK | minSdk 21 | minSdk 26 (adaptive icons, shortcuts, notification channels without branches) |

## Not in this pass (next)

- **Widgets:** hosting real `AppWidget`s on the home screen (AppWidgetHost, picker, resize). The built-in clock and weather row stays meanwhile.
- **Files:** it still shows the app-private `/Users/<account>` folder. It should move to shared storage (MediaStore or the Storage Access Framework), or hand over to the system Files app.
- **Island and shade in SystemUI** (MintOS 27 Mobile ROM work, not this app).
- **The look pass:** real blur (cross-window blur where the device supports it), motion, the phone layout polish.

## How it is checked

Built on the Mac, installed on the Mi A1 through the Mint layer module, then checked on the device:
home intent, back, app list and changes, launching and the animation, shortcuts, dots, wallpaper
paging, each mintUI app in its own task in recents, and music playing on with the app closed.

## Status: first pass done (2026-12-21)

Built as `5.0-rework.1` (versionCode 17, a placeholder name, debug-signed) and tested on the Mi A1
(LineageOS 23.2, Android 16) as a system app from the Mint layer v0.5.

Checked on the device:
- Home with Android's status bar and wallpaper (Vltava), edge to edge; the old Dock pins moved to the new format.
- App list from LauncherApps, system squircle icons, with the mintUI apps as their own launcher entries.
- Long press: Camera's shortcuts (selfie, video, barcode) from LauncherApps, Add to/Remove from Dock, App info.
- Back closes menus, the App Library and search; Home on home goes back to page 1; the wallpaper moves with the pages.
- mintUI Settings and Notes run as their own activities and tasks (`cz.mintos.launcher.settings`, `.notes` in recents).
- Music: `MusicService` is a foreground `mediaPlayback` service. A test tone kept playing (MediaPlayer `started`,
  session `PLAYING`) after the Music task was removed from recents; the media key paused it.

Bug found and fixed during testing: a closed menu stayed registered (two Kotlin function references compared with
`===` are never identical), so Back and Home did nothing after any long press.

Known gaps for the next passes:
- The look: glass without blur is too see-through (App Library, menus); the mintUI app icons are vector glyphs
  placed on white tiles; Notes and other apps still use their tablet two-pane layouts on the phone; long-press menus
  can overlap the Dock.
- `MusicService` stays in the foreground while a song is paused, until the process ends.
- Widgets (AppWidgetHost) and Files on shared storage, as listed above.
- Release signing: the build is debug-signed because no release keystore was available locally.

## Look pass, part 1 (2026-12-21)

- **Still blur** (`StillBlur.kt`): the wallpaper is read once (needs `READ_WALLPAPER_INTERNAL`, so mintUI is a privileged system app in the Mint layer), blurred small, and drawn behind every glass panel on the home screen at its place, following the wallpaper pan. Without the permission, glass is tint only.
- MintDE 6.0 dark teal glass; App Library after the MintDE Launchpad with category chips (`ApplicationInfo.category`); menus with dividers.
- **Icons:**
  - MintOS sheet icons (`mi_*`, light in `drawable-nodpi`, dark in `drawable-night-nodpi`) for Files, Notes, Calculator and the App Library
  - a package map in `AppRepository` (`MINTOS_ICONS`) for Android's Settings, Camera, Clock and Gallery
  - MintDE 6.0 glyph tiles (`ai_*`) for the other mintUI apps; the glyphs come from `tools/make_glyphs.py`
- Still open: phone layouts of the mintUI apps (two-pane on the phone), icons for the apps the sheet doesn't cover, and higher-resolution sheet icons.

### Option: separate apps (user, 2026-12-21)
The user is fine with splitting the mintUI apps into separate APKs later, if needed. Each already runs as its own
activity in its own task (see `SuiteApps`), so a split means moving an app's activity, its `Suite.body` part and its
resources into its own module. Reasons to do it: independent updates, or the MintOS 27 Mobile ROM build. Not needed yet.

## The mintUI apps reworked (2026-12-21)

The user asked to "rework every app" and to "keep the phone layout only" (no tablet or desktop variants).
- **The MintOS app kit** (`AppKit.kt`):
  - `MintPage`: a back link, a large title, a caption and round actions over the content, with a bottom slot
  - `MintNav`: pages slide in and out; Back pops a page
  - `MintGroup`: grouped cards with hairlines between rows
  - `mintRow`, `glyphTile`, `mintIconButton`, `mintButton`, `mintSearch`, `mintEmpty`, `mintBar`
  - new `k_*` glyphs
  - MintOS tones in `Theme` (dark teal-black, light mint-grey)
  - pages turn off the default focus highlight, which greyed whole pages when the phone was driven with keys
- **Notes:** a list grouped by date, each note on its own page with Share (Android share sheet) and Delete.
- **Files:**
  - the first page lists the phone's shared storage (Internal storage with free space, Downloads, Documents, Camera, Pictures, Music, Movies) and mintUI's Home and Trash
  - folders are pages with search, sort and New Folder
  - files open in mintUI's editor (text) or in the app Android picks; long press gives Open with, Share, Rename, Delete or Move to Trash, and Info
  - needs `MANAGE_EXTERNAL_STORAGE`, which the Mint layer grants at setup; without it, an "Allow access" row
  - `FilesProvider` hands files to other apps as read-only `content://` links, only for shared storage and mintUI's files
- **Web:** a bottom toolbar (Back, Forward, the address, More: Reload, Share, Favourites, Open in another browser) and a progress line. Other schemes and `intent:` links go to Android. Downloads go through DownloadManager into Downloads. Dark pages darken when Android is dark (API 33+).
- **Calculator:** the keypad fills the screen; orange operators after the MintOS Calculator icon; a large auto-sizing display.
- **Weather:** the city is the title (tap to change it), with a round Refresh button.
- **Check:** a page with a summary card and a grouped list of results.
- **Calendar:** opens on Month; ‹ Today › and + New event, which goes through Android's calendar (`ACTION_INSERT` with `CalendarContract`).
- **Music:** a song list with search, a mini player at the bottom, and Now Playing (large artwork or the music glyph, a progress bar and the controls).
- **mintUI Settings:** grouped sections with glyph tiles; each section is a page. The home screen Layout choice is gone, because there is one phone layout.
- **Trash and Doc:** pages with Empty Trash, Share and Close.
- Checked on the Mi A1 with screenshots (`MintOS for Phones/screenshots/apps-*.png`, `apps-rework-overview.png`). `FilesProvider` was checked with `content read` (bytes match) and refuses paths outside its roots.
- **Bugs fixed during testing:** Now Playing opened without its title; the Home Screen Layout row squeezed its text; Back didn't close text prompts. Prompts now register with `Popups`, like menus.

### Plan: standalone apps (user, 2026-12-21)
Later apps "like weather (to make them more pretty and hyperOS/mintOS like) and browser" become standalone apps, each
its own APK, like MintOS Settings (`:settings`) and the MintOS Shell (`:shell`). Each is a new Gradle module that
compiles `../shared` (the MintOS kit). Weather and Web are the first candidates; today they are activities in the
launcher APK.

## MintOS Settings and the MintOS Shell (2026-12-21)

Two more apps, built from this repo and sharing the kit in `shared/`:
- `:settings` (`cz.mintos.settings`): **MintOS Settings**, which replaces Android's Settings on MintOS 27 Mobile. Native pages for the common settings; deep ones open Android's screens.
- `:shell` (`cz.mintos.shell`): the **MintOS Shell**, MintOS's own system UI layer (shade, Quick Settings, pop-ups, lock screen) running beside SystemUI. It switches SystemUI's pull-down and heads-up off while it runs.

Both are privileged system apps in the Mint layer; details, permissions and test results are in
`MintOS for Phones/PREP.md`, section 22. mintUI's settings stay in the launcher ("Home screen", no app list entry).

## Updates: one release per app, and the MintOS Updater (2026-12-21)

Like mintUI's own updates, but per app: each MintOS app (`launcher`, `settings`, `shell`, `updater`) has its own tags
(`settings-v27.0-alpha.2`) and GitHub releases, built and signed by `.github/workflows/release-mintos.yml` with the
MintOS app key (`mintos-signing.gradle`; secrets `MINTOS_*`). The fourth module, `:updater` (`cz.mintos.updater`,
"Updater"), gathers them on the phone: one screen with each app's version and state, What's new per app, Update or
Update all, Stable and Preview channels, a twice-daily check with a notification, plus the Mint layer and Android
versions. MintOS Settings has a Software update row, and mintUI's Software Update page hands over to the Updater when it
is installed. Details and test results: `MintOS for Phones/PREP.md`, section 23. README: "MintOS apps: one release per app".
