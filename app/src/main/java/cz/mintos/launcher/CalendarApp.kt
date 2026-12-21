package cz.mintos.launcher

import android.Manifest
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.CalendarContract
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val CALENDAR_REQUEST = 41
private const val HOUR_DP = 56
private const val GUTTER_DP = 46

/** An event: start and end in milliseconds, and whether it lasts all day. */
private data class CalEvent(val start: Long, val end: Long, val allDay: Boolean, val title: String)

private enum class CalView { Year, Month, Week, Day }

private fun cal(ms: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ms }

private fun startOfDay(ms: Long): Long = cal(ms).apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun sameDay(a: Long, b: Long): Boolean = startOfDay(a) == startOfDay(b)

private fun addDays(ms: Long, n: Int): Long = cal(ms).apply { add(Calendar.DAY_OF_MONTH, n) }.timeInMillis

private fun minuteOfDay(ms: Long): Int = cal(ms).let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

private fun daysIn(y: Int, m: Int): Int = Calendar.getInstance().apply { set(y, m, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)

private fun tintOf(color: Int, alpha: Int): Int = (alpha shl 24) or (color and 0xFFFFFF)

private fun accentDot(): GradientDrawable = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Theme.accent) }

/** Events between two instants, from the system calendar. Empty until calendar access is allowed. */
private fun readEvents(c: Context, from: Long, to: Long): List<CalEvent> {
    if (!AppAccess.has(c, Manifest.permission.READ_CALENDAR)) return emptyList()
    val out = ArrayList<CalEvent>()
    try {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath(from.toString()).appendPath(to.toString()).build()
        val columns = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY)
        c.contentResolver.query(uri, columns, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { cur ->
            while (cur.moveToNext()) {
                val begin = cur.getLong(1)
                val end = cur.getLong(2).coerceAtLeast(begin + 60_000L)
                out.add(CalEvent(begin, end, cur.getInt(3) == 1, cur.getString(0) ?: "(No title)"))
            }
        }
    } catch (e: Exception) {
        // The calendar provider is missing or refused the query, so show no events.
    }
    return out
}

