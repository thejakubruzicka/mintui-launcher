# mintUI 5.0 roadmap

Brand: the wordmark (`MintUI`) is used for the launcher's own screens. The UI 5 squircle is used for system updates only.
Default wallpaper: "UI 5 alpha" (`wp_alpha.jpg`).

## Done in this milestone (5.0 alpha 1, build 13)
- Alpha wallpaper as the default, with the other wallpapers shifted one place (saved choices are kept).
- UI 5 logo on the Software Update page; wordmark on the About page.
- Top bar in glass pills: date and time, a Dynamic-Island-style pill for new notifications, battery.
- One centred glass dock for the built-in and pinned apps.
- Monitor, Console, Network and System Info removed from the launcher. The Check app reports recent crashes.
- Version 5.0 (build 13) and the changelog entry.

## Planned, not started
Each large item can be its own session.

1. **Complete app rework and rewrite.** Split the code into one module per app, and drop code that the new apps replace.
2. **Navigation through the Android system.** Use the system back, home and recents gestures, and predictive back.
3. **Software features and behaviour.** Rethink the Settings structure and what each setting does.
4. **Weather.** Animated backgrounds, in-app settings (units, refresh interval, city list).
5. **Notes.** An improved editor.
6. **Browser.** Improve the Web app beyond the current WebView.
7. **Calculator.** A new app.
8. **Calendar.** A new app, using the system calendar provider (needs a permission).
9. **Music player.** A new app with now-playing support (media session).
10. **Launchpad.** A new app grid.
11. **Widget panel and more widgets.**
12. **Enhanced glass blur.** Real blur on Android 12 and later, with a fallback for older versions.
13. **Notification shade and control panel.**
14. **HyperIsland.** The island is in the top bar; live and updating states are still to do.
15. **App icons and live notifications.** Show the source app's icon and progress.
16. **Notification replies.** Reply from the notification (RemoteInput).
17. **UI sounds.**
18. **More wallpapers** beyond the alpha one.

## Release notes for 5.0
- Build with the release key (`~/.mintui/mintui-release.keystore`). Never use the debug key for a published build.
- Publish as a preview first (GitHub pre-release tagged `preview`), then as a stable release.
