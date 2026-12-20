package cz.mintos.launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun shade(c: Int, f: Float) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

/** A white pill button for the coloured status card. */
private fun Context.pill(label: String, click: () -> Unit) = tv(label, 15f, 0xFF1B6F5A.toInt()).apply {
    gravity = Gravity.CENTER; typeface = Theme.bold; setPadding(dpi(20), dpi(10), dpi(20), dpi(10))
    background = round(Color.WHITE, 22); setOnClickListener { click() }
}

/** A card of "what's new" items. A note is split at its first colon into a title and a description. */
private fun Context.featureCard(title: String, notes: List<String>): LinearLayout {
    val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(16), dpi(18), dpi(16)); background = round(Theme.card, 20) }
    c.addView(tv(title, 17f).apply { typeface = Theme.bold })
    val glyphs = listOf("✦", "◉", "▣", "◆", "❖", "✚")
    val tint = (Theme.accent and 0x00FFFFFF) or 0x22000000
    notes.forEachIndexed { i, note ->
        val cut = note.indexOf(':')
        val head = if (cut > 0) note.substring(0, cut) else note
        val body = if (cut > 0) note.substring(cut + 1).trim() else ""
        val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(12), 0, 0) }
        line.addView(tv(glyphs[i % glyphs.size], 18f, Theme.accent).apply { gravity = Gravity.CENTER; background = round(tint, 12) },
            LinearLayout.LayoutParams(dpi(44), dpi(44)).apply { marginEnd = dpi(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(head, 14f).apply { typeface = Theme.bold })
        if (body.isNotEmpty()) texts.addView(tv(body, 12.5f, 0x99888888.toInt()).apply { setPadding(0, dpi(2), 0, 0) })
        line.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(line)
    }
    return c
}

/**
 * Settings > Software Update, laid out like the MIUI update screen: the logo and version first,
 * then a status card, what's new and the version history. [rerender] redraws the page when a check or download changes state.
 */
fun Context.softwareUpdatePage(rerender: () -> Unit): View {
    Updates.onChange = rerender
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dpi(4), 0, dpi(12)) }
    fun place(v: View, top: Int = 14) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(top) })
    val accent = Theme.accent
    val dim = 0x99888888.toInt()

    // Header: the UI 5 logo for system updates, the wordmark, then the big version number
    col.addView(ImageView(this).apply { setImageResource(R.drawable.logo_ui5) }, LinearLayout.LayoutParams(dpi(104), dpi(104)).apply { topMargin = dpi(8) })
    col.addView(ImageView(this).apply { setImageResource(if (Theme.dark) R.drawable.wordmark_light else R.drawable.wordmark_dark) }, LinearLayout.LayoutParams(dpi(170), dpi(44)).apply { topMargin = dpi(10) })
    col.addView(tv(Release.VERSION, 64f, accent).apply { typeface = Theme.bold; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2))
    col.addView(tv("${Release.NAME}  ·  build ${BuildConfig.VERSION_CODE}", 13f, dim).apply { gravity = Gravity.CENTER })

    // Status card in the accent colour
    val phase = Updates.phase
    val pending = Updates.latest?.takeIf { it.code > BuildConfig.VERSION_CODE }
    val headline = when (phase) {
        UpdatePhase.NOT_CONFIGURED -> "Updates are not set up"
        UpdatePhase.IDLE -> "Check for updates"
        UpdatePhase.CHECKING -> "Checking for updates…"
        UpdatePhase.UP_TO_DATE -> "Your mintUI is up to date"
        UpdatePhase.AVAILABLE -> "Version ${pending?.name ?: Updates.latest?.name} is available"
        UpdatePhase.DOWNLOADING -> "Downloading update"
        UpdatePhase.INSTALLING -> "Installing update"
        UpdatePhase.NEEDS_INSTALL_PERMISSION -> "Allow app installs first"
        UpdatePhase.FAILED -> "Something went wrong"
    }
    val busy = phase == UpdatePhase.CHECKING || phase == UpdatePhase.DOWNLOADING || phase == UpdatePhase.INSTALLING
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(18), dpi(20), dpi(18))
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(accent, shade(accent, 0.62f))).apply { cornerRadius = dpi(24).toFloat() }
    }
    card.addView(tv(headline, 21f, Color.WHITE).apply { typeface = Theme.bold })
    if (Updates.message.isNotBlank()) card.addView(tv(Updates.message, 13f, Color.WHITE).apply { alpha = 0.92f; setPadding(0, dpi(4), 0, 0) })
    val last = getSharedPreferences("mintde", Context.MODE_PRIVATE).getLong("upd_last", 0L)
    card.addView(tv(if (last > 0) "Last checked ${SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(last))}" else "Never checked", 12f, Color.WHITE)
        .apply { alpha = 0.75f; setPadding(0, dpi(6), 0, 0) })
    val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(14), 0, 0) }
    if (phase != UpdatePhase.NOT_CONFIGURED) actions.addView(pill("Check for updates") { if (!busy) Updates.check(this) },
        LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dpi(10) })
    if (pending != null && !busy) actions.addView(pill("Download and install") { Updates.install(this) }, LinearLayout.LayoutParams(-2, -2))
    if (phase == UpdatePhase.NEEDS_INSTALL_PERMISSION) actions.addView(pill("Allow installs") { Updates.allowInstalls(this) }, LinearLayout.LayoutParams(-2, -2))
    card.addView(actions)
    // Stable or Preview: the preview is the newest build from the GitHub "preview" pre-release
    place(row("Update channel", "Stable is tested. Preview is the newest build, for testing.").also {
        it.addView(segmented(listOf("Stable", "Preview"), Updates.channel(this)) { i -> Updates.setChannel(this, i) })
    }, 22)
    place(card, 14)

    // What's new: the pending update, otherwise the installed version
    val history = try { Updates.history(this) } catch (e: Exception) { emptyList() }
    val shown = pending ?: history.firstOrNull { it.code == BuildConfig.VERSION_CODE }
    if (shown != null) place(featureCard("What's new in ${shown.name}", shown.notes))

    // Version history
    val hist = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(16), dpi(18), dpi(16)); background = round(Theme.card, 20) }
    hist.addView(tv("Version history", 17f).apply { typeface = Theme.bold })
    for (r in history) {
        val installed = if (r.code == BuildConfig.VERSION_CODE) "  ·  installed" else ""
        hist.addView(tv("${r.name}  ·  ${r.date.ifBlank { "date not recorded" }}$installed", 14f).apply { typeface = Theme.bold; setPadding(0, dpi(12), 0, 0) })
        for (n in r.notes) hist.addView(tv("•  $n", 13f).apply { setPadding(0, dpi(3), 0, 0) })
    }
    place(hist)
    return col
}
