package cz.mintos.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ------------------------------------------------------------------ Weather

data class HourForecast(val time: String, val temp: Int, val code: Int)
data class DayForecast(val date: String, val code: Int, val hi: Int, val lo: Int)
data class Forecast(
    val city: String, val temp: Int, val feels: Int, val code: Int, val day: Boolean,
    val humidity: Int, val wind: Int, val pressure: Int, val updated: String,
    val hours: List<HourForecast>, val days: List<DayForecast>
)

/** Open-Meteo forecast (no account, no key). Only the chosen city's coordinates are sent. */
object WeatherService {
    @Volatile var last: Forecast? = null
    private val main = Handler(Looper.getMainLooper())

    private fun url(lat: Float, lon: Float) = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,surface_pressure,weather_code,is_day" +
        "&hourly=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=7"

    /** Fetches in the background; [done] runs on the main thread with null when the service cannot be reached. */
    fun fetch(city: String, lat: Float, lon: Float, done: (Forecast?) -> Unit) {
        Thread {
            val f = try { parse(city, read(url(lat, lon))) } catch (e: Exception) { null }
            if (f != null) last = f
            main.post { done(f) }
        }.start()
    }

    private fun read(address: String): JSONObject {
        val c = URL(address).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
    }

    private fun r(d: Double) = Math.round(d).toInt()

    private fun parse(city: String, j: JSONObject): Forecast {
        val cur = j.getJSONObject("current")
        val now = cur.getString("time")                       // local time, e.g. 2026-12-20T22:45
        val nowHour = now.substring(0, 13) + ":00"
        val h = j.getJSONObject("hourly")
        val ht = h.getJSONArray("time"); val htemp = h.getJSONArray("temperature_2m"); val hcode = h.getJSONArray("weather_code")
        val hours = ArrayList<HourForecast>()
        for (i in 0 until ht.length()) {
            val t = ht.getString(i)
            if (t >= nowHour && hours.size < 12) hours.add(HourForecast(t.substring(11, 16), r(htemp.getDouble(i)), hcode.getInt(i)))
        }
        val d = j.getJSONObject("daily")
        val dt = d.getJSONArray("time"); val dc = d.getJSONArray("weather_code")
        val dmax = d.getJSONArray("temperature_2m_max"); val dmin = d.getJSONArray("temperature_2m_min")
        val days = (0 until dt.length()).map { DayForecast(dt.getString(it), dc.getInt(it), r(dmax.getDouble(it)), r(dmin.getDouble(it))) }
        return Forecast(
            city = city, temp = r(cur.getDouble("temperature_2m")), feels = r(cur.getDouble("apparent_temperature")),
            code = cur.getInt("weather_code"), day = cur.getInt("is_day") == 1,
            humidity = r(cur.getDouble("relative_humidity_2m")), wind = r(cur.getDouble("wind_speed_10m")),
            pressure = r(cur.getDouble("surface_pressure")), updated = now.substring(11, 16),
            hours = hours, days = days
        )
    }
}

fun wxEmoji(code: Int, day: Boolean = true): String = when (code) {
    0 -> if (day) "☀️" else "🌙"
    1, 2 -> if (day) "🌤️" else "☁️"
    3 -> "☁️"
    45, 48 -> "🌫️"
    in 51..57 -> "🌦️"
    in 61..67, in 80..82 -> "🌧️"
    in 71..77, 85, 86 -> "🌨️"
    in 95..99 -> "⛈️"
    else -> "🌡️"
}

fun wxText(code: Int): String = when (code) {
    0 -> "Clear"
    1 -> "Mostly clear"
    2 -> "Partly cloudy"
    3 -> "Overcast"
    45, 48 -> "Fog"
    in 51..57 -> "Drizzle"
    in 61..67, in 80..82 -> "Rain"
    in 71..77, 85, 86 -> "Snow"
    in 95..99 -> "Thunderstorm"
    else -> "Unknown"
}

