package cz.mintos.launcher

import android.view.MotionEvent
import android.app.ActivityManager
import android.app.Notification
import android.graphics.drawable.Drawable
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.os.StatFs
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.*

val ACCENTS = listOf("Mint" to 0xFF14B88F.toInt(), "Blue" to 0xFF0A84FF.toInt(), "Violet" to 0xFFAF52DE.toInt(),
    "Orange" to 0xFFFF9F0A.toInt(), "Red" to 0xFFFF2D55.toInt())

/**
 * One notification in the shade. [key] is the system's key, so it can be cleared on the phone; it is empty for the
 * notices mintUI posts itself. [open] is the app's own action that opens it.
 */
class NotifEntry(
    val app: String,
    val message: String,
    val icon: Drawable?,
    val reply: Notification.Action?,
    val title: String = "",
    val key: String = "",
    val time: Long = System.currentTimeMillis(),
    val open: android.app.PendingIntent? = null,
)

/** An ongoing activity for the island: the music or an ongoing notification. [progress] is 0 to 1, or -1 for none. */
class LiveInfo(
    val app: String,
    val title: String,
    val text: String,
    val progress: Float = -1f,
    val open: android.app.PendingIntent? = null,
    val music: Boolean = false,
)

object Notifs {
    val items = ArrayList<NotifEntry>()
    var dnd = false
    val log = ArrayList<String>()
    fun logOnly(m: String) { log.add(0, SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(Date()) + "  " + m) }
    /** Shows a new notification as a banner and in the island. */
    var listener: ((NotifEntry) -> Unit)? = null
    /** Called whenever the list changes, so an open shade can redraw. */
    var onChanged: (() -> Unit)? = null
    /** Ongoing activities (the music, downloads, timers) by key. The island shows the newest one while any are left. */
    val live = LinkedHashMap<String, LiveInfo>()
    var onLive: ((LiveInfo?) -> Unit)? = null
    fun setLive(key: String, info: LiveInfo) { live[key] = info; onLive?.invoke(info) }
    fun clearLive(key: String) { if (live.remove(key) != null) onLive?.invoke(live.values.lastOrNull()) }
    fun post(t: String, m: String) = add(NotifEntry(t, m, null, null))
    fun add(e: NotifEntry) {
        if (e.key.isNotEmpty()) items.removeAll { it.key == e.key }   // an updated notification replaces its older copy
        items.add(0, e)
        logOnly("${e.app}: ${e.message}")
        onChanged?.invoke()
        if (!dnd) try { listener?.invoke(e) } catch (ex: Throwable) { logOnly("banner error: $ex") }
    }
    /** The system no longer shows this notification. */
    fun remove(key: String) { if (items.removeAll { it.key == key }) onChanged?.invoke() }
    /** Clears one notification here, and on the phone when it came from an app. */
    fun dismiss(e: NotifEntry) {
        items.remove(e)
        if (e.key.isNotEmpty()) try { NotifService.instance?.cancelNotification(e.key) } catch (ex: Exception) { logOnly("clear failed: $ex") }
        onChanged?.invoke()
    }
    /** Clears every notification the shade shows, on the phone too. */
    fun clearAll() {
        for (e in items.toList()) if (e.key.isNotEmpty()) try { NotifService.instance?.cancelNotification(e.key) } catch (ex: Exception) { logOnly("clear failed: $ex") }
        items.clear()
        onChanged?.invoke()
    }
}

private val DIM = 0xAAFFFFFF.toInt()

/** A reply field and a Send button, for a notification whose app accepts replies. */
private fun replyRow(ctx: Context, e: NotifEntry): View = LinearLayout(ctx).apply {
    gravity = Gravity.CENTER_VERTICAL
    setPadding(0, ctx.dpi(8), 0, 0)
    val field = EditText(ctx).apply {
        hint = "Reply"; setHintTextColor(DIM); setTextColor(Color.WHITE); textSize = 13f; isSingleLine = true
        background = ctx.round(0x33FFFFFF, 10); setPadding(ctx.dpi(10), ctx.dpi(6), ctx.dpi(10), ctx.dpi(6))
    }
    addView(field, LinearLayout.LayoutParams(0, -2, 1f))
    addView(ctx.tv("Send", 12f, Color.WHITE).apply {
        typeface = Theme.bold; gravity = Gravity.CENTER; setPadding(ctx.dpi(12), ctx.dpi(6), ctx.dpi(12), ctx.dpi(6))
        background = ctx.round(Theme.accent, 10)
        setOnClickListener {
            val text = field.text.toString().trim()
            if (text.isNotEmpty() && sendReply(ctx, e, text)) { field.setText(""); field.hint = "Sent" }
        }
    }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ctx.dpi(8) })
}

