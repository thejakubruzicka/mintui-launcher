package cz.mintos.launcher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.webkit.URLUtil
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import java.io.File
import java.util.Calendar

/** Shared by every MintOS app: the theme, small view helpers and the glass material. */

object Theme {
    var accent = 0xFF14B88F.toInt(); var dark = false
    var reg: Typeface = Typeface.DEFAULT; var bold: Typeface = Typeface.DEFAULT_BOLD
    var reduce = false; var glassAmt = 1f
    /** Set by the screen showing mintUI Settings, so a change can redraw it. */
    var onChange: (() -> Unit)? = null
    // MintOS tones: a dark teal-black or a light mint-grey page, cards a step lighter (or white)
    val bg get() = if (dark) 0xFF0E1615.toInt() else 0xFFF0F4F3.toInt()
    val side get() = if (dark) 0xFF141E1C.toInt() else 0xFFE4EBE9.toInt()
    val card get() = if (dark) 0xFF1A2523.toInt() else 0xFFFFFFFF.toInt()
    val fg get() = if (dark) 0xFFECF3F1.toInt() else 0xFF12201D.toInt()

    /**
     * Light or Dark, the accent and the font follow Android: night mode, the system accent (dynamic colour on
     * Android 12 and later, the mintUI teal in MintOS) and the system font (Inter in MintOS). Motion is reduced
     * when Android's animations are off, or when mintUI's own switch says so.
     */
    fun load(c: Context) {
        dark = (c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        accent = if (Build.VERSION.SDK_INT >= 31) c.getColor(android.R.color.system_accent1_500) else 0xFF14B88F.toInt()
        reg = Typeface.create("sans-serif", Typeface.NORMAL)
        bold = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 600, false) else Typeface.DEFAULT_BOLD
        val p = c.getSharedPreferences("mintde", Context.MODE_PRIVATE)
        val animOff = Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        reduce = p.getBoolean("reduce", false) || animOff
        glassAmt = p.getFloat("glass", 1f)
    }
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

object GlassHost {
    /** The root of the screen in front, for menus and prompts. Each mintUI screen sets it when it comes forward. */
    var overlay: FrameLayout? = null
    /** Draws what is behind a glass view into its canvas; false when there is nothing. Set by the launcher. */
    var behind: ((Canvas, View) -> Boolean)? = null
    private val views = java.util.Collections.newSetFromMap(java.util.WeakHashMap<View, Boolean>())
    fun add(v: View) { views.add(v) }
    fun all(): List<View> = views.toList()
    fun refresh() { views.forEach { it.invalidate() } }
}

/** A faint noise texture shared by all glass panels, so the frost has grain instead of looking flat. */
private object Grain {
    val shader: BitmapShader by lazy {
        val n = 96
        val rnd = java.util.Random(7)
        val px = IntArray(n * n) { ((6 + rnd.nextInt(10)) shl 24) or (if (rnd.nextBoolean()) 0xFFFFFF else 0) }
        BitmapShader(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
}

@SuppressLint("NewApi")
class Glass(private val v: View, private val r: Float, private val tint: Int) : Drawable() {
    private val gp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG)
    private var sheenHeight = -1f
    override fun draw(c: Canvas) {
        val b = RectF(bounds); val d = v.resources.displayMetrics.density
        c.save(); val path = Path(); path.addRoundRect(b, r, r, Path.Direction.CW); c.clipPath(path)
        // What is behind the glass, if the app draws it (the launcher's still blur of the wallpaper).
        GlassHost.behind?.invoke(c, v)
        val a = (((tint ushr 24) * Theme.glassAmt).toInt()).coerceIn(0, 255)
        c.drawColor((a shl 24) or (tint and 0xFFFFFF))
        // grain and a lit top edge, so the glass reads as frosted material
        gp.shader = Grain.shader; c.drawRect(b, gp)
        if (sheenHeight != b.height()) {
            sheenHeight = b.height()
            sheen.shader = LinearGradient(b.left, b.top, b.left, b.top + b.height() * 0.5f, 0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        c.drawRect(b.left, b.top, b.right, b.top + b.height() * 0.5f, sheen)
        c.restore()
        edge.style = Paint.Style.STROKE; edge.strokeWidth = d; edge.color = 0x33FFFFFF
        c.drawRoundRect(b, r, r, edge)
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

/** A file size in B, KB, MB or GB. */
fun readableSize(bytes: Long): String = when {
    bytes >= 1073741824L -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1073741824.0)
    bytes >= 1048576L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
    bytes >= 1024L -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
