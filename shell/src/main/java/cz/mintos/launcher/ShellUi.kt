package cz.mintos.launcher

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationManager
import android.app.UiModeManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView

// ------------------------------------------------------------------ notification rows (shade, pop-ups, lock screen)

private const val SHELL_TEXT = Color.WHITE
private val SHELL_DIM = 0xB3FFFFFF.toInt()
private val SHELL_CARD = 0x80101A19.toInt()

fun Context.appLabel(pkg: String): String = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
fun Context.appIcon(pkg: String): Drawable? = try { packageManager.getApplicationIcon(pkg) } catch (e: Exception) { null }

fun ago(ms: Long): String {
    val d = (System.currentTimeMillis() - ms) / 60000
    return when { d < 1 -> "now"; d < 60 -> "${d}m"; d < 24 * 60 -> "${d / 60}h"; else -> "${d / 1440}d" }
}

private fun Notification.title(): String = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
private fun Notification.text(): String = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""

/**
 * One notification: the title and text with the time, the sender's picture when there is one, and the actions
 * (Reply opens a field). [full] shows actions; swipe sideways to dismiss (when it can be dismissed), tap to open.
 */
fun Context.notifRow(s: StatusBarNotification, full: Boolean, open: () -> Unit, onDismissed: () -> Unit): LinearLayout {
    val n = s.notification
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(14), dpi(10), dpi(14), dpi(10)) }
    val top = LinearLayout(this).apply { gravity = Gravity.TOP }
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(tv(n.title().ifEmpty { appLabel(s.packageName) }, 15f, SHELL_TEXT).apply { typeface = Theme.bold; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(tv(ago(s.postTime), 12f, SHELL_DIM).apply { setPadding(dpi(8), 0, 0, 0) })
    })
    val body = n.text()
    if (body.isNotEmpty()) texts.addView(tv(body, 14f, SHELL_DIM).apply { maxLines = if (full) 4 else 2; ellipsize = TextUtils.TruncateAt.END })
    n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0).takeIf { it > 0 }?.let { max ->
        texts.addView(MeterBar(this).apply { fraction = n.extras.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max }, LinearLayout.LayoutParams(-1, dpi(4)).apply { topMargin = dpi(8) })
    }
    top.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
    n.getLargeIcon()?.loadDrawable(this)?.let { d ->
        top.addView(ImageView(this).apply { setImageDrawable(d); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = round(0x33FFFFFF, 20) },
            LinearLayout.LayoutParams(dpi(40), dpi(40)).apply { marginStart = dpi(10) })
    }
    col.addView(top)
    val actions = n.actions
    if (full && !actions.isNullOrEmpty()) {
        val row = LinearLayout(this).apply { setPadding(0, dpi(10), 0, 0) }
        val replyBox = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE; setPadding(0, dpi(8), 0, 0) }
        for (a in actions.take(3)) {
            val isReply = !a.remoteInputs.isNullOrEmpty()
            row.addView(tv(a.title?.toString() ?: "", 13f, SHELL_TEXT).apply {
                typeface = Theme.bold; setPadding(dpi(14), dpi(7), dpi(14), dpi(7)); background = round(0x2EFFFFFF, 14); foreground = ripple()
                setOnClickListener {
                    if (isReply) {
                        replyBox.removeAllViews(); replyBox.visibility = View.VISIBLE
                        val field = EditText(context).apply {
                            hint = a.remoteInputs!![0].label ?: "Reply"; setTextColor(SHELL_TEXT); setHintTextColor(SHELL_DIM); textSize = 15f
                            background = round(0x2EFFFFFF, 14); setPadding(dpi(12), dpi(8), dpi(12), dpi(8)); imeOptions = EditorInfo.IME_ACTION_SEND; isSingleLine = true
                        }
                        val send = { val t = field.text.toString().trim(); if (t.isNotEmpty()) { ShellHub.reply(context, a, t); replyBox.visibility = View.GONE; field.text.clear() } }
                        field.setOnEditorActionListener { _, _, _ -> send(); true }
                        replyBox.addView(field, LinearLayout.LayoutParams(0, -2, 1f))
                        replyBox.addView(mintIconButton(R.drawable.k_send, "Send", Color.WHITE, Theme.accent) { send() }, LinearLayout.LayoutParams(dpi(40), dpi(40)).apply { marginStart = dpi(8) })
                        field.requestFocus()
                        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(field, 0)
                    } else ShellHub.send(context, a.actionIntent, null)
                }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dpi(8) })
        }
        col.addView(row); col.addView(replyBox)
    }
    col.setOnClickListener { open() }
    if (s.isClearable) swipeToDismiss(col) { ShellHub.dismiss(s); onDismissed() }
    return col
}

