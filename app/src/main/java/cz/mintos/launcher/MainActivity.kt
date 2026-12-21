package cz.mintos.launcher

import android.os.Build
import android.content.pm.PackageManager
import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.*
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.widget.*
import java.io.File

val PALETTES = listOf(
    "UI 5 alpha" to (0xFF0B5C52.toInt() to 0xFF10A58A.toInt()),
    "Vltava" to (0xFF54A0EC.toInt() to 0xFF1E7670.toInt()),
    "Mint Waves" to (0xFF7EB4F2.toInt() to 0xFF3FB8A0.toInt()),
    "Aurora" to (0xFF081428.toInt() to 0xFF16A085.toInt()),
    "Mint Dunes" to (0xFFE9806A.toInt() to 0xFF2E8B78.toInt()),
    "Mint" to (0xFF5DD6B0.toInt() to 0xFF3CC9A0.toInt()),
    "Teal" to (0xFF0F7F85.toInt() to 0xFF0B6A70.toInt()),
    "Graphite" to (0xFF3A3D42.toInt() to 0xFF55585E.toInt()),
    "Midnight" to (0xFF0B0B1E.toInt() to 0xFF171735.toInt()),
    "Sand" to (0xFFE8D7B5.toInt() to 0xFFD9C49C.toInt())
)

class HItem(val name: String, val icon: Drawable?, val click: () -> Unit, val hold: (() -> Unit)?)

class Waves(c: Context) : View(c) {
    var c1 = 0; var c2 = 0; var img: Bitmap? = null; var blur: Bitmap? = null; var dim = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    fun paintTo(cv: Canvas, w: Float, h: Float) {
        val b = img
        if (b != null) {
            val s = maxOf(w / b.width, h / b.height); val dw = b.width * s; val dh = b.height * s
            cv.drawBitmap(b, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), p); if (dim > 0f) cv.drawColor(Color.argb((dim * 255).toInt(), 0, 0, 0)); return
        }
        p.shader = LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p); p.shader = null
        for (i in 0 until 4) {
            p.color = Color.argb(40 + i * 15, 255, 255, 255)
            val path = Path(); path.moveTo(0f, h)
            var x = 0f; val st = w / 160f
            while (x <= w + st) {
                path.lineTo(x, h * (0.45f + 0.12f * i) + h * 0.03f * Math.sin(x / w * 2 * Math.PI * (1.0 + i * 0.3) + i).toFloat()); x += st
            }
            path.lineTo(w, h); path.close(); cv.drawPath(path, p)
        }
    }
    fun rebuildBlur() {
        val w = 160; val h = 90
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); paintTo(Canvas(bm), w.toFloat(), h.toFloat())
        val px = IntArray(w * h); bm.getPixels(px, 0, w, 0, 0, w, h)
        repeat(4) { boxBlur(px, w, h, 5) }
        bm.setPixels(px, 0, w, 0, 0, w, h); blur = bm
    }
    override fun onDraw(cv: Canvas) = paintTo(cv, width.toFloat(), height.toFloat())
}