fun Context.batteryState(): Pair<Int, Boolean> {
    val b = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val l = b?.getIntExtra("level", -1) ?: -1; val s = b?.getIntExtra("scale", 100) ?: 100
    return (if (l < 0) 0 else l * 100 / maxOf(1, s)) to ((b?.getIntExtra("status", 0) ?: 0) == 2)
}

fun fillControl(ctx: Context, cc: LinearLayout, prefs: SharedPreferences) {
    cc.removeAllViews()
    fun redo() { cc.post { fillControl(ctx, cc, prefs) } }
    fun card() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(14), ctx.dpi(12), ctx.dpi(14), ctx.dpi(12)); background = ctx.round(0x26FFFFFF, 22) }
    fun add(v: View, top: Int = 10) = cc.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(top) })
    fun open(a: String) = ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun toggle(title: String, state: String, on: Boolean, f: () -> Unit) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(14), ctx.dpi(12), ctx.dpi(14), ctx.dpi(12))
        background = ctx.round(if (on) Theme.accent else 0x26FFFFFF, 22); setOnClickListener { UISounds.play("toggle"); f() }
        addView(ctx.tv(title, 14f, Color.WHITE).apply { typeface = Theme.bold }); addView(ctx.tv(state, 11f, if (on) Color.WHITE else DIM))
    }
    fun pair(a: View, b: View) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(a, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(4), ctx.dpi(4), ctx.dpi(4), ctx.dpi(4)) })
        addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(4), ctx.dpi(4), ctx.dpi(4), ctx.dpi(4)) })
    }
    val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
    head.addView(ctx.tv("Control", 18f, Color.WHITE).apply { typeface = Theme.bold }, LinearLayout.LayoutParams(0, -2, 1f))
    val (pct, chg) = ctx.batteryState()
    head.addView(ctx.tv("$pct%" + (if (chg) "  ⚡" else ""), 12f, Color.WHITE).apply { setPadding(ctx.dpi(12), ctx.dpi(5), ctx.dpi(12), ctx.dpi(5)); background = ctx.round(0x33FFFFFF, 12) })
    cc.addView(head)
    val wifi = try { (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager).isWifiEnabled } catch (e: Throwable) { false }
    add(pair(toggle("Wi-Fi", if (wifi) "On" else "Off", wifi) { open(Settings.ACTION_WIFI_SETTINGS) }, toggle("Bluetooth", "Settings", false) { open(Settings.ACTION_BLUETOOTH_SETTINGS) }), 12)
    add(pair(toggle("Dark Mode", if (Theme.dark) "On" else "Off", Theme.dark) { Theme.dark = !Theme.dark; prefs.edit().putBoolean("dark", Theme.dark).putBoolean("auto", false).apply(); Theme.onChange?.invoke(); redo() },
        toggle("Do Not Disturb", if (Notifs.dnd) "On" else "Off", Notifs.dnd) { Notifs.dnd = !Notifs.dnd; prefs.edit().putBoolean("dnd", Notifs.dnd).apply(); redo() }))
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val sc = card()
    sc.addView(ctx.tv("Brightness", 12f, DIM))
    sc.addView(GSlider(ctx, 100, 80) { p -> (ctx as? android.app.Activity)?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = maxOf(0.03f, p / 100f); w.attributes = lp } })
    sc.addView(ctx.tv("Sound", 12f, DIM).apply { setPadding(0, ctx.dpi(6), 0, 0) })
    sc.addView(GSlider(ctx, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), am.getStreamVolume(AudioManager.STREAM_MUSIC)) { p -> am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0) })
    add(sc)
    val ac = card(); ac.addView(ctx.tv("Accent", 12f, DIM))
    val dots = LinearLayout(ctx).apply { setPadding(0, ctx.dpi(8), 0, 0) }
    for ((_, c) in ACCENTS) dots.addView(View(ctx).apply {
        background = ctx.round(c, 12); alpha = if (Theme.accent == c) 1f else 0.45f
        setOnClickListener { Theme.accent = c; prefs.edit().putInt("accent", c).apply(); redo() }
    }, LinearLayout.LayoutParams(ctx.dpi(26), ctx.dpi(26)).apply { marginEnd = ctx.dpi(12) })
    ac.addView(dots); add(ac)
    val quick = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    fun quickKey(label: String, f: () -> Unit) = ctx.tv(label, 12f, Color.WHITE).apply {
        gravity = Gravity.CENTER; typeface = Theme.bold; setPadding(0, ctx.dpi(14), 0, ctx.dpi(14)); background = ctx.round(0x26FFFFFF, 18)
        setOnClickListener { UISounds.play("tap"); f() }
    }
    quick.addView(quickKey("Screenshot") { cc.fadeOut(); cc.postDelayed({ Theme.onShot?.invoke() }, 350) }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(4), 0, ctx.dpi(4), 0) })
    quick.addView(quickKey("Lock") { cc.fadeOut(); Theme.onLock?.invoke() }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(4), 0, ctx.dpi(4), 0) })
    quick.addView(quickKey("Spotlight") { cc.fadeOut(); Theme.onSpot?.invoke() }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(4), 0, ctx.dpi(4), 0) })
    add(quick)
}