/** Sky gradient (top, bottom) for the weather window, by condition and day or night. */
fun skyColors(code: Int, day: Boolean): IntArray = when {
    !day -> intArrayOf(0xFF1A1F4A.toInt(), 0xFF080B22.toInt())
    code == 0 || code == 1 -> intArrayOf(0xFF2F7FE0.toInt(), 0xFF8CCBFF.toInt())
    code == 2 || code == 3 -> intArrayOf(0xFF5F7FA3.toInt(), 0xFFB8C9DB.toInt())
    code == 45 || code == 48 -> intArrayOf(0xFF7E8A96.toInt(), 0xFFC4CCD4.toInt())
    code in 51..67 || code in 80..82 -> intArrayOf(0xFF37506E.toInt(), 0xFF7C97B5.toInt())
    code in 71..77 || code == 85 || code == 86 -> intArrayOf(0xFF7D92AB.toInt(), 0xFFD3DEEC.toInt())
    code in 95..99 -> intArrayOf(0xFF262B47.toInt(), 0xFF566080.toInt())
    else -> intArrayOf(0xFF4A7DBF.toInt(), 0xFF9BC3E8.toInt())
}

private fun dayName(isoDate: String): String = try {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate)?.let { SimpleDateFormat("EEE", Locale.getDefault()).format(it) } ?: isoDate
} catch (e: Exception) { isoDate }

