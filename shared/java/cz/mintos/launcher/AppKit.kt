package cz.mintos.launcher

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The MintOS app kit: what every mintUI app is built from, so they look and behave alike on a phone.
 * A page has a header (a back link, a large title, a caption, round action buttons) over its content; pages
 * slide in and out of a [MintNav]; lists are grouped cards with hairlines between rows.
 */

/** Dim text for captions and section headers. */
val Context.dimText: Int get() = if (Theme.dark) 0x99B4C4C0.toInt() else 0x99505E5B.toInt()

/** The touch ripple Android draws for list rows and buttons. */
fun Context.ripple(borderless: Boolean = false): Drawable? {
    val tv = TypedValue()
    theme.resolveAttribute(if (borderless) android.R.attr.selectableItemBackgroundBorderless else android.R.attr.selectableItemBackground, tv, true)
    return if (tv.resourceId != 0) getDrawable(tv.resourceId) else null
}

/** A glyph (white, tinted) in an ImageView. */
fun Context.glyph(res: Int, tint: Int = Theme.fg, size: Int = 22): ImageView = ImageView(this).apply {
    setImageResource(res); imageTintList = ColorStateList.valueOf(tint); scaleType = ImageView.ScaleType.FIT_CENTER
    layoutParams = LinearLayout.LayoutParams(dpi(size), dpi(size))
}

/** A white glyph on a rounded colour tile, for list rows. */
fun Context.glyphTile(res: Int, color: Int, size: Int = 32): ImageView = ImageView(this).apply {
    setImageResource(res); imageTintList = ColorStateList.valueOf(Color.WHITE); scaleType = ImageView.ScaleType.FIT_CENTER
    val p = dpi(size) / 5; setPadding(p, p, p, p)
    background = round(color, (size * 0.28f).toInt())
    layoutParams = LinearLayout.LayoutParams(dpi(size), dpi(size))
}

/** A round action button with a glyph, for page headers and toolbars. */
fun Context.mintIconButton(res: Int, desc: String, tint: Int = Theme.fg, bg: Int = Theme.card, click: (View) -> Unit): ImageView =
    ImageView(this).apply {
        setImageResource(res); imageTintList = ColorStateList.valueOf(tint); contentDescription = desc
        val p = dpi(9); setPadding(p, p, p, p)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(bg) }
        foreground = ripple(true)
        setOnClickListener { UISounds.play("tap"); click(it) }
    }

/** A text button: filled with the accent when primary, otherwise on the card colour. */
fun Context.mintButton(label: String, primary: Boolean = false, click: () -> Unit): TextView =
    tv(label, 15f, if (primary) Color.WHITE else Theme.fg).apply {
        gravity = Gravity.CENTER; typeface = Theme.bold
        setPadding(dpi(18), dpi(11), dpi(18), dpi(11))
        background = round(if (primary) Theme.accent else Theme.card, 14)
        foreground = ripple()
        setOnClickListener { UISounds.play("tap"); click() }
    }

/** A search field with the search glyph. Callers add their own text watcher. */
fun Context.mintSearch(hint: String): EditText = EditText(this).apply {
    this.hint = hint; isSingleLine = true; textSize = 15f; typeface = Theme.reg
    setTextColor(Theme.fg); setHintTextColor(dimText)
    background = round(Theme.card, 12)
    setPadding(dpi(12), dpi(10), dpi(12), dpi(10))
    setCompoundDrawablesRelativeWithIntrinsicBounds(getDrawable(R.drawable.g_search)?.mutate()?.apply { setTint(dimText); setBounds(0, 0, dpi(18), dpi(18)) }, null, null, null)
    compoundDrawablePadding = dpi(8)
    imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
}

/** A list row: optional icon, a title with an optional caption, then a value, a view or a chevron. */
fun Context.mintRow(title: String, sub: String? = null, icon: View? = null, value: String? = null, trailing: View? = null,
                    chevron: Boolean = false, click: (() -> Unit)? = null): LinearLayout = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dpi(52)
    setPadding(dpi(14), dpi(10), dpi(12), dpi(10))
    if (icon != null) addView(icon, (icon.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(dpi(32), dpi(32))).apply { marginEnd = dpi(12) })
    val texts = LinearLayout(this@mintRow).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(tv(title, 16f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
    if (!sub.isNullOrEmpty()) texts.addView(tv(sub, 13f, dimText).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dpi(1), 0, 0) })
    addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
    if (value != null) addView(tv(value, 15f, dimText).apply { setPadding(dpi(8), 0, dpi(4), 0) })
    if (trailing != null) addView(trailing)
    if (chevron) addView(glyph(R.drawable.k_chevron, dimText, 18))
    if (click != null) { foreground = ripple(); setOnClickListener { UISounds.play("tap"); click() } }
}

/** A grouped card: an optional section title above, rows inside, hairlines between them. */
class MintGroup(private val ctx: Context, header: String? = null) : LinearLayout(ctx) {
    private val card = LinearLayout(ctx).apply { orientation = VERTICAL; background = ctx.round(Theme.card, 16); clipToOutline = true }
    init {
        orientation = VERTICAL
        if (header != null) addView(ctx.tv(header.uppercase(), 12f, ctx.dimText).apply {
            typeface = Theme.bold; letterSpacing = 0.06f; setPadding(ctx.dpi(16), ctx.dpi(18), ctx.dpi(16), ctx.dpi(6))
        })
        addView(card, LayoutParams(-1, -2))
    }
    val size get() = card.childCount
    fun add(v: View): MintGroup {
        if (card.childCount > 0) card.addView(View(ctx).apply { setBackgroundColor(if (Theme.dark) 0x1FFFFFFF else 0x1F000000) },
            LayoutParams(-1, 1).apply { marginStart = ctx.dpi(14) })
        if (v.background != null && v !is ImageView) v.background = null
        card.addView(v, LayoutParams(-1, -2)); return this
    }
}

