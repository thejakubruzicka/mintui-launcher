package com.mintui.keyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View

/**
 * Writing surface for stylus (or finger). After you pause, [onIdle] fires with the strokes.
 * Used both inside the keyboard (panel = true) and over the app's text field for system stylus handwriting.
 */
class InkPadView(ctx: Context, private val dark: Boolean, val panel: Boolean) : View(ctx) {

    class Pt(val x: Float, val y: Float, val t: Long)

    var onIdle: ((List<List<Pt>>) -> Unit)? = null
    var idleMs = 800L
    var status = ""
        set(v) { field = v; invalidate() }

    private val strokes = ArrayList<ArrayList<Pt>>()
    private val paths = ArrayList<Path>()
    private val d = ctx.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private var inkAlpha = 1f
    private var t0 = 0L
    private var busy = false
    private var sent = 0
    private var fade: ValueAnimator? = null
    private val idleRun = Runnable { fire() }

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3.2f * d
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 15f * d
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    }

    fun clear() {
        fade?.cancel(); fade = null
        strokes.clear(); paths.clear()
        inkAlpha = 1f; busy = false; sent = 0
        invalidate()
    }

    /** Recognition succeeded: fade the ink out (or keep strokes written meanwhile). */
    fun accept() {
        busy = false
        if (strokes.size > sent) {
            repeat(sent) { strokes.removeAt(0); paths.removeAt(0) }
            sent = 0
            handler.removeCallbacks(idleRun)
            handler.postDelayed(idleRun, idleMs)
            invalidate()
            return
        }
        fade?.cancel()
        fade = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 240
            addUpdateListener { inkAlpha = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) { if (inkAlpha <= 0.01f) clear() }
            })
            start()
        }
    }

    /** Nothing recognised: shake, then clear. */
    fun reject() {
        busy = false
        ObjectAnimator.ofFloat(this, "translationX", 0f, -10f * d, 10f * d, -6f * d, 6f * d, 0f).apply {
            duration = 280
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) { clear() }
            })
            start()
        }
    }

    private fun fire() {
        if (strokes.isEmpty() || busy) return
        busy = true
        sent = strokes.size
        onIdle?.invoke(strokes.map { it.toList() })
    }

    private fun add(s: ArrayList<Pt>, p: Path, x: Float, y: Float, time: Long) {
        s.add(Pt(x, y, time - t0))
        p.lineTo(x, y)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                handler.removeCallbacks(idleRun)
                if (fade != null) clear()
                if (strokes.isEmpty()) t0 = e.eventTime
                val s = ArrayList<Pt>()
                val p = Path().apply { moveTo(e.x, e.y) }
                s.add(Pt(e.x, e.y, e.eventTime - t0))
                strokes.add(s); paths.add(p)
            }
            MotionEvent.ACTION_MOVE -> {
                if (strokes.isNotEmpty()) {
                    val s = strokes.last(); val p = paths.last()
                    for (i in 0 until e.historySize) {
                        add(s, p, e.getHistoricalX(i), e.getHistoricalY(i), e.getHistoricalEventTime(i))
                    }
                    add(s, p, e.x, e.y, e.eventTime)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.postDelayed(idleRun, idleMs)
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        if (panel) {
            linePaint.color = if (dark) 0x33FFFFFF else 0x22000000
            val y = height * 0.68f
            c.drawLine(16f * d, y, width - 16f * d, y, linePaint)
        }
        if (strokes.isEmpty() && status.isNotEmpty()) {
            textPaint.color = if (dark) 0x66FFFFFF else 0x66000000
            c.drawText(status, width / 2f, height / 2f, textPaint)
        }
        inkPaint.color = if (dark) Color.WHITE else 0xFF1C1C1E.toInt()
        inkPaint.alpha = (inkAlpha * 255).toInt().coerceIn(0, 255)
        for (p in paths) c.drawPath(p, inkPaint)
    }
}
