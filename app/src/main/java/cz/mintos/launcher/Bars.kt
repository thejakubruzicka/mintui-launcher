package cz.mintos.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View.MeasureSpec
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

/** Four animated bars that show music is playing. They dance while [set] is true and sit low when it is false. */
class MusicBars(c: Context, var color: Int = Theme.accent) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var playing = false
    private var phase = 0f
    private val loop = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    fun set(playing: Boolean) {
        if (this.playing == playing) return
        this.playing = playing
        if (playing && isAttachedToWindow) loop.start() else loop.cancel()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (playing) loop.start()
    }

    override fun onDetachedFromWindow() {
        loop.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val d = resources.displayMetrics.density
        val w = if (MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(widthSpec) else (18 * d).toInt()
        val h = if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightSpec) else (16 * d).toInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w == 0f || h == 0f) return
        p.color = color
        val n = 4
        val gap = w * 0.14f
        val bw = (w - gap * (n - 1)) / n
        for (i in 0 until n) {
            val level = if (playing) 0.3f + 0.7f * (0.5f + 0.5f * sin(phase * 2 * PI + i * 1.7).toFloat()) else 0.3f
            val bh = h * level
            val x = i * (bw + gap)
            rect.set(x, h - bh, x + bw, h)
            c.drawRoundRect(rect, bw / 2, bw / 2, p)
        }
    }
}

/** A thin progress bar: [fraction] is 0 to 1. */
class MeterBar(c: Context) : View(c) {
    var fraction = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val r = height / 2f
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, track)
        fill.color = Theme.accent
        c.drawRoundRect(0f, 0f, width * fraction, height.toFloat(), r, r, fill)
    }
}
