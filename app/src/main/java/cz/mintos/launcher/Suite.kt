package cz.mintos.launcher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.provider.Settings
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.webkit.URLUtil
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import java.io.File
import java.util.Calendar

object Theme {
    var accent = 0xFF14B88F.toInt(); var dark = false
    var reg: Typeface = Typeface.DEFAULT; var bold: Typeface = Typeface.DEFAULT_BOLD; var onChange: (() -> Unit)? = null
    var reduce = false; var onDock: (() -> Unit)? = null; var onShot: (() -> Unit)? = null; var onLock: (() -> Unit)? = null; var onSpot: (() -> Unit)? = null; var onSetup: (() -> Unit)? = null; var glassAmt = 1f; var onNav: (() -> Unit)? = null; var onWins: (() -> Unit)? = null; var onPickWp: (() -> Unit)? = null; var glassWin = false
    var iconShape = 0; var onHome: (() -> Unit)? = null
    var mt = 0; var extWin = false; var dimWp = true; var onWeather: (() -> Unit)? = null
    val bg get() = if (dark) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()
    val side get() = if (dark) 0xFF232326.toInt() else 0xFFE8E8ED.toInt()
    val card get() = if (dark) 0xFF2C2C2E.toInt() else 0xFFFFFFFF.toInt()
    val fg get() = if (dark) 0xFFF2F2F7.toInt() else 0xFF1C1C1E.toInt()
}

fun Context.dpi(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.round(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dpi(r).toFloat() }
fun Context.tv(t: String, sp: Float = 14f, col: Int = Theme.fg) = TextView(this).apply { text = t; textSize = sp; setTextColor(col); typeface = Theme.reg }
fun Context.chip(t: String, f: () -> Unit) = tv(t, 13f).apply {
    gravity = Gravity.CENTER; setPadding(dpi(12), dpi(8), dpi(12), dpi(8)); background = round(0x22888888, 8); setOnClickListener { f() }
}
fun Context.strAdapter(items: List<String>) = object : BaseAdapter() {
    override fun getCount() = items.size
    override fun getItem(i: Int) = items[i]
    override fun getItemId(i: Int) = i.toLong()
    override fun getView(i: Int, v: View?, p: ViewGroup?): View = tv(items[i], 15f).apply { setPadding(dpi(14), dpi(10), dpi(14), dpi(10)) }
}

class AppIcon(private val col: Int, private val g: String) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val b = bounds; p.color = col
        c.drawRoundRect(RectF(b), b.width() * 0.22f, b.width() * 0.22f, p)
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true; p.textSize = b.width() * 0.42f
        c.drawText(g, b.exactCenterX(), b.exactCenterY() - (p.descent() + p.ascent()) / 2, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

@SuppressLint("ClickableViewAccessibility")
class MWindow(private val c: Context, val title: String, body: View, private val focus: (String) -> Unit) : LinearLayout(c) {
    private var saved: FloatArray? = null
    var mk: (() -> View)? = null
    private val bar = LinearLayout(c)
    private val foot = LinearLayout(c)
    private val titleTv = c.tv(title, 15f)
    private val dotViews = ArrayList<View>()
    private val dotColors = intArrayOf(0xFFFF5F57.toInt(), 0xFFFEBC2E.toInt(), 0xFF28C840.toInt())
    private var armed = false
    val isMax: Boolean get() = saved != null && (layoutParams as? FrameLayout.LayoutParams)?.width == -1

    init {
        orientation = VERTICAL; elevation = c.dpi(24).toFloat(); clipToOutline = true
        bar.gravity = Gravity.CENTER_VERTICAL; bar.setPadding(c.dpi(16), c.dpi(10), c.dpi(16), c.dpi(10))
        val acts = listOf<() -> Unit>({ closeAnim() }, { minimize() }, { zoom() })
        for (i in 0..2) {
            val v = View(c); dotViews.add(v)
            v.setOnClickListener { if (armed) { disarm(); acts[i]() } else arm() }
            bar.addView(v, LayoutParams(c.dpi(14), c.dpi(14)).apply { marginEnd = c.dpi(8) })
        }
        titleTv.gravity = Gravity.CENTER; titleTv.typeface = Theme.bold
        bar.addView(titleTv, LayoutParams(0, -2, 1f)); bar.addView(View(c), LayoutParams(c.dpi(66), 1))
        var dx = 0f; var dy = 0f; var sx = 0f; var sy = 0f
        bar.setOnTouchListener { _, e ->
            if (saved != null) return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = translationX; sy = translationY }
                MotionEvent.ACTION_MOVE -> { translationX = sx + e.rawX - dx; translationY = maxOf(c.dpi(30).toFloat(), sy + e.rawY - dy) }
                MotionEvent.ACTION_UP -> { val sw = c.resources.displayMetrics.widthPixels
                    if (e.rawX < c.dpi(20)) snap(0) else if (e.rawX > sw - c.dpi(20)) snap(1) else if (e.rawY < c.dpi(44)) zoom() }
            }
            true
        }
        val grip = View(c).apply { background = c.round(0x55888888, 3) }
        var rw = 0; var rh = 0; var rx = 0f; var ry = 0f
        grip.setOnTouchListener { _, e ->
            val lp = layoutParams as FrameLayout.LayoutParams
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { rx = e.rawX; ry = e.rawY; rw = width; rh = height }
                MotionEvent.ACTION_MOVE -> if (saved == null) {
                    lp.width = maxOf(c.dpi(300), rw + (e.rawX - rx).toInt()); lp.height = maxOf(c.dpi(200), rh + (e.rawY - ry).toInt()); layoutParams = lp
                }
            }
            true
        }
        foot.gravity = Gravity.END
        foot.addView(grip, LayoutParams(c.dpi(22), c.dpi(5)).apply { setMargins(0, c.dpi(4), c.dpi(10), c.dpi(5)) })
        addView(bar, LayoutParams(-1, -2))
        addView(View(c).apply { setBackgroundColor(0x22888888) }, LayoutParams(-1, 1))
        addView(body, LayoutParams(-1, 0, 1f))
        addView(foot, LayoutParams(-1, -2))
        applyTheme(); disarm()
    }

    fun applyTheme() {
        if (Theme.glassWin) glass(20, (Theme.bg and 0xFFFFFF) or 0xD8000000.toInt()) else background = c.round(Theme.bg, 20)
        val t = if (Theme.glassWin) 0 else Theme.bg
        bar.setBackgroundColor(t); foot.setBackgroundColor(t); titleTv.setTextColor(Theme.fg)
    }

    fun swapBody(v: View) { removeViewAt(2); addView(v, 2, LayoutParams(-1, 0, 1f)) }

    private fun arm() { armed = true; for (i in 0..2) dotViews[i].background = c.round(dotColors[i], 7); postDelayed({ disarm() }, 4000) }
    private fun disarm() { armed = false; for (v in dotViews) v.background = c.round(0x66888888, 7) }

    fun closeAnim() {
        animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(if (Theme.reduce) 0L else 140L).withEndAction { (parent as? ViewGroup)?.removeView(this); Theme.onWins?.invoke() }.start()
    }

    fun place(x: Float, y: Float, w: Int, h: Int) {
        val lp = layoutParams as FrameLayout.LayoutParams
        saved = null; lp.width = w; lp.height = h; lp.topMargin = 0; lp.bottomMargin = 0; layoutParams = lp
        animate().translationX(x).translationY(y).setDuration(if (Theme.reduce) 0L else 220L).start()
    }

    fun snap(side: Int) {
        val lp = layoutParams as FrameLayout.LayoutParams; val dm = c.resources.displayMetrics
        if (saved == null) saved = floatArrayOf(lp.width.toFloat(), lp.height.toFloat(), translationX, translationY)
        lp.width = dm.widthPixels / 2 - c.dpi(6); lp.height = -1; lp.topMargin = c.dpi(30); lp.bottomMargin = c.dpi(100)
        translationX = if (side == 0) c.dpi(4).toFloat() else (dm.widthPixels / 2 + c.dpi(2)).toFloat(); translationY = 0f
        layoutParams = lp; Theme.onWins?.invoke()
    }

    fun minimize() {
        val dy = c.dpi(260).toFloat()
        animate().translationYBy(dy).scaleX(0.4f).scaleY(0.4f).alpha(0f).setDuration(if (Theme.reduce) 0L else 220L)
            .withEndAction { visibility = GONE; scaleX = 1f; scaleY = 1f; translationY -= dy; Theme.onWins?.invoke() }.start()
    }

    fun restore() {
        bringToFront()
        if (visibility == VISIBLE) return
        visibility = VISIBLE; alpha = 0f; scaleX = 0.9f; scaleY = 0.9f
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(if (Theme.reduce) 0L else 200L).start(); Theme.onWins?.invoke()
    }

    fun maximize() { if (saved == null) zoom() }

    private fun zoom() {
        val lp = layoutParams as FrameLayout.LayoutParams
        val s = saved
        if (s == null) {
            saved = floatArrayOf(lp.width.toFloat(), lp.height.toFloat(), translationX, translationY)
            lp.width = -1; lp.height = -1; lp.topMargin = c.dpi(28); lp.bottomMargin = 0; translationX = 0f; translationY = 0f
        } else {
            lp.width = s[0].toInt(); lp.height = s[1].toInt(); lp.topMargin = 0; lp.bottomMargin = 0
            translationX = s[2]; translationY = s[3]; saved = null
        }
        layoutParams = lp; Theme.onWins?.invoke()
    }

    override fun onInterceptTouchEvent(e: MotionEvent?): Boolean {
        if (e?.action == MotionEvent.ACTION_DOWN) { bringToFront(); focus(title) }
        return false
    }
}