/** Sideways drag dismisses [v]; a vertical drag still scrolls the list it is in. */
fun Context.swipeToDismiss(v: View, dismissed: () -> Unit) {
    val slop = ViewConfiguration.get(this).scaledTouchSlop
    var x0 = 0f; var y0 = 0f; var sliding = false
    v.setOnTouchListener { view, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; sliding = false; false }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - x0; val dy = e.rawY - y0
                if (!sliding && Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.5f) { sliding = true; view.parent?.requestDisallowInterceptTouchEvent(true) }
                if (sliding) { view.translationX = dx; view.alpha = 1f - Math.min(1f, Math.abs(dx) / view.width) }
                sliding
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!sliding) false else {
                    val dx = e.rawX - x0
                    if (Math.abs(dx) > view.width * 0.35f) view.animate().translationX(Math.signum(dx) * view.width).alpha(0f).setDuration(160).withEndAction { dismissed() }.start()
                    else view.animate().translationX(0f).alpha(1f).setDuration(160).start()
                    true
                }
            }
            else -> false
        }
    }
}

/** Notifications grouped by app: one card per app, its rows under the app's icon and name. */
fun Context.notifGroups(list: List<StatusBarNotification>, full: Boolean, open: (StatusBarNotification) -> Unit, changed: () -> Unit): LinearLayout {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val groups = LinkedHashMap<String, MutableList<StatusBarNotification>>()
    for (s in list) groups.getOrPut(s.packageName) { ArrayList() }.add(s)
    for ((pkg, items) in groups) {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(SHELL_CARD, 22); clipToOutline = true }
        card.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(14), dpi(12), dpi(14), 0)
            addView(ImageView(this@notifGroups).apply { setImageDrawable(appIcon(pkg)) }, LinearLayout.LayoutParams(dpi(20), dpi(20)).apply { marginEnd = dpi(8) })
            addView(tv(appLabel(pkg) + if (items.size > 1) "  ·  ${items.size}" else "", 12f, SHELL_DIM).apply { typeface = Theme.bold })
        })
        items.forEachIndexed { i, s ->
            if (i > 0) card.addView(View(this).apply { setBackgroundColor(0x1FFFFFFF) }, LinearLayout.LayoutParams(-1, 1).apply { marginStart = dpi(14) })
            card.addView(notifRow(s, full, { open(s) }, changed))
        }
        col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dpi(10) })
    }
    return col
}

/** The playing media, from Android's media sessions (the Shell's listener may see them). */
fun Context.mediaController(): MediaController? = try {
    getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(this, ShellNotifs::class.java))
        .firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: getSystemService(MediaSessionManager::class.java)
        .getActiveSessions(ComponentName(this, ShellNotifs::class.java)).firstOrNull { it.metadata != null }
} catch (e: Exception) { null }

