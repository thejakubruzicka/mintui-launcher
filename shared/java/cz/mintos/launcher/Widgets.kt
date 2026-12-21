package cz.mintos.launcher

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.*
import android.view.animation.OvershootInterpolator
import android.widget.*


class GSlider(c: Context, private val max: Int, p: Int, private val onChange: (Int) -> Unit) : View(c) {
    private var value = p.coerceIn(0, max)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = c.resources.displayMetrics.density
    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }
    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(MeasureSpec.getSize(w), (34 * d).toInt()) }
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val cy = height / 2f; val th = 6 * d; val r = 13 * d
        val x = r + (w - 2 * r) * value / maxOf(1, max)
        paint.color = 0x44888888; cv.drawRoundRect(RectF(r, cy - th / 2, w - r, cy + th / 2), th, th, paint)
        paint.color = Theme.accent; cv.drawRoundRect(RectF(r, cy - th / 2, x, cy + th / 2), th, th, paint)
        paint.setShadowLayer(4 * d, 0f, 1.5f * d, 0x66000000); paint.color = Color.WHITE; cv.drawCircle(x, cy, r - 2 * d, paint); paint.clearShadowLayer()
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        val r = 13 * d; val f = ((e.x - r) / (width - 2 * r)).coerceIn(0f, 1f)
        val nv = Math.round(f * max)
        if (nv != value) { value = nv; onChange(nv); invalidate() }
        return true
    }
}

class GSwitch(c: Context, var on: Boolean, private val f: (Boolean) -> Unit) : View(c) {
    private var t = if (on) 1f else 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = c.resources.displayMetrics.density
    init {
        setOnClickListener {
            on = !on; f(on)
            ValueAnimator.ofFloat(t, if (on) 1f else 0f).apply { duration = if (Theme.reduce) 0L else 180L; addUpdateListener { t = it.animatedValue as Float; invalidate() }; start() }
        }
    }
    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension((51 * d).toInt(), (31 * d).toInt()) }
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.color = ArgbEvaluator().evaluate(t, 0x55888888, Theme.accent) as Int
        cv.drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, p)
        p.color = Color.WHITE; cv.drawCircle(h / 2 + t * (w - h), h / 2, h / 2 - 2 * d, p)
    }
}

fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
    val tmp = IntArray(px.size)
    for (pass in 0..1) {
        val src = if (pass == 0) px else tmp; val dst = if (pass == 0) tmp else px
        for (y in 0 until h) for (x in 0 until w) {
            var a = 0; var rr = 0; var g = 0; var b = 0; var n = 0
            for (k in -r..r) {
                val xx: Int; val yy: Int
                if (pass == 0) { xx = (x + k).coerceIn(0, w - 1); yy = y } else { xx = x; yy = (y + k).coerceIn(0, h - 1) }
                val c = src[yy * w + xx]; a += c ushr 24; rr += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++
            }
            dst[y * w + x] = ((a / n) shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }
}

fun Context.segmented(opts: List<String>, sel: Int, f: (Int) -> Unit): View {
    val track = LinearLayout(this).apply { background = round(0x33888888, 10); setPadding(dpi(3), dpi(3), dpi(3), dpi(3)) }
    opts.forEachIndexed { i, o ->
        track.addView(tv(o, 13f, Theme.fg).apply {
            gravity = Gravity.CENTER; setPadding(dpi(14), dpi(7), dpi(14), dpi(7))
            if (i == sel) background = round(Theme.card, 8)
            setOnClickListener { f(i) }
        }, LinearLayout.LayoutParams(-2, -2))
    }
    return track
}

fun Context.row(title: String, sub: String? = null, right: View? = null): LinearLayout {
    val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(14), dpi(11), dpi(14), dpi(11)); background = round(Theme.card, 14) }
    val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    t.addView(tv(title, 14f)); if (sub != null) t.addView(tv(sub, 11f, 0x99888888.toInt()))
    r.addView(t, LinearLayout.LayoutParams(0, -2, 1f)); if (right != null) r.addView(right)
    return r
}

fun Context.sliderRow(title: String, max: Int, p: Int, f: (Int) -> Unit): View {
    val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(14), dpi(11), dpi(14), dpi(8)); background = round(Theme.card, 14) }
    r.addView(tv(title, 14f)); r.addView(GSlider(this, max, p, f), LinearLayout.LayoutParams(-1, -2))
    return r
}

