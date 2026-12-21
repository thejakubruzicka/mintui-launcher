package cz.mintos.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager

/**
 * Still blur: the home screen's glass shows the wallpaper behind it, blurred. Real-time blur is too slow on
 * phones like the Mi A1 (the shade fell to about 15 fps), so the wallpaper is blurred once, small, whenever it
 * changes, and each glass panel draws its piece of that picture. It follows the wallpaper's sideways pan as the
 * home pages scroll.
 *
 * Reading the wallpaper needs READ_WALLPAPER_INTERNAL, which Android gives to privileged system apps only (the
 * Mint layer installs mintUI as one). Without it the glass is tint only.
 */
object StillBlur {
    private const val DOWN = 8            // the blurred picture is 1/8 of the screen size
    private const val RADIUS = 5          // box blur radius at that size, three passes: about 40 px on screen
    private val main = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var listening = false

    /** The blurred wallpaper as the home screen shows it: full panning width, screen height, at 1/[DOWN] scale. */
    @Volatile var bitmap: Bitmap? = null
        private set
    private var screenW = 1
    /** The wallpaper's pan, 0 (first page) to 1 (last page), as the launcher sets it in WallpaperManager. */
    var xOffset = 0.5f
    /** Called on the main thread when a new picture is ready. */
    var onChange: (() -> Unit)? = null

    fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (!listening) {
            listening = true
            // Wallpaper colours change with the wallpaper: a cheap, public signal to blur again.
            WallpaperManager.getInstance(app).addOnColorsChangedListener({ _, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) load(app)
            }, main)
        }
        if (bitmap == null) load(app)
    }

    fun load(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            val out = try { render(app) } catch (e: Throwable) { null }
            main.post { bitmap = out; onChange?.invoke() }
        }.start()
    }

    private fun render(ctx: Context): Bitmap? {
        val d: Drawable = try { WallpaperManager.getInstance(ctx).drawable } catch (e: SecurityException) { null } ?: return null
        val bounds = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val sw = bounds.width(); val sh = bounds.height()
        screenW = bounds.width()
        val iw = maxOf(1, d.intrinsicWidth); val ih = maxOf(1, d.intrinsicHeight)
        // Like the system's ImageWallpaper: fill the screen height; anything wider pans with the pages.
        val s = maxOf(sh.toFloat() / ih, sw.toFloat() / iw)
        val vw = maxOf(1, (iw * s / DOWN).toInt()); val vh = maxOf(1, (ih * s / DOWN).toInt())
        val small = Bitmap.createBitmap(vw, vh, Bitmap.Config.ARGB_8888)
        val c = Canvas(small)
        if (d is BitmapDrawable && d.bitmap != null) c.drawBitmap(d.bitmap, null, RectF(0f, 0f, vw.toFloat(), vh.toFloat()), paint)
        else { d.setBounds(0, 0, vw, vh); d.draw(c) }
        val px = IntArray(vw * vh)
        small.getPixels(px, 0, vw, 0, 0, vw, vh)
        repeat(3) { boxBlur(px, vw, vh, RADIUS) }
        small.setPixels(px, 0, vw, 0, 0, vw, vh)
        return small
    }

    /** The whole blurred wallpaper, for full-screen backgrounds (the MintOS Shell's shade and lock screen). */
    fun picture(): Bitmap? = bitmap

    /** Draws the blurred wallpaper behind [v] into [c] (in [v]'s coordinates). False when there is no picture. */
    fun draw(c: Canvas, v: View): Boolean {
        val bm = bitmap ?: return false
        val loc = IntArray(2); v.getLocationOnScreen(loc)
        val fullW = bm.width.toFloat() * DOWN; val fullH = bm.height.toFloat() * DOWN
        val pan = (fullW - screenW).coerceAtLeast(0f) * xOffset.coerceIn(0f, 1f)
        val top = (v.rootView.height - fullH) / 2f   // centred vertically, as the wallpaper is
        val left = -(loc[0] + pan)
        c.drawBitmap(bm, null, RectF(left, top - loc[1], left + fullW, top - loc[1] + fullH), paint)
        return true
    }
}