/** The Weather app: a large current view, next hours, a 7-day range chart and details, on a sky-coloured background. */
fun Context.weatherWindow(prefs: SharedPreferences): View {
    val root = FrameLayout(this)
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(22), dpi(18), dpi(22), dpi(22)) }
    root.addView(ScrollView(this).apply { addView(col) }, FrameLayout.LayoutParams(-1, -1))
    val city = prefs.getString("wcity", "Prague") ?: "Prague"
    val lat = prefs.getFloat("wlat", 50.0755f); val lon = prefs.getFloat("wlon", 14.4378f)

    fun txt(t: String, sp: Float, alpha: Float = 1f, bold: Boolean = false) = tv(t, sp, Color.WHITE).apply {
        this.alpha = alpha; if (bold) typeface = Theme.bold
    }
    fun glassCard() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(14), dpi(16), dpi(14)); glass(22, 0x33FFFFFF) }
    fun gap(v: View, top: Int = 12) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(top) })

    fun render(f: Forecast?, failed: Boolean) {
        col.removeAllViews()
        val sky = if (f != null) skyColors(f.code, f.day) else skyColors(0, true)
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, sky)

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(txt(city, 20f, 1f, true))
        titles.addView(txt(if (f != null) "Updated ${f.updated}" else if (failed) "Offline" else "Loading…", 12f, 0.8f))
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(chip("Refresh") { WeatherService.fetch(city, lat, lon) { res -> render(res, res == null) } })
        col.addView(head)

        if (f == null) {
            col.addView(txt(if (failed) "Couldn't load the forecast. Check the connection and tap Refresh." else "Loading the forecast…", 16f, 0.9f)
                .apply { setPadding(0, dpi(48), 0, 0) })
            return
        }

        col.addView(txt("${f.temp}°", 104f).apply { typeface = Theme.reg; setPadding(0, dpi(10), 0, 0) })
        col.addView(txt("${wxEmoji(f.code, f.day)}  ${wxText(f.code)}", 22f, 1f, true))
        val today = f.days.firstOrNull()
        col.addView(txt(buildString {
            if (today != null) append("H:${today.hi}°  L:${today.lo}°  ·  ")
            append("Feels like ${f.feels}°")
        }, 15f, 0.9f))

        if (f.hours.isNotEmpty()) {
            val hc = glassCard()
            hc.addView(txt("NEXT HOURS", 11f, 0.8f, true))
            val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(8), 0, 0) }
            for (hr in f.hours) strip.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dpi(9), 0, dpi(9), 0)
                addView(txt(hr.time, 12f, 0.9f)); addView(txt(wxEmoji(hr.code), 24f)); addView(txt("${hr.temp}°", 16f, 1f, true))
            })
            hc.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
            gap(hc)
        }

        if (f.days.isNotEmpty()) {
            val wc = glassCard()
            wc.addView(txt("7-DAY FORECAST", 11f, 0.8f, true))
            val wMin = f.days.minOf { it.lo }; val wMax = f.days.maxOf { it.hi }
            val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            for (d in f.days) {
                val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(9), 0, 0) }
                row.addView(txt(if (d.date == todayIso) "Today" else dayName(d.date), 15f, 1f, true), LinearLayout.LayoutParams(dpi(64), -2))
                row.addView(txt(wxEmoji(d.code), 18f), LinearLayout.LayoutParams(dpi(34), -2))
                row.addView(txt("${d.lo}°", 14f, 0.7f), LinearLayout.LayoutParams(dpi(36), -2).apply { marginEnd = dpi(6) })
                val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                bar.addView(View(this), LinearLayout.LayoutParams(0, dpi(5), (d.lo - wMin).toFloat()))
                bar.addView(View(this).apply { background = round(0xDDFFFFFF.toInt(), 3) }, LinearLayout.LayoutParams(0, dpi(5), (d.hi - d.lo).coerceAtLeast(1).toFloat()))
                bar.addView(View(this), LinearLayout.LayoutParams(0, dpi(5), (wMax - d.hi).toFloat()))
                row.addView(bar, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(txt("${d.hi}°", 14f, 1f, true), LinearLayout.LayoutParams(dpi(36), -2).apply { marginStart = dpi(6) })
                wc.addView(row)
            }
            gap(wc)
        }

        fun detail(label: String, value: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(14), dpi(16), dpi(14)); glass(20, 0x33FFFFFF)
            addView(txt(label, 12f, 0.8f, true)); addView(txt(value, 24f, 1f, false).apply { typeface = Theme.reg; setPadding(0, dpi(4), 0, 0) })
        }
        val pairs = listOf(
            detail("HUMIDITY", "${f.humidity}%") to detail("WIND", "${f.wind} km/h"),
            detail("FEELS LIKE", "${f.feels}°") to detail("PRESSURE", "${f.pressure} hPa")
        )
        for ((left, right) in pairs) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            line.addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dpi(6) })
            line.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dpi(6) })
            gap(line, 10)
        }
        gap(txt("Weather data by Open-Meteo.com", 11f, 0.7f), 14)
    }

    render(WeatherService.last?.takeIf { it.city == city }, false)
    WeatherService.fetch(city, lat, lon) { render(it, it == null) }
    return root
}

// ------------------------------------------------------------------ Check

enum class CheckLevel { OK, WARN, FAIL }
data class CheckItem(val title: String, val detail: String, val level: CheckLevel)