/** An empty state: a large dim glyph, a title and a line under it. */
fun Context.mintEmpty(res: Int, title: String, sub: String? = null): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dpi(32), dpi(48), dpi(32), dpi(48))
    addView(glyph(res, dimText, 48))
    addView(tv(title, 18f).apply { typeface = Theme.bold; gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(4)) })
    if (sub != null) addView(tv(sub, 14f, dimText).apply { gravity = Gravity.CENTER })
}

/**
 * A page: the header (a back link when [back] is set, the large title, a caption, round actions on the right),
 * then [content]. [bottom] holds a toolbar or a mini player, above the navigation bar.
 */
class MintPage(private val ctx: Context, title: String, sub: String? = null, backLabel: String? = null, back: (() -> Unit)? = null) : LinearLayout(ctx) {
    val titleView: TextView = ctx.tv(title, 30f).apply { typeface = Theme.bold; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
    val subView: TextView = ctx.tv(sub ?: "", 14f, ctx.dimText).apply { visibility = if (sub.isNullOrEmpty()) GONE else VISIBLE }
    val actions = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END }
    val header = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(ctx.dpi(18), ctx.dpi(6), ctx.dpi(14), ctx.dpi(10)) }
    val content = FrameLayout(ctx)
    val bottom = FrameLayout(ctx)
    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.bg)
        isClickable = true   // a page covers the one under it, touches included
        isFocusable = false; defaultFocusHighlightEnabled = false   // no grey focus wash over the whole page
        val top = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = ctx.dpi(44) }
        if (back != null) top.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, ctx.dpi(6), ctx.dpi(12), ctx.dpi(6)); foreground = ctx.ripple()
            addView(ctx.glyph(R.drawable.k_back, Theme.accent, 20)); addView(ctx.tv(backLabel ?: "Back", 16f, Theme.accent).apply { maxLines = 1 })
            setOnClickListener { UISounds.play("tap"); back() }
        }, LayoutParams(-2, -2))
        top.addView(View(ctx), LayoutParams(0, 1, 1f))
        top.addView(actions, LayoutParams(-2, -2))
        header.addView(top, LayoutParams(-1, -2))
        header.addView(titleView, LayoutParams(-1, -2))
        header.addView(subView, LayoutParams(-1, -2))
        addView(header, LayoutParams(-1, -2))
        addView(content, LayoutParams(-1, 0, 1f))
        addView(bottom, LayoutParams(-1, -2))
    }
    fun setTitle(t: String) { titleView.text = t }
    fun setSub(s: String?) { subView.text = s ?: ""; subView.visibility = if (s.isNullOrEmpty()) GONE else VISIBLE }
    /** Adds a round action button to the header; returns it (for anchoring a menu). */
    fun action(res: Int, desc: String, click: (View) -> Unit): View =
        ctx.mintIconButton(res, desc, click = click).also { actions.addView(it, LayoutParams(ctx.dpi(40), ctx.dpi(40)).apply { marginStart = ctx.dpi(8) }) }
    /** Puts [v] in a scrolling column with the page's side margins. Returns the column. */
    fun scrolling(vararg v: View): LinearLayout {
        val col = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(ctx.dpi(14), 0, ctx.dpi(14), ctx.dpi(24)) }
        v.forEach { col.addView(it, LayoutParams(-1, -2).apply { bottomMargin = ctx.dpi(4) }) }
        content.removeAllViews(); content.addView(ScrollView(ctx).apply { addView(col); isFillViewport = true; clipToPadding = false })
        return col
    }
}

/** A stack of pages in one app: push slides a page in from the right, pop slides it back out. */
class MintNav(private val host: FrameLayout) {
    private val stack = ArrayList<View>()
    val depth get() = stack.size
    val top: View? get() = stack.lastOrNull()
    fun root(v: View) { host.removeAllViews(); stack.clear(); stack.add(v); host.addView(v, FrameLayout.LayoutParams(-1, -1)) }
    fun push(v: View) {
        stack.add(v); host.addView(v, FrameLayout.LayoutParams(-1, -1))
        if (!Theme.reduce) { v.translationX = host.width.toFloat(); v.animate().translationX(0f).setDuration(260).setInterpolator(DecelerateInterpolator(2f)).start() }
    }
    /** Pops the top page; false when only the first page is left. [onPopped] runs after it is gone. */
    fun pop(onPopped: (() -> Unit)? = null): Boolean {
        if (stack.size <= 1) return false
        val v = stack.removeAt(stack.size - 1)
        val done = { (v.parent as? ViewGroup)?.removeView(v); onPopped?.invoke(); Unit }
        if (Theme.reduce) done() else v.animate().translationX(host.width.toFloat()).setDuration(220).setInterpolator(DecelerateInterpolator()).withEndAction { done() }.start()
        return true
    }
}

/** A bar that sits at the bottom of a page: card colour, rounded, with a little space around it. */
fun Context.mintBar(): LinearLayout = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(8), dpi(6), dpi(8), dpi(6))
    background = round(Theme.card, 20)
    elevation = dpi(2).toFloat()
}
