package cz.mintos.launcher

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout

private const val TAG = "MintShell"

/**
 * What the Shell knows about notifications, shared by the shade, the pop-ups and the lock screen.
 * [ShellNotifs] feeds it; the views listen through [listeners].
 */
object ShellHub {
    private val main = Handler(Looper.getMainLooper())
    var notifs: List<StatusBarNotification> = emptyList()
        private set
    var ranking: NotificationListenerService.RankingMap? = null
    val listeners = LinkedHashSet<() -> Unit>()
    /** Called with each new notification that should pop up (the Shell decides where). */
    var onNew: ((StatusBarNotification) -> Unit)? = null

    fun set(list: List<StatusBarNotification>, rank: NotificationListenerService.RankingMap?) = main.post {
        notifs = list.filter { visible(it) }.sortedByDescending { it.postTime }; ranking = rank
        listeners.toList().forEach { it() }
    }
    fun posted(sbn: StatusBarNotification, rank: NotificationListenerService.RankingMap?) = main.post {
        ranking = rank
        if (visible(sbn) && popsUp(sbn)) onNew?.invoke(sbn)
    }

    /** Group summaries repeat what their group shows; everything else is shown. */
    private fun visible(s: StatusBarNotification) = (s.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0

    /** A pop-up is for what Android would show as a heads-up: important, not ongoing, not silent. */
    private fun popsUp(s: StatusBarNotification): Boolean {
        if (s.isOngoing && s.notification.category != Notification.CATEGORY_CALL) return false
        val r = NotificationListenerService.Ranking()
        val imp = if (ranking?.getRanking(s.key, r) == true) r.importance else 3
        return imp >= 4 || s.notification.fullScreenIntent != null
    }

    fun dismiss(s: StatusBarNotification) { ShellNotifs.instance?.cancelNotification(s.key) }
    fun clearAll() { ShellNotifs.instance?.cancelAllNotifications() }

    /** Opens a notification: its content intent, allowed to start an activity from here; then clears it if it asks. */
    fun open(ctx: Context, s: StatusBarNotification) {
        val pi = s.notification.contentIntent ?: return
        send(ctx, pi, null)
        if ((s.notification.flags and Notification.FLAG_AUTO_CANCEL) != 0) dismiss(s)
    }

    fun send(ctx: Context, pi: PendingIntent, fill: Intent?) {
        try {
            val opts = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 34) opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            pi.send(ctx, 0, fill, null, null, null, opts.toBundle())
        } catch (e: Exception) { Log.w(TAG, "send failed", e) }
    }

    /** Sends [text] through the notification action's reply field (RemoteInput). */
    fun reply(ctx: Context, action: Notification.Action, text: String) {
        val inputs = action.remoteInputs ?: return
        val intent = Intent(); val results = Bundle()
        for (ri in inputs) results.putCharSequence(ri.resultKey, text)
        RemoteInput.addResultsToIntent(inputs, intent, results)
        send(ctx, action.actionIntent, intent)
    }
}

/** The Shell's notification listener: keeps [ShellHub] current. */
class ShellNotifs : NotificationListenerService() {
    companion object { var instance: ShellNotifs? = null }
    override fun onListenerConnected() { instance = this; push() }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onNotificationPosted(sbn: StatusBarNotification, rank: RankingMap?) { push(rank); ShellHub.posted(sbn, rank) }
    override fun onNotificationRemoved(sbn: StatusBarNotification, rank: RankingMap?) = push(rank)
    override fun onNotificationRankingUpdate(rank: RankingMap?) = push(rank)
    private fun push(rank: RankingMap? = null) {
        val list = try { activeNotifications?.toList() } catch (e: Exception) { null } ?: return
        ShellHub.set(list, rank ?: try { currentRanking } catch (e: Exception) { null })
    }
}

/**
 * The MintOS Shell. As long as it runs it switches off SystemUI's pull-down shade (StatusBarManager) and heads-up
 * pop-ups, and draws its own: an edge strip along the top opens [ShadeView], new notifications pop up in a
 * [PopupView], and when the screen goes off the MintOS [LockActivity] comes up over Android's keyguard.
 * If the Shell stops or crashes, Android's shade returns on its own (the StatusBarManager flags die with it).
 */
class ShellService : AccessibilityService() {
    companion object {
        var instance: ShellService? = null
        private const val DISABLE_EXPAND = 0x00010000
    }
    private lateinit var wm: WindowManager
    private val main = Handler(Looper.getMainLooper())
    private var statusBar: Any? = null
    private var edge: View? = null
    var shade: ShadeView? = null; private set
    private var popup: PopupView? = null
    private var hadHeadsUp = 1
    // Whether each window is added: View.isAttachedToWindow turns true only after the next layout, too late to rely on
    var shadeAdded = false; private set
    private var popupAdded = false

