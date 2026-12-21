package cz.mintos.launcher

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.*
import android.view.animation.OvershootInterpolator
import android.widget.*

object Release { const val NAME = "Ještěd"; const val VERSION = "5.0 alpha 2"; const val LINE = "26.x" }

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

class BatteryView(c: Context) : View(c) {
    var level = 100; var charging = false; var tone = Color.WHITE
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = c.resources.displayMetrics.density
    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension((28 * d).toInt(), (14 * d).toInt()) }
    override fun onDraw(cv: Canvas) {
        val bw = width - 3 * d; val bh = height - 2 * d
        val soft = (tone and 0xFFFFFF) or 0xAA000000.toInt()
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = soft
        cv.drawRoundRect(RectF(d, d, bw, bh + d), 4 * d, 4 * d, p)
        p.style = Paint.Style.FILL
        cv.drawRoundRect(RectF(bw + 0.8f * d, height / 2f - 2 * d, bw + 2.6f * d, height / 2f + 2 * d), d, d, p)
        p.color = if (charging) 0xFF30D158.toInt() else if (level <= 20) 0xFFFF453A.toInt() else tone
        val inner = (bw - 3.6f * d) * level.coerceIn(0, 100) / 100f
        cv.drawRoundRect(RectF(2.8f * d, 2.8f * d, 2.8f * d + inner, bh - 0.8f * d + d), 2 * d, 2 * d, p)
    }
}

class NavIcon(private val k: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; color = Color.WHITE; strokeJoin = Paint.Join.ROUND }
    override fun draw(c: Canvas) {
        val b = bounds; val cx = b.exactCenterX(); val cy = b.exactCenterY(); val s = minOf(b.width(), b.height()) * 0.28f
        when (k) {
            0 -> { val pa = Path(); pa.moveTo(cx + s, cy - s); pa.lineTo(cx - s, cy); pa.lineTo(cx + s, cy + s); pa.close(); c.drawPath(pa, p) }
            1 -> c.drawCircle(cx, cy, s, p)
            else -> c.drawRoundRect(RectF(cx - s, cy - s, cx + s, cy + s), s / 3, s / 3, p)
        }
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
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

fun Context.popMenu(anchor: View?, title: String?, items: List<Pair<String, () -> Unit>>, msg: String? = null) {
    val host = GlassHost.overlay ?: return
    val scrim = FrameLayout(this).apply { isClickable = true }
    val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(6), dpi(6), dpi(6), dpi(6)); glass(18, 0xCC1E2528.toInt()) }
    fun close() { scrim.animate().alpha(0f).setDuration(120).withEndAction { host.removeView(scrim) }.start() }
    scrim.setOnClickListener { close() }
    if (title != null) card.addView(tv(title, 12f, 0x99FFFFFF.toInt()).apply { setPadding(dpi(12), dpi(8), dpi(12), dpi(4)) })
    if (msg != null) card.addView(tv(msg, 13f, Color.WHITE).apply { setPadding(dpi(12), dpi(6), dpi(12), dpi(10)) })
    for ((t, f) in items) card.addView(tv(t, 15f, Color.WHITE).apply { setPadding(dpi(14), dpi(11), dpi(14), dpi(11)); setOnClickListener { close(); f() } })
    val w = dpi(240); val lp = FrameLayout.LayoutParams(w, -2, Gravity.TOP or Gravity.START)
    if (anchor != null) {
        val l = IntArray(2); anchor.getLocationInWindow(l)
        lp.leftMargin = minOf(l[0], resources.displayMetrics.widthPixels - w - dpi(8)); lp.topMargin = l[1] + anchor.height + dpi(6)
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
    fun close() { host.removeView(scrim) }
    card.addView(tv(title, 16f, Color.WHITE).apply { typeface = Theme.bold })
    card.addView(et, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
    val row = LinearLayout(this).apply { gravity = Gravity.END }
    row.addView(tv("Cancel", 14f, Color.WHITE).apply { setPadding(dpi(16), dpi(10), dpi(16), dpi(10)); setOnClickListener { close() } })
    row.addView(tv("OK", 14f, Color.WHITE).apply { typeface = Theme.bold; setPadding(dpi(20), dpi(10), dpi(20), dpi(10)); background = round(Theme.accent, 10); setOnClickListener { close(); ok(et.text.toString()) } })
    card.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
    scrim.addView(card, FrameLayout.LayoutParams(minOf(dpi(360), resources.displayMetrics.widthPixels - dpi(48)), -2, Gravity.CENTER))
    host.addView(scrim, FrameLayout.LayoutParams(-1, -1)); et.requestFocus()
}

object IconStyle {
    private val cache = HashMap<String, Drawable>()
    /** Forget rendered icons, e.g. after the icon shape changes. */
    fun clear() = cache.clear()
    fun render(ctx: Context, key: String, src: Drawable, size: Int = 192): Drawable = cache.getOrPut(key) {
        val bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(bm)
        // Settings > Home Screen > Icon shape: 0 squircle, 1 circle, 2 rounded square
        val r = when (Theme.iconShape) { 1 -> size / 2f; 2 -> size * 0.12f; else -> size * 0.2237f }; val path = Path(); path.addRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, Path.Direction.CW)
        c.clipPath(path)
        if (android.os.Build.VERSION.SDK_INT >= 26 && src is android.graphics.drawable.AdaptiveIconDrawable) {
            val pad = (size * 0.25f).toInt()
            src.background?.let { it.setBounds(-pad, -pad, size + pad, size + pad); it.draw(c) }
            src.foreground?.let { it.setBounds(-pad, -pad, size + pad, size + pad); it.draw(c) }
        } else {
            c.drawColor(Color.WHITE); val inset = (size * 0.14f).toInt(); src.setBounds(inset, inset, size - inset, size - inset); src.draw(c)
        }
        android.graphics.drawable.BitmapDrawable(ctx.resources, bm)
    }
}
