package cz.mintos.launcher

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the launcher takes from notifications: how many each app has, for the dots on app icons.
 * The shade, banners and replies are SystemUI's. [post] is a short message from a mintUI app (a toast).
 */
object Notifs {
    private val main = Handler(Looper.getMainLooper())
    private var counts: Map<String, Int> = emptyMap()
    /** Called on the main thread when the counts change. */
    var onCounts: (() -> Unit)? = null
    fun count(pkg: String): Int = counts[pkg] ?: 0
    fun setCounts(c: Map<String, Int>) = main.post { if (c != counts) { counts = c; onCounts?.invoke() } }

    var app: Context? = null
    fun post(title: String, message: String) = main.post { app?.let { Toast.makeText(it, "$title: $message", Toast.LENGTH_SHORT).show() } }

    /** Things mintUI noted for Check (the last crash). */
    val log = ArrayList<String>()
    fun logOnly(m: String) { log.add(0, SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(Date()) + "  " + m) }
}

fun hasNotificationAccess(ctx: Context): Boolean {
    val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
    return flat.split(":").any { ComponentName.unflattenFromString(it)?.packageName == ctx.packageName }
}

/** First run: a welcome and the name for the account. Light or Dark and the accent come from Android. */
fun showSetup(ctx: Context, parent: FrameLayout, prefs: SharedPreferences, suite: Suite, done: () -> Unit) {
    val scrim = FrameLayout(ctx).apply { setBackgroundColor(0x99000000.toInt()); isClickable = true }
    parent.addView(scrim, FrameLayout.LayoutParams(-1, -1))
    var name = ""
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
                line(nav(0) { if (et.text.isNotBlank()) { name = et.text.toString().trim(); step(3) } }, 24)
            }
            else -> {
                val ini = name.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }
                line(ctx.tv(ini, 26f, Color.WHITE).apply { gravity = Gravity.CENTER; background = ctx.round(Theme.accent, 36) }.also { it.minWidth = ctx.dpi(72); it.minHeight = ctx.dpi(72) }, 8)
                line(ctx.tv("Welcome to mintUI, ${name.split(" ").first()}!", 18f).apply { typeface = Theme.bold }, 14)
                line(ctx.tv("Account      $name (${acct()})\nHome folder  /Users/${acct()}\nSaved on     this device", 12f).apply { typeface = Typeface.MONOSPACE }, 14)
                line(btn("Start Using mintUI", true) {
                    prefs.edit().putString("name", name).putBoolean("setup", true).apply()
                    suite.setAccount(acct()); parent.removeView(scrim); done()
                }, 24)
            }
        }
        scrim.addView(card, FrameLayout.LayoutParams(minOf(ctx.dpi(440), ctx.resources.displayMetrics.widthPixels - ctx.dpi(32)), -2, Gravity.CENTER))
    }
    step(0)
}