/** The media card: artwork, title, artist, app, and Previous, Play or Pause, Next. */
fun Context.mediaCard(c: MediaController, changed: () -> Unit): View {
    val m = c.metadata
    val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
    val art: Bitmap? = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART)
    return LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(12), dpi(12), dpi(10), dpi(12)); background = round(SHELL_CARD, 22)
        addView(ImageView(this@mediaCard).apply {
            if (art != null) { setImageBitmap(art); scaleType = ImageView.ScaleType.CENTER_CROP } else { setImageResource(R.drawable.g_music); imageTintList = ColorStateList.valueOf(SHELL_DIM); setPadding(dpi(12), dpi(12), dpi(12), dpi(12)) }
            clipToOutline = true; background = round(0x2EFFFFFF, 12)
        }, LinearLayout.LayoutParams(dpi(56), dpi(56)).apply { marginEnd = dpi(12) })
        addView(LinearLayout(this@mediaCard).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv(m?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Playing", 15f, SHELL_TEXT).apply { typeface = Theme.bold; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            addView(tv(listOfNotNull(m?.getString(MediaMetadata.METADATA_KEY_ARTIST), appLabel(c.packageName)).joinToString("  ·  "), 13f, SHELL_DIM).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val t = c.transportControls
        addView(mintIconButton(R.drawable.g_previous, "Previous", SHELL_TEXT, 0) { t.skipToPrevious(); changed() }, LinearLayout.LayoutParams(dpi(40), dpi(40)))
        addView(mintIconButton(if (playing) R.drawable.g_pause else R.drawable.g_play, "Play or pause", SHELL_TEXT, 0x2EFFFFFF) { if (playing) t.pause() else t.play(); changed() }, LinearLayout.LayoutParams(dpi(44), dpi(44)))
        addView(mintIconButton(R.drawable.g_next, "Next", SHELL_TEXT, 0) { t.skipToNext(); changed() }, LinearLayout.LayoutParams(dpi(40), dpi(40)))
    }
}

// ------------------------------------------------------------------ Quick Settings

/** A Quick Settings tile: on or off ([state] null = unknown), a tap toggles, a long press opens its settings. */
class Tile(val label: String, val icon: Int, val state: () -> Boolean?, val toggle: (Boolean) -> Unit, val settings: String)

fun Context.quickTiles(): List<Tile> {
    val app = applicationContext
    val wifi = app.getSystemService(WifiManager::class.java)
    val bt = getSystemService(BluetoothManager::class.java)?.adapter
    val nm = getSystemService(NotificationManager::class.java)
    val pm = getSystemService(PowerManager::class.java)
    val ui = getSystemService(UiModeManager::class.java)
    val lm = getSystemService(LocationManager::class.java)
    val cr = contentResolver
    return listOf(
        @Suppress("DEPRECATION") Tile("Wi-Fi", R.drawable.g_wifi, { wifi.isWifiEnabled }, { on -> wifi.isWifiEnabled = on }, Settings.Panel.ACTION_WIFI),
        @Suppress("DEPRECATION", "MissingPermission") Tile("Bluetooth", R.drawable.g_bluetooth, { try { bt?.isEnabled } catch (e: SecurityException) { null } }, { on -> try { if (on) bt?.enable() else bt?.disable() } catch (e: SecurityException) { } }, Settings.ACTION_BLUETOOTH_SETTINGS),
        Tile("Flashlight", R.drawable.k_torch, { Torch.on }, { on -> Torch.set(this, on) }, ""),
        Tile("Do Not Disturb", R.drawable.k_moon, { nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL },
            { on -> if (nm.isNotificationPolicyAccessGranted) nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL) }, Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS),
        Tile("Auto-rotate", R.drawable.k_rotate, { Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 },
            { on -> try { Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0) } catch (e: Exception) { } }, Settings.ACTION_DISPLAY_SETTINGS),
        Tile("Dark theme", R.drawable.k_contrast, { ui.nightMode == UiModeManager.MODE_NIGHT_YES },
            { on -> try { ui.nightMode = if (on) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO } catch (e: SecurityException) { } }, Settings.ACTION_DISPLAY_SETTINGS),
        Tile("Battery saver", R.drawable.k_leaf, { pm.isPowerSaveMode },
            { on -> try { PowerManager::class.java.getMethod("setPowerSaveModeEnabled", Boolean::class.javaPrimitiveType).invoke(pm, on) } catch (e: Throwable) { } }, Settings.ACTION_BATTERY_SAVER_SETTINGS),
        Tile("Location", R.drawable.g_maps, { lm.isLocationEnabled },
            { on -> try { LocationManager::class.java.getMethod("setLocationEnabledForUser", Boolean::class.javaPrimitiveType, android.os.UserHandle::class.java).invoke(lm, on, Process.myUserHandle()) } catch (e: Throwable) { } }, Settings.ACTION_LOCATION_SOURCE_SETTINGS),
    )
}

