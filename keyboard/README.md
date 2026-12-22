# mintUI Keyboard  (v2.0.0) — part of the mintUI 5 ecosystem

Build (Mac, no Android Studio):  ./build.sh        (or ./build.sh install over USB)
Then open the "mintUI Keyboard" app -> Enable keyboard -> Switch keyboard.

## v2.0 (mintUI 5)
- mintUI 5 look, taken from the launcher: teal accent, Inter type on the keys and in Settings, glass
  finish on the panel (faint grain, lit top edge), tinted icon tiles and 18 dp cards in Settings.
- The keyboard preview uses the mintUI 5 "alpha" wallpaper.
- Settings on a tablet: the column stops at 640 dp and sits in the middle of the screen.
- Minimum Android version is now 14 (API 34), the level that stylus handwriting needs.

## v1.2
- Apple-Pencil-style handwriting: write into any text field with a stylus (Android stylus-handwriting API),
  or use the in-keyboard handwriting pad (hold the mic key, or tap the pencil in the shortcut bar).
  Recognition = Google ML Kit Digital Ink (English + Czech), ~20 MB model downloaded on first use.
- iOS key bubble. While you flick down the small hint grows inside the bubble, the letter drops away and the
  bubble turns blue with a haptic tick; on release it pops. Flick distance is adjustable.
- Animations: rows glide in, page switches fade-slide, shift bounces, accent popup springs, space-bar
  trackpad dims the keys, shake on unrecognised handwriting. Master "Animations" switch.
- Keys have the iPad shadow line. Settings screen redone iOS-style (grouped lists, icons, switches,
  segmented control, sliders, live keyboard preview).

## v1.1
Icon, translucent window + blur, settings, Czech QWERTZ, accents, emoji, voice key, shortcut bar,
space-bar trackpad, auto-cap, text-field-hiding fix.

## Ecosystem
- App name: **mintUI Keyboard**, package `com.mintui.keyboard`.
- Open its settings from another mintUI app: `startActivity(MintUI.settingsIntent())`
  (action `com.mintui.action.OPEN_KEYBOARD_SETTINGS`, category `com.mintui.category.ECOSYSTEM`).
- Manifest meta-data `com.mintui.ecosystem = keyboard` lets mintUI apps discover it.
- Brand constants live in `MintUI.kt`.
