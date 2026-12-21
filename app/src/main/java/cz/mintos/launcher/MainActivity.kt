package cz.mintos.launcher

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import java.io.File

/**
 * The mintUI home screen, as an ordinary Android home app: Android draws the status bar, navigation, notifications,
 * recents and the wallpaper; the launcher shows the apps (from LauncherApps), the clock and weather, the Dock,
 * the app library and search.
 */
/** MintDE 6.0 glass tints for the home screen: dark teal over the still-blurred wallpaper. */
private const val GLASS_CARD = 0x590A2523
private const val GLASS_LIGHT = 0x4D0A2523
private const val GLASS_DOCK = 0x730A2523
private const val GLASS_PANEL = 0xB3071B1A.toInt()

class MainActivity : Activity() {
    private val prefs: SharedPreferences by lazy { getSharedPreferences("mintde", MODE_PRIVATE) }
    private lateinit var repo: AppRepository
    private lateinit var suite: Suite
    private lateinit var root: FrameLayout
    private lateinit var homeScroll: HorizontalScrollView
    private lateinit var homePages: LinearLayout
    private lateinit var pageDots: LinearLayout
    private lateinit var searchPill: TextView
    private lateinit var dock: LinearLayout
    private lateinit var pad: FrameLayout
    private lateinit var padSearch: EditText
    private lateinit var grid: GridView
    private lateinit var spot: FrameLayout
    private lateinit var spotIn: EditText
    private lateinit var spotList: LinearLayout
    private var greet: TextView? = null
    private var wCity: TextView? = null
    private var wTemp: TextView? = null
    private var wDesc: TextView? = null
    private var wRange: TextView? = null
    /** Every dot view on screen and its app's package; views that are gone drop out by themselves. */
    private val dots = java.util.WeakHashMap<View, String>()
    private var dirty = false
    private var setupOpen = false
    private val prefsWatch = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> dirty = true }
    private var shown: List<AppEntry> = emptyList()
    private var curPage = 0
    private var homeStartX = 0
    private var homeStartPage = 0
    private var insetTop = 0
    private var insetBottom = 0
    private var resumed = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun label(t: String, sp: Float, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(Color.WHITE); typeface = if (bold) Theme.bold else Theme.reg
        setShadowLayer(6f, 0f, 1f, 0x66000000)
    }

    private fun clock(fmt: String, sp: Float) = TextClock(this).apply {
        format12Hour = fmt; format24Hour = fmt; textSize = sp; setTextColor(Color.WHITE); typeface = Theme.reg
        // Shrink to fit the card on narrow phones instead of wrapping the digits onto a second line.
        val max = sp.toInt(); val min = (sp * 0.6f).toInt().coerceAtLeast(8).coerceAtMost(max - 1)
        maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(min, max, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
    }

    private fun watcher(f: (String) -> Unit) = object : TextWatcher {
        override fun afterTextChanged(s: Editable?) { f(s.toString()) }
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    }

    override fun onCreate(st: Bundle?) {
        super.onCreate(st)
        Theme.load(this)
        suite = Suite(this, prefs)
        repo = AppRepository(this) { refreshHome(); refreshDock(); if (pad.visibility == View.VISIBLE) filter(padSearch.text.toString()) }
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }

        root = FrameLayout(this)
        GlassHost.overlay = root
        edgeToEdge()

        // Home pages: the clock and weather on the first, then the apps. Each page is one screen wide.
        homeScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        homePages = LinearLayout(this)
        homeScroll.addView(homePages)
        homeScroll.setOnTouchListener { _, e ->
            when (e.action) {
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
        homeScroll.viewTreeObserver.addOnScrollChangedListener {
            val p = Math.round(homeScroll.scrollX / maxOf(1, homeScroll.width).toFloat())
            if (p != curPage) { curPage = p; paintPageDots() }
            wallpaperFollow()
        }
        root.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))
        pageDots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        root.addView(pageDots, FrameLayout.LayoutParams(-2, dp(14), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        searchPill = label("Search", 13f).apply {
            gravity = Gravity.CENTER; setPadding(dp(18), dp(8), dp(22), dp(8)); glass(18, GLASS_LIGHT); setOnClickListener { openSpot() }
            setCompoundDrawablesRelativeWithIntrinsicBounds(getDrawable(R.drawable.g_search)?.apply { setBounds(0, 0, dp(16), dp(16)) }, null, null, null)
            compoundDrawablePadding = dp(8)
        }
        root.addView(searchPill, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        dock = LinearLayout(this).apply { gravity = Gravity.CENTER }
        root.addView(dock, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))

        buildLibrary()
        buildSpotlight()
        setContentView(root)

        Notifs.onCounts = { updateDots() }
        // Still blur: the glass shows the wallpaper behind it, blurred once (see StillBlur).
        StillBlur.onChange = { GlassHost.refresh() }
        StillBlur.start(this)
        repo.start()
        refreshHome(); refreshDock()
        prefs.registerOnSharedPreferenceChangeListener(prefsWatch)
    }

    /** Under the status and navigation bars, which Android keeps showing; the content is padded by their insets. */
    @Suppress("DEPRECATION")
    private fun edgeToEdge() {
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else root.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        root.setOnApplyWindowInsetsListener { _, ins ->
            val (t, b) = if (Build.VERSION.SDK_INT >= 30) {
                val s = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); s.top to s.bottom
            } else ins.systemWindowInsetTop to ins.systemWindowInsetBottom
            if (t != insetTop || b != insetBottom) { insetTop = t; insetBottom = b; placeBottom(); refreshHome(); padLibrary() }
            ins
        }
    }

    /** The Dock sits just above the navigation bar, the search pill above it, the page dots above that. */
    private fun placeBottom() {
        val dockH = dockIconSize(pins().size) + dp(16) + dp(16)
        (dock.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetBottom + dp(12)
        (searchPill.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetBottom + dp(12) + dockH + dp(14)
        (pageDots.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetBottom + dp(12) + dockH + dp(14) + dp(44)
        dock.requestLayout(); searchPill.requestLayout(); pageDots.requestLayout()
    }

    /** Space the home pages leave at the bottom for the page dots, the search pill and the Dock. */
    private fun bottomReserve() = insetBottom + dp(12) + dockIconSize(pins().size) + dp(32) + dp(14) + dp(44) + dp(20)

    /** The wallpaper scrolls a little with the pages, through Android's wallpaper offsets. */
    private fun wallpaperFollow() {
        val token = window.decorView.windowToken ?: return
        val n = homePages.childCount
        val wm = WallpaperManager.getInstance(this)
        wm.setWallpaperOffsetSteps(if (n > 1) 1f / (n - 1) else 1f, 1f)
        val max = maxOf(1, homeScroll.getChildAt(0)?.width?.minus(homeScroll.width) ?: 1)
        val x = if (n > 1) (homeScroll.scrollX.toFloat() / max).coerceIn(0f, 1f) else 0.5f
        wm.setWallpaperOffsets(token, x, 0.5f)
        if (StillBlur.xOffset != x) { StillBlur.xOffset = x; GlassHost.refresh() }
    }

    // ---------------------------------------------------------------- tiles, dots, menus

    /** An app tile: the icon (it shows a dot while the app has notifications), the name under it, a tap and a long press. */
    private fun tile(e: AppEntry, size: Int, withLabel: Boolean): View {
        val icon = ImageView(this).apply { setImageDrawable(repo.icon(e)) }
        val frame = FrameLayout(this)
        frame.addView(icon, FrameLayout.LayoutParams(dp(size), dp(size)))
        val dot = View(this).apply { background = rounded(Theme.accent, 6); visibility = if (Notifs.count(e.pkg) > 0) View.VISIBLE else View.INVISIBLE }
        frame.addView(dot, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.TOP or Gravity.END))
        dots[dot] = e.pkg
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(frame, LinearLayout.LayoutParams(-2, -2))
            if (withLabel) addView(label(e.label, 12f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER })
            setOnClickListener { UISounds.play("tap"); closeLibrary(); repo.launch(e, icon) }
            setOnLongClickListener { appMenu(e, this); true }
            contentDescription = e.label
        }
    }

    private fun updateDots() {
        for ((v, pkg) in dots) v.visibility = if (Notifs.count(pkg) > 0) View.VISIBLE else View.INVISIBLE
    }

    /** Long press: the app's shortcuts, then Dock, App info and Uninstall. */
    private fun appMenu(e: AppEntry, anchor: View) {
        anchor.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val p = pins(); val pinned = e.key in p
        val items = ArrayList<Pair<String, () -> Unit>>()
        for (s in repo.shortcuts(e)) items.add((s.shortLabel?.toString() ?: "Shortcut") to { repo.startShortcut(s, anchor) })
        items.add((if (pinned) "Remove from Dock" else "Add to Dock") to { if (pinned) p.remove(e.key) else p.add(e.key); savePins(p); refreshDock() })
        items.add("App info" to { repo.appInfo(e, anchor) })
        if (!repo.isSystem(e)) items.add("Uninstall" to { repo.uninstall(e) })
        popMenu(anchor, e.label, items)
    }

    // ---------------------------------------------------------------- Dock

    /** The Dock's apps, saved as [AppEntry.key]s. The first time it takes the old package list, else a default set. */
    private fun pins(): MutableList<String> {
        prefs.getString("dock2", null)?.let { s -> return s.split("|").filter { it.isNotBlank() }.toMutableList() }
        val old = prefs.getString("pins", null)?.split(",")?.filter { it.isNotBlank() }
        val pkgs = old ?: listOf(Intent(Intent.ACTION_DIAL), Intent(Intent.ACTION_VIEW, Uri.parse("http://")),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE), Intent(Settings.ACTION_SETTINGS))
            .mapNotNull { packageManager.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
            .filter { it != "android" }
        val keys = ArrayList<String>()
        if (old == null) listOf(NotesActivity::class.java, FilesActivity::class.java)
            .mapNotNull { c -> repo.apps.firstOrNull { it.component == ComponentName(this, c) } }.forEach { keys.add(it.key) }
        pkgs.distinct().mapNotNull { repo.inPackage(it) }.forEach { if (it.key !in keys) keys.add(it.key) }
        if (keys.isNotEmpty()) savePins(keys)
        return keys
    }

    private fun savePins(p: List<String>) { prefs.edit().putString("dock2", p.joinToString("|")).apply() }

    /** Phones are narrow: shrink the Dock icons so the library button and every pinned app fit on one line. */
    private fun dockIconSize(pinCount: Int): Int {
        val want = prefs.getInt("dock", 50)
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val perTile = (widthDp - 24f - 20f) / (1 + pinCount) - 12f
        return minOf(want, maxOf(30, perTile.toInt()))
    }

    private fun refreshDock() {
        dock.removeAllViews()
        val p = pins()
        val size = dockIconSize(p.size)
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.mi_launchpad_icon); contentDescription = "App Library"
            setOnClickListener { UISounds.play("tap"); bounce(this); openLibrary() }
        }, LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(dp(6), dp(4), dp(6), dp(4)) })
        val apps = p.mapNotNull { repo.find(it) }
        if (apps.isNotEmpty()) row.addView(View(this).apply { setBackgroundColor(0x55FFFFFF) }, LinearLayout.LayoutParams(dp(1), dp(36)).apply { setMargins(dp(6), 0, dp(6), 0) })
        for (e in apps) row.addView(tile(e, size, false))
        val pill = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(8)); glass(28, GLASS_DOCK) }
        val availDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density - 44f).toInt()
        val needDp = (1 + apps.size) * (size + 12) + (if (apps.isNotEmpty()) 13 else 0)
        if (needDp <= availDp) pill.addView(row)
        else pill.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }, LinearLayout.LayoutParams(dp(availDp), -2))
        dock.addView(pill)
        placeBottom()
    }

    // ---------------------------------------------------------------- home pages

    private fun greetingText(): String {
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val nm = prefs.getString("name", "")?.split(" ")?.firstOrNull().orEmpty()
        return (if (hr < 12) "Good morning" else if (hr < 18) "Good afternoon" else "Good evening") + (if (nm.isNotEmpty()) ", $nm" else "")
    }

    private fun widgetRow(): View {
        val row = LinearLayout(this)
        val clockCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(14)); glass(26, GLASS_CARD) }
        greet = label(greetingText(), 15f, true).apply { maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(11, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }
        clockCard.addView(greet)
        clockCard.addView(clock("HH:mm", 54f)); clockCard.addView(clock("EEEE, d MMMM", 14f))
        clockCard.setOnClickListener { openSystem(android.provider.AlarmClock.ACTION_SHOW_ALARMS) }
        row.addView(clockCard, LinearLayout.LayoutParams(0, -1, 1.3f).apply { marginEnd = dp(12) })
        val wCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(14)); glass(26, GLASS_CARD)
            setOnClickListener { suite.launch("Weather") } }
        wCity = label(prefs.getString("wcity", "Prague") ?: "Prague", 14f, true); wTemp = label("--°", 46f)
        wDesc = label("", 14f); wRange = label("", 13f).apply { alpha = 0.85f }
        wCard.addView(wCity); wCard.addView(wTemp); wCard.addView(wDesc); wCard.addView(wRange)
        row.addView(wCard, LinearLayout.LayoutParams(0, -1, 1f))
        return row
    }

    private fun weatherLabel(code: Int): Pair<String, String> = wxEmoji(code) to wxText(code)

    private fun loadWeather() {
        val city = prefs.getString("wcity", "Prague") ?: "Prague"; val lat = prefs.getFloat("wlat", 50.0755f); val lon = prefs.getFloat("wlon", 14.4378f)
        wCity?.text = city
        Thread {
            try {
                val u = java.net.URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1")
                val c = u.openConnection() as java.net.HttpURLConnection; c.connectTimeout = 8000; c.readTimeout = 8000
                val j = org.json.JSONObject(c.inputStream.bufferedReader().readText())
                val cur = j.getJSONObject("current"); val dly = j.getJSONObject("daily")
                val t = Math.round(cur.getDouble("temperature_2m")).toInt(); val (ic, ds) = weatherLabel(cur.getInt("weather_code"))
                val hi = Math.round(dly.getJSONArray("temperature_2m_max").getDouble(0)).toInt(); val lo = Math.round(dly.getJSONArray("temperature_2m_min").getDouble(0)).toInt()
                runOnUiThread { wTemp?.text = "$t°"; wDesc?.text = "$ic  $ds"; wRange?.text = "H:$hi°  L:$lo°" }
            } catch (e: Throwable) { runOnUiThread { wDesc?.text = "Offline" } }
        }.start()
    }

    private fun paintPageDots() {
        pageDots.removeAllViews()
        if (homePages.childCount < 2) return
        for (i in 0 until homePages.childCount) pageDots.addView(View(this).apply { background = rounded(if (i == curPage) 0xFFFFFFFF.toInt() else 0x66FFFFFF, 4) },
            LinearLayout.LayoutParams(dp(7), dp(7)).apply { setMargins(dp(4), 0, dp(4), 0) })
    }

    private fun refreshHome() {
        if (!::homePages.isInitialized) return
        val dm = resources.displayMetrics; val sw = dm.widthPixels; val sh = dm.heightPixels
        val landscape = sw > sh
        // One layout, the phone one: 4 columns upright, 6 sideways.
        val cols = if (landscape) 6 else 4
        val side = dp(20)
        val cellW = (sw - side * 2) / cols; val cellH = dp(104)
        val wanted = prefs.getInt("homeIcon", 0).takeIf { it > 0 } ?: 58
        val homeIcon = minOf(wanted, (cellW / dm.density).toInt() - 14).coerceAtLeast(36)
        val labelsOn = prefs.getBoolean("labels", true)
        val widgetsOn = prefs.getBoolean("widgets", true)
        val top = insetTop + dp(12)
        val widgetH = if (widgetsOn) dp(164) + dp(16) else 0
        val rows = maxOf(2, (sh - top - bottomReserve()) / cellH)
        val firstRows = maxOf(1, (sh - top - widgetH - bottomReserve()) / cellH)
        homePages.removeAllViews()
        val items = repo.apps
        var idx = 0; var page = 0
        while (idx < items.size || page == 0) {
            val capacity = maxOf(1, if (page == 0) firstRows else rows) * cols
            val pg = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(side, top, side, 0) }
            if (page == 0 && widgetsOn) pg.addView(widgetRow(), LinearLayout.LayoutParams(-1, widgetH - dp(16)).apply { bottomMargin = dp(16) })
            var k = 0
            while (k < capacity && idx < items.size) {
                val rowL = LinearLayout(this)
                for (c in 0 until cols) {
                    if (idx < items.size && k < capacity) { rowL.addView(tile(items[idx++], homeIcon, labelsOn), LinearLayout.LayoutParams(cellW, cellH)); k++ }
                    else rowL.addView(View(this), LinearLayout.LayoutParams(cellW, cellH))
                }
                pg.addView(rowL)
            }
            homePages.addView(pg, LinearLayout.LayoutParams(sw, -1))
            page++
        }
        curPage = curPage.coerceIn(0, maxOf(0, homePages.childCount - 1))
        paintPageDots(); if (widgetsOn) loadWeather()
    }

    // ---------------------------------------------------------------- App Library (every app, with search)

    private val gridAdapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup?): View = tile(shown[i], 52, true)
    }

    private var category: String? = null
    private lateinit var chips: LinearLayout

    /** Android's own app categories, in the words the Library uses. mintUI's apps have their own group. */
    private fun categoryOf(e: AppEntry): String = if (e.pkg == packageName) "mintUI" else when (e.info.applicationInfo.category) {
        android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
        android.content.pm.ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        android.content.pm.ApplicationInfo.CATEGORY_GAME -> "Games"
        android.content.pm.ApplicationInfo.CATEGORY_AUDIO, android.content.pm.ApplicationInfo.CATEGORY_VIDEO,
        android.content.pm.ApplicationInfo.CATEGORY_IMAGE -> "Media"
        android.content.pm.ApplicationInfo.CATEGORY_NEWS -> "Reading"
        android.content.pm.ApplicationInfo.CATEGORY_MAPS -> "Travel"
        android.content.pm.ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Accessibility"
        else -> "Other"
    }

    private fun buildLibrary() {
        pad = FrameLayout(this).apply { glass(0, GLASS_PANEL); visibility = View.GONE; isClickable = true }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply { setImageResource(R.drawable.g_apps) }, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(12) })
        head.addView(label("Applications", 28f, true).apply { setShadowLayer(0f, 0f, 0f, 0) })
        padSearch = EditText(this).apply {
            hint = "Search"; setHintTextColor(0x99FFFFFF.toInt()); setTextColor(Color.WHITE); isSingleLine = true; typeface = Theme.reg; textSize = 15f
            setPadding(dp(14), dp(9), dp(14), dp(9)); background = rounded(0x26FFFFFF, 14)
            setCompoundDrawablesRelativeWithIntrinsicBounds(getDrawable(R.drawable.g_search)?.apply { setBounds(0, 0, dp(16), dp(16)); alpha = 160 }, null, null, null)
            compoundDrawablePadding = dp(8)
            addTextChangedListener(watcher { q -> filter(q) })
        }
        chips = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        grid = GridView(this).apply { verticalSpacing = dp(8); selector = ColorDrawable(Color.TRANSPARENT); adapter = gridAdapter; isVerticalScrollBarEnabled = false }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(head, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        col.addView(padSearch, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        col.addView(View(this).apply { setBackgroundColor(0x22FFFFFF) }, LinearLayout.LayoutParams(-1, 1).apply { bottomMargin = dp(12) })
        col.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        pad.addView(col, FrameLayout.LayoutParams(-1, -1))
        root.addView(pad, FrameLayout.LayoutParams(-1, -1))
    }

    /** The category chips: All, then each category that has apps, in a fixed order. */
    private fun paintChips() {
        chips.removeAllViews()
        val order = listOf("mintUI", "Productivity", "Social", "Media", "Reading", "Travel", "Games", "Accessibility", "Other")
        val present = repo.apps.map { categoryOf(it) }.toSet()
        for (c in listOf<String?>(null) + order.filter { it in present }) {
            val on = c == category
            chips.addView(label(c ?: "All", 13f, on).apply {
                setShadowLayer(0f, 0f, 0f, 0); setPadding(dp(14), dp(6), dp(14), dp(6))
                background = rounded(if (on) Theme.accent else 0x22FFFFFF, 14)
                setOnClickListener { category = c; paintChips(); filter(padSearch.text.toString()) }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
    }

    private fun padLibrary() {
        if (!::pad.isInitialized) return
        val side = dp(18)
        (pad.getChildAt(0) as? View)?.setPadding(side, insetTop + dp(18), side, insetBottom + dp(8))
    }

    private fun filter(q: String) {
        shown = repo.apps.filter { (q.isBlank() || it.label.contains(q, true)) && (category == null || categoryOf(it) == category) }
        gridAdapter.notifyDataSetChanged()
    }

    private fun openLibrary() {
        grid.numColumns = maxOf(4, resources.displayMetrics.widthPixels / dp(86))
        padLibrary()
        category = null; paintChips()
        padSearch.setText(""); filter("")
        pad.fadeIn()
    }

    private fun closeLibrary() {
        if (pad.visibility != View.VISIBLE) return
        pad.fadeOut(); padSearch.clearFocus(); hideKeyboard(padSearch)
    }

    // ---------------------------------------------------------------- Search

    private fun buildSpotlight() {
        spotIn = EditText(this).apply { hint = "Search apps, files and the web"; setHintTextColor(0x99FFFFFF.toInt()); setTextColor(Color.WHITE); textSize = 18f; isSingleLine = true; typeface = Theme.reg
            setPadding(dp(18), dp(14), dp(18), dp(14)); background = null; addTextChangedListener(watcher { runSpot(it) })
            setOnEditorActionListener { _, _, _ -> spotList.getChildAt(0)?.performClick(); true } }
        spotList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; glass(22, GLASS_PANEL); addView(spotIn)
            addView(ScrollView(context).apply { addView(spotList) }, LinearLayout.LayoutParams(-1, -2)) }
        spot = FrameLayout(this).apply { setBackgroundColor(0x66000000); visibility = View.GONE; setOnClickListener { closeSpot() } }
        spot.addView(card, FrameLayout.LayoutParams(minOf(dp(560), resources.displayMetrics.widthPixels - dp(32)), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(88) })
        root.addView(spot, FrameLayout.LayoutParams(-1, -1))
    }

    private fun openSpot() {
        closeLibrary()
        spotIn.setText(""); spot.fadeIn(); spotIn.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(spotIn, 0)
    }

    private fun closeSpot() { if (spot.visibility == View.VISIBLE) { spot.fadeOut(); hideKeyboard(spotIn) } }

    private fun hideKeyboard(v: View) { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0) }

    /** Apps first, then mintUI files, then a web search through the browser Android has set. */
    private fun runSpot(q: String) {
        spotList.removeAllViews(); if (q.isBlank()) return
        val rows = ArrayList<Triple<String, String, (View) -> Unit>>()
        repo.apps.filter { it.label.contains(q, true) }.take(6).forEach { e -> rows.add(Triple(e.label, "App", { v: View -> closeSpot(); repo.launch(e, v) })) }
        suite.search(q).forEach { f -> rows.add(Triple(f.name, "File", { _: View -> closeSpot(); suite.openPath(f) })) }
        rows.add(Triple("Search the web for \"$q\"", "Web", { _: View -> closeSpot(); webSearch(q) }))
        for ((t, kind, f) in rows.take(12)) spotList.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(12)); setOnClickListener { f(it) }
            addView(label(t, 15f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(label(kind, 11f).apply { alpha = 0.6f })
        })
    }

    private fun webSearch(q: String) {
        try { startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, q)) }
        catch (e: Exception) { suite.openWeb(q) }
    }

    private fun openSystem(action: String) { try { startActivity(Intent(action)) } catch (e: Exception) { } }

    // ---------------------------------------------------------------- lifecycle and navigation

    override fun onResume() {
        super.onResume()
        resumed = true
        GlassHost.overlay = root
        // mintUI Settings runs in its own task: pick up what changed there.
        if (dirty) { dirty = false; Theme.load(this); refreshHome(); refreshDock() }
        greet?.text = greetingText()
        updateDots()
        if (NotifService.instance == null && hasNotificationAccess(this))
            NotificationListenerService.requestRebind(ComponentName(this, NotifService::class.java))
        if (!prefs.getBoolean("setup", false) && !setupOpen) { setupOpen = true; showSetup(this, root, prefs, suite) { setupOpen = false; refreshHome() } }
    }

    override fun onPause() { super.onPause(); resumed = false }

    override fun onDestroy() { repo.stop(); prefs.unregisterOnSharedPreferenceChangeListener(prefsWatch); Notifs.onCounts = null; super.onDestroy() }

    /** Home pressed. From another app: just show home. Already on home: close what is open, else go to the first page. */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        val wasHome = resumed && hasWindowFocus()
        if (Popups.dismiss()) return
        if (spot.visibility == View.VISIBLE || pad.visibility == View.VISIBLE) { closeSpot(); closeLibrary(); return }
        if (wasHome) homeScroll.smoothScrollTo(0, 0) else homeScroll.scrollTo(0, 0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Home is the bottom of the stack: Back only closes what is open on it.
        if (Popups.dismiss()) return
        if (spot.visibility == View.VISIBLE) closeSpot() else if (pad.visibility == View.VISIBLE) closeLibrary()
    }

    override fun onKeyDown(k: Int, e: KeyEvent?): Boolean {
        if (k == KeyEvent.KEYCODE_SEARCH) { openSpot(); return true }
        return super.onKeyDown(k, e)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            homeStartX = homeScroll.scrollX
            homeStartPage = Math.round(homeScroll.scrollX / maxOf(1, homeScroll.width).toFloat())
        }
        return super.dispatchTouchEvent(e)
    }

    // The manifest handles rotation and resizing, so the activity is not restarted: lay out again.
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        refreshHome(); refreshDock()
    }
}
