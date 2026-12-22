package com.mintui.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/**
 * The MintOS 27 look, taken from the shared app theme (MintOS27/mintde/apps/common/AppTheme.qml): the teal accent,
 * the card and window colours, pill buttons and switches, 18 dp cards. Keep these values in step with AppTheme.qml.
 */
object MintTheme {
    /** The MintOS 27 default accent: teal. */
    val ACCENT: Int = 0xFF3FB3C8.toInt()

    /** Text on an accent fill (AppTheme.accentText). */
    val ON_ACCENT: Int = 0xFF062029.toInt()

    /** Destructive actions (AppTheme.danger). */
    val DANGER: Int = 0xFFE8615A.toInt()

    /** Inter, loaded from assets/fonts. Falls back to the system fonts if the files are missing. */
    var reg: Typeface = Typeface.DEFAULT
        private set
    var bold: Typeface = Typeface.DEFAULT_BOLD
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            reg = Typeface.createFromAsset(ctx.assets, "fonts/Inter-Regular.ttf")
            bold = Typeface.createFromAsset(ctx.assets, "fonts/Inter-SemiBold.ttf")
        } catch (_: RuntimeException) { }
    }

    fun bg(dark: Boolean): Int = if (dark) 0xFF212121.toInt() else 0xFFFFFFFF.toInt()
    fun card(dark: Boolean): Int = if (dark) 0xFF2B2B2B.toInt() else 0xFFF7F9F9.toInt()
    fun fg(dark: Boolean): Int = if (dark) 0xFFECECEC.toInt() else 0xFF1D2122.toInt()
    fun secondary(dark: Boolean): Int = if (dark) 0xFFA5A9AA.toInt() else 0xFF5F686A.toInt()
    fun border(dark: Boolean): Int = if (dark) 0x12FFFFFF else 0x1A141E20
    fun separator(dark: Boolean): Int = if (dark) 0x14FFFFFF else 0x17141E20
    fun control(dark: Boolean): Int = if (dark) 0xFF454545.toInt() else 0xFFDCE1E1.toInt()
    fun field(dark: Boolean): Int = if (dark) 0xFF2B2B2B.toInt() else 0xFFF3F5F5.toInt()
}

/** The launcher's grain: a small tile of faint random specks, repeated. */
private object Grain {
    val shader: BitmapShader by lazy {
        val n = 96
        val rnd = java.util.Random(7)
        val px = IntArray(n * n) { ((6 + rnd.nextInt(10)) shl 24) or (if (rnd.nextBoolean()) 0xFFFFFF else 0) }
        BitmapShader(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
}

/**
 * The mintUI 5 glass finish for the keyboard panel: an optional tint, faint grain, a lit top half and a
 * hairline along the top edge. The panel's blur and transparency come from the window, not from this drawable.
 */
class GlassSheen(private val density: Float) : Drawable() {

    /** Colour painted under the grain. 0 leaves the window's own tint showing. */
    var fill: Int = 0
        set(v) { if (field != v) { field = v; invalidateSelf() } }

    private val fillPaint = Paint()
    private val grainPaint = Paint()
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = 0x33FFFFFF
    }
    private var sheenHeight = -1

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        if (fill != 0) {
            fillPaint.color = fill
            c.drawRect(b, fillPaint)
        }
        grainPaint.shader = Grain.shader
        c.drawRect(b, grainPaint)

        val half = b.height() / 2f
        if (sheenHeight != b.height()) {
            sheenHeight = b.height()
            sheenPaint.shader = LinearGradient(0f, 0f, 0f, half, 0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        c.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.top + half, sheenPaint)
        val y = b.top + density / 2f
        c.drawLine(b.left.toFloat(), y, b.right.toFloat(), y, edgePaint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
