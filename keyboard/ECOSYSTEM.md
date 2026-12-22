# mintUI Keyboard — hooking it into mintUI for Android (launcher) Settings

The keyboard exposes everything the launcher needs:

| What                | Value |
|---------------------|-------|
| Package             | `com.mintui.keyboard` |
| Open its settings   | action `com.mintui.action.OPEN_KEYBOARD_SETTINGS`, category `com.mintui.category.ECOSYSTEM` |
| IME service         | `com.mintui.keyboard/.KeyboardService` |
| Discovery meta-data | `com.mintui.ecosystem = keyboard` (on the `<application>`) |

## Launcher manifest (needed on Android 11+ so the launcher can see the keyboard app)
```xml
<queries>
    <package android:name="com.mintui.keyboard"/>
    <intent>
        <action android:name="com.mintui.action.OPEN_KEYBOARD_SETTINGS"/>
    </intent>
</queries>
```

## Launcher Settings row (Kotlin, no extra libraries)
```kotlin
object MintKeyboard {
    const val PKG = "com.mintui.keyboard"
    private const val ACTION = "com.mintui.action.OPEN_KEYBOARD_SETTINGS"
    private const val CATEGORY = "com.mintui.category.ECOSYSTEM"

    fun isInstalled(ctx: Context) = try {
        ctx.packageManager.getPackageInfo(PKG, 0); true
    } catch (_: Exception) { false }

    /** Enabled in system settings (can be used) */
    fun isEnabled(ctx: Context) =
        ctx.getSystemService(InputMethodManager::class.java)
            .enabledInputMethodList.any { it.packageName == PKG }

    /** Currently the active keyboard */
    fun isCurrent(ctx: Context) =
        (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: "")
            .startsWith(PKG)

    fun statusText(ctx: Context) = when {
        !isInstalled(ctx) -> "Not installed"
        !isEnabled(ctx)   -> "Not enabled"
        isCurrent(ctx)    -> "Active"
        else              -> "Enabled"
    }

    /** Tap on the Settings row */
    fun open(ctx: Context) {
        val i = Intent(ACTION).setPackage(PKG).addCategory(CATEGORY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) }
        catch (_: ActivityNotFoundException) {
            // keyboard not installed: fall back to the system keyboard list
            ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Switch to it (shows the system picker) */
    fun pick(ctx: Context) =
        ctx.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
}
```
Settings row suggestion: title **Keyboard**, subtitle `MintKeyboard.statusText(ctx)` (e.g. "mintUI Keyboard · Active"),
tap → `MintKeyboard.open(ctx)`, long-press → `MintKeyboard.pick(ctx)`.
Refresh the subtitle in `onResume`.
