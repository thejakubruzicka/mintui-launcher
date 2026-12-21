package cz.mintos.launcher

import android.app.Activity
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock

/**
 * The MintOS lock screen. It comes up over Android's keyguard when the screen goes off: the wallpaper, a large
 * clock and the date, the playing media, and notifications grouped by app. Swiping up unlocks through the
 * keyguard (Android asks for the PIN, pattern or fingerprint when there is one); opening a notification unlocks
 * first, then opens it.
 */
class LockActivity : Activity() {
    companion object { var instance: LockActivity? = null }
    private lateinit var root: FrameLayout
    private lateinit var bg: ImageView
    private lateinit var content: LinearLayout
    private lateinit var notifHost: LinearLayout
    private lateinit var mediaHost: FrameLayout
    private val main = Handler(Looper.getMainLooper())
    private val hubListener: () -> Unit = { render() }
    private var y0 = 0f

    override fun onCreate(st: Bundle?) {
        super.onCreate(st)
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { finish(); return }
        instance = this
        Theme.load(this)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.statusBarColor = 0; window.navigationBarColor = 0
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        bg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x40000000) }, FrameLayout.LayoutParams(-1, -1))
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        content.addView(TextClock(this).apply { format24Hour = "EEEE, d MMMM"; format12Hour = "EEEE, d MMMM"; textSize = 18f; setTextColor(Color.WHITE); typeface = Theme.bold; setShadowLayer(8f, 0f, 1f, 0x66000000) })
        content.addView(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "h:mm"; textSize = 96f; setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL); setShadowLayer(12f, 0f, 2f, 0x66000000)
        })
        mediaHost = FrameLayout(this)
        notifHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(mediaHost, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dpi(10) })
        list.addView(notifHost, LinearLayout.LayoutParams(-1, -2))
        content.addView(ScrollView(this).apply { addView(list); isVerticalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dpi(24) })
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dpi(12), 0, dpi(18))
            addView(glyph(R.drawable.k_lock, Color.WHITE, 22))
            addView(tv("Swipe up to open", 14f, Color.WHITE).apply { alpha = 0.85f; setPadding(0, dpi(6), 0, 0); gravity = Gravity.CENTER })
        }, LinearLayout.LayoutParams(-1, -2))
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        root.setOnApplyWindowInsetsListener { _, ins ->
            val b = if (Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.systemBars()) else null
            content.setPadding(dpi(16), (b?.top ?: dpi(24)) + dpi(28), dpi(16), b?.bottom ?: dpi(16)); ins
        }
        setContentView(root)
        refreshBackground()
        render()
    }

    /** The lock screen shows the wallpaper itself (the Shell may read it); the still blur if not. */
    fun refreshBackground() {
        if (!::bg.isInitialized) return
        val d = try { WallpaperManager.getInstance(this).drawable } catch (e: Exception) { null }
        if (d != null) bg.setImageDrawable(d) else bg.setImageBitmap(StillBlur.picture())
    }

    override fun onResume() { super.onResume(); ShellHub.listeners.add(hubListener); render() }
    override fun onPause() { ShellHub.listeners.remove(hubListener); super.onPause() }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { /* the lock screen stays until it is unlocked */ }

    private fun render() {
        if (!::notifHost.isInitialized) return
        notifHost.removeAllViews(); mediaHost.removeAllViews()
        mediaController()?.let { c -> mediaHost.addView(mediaCard(c) { main.postDelayed({ render() }, 400) }) }
        val list = ShellHub.notifs.take(8)
        if (list.isNotEmpty()) notifHost.addView(notifGroups(list, false, { s -> unlockThen { ShellHub.open(this, s) } }) { })
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> y0 = e.rawY
            MotionEvent.ACTION_MOVE -> { val dy = e.rawY - y0; if (dy < 0) content.translationY = dy / 2 }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dy = e.rawY - y0
                if (dy < -dpi(120)) { unlockThen(null); return true }
                content.animate().translationY(0f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
            }
        }
        return super.dispatchTouchEvent(e)
    }

    /** Unlocks through Android's keyguard (its PIN pad if there is one), then runs [after] and leaves. */
    fun unlockThen(after: (() -> Unit)?) {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { after?.invoke(); finish(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { after?.invoke(); finish(); overridePendingTransition(0, android.R.anim.fade_out) }
            override fun onDismissCancelled() { content.animate().translationY(0f).setDuration(180).start() }
            override fun onDismissError() { content.animate().translationY(0f).setDuration(180).start() }
        })
    }
}