val CITIES = listOf(Triple("Prague", 50.0755f, 14.4378f), Triple("Brno", 49.1951f, 16.6068f), Triple("Plzeň", 49.7384f, 13.3736f), Triple("Liberec", 50.7663f, 15.0543f), Triple("Ostrava", 49.8209f, 18.2625f), Triple("Bratislava", 48.1486f, 17.1077f), Triple("Vienna", 48.2082f, 16.3738f), Triple("Berlin", 52.52f, 13.405f), Triple("London", 51.5072f, -0.1276f), Triple("New York", 40.7128f, -74.006f))

class Suite(private val ctx: Context, private val layer: FrameLayout, private val prefs: SharedPreferences,
            private val onWallpaper: (Int) -> Unit, private val onFocus: (String) -> Unit) {
    val catalog = listOf(
        "Files" to R.drawable.ic_files, "Web" to R.drawable.ic_web, "Notes" to R.drawable.ic_notes,
        "Calculator" to R.drawable.ic_calculator, "Settings" to R.drawable.ic_settings, "System Monitor" to R.drawable.ic_monitor,
        "System Info" to R.drawable.ic_sysinfo, "Network" to R.drawable.ic_network, "Console" to R.drawable.ic_console, "About mintUI" to R.drawable.ic_about, "Weather" to R.drawable.ic_weather, "Check" to R.drawable.ic_check
    )
    private val wins = HashMap<String, MWindow>()
    var acct = prefs.getString("acct", "mintos") ?: "mintos"
        private set
    var home: File = mkHome(acct)
        private set
    private fun mkHome(a: String): File {
        val h = File(ctx.filesDir, "Users/$a")
        for (d in listOf("Desktop", "Documents/Notes", "Downloads", "Projects", "Desktop/Projects")) File(h, d).mkdirs()
        File(h, "Desktop/Ideas.txt").let { if (!it.exists()) it.writeText("Ideas for mintUI\n") }
        File(h, "Documents/Welcome to mintUI.txt").let { if (!it.exists()) it.writeText("Welcome to mintUI.\nYour notes and files are saved on this device.\n") }
        return h.canonicalFile
    }
    fun setAccount(a: String) { acct = a; home = mkHome(a); prefs.edit().putString("acct", a).apply() }
    fun latestNote() = File(home, "Documents/Notes").listFiles()?.filter { it.isFile }?.maxByOrNull { it.lastModified() }?.readText()?.take(140) ?: "No notes yet."

    init { Theme.dark = prefs.getBoolean("dark", false); Theme.accent = prefs.getInt("accent", Theme.accent) }

    var filesStart: File? = null
    var webStart: String? = null

    fun trashFile(f: File) {
        val tr = File(home, ".Trash").also { it.mkdirs() }
        f.renameTo(File(tr, f.name).let { if (it.exists()) File(tr, "${System.currentTimeMillis()}-${f.name}") else it })
        Notifs.post("Files", "Moved ${f.name} to Trash")
    }

    fun openPath(f: File) {
        if (f.isDirectory) { closeWin("Files"); filesStart = f; launch("Files") }
        else if (f.extension.lowercase() in listOf("png", "jpg", "jpeg", "webp", "bmp"))
            open(f.path, f.name, 560, 400) { ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.BLACK); setImageBitmap(BitmapFactory.decodeFile(f.path)) } }
        else open(f.path, f.name, 420, 340) { editor(f) }
    }

    fun openWeb(q: String) { webStart = q; closeWin("Web"); launch("Web") }
    fun search(q: String): List<File> = home.walkTopDown().onEnter { !it.name.startsWith(".") }.filter { it != home && it.name.contains(q, true) }.take(8).toList()

    fun closeTop() {
        for (i in layer.childCount - 1 downTo 0) {
            val v = layer.getChildAt(i)
            if (v is MWindow && v.visibility == View.VISIBLE) { v.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(if (Theme.reduce) 0L else 140L).withEndAction { layer.removeView(v); Theme.onWins?.invoke() }.start(); return }
        }
    }
    fun minimizeTop() {
        for (i in layer.childCount - 1 downTo 0) { val v = layer.getChildAt(i); if (v is MWindow && v.visibility == View.VISIBLE) { v.minimize(); return } }
    }

    private fun thumb(i: Int): Drawable? {
        val o = BitmapFactory.Options().apply { inSampleSize = 6 }
        return android.graphics.drawable.BitmapDrawable(ctx.resources, BitmapFactory.decodeResource(ctx.resources, if (i == 0) R.drawable.wp_j_day else R.drawable.wp_light, o))
    }
    private fun note(col: LinearLayout, t: String) { col.addView(ctx.tv(t, 14f).apply { setPadding(0, ctx.dpi(12), 0, 0) }) }

    fun hasMax(): Boolean = (0 until layer.childCount).map { layer.getChildAt(it) }.any { it is MWindow && it.visibility == View.VISIBLE && it.isMax }

    fun restyleAll() {
        for (e in wins.entries) {
            val w = e.value; if (w.parent == null) continue
            w.applyTheme()
            val mkr = w.mk
            if (mkr != null && e.key !in listOf("Calculator", "Web", "Settings")) w.swapBody(mkr())
        }
    }

    fun isOpen(name: String): Boolean {
        val k = when (name) { "System Monitor" -> "Monitor"; "System Info" -> "SysInfo"; "About mintUI" -> "About"; else -> name }
        return wins[k]?.parent != null
    }

    fun tileAll() {
        val ws = (0 until layer.childCount).map { layer.getChildAt(it) }.filterIsInstance<MWindow>().filter { it.visibility == View.VISIBLE }
        if (ws.isEmpty()) return
        val dm = ctx.resources.displayMetrics; val cols = Math.ceil(Math.sqrt(ws.size.toDouble())).toInt(); val rows = (ws.size + cols - 1) / cols
        val top = ctx.dpi(40); val bottom = ctx.dpi(104); val gap = ctx.dpi(8)
        val cw = (dm.widthPixels - gap * (cols + 1)) / cols; val ch = (dm.heightPixels - top - bottom - gap * (rows - 1)) / rows
        ws.forEachIndexed { i, w -> w.place((gap + (i % cols) * (cw + gap)).toFloat(), (top + (i / cols) * (ch + gap)).toFloat(), cw, ch) }
    }

    fun cascade() {
        var k = 0
        for (i in 0 until layer.childCount) {
            val w = layer.getChildAt(i)
            if (w is MWindow && w.visibility == View.VISIBLE) { w.place(ctx.dpi(50 + 34 * k).toFloat(), ctx.dpi(60 + 34 * k).toFloat(), ctx.dpi(560), ctx.dpi(380)); k++ }
        }
    }

    fun minimizeAll() = wins.values.filter { it.parent != null && it.visibility == View.VISIBLE }.forEach { it.minimize() }
    fun openWindows() = wins.entries.filter { it.value.parent != null }.map { it.key to it.value }
    fun focusWin(k: String) { wins[k]?.let { it.restore(); onFocus(it.title) } }
    fun closeWin(k: String) { wins[k]?.let { (it.parent as? ViewGroup)?.removeView(it); Theme.onWins?.invoke() } }

    private fun open(key: String, title: String, w: Int, h: Int, mk: () -> View) {
        val e = wins[key]
        if (e != null && e.parent != null) { e.restore(); onFocus(title); return }
        val ww = minOf(ctx.dpi(w), ctx.resources.displayMetrics.widthPixels - ctx.dpi(24))
        val win = MWindow(ctx, title, mk(), onFocus)
        win.mk = mk
        wins[key] = win
        layer.addView(win, FrameLayout.LayoutParams(ww, ctx.dpi(h), Gravity.TOP or Gravity.START))
        val o = ctx.dpi(50 + 30 * (wins.size % 6)).toFloat()
        win.translationX = o; win.translationY = o + ctx.dpi(10); win.alpha = 0f; win.scaleX = 0.92f; win.scaleY = 0.92f; win.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(android.view.animation.OvershootInterpolator(1.1f)).setDuration(if (Theme.reduce) 0L else 220L).start(); Notifs.logOnly("launched $title"); Theme.onWins?.invoke()
        if (Theme.mt == 0) win.post { win.maximize() }
        onFocus(title)
    }

    fun launch(name: String) = when (name) {
        "Files" -> open("Files", "Files", 640, 400) { files() }
        "Web" -> open("Web", "Web", 780, 520) { web() }
        "Notes" -> open("Notes", "Notes", 640, 400) { notes() }
        "Settings" -> open("Settings", "Settings", 660, 430) { settings() }
        "Weather" -> open("Weather", "Weather", 760, 600) { ctx.weatherWindow(prefs) }
        "Check" -> open("Check", "Check", 620, 560) { ctx.checkWindow() }
        "Calculator" -> open("Calculator", "Calculator", 300, 440) { calc() }
        "System Info" -> open("SysInfo", "System Info", 420, 300) { page({ val m = ctx.resources.displayMetrics
            "Device    ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid   ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\nSoC       ${Build.HARDWARE}\nCPU ABI   ${Build.SUPPORTED_ABIS.firstOrNull()}\nScreen    ${m.widthPixels} x ${m.heightPixels} @ ${m.densityDpi} dpi" }) }
        "Network" -> open("Network", "Network", 420, 260) { page({ netText() }, ctx.chip("Wi-Fi Settings") { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) }
        "Console" -> open("Console", "Console", 560, 340) { page({ Notifs.log.joinToString("\n").ifEmpty { "No events yet." } }) }
        "About mintUI" -> open("About", "About mintUI", 420, 300) { page({ "mintUI for Android ${Release.VERSION}\nRelease   ${Release.NAME} (${Release.LINE})\nAccount   $acct\nFont      Inter (SIL Open Font License)\nDevice    ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid   ${Build.VERSION.RELEASE}" }) }        "Trash" -> open("Trash", "Trash", 440, 340) { trash() }
        else -> open("Monitor", "System Monitor", 380, 250) { monitor() }
    }

    private fun page(text: () -> String, extra: View? = null): View {
        val t = ctx.tv(text(), 13f).apply { typeface = Typeface.MONOSPACE; setPadding(ctx.dpi(18), ctx.dpi(14), ctx.dpi(18), ctx.dpi(14)) }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        if (extra != null) col.addView(extra)
        col.addView(ScrollView(ctx).apply { addView(t) }, LinearLayout.LayoutParams(-1, 0, 1f)); return col
    }

    @Suppress("DEPRECATION")
    private fun netText(): String {
        val ni = (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetworkInfo
        return if (ni != null && ni.isConnected) "Status    Connected\nType      ${ni.typeName}\nDetail    ${ni.extraInfo ?: "-"}" else "Status    Not connected"
    }

    private fun trash(): View {
        val dir = File(home, ".Trash").also { it.mkdirs() }
        val list = ListView(ctx)
        fun show() {
            val items = dir.listFiles()?.sortedBy { it.name } ?: emptyList()
            list.adapter = ctx.strAdapter(if (items.isEmpty()) listOf("Trash is empty") else items.map { it.name })
            list.setOnItemClickListener { _, _, i, _ ->
                if (items.isNotEmpty()) ctx.popMenu(null, items[i].name, listOf("Put Back" to { items[i].renameTo(File(home, "Documents/" + items[i].name)); show() }, "Delete Forever" to { items[i].deleteRecursively(); show() }))
            }
        }
        val top = LinearLayout(ctx).apply { setPadding(ctx.dpi(8), ctx.dpi(6), ctx.dpi(8), ctx.dpi(6)) }
        top.addView(ctx.chip("Empty Trash") { dir.listFiles()?.forEach { it.deleteRecursively() }; show() })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(top); col.addView(list, LinearLayout.LayoutParams(-1, 0, 1f)); show(); return col
    }

    private fun calc(): View {
        var acc = 0.0; var op = ""; var cur = "0"; var fresh = true
        val disp = ctx.tv("0", 40f, Color.WHITE).apply { gravity = Gravity.END; setPadding(ctx.dpi(16), ctx.dpi(14), ctx.dpi(16), ctx.dpi(6)) }
        fun fmt(d: Double) = if (d == Math.floor(d) && Math.abs(d) < 1e12) d.toLong().toString() else d.toString()
        fun calcNow() {
            val v = cur.toDoubleOrNull() ?: 0.0
            acc = when (op) { "+" -> acc + v; "-" -> acc - v; "×" -> acc * v; "÷" -> if (v == 0.0) Double.NaN else acc / v; else -> v }
            cur = fmt(acc)
        }
        fun press(k: String) {
            when (k) {
                "AC" -> { acc = 0.0; op = ""; cur = "0"; fresh = true }
                "±" -> cur = if (cur.startsWith("-")) cur.drop(1) else if (cur != "0") "-$cur" else cur
                "%" -> cur = fmt((cur.toDoubleOrNull() ?: 0.0) / 100)
                "+", "-", "×", "÷", "=" -> { if (!fresh || op.isEmpty()) calcNow(); op = if (k == "=") "" else k; fresh = true }
                "." -> { if (fresh) { cur = "0."; fresh = false } else if ('.' !in cur) cur += "." }
                else -> { if (fresh) { cur = k; fresh = false } else cur = if (cur == "0") k else cur + k }
            }
            disp.text = cur
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF1C1C1E.toInt()) }
        col.addView(disp)
        val rows = listOf(listOf("AC", "±", "%", "÷"), listOf("7", "8", "9", "×"), listOf("4", "5", "6", "-"), listOf("1", "2", "3", "+"), listOf("0", ".", "="))
        for (r in rows) {
            val row = LinearLayout(ctx)
            for (k in r) {
                val top = k in listOf("AC", "±", "%"); val opk = k in listOf("÷", "×", "-", "+", "=")
                row.addView(ctx.tv(k, 22f, if (top) Color.BLACK else Color.WHITE).apply {
                    gravity = Gravity.CENTER; background = ctx.round(if (opk) 0xFFFF9F0A.toInt() else if (top) 0xFFA5A5A5.toInt() else 0xFF333333.toInt(), 30); setOnClickListener { press(k) } },
                    LinearLayout.LayoutParams(0, -1, if (k == "0") 2f else 1f).apply { setMargins(ctx.dpi(4), ctx.dpi(4), ctx.dpi(4), ctx.dpi(4)) })
            }
            col.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        return col
    }

    private fun watch(f: (android.text.Editable?) -> Unit) = object : android.text.TextWatcher {
        override fun afterTextChanged(s: android.text.Editable?) { f(s) }
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    }

    private fun notes(): View {
        val dir = File(home, "Documents/Notes").also { it.mkdirs() }
        var sel: File? = null; var loading = false
        val list = ListView(ctx)
        val q = EditText(ctx).apply { hint = "Search"; setTextColor(Theme.fg); isSingleLine = true; textSize = 13f; background = ctx.round(0x22888888, 8); setPadding(ctx.dpi(10), ctx.dpi(6), ctx.dpi(10), ctx.dpi(6)) }
        val ed = EditText(ctx).apply { setTextColor(Theme.fg); gravity = Gravity.TOP; background = null; hint = "Start writing..."
            setPadding(ctx.dpi(16), ctx.dpi(12), ctx.dpi(16), ctx.dpi(12)); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        fun clear() { loading = true; ed.setText(""); loading = false }
        fun reload() {
            val items = (dir.listFiles { f -> f.extension == "txt" } ?: emptyArray())
                .filter { q.text.isNullOrEmpty() || it.readText().contains(q.text.toString(), true) }.sortedByDescending { it.lastModified() }
            list.adapter = ctx.strAdapter(items.map { f -> val t = f.readText().lines(); (t.firstOrNull()?.ifBlank { "New Note" } ?: "New Note") + "\n" + t.drop(1).joinToString(" ").take(40) })
            list.setOnItemClickListener { _, _, i, _ -> sel = items[i]; loading = true; ed.setText(items[i].readText()); loading = false }
            list.setOnItemLongClickListener { _, _, i, _ -> if (sel == items[i]) { sel = null; clear() }; items[i].delete(); reload(); true }
        }
        ed.addTextChangedListener(watch { s ->
            if (!loading && !s.isNullOrEmpty()) { val f = sel ?: File(dir, "note-${System.currentTimeMillis()}.txt").also { sel = it }; f.writeText(s.toString()); reload() }
        })
        q.addTextChangedListener(watch { reload() })
        val top = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dpi(8), ctx.dpi(8), ctx.dpi(8), ctx.dpi(6)) }
        top.addView(q, LinearLayout.LayoutParams(0, -2, 1f)); top.addView(ctx.chip("+") { sel = null; clear(); ed.requestFocus() })
        val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.side) }
        left.addView(top); left.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        val root = LinearLayout(ctx)
        root.addView(left, LinearLayout.LayoutParams(ctx.dpi(210), -1)); root.addView(ed, LinearLayout.LayoutParams(0, -1, 1f))
        reload(); return root
    }

    private fun editor(f: File) = EditText(ctx).apply {
        setTextColor(Theme.fg); gravity = Gravity.TOP; background = null; setPadding(ctx.dpi(16), ctx.dpi(12), ctx.dpi(16), ctx.dpi(12))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        setText(if (f.exists()) f.readText() else "")
        addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { f.writeText(s.toString()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    private fun files(): View {
        var cur = filesStart ?: home; filesStart = null
        val list = ListView(ctx); val path = ctx.tv("", 13f)
        fun show() {
            path.text = cur.relativeTo(home).path.ifEmpty { acct }
            val items = (cur.listFiles() ?: emptyArray()).filter { !it.name.startsWith(".") }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            list.adapter = ctx.strAdapter(items.map { it.name + if (it.isDirectory) "/" else "" })
            list.setOnItemClickListener { _, _, i, _ ->
                val f = items[i]
                if (f.isDirectory) { cur = f; show() } else openPath(f)
            }
            list.setOnItemLongClickListener { _, _, i, _ ->
                val f = items[i]
                ctx.popMenu(null, f.name, listOf(
                    "Rename" to { ctx.prompt("Rename", f.name) { n -> if (n.isNotBlank()) { f.renameTo(File(f.parentFile, n.replace("/", ""))); show() } } },
                    "Move to Trash" to { trashFile(f); show() },
                    "Get Info" to { ctx.popMenu(null, "Info", emptyList(), f.name + "\n" + (if (f.isDirectory) "Folder" else "${f.length()} bytes") + "\nModified " + java.util.Date(f.lastModified())) }))
                true
            }
        }
        val side = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.side); setPadding(ctx.dpi(8), ctx.dpi(10), ctx.dpi(8), ctx.dpi(10)) }
        for (n in listOf(acct, "Desktop", "Documents", "Downloads", "Projects", "Trash"))
            side.addView(ctx.chip(n) { if (n == "Trash") launch("Trash") else { cur = if (n == acct) home else File(home, n); show() } }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ctx.dpi(6) })
        val top = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dpi(8), ctx.dpi(6), ctx.dpi(8), ctx.dpi(6)) }
        top.addView(ctx.chip("Back") { if (cur != home) { cur = cur.parentFile!!; show() } })
        top.addView(path, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ctx.dpi(10) })
        top.addView(ctx.chip("New File") { File(cur, "Untitled ${System.currentTimeMillis() % 10000}.txt").writeText(""); show() })
        top.addView(ctx.chip("New Folder") { ctx.prompt("New Folder", "") { n -> if (n.isNotBlank()) { File(cur, n.replace("/", "")).mkdirs(); show() } } })
        val main = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        main.addView(top); main.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        val root = LinearLayout(ctx)
        root.addView(side, LinearLayout.LayoutParams(ctx.dpi(130), -1)); root.addView(main, LinearLayout.LayoutParams(0, -1, 1f))
        show(); return root
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web(): View {
        val wv = WebView(ctx)
        wv.settings.javaScriptEnabled = true; wv.settings.domStorageEnabled = true
        val url = EditText(ctx).apply {
            setTextColor(Theme.fg); isSingleLine = true; textSize = 13f; imeOptions = EditorInfo.IME_ACTION_GO
            inputType = InputType.TYPE_TEXT_VARIATION_URI; background = ctx.round(0x22888888, 10); setPadding(ctx.dpi(12), ctx.dpi(6), ctx.dpi(12), ctx.dpi(6))
        }
        fun go(s: String) = wv.loadUrl(
            if (s.contains(".") && !s.contains(" ")) (if (s.startsWith("http")) s else "https://$s")
            else "https://lite.duckduckgo.com/lite/?q=" + Uri.encode(s))
        wv.webViewClient = object : WebViewClient() { override fun onPageFinished(v: WebView?, u: String?) { url.setText(u) } }
        wv.setDownloadListener { u, _, cd, mime, _ ->
            val r = DownloadManager.Request(Uri.parse(u)).setMimeType(mime)
                .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(u, cd, mime))
            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
            Notifs.post("Web", "Download started: " + URLUtil.guessFileName(u, cd, mime))
        }
        url.setOnEditorActionListener { _, _, _ -> go(url.text.toString().trim()); true }
        val bar = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Theme.side); setPadding(ctx.dpi(8), ctx.dpi(6), ctx.dpi(8), ctx.dpi(6)) }
        bar.addView(ctx.chip("<") { if (wv.canGoBack()) wv.goBack() }); bar.addView(ctx.chip(">") { if (wv.canGoForward()) wv.goForward() })
        bar.addView(url, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ctx.dpi(8) })
        bar.addView(ctx.chip("★") { val f = (prefs.getString("favs", "") ?: "").split("\n").filter { it.isNotBlank() }.toMutableList(); if (url.text.toString() !in f) f.add(url.text.toString()); prefs.edit().putString("favs", f.joinToString("\n")).apply(); Notifs.post("Web", "Added to Favorites") })
        bar.addView(ctx.chip("Fav") { val f = (prefs.getString("favs", "") ?: "").split("\n").filter { it.isNotBlank() }; if (f.isNotEmpty()) ctx.popMenu(null, "Favorites", f.map { x -> x to { go(x) } }) })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(bar); col.addView(wv, LinearLayout.LayoutParams(-1, 0, 1f))
        go(webStart ?: "lite.duckduckgo.com"); webStart = null; return col
    }

    private fun settings(): View {
        val page = FrameLayout(ctx)
        val sideCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(10), ctx.dpi(10), ctx.dpi(10), ctx.dpi(10)) }
        val names = listOf("General", "Appearance", "Home Screen", "Wallpaper", "Displays", "Multitasking", "Weather", "Dock", "Input", "Keyboard", "Sound", "Notifications", "Battery", "Users & Groups", "Storage", "Software Update", "About")
        var cur = "General"
        var show: () -> Unit = {}
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fun pageOf(n: String): View {
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(18), ctx.dpi(14), ctx.dpi(18), ctx.dpi(18)) }
            fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(8) })
            col.addView(ctx.tv(n, 22f).apply { typeface = Theme.bold })
            when (n) {
                "General" -> {
                    add(ctx.row("Name", prefs.getString("name", "Not set")))
                    add(ctx.row("Account", "$acct  ·  /Users/$acct"))
                    add(ctx.row("mintUI", "${Release.VERSION}  ·  ${Release.NAME} (${Release.LINE})"))
                    add(ctx.row("Setup Assistant", "Walk through setup again", ctx.chip("Run") { prefs.edit().putBoolean("setup", false).apply(); Theme.onSetup?.invoke() }))
                }
                "Appearance" -> {
                    val sel = if (prefs.getBoolean("auto", false)) 2 else if (Theme.dark) 1 else 0
                    add(ctx.row("Appearance", "Light, Dark or by time of day").also { it.addView(ctx.segmented(listOf("Light", "Dark", "Auto"), sel) { i ->
                        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                        Theme.dark = i == 1 || (i == 2 && (h >= 19 || h < 7))
                        prefs.edit().putBoolean("dark", Theme.dark).putBoolean("auto", i == 2).apply(); Theme.onChange?.invoke(); show() }) })
                    val dots = LinearLayout(ctx)
                    for ((_, c) in ACCENTS) dots.addView(View(ctx).apply { background = ctx.round(c, 14); alpha = if (Theme.accent == c) 1f else 0.45f
                        setOnClickListener { Theme.accent = c; prefs.edit().putInt("accent", c).apply(); show() } }, LinearLayout.LayoutParams(ctx.dpi(28), ctx.dpi(28)).apply { marginEnd = ctx.dpi(12) })
                    add(ctx.row("Accent color", ACCENTS.firstOrNull { it.second == Theme.accent }?.first ?: "Custom", dots))
                    add(ctx.sliderRow("Glass intensity", 100, ((Theme.glassAmt - 0.2f) / 1.4f * 100).toInt()) { p ->
                        Theme.glassAmt = 0.2f + p / 100f * 1.4f; prefs.edit().putFloat("glass", Theme.glassAmt).apply(); GlassHost.refresh() })
                    add(ctx.row("Dim wallpaper in Dark Mode", "Darkens the picture when Dark appearance is on", GSwitch(ctx, Theme.dimWp) { Theme.dimWp = it; prefs.edit().putBoolean("dimwp", it).apply(); Theme.onChange?.invoke() }))
                    add(ctx.row("Translucent windows", "Frosted window backgrounds", GSwitch(ctx, Theme.glassWin) { Theme.glassWin = it; prefs.edit().putBoolean("glasswin", it).apply(); Theme.onChange?.invoke() }))
                }
                "Wallpaper" -> {
                    val sel = prefs.getInt("wp", 0)
                    for (start in PALETTES.indices step 3) {
                        val r = LinearLayout(ctx)
                        for (i in start until minOf(start + 3, PALETTES.size)) {
                            val c = PALETTES[i].second
                            val ring = FrameLayout(ctx).apply { setPadding(ctx.dpi(3), ctx.dpi(3), ctx.dpi(3), ctx.dpi(3)); if (i == sel) background = ctx.round(Theme.accent, 13) }
                            ring.addView(View(ctx).apply {
                                background = if (i < 2) thumb(i) else GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c.first, c.second))
                                outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, ctx.dpi(10).toFloat()) } }
                                clipToOutline = true
                            }, FrameLayout.LayoutParams(-1, ctx.dpi(74)))
                            val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setOnClickListener { onWallpaper(i); show() } }
                            cell.addView(ring); cell.addView(ctx.tv(PALETTES[i].first, 11f).apply { setPadding(ctx.dpi(4), ctx.dpi(2), 0, 0) })
                            r.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(4), ctx.dpi(6), ctx.dpi(4), ctx.dpi(6)) })
                        }
                        col.addView(r)
                    }
                    add(ctx.row("Custom wallpaper", "Choose a picture from this device", ctx.chip("Choose…") { Theme.onPickWp?.invoke() }))
                }
                "Displays" -> {
                    val m = ctx.resources.displayMetrics
                    @Suppress("DEPRECATION") val hz = ((ctx as? android.app.Activity)?.windowManager?.defaultDisplay?.refreshRate ?: 60f).toInt()
                    add(ctx.row("Resolution", "${m.widthPixels} x ${m.heightPixels}  ·  ${m.densityDpi} dpi  ·  $hz Hz"))
                    add(ctx.sliderRow("Brightness", 100, 80) { p -> (ctx as? android.app.Activity)?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = maxOf(0.03f, p / 100f); w.attributes = lp } })
                    add(ctx.row("Reduce motion", "Skip window and panel animations", GSwitch(ctx, Theme.reduce) { Theme.reduce = it; prefs.edit().putBoolean("reduce", it).apply() }))
                    add(ctx.row("Keep screen on", "Stop the display from sleeping", GSwitch(ctx, prefs.getBoolean("keepon", false)) { on ->
                        prefs.edit().putBoolean("keepon", on).apply()
                        (ctx as? android.app.Activity)?.window?.let { if (on) it.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else it.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }))
                }
                "Multitasking" -> {
                    add(ctx.row("mintUI apps", "How apps open").also { it.addView(ctx.segmented(listOf("Full Screen", "Windows"), Theme.mt) { i ->
                        Theme.mt = i; prefs.edit().putInt("mt", i).apply(); Theme.onWins?.invoke(); show() }) })
                    add(ctx.row("Other apps in windows", "Opens Android apps as floating windows. Needs freeform windows on this device.",
                        GSwitch(ctx, Theme.extWin) { Theme.extWin = it; prefs.edit().putBoolean("extwin", it).apply() }))
                    val ff = ctx.packageManager.hasSystemFeature("android.software.freeform_window_management")
                    add(ctx.row("Freeform support", if (ff) "Available on this device" else "Not enabled: turn on Developer options › Enable freeform windows, then restart",
                        ctx.chip("Developer options") { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }))
                    add(ctx.row("Tip", "Long-press any app icon and choose Open in Window to try it once."))
                }
                "Weather" -> {
                    add(ctx.row("Location", prefs.getString("wcity", "Prague") ?: "Prague", ctx.chip("Change") {
                        ctx.popMenu(null, "Choose a city", CITIES.map { c -> c.first to { prefs.edit().putString("wcity", c.first).putFloat("wlat", c.second).putFloat("wlon", c.third).apply(); Theme.onWeather?.invoke(); show() } }) }))
                    add(ctx.row("Weather app", "Tap the weather widget or open Weather from the app list. Cities are set above."))
                }
                "Home Screen" -> add(ctx.homeSettings(prefs, { Theme.onHome?.invoke() }) { show() })
                "Dock" -> {
                    add(ctx.sliderRow("Icon size", 36, prefs.getInt("dock", 56) - 36) { p -> prefs.edit().putInt("dock", 36 + p).apply(); Theme.onDock?.invoke() })
                    add(ctx.row("Navigation", "System gestures or on-screen buttons").also { it.addView(ctx.segmented(listOf("Gestures", "3 buttons"), if (prefs.getBoolean("nav3", false)) 1 else 0) { i ->
                        prefs.edit().putBoolean("nav3", i == 1).apply(); Theme.onNav?.invoke(); show() }) })
                }
                "Input" -> add(ctx.row("Shortcuts", "Cmd/Win + Space  Spotlight\nCmd + Tab  App Switcher\nCmd + W  Close window\nCmd + M  Minimize\nCmd + H  Home\nCmd + L  Lock screen\nCmd + N  Notes\nCmd + S  Screenshot\nDrag a title bar to a screen edge to snap"))
                "Keyboard" -> {
                    val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    val mine = imm.inputMethodList.firstOrNull { it.loadLabel(ctx.packageManager).toString().contains("mint", true) }
                    val on = mine != null && imm.enabledInputMethodList.any { it.id == mine.id }
                    add(ctx.row("mintUI Keyboard", if (mine == null) "Not installed" else if (on) "Installed  ·  Enabled" else "Installed  ·  Not enabled"))
                    add(ctx.row("Enable keyboard", "Turn it on in Android input settings", ctx.chip("Open") { ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }))
                    add(ctx.row("Switch keyboard", "Pick the active keyboard", ctx.chip("Choose") { imm.showInputMethodPicker() }))
                    add(ctx.row("About", "The iPadOS-style on-screen keyboard from the mintUI ecosystem."))
                }
                "Sound" -> add(ctx.sliderRow("Output volume", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), am.getStreamVolume(AudioManager.STREAM_MUSIC)) { p -> am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0) })
                "Notifications" -> {
                    add(ctx.row("Do Not Disturb", "Silence banners", GSwitch(ctx, Notifs.dnd) { Notifs.dnd = it; prefs.edit().putBoolean("dnd", it).apply() }))
                    add(ctx.row("Notification Center", "${Notifs.items.size} notifications", ctx.chip("Clear all") { Notifs.items.clear(); show() }))
                    val en = (Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: "").contains(ctx.packageName)
                    add(ctx.row("Android notifications", if (en) "Mirroring is on" else "Show notifications from your apps here",
                        ctx.chip(if (en) "Manage" else "Allow") { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }))
                }
                "Battery" -> {
                    val b = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val lvl = b?.getIntExtra("level", -1) ?: -1; val scale = b?.getIntExtra("scale", 100) ?: 100
                    val pct = if (lvl < 0) 0 else lvl * 100 / maxOf(1, scale); val st = b?.getIntExtra("status", 0) ?: 0
                    add(ctx.row("Battery level", "$pct%  ·  " + (if (st == 2) "Charging" else if (st == 5) "Full" else "On battery"),
                        BatteryView(ctx).apply { level = pct; charging = st == 2; tone = Theme.fg }))
                    val health = when (b?.getIntExtra("health", 0)) { 2 -> "Good"; 3 -> "Overheat"; 4 -> "Dead"; 5 -> "Over voltage"; 7 -> "Cold"; else -> "Unknown" }
                    val pl = b?.getIntExtra("plugged", 0) ?: 0
                    add(ctx.row("Health", health))
                    add(ctx.row("Temperature", "${(b?.getIntExtra("temperature", 0) ?: 0) / 10.0} °C"))
                    add(ctx.row("Voltage", "${b?.getIntExtra("voltage", 0) ?: 0} mV"))
                    add(ctx.row("Power source", if ((pl and 4) != 0) "Wireless" else if ((pl and 2) != 0) "USB" else if ((pl and 1) != 0) "AC adapter" else "Battery"))
                }
                "Users & Groups" -> {
                    add(ctx.row("Name", prefs.getString("name", "Not set")))
                    add(ctx.row("Account", acct)); add(ctx.row("Home folder", "/Users/$acct"))
                }
                "Storage" -> {
                    val st = StatFs(ctx.filesDir.path); val total = st.totalBytes; val free = st.availableBytes
                    add(ctx.row("Storage", "${free / 1073741824} GB free of ${total / 1073741824} GB"))
                    val bar = LinearLayout(ctx).apply { background = ctx.round(0x33888888, 6) }
                    bar.addView(View(ctx).apply { background = ctx.round(Theme.accent, 6) }, LinearLayout.LayoutParams(0, ctx.dpi(12), (total - free).toFloat()))
                    bar.addView(View(ctx), LinearLayout.LayoutParams(0, ctx.dpi(12), free.toFloat())); add(bar)
                }
                "Software Update" -> add(ctx.softwareUpdatePage { show() })
                else -> {
                    col.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_launcher) }, LinearLayout.LayoutParams(ctx.dpi(84), ctx.dpi(84)).apply { topMargin = ctx.dpi(8) })
                    add(ctx.tv("mintUI for Android", 20f).apply { typeface = Theme.bold })
                    add(ctx.row("Version", "${Release.VERSION}  ·  ${Release.NAME}")); add(ctx.row("Release line", Release.LINE))
                    add(ctx.row("Typeface", "Inter (SIL Open Font License)"))
                    add(ctx.row("Device", "${Build.MANUFACTURER} ${Build.MODEL}  ·  Android ${Build.VERSION.RELEASE}"))
                }
            }
            return col
        }
        show = {
            sideCol.removeAllViews(); (sideCol.parent as? View)?.setBackgroundColor(Theme.side)
            for (n in names) sideCol.addView(ctx.tv(n, 14f, if (n == cur) Color.WHITE else Theme.fg).apply {
                setPadding(ctx.dpi(12), ctx.dpi(9), ctx.dpi(12), ctx.dpi(9)); if (n == cur) background = ctx.round(Theme.accent, 8)
                setOnClickListener { cur = n; show() } }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ctx.dpi(2) })
            page.removeAllViews(); page.addView(ScrollView(ctx).apply { addView(pageOf(cur)) })
        }
        val root = LinearLayout(ctx)
        root.addView(ScrollView(ctx).apply { addView(sideCol); setBackgroundColor(Theme.side) }, LinearLayout.LayoutParams(ctx.dpi(170), -1))
        root.addView(page, LinearLayout.LayoutParams(0, -1, 1f))
        show(); return root
    }

    private fun monitor(): View {
        val t = ctx.tv("", 14f).apply { typeface = Typeface.MONOSPACE; setPadding(ctx.dpi(20), ctx.dpi(16), ctx.dpi(20), ctx.dpi(16)) }
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val r = object : Runnable {
            override fun run() {
                if (!t.isAttachedToWindow) return
                val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi); val st = StatFs(ctx.filesDir.path)
                t.text = "Memory   ${(mi.totalMem - mi.availMem) / 1048576} / ${mi.totalMem / 1048576} MB\n" +
                    "Storage  ${st.availableBytes / 1048576} MB free\nUptime   ${SystemClock.elapsedRealtime() / 60000} min\n" +
                    "Device   ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid  ${Build.VERSION.RELEASE}"
                t.postDelayed(this, 2000)
            }
        }
        t.post(r); return t
    }
}