/** Runs quick checks on a background thread and returns the results on the main thread. */
object Checks {
    private val main = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    fun run(ctx: Context, done: (List<CheckItem>) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val out = ArrayList<CheckItem>()

            val bat = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = (bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
            val pct = if (level >= 0) level * 100 / scale else -1
            val status = bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            out.add(CheckItem("Battery", if (pct < 0) "Unknown" else "$pct%" + (if (charging) ", charging" else ""),
                when {
                    pct < 0 -> CheckLevel.WARN
                    pct < 15 && !charging -> CheckLevel.FAIL
                    pct < 25 && !charging -> CheckLevel.WARN
                    else -> CheckLevel.OK
                }))

            val st = StatFs(Environment.getDataDirectory().path)
            val freeGb = st.availableBytes / 1073741824.0
            out.add(CheckItem("Storage", String.format(Locale.US, "%.1f GB free", freeGb),
                when { freeGb < 0.5 -> CheckLevel.FAIL; freeGb < 2.0 -> CheckLevel.WARN; else -> CheckLevel.OK }))

            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
            val availMb = mi.availMem / 1048576; val totalMb = mi.totalMem / 1048576
            out.add(CheckItem("Memory", "$availMb MB free of $totalMb MB",
                if (availMb < 300) CheckLevel.WARN else CheckLevel.OK))

            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val online = cm.activeNetworkInfo?.isConnected == true
            out.add(CheckItem("Network", if (online) "Connected" else "No connection", if (online) CheckLevel.OK else CheckLevel.FAIL))

            if (online) {
                val t0 = System.currentTimeMillis()
                val reach = try {
                    (URL("https://api.open-meteo.com/v1/forecast?latitude=50&longitude=14&current=temperature_2m")
                        .openConnection() as HttpURLConnection).apply { connectTimeout = 6000; readTimeout = 6000 }.inputStream.close()
                    true
                } catch (e: Exception) { false }
                val ms = System.currentTimeMillis() - t0
                out.add(CheckItem("Weather service", if (reach) "Reachable, $ms ms" else "Not reachable",
                    if (reach) CheckLevel.OK else CheckLevel.WARN))
            }

            out.add(CheckItem("Software updates",
                if (BuildConfig.UPDATE_URL.isBlank()) "Not set up in this build" else "Update server configured",
                if (BuildConfig.UPDATE_URL.isBlank()) CheckLevel.WARN else CheckLevel.OK))

            val canInstall = Build.VERSION.SDK_INT < 26 || app.packageManager.canRequestPackageInstalls()
            out.add(CheckItem("Installing updates", if (canInstall) "Allowed for mintUI" else "Not allowed yet",
                if (canInstall) CheckLevel.OK else CheckLevel.WARN))

            val listening = Settings.Secure.getString(app.contentResolver, "enabled_notification_listeners")?.contains(app.packageName) == true
            out.add(CheckItem("Notifications", if (listening) "mintUI can read notifications" else "Notification access is off",
                if (listening) CheckLevel.OK else CheckLevel.WARN))

            val home = app.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            val isHome = home?.activityInfo?.packageName == app.packageName
            out.add(CheckItem("Home app", if (isHome) "mintUI is the home screen" else "Another home screen is the default",
                if (isHome) CheckLevel.OK else CheckLevel.WARN))

            // The Console app is gone, so a crash is reported here. The launcher writes it to the log at startup.
            val lastCrash = Notifs.log.firstOrNull { it.contains("Last crash") }
            val crashNow = File(app.filesDir, "crash.log").exists()
            val crashLine = lastCrash?.lines()?.firstOrNull { it.contains("Exception") || it.contains("Error") }?.trim()?.take(140)
            out.add(CheckItem("Launcher",
                when {
                    lastCrash != null -> "Last crash: " + (crashLine ?: "see the notification log")
                    crashNow -> "A crash was just recorded. Restart mintUI to see it."
                    else -> "No crashes recorded"
                },
                if (lastCrash != null || crashNow) CheckLevel.WARN else CheckLevel.OK))

            out.add(CheckItem("Version", "mintUI ${Release.VERSION} (build ${BuildConfig.VERSION_CODE})", CheckLevel.OK))

            main.post { done(out) }
        }.start()
    }
}

