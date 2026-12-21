package cz.mintos.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * The animated sky behind the Weather app: sun or moon with stars, drifting clouds, fog, rain, snow and lightning.
 * Clouds are drawn from tileable noise textures, so they drift without a seam. One 12-second loop drives every motion,
 * and each speed is a whole number of loops, so the motion repeats seamlessly.
 */
class WeatherSky(c: Context) : View(c) {
    private val dp = c.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val rect = RectF()
    private val rnd = Random(11)
    private val stars = Array(48) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat() * 0.7f, rnd.nextFloat()) }
    private val drops = Array(110) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.6f + rnd.nextFloat() * 0.8f) }
    private val flakes = Array(70) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) }
    private val textures = HashMap<Long, Bitmap>()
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
            2 -> clouds(c, w, h, 0.5f, 0xFFF4F0FF.toInt(), 120)
            3 -> clouds(c, w, h, 0.72f, 0xFFE9E2F7.toInt(), 160)
            45, 48 -> { clouds(c, w, h, 0.8f, Color.WHITE, 110); drawFog(c, w, h) }
            in 51..67, in 80..82 -> { clouds(c, w, h, 0.86f, 0xFF5A6A8A.toInt(), 220); drawRain(c, w, h, 10f) }
            in 71..77, 85, 86 -> { clouds(c, w, h, 0.86f, 0xFFEAF2FF.toInt(), 200); drawSnow(c, w, h) }
            in 95..99 -> { clouds(c, w, h, 0.92f, 0xFF3E4A66.toInt(), 230); drawRain(c, w, h, 14f); drawLightning(c, w, h) }
            else -> {}
        }
    }

    private fun texture(seed: Int, coverage: Float): Bitmap {
        val key = seed * 1000L + (coverage * 100).toLong()
        return textures.getOrPut(key) { cloudTexture(seed, coverage) }
    }

    /** Two cloud layers: a slow, large one high up and a faster, smaller one lower down. */
    private fun clouds(c: Canvas, w: Float, h: Float, coverage: Float, tint: Int, alpha: Int) {
        layer(c, w, h, texture(3, coverage), speed = 1f, top = 0.02f * h, size = 320 * dp, tint = tint, alpha = alpha * 5 / 10)
        layer(c, w, h, texture(9, coverage), speed = 2f, top = 0.2f * h, size = 240 * dp, tint = tint, alpha = alpha * 8 / 10)
    }

    /** One drifting row of cloud tiles. The texture repeats sideways, so the row wraps without a seam. */
    private fun layer(c: Canvas, w: Float, h: Float, tex: Bitmap, speed: Float, top: Float, size: Float, tint: Int, alpha: Int) {
        paint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        paint.alpha = alpha
        var x = -((phase * speed) % 1f) * size
        while (x < w) {
            rect.set(x, top, x + size, top + size)
            c.drawBitmap(tex, null, rect, paint)
            x += size
        }
        paint.colorFilter = null
        paint.alpha = 255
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

private fun smooth(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

/** A pseudo-random value in 0..1 for a lattice point. The lattice wraps every [cells] points. */
private fun latticeValue(ix: Int, iy: Int, seed: Int): Float {
    var h = ix * 374761393 + iy * 668265263 + seed * 1442695041
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xFFFF) / 65535f
}

/** Smooth value noise over a lattice of [cells] x [cells], periodic in both directions. */
private fun valueNoise(x: Float, y: Float, cells: Int, seed: Int): Float {
    val xi = floor(x).toInt(); val yi = floor(y).toInt()
    val xf = x - xi; val yf = y - yi
    fun at(i: Int, j: Int): Float = latticeValue(((i % cells) + cells) % cells, ((j % cells) + cells) % cells, seed)
    val u = xf * xf * (3 - 2 * xf); val v = yf * yf * (3 - 2 * yf)
    val a = at(xi, yi); val b = at(xi + 1, yi); val c = at(xi, yi + 1); val d = at(xi + 1, yi + 1)
    return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v
}

/**
 * A 256 x 256 cloud texture: four octaves of value noise, thresholded by [coverage] (0 = clear, 1 = overcast).
 * It fades to nothing at the top and bottom so the cloud band has no hard edges. White, with alpha as the shape.
 */
private fun cloudTexture(seed: Int, coverage: Float): Bitmap {
    val n = 256
    val pixels = IntArray(n * n)
    for (y in 0 until n) {
        for (x in 0 until n) {
            var sum = 0f; var amp = 1f; var total = 0f
            for (o in 0 until 4) {
                val cells = 4 shl o
                sum += amp * valueNoise(x * cells / n.toFloat(), y * cells / n.toFloat(), cells, seed + o * 31)
                total += amp
                amp *= 0.5f
            }
            val v = sum / total
            val shape = smooth((v - (1f - coverage)) / 0.3f)
            val edge = smooth(minOf(y, n - 1 - y) / (n * 0.18f))
            val alpha = (shape * edge * 255).toInt()
            pixels[y * n + x] = (alpha shl 24) or 0xFFFFFF
        }
    }
    return Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888)
}