object GlassHost {
    var src: (() -> Bitmap?)? = null
    var overlay: FrameLayout? = null
    private val views = java.util.Collections.newSetFromMap(java.util.WeakHashMap<View, Boolean>())
    fun add(v: View) { views.add(v) }
    fun refresh() { views.forEach { it.invalidate() } }
}

class Glass(private val v: View, private val r: Float, private val tint: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sat = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.6f) })
    override fun draw(c: Canvas) {
        val b = RectF(bounds); val bm = GlassHost.src?.invoke(); val d = v.resources.displayMetrics.density
        c.save(); val path = Path(); path.addRoundRect(b, r, r, Path.Direction.CW); c.clipPath(path)
        if (bm != null) {
            val l = IntArray(2); v.getLocationInWindow(l); val root = v.rootView
            p.colorFilter = sat
            c.drawBitmap(bm, null, RectF(-l[0].toFloat(), -l[1].toFloat(), root.width - l[0].toFloat(), root.height - l[1].toFloat()), p)
            p.colorFilter = null
        }
        val a = (((tint ushr 24) * Theme.glassAmt).toInt()).coerceIn(0, 255)
        c.drawColor((a shl 24) or (tint and 0xFFFFFF))
        c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = 0x33FFFFFF
        c.drawRoundRect(b, r, r, p); p.style = Paint.Style.FILL
    }
    override fun getOutline(o: Outline) { o.setRoundRect(bounds, r) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

fun View.glass(r: Int, tint: Int) { background = Glass(this, r * resources.displayMetrics.density, tint); GlassHost.add(this) }
fun View.frost(c: Int = Theme.side) = glass(0, (c and 0xFFFFFF) or 0xCC000000.toInt())

fun View.fadeIn() {
    animate().cancel(); alpha = 0f; scaleX = 0.96f; scaleY = 0.96f; translationY = -8f * resources.displayMetrics.density; visibility = View.VISIBLE
    animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setInterpolator(android.view.animation.OvershootInterpolator(1.1f)).setDuration(if (Theme.reduce) 0L else 200L).start()
}
fun View.fadeOut() {
    if (visibility != View.VISIBLE) return
    animate().cancel(); animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(if (Theme.reduce) 0L else 150L).withEndAction { visibility = View.GONE }.start()
}
fun bounce(v: View) {
    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    v.animate().cancel(); v.animate().scaleX(1.18f).scaleY(1.18f).setDuration(if (Theme.reduce) 0L else 90L).withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(if (Theme.reduce) 0L else 140L).start() }.start()
}