fun fillNotif(ctx: Context, nc: LinearLayout, note: String) {
    nc.removeAllViews()
    val inner = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    val W = Color.WHITE
    fun card() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(12), ctx.dpi(10), ctx.dpi(12), ctx.dpi(10)); background = ctx.round(0x22FFFFFF, 14) }
    fun add(v: View) = inner.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(8) })
    val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
    head.addView(ctx.tv(SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(Date()), 14f, W).apply { typeface = Theme.bold }, LinearLayout.LayoutParams(0, -2, 1f))
    head.addView(ctx.tv("Clear", 12f, W).apply { setPadding(ctx.dpi(12), ctx.dpi(5), ctx.dpi(12), ctx.dpi(5)); background = ctx.round(0x33FFFFFF, 10)
        setOnClickListener { Notifs.clearAll(); nc.post { fillNotif(ctx, nc, note) } } })
    inner.addView(head)
    // The music being played, with its own controls
    MusicPlayer.current?.let { t ->
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dpi(12), ctx.dpi(10), ctx.dpi(12), ctx.dpi(10))
            background = ctx.round(0x22FFFFFF, 14)
            addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(MusicBars(ctx).apply { set(MusicPlayer.playing) }, LinearLayout.LayoutParams(ctx.dpi(18), ctx.dpi(16)).apply { marginEnd = ctx.dpi(10) })
                addView(ctx.tv(t.title, 13f, W).apply { typeface = Theme.bold; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            })
            addView(ctx.tv(t.artist, 11f, DIM).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER; setPadding(0, ctx.dpi(8), 0, 0) }
            fun key(label: String, action: () -> Unit) = ctx.tv(label, 12f, W).apply {
                gravity = Gravity.CENTER; setPadding(ctx.dpi(12), ctx.dpi(6), ctx.dpi(12), ctx.dpi(6)); background = ctx.round(0x33FFFFFF, 10)
                setOnClickListener { action(); nc.post { fillNotif(ctx, nc, note) } }
            }
            row.addView(key("Previous") { MusicPlayer.previous(ctx) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ctx.dpi(8) })
            row.addView(key(if (MusicPlayer.playing) "Pause" else "Play") { MusicPlayer.toggle(ctx) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ctx.dpi(8) })
            row.addView(key("Next") { MusicPlayer.next(ctx) }, LinearLayout.LayoutParams(-2, -2))
            addView(row)
        }
        add(card)
    }

    // Until mintUI can read other apps' notifications: asks for access, or explains why the system has not connected it
    val granted = hasNotificationAccess(ctx)
    if (!granted || NotifService.instance == null) add(card().apply {
        addView(ctx.tv(if (!granted) "Notifications from your apps" else "Notifications are not connected", 13f, W).apply { typeface = Theme.bold })
        addView(ctx.tv(if (!granted) "Allow mintUI to read notifications and they show up here, with the app's icon. Replies and clearing work too."
                       else "Access is allowed, but the system has not connected mintUI. On Xiaomi tablets, turn on Autostart for mintUI.", 11f, DIM).apply { setPadding(0, ctx.dpi(4), 0, 0) })
        addView(ctx.tv(if (!granted) "Allow access" else "Open app settings", 12f, W).apply {
            typeface = Theme.bold; gravity = Gravity.CENTER; setPadding(ctx.dpi(12), ctx.dpi(6), ctx.dpi(12), ctx.dpi(6))
            background = ctx.round(Theme.accent, 10)
            setOnClickListener {
                val target = if (!granted) android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    else android.content.Intent("android.settings.APPLICATION_DETAILS_SETTINGS", android.net.Uri.fromParts("package", ctx.packageName, null))
                ctx.startActivity(target.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ctx.dpi(8) })
    })

    // Notifications grouped by app, newest first. Each app shows its two newest; "more" opens the rest.
    val groups = Notifs.items.groupBy { it.app }
    if (groups.isEmpty()) add(card().apply { addView(ctx.tv("No notifications", 13f, DIM).apply { gravity = Gravity.CENTER }) })
    val tints = intArrayOf(0xFF2DB873.toInt(), 0xFF4FA8F5.toInt(), 0xFFF2A33A.toInt(), 0xFFE5534B.toInt(), 0xFF9B7BE8.toInt(), 0xFF3FB8A0.toInt())
    for ((app, msgs) in groups.entries.take(8)) add(card().apply {
        val list = msgs.sortedByDescending { it.time }
        val icon = list.firstOrNull { it.icon != null }?.icon
        val open = app in expandedApps
        addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            val badge: View = if (icon != null) ImageView(ctx).apply { setImageDrawable(icon); scaleType = ImageView.ScaleType.FIT_CENTER }
                else ctx.tv(app.take(1).uppercase(), 13f, W).apply { gravity = Gravity.CENTER; typeface = Theme.bold; background = ctx.round(tints[Math.abs(app.hashCode()) % tints.size], 9) }
            addView(badge, LinearLayout.LayoutParams(ctx.dpi(28), ctx.dpi(28)).apply { marginEnd = ctx.dpi(10) })
            addView(ctx.tv(app, 13f, W).apply { typeface = Theme.bold; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ctx.tv("${msgs.size}", 11f, W).apply { gravity = Gravity.CENTER; setPadding(ctx.dpi(8), ctx.dpi(2), ctx.dpi(8), ctx.dpi(2)); background = ctx.round(0x44FFFFFF, 9) })
        })
        for (e in if (open) list else list.take(2)) addView(notifRow(ctx, nc, note, e), LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(6) })
        if (msgs.size > 2) addView(ctx.tv(if (open) "Show less" else "${msgs.size - 2} more", 12f, DIM).apply {
            setPadding(0, ctx.dpi(8), 0, 0)
            setOnClickListener { if (!expandedApps.add(app)) expandedApps.remove(app); nc.post { fillNotif(ctx, nc, note) } }
        })
    })

    val cal = Calendar.getInstance(); val today = cal.get(Calendar.DAY_OF_MONTH); cal.set(Calendar.DAY_OF_MONTH, 1)
    val off = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7; val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val c1 = card(); c1.addView(ctx.tv(SimpleDateFormat("MMMM", Locale.ENGLISH).format(Date()).uppercase(), 10f, Theme.accent).apply { typeface = Theme.bold })
    val hr = LinearLayout(ctx)
    for (ch in "MTWTFSS") hr.addView(ctx.tv("$ch", 9f, DIM).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
    c1.addView(hr)
    for (w in 0 until 6) {
        val r = LinearLayout(ctx)
        for (d in 0 until 7) {
            val n = w * 7 + d - off + 1
            r.addView(ctx.tv(if (n in 1..days) "$n" else "", 10f, if (n == today) W else DIM).apply {
                gravity = Gravity.CENTER; if (n == today) background = ctx.round(Theme.accent, 8) }, LinearLayout.LayoutParams(0, ctx.dpi(18), 1f))
        }
        c1.addView(r)
    }
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi); val st = StatFs(ctx.filesDir.path)
    val (pct, chg) = ctx.batteryState()
    val c2 = card(); c2.addView(ctx.tv("SYSTEM", 10f, DIM).apply { typeface = Theme.bold })
    c2.addView(ctx.tv("Battery\n$pct%" + (if (chg) " · charging" else ""), 11f, W).apply { setPadding(0, ctx.dpi(8), 0, 0) })
    c2.addView(ctx.tv("RAM\n${(mi.totalMem - mi.availMem) / 1048576} / ${mi.totalMem / 1048576} MB", 11f, W).apply { setPadding(0, ctx.dpi(8), 0, 0) })
    c2.addView(ctx.tv("Storage\n${st.availableBytes / 1073741824} GB free", 11f, W).apply { setPadding(0, ctx.dpi(8), 0, 0) })
    c2.addView(ctx.tv("Up ${SystemClock.elapsedRealtime() / 60000} min", 11f, DIM).apply { setPadding(0, ctx.dpi(8), 0, 0) })
    val two = LinearLayout(ctx)
    two.addView(c1, LinearLayout.LayoutParams(0, -2, 1.25f).apply { marginEnd = ctx.dpi(4) }); two.addView(c2, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = ctx.dpi(4) })
    add(two)

    val clocks = card().apply { orientation = LinearLayout.HORIZONTAL }
    for ((n, id) in listOf("Local" to TimeZone.getDefault().id, "London" to "Europe/London", "New York" to "America/New_York", "Tokyo" to "Asia/Tokyo")) {
        val f = SimpleDateFormat("HH:mm", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone(id) }
        clocks.addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(ctx.tv(f.format(Date()), 16f, W)); addView(ctx.tv(n, 10f, DIM)) }, LinearLayout.LayoutParams(0, -2, 1f))
    }
    add(clocks)
    add(card().apply { addView(ctx.tv("NOTES", 10f, Theme.accent).apply { typeface = Theme.bold }); addView(ctx.tv(note, 12f, DIM)) })
    nc.addView(ScrollView(ctx).apply { addView(inner) }, LinearLayout.LayoutParams(-1, minOf(ctx.dpi(640), ctx.resources.displayMetrics.heightPixels - ctx.dpi(110))))
}