/** The Check app: a one-tap health check of this device and of mintUI itself. */
fun Context.checkWindow(): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(18), dpi(20), dpi(22)) }
    val scroll = ScrollView(this).apply { addView(col) }

    fun render(items: List<CheckItem>?, busy: Boolean) {
        col.removeAllViews()
        col.addView(tv("Check", 30f, Theme.fg).apply { typeface = Theme.bold })
        col.addView(tv("Battery, storage, memory, network, updates and the launcher itself.", 13f, 0x99888888.toInt()))

        val worst = items?.maxOfOrNull { it.level.ordinal } ?: -1
        val (top, bottom) = when {
            busy -> 0xFF4A6FA5.toInt() to 0xFF2C4670.toInt()
            worst == CheckLevel.FAIL.ordinal -> 0xFFE5534B.toInt() to 0xFFB53A33.toInt()
            worst == CheckLevel.WARN.ordinal -> 0xFFF2A33A.toInt() to 0xFFD9771E.toInt()
            items != null -> 0xFF2DB873.toInt() to 0xFF1E8F5A.toInt()
            else -> 0xFF4A6FA5.toInt() to 0xFF2C4670.toInt()
        }
        val summary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(16), dpi(18), dpi(16))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply { cornerRadius = dpi(22).toFloat() }
        }
        val count = items?.count { it.level != CheckLevel.OK } ?: 0
        val headline = when {
            busy -> "Checking…"
            items == null -> "Ready when you are"
            count == 0 -> "Everything looks good"
            else -> "$count thing${if (count == 1) "" else "s"} to look at"
        }
        val subline = when {
            busy -> "This takes a few seconds."
            items == null -> "Tap Check now to test this device."
            else -> "Checked at ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}"
        }
        summary.addView(tv(headline, 22f, Color.WHITE).apply { typeface = Theme.bold })
        summary.addView(tv(subline, 13f, Color.WHITE).apply { alpha = 0.9f; setPadding(0, dpi(4), 0, dpi(12)) })
        summary.addView(chip(if (items == null) "Check now" else "Check again") { if (!busy) { render(null, true); Checks.run(this) { res -> render(res, false) } } },
            LinearLayout.LayoutParams(-2, -2))
        col.addView(summary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(16) })

        items?.forEach { item ->
            val color = when (item.level) {
                CheckLevel.OK -> 0xFF2DB873.toInt()
                CheckLevel.WARN -> 0xFFF2A33A.toInt()
                CheckLevel.FAIL -> 0xFFE5534B.toInt()
            }
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(14), dpi(12), dpi(14), dpi(12)); background = round(Theme.card, 14) }
            row.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) } },
                LinearLayout.LayoutParams(dpi(12), dpi(12)).apply { marginEnd = dpi(12) })
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(tv(item.title, 15f).apply { typeface = Theme.bold })
            texts.addView(tv(item.detail, 12f, 0x99888888.toInt()))
            row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(8) })
        }
    }

    render(null, false)
    return scroll
}

// ------------------------------------------------------------------ Home screen settings

/** Settings > Home Screen: layout presets, icon size and shape, names, widgets. Changes apply at once. */
fun Context.homeSettings(prefs: SharedPreferences, onChange: () -> Unit, rerender: () -> Unit): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(8) })
    fun save(edit: SharedPreferences.Editor.() -> Unit) { prefs.edit().apply(edit).apply(); onChange() }

    add(row("Layout", "Auto follows the screen. Tablet, Phone and Desktop set the grid.").also {
        it.addView(segmented(listOf("Auto", "Tablet", "Phone", "Desktop"), prefs.getInt("layout", 0)) { i ->
            save { putInt("layout", i) }; rerender() })
    })
    add(sliderRow("Icon size", 40, (prefs.getInt("homeIcon", 0).takeIf { it > 0 } ?: 64) - 48) { p ->
        save { putInt("homeIcon", 48 + p) } })
    add(row("Icon shape", "Shape of app icons").also {
        it.addView(segmented(listOf("Squircle", "Circle", "Rounded"), prefs.getInt("iconShape", 0)) { i ->
            Theme.iconShape = i; save { putInt("iconShape", i) }; rerender() })
    })
    add(row("App names", "Show names under the home icons").also {
        it.addView(GSwitch(this, prefs.getBoolean("labels", true)) { on -> save { putBoolean("labels", on) } })
    })
    add(row("Widgets", "Clock and weather on the first page").also {
        it.addView(GSwitch(this, prefs.getBoolean("widgets", true)) { on -> save { putBoolean("widgets", on) } })
    })
    return col
}
