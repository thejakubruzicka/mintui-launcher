package cz.mintos.launcher

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast

/** Process-wide setup: theme from Android, UI sounds, and music playback through [MusicService]. */
class MintApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Theme.load(this)
        Notifs.app = this
        // The launcher's glass shows the still-blurred wallpaper behind it on the home screen.
        GlassHost.behind = { c, v -> v.context is MainActivity && StillBlur.draw(c, v) }
        UISounds.init(this)
        UISounds.enabled = getSharedPreferences("mintde", MODE_PRIVATE).getBoolean("uisounds", false)
        MusicPlayer.listen { MusicService.sync(this) }
    }
}

/** One mintUI app: its name in [Suite.body], its activity, its icon and whether it shows in the app list. */
class SuiteApp(val name: String, val activity: Class<out Activity>, val icon: Int)

/** The mintUI apps as Android activities. Each has its own task, so recents, split screen and freeform treat it as an app. */
object SuiteApps {
    val all = listOf(
        SuiteApp("Files", FilesActivity::class.java, R.drawable.mi_files_icon),
        SuiteApp("Web", WebActivity::class.java, R.drawable.ai_web),
        SuiteApp("Notes", NotesActivity::class.java, R.drawable.mi_notes_icon),
        SuiteApp("Calculator", CalculatorActivity::class.java, R.drawable.mi_calculator_icon),
        SuiteApp("Settings", SettingsActivity::class.java, R.drawable.ai_settings),
        SuiteApp("Weather", WeatherActivity::class.java, R.drawable.ai_weather),
        SuiteApp("Check", CheckActivity::class.java, R.drawable.ai_check),
        SuiteApp("Calendar", CalendarActivity::class.java, R.drawable.ai_calendar),
        SuiteApp("Music", MusicActivity::class.java, R.drawable.ai_music),
        SuiteApp("Trash", TrashActivity::class.java, R.drawable.ai_trash),
        SuiteApp("Doc", DocActivity::class.java, R.drawable.ai_document),
    )

    fun launch(c: Context, name: String, arg: String? = null) {
        // "About mintUI" was its own window; it is a page of mintUI Settings now.
        val (app, a) = if (name == "About mintUI") "Settings" to "About" else name to arg
        val target = all.firstOrNull { it.name == app } ?: return
        val i = Intent(c, target.activity).putExtra(EXTRA_ARG, a)
        if (c !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { c.startActivity(i) } catch (e: Exception) { Toast.makeText(c, "Can't open $name", Toast.LENGTH_SHORT).show() }
    }

    const val EXTRA_ARG = "cz.mintos.launcher.ARG"
}

/**
 * Hosts the content of one mintUI app. Edge to edge under the system bars, padded by their insets;
 * Light or Dark follows Android (the activity is recreated when it changes).
 */
abstract class SuiteActivity(private val app: String) : Activity() {
    protected lateinit var suite: Suite
    private lateinit var root: FrameLayout

    override fun onCreate(st: Bundle?) {
        super.onCreate(st)
        Theme.load(this)
        suite = Suite(this, getSharedPreferences("mintde", MODE_PRIVATE))
        root = FrameLayout(this).apply { setBackgroundColor(Theme.bg) }
        edgeToEdge()
        setContentView(root)
        if (!show(intent)) { finish(); return }
        describeTask()
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        // Files with another folder, Web with another address: show what was asked for.
        if (i.getStringExtra(SuiteApps.EXTRA_ARG) != null) { setIntent(i); show(i) }
    }

    override fun onResume() {
        super.onResume()
        GlassHost.overlay = root
    }

    private fun show(i: Intent): Boolean {
        val body = suite.body(app, i.getStringExtra(SuiteApps.EXTRA_ARG)) ?: return false
        root.removeAllViews()
        root.addView(body, FrameLayout.LayoutParams(-1, -1))
        return true
    }

    @Suppress("DEPRECATION")
    private fun edgeToEdge() {
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else root.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = 0; window.navigationBarColor = 0
        root.setOnApplyWindowInsetsListener { v, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom)
            ins
        }
    }

    /** The name, icon and colour recents shows for this app. */
    @Suppress("DEPRECATION")
    private fun describeTask() {
        val icon = SuiteApps.all.firstOrNull { it.name == app }?.icon ?: return
        val label = title?.toString() ?: app
        if (Build.VERSION.SDK_INT >= 28) setTaskDescription(ActivityManager.TaskDescription(label, icon, Theme.bg))
        else setTaskDescription(ActivityManager.TaskDescription(label, null, Theme.bg))
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (Popups.dismiss()) return
        if (suite.onBack?.invoke() == true) return
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        @Suppress("DEPRECATION") super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // Calendar and Music register what to reload once access is granted.
        AppAccess.onResult?.invoke()
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        // Rotation and resizing keep the activity (and what is typed in it); the views lay themselves out again.
        root.requestApplyInsets()
    }
}

class FilesActivity : SuiteActivity("Files")
class WebActivity : SuiteActivity("Web")
class NotesActivity : SuiteActivity("Notes")
class CalculatorActivity : SuiteActivity("Calculator")
class SettingsActivity : SuiteActivity("Settings")
class WeatherActivity : SuiteActivity("Weather")
class CheckActivity : SuiteActivity("Check")
class CalendarActivity : SuiteActivity("Calendar")
class MusicActivity : SuiteActivity("Music")
class TrashActivity : SuiteActivity("Trash")
class DocActivity : SuiteActivity("Doc")