fun showSetup(ctx: Context, parent: FrameLayout, prefs: SharedPreferences, suite: Suite) {
    val scrim = FrameLayout(ctx).apply { setBackgroundColor(0x99000000.toInt()); isClickable = true }
    parent.addView(scrim, FrameLayout.LayoutParams(-1, -1))
    var name = ""; var look = 0
    fun acct() = Normalizer.normalize(name, Normalizer.Form.NFD).lowercase().replace(Regex("[^a-z0-9 ]"), "").trim().split(" ").first().ifEmpty { "user" }
    fun step(i: Int) {
        scrim.removeAllViews()
        val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ctx.dpi(28), ctx.dpi(28), ctx.dpi(28), ctx.dpi(22)); background = ctx.round(Theme.bg, 18) }
        fun line(v: View, top: Int = 10) = card.addView(v, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ctx.dpi(top) })
        fun btn(t: String, primary: Boolean, f: () -> Unit) = ctx.tv(t, 14f, if (primary) Color.WHITE else Theme.fg).apply {
            gravity = Gravity.CENTER; setPadding(ctx.dpi(22), ctx.dpi(10), ctx.dpi(22), ctx.dpi(10))
            background = ctx.round(if (primary) Theme.accent else 0x22888888, 8); setOnClickListener { f() } }
        fun nav(back: Int, next: () -> Unit) = LinearLayout(ctx).apply {
            addView(btn("Back", false) { step(back) }); addView(View(ctx), LinearLayout.LayoutParams(ctx.dpi(16), 1)); addView(btn("Continue", true) { next() }) }
        when (i) {
            0 -> {
                line(ctx.tv("Ahoj", 48f).apply { typeface = Theme.bold }, 20)
                line(ctx.tv("Welcome to mintUI", 18f).apply { typeface = Theme.bold }, 6)
                line(ctx.tv("Let's set up mintUI so it remembers your things.", 13f))
                line(btn("Get Started", true) { step(1) }, 28)
            }
            1 -> {
                line(ctx.tv("Create your account", 20f).apply { typeface = Theme.bold })
                val et = EditText(ctx).apply { hint = "Full name"; setText(name); setTextColor(Theme.fg); setHintTextColor(0x88888888.toInt()); isSingleLine = true; inputType = InputType.TYPE_TEXT_FLAG_CAP_WORDS }
                card.addView(et, LinearLayout.LayoutParams(ctx.dpi(260), -2).apply { topMargin = ctx.dpi(16) })
                line(nav(0) { if (et.text.isNotBlank()) { name = et.text.toString().trim(); step(2) } }, 24)
            }
            2 -> {
                line(ctx.tv("Choose Your Look", 20f).apply { typeface = Theme.bold })
                val r = LinearLayout(ctx)
                for ((k, n) in listOf("Light", "Dark", "Auto").withIndex()) r.addView(ctx.tv(n, 14f, if (look == k) Color.WHITE else Theme.fg).apply {
                    gravity = Gravity.CENTER; setPadding(ctx.dpi(18), ctx.dpi(16), ctx.dpi(18), ctx.dpi(16)); background = ctx.round(if (look == k) Theme.accent else 0x22888888, 10)
                    setOnClickListener { look = k; val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); Theme.dark = k == 1 || (k == 2 && (h >= 19 || h < 7)); Theme.onChange?.invoke(); step(2) } },
                    LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ctx.dpi(8) })
                line(r, 16); line(ctx.tv("Accent color", 13f), 16)
                val dots = LinearLayout(ctx)
                for ((_, c) in ACCENTS) dots.addView(View(ctx).apply { background = ctx.round(c, 12); alpha = if (Theme.accent == c) 1f else 0.5f
                    setOnClickListener { Theme.accent = c; step(2) } }, LinearLayout.LayoutParams(ctx.dpi(24), ctx.dpi(24)).apply { marginEnd = ctx.dpi(12) })
                line(dots, 8); line(ctx.tv(ACCENTS.first { it.second == Theme.accent }.first, 11f), 4)
                line(nav(1) { step(3) }, 22)
            }
            else -> {
                val ini = name.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }
                line(ctx.tv(ini, 26f, Color.WHITE).apply { gravity = Gravity.CENTER; background = ctx.round(Theme.accent, 36) }.also { it.minWidth = ctx.dpi(72); it.minHeight = ctx.dpi(72) }, 8)
                line(ctx.tv("Welcome to mintUI, ${name.split(" ").first()}!", 18f).apply { typeface = Theme.bold }, 14)
                line(ctx.tv("Account      $name (${acct()})\nHome folder  /Users/${acct()}\nSaved on     this device", 12f).apply { typeface = Typeface.MONOSPACE }, 14)
                line(btn("Start Using mintUI", true) {
                    prefs.edit().putString("name", name).putInt("look", look).putBoolean("auto", look == 2).putBoolean("dark", Theme.dark).putInt("accent", Theme.accent).putBoolean("setup", true).apply()
                    suite.setAccount(acct()); parent.removeView(scrim); Theme.onDock?.invoke()
                    Notifs.post("mintUI is ready", "Your notes, files and settings are saved on this device.")
                }, 24)
            }
        }
        scrim.addView(card, FrameLayout.LayoutParams(minOf(ctx.dpi(440), ctx.resources.displayMetrics.widthPixels - ctx.dpi(32)), -2, Gravity.CENTER))
    }
    step(0)
}

