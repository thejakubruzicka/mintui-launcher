package com.mintui.keyboard

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.SeekBar

/** iOS-style toggle: green track, white thumb that glides across with a little overshoot. */
class IosSwitch(
    ctx: Context,
    checked: Boolean,
    private val dark: Boolean,
    private val onChange: (Boolean) -> Unit
) : View(ctx) {
    var isOn = checked
        private set
    private val d = ctx.resources.displayMetrics.density
    private var t = if (checked) 1f else 0f
    private val argb = ArgbEvaluator()
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(3f * d, 0f, 1.5f * d, 0x44000000)
    }
    private val off = MintTheme.control(dark)
    private val on = MintTheme.ACCENT

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        setOnClickListener { toggle() }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((44 * d).toInt(), (26 * d).toInt())

    fun toggle() {
        isOn = !isOn
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        ValueAnimator.ofFloat(t, if (isOn) 1f else 0f).apply {
            duration = 240
            interpolator = OvershootInterpolator(1.4f)
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
        onChange(isOn)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        track.color = argb.evaluate(t.coerceIn(0f, 1f), off, on) as Int
        c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, track)
        val r = h / 2 - 2f * d
        val cx = (h / 2) + (w - h) * t
        c.drawCircle(cx, h / 2, r, thumb)
    }
}

/** MintOS segmented pill: the selected tab is an accent pill with dark text, the track is the control colour. */
class IosSegmented(
    ctx: Context,
    private val options: List<String>,
    selected: Int,
    private val dark: Boolean,
    private val fg: Int,
    private val onSelect: (Int) -> Unit
) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private var pos = selected.toFloat()
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MintTheme.control(dark) }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MintTheme.ACCENT }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 13f * d
        typeface = MintTheme.reg
        color = fg
    }
    private val rect = RectF()

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), (32 * d).toInt())

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val i = (e.x / (width.toFloat() / options.size)).toInt().coerceIn(0, options.size - 1)
            if (i.toFloat() != pos) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                ValueAnimator.ofFloat(pos, i.toFloat()).apply {
                    duration = 260
                    interpolator = OvershootInterpolator(0.9f)
                    addUpdateListener { pos = it.animatedValue as Float; invalidate() }
                    start()
                }
                onSelect(i)
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val sw = w / options.size
        rect.set(0f, 0f, w, h)
        c.drawRoundRect(rect, h / 2, h / 2, bg)
        val inset = 2f * d
        rect.set(pos * sw + inset, inset, (pos + 1) * sw - inset, h - inset)
        c.drawRoundRect(rect, (h - 2 * inset) / 2, (h - 2 * inset) / 2, pill)
        options.forEachIndexed { i, s ->
            val on = Math.abs(i - pos) < 0.5f
            text.typeface = if (on) MintTheme.bold else MintTheme.reg
            text.color = if (on) MintTheme.ON_ACCENT else fg
            c.drawText(s, sw * i + sw / 2, h / 2 + 4.5f * d, text)
        }
    }
}

/** Thin iOS-like slider: slim track, big white thumb with a soft shadow. */
fun styleSlider(sb: SeekBar, d: Float, accent: Int, track: Int) {
    val bg = GradientDrawable().apply { cornerRadius = 2f * d; setColor(track); setSize(0, (4 * d).toInt()) }
    val fillShape = GradientDrawable().apply { cornerRadius = 2f * d; setColor(accent); setSize(0, (4 * d).toInt()) }
    val prog = ClipDrawable(fillShape, Gravity.START, ClipDrawable.HORIZONTAL)
    val layers = LayerDrawable(arrayOf(bg, prog))
    layers.setId(0, android.R.id.background)
    layers.setId(1, android.R.id.progress)
    sb.progressDrawable = layers
    val thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.WHITE)
        setSize((28 * d).toInt(), (28 * d).toInt())
        setStroke((1 * d).toInt().coerceAtLeast(1), 0x22000000)
    }
    sb.thumb = thumb
    sb.splitTrack = false
    sb.setPadding((14 * d).toInt(), 0, (14 * d).toInt(), 0)
}

