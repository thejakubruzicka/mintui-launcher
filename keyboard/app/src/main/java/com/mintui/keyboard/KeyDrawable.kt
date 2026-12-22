package com.mintui.keyboard

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** iPad-style key: rounded fill with a thin shadow line underneath (shadow never shows through the fill). */
class KeyDrawable(
    private val fill: Int,
    private val shadow: Int,
    private val radius: Float,
    private val dy: Float
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val key = RectF()
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        key.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat() - dy)
        canvas.save()
        path.rewind()
        path.addRoundRect(key, radius, radius, Path.Direction.CW)
        canvas.clipOutPath(path)
        paint.color = shadow
        canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat() + dy, b.right.toFloat(), b.bottom.toFloat(), radius, radius, paint)
        canvas.restore()
        paint.color = fill
        canvas.drawRoundRect(key, radius, radius, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