/** The open menu, so Back can close it. */
object Popups {
    var close: (() -> Unit)? = null
    /** Closes the open menu; true when there was one. */
    fun dismiss(): Boolean { val c = close ?: return false; close = null; c(); return true }
}

fun Context.popMenu(anchor: View?, title: String?, items: List<Pair<String, () -> Unit>>, msg: String? = null) {
    val host = GlassHost.overlay ?: return
    val scrim = FrameLayout(this).apply { isClickable = true }
    val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(6), dpi(6), dpi(6), dpi(6)); glass(16, 0xC70A2523.toInt()) }
    // One closer object for this menu: Popups.close must be cleared only if it is still this menu's.
    lateinit var closer: () -> Unit
    fun close() { if (Popups.close === closer) Popups.close = null; scrim.animate().alpha(0f).setDuration(120).withEndAction { host.removeView(scrim) }.start() }
    closer = { close() }
    scrim.setOnClickListener { close() }
    Popups.close = closer
    if (title != null) card.addView(tv(title, 12f, 0x99FFFFFF.toInt()).apply { setPadding(dpi(12), dpi(8), dpi(12), dpi(4)) })
    if (msg != null) card.addView(tv(msg, 13f, Color.WHITE).apply { setPadding(dpi(12), dpi(6), dpi(12), dpi(10)) })
    items.forEachIndexed { i, (t, f) ->
        if (i > 0 || title != null || msg != null) card.addView(View(this).apply { setBackgroundColor(0x1FFFFFFF) }, LinearLayout.LayoutParams(-1, 1).apply { setMargins(dpi(12), 0, dpi(12), 0) })
        card.addView(tv(t, 15f, Color.WHITE).apply { setPadding(dpi(14), dpi(12), dpi(14), dpi(12)); setOnClickListener { close(); f() } })
    }
    val w = dpi(240); val lp = FrameLayout.LayoutParams(w, -2, Gravity.TOP or Gravity.START)
    if (anchor != null) {
        val l = IntArray(2); anchor.getLocationInWindow(l)
        lp.leftMargin = minOf(l[0], resources.displayMetrics.widthPixels - w - dpi(8))
        // Below the anchor if the menu fits there, else above it (icons in the Dock and the bottom rows).
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val below = l[1] + anchor.height + dpi(6)
        lp.topMargin = if (below + card.measuredHeight <= host.height - dpi(16)) below else maxOf(dpi(16), l[1] - card.measuredHeight - dpi(6))
    } else lp.gravity = Gravity.CENTER
    scrim.addView(card, lp); host.addView(scrim, FrameLayout.LayoutParams(-1, -1))
    scrim.alpha = 0f; card.scaleX = 0.92f; card.scaleY = 0.92f
    scrim.animate().alpha(1f).setDuration(140).start()
    card.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(1.4f)).setDuration(220).start()
}

fun Context.prompt(title: String, init: String, ok: (String) -> Unit) {
    val host = GlassHost.overlay ?: return
    val scrim = FrameLayout(this).apply { isClickable = true; setBackgroundColor(0x66000000) }
    val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(16), dpi(18), dpi(14)); glass(20, 0xDD1E2528.toInt()) }
    val et = EditText(this).apply {
        setText(init); setTextColor(Color.WHITE); isSingleLine = true; typeface = Theme.reg; background = round(0x33FFFFFF, 10)
        setPadding(dpi(12), dpi(10), dpi(12), dpi(10)); selectAll()
    }
    // Back closes the prompt too, like a menu (see Popups).
    lateinit var closer: () -> Unit
    fun close() { if (Popups.close === closer) Popups.close = null; host.removeView(scrim) }
    closer = { close() }
    Popups.close = closer
    card.addView(tv(title, 16f, Color.WHITE).apply { typeface = Theme.bold })
    card.addView(et, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
    val row = LinearLayout(this).apply { gravity = Gravity.END }
    row.addView(tv("Cancel", 14f, Color.WHITE).apply { setPadding(dpi(16), dpi(10), dpi(16), dpi(10)); setOnClickListener { close() } })
    row.addView(tv("OK", 14f, Color.WHITE).apply { typeface = Theme.bold; setPadding(dpi(20), dpi(10), dpi(20), dpi(10)); background = round(Theme.accent, 10); setOnClickListener { close(); ok(et.text.toString()) } })
    card.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
    scrim.addView(card, FrameLayout.LayoutParams(minOf(dpi(360), resources.displayMetrics.widthPixels - dpi(48)), -2, Gravity.CENTER))
    host.addView(scrim, FrameLayout.LayoutParams(-1, -1)); et.requestFocus()
}
