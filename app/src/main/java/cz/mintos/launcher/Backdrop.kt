package cz.mintos.launcher

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

/**
 * The backdrop behind the glass: the wallpaper, the home screen and the open windows, drawn small.
 *
 * On Android 12 and later the copy is recorded into a RenderNode with a blur and a saturation boost, so the GPU does
 * the blur, and it is captured on every frame while the screen is changing (a touch, a scroll, an animation). Glass
 * panels draw that node clipped to their own shape. Before Android 12 the copy is blurred on the processor and
 * captured once after each change, and glass draws the blurred bitmap.
 *
 * The backdrop is only ever a copy of the screen, never a recording of the glass itself, so glass cannot draw itself.
 */
@SuppressLint("NewApi")
class Backdrop(private val frame: () -> ViewGroup?, private val sources: () -> List<View>) {
    /** Whether the GPU draws the backdrop (Android 12 and later). */
    val gpu = Build.VERSION.SDK_INT >= 31
    /** The last capture before Android 12, already blurred. */
    @Volatile var bitmap: Bitmap? = null
        private set
    /** True while the backdrop is being captured, so glass is left out of it. */
    var capturing = false
        private set
    var onUpdated: (() -> Unit)? = null

    private var node: RenderNode? = null
    private var ready = false
    private var window: View? = null
    private var sx = SCALE
    private var sy = SCALE
    private var rootX = 0
    private var rootY = 0
    private var liveUntil = 0L
    private var looping = false
    private val main = Handler(Looper.getMainLooper())
    private var pending = false
    private val run = Runnable { pending = false; capture() }
    private val loopRun = Runnable { loopFrame() }

    /** One frame of live capture: keeps going while the screen is changing. */
    private fun loopFrame() {
        if (System.currentTimeMillis() < liveUntil) {
            capture()
            main.postDelayed(loopRun, FRAME_MS)
        } else {
            looping = false
        }
    }

    init {
        if (gpu) {
            val blur = RenderEffect.createBlurEffect(RADIUS * SCALE, RADIUS * SCALE, Shader.TileMode.CLAMP)
            val sat = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.6f) }))
            node = RenderNode("glass-backdrop").apply { setRenderEffect(RenderEffect.createChainEffect(sat, blur)) }
        }
    }

    /** Asks for a capture soon. Requests made before it runs become one capture. */
    fun schedule(delayMs: Long = 120L) {
        if (pending) return
        pending = true
        main.postDelayed(run, delayMs)
    }

    /** The screen is changing: keep the backdrop up to date. On Android 12 and later that is every frame for a moment. */
    fun touch() {
        if (!gpu) { schedule(150L); return }
        liveUntil = maxOf(liveUntil, System.currentTimeMillis() + LIVE_MS)
        if (!looping) {
            looping = true
            main.post(loopRun)
        }
    }

    /** Whether glass drawn into [c] for [v] can draw the GPU backdrop: it is recorded, drawn by the GPU and in the same window. */
    fun usableFor(v: View, c: Canvas): Boolean = gpu && ready && c.isHardwareAccelerated && v.rootView === window

    /** Draws the backdrop so that it lines up with the screen behind [v]. Only call when [usableFor] is true. */
    fun drawOn(c: Canvas, v: View) {
        val n = node ?: return
        val l = IntArray(2)
        v.getLocationInWindow(l)
        c.save()
        c.scale(1f / sx, 1f / sy)
        c.translate(-(l[0] - rootX) * sx, -(l[1] - rootY) * sy)
        c.drawRenderNode(n)
        c.restore()
    }

    private fun capture() {
        val root = frame() ?: return
        if (root.width == 0 || root.height == 0) return
        val w = maxOf(1, (root.width * SCALE).roundToInt())
        val h = maxOf(1, (root.height * SCALE).roundToInt())
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(small)
        val scaleX = w.toFloat() / root.width
        val scaleY = h.toFloat() / root.height
        c.scale(scaleX, scaleY)
        val rootLoc = IntArray(2).also { root.getLocationInWindow(it) }
        capturing = true
        try {
            for (v in sources()) {
                if (v.width == 0 || v.visibility != View.VISIBLE) continue
                val loc = IntArray(2).also { v.getLocationInWindow(it) }
                c.save()
                c.translate((loc[0] - rootLoc[0]).toFloat(), (loc[1] - rootLoc[1]).toFloat())
                v.draw(c)
                c.restore()
            }
        } finally {
            capturing = false
        }
        if (gpu) {
            val n = node ?: return
            window = root.rootView
            rootX = rootLoc[0]
            rootY = rootLoc[1]
            sx = scaleX
            sy = scaleY
            n.setPosition(0, 0, w, h)
            val rc = n.beginRecording(w, h)
            try {
                rc.drawBitmap(small, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), null)
            } finally {
                n.endRecording()
            }
            ready = true
        } else {
            bitmap = blur(small)
        }
        onUpdated?.invoke()
    }

    /** Three box-blur passes in each direction. The bitmap is small, so this is cheap enough to redo on each change. */
    private fun blur(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val a = IntArray(w * h)
        src.getPixels(a, 0, w, 0, 0, w, h)
        val b = IntArray(w * h)
        repeat(3) {
            pass(a, b, w, h, 2, horizontal = true)
            pass(b, a, w, h, 2, horizontal = false)
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (line in 0 until lines) {
            for (i in 0 until len) {
                var sa = 0; var sr = 0; var sg = 0; var sb = 0; var n = 0
                for (k in i - r..i + r) {
                    if (k < 0 || k >= len) continue
                    val p = src[if (horizontal) line * w + k else k * w + line]
                    sa += p ushr 24; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
                    n++
                }
                dst[if (horizontal) line * w + i else i * w + line] = ((sa / n) shl 24) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
            }
        }
    }

    companion object {
        /** The backdrop is captured at this fraction of the window's size. */
        private const val SCALE = 1f / 8f
        /** The blur radius, in window pixels (Android 12 and later). */
        private const val RADIUS = 24f
        /** How long the backdrop keeps updating after the last change. */
        private const val LIVE_MS = 500L
        private const val FRAME_MS = 16L
    }
}
