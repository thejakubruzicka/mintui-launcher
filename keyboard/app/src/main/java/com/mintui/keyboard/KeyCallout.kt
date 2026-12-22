package com.mintui.keyboard

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * The iOS "key pop" bubble. The bubble grows out of the key.
 * If the key has a flick-down hint, a small hint sits in the corner; while you flick, the letter drops
 * away, the hint grows into the bubble and the bubble turns blue, so you can see exactly what will be typed.
 */
class KeyCallout(
    ctx: Context,
    private val keyW: Int,
    private val keyH: Int,
    private val dark: Boolean,
    private val accent: Int,
    private val keyRadius: Float
) : View(ctx) {

    var main: String = ""
    var hint: String? = null
    var flick: Float = 0f
        set(v) { if (field != v) { field = v; invalidate() } }

    private val d = ctx.resources.displayMetrics.density
    val pad = 8f * d
    private val bubbleW = keyW + 22f * d
    val bubbleH = keyH * 1.18f
    private val neck = 12f * d
    val viewW = (bubbleW + 2 * pad).toInt()
    val viewH = (bubbleH + keyH + 2 * pad).toInt()

    private var keyShift = 0f
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = MintTheme.reg
    }
    private val baseColor = if (dark) 0xFF6A6A70.toInt() else Color.WHITE
    private val mainColor = if (dark) Color.WHITE else Color.BLACK
    private val hintGray = if (dark) 0xFFB0B0B5.toInt() else 0xFF8E8E93.toInt()
    private val argb = ArgbEvaluator()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        fill.setShadowLayer(6f * d, 0f, 2f * d, 0x55000000)
        buildPath()
    }

    fun setKeyShift(s: Float) { keyShift = s; buildPath(); invalidate() }

    private fun buildPath() {
        val w = bubbleW
        val bh = bubbleH
        val h = bubbleH + keyH
        val r = 10f * d
        val kr = keyRadius.coerceAtMost(keyW / 2f)
        val kl = (w - keyW) / 2f + keyShift
        val kr2 = kl + keyW
        path.rewind()
        path.moveTo(r, 0f)
        path.lineTo(w - r, 0f); path.quadTo(w, 0f, w, r)
        path.lineTo(w, bh - r)
        path.cubicTo(w, bh + neck * 0.4f, kr2, bh + neck * 0.15f, kr2, bh + neck)
        path.lineTo(kr2, h - kr); path.quadTo(kr2, h, kr2 - kr, h)
        path.lineTo(kl + kr, h); path.quadTo(kl, h, kl, h - kr)
        path.lineTo(kl, bh + neck)
        path.cubicTo(kl, bh + neck * 0.15f, 0f, bh + neck * 0.4f, 0f, bh - r)
        path.lineTo(0f, r); path.quadTo(0f, 0f, r, 0f)
        path.close()
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    override fun onDraw(c: Canvas) {
        c.save()
        c.translate(pad, pad)
        fill.color = argb.evaluate(flick, baseColor, accent) as Int
        c.drawPath(path, fill)

        val cx = bubbleW / 2f + keyShift
        val size = bubbleH * 0.52f

        // main letter: fades and drops as the flick progresses
        txt.textSize = size
        txt.color = mainColor
        txt.alpha = ((1f - flick) * 255).toInt().coerceIn(0, 255)
        c.drawText(main, cx, bubbleH / 2f + size * 0.35f + flick * bubbleH * 0.25f, txt)

        // hint: small in the corner, grows into the middle of the bubble
        val h = hint
        if (h != null) {
            val hs = lerp(12f * d, size, flick)
            txt.textSize = hs
            txt.color = argb.evaluate(flick, hintGray, MintTheme.ON_ACCENT) as Int
            val hx = lerp(cx + keyW / 2f - 6f * d, cx, flick)
            val hy = lerp(20f * d, bubbleH / 2f, flick)
            c.drawText(h, hx, hy + hs * 0.35f, txt)
        }
        c.restore()
    }
}