/** The flashlight: Android's torch on the first camera with a flash. */
object Torch {
    var on = false; private set
    private var watching = false
    private fun cam(c: Context): String? {
        val cm = c.getSystemService(CameraManager::class.java)
        return cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }
    fun watch(c: Context) {
        if (watching) return; watching = true
        c.getSystemService(CameraManager::class.java).registerTorchCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, enabled: Boolean) { on = enabled }
        }, Handler(Looper.getMainLooper()))
    }
    fun set(c: Context, v: Boolean) { try { cam(c)?.let { c.getSystemService(CameraManager::class.java).setTorchMode(it, v) } } catch (e: Exception) { } }
}

// ------------------------------------------------------------------ the shade

/**
 * The MintOS notification shade: the wallpaper's still blur with a dark tint (the shade costs no live blur), the
 * time and date, Quick Settings, brightness, the playing media, then notifications grouped by app. It follows the
 * finger down from the top; Back, a swipe up on the handle or a tap below the content close it.
 */
class ShadeView(private val svc: ShellService) : FrameLayout(svc) {
    var isOpen = false; private set
    var onClosed: (() -> Unit)? = null
    private var progress = 0f
    private var anim: ValueAnimator? = null
    private val bg = ImageView(svc).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val tint = View(svc).apply { setBackgroundColor(0x99050B0A.toInt()) }
    private val col = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(svc).apply { addView(col); isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
    private val tilesHost = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
    private val mediaHost = FrameLayout(svc)
    private val notifHost = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
    private val main = Handler(Looper.getMainLooper())
    private val hubListener: () -> Unit = { renderNotifs() }

    init {
        isFocusableInTouchMode = true
        addView(bg, LayoutParams(-1, -1)); addView(tint, LayoutParams(-1, -1))
        addView(scroll, LayoutParams(-1, -1))
        val ctx = svc
        col.setPadding(ctx.dpi(14), svc.statusBarHeight + ctx.dpi(14), ctx.dpi(14), ctx.dpi(8))
        // Time, date, battery, Settings
        col.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dpi(6), 0, 0, ctx.dpi(16))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextClock(ctx).apply { format24Hour = "HH:mm"; format12Hour = "h:mm"; textSize = 40f; setTextColor(SHELL_TEXT); typeface = Theme.bold })
                addView(TextClock(ctx).apply { format24Hour = "EEEE, d MMMM"; format12Hour = "EEEE, d MMMM"; textSize = 15f; setTextColor(SHELL_DIM) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ctx.mintIconButton(R.drawable.k_lock, "Lock the screen", SHELL_TEXT, 0x2EFFFFFF) { close(true); svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }, LinearLayout.LayoutParams(ctx.dpi(44), ctx.dpi(44)).apply { marginEnd = ctx.dpi(8) })
            addView(ctx.mintIconButton(R.drawable.g_settings, "Settings", SHELL_TEXT, 0x2EFFFFFF) { launch(Intent(Settings.ACTION_SETTINGS)) }, LinearLayout.LayoutParams(ctx.dpi(44), ctx.dpi(44)))
        })
        col.addView(tilesHost)
        // Brightness
        col.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dpi(14), ctx.dpi(6), ctx.dpi(10), ctx.dpi(6)); background = ctx.round(SHELL_CARD, 22)
            addView(ctx.glyph(R.drawable.k_sun, SHELL_TEXT, 22))
            val b = try { Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { 128 }
            addView(GSlider(ctx, 255, b) { v -> try { Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, maxOf(1, v)) } catch (e: Exception) { } }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ctx.dpi(6) })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(10) })
        col.addView(mediaHost, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(10) })
        col.addView(notifHost, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(16) })
        // The space under the content closes the shade when tapped
        col.addView(View(ctx).apply { minimumHeight = ctx.dpi(160); setOnClickListener { close(true) } }, LinearLayout.LayoutParams(-1, -2))
        addHandle()
        refreshBackground()
        Torch.watch(ctx)
    }

    /** The handle at the bottom: drag it up to close the shade. */
    private fun addHandle() {
        val h = FrameLayout(svc).apply { setPadding(0, svc.dpi(10), 0, svc.dpi(14)) }
        h.addView(View(svc).apply { background = svc.round(0x99FFFFFF.toInt(), 3) }, LayoutParams(svc.dpi(56), svc.dpi(5), Gravity.CENTER))
        var y0 = 0f; var start = 1f
        h.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y0 = e.rawY; start = progress; anim?.cancel() }
                MotionEvent.ACTION_MOVE -> setProgress((start + (e.rawY - y0) / (height * 0.45f)).coerceIn(0f, 1f))
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
            }
            true
        }
        addView(h, LayoutParams(-1, svc.dpi(48), Gravity.BOTTOM))
    }

    fun refreshBackground() { bg.setImageBitmap(StillBlur.picture()) }

    private fun setProgress(p: Float) {
        progress = p
        bg.alpha = p; tint.alpha = p
        scroll.alpha = p; scroll.translationY = -(1f - p) * svc.dpi(72)
    }

    fun beginDrag() {
        anim?.cancel(); svc.attachShade(this); refresh(); setProgress(0f); visibility = VISIBLE
    }
    fun dragTo(dy: Float) = setProgress((dy / (resources.displayMetrics.heightPixels * 0.45f)).coerceIn(0f, 1f))
    fun release() = if (progress > 0.35f) animateTo(1f) else close(true)
    fun openFully() { beginDrag(); animateTo(1f) }

    private fun animateTo(target: Float, end: (() -> Unit)? = null) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(progress, target).apply {
            duration = if (Theme.reduce) 0 else 260; interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { setProgress(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { end?.invoke() } })
            start()
        }
        if (target >= 1f) { isOpen = true; svc.settleShade(this); post { requestFocus() } }
    }

    fun close(animate: Boolean) {
        if (!svc.shadeAdded) return
        isOpen = false
        val done = { visibility = GONE; onClosed?.invoke(); Unit }
        if (animate) animateTo(0f) { done() } else { anim?.cancel(); setProgress(0f); done() }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) close(true); return true }
        return super.dispatchKeyEvent(e)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); ShellHub.listeners.add(hubListener) }
    override fun onDetachedFromWindow() { ShellHub.listeners.remove(hubListener); super.onDetachedFromWindow() }

    private fun launch(i: Intent) {
        close(true)
        try { svc.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
    }

    fun refresh() { renderTiles(); renderMedia(); renderNotifs() }

    private fun renderTiles() {
        tilesHost.removeAllViews()
        val tiles = svc.quickTiles()
        for (rowTiles in tiles.chunked(4)) {
            val row = LinearLayout(svc)
            for (t in rowTiles) {
                val on = t.state() == true
                row.addView(LinearLayout(svc).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, svc.dpi(4), 0, svc.dpi(6))
                    addView(ImageView(svc).apply {
                        setImageResource(t.icon); imageTintList = ColorStateList.valueOf(Color.WHITE)
                        val p = svc.dpi(15); setPadding(p, p, p, p)
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (on) Theme.accent else 0x40FFFFFF) }
                        foreground = svc.ripple(true)
                    }, LinearLayout.LayoutParams(svc.dpi(56), svc.dpi(56)))
                    addView(svc.tv(t.label, 11f, SHELL_DIM).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, svc.dpi(5), 0, 0) })
                    setOnClickListener { UISounds.play("tap"); t.toggle(!on); main.postDelayed({ renderTiles() }, 350); main.postDelayed({ renderTiles() }, 1500) }
                    setOnLongClickListener { if (t.settings.isNotEmpty()) launch(Intent(t.settings)); true }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            tilesHost.addView(row)
        }
    }

    private fun renderMedia() {
        mediaHost.removeAllViews()
        val c = svc.mediaController() ?: return
        mediaHost.addView(svc.mediaCard(c) { main.postDelayed({ renderMedia() }, 400) })
    }

    private fun renderNotifs() {
        notifHost.removeAllViews()
        val list = ShellHub.notifs
        notifHost.addView(LinearLayout(svc).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(svc.dpi(6), 0, 0, svc.dpi(8))
            addView(svc.tv(if (list.isEmpty()) "No notifications" else "Notifications", 18f, SHELL_TEXT).apply { typeface = Theme.bold }, LinearLayout.LayoutParams(0, -2, 1f))
            if (list.any { it.isClearable }) addView(svc.tv("Clear all", 14f, SHELL_TEXT).apply {
                typeface = Theme.bold; setPadding(svc.dpi(14), svc.dpi(7), svc.dpi(14), svc.dpi(7)); background = svc.round(0x2EFFFFFF, 14); foreground = svc.ripple()
                setOnClickListener { ShellHub.clearAll() }
            })
        })
        if (list.isNotEmpty()) notifHost.addView(svc.notifGroups(list, true, { s -> close(true); ShellHub.open(svc, s) }) { })
    }
}