/** The Calendar app: a year, a month, a week or a day. Opens on today. */
fun Context.calendarWindow(): View {
    val firstDow = Calendar.getInstance().firstDayOfWeek
    val names = DateFormatSymbols.getInstance(Locale.getDefault())
    val grey = 0x99888888.toInt()
    var view = CalView.Month
    var anchor = System.currentTimeMillis()
    var refresh: () -> Unit = {}

    fun fmt(pattern: String, ms: Long): String = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
    fun capital(s: String): String = s.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    fun startOfWeek(ms: Long): Long {
        val c = cal(startOfDay(ms))
        c.add(Calendar.DAY_OF_MONTH, -((c.get(Calendar.DAY_OF_WEEK) - firstDow + 7) % 7))
        return c.timeInMillis
    }
    fun hasAccess(): Boolean = AppAccess.has(this, Manifest.permission.READ_CALENDAR)

    val title = tv("", 30f).apply { typeface = Theme.bold }
    val sub = tv("", 14f, dimText)
    val body = FrameLayout(this)
    val switchRow = LinearLayout(this).apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dpi(4), 0, dpi(10)) }
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(4), dpi(16), dpi(10)); setBackgroundColor(Theme.bg) }

    fun accessNote(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpi(4), 0, dpi(4), dpi(10))
        if (!hasAccess()) {
            addView(tv("Allow calendar access to see your events here.", 13f, grey))
            addView(ui5Pill("Allow calendar access", true) {
                AppAccess.ask(this@calendarWindow, Manifest.permission.READ_CALENDAR, CALENDAR_REQUEST)
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dpi(6) })
        }
    }

    fun monthCard(y: Int, m: Int, compact: Boolean, counts: Map<Int, Int>, onTap: (() -> Unit)?, onDay: ((Int) -> Unit)?): LinearLayout {
        val now = cal(System.currentTimeMillis())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(12), dpi(10), dpi(12), dpi(10))
            background = round(Theme.card, 16)
            if (onTap != null) setOnClickListener { UISounds.play("tap"); onTap() }
        }
        if (compact) card.addView(tv(capital(names.months[m]), 15f).apply { typeface = Theme.bold; setPadding(0, 0, 0, dpi(6)) })
        val first = Calendar.getInstance().apply { set(y, m, 1) }
        val offset = (first.get(Calendar.DAY_OF_WEEK) - firstDow + 7) % 7
        val days = daysIn(y, m)
        val header = LinearLayout(this)
        for (i in 0 until 7) {
            val dow = (firstDow - 1 + i) % 7 + 1
            header.addView(tv(names.shortWeekdays[dow].take(if (compact) 1 else 2), if (compact) 9f else 11f, grey).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        card.addView(header)
        for (week in 0 until 6) {
            val line = LinearLayout(this)
            for (col in 0 until 7) {
                val day = week * 7 + col - offset + 1
                val inMonth = day in 1..days
                val dow = (firstDow - 1 + col) % 7 + 1
                val today = y == now.get(Calendar.YEAR) && m == now.get(Calendar.MONTH) && day == now.get(Calendar.DAY_OF_MONTH)
                val size = if (compact) 18 else 30
                val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
                val ink = when {
                    today -> Color.WHITE
                    dow == Calendar.SUNDAY -> Theme.accent
                    else -> Theme.fg
                }
                cell.addView(tv(if (inMonth) day.toString() else "", if (compact) 10f else 15f, ink).apply {
                    gravity = Gravity.CENTER
                    if (today) { typeface = Theme.bold; background = accentDot() }
                }, LinearLayout.LayoutParams(dpi(size), dpi(size)))
                if (!compact && inMonth && (counts[day] ?: 0) > 0) {
                    cell.addView(View(this).apply { background = accentDot() }, LinearLayout.LayoutParams(dpi(5), dpi(5)).apply { topMargin = dpi(3) })
                }
                if (!compact && inMonth && onDay != null) cell.setOnClickListener { UISounds.play("tap"); onDay(day) }
                line.addView(cell, LinearLayout.LayoutParams(0, dpi(if (compact) 22 else 56), 1f))
            }
            card.addView(line)
        }
        return card
    }

    fun yearView(): View {
        val year = cal(anchor).get(Calendar.YEAR)
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (row in 0 until 4) {
            val line = LinearLayout(this)
            for (col in 0 until 3) {
                val m = row * 3 + col
                line.addView(monthCard(year, m, true, emptyMap(), {
                    anchor = cal(anchor).apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.MONTH, m) }.timeInMillis
                    view = CalView.Month
                    refresh()
                }, null), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dpi(6), dpi(6), dpi(6), dpi(6)) })
            }
            grid.addView(line, LinearLayout.LayoutParams(-1, -2))
        }
        return ScrollView(this).apply { addView(grid) }
    }

    /** The events as a list, or the reason there are none. */
    fun agenda(events: List<CalEvent>, empty: String, pattern: String): View {
        if (!hasAccess()) return accessNote()
        if (events.isEmpty()) return tv(empty, 13f, grey).apply { setPadding(dpi(4), dpi(8), 0, 0) }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(Theme.card, 16)
            setPadding(dpi(6), dpi(4), dpi(6), dpi(4))
        }
        for (e in events) {
            panel.addView(ui5Row(null, e.title, fmt(pattern, e.start) + "  ·  " + (if (e.allDay) "All day" else fmt("HH:mm", e.start)), null))
        }
        return panel
    }

    fun monthView(): View {
        val c = cal(anchor)
        val year = c.get(Calendar.YEAR)
        val month = c.get(Calendar.MONTH)
        val first = Calendar.getInstance().apply { set(year, month, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val next = cal(first).apply { add(Calendar.MONTH, 1) }.timeInMillis
        val events = readEvents(this, first, next).filter { cal(it.start).get(Calendar.MONTH) == month }
        val counts = events.groupBy { cal(it.start).get(Calendar.DAY_OF_MONTH) }.mapValues { it.value.size }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(monthCard(year, month, false, counts, null) { day ->
            anchor = cal(first).apply { set(Calendar.DAY_OF_MONTH, day) }.timeInMillis
            view = CalView.Day
            refresh()
        })
        col.addView(agenda(events, "No events this month.", "d MMM"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
        return ScrollView(this).apply { addView(col) }
    }

    fun hourLabels(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        for (h in 0 until 24) {
            addView(tv("%02d:00".format(h), 10f, grey).apply { gravity = Gravity.END; setPadding(0, dpi(2), dpi(6), 0) },
                LinearLayout.LayoutParams(-1, dpi(HOUR_DP)))
        }
    }

    /** One day as a column of hours, with timed events placed at their start and end. */
    fun dayColumn(day: Long, events: List<CalEvent>, isToday: Boolean, now: Long): View {
        val hourPx = dpi(HOUR_DP)
        val col = FrameLayout(this)
        for (h in 0 until 24) {
            col.addView(View(this).apply { setBackgroundColor(0x22888888) }, FrameLayout.LayoutParams(-1, dpi(1)).apply { topMargin = h * hourPx })
        }
        for (e in events) {
            if (!sameDay(e.start, day)) continue
            val startMin = minuteOfDay(e.start)
            val endMin = if (sameDay(e.end, day)) minuteOfDay(e.end) else 24 * 60
            val top = startMin * hourPx / 60
            val height = maxOf(dpi(24), (endMin - startMin).coerceAtLeast(30) * hourPx / 60)
            col.addView(tv(fmt("HH:mm", e.start) + "\n" + e.title, 10f).apply {
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dpi(6), dpi(4), dpi(6), dpi(4))
                background = round(tintOf(Theme.accent, 0x44), 8)
            }, FrameLayout.LayoutParams(-1, height).apply { topMargin = top; leftMargin = dpi(4); rightMargin = dpi(4) })
        }
        if (isToday) {
            col.addView(View(this).apply { setBackgroundColor(Theme.accent) },
                FrameLayout.LayoutParams(-1, dpi(2)).apply { topMargin = minuteOfDay(now) * hourPx / 60 })
        }
        return col
    }

    fun scrollToHour(scroll: ScrollView, ms: Long) {
        val y = (cal(ms).get(Calendar.HOUR_OF_DAY) - 2).coerceAtLeast(0) * dpi(HOUR_DP)
        scroll.post { scroll.scrollTo(0, y) }
    }

    fun allDayChip(e: CalEvent): TextView = tv(e.title, 10f).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dpi(4), dpi(2), dpi(4), dpi(2))
        background = round(tintOf(Theme.accent, 0x44), 6)
    }

    fun weekView(): View {
        val start = startOfWeek(anchor)
        val events = readEvents(this, start, addDays(start, 7))
        val now = System.currentTimeMillis()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(accessNote())
        // The day names and the all-day strip stay on top; the hours scroll underneath them.
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.bg) }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(View(this), LinearLayout.LayoutParams(dpi(GUTTER_DP), 0))
        for (d in 0 until 7) {
            val day = addDays(start, d)
            val today = sameDay(day, now)
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dpi(4), 0, dpi(6)) }
            cell.addView(tv(fmt("EEE", day), 11f, grey).apply { gravity = Gravity.CENTER })
            cell.addView(tv(cal(day).get(Calendar.DAY_OF_MONTH).toString(), 16f, if (today) Color.WHITE else Theme.fg).apply {
                gravity = Gravity.CENTER
                typeface = Theme.bold
                if (today) background = accentDot()
            }, LinearLayout.LayoutParams(dpi(30), dpi(30)))
            header.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
        top.addView(header, LinearLayout.LayoutParams(-1, dpi(64)))
        val allDay = events.filter { it.allDay }
        if (allDay.isNotEmpty()) {
            val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            strip.addView(View(this), LinearLayout.LayoutParams(dpi(GUTTER_DP), 0))
            for (d in 0 until 7) {
                val day = addDays(start, d)
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(2), 0, dpi(2), 0) }
                for (e in allDay.filter { sameDay(it.start, day) }.take(2)) col.addView(allDayChip(e))
                strip.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            }
            top.addView(strip)
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        grid.addView(hourLabels(), LinearLayout.LayoutParams(dpi(GUTTER_DP), dpi(HOUR_DP) * 24))
        for (d in 0 until 7) {
            val day = addDays(start, d)
            grid.addView(dayColumn(day, events.filter { !it.allDay }, sameDay(day, now), now), LinearLayout.LayoutParams(0, dpi(HOUR_DP) * 24, 1f))
        }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(grid) }
        val frame = FrameLayout(this)
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        frame.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        top.post { scroll.setPadding(0, top.height, 0, 0) }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        scrollToHour(scroll, now)
        return root
    }

    fun dayView(): View {
        val day = startOfDay(anchor)
        val events = readEvents(this, day, addDays(day, 1))
        val now = System.currentTimeMillis()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(accessNote())
        val allDay = events.filter { it.allDay }
        if (allDay.isNotEmpty()) {
            val strip = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(GUTTER_DP), 0, 0, dpi(8)) }
            for (e in allDay.take(3)) strip.addView(allDayChip(e), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dpi(4) })
            root.addView(strip)
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        grid.addView(hourLabels(), LinearLayout.LayoutParams(dpi(GUTTER_DP), dpi(HOUR_DP) * 24))
        grid.addView(dayColumn(day, events.filter { !it.allDay }, sameDay(day, now), now), LinearLayout.LayoutParams(0, dpi(HOUR_DP) * 24, 1f))
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(grid) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        scrollToHour(scroll, now)
        return root
    }

    fun render() {
        body.removeAllViews()
        switchRow.removeAllViews()
        val c = cal(anchor)
        when (view) {
            CalView.Year -> {
                title.text = c.get(Calendar.YEAR).toString()
                sub.text = "Tap a month to open it"
                body.addView(yearView(), FrameLayout.LayoutParams(-1, -1))
            }
            CalView.Month -> {
                title.text = capital(names.months[c.get(Calendar.MONTH)])
                sub.text = c.get(Calendar.YEAR).toString()
                body.addView(monthView(), FrameLayout.LayoutParams(-1, -1))
            }
            CalView.Week -> {
                val s = startOfWeek(anchor)
                title.text = fmt("d MMM", s) + " – " + fmt("d MMM", addDays(s, 6))
                sub.text = c.get(Calendar.YEAR).toString()
                body.addView(weekView(), FrameLayout.LayoutParams(-1, -1))
            }
            CalView.Day -> {
                title.text = capital(fmt("EEEE", anchor))
                sub.text = fmt("d MMMM yyyy", anchor)
                body.addView(dayView(), FrameLayout.LayoutParams(-1, -1))
            }
        }
        switchRow.addView(segmented(listOf("Year", "Month", "Week", "Day"), view.ordinal) { i ->
            view = CalView.values()[i]
            refresh()
        })
    }
    refresh = { render() }

    fun step(delta: Int) {
        anchor = cal(anchor).apply {
            when (view) {
                CalView.Year -> add(Calendar.YEAR, delta)
                CalView.Month -> add(Calendar.MONTH, delta)
                CalView.Week -> add(Calendar.DAY_OF_MONTH, 7 * delta)
                CalView.Day -> add(Calendar.DAY_OF_MONTH, delta)
            }
        }.timeInMillis
        render()
    }

    val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    titles.addView(title)
    titles.addView(sub)
    head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
    val nav = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    nav.addView(mintIconButton(R.drawable.k_back, "Previous") { step(-1) }, LinearLayout.LayoutParams(dpi(40), dpi(40)))
    nav.addView(tv("Today", 15f, Theme.accent).apply { typeface = Theme.bold; setPadding(dpi(12), dpi(8), dpi(12), dpi(8)); foreground = ripple(); setOnClickListener { anchor = System.currentTimeMillis(); render() } })
    nav.addView(mintIconButton(R.drawable.k_chevron, "Next") { step(1) }, LinearLayout.LayoutParams(dpi(40), dpi(40)))
    // New events go through Android's calendar app (CalendarContract), so they sync with the phone's accounts.
    nav.addView(mintIconButton(R.drawable.k_add, "New event", Color.WHITE, Theme.accent) {
        val day = if (view == CalView.Day) anchor else System.currentTimeMillis()
        try { startActivity(android.content.Intent(android.content.Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI)
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, day)) }
        catch (e: Exception) { android.widget.Toast.makeText(this, "No calendar app to add events", android.widget.Toast.LENGTH_SHORT).show() }
    }, LinearLayout.LayoutParams(dpi(40), dpi(40)).apply { marginStart = dpi(8) })
    root.addView(nav, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END })
    root.addView(head, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dpi(8) })
    root.addView(switchRow, LinearLayout.LayoutParams(-1, -2))
    root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
    AppAccess.onResult = { render() }
    render()
    return root
}
