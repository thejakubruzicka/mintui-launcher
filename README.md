# mintUI for Android 4.4 "Vltava"

A tablet launcher in the style of iPadOS. Built for Android 14 (SDK 34), runs on Android 5+.

Build on macOS:   bash build.sh            (APK -> MintDE-Launcher.apk)
Install over USB: bash build.sh install

Home screen
- Paged icon grid with a clock and a weather widget (Settings > Weather to pick a city).
- Long-press an icon: Open in Window, Add to Dock, App info, Uninstall.

Multitasking (Settings > Multitasking)
- Full Screen (default): mintUI apps open full screen. Swipe up a little to show the dock.
- Windows: mintUI apps open as movable windows. Tap the three dots on a window for close / minimize / zoom.
- Other apps in windows: needs freeform windows enabled in Developer options.

Gestures
- Swipe up from the bottom edge: dock (in full screen), then Home. Long swipe: App Switcher.
- Swipe down from the top-right: Control Center. Top-left/middle: Notification Center.
- Settings > Dock > Navigation: 3 on-screen buttons instead.
- Keyboard: Cmd/Win+Space Spotlight, Cmd+Tab switcher, Cmd+W/M/H/L/N/S.

If the launcher crashes, relaunch and open Console: it shows the last crash.

Releases and updates
The app checks `updateUrl` (in gradle.properties) for a JSON manifest. When a newer version is listed, it downloads the APK, checks its SHA-256 and hands it to Android's installer. The user still confirms the install.

One-time setup
1. Create a release keystore and back it up somewhere safe. Every release must be signed with this same key, or Android refuses to install it over the previous version. Losing the key means every user has to reinstall.

   keytool -genkeypair -v -keystore mintui-release.keystore -alias mintui -keyalg RSA -keysize 4096 -validity 10000

2. Add the signing secrets to the GitHub repository (Settings > Secrets and variables > Actions), then delete the local .b64 file:

   base64 -i mintui-release.keystore -o mintui-release.keystore.b64
   gh secret set MINTUI_KEYSTORE_BASE64 < mintui-release.keystore.b64
   gh secret set MINTUI_STORE_PASSWORD
   gh secret set MINTUI_KEY_ALIAS --body mintui
   gh secret set MINTUI_KEY_PASSWORD

3. Make the repository public. Devices download the manifest and APK without signing in, which a private repository does not allow.
4. Set `updateUrl` in gradle.properties to https://github.com/OWNER/REPO/releases/latest/download/update.json. Release builds get this URL from the workflow automatically.

Releasing
1. Bump versionCode (it must increase) and versionName in app/build.gradle.
2. Add a changelog entry with the same versionCode and versionName in app/src/main/assets/changelog.json.
3. Commit, then tag and push:

   git tag v4.5
   git push origin v4.5

The release workflow (.github/workflows/release.yml) checks that the tag matches versionName, builds the signed APK, writes update.json with tools/make_update_manifest.py, and publishes both to a GitHub Release.

Migration: the builds so far are signed with the local debug key, which a release key cannot replace in place. The first release has to be installed as a fresh install. That clears launcher settings and pinned apps.

MintOS apps: one release per app
On MintOS 27 Mobile the apps from this repository are system apps: mintUI (`:app`, `cz.mintos.launcher`), MintOS Settings
(`:settings`), the MintOS Shell (`:shell`) and the MintOS Updater (`:updater`). Each one is released on its own, from its
own tag, by `.github/workflows/release-mintos.yml`:

    launcher-v5.0-rework.2   settings-v27.0-alpha.2   shell-v27.0-alpha.2   updater-v27.0-alpha.2

The version after `-v` must match the module's `versionName`, and the module's changelog (`settings/changelog.json`,
`shell/changelog.json`, `updater/changelog.json`, or the launcher's `app/src/main/assets/changelog.json`) needs an entry for
its `versionCode`. The release gets `mintos-<app>-<version>.apk` and `update.json` (with the package name). Versions with
alpha, beta, rc or rework in them are pre-releases. MintOS releases are never marked Latest, so mintUI's own
`releases/latest/download/update.json` keeps pointing at mintUI.

The Updater on the phone reads this repository's releases, takes each app's newest one by its tag prefix (Stable skips
pre-releases, Preview includes them), and installs an update only if its SHA-256, package name, version and signing key
all match. As a privileged system app it installs without asking.

All MintOS apps are signed with the MintOS app key, not mintUI's: the copies in the Mint layer carry that key, and Android
only installs an update with the same key. Add it to the repository once (Settings > Secrets and variables > Actions):

    base64 -i mintos-apps.jks | gh secret set MINTOS_KEYSTORE_BASE64
    gh secret set MINTOS_STORE_PASSWORD
    gh secret set MINTOS_KEY_ALIAS
    gh secret set MINTOS_KEY_PASSWORD

The key and its passwords live with the Mint layer on the build Mac (`mint-layer/keys/`), never in git. Back them up:
losing the key means no more updates for phones that have the current apps.
