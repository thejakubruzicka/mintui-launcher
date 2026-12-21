# mintUI 5.0 roadmap

Brand: the wordmark (`MintUI`) is used for the launcher's own screens. The UI 5 squircle is used for system updates only.
Default wallpaper: "UI 5 alpha" (`wp_alpha.jpg`).
Design reference: HyperOS (Weather, Files, Calendar) and iPadOS (Photos, Messages) screens. The macOS window controls stay until the window-chrome step below.

## Done in 5.0 (build 13, not yet published)
- Alpha wallpaper as the default. Saved wallpaper choices keep their picture.
- UI 5 logo on the Software Update page; wordmark on the About page.
- Top bar in glass pills, with a Dynamic-Island-style pill for new notifications.
- One centred dock for the built-in and pinned apps.
- Monitor, Console, Network and System Info removed. The Check app reports crashes.
- Calculator: parentheses, percent and sign keys, a live result, and the expression above the result.
- Control panel: a 2×2 tile grid, with sliders, accent colours and quick actions.
- Notification shade: grouped by app, with app icons.
- Glass panels have a faint grain and a lit top edge.
- Optional UI sounds for taps, opening windows and switches (Settings > Sound, off by default).
- Notes: a list grouped by day, search, a title line, a word count and Delete (moves to Trash).
- Files: sidebar with locations, file icons, search, Grid and List views (images get thumbnails), and a Trash view.
- Settings: an account card, an icon tile for each section and larger page titles.
- Weather: an animated sky (sun or moon, stars, clouds, rain, snow, fog and lightning), a light temperature, and range bars coloured by temperature.
- Calendar: year, month, week and day views, with today highlighted. Tap a day in the month to open it. Events and holidays show once calendar access is allowed.
- Music: a new app with the device's songs, a now-playing card with a seek bar, and transport controls. Needs music access, and playback still needs a test on a device with songs.
- Web: pill navigation, a rounded address field and a rounded page.
- Text editor: a word count, a saved status and a card for the text.

## Partly done
- Notifications: app icons and reply fields are built. Replies and live updates need notification access for mintUI (Settings > Notifications > Notification access).
- Music: playback runs through a process-wide player, but it hasn't been tested end to end yet. The tablet has no songs in its library.
- Glass: grain and sheen are done. A real backdrop blur is not: it needs a different rendering approach.

## Planned, in order
1. Music: a lock-screen and media-session control, and a test on a device with songs.
2. Launchpad: a full app grid. Decide first how it differs from the app drawer.
3. Widget panel and more widgets.
4. Live notifications and HyperIsland states (ongoing and progress notifications).
5. Replace the window controls with the HyperOS/iPadOS style (the macOS traffic-light dots go).
6. Real backdrop blur for the glass.
7. Complete app rework: one module per app.
8. Navigation through the Android system (back, home, recents, predictive back).
9. Finish the Settings pages on the kit (section captions, row cards).
10. More wallpapers.

## Release notes for 5.0
- Build with the release key (`~/.mintui/mintui-release.keystore`). Never use the debug key for a published build.
- Publish as a preview first (GitHub pre-release tagged `preview`), then as a stable release.
