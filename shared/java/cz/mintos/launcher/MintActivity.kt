package cz.mintos.launcher

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout

/**
 * The base of every MintOS app screen: edge to edge under the system bars (padded by their insets), the MintOS
 * theme from Android's Light or Dark, Back closing menus first, then [onBack], then the activity.
 */
abstract class MintActivity : Activity() {
    protected lateinit var root: FrameLayout
    /** Set by a screen with its own Back steps (a page stack); returns true when it used the press. */
    var onBack: (() -> Boolean)? = null

    override fun onCreate(st: Bundle?) {
        super.onCreate(st)
        Theme.load(this)
        root = FrameLayout(this).apply { setBackgroundColor(Theme.bg) }
        edgeToEdge()
        setContentView(root)
    }

    override fun onResume() { super.onResume(); GlassHost.overlay = root }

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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (Popups.dismiss()) return
        if (onBack?.invoke() == true) return
        @Suppress("DEPRECATION") super.onBackPressed()
    }
}

/** Android's system properties (a hidden API; MintOS apps are on the hidden-API allowlist in the Mint layer). */
object SysProp {
    fun get(key: String, def: String = ""): String = try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java, String::class.java).invoke(null, key, def) as String
    } catch (e: Throwable) { def }
}