/** The widget panel: small glass cards with what people check most. Each card opens its app. */
fun fillWidgets(ctx: Context, wp: LinearLayout, notePreview: String, launch: (String) -> Unit) {
    wp.removeAllViews()
    val white = Color.WHITE
    val dim = 0xAAFFFFFF.toInt()
    val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
    fun card(title: String, target: String, body: LinearLayout.() -> Unit) {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dpi(14), ctx.dpi(12), ctx.dpi(14), ctx.dpi(12))
            background = ctx.round(0x22FFFFFF, 18)
            addView(ctx.tv(title.uppercase(), 10f, dim).apply { typeface = Theme.bold })
            body()
            setOnClickListener { UISounds.play("tap"); launch(target) }
        }
        wp.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ctx.dpi(10) })
    }
    wp.addView(ctx.tv("Widgets", 20f, white).apply { typeface = Theme.bold; setPadding(ctx.dpi(4), 0, 0, ctx.dpi(8)) })
    val f = WeatherService.last
    val today = f?.days?.firstOrNull()
    card("Weather", "Weather") {
        addView(ctx.tv(f?.let { "${it.temp}°" } ?: "–", 44f, white).apply { typeface = light })
        addView(ctx.tv(if (f == null) "Open Weather for the forecast" else "${wxText(f.code)}  ${today?.hi ?: 0}°/${today?.lo ?: 0}°", 13f, dim))
    }
    val track = MusicPlayer.current
    card("Now playing", "Music") {
        addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ctx.tv(track?.title ?: "Nothing playing", 15f, white).apply { typeface = Theme.bold; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(MusicBars(ctx).apply { set(MusicPlayer.playing); visibility = if (track == null) View.GONE else View.VISIBLE }, LinearLayout.LayoutParams(ctx.dpi(18), ctx.dpi(16)).apply { marginStart = ctx.dpi(8) })
        })
        addView(ctx.tv(track?.artist ?: "Open Music to choose a song", 12f, dim).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
    }
    card("Notes", "Notes") {
        addView(ctx.tv(notePreview.ifBlank { "No notes yet" }.take(140), 13f, white).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END })
    }
    val now = Date()
    card("Today", "Calendar") {
        addView(ctx.tv(SimpleDateFormat("d", Locale.getDefault()).format(now), 44f, white).apply { typeface = light })
        addView(ctx.tv(SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now), 13f, dim))
    }
    val (pct, charging) = ctx.batteryState()
    val free = StatFs(ctx.filesDir.path).availableBytes
    card("System", "Settings") {
        addView(ctx.tv("Battery $pct%" + (if (charging) "  ·  charging" else ""), 13f, white))
        addView(ctx.tv("Storage ${free / 1073741824} GB free", 13f, dim))
    }
}