    val statusBarHeight: Int get() {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dpi(24)
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { closeShade(); popup?.hide(); main.postDelayed({ showLock() }, 350) }
                Intent.ACTION_USER_PRESENT -> LockActivity.instance?.finish()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WindowManager::class.java)
        Theme.load(this)
        StillBlur.onChange = { shade?.refreshBackground(); LockActivity.instance?.refreshBackground() }
        StillBlur.start(this)
        // SystemUI's shade off while we run; its heads-up pop-ups off too (ours replace them)
        setStatusBar(DISABLE_EXPAND)
        hadHeadsUp = Settings.Global.getInt(contentResolver, "heads_up_notifications_enabled", 1)
        try { Settings.Global.putInt(contentResolver, "heads_up_notifications_enabled", 0) } catch (e: SecurityException) { Log.w(TAG, "heads-up", e) }
        addEdge()
        ShellHub.onNew = { s -> if (shade?.isOpen != true && !keyguardLocked()) showPopup(s) }
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) })
        if (keyguardLocked()) showLock()
        Log.i(TAG, "MintOS Shell running")
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        restore()
        try { unregisterReceiver(screen) } catch (e: Exception) { }
        super.onDestroy()
    }
    override fun onUnbind(intent: Intent?): Boolean { restore(); return super.onUnbind(intent) }

    /** Gives Android its shade and pop-ups back. */
    private fun restore() {
        setStatusBar(0)
        try { Settings.Global.putInt(contentResolver, "heads_up_notifications_enabled", hadHeadsUp.coerceAtLeast(1)) } catch (e: Exception) { }
        listOf(edge, shade.takeIf { shadeAdded }, popup.takeIf { popupAdded }).forEach { v -> try { if (v != null) wm.removeView(v) } catch (e: Exception) { } }
        shadeAdded = false; popupAdded = false
        instance = null
    }

    /** StatusBarManager.disable (a hidden API: the Shell is on the Mint layer's hidden-API allowlist). */
    private fun setStatusBar(flags: Int) {
        try {
            val sb = statusBar ?: getSystemService("statusbar").also { statusBar = it }
            sb!!.javaClass.getMethod("disable", Int::class.javaPrimitiveType).invoke(sb, flags)
        } catch (e: Throwable) { Log.w(TAG, "StatusBarManager.disable", e) }
    }

    fun keyguardLocked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun overlayParams(w: Int, h: Int, focusable: Boolean, touchModal: Boolean = true) = WindowManager.LayoutParams(w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
            (if (touchModal) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP
        if (Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0; layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
    }

    // ------------------------------------------------------------------ the edge: pull down to open the shade

    private fun addEdge() {
        var startY = 0f; var dragging = false
        val v = View(this)
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startY = e.rawY; dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - startY
                    if (!dragging && dy > dpi(6)) { dragging = true; ensureShade().beginDrag() }
                    if (dragging) shade?.dragTo(dy)
                }
                MotionEvent.ACTION_UP -> if (dragging) shade?.release() else ensureShade().openFully()
                // A cancelled pull still meant "open": finish it rather than dropping the shade
                MotionEvent.ACTION_CANCEL -> { Log.d(TAG, "edge pull cancelled"); if (dragging) shade?.openFully() }
            }
            true
        }
        wm.addView(v, overlayParams(-1, statusBarHeight, focusable = false))
        edge = v
    }

    fun ensureShade(): ShadeView {
        shade?.let { return it }
        val s = ShadeView(this)
        s.onClosed = { if (shadeAdded) { shadeAdded = false; try { wm.removeView(s) } catch (e: Exception) { } } }
        shade = s
        return s
    }

    /**
     * Called by the shade when it starts to show. While the finger is still pulling, its window takes no touches
     * and no focus, so the pull on the edge goes on; [settleShade] makes it touchable and focusable (Back, typing).
     */
    fun attachShade(s: ShadeView) {
        if (shadeAdded) return
        wm.addView(s, overlayParams(-1, -1, focusable = false).apply { flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE })
        shadeAdded = true
    }
    fun settleShade(s: ShadeView) {
        if (!shadeAdded) return
        try { wm.updateViewLayout(s, overlayParams(-1, -1, focusable = true)) } catch (e: Exception) { Log.w(TAG, "settle", e) }
    }

    fun closeShade() { shade?.close(animate = false) }

    // ------------------------------------------------------------------ pop-ups

    fun showPopup(s: StatusBarNotification) {
        val p = popup ?: PopupView(this).also { pv ->
            popup = pv
            pv.onHidden = { if (popupAdded) { popupAdded = false; try { wm.removeView(pv) } catch (e: Exception) { } } }
        }
        if (!popupAdded) { wm.addView(p, overlayParams(-1, -2, focusable = false, touchModal = false).apply { y = statusBarHeight + dpi(4) }); popupAdded = true }
        p.show(s)
    }

    // ------------------------------------------------------------------ lock screen

    private fun showLock() {
        if (!keyguardLocked() || LockActivity.instance != null) return
        try {
            startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        } catch (e: Exception) { Log.w(TAG, "lock screen", e) }
    }
}

/** Developer hook (adb shell am broadcast -a cz.mintos.shell.TEST_POPUP -p cz.mintos.shell): pops the newest notification up. */
class ShellTestReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { ShellHub.notifs.firstOrNull()?.let { ShellService.instance?.showPopup(it) } }
}