/** Live preview of the keyboard look (opacity, corner radius, theme) over a colourful wallpaper. */
class KeyboardPreview(ctx: Context, private val p: Prefs) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val rect = RectF()
    private val src = Rect()
    private val dst = RectF()
    private val wallpaper: Bitmap by lazy { BitmapFactory.decodeResource(resources, R.drawable.wp_alpha) }

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), (196 * d).toInt())

    private fun isDark(): Boolean = when (p.theme) {
        1 -> false
        2 -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        clip.rewind()
        clip.addRoundRect(0f, 0f, w, h, 16f * d, 16f * d, Path.Direction.CW)
        c.save()
        c.clipPath(clip)

        // wallpaper: the mintUI 5 alpha picture, centre-cropped to fill the preview
        val bw = wallpaper.width.toFloat(); val bh = wallpaper.height.toFloat()
        val scale = maxOf(w / bw, h / bh)
        val sw = w / scale; val sh = h / scale
        val sx = (bw - sw) / 2f; val sy = (bh - sh) / 2f
        src.set(sx.toInt(), sy.toInt(), (sx + sw).toInt(), (sy + sh).toInt())
        dst.set(0f, 0f, w, h)
        c.drawBitmap(wallpaper, src, dst, null)

        // fake app content so the see-through effect is visible
        paint.color = 0x55FFFFFF
        c.drawRoundRect(16f * d, 14f * d, w * 0.55f, 24f * d, 5f * d, 5f * d, paint)
        c.drawRoundRect(16f * d, 32f * d, w * 0.8f, 42f * d, 5f * d, 5f * d, paint)
        c.drawRoundRect(16f * d, 50f * d, w * 0.4f, 60f * d, 5f * d, 5f * d, paint)

        // keyboard
        val dark = isDark()
        val kbTop = h * 0.40f
        val bgBase = if (dark) 0x2B2B2E else 0xD1D3D9
        paint.color = ((p.bgOpacity * 255 / 100) shl 24) or bgBase
        c.drawRect(0f, kbTop, w, h, paint)

        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        val padX = 8f * d
        val gap = 4f * d
        val rowH = (h - kbTop - 8f * d) / 4f
        val keyColor = if (dark) 0x6A6A70 else 0xFFFFFF
        val special = if (dark) 0x4A4A4F else 0xADB1BA
        val a = p.keyOpacity * 255 / 100
        val radius = (p.corner * d * 0.7f).coerceAtMost(rowH / 2.2f)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = rowH * 0.42f

        for ((r, s) in rows.withIndex()) {
            val n = s.length
            val inset = padX + r * (w * 0.035f)
            val kw = (w - 2 * inset - (n - 1) * gap) / n
            val y = kbTop + 4f * d + r * rowH
            for (i in 0 until n) {
                val x = inset + i * (kw + gap)
                rect.set(x, y, x + kw, y + rowH - gap)
                paint.color = (a shl 24) or keyColor
                c.drawRoundRect(rect, radius, radius, paint)
                paint.color = if (dark) Color.WHITE else Color.BLACK
                c.drawText(s[i].toString(), x + kw / 2, y + (rowH - gap) / 2 + paint.textSize * 0.35f, paint)
            }
        }
        // space bar row
        val y = kbTop + 4f * d + 3 * rowH
        rect.set(padX, y, padX + w * 0.16f, y + rowH - gap)
        paint.color = (a shl 24) or special
        c.drawRoundRect(rect, radius, radius, paint)
        rect.set(padX + w * 0.16f + gap, y, w - padX - w * 0.16f - gap, y + rowH - gap)
        paint.color = (a shl 24) or keyColor
        c.drawRoundRect(rect, radius, radius, paint)
        rect.set(w - padX - w * 0.16f, y, w - padX, y + rowH - gap)
        paint.color = (a shl 24) or special
        c.drawRoundRect(rect, radius, radius, paint)

        c.restore()
    }
}