/** The apps whose notifications are all shown, rather than the two newest. */
private val expandedApps = HashSet<String>()

/** Whether mintUI is allowed to read notifications (Settings > Notifications > Notification access). */
fun hasNotificationAccess(ctx: Context): Boolean {
    val enabled = android.provider.Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
    return enabled.contains(android.content.ComponentName(ctx, NotifService::class.java).flattenToString())
}

/** Opens the app behind a notification, through the action the app attached to it. */
fun openNotif(e: NotifEntry) {
    try { e.open?.send() } catch (ex: Exception) { Notifs.logOnly("Open failed: $ex") }
}

/** How long ago a notification came: "now", "5 min", "2 h", "3 d". */
private fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60000
    return when {
        m < 1 -> "now"
        m < 60 -> "$m min"
        m < 1440 -> "${m / 60} h"
        else -> "${m / 1440} d"
    }
}

/** One notification in the shade: tap opens its app; a sideways swipe past a third of its width clears it. */
private fun notifRow(ctx: Context, nc: LinearLayout, note: String, e: NotifEntry): View = LinearLayout(ctx).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(ctx.dpi(10), ctx.dpi(8), ctx.dpi(10), ctx.dpi(8))
    background = ctx.round(0x18FFFFFF, 12)
    addView(LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(ctx.tv(if (e.title.isNotEmpty()) e.title else e.app, 13f, Color.WHITE).apply { typeface = Theme.bold; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(ctx.tv(ago(e.time), 10f, DIM))
    })
    if (e.message.isNotEmpty()) addView(ctx.tv(e.message, 12f, Color.WHITE).apply { setPadding(0, ctx.dpi(3), 0, 0); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
    if (e.reply != null) addView(replyRow(ctx, e))
    tapOrSwipe(onTap = { openNotif(e); nc.fadeOut() }, onClear = { Notifs.dismiss(e) })
}

/** Taps call [onTap]. A sideways swipe moves the view with the finger; past a third of its width it calls [onClear]. */
private fun View.tapOrSwipe(onTap: () -> Unit, onClear: () -> Unit) {
    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    var startX = 0f
    var startY = 0f
    var moving = false
    setOnTouchListener { v, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { startX = ev.rawX; startY = ev.rawY; moving = false; true }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - startX
                if (!moving && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(ev.rawY - startY)) { moving = true; parent?.requestDisallowInterceptTouchEvent(true) }
                if (moving) v.translationX = dx
                true
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.rawX - startX
                when {
                    !moving -> onTap()
                    Math.abs(dx) > v.width / 3f -> v.animate().translationX(if (dx > 0) v.width.toFloat() else -v.width.toFloat()).alpha(0f).setDuration(160).withEndAction { onClear() }.start()
                    else -> v.animate().translationX(0f).setDuration(160).start()
                }
                true
            }
            MotionEvent.ACTION_CANCEL -> { if (moving) v.animate().translationX(0f).setDuration(160).start(); true }
            else -> false
        }
    }
}
