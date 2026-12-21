package cz.mintos.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * The animated sky behind the Weather app: sun or moon with stars, drifting clouds, fog, rain, snow and lightning.
 * One 12-second loop drives every motion, and each speed is a whole number of loops, so the motion repeats seamlessly.
 */
class WeatherSky(c: Context) : View(c) {
    private val dp = c.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val rnd = Random(11)
    private val stars = Array(48) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat() * 0.7f, rnd.nextFloat()) }
    private val drops = Array(110) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.6f + rnd.nextFloat() * 0.8f) }
    private val flakes = Array(70) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) }
    private val clouds = Array(7) { floatArrayOf(rnd.nextFloat(), 0.06f + rnd.nextFloat() * 0.4f, 0.8f + rnd.nextFloat() * 0.7f) }
    private var code = 0
    private var day = true
    private var phase = 0f
    private var sunGlow: RadialGradient? = null

    private val loop = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 12_000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    /** Sets the condition from an Open-Meteo weather code and whether it is daytime. */
    fun set(code: Int, day: Boolean) {
        this.code = code; this.day = day
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loop.start()
    }

    override fun onDetachedFromWindow() {
        loop.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val r = minOf(w, h) * 0.09f
        sunGlow = RadialGradient(w * 0.82f, h * 0.2f, r * 3.2f, intArrayOf(0x66FFF3C4, 0x00FFF3C4), null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w == 0f || h == 0f) return
        if (!day) drawStars(c, w, h)
        if (code <= 1) {
            if (day) drawSun(c, w, h) else drawMoon(c, w, h)
        }
        when (code) {
            2, 3 -> drawClouds(c, w, h, 3, 0.55f)
            45, 48 -> { drawClouds(c, w, h, 2, 0.35f); drawFog(c, w, h) }
            in 51..67, in 80..82 -> { drawClouds(c, w, h, 6, 0.6f); drawRain(c, w, h, 10f) }
            in 71..77, 85, 86 -> { drawClouds(c, w, h, 5, 0.6f); drawSnow(c, w, h) }
            in 95..99 -> { drawClouds(c, w, h, 7, 0.45f); drawRain(c, w, h, 14f); drawLightning(c, w, h) }
            else -> drawClouds(c, w, h, 2, 0.4f)
        }
    }

    private fun drawStars(c: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        for (s in stars) {
            val tw = 0.5f + 0.5f * sin(phase * 2 * PI + s[2] * 20).toFloat()
            paint.color = Color.argb((255 * (0.3f + 0.7f * tw)).toInt(), 255, 255, 255)
            c.drawCircle(s[0] * w, s[1] * h, (0.6f + s[2] * 1.4f) * dp, paint)
        }
    }

    private fun drawSun(c: Canvas, w: Float, h: Float) {
        val cx = w * 0.82f; val cy = h * 0.2f; val r = minOf(w, h) * 0.09f
        paint.style = Paint.Style.FILL
        paint.shader = sunGlow
        c.drawCircle(cx, cy, r * 3.2f, paint)
        paint.shader = null
        c.save()
        c.rotate(phase * 360f, cx, cy)
        paint.color = Color.argb(70, 255, 243, 196)
        for (i in 0 until 12) {
            c.rotate(30f, cx, cy)
            rect.set(cx - r * 0.12f, cy - r * 1.75f, cx + r * 0.12f, cy - r * 1.35f)
            c.drawRoundRect(rect, r * 0.06f, r * 0.06f, paint)
        }
        c.restore()
        paint.color = Color.argb(230, 255, 231, 163)
        c.drawCircle(cx, cy, r, paint)
    }

    private fun drawMoon(c: Canvas, w: Float, h: Float) {
        val cx = w * 0.82f; val cy = h * 0.2f; val r = minOf(w, h) * 0.07f
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(40, 244, 241, 222)
        c.drawCircle(cx, cy, r * 2.6f, paint)
        paint.color = Color.argb(235, 244, 241, 222)
        c.drawCircle(cx, cy, r, paint)
        paint.color = Color.argb(40, 0, 0, 0)
        c.drawCircle(cx - r * 0.35f, cy - r * 0.2f, r * 0.22f, paint)
        c.drawCircle(cx + r * 0.3f, cy + r * 0.3f, r * 0.15f, paint)
        c.drawCircle(cx + r * 0.1f, cy - r * 0.5f, r * 0.1f, paint)
    }

    private fun drawClouds(c: Canvas, w: Float, h: Float, count: Int, alpha: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((255 * alpha).toInt(), 255, 255, 255)
        for (i in 0 until count) {
            val k = clouds[i]
            val s = k[2] * 22f * dp
            val x = ((k[0] + phase) % 1f) * (w + 6 * s) - 3 * s
            val y = k[1] * h
            c.drawCircle(x, y, s, paint)
            c.drawCircle(x + s * 1.1f, y - s * 0.45f, s * 1.25f, paint)
            c.drawCircle(x + s * 2.2f, y, s * 0.95f, paint)
            rect.set(x - s * 0.3f, y - s * 0.1f, x + s * 3.0f, y + s * 0.9f)
            c.drawRoundRect(rect, s * 0.45f, s * 0.45f, paint)
        }
    }

    private fun drawFog(c: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(44, 255, 255, 255)
        for (i in 0 until 4) {
            val y = h * (0.22f + i * 0.17f)
            val dx = sin(phase * 2 * PI + i).toFloat() * 40f * dp
            rect.set(-w * 0.15f + dx, y, w * 1.15f + dx, y + 24 * dp)
            c.drawRoundRect(rect, 12 * dp, 12 * dp, paint)
        }
    }

    private fun drawRain(c: Canvas, w: Float, h: Float, loops: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.4f * dp
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.argb(120, 220, 235, 255)
        for (d in drops) {
            val x = d[0] * w
            val y = ((d[1] + phase * loops) % 1f) * (h + 40 * dp) - 20 * dp
            val len = (14f + 14f * d[2]) * dp
            c.drawLine(x, y, x - len * 0.2f, y + len, paint)
        }
    }

    private fun drawSnow(c: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(215, 255, 255, 255)
        for (f in flakes) {
            val y = ((f[1] + phase * 3f) % 1f) * (h + 20 * dp) - 10 * dp
            val x = f[0] * w + sin(phase * 4 * PI + f[2] * 6).toFloat() * 14f * dp
            c.drawCircle(x, y, (1.6f + f[2] * 2f) * dp, paint)
        }
    }

    private fun drawLightning(c: Canvas, w: Float, h: Float) {
        val t = (phase - 0.6f) / 0.08f
        if (t < 0f || t > 1f) return
        val k = (1f - abs(t - 0.25f) * 3f).coerceIn(0f, 1f)
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((150 * k).toInt(), 255, 255, 255)
        c.drawRect(0f, 0f, w, h, paint)
    }
}