// ------------------------------------------------------------------ the pop-up

/**
 * A new notification pops up at the top as a dark glass card (the mintUI island, grown up): tap opens it,
 * a swipe up puts it away, actions are on it; it goes by itself after a few seconds.
 */
class PopupView(private val svc: ShellService) : FrameLayout(svc) {
    var onHidden: (() -> Unit)? = null
    private val hideLater = Runnable { hide() }
    private var y0 = 0f

    init { setPadding(svc.dpi(10), 0, svc.dpi(10), svc.dpi(10)); clipToPadding = false }

    fun show(s: StatusBarNotification) {
        removeAllViews()
        val card = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL; background = svc.round(0xF0121C1B.toInt(), 24); elevation = svc.dpi(8).toFloat(); clipToOutline = true
        }
        card.addView(LinearLayout(svc).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(svc.dpi(14), svc.dpi(12), svc.dpi(14), 0)
            addView(ImageView(svc).apply { setImageDrawable(svc.appIcon(s.packageName)) }, LinearLayout.LayoutParams(svc.dpi(20), svc.dpi(20)).apply { marginEnd = svc.dpi(8) })
            addView(svc.tv(svc.appLabel(s.packageName), 12f, SHELL_DIM).apply { typeface = Theme.bold })
        })
        val row = svc.notifRow(s, true, { hide(); ShellHub.open(svc, s) }) { hide() }
        card.addView(row)
        addView(card, LayoutParams(-1, -2))
        card.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y0 = e.rawY; removeCallbacks(hideLater) }
                MotionEvent.ACTION_MOVE -> v.translationY = Math.min(0f, e.rawY - y0)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (e.rawY - y0 < -svc.dpi(30)) hide() else { v.animate().translationY(0f).setDuration(150).start(); postDelayed(hideLater, 4000) }
            }
            false
        }
        translationY = -svc.dpi(140).toFloat(); alpha = 0f
        animate().translationY(0f).alpha(1f).setDuration(if (Theme.reduce) 0 else 240).setInterpolator(DecelerateInterpolator(1.8f)).start()
        removeCallbacks(hideLater)
        val call = s.notification.category == Notification.CATEGORY_CALL
        postDelayed(hideLater, if (call) 30000 else 6000)
        performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
    }

    fun hide() {
        removeCallbacks(hideLater)
        if (!isAttachedToWindow) { onHidden?.invoke(); return }
        animate().translationY(-height.toFloat()).alpha(0f).setDuration(if (Theme.reduce) 0 else 180).withEndAction { onHidden?.invoke() }.start()
    }
}