class GridIcon : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    override fun draw(c: Canvas) {
        val b = bounds; val s = b.width() / 6f
        for (r in 0..2) for (q in 0..2) c.drawCircle(b.left + s * (1.5f + q * 1.5f), b.top + s * (1.5f + r * 1.5f), s * 0.45f, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("mintde", MODE_PRIVATE) }
    private lateinit var wave: Waves
    private lateinit var pad: FrameLayout
    private lateinit var grid: GridView
    private lateinit var search: EditText
    private lateinit var dock: LinearLayout
    private lateinit var cc: LinearLayout
    private lateinit var battery: TextView
    private lateinit var menuTitle: TextView
    private lateinit var suite: Suite
    private lateinit var nc: LinearLayout
    private lateinit var wp: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var backdrop: Backdrop
    private lateinit var islandBars: MusicBars
    private lateinit var musicPill: LinearLayout
    private lateinit var musicPillBars: MusicBars
    private lateinit var musicPillText: TextView
    private lateinit var switcher: FrameLayout
    private var gx = 0f
    private var gy = 0f
    private var gActive = false
    private lateinit var rootLayout: FrameLayout
    private lateinit var desk: LinearLayout
    private lateinit var spot: FrameLayout
    private lateinit var spotIn: EditText
    private lateinit var spotList: LinearLayout
    private lateinit var hud: LinearLayout
    private lateinit var greet: TextView
    private val dots = HashMap<String, View>()
    private var magOn = false
    private lateinit var homeScroll: HorizontalScrollView
    private var homeStartX = 0
    private var homeStartPage = 0
    private lateinit var homePages: LinearLayout
    private lateinit var pageDots: LinearLayout
    private lateinit var searchPill: TextView
    private lateinit var wCity: TextView
    private lateinit var wTemp: TextView
    private lateinit var wDesc: TextView
    private lateinit var wRange: TextView
    private var curPage = 0
    private var dockHidden = false
    private var extCount = 0
    private val rehide = Runnable { if (dockHidden) dock.fadeOut() }
    private lateinit var batView: BatteryView
    private lateinit var island: LinearLayout
    private lateinit var islandIcon: ImageView
    private lateinit var islandText: TextView
    private lateinit var islandMeter: MeterBar
    private lateinit var islandCard: LinearLayout
    private lateinit var islandScrim: FrameLayout
    private var islandTransient: NotifEntry? = null
    private lateinit var hudText: TextView
    private lateinit var hudBar: ProgressBar
    private lateinit var lock: FrameLayout
    private val hideHud = Runnable { hud.fadeOut() }
    private lateinit var banner: LinearLayout
    private lateinit var wpChip: TextView
    private var iconSize = 50
    private var all: List<ResolveInfo> = emptyList()
    private var shown: List<ResolveInfo> = emptyList()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun go(i: Intent, windowed: Boolean = Theme.extWin) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (windowed && i.component?.packageName != packageName) {
                val dm = resources.displayMetrics; val w = (dm.widthPixels * 0.62f).toInt(); val h = (dm.heightPixels * 0.72f).toInt()
                val x = dp(60) + (extCount % 5) * dp(40); val y = dp(50) + (extCount % 5) * dp(40); extCount++
                val b = ActivityOptions.makeBasic().setLaunchBounds(Rect(x, y, x + w, y + h)).toBundle() ?: Bundle()
                b.putInt("android.activity.windowingMode", 5)
                startActivity(i, b)
            } else startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "Can't open that", Toast.LENGTH_SHORT).show()
        }
    }

    private fun label(t: String, sp: Float, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(Color.WHITE)
        typeface = if (bold) Theme.bold else Theme.reg
    }

    private fun clock(fmt: String, sp: Float) = TextClock(this).apply {
        format12Hour = fmt; format24Hour = fmt; textSize = sp; setTextColor(Color.WHITE); typeface = Theme.reg
        // Shrink to fit the card on narrow phones instead of wrapping the digits onto a second line.
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            val max = sp.toInt(); val min = (sp * 0.6f).toInt().coerceAtLeast(8).coerceAtMost(max - 1)   // min must stay below max
            maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(min, max, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
    }

    private fun menuBtn(t: String, click: () -> Unit) = label(t, 13f).apply {
        setPadding(dp(14), dp(6), dp(14), dp(6)); setOnClickListener { click() }
    }

    private fun chip(t: String, click: () -> Unit) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(dp(10), dp(12), dp(10), dp(12)); background = rounded(0x33FFFFFF, 12); setOnClickListener { click() }
    }

    private fun row(vararg v: View) = LinearLayout(this).apply {
        v.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }
    }

    private fun watcher(f: (String) -> Unit) = object : TextWatcher {
        override fun afterTextChanged(s: Editable?) { f(s.toString()) }
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    }

    private var wpIndex = 0
    private fun loadWp(id: Int): Bitmap? = try { BitmapFactory.decodeResource(resources, id) } catch (e: Throwable) { null }
    private fun loadCustom(): Bitmap? = try {
        val f = File(filesDir, "wallpaper.img"); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        var s = 1; while (o.outWidth / s > 2600) s *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    } catch (e: Throwable) { null }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        AppAccess.onResult?.invoke()
    }

    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        super.onActivityResult(rc, res, data)
        val uri = data?.data
        if (rc == 77 && res == RESULT_OK && uri != null) {
            try { contentResolver.openInputStream(uri)?.use { i -> File(filesDir, "wallpaper.img").outputStream().use { o -> i.copyTo(o) } }; applyPalette(99) }
            catch (e: Throwable) { Toast.makeText(this, "Couldn't load that image", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun applyPalette(n: Int) {
        wpIndex = n
        val pal = PALETTES[if (n >= PALETTES.size) 0 else n]
        wave.c1 = pal.second.first; wave.c2 = pal.second.second
        wave.img = when (n) { 0 -> loadWp(R.drawable.wp_alpha); 1 -> loadWp(R.drawable.wp_vltava); 2 -> loadWp(if (Theme.dark) R.drawable.wp_dark else R.drawable.wp_light); 99 -> loadCustom(); else -> null }
        wave.dim = if (Theme.dark && Theme.dimWp) 0.32f else 0f
        wave.rebuildBlur(); wave.invalidate(); GlassHost.refresh(); if (::backdrop.isInitialized) backdrop.schedule(0)
        wpChip.text = "Wallpaper: " + pal.first
        prefs.edit().putInt("wp", n).apply()
    }

    override fun onCreate(st: Bundle?) {
        super.onCreate(st)
        val oldH = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, ex ->
            try { File(filesDir, "crash.log").writeText(java.util.Date().toString() + "\n" + android.util.Log.getStackTraceString(ex)) } catch (_: Throwable) {}
            oldH?.uncaughtException(t, ex)
        }
        File(filesDir, "crash.log").takeIf { it.exists() }?.let { Notifs.logOnly("Last crash:\n" + it.readText().take(900)); it.delete() }
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val tablet = resources.configuration.smallestScreenWidthDp >= 600
        iconSize = if (tablet) 56 else 46
        Theme.dark = prefs.getBoolean("dark", false); Theme.accent = prefs.getInt("accent", Theme.accent); Theme.reduce = prefs.getBoolean("reduce", false); Theme.glassAmt = prefs.getFloat("glass", 1f); Theme.glassWin = prefs.getBoolean("glasswin", false); Theme.mt = prefs.getInt("mt", 0); Theme.extWin = prefs.getBoolean("extwin", false); Theme.dimWp = prefs.getBoolean("dimwp", true); Notifs.dnd = prefs.getBoolean("dnd", false)
        Theme.iconShape = prefs.getInt("iconShape", 0)
        UISounds.init(this); UISounds.enabled = prefs.getBoolean("uisounds", false)
        iconSize = prefs.getInt("dock", iconSize)
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        if (prefs.getBoolean("keepon", false)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Theme.reg = Typeface.createFromAsset(assets, "fonts/Inter-Regular.ttf"); Theme.bold = Typeface.createFromAsset(assets, "fonts/Inter-SemiBold.ttf")
        val root = FrameLayout(this); rootLayout = root; GlassHost.overlay = root

        wave = Waves(this)
        Theme.onChange = { applyPalette(wpIndex); suite.restyleAll() }; Theme.onWeather = { if (::wCity.isInitialized) loadWeather() }
        Theme.onWins = { updateDots(); updateDock(); if (::backdrop.isInitialized) backdrop.touch() }; Theme.onPickWp = { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 77) }; Theme.onShot = { screenshot() }; Theme.onLock = { lockScreen() }; Theme.onSpot = { openSpot() }
        Theme.onDock = { iconSize = prefs.getInt("dock", 56); refreshDock(); refreshDesktop() }
        Theme.onHome = { IconStyle.clear(); refreshHome(); refreshDock() }
        Theme.onSetup = { showSetup(this, rootLayout, prefs, suite) }
        wave.setOnClickListener { cc.fadeOut(); nc.fadeOut() }
        wpChip = chip("") { applyPalette((prefs.getInt("wp", 0) + 1) % PALETTES.size) }
        // UI 5.0 put "UI 5 alpha" first in the wallpaper list, so shift saved choices to keep their pictures.
        if (!prefs.getBoolean("wp_v5", false)) {
            val oldChoice = prefs.getInt("wp", -1)
            val ed = prefs.edit().putBoolean("wp_v5", true)
            if (oldChoice in 0..98) ed.putInt("wp", oldChoice + 1)
            ed.apply()
        }
        applyPalette(prefs.getInt("wp", 0).let { if (it == 99) it else it.coerceIn(0, PALETTES.size - 1) })
        root.addView(wave)

        // Home screen: paged icon grid with widgets
        homeScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        homePages = LinearLayout(this)
        homeScroll.addView(homePages)
        homeScroll.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> false
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val pw = maxOf(1, homeScroll.width); val delta = homeScroll.scrollX - homeStartX
                    val target = (homeStartPage + (if (delta > pw * 0.12f) 1 else if (delta < -pw * 0.12f) -1 else 0)).coerceIn(0, maxOf(0, homePages.childCount - 1))
                    homeScroll.onTouchEvent(e) // the scroll view ends its drag; the snap below wins over any fling
                    homeScroll.smoothScrollTo(target * pw, 0)
                    true
                }
                else -> false
            }
        }
        root.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))
        pageDots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        root.addView(pageDots, FrameLayout.LayoutParams(-2, dp(14), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(164) })
        homeScroll.viewTreeObserver.addOnScrollChangedListener { val p = Math.round(homeScroll.scrollX / maxOf(1, homeScroll.width).toFloat()); if (p != curPage) { curPage = p; paintPageDots() } }
        homeScroll.viewTreeObserver.addOnScrollChangedListener { if (::backdrop.isInitialized) backdrop.touch() }
        searchPill = label("Search", 13f).apply { gravity = Gravity.CENTER; setPadding(dp(26), dp(7), dp(26), dp(7)); glass(18, 0x44000000); setOnClickListener { openSpot() } }
        root.addView(searchPill, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(128) })
        val winLayer = FrameLayout(this); root.addView(winLayer)
        // The glass shows the wallpaper, the home screen and the windows behind it, blurred.
        backdrop = Backdrop(frame = { root }, sources = { listOf(wave, homePages, winLayer) })
        backdrop.onUpdated = { GlassHost.refresh() }
        GlassHost.backdrop = backdrop
        root.post { backdrop.schedule(0) }
        menuTitle = label("", 13f, true)
        suite = Suite(this, winLayer, prefs, { applyPalette(it) }, { menuTitle.text = it })

        // Top bar, UI 5.0: glass pills. Date and time on the left, a Dynamic-Island-style pill in the middle, status on the right.
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), 0, dp(14), 0) }
        battery = label("", 13f, true); batView = BatteryView(this)
        val leftPill = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(6), dp(14), dp(6)); glass(18, 0x66000000); setOnClickListener { toggleNc() } }
        leftPill.addView(clock("HH:mm", 13f).apply { typeface = Theme.bold }); leftPill.addView(clock("EEE d MMM", 13f).apply { setPadding(dp(10), 0, 0, 0) })
        val rightPill = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(6), dp(14), dp(6)); glass(18, 0x66000000); setOnClickListener { toggleCc() } }
        rightPill.addView(battery); rightPill.addView(batView, LinearLayout.LayoutParams(dp(28), dp(14)).apply { marginStart = dp(6) })
        bar.addView(FrameLayout(this).apply { addView(leftPill, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL)) }, LinearLayout.LayoutParams(0, -1, 1f))
        island = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(6), dp(16), dp(6)); glass(18, 0xDD000000.toInt()); visibility = View.GONE; setOnClickListener { islandTapped() } }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        islandIcon = ImageView(this).apply { setImageResource(R.drawable.logo_ui5) }
        islandText = label("", 13f, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = dp(300) }
        row.addView(islandIcon, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }); row.addView(islandText)
        islandBars = MusicBars(this).apply { set(false); visibility = View.GONE }
        row.addView(islandBars, 0, LinearLayout.LayoutParams(dp(20), dp(16)).apply { marginEnd = dp(8) })
        island.addView(row)
        islandMeter = MeterBar(this).apply { visibility = View.GONE }
        island.addView(islandMeter, LinearLayout.LayoutParams(-1, dp(3)).apply { topMargin = dp(5) })
        bar.addView(island, LinearLayout.LayoutParams(-2, -2))
        whiteText(island)
        bar.addView(FrameLayout(this).apply { addView(rightPill, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL)) }, LinearLayout.LayoutParams(0, -1, 1f))
        topBar = bar
        root.addView(bar, FrameLayout.LayoutParams(-1, dp(40), Gravity.TOP).apply { topMargin = dp(8) })
        // A music pill for full-screen apps, where the top bar is hidden. Tapping it opens Music.
        musicPillBars = MusicBars(this).apply { set(false) }
        musicPillText = label("", 12f, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = dp(260) }
        musicPill = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(6), dp(14), dp(6)); glass(18, 0xDD000000.toInt()); visibility = View.GONE; setOnClickListener { suite.launch("Music") } }
        musicPill.addView(musicPillBars, LinearLayout.LayoutParams(dp(18), dp(14)).apply { marginEnd = dp(8) }); musicPill.addView(musicPillText)
        root.addView(musicPill, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) })
        islandScrim = FrameLayout(this).apply { visibility = View.GONE; isClickable = true; setOnClickListener { hideIslandCard() } }
        root.addView(islandScrim, FrameLayout.LayoutParams(-1, -1))
        islandCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(14), dp(12), dp(14), dp(12)); glass(22, 0xDD101820.toInt()) }
        root.addView(islandCard, FrameLayout.LayoutParams(dp(340), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(56) })

        // Dock
        dock = LinearLayout(this).apply { gravity = Gravity.CENTER }
        refreshDock()
        root.addView(dock, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(24) })

        // Control Center
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        cc = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            setPadding(dp(14), dp(14), dp(14), dp(14)); glass(22, 0xAA10201C.toInt())
        }
        cc.addView(label("Control Center", 15f, true))
        cc.addView(row(chip("Wi-Fi") { go(Intent(Settings.ACTION_WIFI_SETTINGS)) }, chip("Bluetooth") { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }))
        cc.addView(row(chip("Display") { go(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }, chip("Sound") { go(Intent(Settings.ACTION_SOUND_SETTINGS)) }))
        cc.addView(label("Volume", 12f).apply { setPadding(dp(4), dp(10), 0, 0) })
        cc.addView(SeekBar(this).apply {
            max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC); progress = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        cc.addView(row(wpChip, chip("All settings") { go(Intent(Settings.ACTION_SETTINGS)) }))
        root.addView(cc, FrameLayout.LayoutParams(dp(300), -2, Gravity.TOP or Gravity.END).apply { topMargin = dp(40); marginEnd = dp(12) })
        nc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(12), dp(12), dp(12), dp(12)); glass(22, 0xAA1E2528.toInt()) }
        root.addView(nc, FrameLayout.LayoutParams(dp(340), -2, Gravity.TOP or Gravity.END).apply { topMargin = dp(40); marginEnd = dp(12) })
        wp = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(12), dp(12), dp(12), dp(12)); glass(22, 0x661E2528.toInt()) }
        root.addView(wp, FrameLayout.LayoutParams(dp(340), -2, Gravity.TOP or Gravity.END).apply { topMargin = dp(40); marginEnd = dp(12) })
        banner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(14), dp(10), dp(14), dp(10)); glass(16, 0xAA1E2528.toInt()) }
        root.addView(banner, FrameLayout.LayoutParams(dp(320), -2, Gravity.TOP or Gravity.END).apply { topMargin = dp(44); marginEnd = dp(16) })

        // Launchpad + search
        pad = FrameLayout(this).apply { glass(0, 0xCC0A1A16.toInt()); visibility = View.GONE }
        search = EditText(this).apply {
            hint = "Search apps"; setHintTextColor(0x99FFFFFF.toInt()); setTextColor(Color.WHITE); isSingleLine = true
            setPadding(dp(16), dp(10), dp(16), dp(10)); background = rounded(0x33FFFFFF, 20)
            addTextChangedListener(watcher { q -> filter(q) })
        }
        grid = GridView(this).apply {
            verticalSpacing = dp(14); selector = ColorDrawable(Color.TRANSPARENT); adapter = gridAdapter
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(48), dp(48), dp(48), dp(16)) }
        col.addView(search, LinearLayout.LayoutParams(minOf(dp(420), resources.displayMetrics.widthPixels - dp(96)), -2).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(16) })
        val sysRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        for (n in suite.catalog) sysRow.addView(tile(n.first, getDrawable(n.second), iconSize + 4, { closePad(); suite.launch(n.first) }, null))
        col.addView(HorizontalScrollView(this).apply { addView(sysRow); isHorizontalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        col.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        pad.addView(col, FrameLayout.LayoutParams(-1, -1))
        switcher = FrameLayout(this).apply { glass(0, 0x99000000.toInt()); visibility = View.GONE; setOnClickListener { fadeOut() } }
        root.addView(switcher, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { background = rounded(0xCCFFFFFF.toInt(), 3) }, FrameLayout.LayoutParams(dp(130), dp(5), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(8) })
        root.addView(pad)
        setContentView(root)
        Notifs.listener = { e -> showBanner(e); showIsland(e) }
        Notifs.onChanged = { if (nc.visibility == View.VISIBLE) fillNotif(this, nc, suite.latestNote()) }
        ensureNotificationListener()
        Notifs.onLive = { _ -> runOnUiThread { renderIsland() } }
        MusicPlayer.listen { updateMusic(); MediaNotify.update(applicationContext) }
        if (!prefs.getBoolean("setup", false)) showSetup(this, root, prefs, suite)
        spotIn = EditText(this).apply { hint = "Spotlight Search"; setHintTextColor(0x99FFFFFF.toInt()); setTextColor(Color.WHITE); textSize = 20f; isSingleLine = true; typeface = Theme.reg
            setPadding(dp(18), dp(14), dp(18), dp(14)); background = null; addTextChangedListener(watcher { runSpot(it) }) }
        spotList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val spotCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; glass(20, 0xAA101820.toInt()); addView(spotIn); addView(ScrollView(context).apply { addView(spotList) }, LinearLayout.LayoutParams(-1, minOf(dp(420), resources.displayMetrics.heightPixels - dp(260)))) }
        spot = FrameLayout(this).apply { glass(0, 0x66000000); visibility = View.GONE; setOnClickListener { fadeOut() } }
        spot.addView(spotCard, FrameLayout.LayoutParams(minOf(dp(560), resources.displayMetrics.widthPixels - dp(40)), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(110) })
        root.addView(spot, FrameLayout.LayoutParams(-1, -1))
        hudText = label("Volume", 13f, true); hudBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        hud = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(18), dp(12), dp(18), dp(12)); glass(18, 0xAA101820.toInt()); addView(hudText); addView(hudBar) }
        root.addView(hud, FrameLayout.LayoutParams(dp(240), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(44) })
        lock = FrameLayout(this).apply { glass(0, 0xCC050A14.toInt()); visibility = View.GONE; isClickable = true }
        val lc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        lc.addView(clock("EEEE, d MMMM", 20f)); lc.addView(clock("HH:mm", 110f)); lc.addView(label("Swipe up to unlock", 14f).apply { alpha = 0.7f; setPadding(0, dp(60), 0, 0) })
        lock.addView(lc, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); root.addView(lock, FrameLayout.LayoutParams(-1, -1))
        val boot = FrameLayout(this).apply { setBackgroundColor(0xFF06130F.toInt()) }
        boot.addView(ImageView(this).apply { setImageResource(R.drawable.ic_about) }, FrameLayout.LayoutParams(dp(120), dp(120), Gravity.CENTER).apply { bottomMargin = dp(40) })
        val bline = View(this).apply { setBackgroundColor(0xFF3EE0B0.toInt()); scaleX = 0f }
        boot.addView(bline, FrameLayout.LayoutParams(dp(160), dp(3), Gravity.CENTER).apply { topMargin = dp(110) })
        root.addView(boot, FrameLayout.LayoutParams(-1, -1))
        bline.post { bline.pivotX = 0f; bline.animate().scaleX(1f).setDuration(1100).start() }
        boot.postDelayed({ boot.animate().alpha(0f).setDuration(500).withEndAction { root.removeView(boot) }.start() }, 1300)
        val nav = LinearLayout(this).apply { glass(24, 0x99101820.toInt()); setPadding(dp(8), dp(6), dp(8), dp(6)); visibility = if (prefs.getBoolean("nav3", false)) View.VISIBLE else View.GONE }
        for ((k, f) in listOf<Pair<Int, () -> Unit>>(0 to { onBackPressed() }, 1 to { goHome() }, 2 to { showSwitcher() }))
            nav.addView(ImageView(this).apply { setImageDrawable(NavIcon(k)); setOnClickListener { f() } }, LinearLayout.LayoutParams(dp(54), dp(40)))
        root.addView(nav, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { leftMargin = dp(20); bottomMargin = dp(22) })
        Theme.onNav = { nav.visibility = if (prefs.getBoolean("nav3", false)) View.VISIBLE else View.GONE }
        immersive()
    }

    private val gridAdapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val ri = shown[i]
            return tile(ri.loadLabel(packageManager).toString(), IconStyle.render(this@MainActivity, ri.activityInfo.packageName + "/" + ri.activityInfo.name, ri.loadIcon(packageManager)), iconSize + 4, {
                closePad()
                go(Intent(Intent.ACTION_MAIN).setClassName(ri.activityInfo.packageName, ri.activityInfo.name))
            }, { appMenu(ri) })
        }
    }

    private fun tile(name: String?, icon: Drawable?, size: Int, click: () -> Unit, hold: (() -> Unit)?): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4)); setOnClickListener { UISounds.play("tap"); bounce(this); click() }
            if (hold != null) setOnLongClickListener { hold(); true }
        }
        col.addView(ImageView(this).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(dp(size), dp(size)))
        if (name != null) col.addView(label(name, 12f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; setShadowLayer(4f, 0f, 1f, 0x99000000.toInt()) })
        return col
    }

    private fun pins(): MutableList<String> {
        val s = prefs.getString("pins", null)
        if (s != null) return s.split(",").filter { it.isNotBlank() }.toMutableList()
        return listOf(
            Intent(Intent.ACTION_DIAL), Intent(Intent.ACTION_VIEW, Uri.parse("http://")),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE), Intent(Settings.ACTION_SETTINGS)
        ).mapNotNull { packageManager.resolveActivity(it, 0)?.activityInfo?.packageName }
            .filter { it != "android" }.distinct().toMutableList()
    }

    private fun savePins(p: List<String>) { prefs.edit().putString("pins", p.joinToString(",")).apply() }

    // Phones are narrow: shrink dock icons so the built-in apps and every pinned app still fit on one line.
    private fun dockIconSize(pinCount: Int): Int {
        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val tiles = 5 + pinCount                                        // Launchpad, Files, Web, Notes, Settings, then pins
        val groups = if (pinCount > 0) 2 else 1
        val overhead = 24f + groups * 20f + (if (pinCount > 0) 14f else 0f)   // screen margins, pill padding, divider
        val perTile = (widthDp - overhead) / tiles - 12f                // tile padding
        return minOf(iconSize, maxOf(30, perTile.toInt()))
    }

    // One floating glass pill. UI 5.0 puts the built-in apps and the pinned apps in one centred dock.
    private fun dockGroup() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(dp(10), dp(8), dp(10), dp(8)); glass(26, 0x59FFFFFF)
    }

    private fun refreshDock() {
        dock.removeAllViews()
        dots.clear()
        val p = pins()
        val size = dockIconSize(p.size)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(tile(null, getDrawable(R.drawable.ic_launchpad), size, { goHome(); homeScroll.smoothScrollTo(0, 0) }, null))
        row.addView(tile(null, getDrawable(R.drawable.ic_widgets), size, { toggleWidgets() }, null))
        val core = listOf("Files", "Web", "Notes", "Settings")
        for (n in suite.catalog.filter { it.first in core }) {
            val t = tile(null, getDrawable(n.second), size, { suite.launch(n.first) }, null)
            val dot = View(this).apply { background = rounded(0xCCFFFFFF.toInt(), 3); visibility = View.INVISIBLE }
            dots[n.first] = dot
            row.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(t, LinearLayout.LayoutParams(-2, -2)); addView(dot, LinearLayout.LayoutParams(dp(5), dp(5)).apply { topMargin = dp(1) }) }, LinearLayout.LayoutParams(-2, -2))
        }
        updateDots()
        val pinnedViews = ArrayList<View>()
        for (pkg in p) {
            val i = packageManager.getLaunchIntentForPackage(pkg) ?: continue
            val ic = try { IconStyle.render(this, pkg, packageManager.getApplicationIcon(pkg)) } catch (e: Exception) { continue }
            pinnedViews.add(tile(null, ic, size, { go(i) }, { p.remove(pkg); savePins(p); refreshDock() }))
        }
        if (pinnedViews.isNotEmpty()) {
            row.addView(View(this).apply { setBackgroundColor(0x55FFFFFF) }, LinearLayout.LayoutParams(dp(1), dp(36)).apply { setMargins(dp(8), 0, dp(8), 0) })
            for (v in pinnedViews) row.addView(v)
        }
        val pill = dockGroup()
        val availDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density - 44f).toInt()   // screen margins and pill padding
        val needDp = (5 + pinnedViews.size) * (size + 12) + (if (pinnedViews.isNotEmpty()) 17 else 0)
        if (needDp <= availDp) pill.addView(row) else {
            // Still too wide at the smallest icon size: the row scrolls sideways inside the pill.
            pill.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }, LinearLayout.LayoutParams(dp(availDp), -2))
        }
        dock.addView(pill)
    }

    private fun appMenu(ri: ResolveInfo) {
        val pkg = ri.activityInfo.packageName
        val p = pins(); val pinned = pkg in p
        popMenu(null, ri.loadLabel(packageManager).toString(), listOf(
            "Open in Window" to { go(Intent(Intent.ACTION_MAIN).setClassName(pkg, ri.activityInfo.name), true) },
            (if (pinned) "Remove from Dock" else "Add to Dock") to { if (pinned) p.remove(pkg) else p.add(pkg); savePins(p); refreshDock() },
            "App info" to { go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) },
            "Uninstall" to { go(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }))
    }

    private fun filter(q: String) {
        shown = all.filter { it.loadLabel(packageManager).toString().contains(q, true) }
        gridAdapter.notifyDataSetChanged()
    }

    private fun openPad() {
        cc.fadeOut()
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        all = packageManager.queryIntentActivities(q, 0).sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        grid.numColumns = maxOf(4, resources.displayMetrics.widthPixels / dp(120))
        shown = all; search.setText(""); gridAdapter.notifyDataSetChanged()
        pad.fadeIn()
        search.requestFocus()
    }

    private val hideBanner = Runnable { banner.fadeOut() }
    // Dynamic-Island-style pill: shows a new notification for a few seconds, then folds away.
    // ---- The island: a new notification for a few seconds, else the newest live activity (the music, a download, a timer)
    private val islandFold = Runnable { islandTransient = null; renderIsland() }
    private val islandTick = Runnable { renderIsland() }

    /** A new notification shows in the island for a few seconds. Tapping the island then opens its card with Open and Dismiss. */
    private fun showIsland(e: NotifEntry) {
        islandTransient = e
        renderIsland()
        island.removeCallbacks(islandFold)
        island.postDelayed(islandFold, 4500)
    }

    /** The island shows the new notification if one is up, else the newest live activity, and folds away when there is none. */
    private fun renderIsland() {
        if (!::island.isInitialized || !::islandCard.isInitialized || !::islandScrim.isInitialized || !::islandMeter.isInitialized) return
        val t = islandTransient
        val live = if (t == null) Notifs.live.values.lastOrNull() else null
        if (t != null) {
            islandText.text = (if (t.title.isNotEmpty()) t.title else t.app) + (if (t.message.isNotEmpty()) "  ·  ${t.message}" else "")
            islandBars.set(false)
            islandBars.visibility = View.GONE
            islandIcon.visibility = View.VISIBLE
            islandMeter.visibility = View.GONE
        } else if (live != null) {
            val playingNow = live.music && MusicPlayer.playing
            islandText.text = if (live.text.isNotEmpty()) "${live.title}  ·  ${live.text}" else live.title
            islandBars.set(playingNow)
            islandBars.visibility = if (playingNow) View.VISIBLE else View.GONE
            islandIcon.visibility = if (playingNow) View.GONE else View.VISIBLE
            val p = if (live.music) musicProgress() else live.progress
            islandMeter.fraction = p.coerceAtLeast(0f)
            islandMeter.visibility = if (p >= 0f) View.VISIBLE else View.GONE
        }
        island.removeCallbacks(islandTick)
        if (t == null && live == null) {
            hideIslandCard()
            if (island.visibility == View.VISIBLE) island.animate().alpha(0f).setDuration(250).withEndAction { island.visibility = View.GONE; island.alpha = 1f }.start()
            return
        }
        island.animate().cancel()
        if (island.visibility != View.VISIBLE) { island.visibility = View.VISIBLE; island.alpha = 0f }
        if (island.alpha < 1f) island.animate().alpha(1f).setDuration(200).start()
        if (live?.music == true && MusicPlayer.playing) island.postDelayed(islandTick, 1000)
        if (islandCard.visibility == View.VISIBLE) renderIslandCard(t, live)
    }

    /** The song's progress, from 0 to 1, or -1 when nothing plays. */
    private fun musicProgress(): Float {
        val d = MusicPlayer.duration()
        return if (d > 0) (MusicPlayer.positionMs.toFloat() / d).coerceIn(0f, 1f) else -1f
    }

    private fun clockText(ms: Int) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

    /** Tapping the island opens its card. With nothing up, the island opens the notification centre, as before. */
    private fun islandTapped() {
        if (islandTransient == null && Notifs.live.isEmpty()) { toggleNc(); return }
        if (islandCard.visibility == View.VISIBLE) { hideIslandCard(); return }
        val t = islandTransient
        renderIslandCard(t, if (t == null) Notifs.live.values.lastOrNull() else null)
        islandScrim.visibility = View.VISIBLE
        islandCard.fadeIn()
    }

    private fun hideIslandCard() {
        islandScrim.visibility = View.GONE
        if (islandCard.visibility == View.VISIBLE) islandCard.fadeOut()
    }

    /** The card for what the island shows: the music controls, Open and Dismiss for a notification, or Open for an activity. */
    private fun renderIslandCard(t: NotifEntry?, live: LiveInfo?) {
        islandCard.removeAllViews()
        if (t == null && live == null) return
        val music = live?.music == true
        val app = t?.app ?: live?.app.orEmpty()
        val title = if (t != null) (if (t.title.isNotEmpty()) t.title else t.app) else live?.title.orEmpty()
        val text = if (t != null) t.message else live?.text.orEmpty()
        islandCard.addView(label(app.uppercase(), 10f).apply { alpha = 0.7f })
        islandCard.addView(label(title, 15f, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        if (text.isNotEmpty()) islandCard.addView(label(text, 12f).apply { alpha = 0.85f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        val p = if (music) musicProgress() else (live?.progress ?: -1f)
        if (p >= 0f) {
            islandCard.addView(MeterBar(this).apply { fraction = p }, LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(10) })
            if (music) islandCard.addView(label(clockText(MusicPlayer.positionMs) + "  /  " + clockText(MusicPlayer.duration()), 10f).apply { alpha = 0.7f; setPadding(0, dp(4), 0, 0) })
        }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }
        if (music) {
            row.addView(chip("Previous") { MusicPlayer.previous(this) })
            row.addView(chip(if (MusicPlayer.playing) "Pause" else "Play") { MusicPlayer.toggle(this) })
            row.addView(chip("Next") { MusicPlayer.next(this) })
        } else if (t != null) {
            row.addView(chip("Open") { openNotif(t); hideIslandCard() })
            row.addView(chip("Dismiss") { Notifs.dismiss(t); islandTransient = null; hideIslandCard(); renderIsland() })
        } else if (live?.open != null) {
            val open = live.open
            row.addView(chip("Open") { try { open?.send() } catch (e: Exception) { }; hideIslandCard() })
        }
        if (row.childCount > 0) islandCard.addView(row)
        whiteText(islandCard)
    }

    /** The island and its card are dark glass, so their text is white whatever the wallpaper's palette. */
    private fun whiteText(v: View) {
        if (v is TextView) v.setTextColor(android.graphics.Color.WHITE)
        if (v is ViewGroup) for (i in 0 until v.childCount) whiteText(v.getChildAt(i))
    }


    /** Asks the system to connect the notification listener when access is granted but it is not running, e.g. after a restart. */
    private fun ensureNotificationListener() {
        if (Build.VERSION.SDK_INT >= 24 && NotifService.instance == null && hasNotificationAccess(this))
            android.service.notification.NotificationListenerService.requestRebind(android.content.ComponentName(this, NotifService::class.java))
    }

    /** The banner for a new notification: the app's icon and name, then the title and the text. Tapping it opens the app. */
    private fun showBanner(e: NotifEntry) {
        banner.removeAllViews()
        banner.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            e.icon?.let { addView(ImageView(this@MainActivity).apply { setImageDrawable(it) }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(8) }) }
            addView(label(e.app, 11f).apply { alpha = 0.7f }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        banner.addView(label(if (e.title.isNotEmpty()) e.title else e.app, 13f, true))
        if (e.message.isNotEmpty()) banner.addView(label(e.message, 12f).apply { alpha = 0.85f })
        banner.setOnClickListener { openNotif(e); banner.removeCallbacks(hideBanner); hideBanner.run() }
        banner.fadeIn(); banner.removeCallbacks(hideBanner); banner.postDelayed(hideBanner, 4000)
    }
    /** Shows the music activity: bars in the island while the top bar is up, and a pill over full-screen apps. */
    private var notifyAsked = false

    private fun updateMusic() {
        if (!::islandBars.isInitialized || !::musicPill.isInitialized) return
        if (MusicPlayer.playing && !notifyAsked && Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            notifyAsked = true
            AppAccess.ask(this, "android.permission.POST_NOTIFICATIONS", 43)
        }
        val t = MusicPlayer.current
        val playing = MusicPlayer.playing
        if (t != null && playing) Notifs.setLive("music", LiveInfo("Music", t.title, t.artist, musicProgress(), null, music = true)) else Notifs.clearLive("music")
        musicPillBars.set(playing)
        musicPillText.text = t?.title ?: ""
        val showPill = playing && dockHidden
        if (showPill && musicPill.visibility != View.VISIBLE) musicPill.fadeIn()
        else if (!showPill && musicPill.visibility == View.VISIBLE) musicPill.fadeOut()
        if (::wp.isInitialized && wp.visibility == View.VISIBLE) refillWidgets()
    }

    private fun refillWidgets() {
        fillWidgets(this, wp, suite.latestNote()) { name -> wp.fadeOut(); suite.launch(name) }
    }

    private fun toggleWidgets() {
        nc.fadeOut(); cc.fadeOut()
        if (wp.visibility == View.VISIBLE) { wp.fadeOut(); return }
        refillWidgets()
        if (WeatherService.last == null) WeatherService.fetch(prefs.getString("wcity", "Prague") ?: "Prague", prefs.getFloat("wlat", 50.0755f), prefs.getFloat("wlon", 14.4378f)) { if (wp.visibility == View.VISIBLE) refillWidgets() }
        wp.fadeIn()
    }


    private fun toggleNc() {
        cc.fadeOut(); wp.fadeOut()
        if (nc.visibility == View.VISIBLE) { nc.fadeOut(); return }
        try { fillNotif(this, nc, suite.latestNote()); nc.fadeIn() } catch (e: Throwable) { Notifs.logOnly("Notification Center error: " + android.util.Log.getStackTraceString(e)); Toast.makeText(this, "Notification Center error (see Console)", Toast.LENGTH_LONG).show() }
    }
    private fun toggleCc() {
        nc.fadeOut(); wp.fadeOut()
        if (cc.visibility == View.VISIBLE) { cc.fadeOut(); return }
        try { fillControl(this, cc, prefs); cc.fadeIn() } catch (e: Throwable) { Notifs.logOnly("Control Center error: " + android.util.Log.getStackTraceString(e)); Toast.makeText(this, "Control Center error (see Console)", Toast.LENGTH_LONG).show() }
    }

    @Suppress("DEPRECATION")
    private fun immersive() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { it.hide(WindowInsets.Type.systemBars()); it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (android.os.Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val dm = resources.displayMetrics; val y = dm.heightPixels / 2 - dp(100)
            window.decorView.systemGestureExclusionRects = listOf(Rect(0, y, dp(28), y + dp(200)), Rect(dm.widthPixels - dp(28), y, dm.widthPixels, y + dp(200)))
        }
    }

    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) immersive() }

    // The manifest handles rotation itself, so the activity is not restarted. Re-lay out what was sized from the screen.
    override fun onConfigurationChanged(newConfig: Configuration) {
        if (::backdrop.isInitialized) backdrop.schedule(200)
        super.onConfigurationChanged(newConfig)
        refreshHome(); refreshDock(); immersive()
    }

    private fun refreshDesktop() { refreshHome() }

    private fun greetingText(): String {
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val nm = prefs.getString("name", "")?.split(" ")?.firstOrNull().orEmpty()
        return (if (hr < 12) "Good morning" else if (hr < 18) "Good afternoon" else "Good evening") + (if (nm.isNotEmpty()) ", $nm" else "")
    }

    private fun weatherApp(): ResolveInfo? {
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(q, 0).firstOrNull {
            val l = it.loadLabel(packageManager).toString().lowercase()
            it.activityInfo.packageName != packageName && l.contains("weather") && (l.contains("mint") || it.activityInfo.packageName.contains("mint", true))
        }
    }

    private fun launchRi(ri: ResolveInfo) { go(Intent(Intent.ACTION_MAIN).setClassName(ri.activityInfo.packageName, ri.activityInfo.name)) }

    private fun paintPageDots() {
        pageDots.removeAllViews()
        if (homePages.childCount < 2) return
        for (i in 0 until homePages.childCount) pageDots.addView(View(this).apply { background = rounded(if (i == curPage) 0xFFFFFFFF.toInt() else 0x66FFFFFF, 4) },
            LinearLayout.LayoutParams(dp(7), dp(7)).apply { setMargins(dp(4), 0, dp(4), 0) })
    }

    private fun weatherLabel(code: Int): Pair<String, String> = when (code) {
        0 -> "☀️" to "Clear"
        1, 2 -> "⛅" to "Partly cloudy"
        3 -> "☁️" to "Cloudy"
        45, 48 -> "🌫️" to "Fog"
        in 51..57 -> "🌦️" to "Drizzle"
        in 61..67, in 80..82 -> "🌧️" to "Rain"
        in 71..77, 85, 86 -> "🌨️" to "Snow"
        in 95..99 -> "⛈️" to "Thunderstorm"
        else -> "🌡️" to "Weather"
    }

    private fun loadWeather() {
        val city = prefs.getString("wcity", "Prague") ?: "Prague"; val lat = prefs.getFloat("wlat", 50.0755f); val lon = prefs.getFloat("wlon", 14.4378f)
        wCity.text = city
        Thread {
            try {
                val u = java.net.URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1")
                val c = u.openConnection() as java.net.HttpURLConnection; c.connectTimeout = 8000; c.readTimeout = 8000
                val j = org.json.JSONObject(c.inputStream.bufferedReader().readText())
                val cur = j.getJSONObject("current"); val dly = j.getJSONObject("daily")
                val t = Math.round(cur.getDouble("temperature_2m")).toInt(); val (ic, ds) = weatherLabel(cur.getInt("weather_code"))
                val hi = Math.round(dly.getJSONArray("temperature_2m_max").getDouble(0)).toInt(); val lo = Math.round(dly.getJSONArray("temperature_2m_min").getDouble(0)).toInt()
                runOnUiThread { wTemp.text = "$t°"; wDesc.text = "$ic  $ds"; wRange.text = "H:$hi°  L:$lo°" }
            } catch (e: Throwable) { runOnUiThread { wDesc.text = "Offline" } }
        }.start()
    }

    private fun widgetRow(): View {
        val row = LinearLayout(this)
        val clockCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(14), dp(22), dp(14)); glass(26, 0x55000000) }
        greet = label(greetingText(), 15f, true).apply {
            // One line that shrinks on narrow phones, so the clock and date below keep their place in the card.
            if (android.os.Build.VERSION.SDK_INT >= 26) { maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(12, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }
        }
        clockCard.addView(greet)
        clockCard.addView(clock("HH:mm", 54f).apply { typeface = Theme.reg }); clockCard.addView(clock("EEEE, d MMMM", 15f))
        row.addView(clockCard, LinearLayout.LayoutParams(0, -1, 1.3f).apply { marginEnd = dp(14) })
        val wCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(14), dp(22), dp(14)); glass(26, 0x55000000)
            setOnClickListener { closePad(); suite.launch("Weather") } }
        wCity = label(prefs.getString("wcity", "Prague") ?: "Prague", 14f, true); wTemp = label("--°", 46f).apply { typeface = Theme.reg }
        wDesc = label("", 14f); wRange = label("", 13f).apply { alpha = 0.85f }
        wCard.addView(wCity); wCard.addView(wTemp); wCard.addView(wDesc); wCard.addView(wRange)
        row.addView(wCard, LinearLayout.LayoutParams(0, -1, 1f))
        return row
    }

    private fun refreshHome() {
        val dm = resources.displayMetrics; val sw = dm.widthPixels; val sh = dm.heightPixels
        val tabletSize = resources.configuration.smallestScreenWidthDp >= 600
        val landscape = sw > sh
        // Settings > Home Screen > Layout: 0 Auto (by screen), 1 Tablet, 2 Phone, 3 Desktop
        val layout = prefs.getInt("layout", 0)
        val cols = when (layout) {
            1 -> if (landscape) 6 else 5
            2 -> if (landscape) 6 else 4
            3 -> if (landscape) 8 else 6
            else -> if (landscape) (if (tabletSize) 6 else 7) else 5
        }
        val cellW = (sw - dp(96)) / cols; val cellH = if (layout == 3) dp(104) else dp(112)
        val presetIcon = when (layout) { 1 -> 72; 2 -> 60; 3 -> 56; else -> if (tabletSize) 72 else 64 }
        val wanted = prefs.getInt("homeIcon", 0).takeIf { it > 0 } ?: presetIcon
        val homeIcon = minOf(wanted, (cellW / dm.density).toInt() - 12).coerceAtLeast(36)   // icons must fit their cell
        val labelsOn = prefs.getBoolean("labels", true)
        val widgetsOn = prefs.getBoolean("widgets", true)
        val rows = maxOf(2, (sh - dp(56) - dp(200)) / cellH)
        val widgetRows = if (!widgetsOn) 0 else if (rows >= 4) 2 else 1
        val items = ArrayList<HItem>()
        for (n in suite.catalog) items.add(HItem(n.first, getDrawable(n.second), { suite.launch(n.first) }, null))
        val wa = weatherApp()
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val ris = packageManager.queryIntentActivities(q, 0).filter { it.activityInfo.packageName != packageName }.sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        if (wa != null) items.add(HItem(wa.loadLabel(packageManager).toString(), IconStyle.render(this, wa.activityInfo.packageName + "/w", wa.loadIcon(packageManager)), { launchRi(wa) }, { appMenu(wa) }))
        for (ri in ris) {
            if (wa != null && ri.activityInfo.packageName == wa.activityInfo.packageName && ri.activityInfo.name == wa.activityInfo.name) continue
            items.add(HItem(ri.loadLabel(packageManager).toString(), IconStyle.render(this, ri.activityInfo.packageName + "/" + ri.activityInfo.name, ri.loadIcon(packageManager)), { launchRi(ri) }, { appMenu(ri) }))
        }
        homePages.removeAllViews()
        var idx = 0; var page = 0
        while (idx < items.size || page == 0) {
            val capacity = maxOf(1, if (page == 0) rows - widgetRows else rows) * cols
            val pg = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(48), dp(44), dp(48), 0) }
            if (page == 0 && widgetsOn) pg.addView(widgetRow(), LinearLayout.LayoutParams(-1, dp(176)).apply { bottomMargin = dp(16) })
            var k = 0
            while (k < capacity && idx < items.size) {
                val rowL = LinearLayout(this)
                for (c in 0 until cols) {
                    if (idx < items.size && k < capacity) { val item = items[idx++]; rowL.addView(tile(if (labelsOn) item.name else null, item.icon, homeIcon, item.click, item.hold), LinearLayout.LayoutParams(cellW, cellH)); k++ }
                    else rowL.addView(View(this), LinearLayout.LayoutParams(cellW, cellH))
                }
                pg.addView(rowL)
            }
            homePages.addView(pg, LinearLayout.LayoutParams(sw, -1))
            page++
        }
        curPage = curPage.coerceIn(0, maxOf(0, homePages.childCount - 1))
        paintPageDots(); loadWeather()
    }

    private fun updateDock() {
        val hide = Theme.mt == 0 && suite.hasMax()
        if (hide == dockHidden) return
        dockHidden = hide
        if (hide) { dock.fadeOut(); searchPill.fadeOut(); pageDots.fadeOut(); topBar.fadeOut() } else { dock.fadeIn(); searchPill.fadeIn(); pageDots.fadeIn(); topBar.fadeIn() }
        updateMusic()
    }

    private fun revealDock() { dock.fadeIn(); dock.removeCallbacks(rehide); dock.postDelayed(rehide, 4000) }

    private fun pop(anchor: View, items: List<Pair<String, () -> Unit>>) { popMenu(anchor, null, items) }

    private fun openSpot() {
        cc.fadeOut(); nc.fadeOut(); closePad()
        spotIn.setText(""); spot.fadeIn(); spotIn.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(spotIn, 0)
    }

    private fun runSpot(q: String) {
        spotList.removeAllViews(); if (q.isBlank()) return
        val rows = ArrayList<Pair<String, () -> Unit>>()
        suite.catalog.filter { it.first.contains(q, true) }.forEach { c -> rows.add(c.first + "  ·  mintUI" to { spot.fadeOut(); suite.launch(c.first) }) }
        val li = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packageManager.queryIntentActivities(li, 0).filter { it.loadLabel(packageManager).toString().contains(q, true) }.take(5).forEach { ri ->
            rows.add(ri.loadLabel(packageManager).toString() + "  ·  App" to { spot.fadeOut(); go(Intent(Intent.ACTION_MAIN).setClassName(ri.activityInfo.packageName, ri.activityInfo.name)) })
        }
        suite.search(q).forEach { f -> rows.add(f.name + "  ·  File" to { spot.fadeOut(); suite.openPath(f) }) }
        rows.add("Search the web for \"" + q + "\"" to { spot.fadeOut(); suite.openWeb(q) })
        for ((t, f) in rows.take(12)) spotList.addView(label(t, 15f).apply { setPadding(dp(18), dp(12), dp(18), dp(12)); setOnClickListener { f() } })
    }

    private fun volume(dir: Int) {
        val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        val st = android.media.AudioManager.STREAM_MUSIC
        am.adjustStreamVolume(st, if (dir > 0) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, 0)
        val p = am.getStreamVolume(st) * 100 / maxOf(1, am.getStreamMaxVolume(st))
        hudText.text = "Volume  $p%"; hudBar.progress = p; hud.fadeIn(); hud.removeCallbacks(hideHud); hud.postDelayed(hideHud, 1500)
    }

    private fun lockScreen() { cc.fadeOut(); nc.fadeOut(); lock.fadeIn() }

    private fun screenshot() {
        val v = findViewById<View>(android.R.id.content)
        val bm = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(bm))
        val name = "Screenshot " + java.text.SimpleDateFormat("yyyy-MM-dd 'at' HH.mm.ss", java.util.Locale.ENGLISH).format(java.util.Date()) + ".png"
        val dir = File(suite.home, "Desktop").also { it.mkdirs() }
        java.io.FileOutputStream(File(dir, name)).use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Notifs.post("Screenshot", "Saved to the Desktop as \"" + name + "\""); refreshDesktop()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (::backdrop.isInitialized) backdrop.touch()
        if (e.actionMasked == MotionEvent.ACTION_DOWN && ::homeScroll.isInitialized) {
            homeStartX = homeScroll.scrollX
            homeStartPage = Math.round(homeScroll.scrollX / maxOf(1, homeScroll.width).toFloat())
        }
        if (lock.visibility == View.VISIBLE) { if (e.action == MotionEvent.ACTION_DOWN) gy = e.rawY; if (e.action == MotionEvent.ACTION_UP && gy - e.rawY > dp(80)) lock.fadeOut(); return true }
        if (!Theme.reduce) {
            val loc = IntArray(2); dock.getLocationInWindow(loc)
            val inDock = dock.visibility == View.VISIBLE && e.rawX >= loc[0] && e.rawX <= loc[0] + dock.width && e.rawY >= loc[1] - dp(30) && e.rawY <= loc[1] + dock.height
            if (inDock && e.action != MotionEvent.ACTION_UP && e.action != MotionEvent.ACTION_CANCEL) {
                magOn = true
                for (i in 0 until dock.childCount) {
                    val c = dock.getChildAt(i); val cl = IntArray(2); c.getLocationInWindow(cl)
                    val s = 1f + 0.45f * Math.max(0f, 1f - Math.abs(e.rawX - (cl[0] + c.width / 2f)) / dp(90))
                    c.scaleX = s; c.scaleY = s; c.translationY = -(s - 1f) * dp(40)
                }
            } else if (magOn) {
                magOn = false
                for (i in 0 until dock.childCount) dock.getChildAt(i).animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(140).start()
            }
        }
        val h = resources.displayMetrics.heightPixels; val w = resources.displayMetrics.widthPixels
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { gx = e.rawX; gy = e.rawY; gActive = e.rawY > h - dp(36) || e.rawY < dp(34) }
            MotionEvent.ACTION_UP -> if (gActive) {
                val dy = e.rawY - gy
                if (gy > h - dp(36) && dy < -dp(40)) { if (dy < -h * 0.3f) showSwitcher() else if (dockHidden && dy > -dp(140)) revealDock() else if (dy < -dp(80)) goHome() }
                else if (gy < dp(34) && dy > dp(60)) { if (gx > w * 0.6f) toggleCc() else toggleNc() }
                gActive = false
            }
        }
        return super.dispatchTouchEvent(e)
    }

    private fun goHome() { closePad(); cc.fadeOut(); nc.fadeOut(); switcher.fadeOut(); suite.minimizeAll() }

    private fun showSwitcher() {
        closePad(); cc.fadeOut(); nc.fadeOut()
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), 0) }
        val open = suite.openWindows()
        if (open.isEmpty()) row.addView(label("No open apps", 16f))
        for ((key, w) in open) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(18), dp(16), dp(18), dp(16)); glass(18, 0x44FFFFFF)
                val shot = if (w.visibility == View.VISIBLE && w.width > 0 && w.height > 0) try {
                    val sc = 0.3f; val bm = Bitmap.createBitmap((w.width * sc).toInt(), (w.height * sc).toInt(), Bitmap.Config.ARGB_8888)
                    val cv = Canvas(bm); cv.scale(sc, sc); w.draw(cv); bm } catch (e: Throwable) { null } else null
                if (shot != null) addView(ImageView(context).apply { setImageBitmap(shot); scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(-1, dp(120)))
                addView(label(w.title, 15f, true)); addView(label(if (shot != null) "" else "Minimized", 11f).apply { alpha = 0.7f })
                setOnClickListener { switcher.fadeOut(); suite.focusWin(key) }
            }
            card.addView(label("Close", 12f).apply { setPadding(dp(10), dp(10), dp(10), 0); setOnClickListener { suite.closeWin(key); showSwitcher() } })
            row.addView(card, LinearLayout.LayoutParams(dp(230), dp(215)).apply { setMargins(dp(8), 0, dp(8), 0) })
        }
        switcher.removeAllViews()
        switcher.addView(HorizontalScrollView(this).apply { addView(row) }, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        switcher.fadeIn()
    }

    private fun updateDots() { for ((k, v) in dots) v.visibility = if (suite.isOpen(k)) View.VISIBLE else View.INVISIBLE }

    private fun closePad() { pad.fadeOut(); search.clearFocus() }

    private val batt = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i == null) return
            val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val ch = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_CHARGING
            battery.text = "${l * 100 / s}%"; batView.level = l * 100 / s; batView.charging = ch; batView.invalidate()
        }
    }

    override fun onStart() {
        super.onStart(); registerReceiver(batt, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (prefs.getBoolean("auto", false)) { val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); Theme.dark = h >= 19 || h < 7; Theme.onChange?.invoke() }
        refreshDesktop()
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val nm = prefs.getString("name", "")?.split(" ")?.firstOrNull().orEmpty()
        greet.text = (if (hr < 12) "Good morning" else if (hr < 18) "Good afternoon" else "Good evening") + (if (nm.isNotEmpty()) ", $nm" else "") + " 👋"
    }
    override fun onStop() { super.onStop(); unregisterReceiver(batt) }
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); closePad(); cc.fadeOut() }
    override fun onBackPressed() {
        if (spot.visibility == View.VISIBLE) spot.fadeOut()
        else if (pad.visibility == View.VISIBLE) closePad()
        else if (switcher.visibility == View.VISIBLE) switcher.fadeOut()
        else if (cc.visibility == View.VISIBLE || nc.visibility == View.VISIBLE) { cc.fadeOut(); nc.fadeOut() }
        else suite.closeTop()
    }

    override fun onKeyDown(k: Int, e: KeyEvent?): Boolean {
        val meta = e?.isMetaPressed == true || (e?.isAltPressed == true && k == KeyEvent.KEYCODE_TAB)
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) { volume(if (k == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1); return true }
        if (k == KeyEvent.KEYCODE_SEARCH || (meta && k == KeyEvent.KEYCODE_SPACE)) { openSpot(); return true }
        if (meta) when (k) {
            KeyEvent.KEYCODE_TAB -> { showSwitcher(); return true }
            KeyEvent.KEYCODE_W -> { suite.closeTop(); return true }
            KeyEvent.KEYCODE_M -> { suite.minimizeTop(); return true }
            KeyEvent.KEYCODE_H -> { goHome(); return true }
            KeyEvent.KEYCODE_L -> { lockScreen(); return true }
            KeyEvent.KEYCODE_N -> { suite.launch("Notes"); return true }
            KeyEvent.KEYCODE_S -> { screenshot(); return true }
        }
        if (k == KeyEvent.KEYCODE_ESCAPE) { closePad(); spot.fadeOut(); cc.fadeOut(); nc.fadeOut(); return true }
        return super.onKeyDown(k, e)
    }
}
