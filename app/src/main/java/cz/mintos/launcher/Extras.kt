package cz.mintos.launcher

import android.app.ActivityManager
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

object Notifs {
    val items = ArrayList<Pair<String, String>>()
    var dnd = false
    val log = ArrayList<String>()
    fun logOnly(m: String) { log.add(0, SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(Date()) + "  " + m) }
    var listener: ((String, String) -> Unit)? = null
    fun post(t: String, m: String) { items.add(0, t to m); logOnly("$t: $m"); if (!dnd) try { listener?.invoke(t, m) } catch (e: Throwable) { logOnly("banner error: " + e) } }
}

private val DIM = 0xAAFFFFFF.toInt()

fun Context.batteryState(): Pair<Int, Boolean> {
    val b = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val l = b?.getIntExtra("level", -1) ?: -1; val s = b?.getIntExtra("scale", 100) ?: 100
    return (if (l < 0) 0 else l * 100 / maxOf(1, s)) to ((b?.getIntExtra("status", 0) ?: 0) == 2)
}

fun fillControl(ctx: Context, cc: LinearLayout, prefs: SharedPreferences) {
    cc.removeAllViews()
    fun redo() { cc.post { fillControl(ctx, cc, prefs) } }
    fun box() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(12), ctx.dpi(10), ctx.dpi(12), ctx.dpi(10)); background = ctx.round(0x22FFFFFF, 14) }
    fun tile(t: String, sub: String, on: Boolean, f: () -> Unit) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(12), ctx.dpi(10), ctx.dpi(12), ctx.dpi(10))
        background = ctx.round(if (on) Theme.accent else 0x22FFFFFF, 14); setOnClickListener { f() }
        addView(ctx.tv(t, 13f, Color.WHITE).apply { typeface = Theme.bold }); addView(ctx.tv(sub, 11f, if (on) Color.WHITE else DIM))
    }
    fun pair(vararg t: View) = LinearLayout(ctx).apply { t.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(3), ctx.dpi(3), ctx.dpi(3), ctx.dpi(3)) }) } }
    fun add(v: View) = cc.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(8) })
    fun open(a: String) = ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    cc.addView(ctx.tv("Control Center", 15f, Color.WHITE).apply { typeface = Theme.bold })
    val wifi = try { (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager).isWifiEnabled } catch (e: Throwable) { false }
    add(pair(tile("Wi-Fi", if (wifi) "On" else "Off", wifi) { open(Settings.ACTION_WIFI_SETTINGS) }, tile("Bluetooth", "Settings", false) { open(Settings.ACTION_BLUETOOTH_SETTINGS) }))
    add(pair(tile("Dark Mode", if (Theme.dark) "On" else "Off", Theme.dark) { Theme.dark = !Theme.dark; prefs.edit().putBoolean("dark", Theme.dark).putBoolean("auto", false).apply(); Theme.onChange?.invoke(); redo() },
        tile("Do Not Disturb", if (Notifs.dnd) "On" else "Off", Notifs.dnd) { Notifs.dnd = !Notifs.dnd; prefs.edit().putBoolean("dnd", Notifs.dnd).apply(); redo() }))
    val (pct, chg) = ctx.batteryState()
    add(box().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(BatteryView(ctx).apply { level = pct; charging = chg }, LinearLayout.LayoutParams(ctx.dpi(34), ctx.dpi(16)))
        addView(ctx.tv("Battery  $pct%" + (if (chg) "  ·  Charging" else ""), 13f, Color.WHITE).apply { setPadding(ctx.dpi(12), 0, 0, 0) }) })
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val sc = box()
    sc.addView(ctx.tv("Brightness", 12f, DIM))
    sc.addView(GSlider(ctx, 100, 80) { p -> (ctx as? android.app.Activity)?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = maxOf(0.03f, p / 100f); w.attributes = lp } })
    sc.addView(ctx.tv("Sound", 12f, DIM).apply { setPadding(0, ctx.dpi(6), 0, 0) })
    sc.addView(GSlider(ctx, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), am.getStreamVolume(AudioManager.STREAM_MUSIC)) { p -> am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0) })
    add(sc)
    val ac = box(); ac.addView(ctx.tv("Accent Color", 13f, Color.WHITE).apply { typeface = Theme.bold })
    val dots = LinearLayout(ctx).apply { setPadding(0, ctx.dpi(8), 0, 0) }
    for ((_, c) in ACCENTS) dots.addView(View(ctx).apply {
        background = ctx.round(c, 12); alpha = if (Theme.accent == c) 1f else 0.45f
        setOnClickListener { Theme.accent = c; prefs.edit().putInt("accent", c).apply(); redo() }
    }, LinearLayout.LayoutParams(ctx.dpi(24), ctx.dpi(24)).apply { marginEnd = ctx.dpi(12) })
    ac.addView(dots); ac.addView(ctx.tv(ACCENTS.firstOrNull { it.second == Theme.accent }?.first ?: "Custom", 11f, DIM)); add(ac)
    add(pair(tile("Screenshot", "To Desktop", false) { cc.fadeOut(); cc.postDelayed({ Theme.onShot?.invoke() }, 350) },
        tile("Lock", "Screen", false) { cc.fadeOut(); Theme.onLock?.invoke() }, tile("Spotlight", "Search", false) { cc.fadeOut(); Theme.onSpot?.invoke() }))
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
        setOnClickListener { Notifs.items.clear(); nc.post { fillNotif(ctx, nc, note) } } })
    inner.addView(head)
    if (Notifs.items.isEmpty()) add(card().apply { addView(ctx.tv("No Notifications", 13f, DIM).apply { gravity = Gravity.CENTER }) })
    for ((t, m) in Notifs.items.take(6)) add(card().apply { addView(ctx.tv(t, 13f, W).apply { typeface = Theme.bold }); addView(ctx.tv(m, 12f, DIM)) })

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
