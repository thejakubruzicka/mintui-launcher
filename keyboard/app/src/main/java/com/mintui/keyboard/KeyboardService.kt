package com.mintui.keyboard

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

private val ACCENT: Int = MintTheme.ACCENT

/** iPadOS hint symbols: grey, in the key's top-right corner. */
private val HINT_GREY: Int = 0xFF8E8E93.toInt()

private val CZ_ALTS = mapOf(
    'a' to "á", 'c' to "č", 'd' to "ď", 'e' to "éě", 'i' to "í", 'n' to "ň",
    'o' to "ó", 'r' to "ř", 's' to "š", 't' to "ť", 'u' to "úů", 'y' to "ý", 'z' to "ž"
)
private val EN_ALTS = mapOf(
    'a' to "àáâäãåæā", 'c' to "çćč", 'e' to "èéêëēėę", 'i' to "ìíîïī", 'l' to "ł",
    'n' to "ñń", 'o' to "òóôöõøœō", 's' to "śšß", 'u' to "ùúûüū", 'y' to "ÿý", 'z' to "žźż"
)

private val EMOJI_CATS = listOf(
    "😀" to "😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😋 😛 😜 🤪 😝 🤗 🤔 🤨 😐 😑 😶 🙄 😏 😒 😞 😔 😟 😕 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 😓 🫠 😴 🤤 😪 😵 🤐 🥴 🤢 🤮 🤧 😷 🤒 🤕 🤑 🤠 😎 🤓 🧐 🥳 😈 👿 💀 👻 👽 🤖 💩",
    "👍" to "👍 👎 👌 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖖 👋 🤝 🙏 👏 🙌 👐 🤲 💪 🦾 ✍️ 🤳 💅 👀 👂 👃 👄 🧠 🦷 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵 🙋 🤷 🤦 🙆 🙅 💁 🙇",
    "🐶" to "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🐢 🐍 🦎 🐙 🦑 🦀 🐠 🐟 🐬 🐳 🦈 🐊 🐘 🦒 🌵 🌲 🌳 🌴 🌱 🌿 🍀 🍁 🍂 🍄 🌸 🌼 🌻 🌹 🌷 🌙 ☀️ ⛅ ☁️ ⚡ ❄️ 🔥 🌈",
    "🍔" to "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🥦 🥕 🌽 🥔 🍞 🥐 🥖 🧀 🥚 🍳 🥞 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🍝 🍜 🍲 🍛 🍣 🍱 🍤 🍙 🍚 🍦 🍩 🍪 🎂 🍰 🧁 🍫 🍬 🍭 ☕ 🍵 🥤 🍺 🍻 🍷 🥂 🍸 🍹",
    "⚽" to "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🥊 🎯 ⛳ 🎣 🎮 🎲 🧩 🎭 🎨 🎬 🎤 🎧 🎸 🎹 🥁 🎷 🎺 🚗 🚕 🚌 🚎 🚓 🚑 🚒 🚚 🚜 🚲 🛴 🚂 🚆 🚇 🚊 🚉 🚋 🚃 ✈️ 🚀 🚁 ⛵ 🚢 🏠 🏢 🏰 🗼 🗽 🌋",
    "❤️" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 💔 💕 💞 💓 💗 💖 💘 💝 ✨ 💫 ⭐ 🌟 💥 💦 💨 🎉 🎊 🎈 🎁 🏆 🥇 💯 ✅ ❌ ❓ ❗ ⚠️ 🚫 ➕ ➖ ➡️ ⬅️ ⬆️ ⬇️ 🔔 🔒 🔑 💡 🔋 📱 💻 📷 📺 📻 ⏰ 📌 📎 ✏️ 📝 📚 💰 💳"
)

/** iPadOS-style keyboard. */
class KeyboardService : InputMethodService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private val p by lazy { Prefs(this) }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private val sheen: GlassSheen by lazy { GlassSheen(resources.displayMetrics.density) }

    private var shift = false
    private var caps = false
    private var page = 0            // 0 letters, 1 symbols, 2 more symbols, 3 emoji, 4 handwriting
    private var emojiCat = 0
    private var lastShiftTap = 0L
    private var lastSpaceTap = 0L
    private val painters = mutableListOf<() -> Unit>()
    private val shiftIcons = mutableListOf<View>()

    private var popup: PopupWindow? = null          // accent popup (long-press)
    private var calloutPopup: PopupWindow? = null   // key pop bubble
    private var callout: KeyCallout? = null
    private var altChars: List<Char> = emptyList()
    private var altCells: List<TextView> = emptyList()
    private var altLeft = 0
    private var altCellW = 1
    private var altSel = -1
    private var fieldInk: InkPadView? = null

    private class K(
        val label: String = "",
        val hint: String? = null,
        val weight: Float = 1f,
        val special: Boolean = false,
        val small: Boolean = false,
        val repeat: Boolean = false,
        val shiftKey: Boolean = false,
        val spaceBar: Boolean = false,
        val letter: Char? = null,
        val alts: String? = null,
        val onTap: (() -> Unit)? = null,
        val onLong: (() -> Unit)? = null,
        val icon: Int? = null          // monochrome vector drawable, used instead of the label
    )

    // ------------------------------------------------------------------ lifecycle
    override fun onCreate() {
        setTheme(R.style.KbTheme)          // translucent window; must be before super.onCreate()
        super.onCreate()
        MintTheme.load(this)
        p.sp.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onDestroy() {
        cancelHolds()
        p.sp.unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (::root.isInitialized) handler.post { applyWindowEffects(); rebuild() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::root.isInitialized) { applyWindowEffects(); rebuild() }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        if (!p.resizeApp && !isFullscreenMode) {
            val d = window?.window?.decorView ?: return
            val loc = IntArray(2)
            d.getLocationInWindow(loc)
            val bottom = loc[1] + d.height
            outInsets.contentTopInsets = bottom
            outInsets.visibleTopInsets = bottom
        }
    }

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { v, insets ->
                val nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                v.setPadding(dp(8), dp(4), dp(8), dp(4) + nav)
                insets
            }
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        applyWindowEffects()
        rebuild()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!restarting) {
            caps = false; shift = false
            val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
            page = if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE ||
                cls == InputType.TYPE_CLASS_DATETIME) 1 else 0
        }
        updateAutoShift()
        if (::root.isInitialized) { applyWindowEffects(); rebuild() }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (!p.animations || !::root.isInitialized) return
        // rows glide up one after another when the keyboard appears
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i)
            v.alpha = 0f
            v.translationY = dp(14).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(i * 22L).setDuration(220)
                .setInterpolator(DecelerateInterpolator(1.5f)).start()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        dismissPopup()
        cancelHolds()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowHidden() {
        dismissPopup()
        cancelHolds()
        super.onWindowHidden()
    }

    // ------------------------------------------------------------------ Apple-Pencil style handwriting in any text field
    override fun onPrepareStylusHandwriting() {
        super.onPrepareStylusHandwriting()
        if (p.scribble) InkRecognizer.get(inkTag()).prepare()
    }

    override fun onStartStylusHandwriting(): Boolean {
        if (!p.scribble) return false
        return try {
            val w = stylusHandwritingWindow ?: return false
            val pad = InkPadView(w.context, dark(), false)
            pad.idleMs = p.scribbleDelay.toLong()
            pad.onIdle = { strokes -> recognizeStrokes(strokes, pad) }
            fieldInk = pad
            w.setContentView(pad)
            InkRecognizer.get(inkTag()).prepare()
            true
        } catch (_: Throwable) { false }
    }

    override fun onFinishStylusHandwriting() {
        super.onFinishStylusHandwriting()
        fieldInk?.clear()
        fieldInk = null
    }

    private fun inkTag() = if (p.layout == 1) "cs-CZ" else "en-US"

    private fun recognizeStrokes(strokes: List<List<InkPadView.Pt>>, pad: InkPadView) {
        val rec = InkRecognizer.get(inkTag())
        rec.prepare { state, msg ->
            when (state) {
                InkRecognizer.State.READY -> rec.recognize(strokes) { text ->
                    val t = text?.trim().orEmpty()
                    if (t.isNotEmpty()) {
                        currentInputConnection?.commitText(if (p.scribbleSpace) "$t " else t, 1)
                        pad.accept()
                        updateAutoShift()
                    } else pad.reject()
                }
                InkRecognizer.State.FAILED -> {
                    pad.status = msg
                    pad.reject()
                    if (!pad.panel) toast(msg)
                }
                else -> {
                    pad.status = msg
                    if (!pad.panel) toast(msg)
                }
            }
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------------------ window look
    private fun applyWindowEffects() {
        val a = p.bgOpacity * 255 / 100
        val base = if (dark()) 0x2B2B2E else 0xD1D3D9
        val color = (a shl 24) or base
        var ok = false
        try {
            val w = window?.window
            if (w != null) {
                w.setBackgroundDrawable(ColorDrawable(color))
                w.navigationBarColor = Color.TRANSPARENT
                w.isNavigationBarContrastEnforced = false
                w.insetsController?.setSystemBarsAppearance(
                    if (dark()) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                )
                val wm = getSystemService(WindowManager::class.java)
                val radius = if (p.blur > 0 && wm.isCrossWindowBlurEnabled)
                    (p.blur * 0.6f * resources.displayMetrics.density).toInt() else 0
                w.setBackgroundBlurRadius(radius)
                ok = true
            }
        } catch (_: Throwable) { }
        // mintUI 5 glass finish on the panel; the tint only when the window has no blur
        sheen.fill = if (ok) 0 else color
        root.background = sheen
    }

    // ------------------------------------------------------------------ layout
    private fun rebuild(animate: Boolean = false) {
        dismissPopup()
        cancelHolds()
        root.animate().cancel()
        root.removeAllViews()
        painters.clear()
        shiftIcons.clear()
        val shortScreen = resources.configuration.screenHeightDp < 480
        if (page != 3 && page != 4 && p.shortcutBar && !shortScreen) {
            root.addView(shortcutBar(), LinearLayout.LayoutParams(-1, dp(36)))
        }
        when (page) {
            3 -> root.addView(emojiPanel(), LinearLayout.LayoutParams(-1, -2))
            4 -> root.addView(handwritingPanel(), LinearLayout.LayoutParams(-1, -2))
            else -> {
                val rows = when (page) { 1 -> symbolRows1(); 2 -> symbolRows2(); else -> letterRows() }
                rows.forEach { root.addView(buildRow(it), LinearLayout.LayoutParams(-1, -2)) }
            }
        }
        if (animate && p.animations) {
            root.alpha = 0f
            root.translationY = dp(10).toFloat()
            root.animate().alpha(1f).translationY(0f).setDuration(170)
                .setInterpolator(DecelerateInterpolator(1.6f)).start()
        } else {
            root.alpha = 1f
            root.translationY = 0f
        }
    }

    private fun go(newPage: Int) { page = newPage; rebuild(true) }

    private fun buildRow(row: List<K>): LinearLayout {
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.forEach { k ->
            line.addView(keyView(k), LinearLayout.LayoutParams(0, keyH(), k.weight).apply {
                setMargins(hGap(), vGap(), hGap(), vGap())
            })
        }
        return line
    }

    private fun back() = K(icon = R.drawable.kb_backspace, weight = 1.5f, special = true, repeat = true, onTap = { backspace() })
    private fun returnKey() = K(enterLabel(), weight = 2f, special = true, small = true, onTap = { enter() })

    private fun letterRows(): List<List<K>> {
        val czech = p.layout == 1
        val top = if (czech) "qwertzuiop" else "qwertyuiop"
        val bottom = if (czech) "yxcvbnm" else "zxcvbnm"
        val h2 = listOf("@", "#", "$", "&", "*", "(", ")", "'", "\"")
        val h3 = listOf("%", "-", "+", "=", "/", ";", ":")
        fun hint(s: String): String? = if (p.hints) s else null
        fun letter(c: Char, h: String) = K(hint = hint(h), letter = c, alts = altsFor(c))
        val shiftK = K(icon = R.drawable.kb_shift, weight = 1.5f, special = true, shiftKey = true, onTap = { toggleShift() })

        val r1 = top.mapIndexed { i, c -> letter(c, "1234567890"[i].toString()) } + back()
        val r2 = "asdfghjkl".mapIndexed { i, c -> letter(c, h2[i]) } + returnKey()
        val r3 = listOf(shiftK) + bottom.mapIndexed { i, c -> letter(c, h3[i]) } +
                K(",", hint = hint("!")) + K(".", hint = hint("?")) + shiftK
        return listOf(r1, r2, r3, bottomRow(".?123") { go(1) })
    }

    private fun symbolRows1(): List<List<K>> {
        fun row(s: String) = s.map { K(it.toString()) }
        val more = K("#+=", weight = 1.75f, special = true, small = true, onTap = { go(2) })
        val r1 = row("1234567890") + back()
        val r2 = row("-/:;()$&@\"") + returnKey()
        val r3 = listOf(more) + row(".,?!'\"~…") + more
        return listOf(r1, r2, r3, bottomRow("ABC") { go(0) })
    }

    private fun symbolRows2(): List<List<K>> {
        fun row(s: String) = s.map { K(it.toString()) }
        val num = K("123", weight = 1.75f, special = true, small = true, onTap = { go(1) })
        val r1 = row("[]{}#%^*+=") + back()
        val r2 = row("_\\|~<>€£¥•") + returnKey()
        val r3 = listOf(num) + row(".,?!'`°§") + num
        return listOf(r1, r2, r3, bottomRow("ABC") { go(0) })
    }

    private fun bottomRow(toggleLabel: String, toggle: () -> Unit) = listOf(
        K(toggleLabel, weight = 1.4f, special = true, small = true, onTap = toggle),
        K(icon = R.drawable.kb_smile, special = true, onTap = { go(3) }),
        K(icon = R.drawable.kb_mic, special = true, onTap = { startVoice() }, onLong = { go(4) }),   // hold = handwriting
        K(" ", weight = 6f, spaceBar = true),
        K(toggleLabel, weight = 1.4f, special = true, small = true, onTap = toggle),
        K(icon = R.drawable.kb_hide, special = true, onTap = { requestHideSelf(0) },
            onLong = { imm().showInputMethodPicker() })
    )

    private fun altsFor(c: Char): String? = (if (p.layout == 1) CZ_ALTS else EN_ALTS)[c]

    // ------------------------------------------------------------------ shortcut bar
    private fun shortcutBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val c = if (dark()) Color.WHITE else 0xFF3C3C43.toInt()
        fun btn(icon: Int, onTap: () -> Unit): ImageView {
            val glyph = getDrawable(icon)?.mutate()?.also { it.setTint(c) }
            return ImageView(this).apply {
                setImageDrawable(glyph)
                scaleType = ImageView.ScaleType.CENTER
                setOnClickListener { haptic(it); bounce(it); onTap() }
            }
        }
        val w = dp(46)
        bar.addView(btn(R.drawable.kb_undo) { ctrlKey(KeyEvent.KEYCODE_Z, false) }, LinearLayout.LayoutParams(w, -1))
        bar.addView(btn(R.drawable.kb_redo) { ctrlKey(KeyEvent.KEYCODE_Z, true) }, LinearLayout.LayoutParams(w, -1))
        bar.addView(btn(R.drawable.kb_paste) { currentInputConnection?.performContextMenuAction(android.R.id.paste) },
            LinearLayout.LayoutParams(w, -1))
        if (p.scribble) bar.addView(btn(R.drawable.kb_pencil) { go(4) }, LinearLayout.LayoutParams(w, -1))
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bar.addView(btn(R.drawable.kb_chevron_left) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT) }, LinearLayout.LayoutParams(w, -1))
        bar.addView(btn(R.drawable.kb_chevron_right) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT) }, LinearLayout.LayoutParams(w, -1))
        return bar
    }

    private fun bounce(v: View) {
        if (!p.animations) return
        v.animate().cancel()
        v.animate().scaleX(0.82f).scaleY(0.82f).setDuration(60).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(180)
                .setInterpolator(OvershootInterpolator(3f)).start()
        }.start()
    }

    private fun ctrlKey(code: Int, withShift: Boolean) {
        val ic = currentInputConnection ?: return
        val t = SystemClock.uptimeMillis()
        var meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (withShift) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
    }

    // ------------------------------------------------------------------ handwriting panel
    private fun handwritingPanel(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = listOf(
            K("ABC", weight = 1.4f, special = true, small = true, onTap = { go(0) }),
            K(" ", weight = 5f, spaceBar = true),
            back(),
            returnKey()
        )
        col.addView(buildRow(header), LinearLayout.LayoutParams(-1, -2))

        val pad = InkPadView(this, dark(), true).apply {
            idleMs = p.scribbleDelay.toLong()
            status = "Write here with Apple Pencil or finger"
            background = GradientDrawable().apply {
                cornerRadius = dp(p.corner + 3).toFloat()
                setColor(if (dark()) 0x33FFFFFF else 0x99FFFFFF.toInt())
            }
        }
        pad.onIdle = { strokes -> recognizeStrokes(strokes, pad) }
        val h = keyH() * 3 + vGap() * 6
        col.addView(pad, LinearLayout.LayoutParams(-1, h).apply { setMargins(hGap(), vGap(), hGap(), vGap()) })

        InkRecognizer.get(inkTag()).prepare { s, m ->
            pad.status = if (s == InkRecognizer.State.READY) "Write here with Apple Pencil or finger" else m
        }
        return col
    }

    // ------------------------------------------------------------------ emoji
    private fun emojiPanel(): View {
        val fg = fg()
        val rowH = keyH() + 2 * vGap()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun tab(label: String, selected: Boolean, onTap: () -> Unit) = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label == "ABC") 15f else 22f)
            setTextColor(fg)
            if (selected) background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat(); setColor(if (dark()) 0x33FFFFFF else 0x33000000)
            }
            setOnClickListener { haptic(it); onTap() }
        }
        val lp = { w: Float -> LinearLayout.LayoutParams(0, -1, w).apply { setMargins(dp(2), dp(4), dp(2), dp(4)) } }
        tabs.addView(tab("ABC", false) { go(0) }, lp(1.4f))
        EMOJI_CATS.forEachIndexed { i, c ->
            tabs.addView(tab(c.first, i == emojiCat) { emojiCat = i; rebuild(true) }, lp(1f))
        }
        tabs.addView(tab("⌫", false) { backspace() }, lp(1.4f))
        col.addView(tabs, LinearLayout.LayoutParams(-1, rowH))

        val cols = (resources.displayMetrics.widthPixels / dp(52)).coerceAtLeast(6)
        val cellW = (resources.displayMetrics.widthPixels - dp(16)) / cols
        val grid = GridLayout(this).apply { columnCount = cols }
        EMOJI_CATS[emojiCat].second.split(" ").forEach { e ->
            grid.addView(TextView(this).apply {
                text = e
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                setOnClickListener { haptic(it); bounce(it); currentInputConnection?.commitText(e, 1) }
            }, GridLayout.LayoutParams().apply { width = cellW; height = dp(46) })
        }
        val scroll = ScrollView(this).apply { addView(grid) }
        col.addView(scroll, LinearLayout.LayoutParams(-1, rowH * 3))
        return col
    }

    // ------------------------------------------------------------------ key view
    private fun keyView(k: K): View {
        val frame = FrameLayout(this)
        val keyDp = keyH() / resources.displayMetrics.density
        val bigSp = (keyDp * 0.42f).coerceIn(15f, 24f)
        val smallSp = (keyDp * 0.31f).coerceIn(12f, 17f)

        val main = TextView(this).apply {
            gravity = Gravity.CENTER
            typeface = MintTheme.reg
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP,
                if (k.small) smallSp else if (k.special) bigSp * 0.9f else bigSp)
        }
        // icon glyph, centred over the key; a TextView's own compound drawable sits too high with no text
        val glyph = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER
            visibility = View.GONE
        }
        // iPadOS-style hint: the grey symbol sits in the key's top-right corner
        val hintTv: TextView? = k.hint?.let { h ->
            TextView(this).apply {
                text = h
                typeface = MintTheme.reg
                textSize = (keyDp * 0.22f).coerceIn(10f, 14f)
                includeFontPadding = false
                setTextColor(HINT_GREY)
            }
        }
        var flickProgress = 0f
        var pressed = false

        // the key's fill is pulled toward the accent while it is being flicked
        fun fill(c: Int): Int =
            if (flickProgress > 0f) ArgbEvaluator().evaluate(flickProgress, c, ACCENT) as Int else c

        fun paint() {
            val d = dark()
            val shiftOn = k.shiftKey && (shift || caps)
            val lc = k.letter
            val up = shift || caps
            // icon keys show a monochrome vector; the shift key shows its state
            val iconRes = when {
                k.shiftKey -> if (caps) R.drawable.kb_caps else if (shift) R.drawable.kb_shift_fill else R.drawable.kb_shift
                else -> k.icon
            }
            val ink = if (d && !shiftOn) Color.WHITE else Color.BLACK
            if (iconRes != null) {
                main.text = ""
                glyph.setImageDrawable(getDrawable(iconRes)?.mutate()?.also { it.setTint(ink) })
                glyph.visibility = View.VISIBLE
            } else {
                glyph.visibility = View.GONE
                main.text = if (lc != null) (if (up) lc.uppercaseChar().toString() else lc.toString()) else k.label
            }
            val base = when {
                shiftOn -> if (d) 0xFFE5E5EA.toInt() else 0xFFFFFFFF.toInt()
                k.special -> if (pressed) (if (d) 0xFF6A6A70.toInt() else 0xFFFFFFFF.toInt())
                             else (if (d) 0xFF4A4A4F.toInt() else 0xFFADB1BA.toInt())
                else -> if (pressed) (if (d) 0xFF4A4A4F.toInt() else 0xFFADB1BA.toInt())
                        else (if (d) 0xFF6A6A70.toInt() else 0xFFFFFFFF.toInt())
            }
            val c = (base and 0x00FFFFFF) or ((p.keyOpacity * 255 / 100) shl 24)
            val shadow = if (d) 0x66000000 else 0x45000000
            frame.background = KeyDrawable(fill(c), shadow, dp(p.corner).toFloat(), dp(1).toFloat().coerceAtLeast(1f))
            main.setTextColor(if (d && !shiftOn) Color.WHITE else Color.BLACK)
        }
        paint()
        if (k.letter != null || k.shiftKey) painters.add { paint() }
        if (k.shiftKey) shiftIcons.add(glyph)

        frame.addView(main, FrameLayout.LayoutParams(-1, -1))
        frame.addView(glyph, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        if (hintTv != null) frame.addView(hintTv, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(4); marginEnd = dp(6)
        })

        var downY = 0f
        var rawX = 0f
        var trackX = 0f
        var longFired = false
        var trackpad = false
        var altsShown = false
        var armed = false

        val repeater = object : Runnable {
            override fun run() { k.onTap?.invoke(); handler.postDelayed(this, 45) }
        }
        val longRun = Runnable {
            longFired = true
            frame.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            when {
                k.spaceBar -> {
                    trackpad = true; trackX = rawX
                    if (p.animations) root.animate().alpha(0.5f).setDuration(120).start()
                }
                k.alts != null -> { showAlts(frame, k); altsShown = true }
                else -> k.onLong?.invoke()
            }
        }

        fun release() {
            if (k.special && p.animations) {
                frame.animate().scaleX(1f).scaleY(1f).setDuration(170)
                    .setInterpolator(OvershootInterpolator(2.5f)).start()
            }
            if (trackpad && p.animations) root.animate().alpha(1f).setDuration(150).start()
        }

        // as the flick goes on: the letter drops and fades, the hint moves to the middle and grows, the key turns accent
        fun flickTo(prog: Float) {
            flickProgress = prog
            main.alpha = 1f - prog
            main.translationY = prog * dp(10).toFloat()
            hintTv?.let { h ->
                val cornerX = frame.width - dp(6) - h.width
                val cornerY = dp(4)
                val midX = (frame.width - h.width) / 2f
                val midY = (frame.height - h.height) / 2f
                h.translationX = (midX - cornerX) * prog
                h.translationY = (midY - cornerY) * prog
                h.scaleX = 1f + 0.9f * prog
                h.scaleY = 1f + 0.9f * prog
                h.setTextColor(ArgbEvaluator().evaluate(prog, HINT_GREY, MintTheme.ON_ACCENT) as Int)
            }
            paint()
        }

        // release: the key settles back (a flick that was committed settles too, after the symbol is typed)
        fun flickBack(committed: Boolean) {
            val from = flickProgress
            if (from == 0f) return
            ValueAnimator.ofFloat(from, 0f).apply {
                duration = if (committed) 160L else 140L
                interpolator = DecelerateInterpolator()
                addUpdateListener { flickTo(it.animatedValue as Float) }
                start()
            }
        }

        frame.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = e.rawY; rawX = e.rawX
                    longFired = false; trackpad = false; altsShown = false; armed = false
                    pressed = true; paint()
                    haptic(v); click()
                    if (k.special && p.animations) v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(60).start()
                    if (k.repeat) {
                        k.onTap?.invoke()
                        handler.postDelayed(repeater, 400)
                    } else {
                        if (p.preview && !k.special && !k.spaceBar && main.text.isNotBlank())
                            showCallout(v, main.text.toString(), k.hint)
                        if (k.spaceBar || k.alts != null || k.onLong != null)
                            handler.postDelayed(longRun, p.longPressMs.toLong())
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    rawX = e.rawX
                    if (altsShown) updateAltSelection(e.rawX)
                    else if (trackpad) {
                        val step = dp(11)
                        var dx = e.rawX - trackX
                        while (dx >= step) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT); trackX += step; dx -= step }
                        while (dx <= -step) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT); trackX -= step; dx += step }
                    } else if (k.hint != null) {
                        // flick-down progress drives the callout morph
                        val th = dp(p.flickDp).toFloat()
                        val prog = ((e.rawY - downY) / th).coerceIn(0f, 1f)
                        callout?.flick = prog
                        if (prog != flickProgress) flickTo(prog)
                        if (prog > 0.25f) handler.removeCallbacks(longRun)
                        if (prog >= 1f && !armed) {
                            armed = true
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        } else if (prog < 0.85f && armed) armed = false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longRun); handler.removeCallbacks(repeater)
                    pressed = false; paint()
                    val flick = k.hint != null && e.rawY - downY > dp(p.flickDp)
                    when {
                        k.repeat -> {}
                        altsShown -> commitAlt()
                        trackpad -> {}
                        longFired -> {}
                        flick -> type(k.hint ?: "")
                        k.spaceBar -> spaceTap()
                        k.onTap != null -> k.onTap.invoke()
                        k.letter != null -> type(if (shift || caps) k.letter.uppercaseChar().toString() else k.letter.toString())
                        else -> type(k.label)
                    }
                    release()
                    if (k.hint != null) flickBack(flick)
                    if (altsShown) dismissPopup() else retireCallout(flick)
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longRun); handler.removeCallbacks(repeater)
                    pressed = false; paint(); release()
                    if (k.hint != null) flickBack(false)
                    if (altsShown) dismissPopup() else retireCallout(false)
                }
            }
            true
        }
        return frame
    }

    // ------------------------------------------------------------------ popups
    /**
     * Stops pending key-repeat and long-press timers. A key that is removed or hidden mid-press never gets
     * its ACTION_UP, so without this its repeater (e.g. backspace) would keep running.
     */
    private fun cancelHolds() = handler.removeCallbacksAndMessages(null)

    private fun dismissPopup() {
        popup?.let { try { it.dismiss() } catch (_: Throwable) { } }
        popup = null
        calloutPopup?.let { try { it.dismiss() } catch (_: Throwable) { } }
        calloutPopup = null
        callout = null
        altChars = emptyList(); altCells = emptyList(); altSel = -1
    }

    private fun showCallout(anchor: View, main: String, hint: String?) {
        dismissPopup()
        val c = KeyCallout(this, anchor.width, anchor.height, dark(), ACCENT, dp(p.corner).toFloat())
        c.main = main
        c.hint = hint
        val loc = IntArray(2)
        // PopupWindow offsets are relative to the anchor's window (the keyboard's own window), not the screen
        anchor.getLocationInWindow(loc)
        val screenW = resources.displayMetrics.widthPixels
        val ideal = loc[0] + anchor.width / 2 - c.viewW / 2
        val x = ideal.coerceIn(0, (screenW - c.viewW).coerceAtLeast(0))
        c.setKeyShift((ideal - x).toFloat())
        val y = loc[1] - c.pad.toInt() - c.bubbleH.toInt()
        calloutPopup = PopupWindow(c, c.viewW, c.viewH, false).apply {
            isTouchable = false
            isClippingEnabled = false
            showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        }
        callout = c
        if (p.animations) {
            c.pivotX = c.viewW / 2f
            c.pivotY = c.viewH - c.pad
            c.scaleX = 0.82f; c.scaleY = 0.82f; c.alpha = 0.6f
            c.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(90)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    /** Remove the key bubble. If a flick was committed it "pops" outward so you can see it registered. */
    private fun retireCallout(committed: Boolean) {
        val c = callout ?: return
        val pw = calloutPopup
        callout = null; calloutPopup = null
        if (!p.animations) { try { pw?.dismiss() } catch (_: Throwable) { }; return }
        val s = if (committed) 1.2f else 0.9f
        c.animate().cancel()
        c.animate().alpha(0f).scaleX(s).scaleY(s)
            .setDuration(if (committed) 190L else 70L)
            .withEndAction { try { pw?.dismiss() } catch (_: Throwable) { } }
            .start()
    }

    private fun showAlts(anchor: View, k: K) {
        dismissPopup()
        val up = shift || caps
        // the base letter leads the row and is selected first, so a long press that is released types the letter itself
        val baseChar = k.letter?.let { if (up) it.uppercaseChar() else it } ?: return
        altChars = listOf(baseChar) + (k.alts ?: return).map { if (up) it.uppercaseChar() else it }
        val cellW = dp(46)
        val cellH = keyH()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(if (dark()) 0xFF3A3A3C.toInt() else Color.WHITE)
            }
            elevation = dp(8).toFloat()
        }
        altCells = altChars.map { ch ->
            TextView(this).apply {
                text = ch.toString()
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                setTextColor(fg())
                typeface = MintTheme.reg
            }.also { row.addView(it, LinearLayout.LayoutParams(cellW, cellH)) }
        }
        val total = altChars.size * cellW + dp(8)
        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val screenW = resources.displayMetrics.widthPixels
        altLeft = (loc[0] + anchor.width / 2 - total / 2).coerceIn(0, (screenW - total).coerceAtLeast(0))
        altCellW = cellW
        popup = PopupWindow(row, total, cellH + dp(8), false).apply {
            isTouchable = false
            isClippingEnabled = false
            showAtLocation(anchor, Gravity.NO_GRAVITY, altLeft, loc[1] - cellH - dp(16))
        }
        if (p.animations) {
            row.pivotX = (loc[0] + anchor.width / 2 - altLeft).toFloat()
            row.pivotY = (cellH + dp(8)).toFloat()
            row.scaleX = 0.6f; row.scaleY = 0.6f; row.alpha = 0.4f
            row.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200)
                .setInterpolator(OvershootInterpolator(1.8f)).start()
        }
        selectAlt(0)
    }

    private fun selectAlt(i: Int) {
        altSel = i
        altCells.forEachIndexed { j, tv ->
            val on = j == i
            tv.setTextColor(if (on) MintTheme.ON_ACCENT else fg())
            tv.background = if (on) GradientDrawable().apply {
                cornerRadius = dp(8).toFloat(); setColor(ACCENT)
            } else null
            if (p.animations) {
                val s = if (on) 1.18f else 1f
                tv.animate().scaleX(s).scaleY(s).setDuration(90).start()
            }
        }
    }

    private fun updateAltSelection(rawX: Float) {
        if (altCells.isEmpty()) return
        val i = ((rawX - altLeft - dp(4)) / altCellW).toInt().coerceIn(0, altCells.size - 1)
        if (i != altSel) { selectAlt(i); altCells[i].performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }

    private fun commitAlt() {
        if (altSel in altChars.indices) type(altChars[altSel].toString())
    }

    // ------------------------------------------------------------------ typing actions
    private fun type(s: String) {
        currentInputConnection?.commitText(s, 1)
        if (shift && !caps && s.isNotEmpty() && s[0].isLetter()) { shift = false; refreshLetters() }
        updateAutoShift()
    }

    private fun backspace() {
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        updateAutoShift()
    }

    private fun spaceTap() {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        if (p.doubleSpace && now - lastSpaceTap < 500) {
            val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                lastSpaceTap = 0
                updateAutoShift()
                return
            }
        }
        ic.commitText(" ", 1)
        lastSpaceTap = now
        updateAutoShift()
    }

    private fun toggleShift() {
        val now = SystemClock.uptimeMillis()
        when {
            now - lastShiftTap < 350 -> { caps = true; shift = true }
            caps -> { caps = false; shift = false }
            else -> shift = !shift
        }
        lastShiftTap = now
        refreshLetters()
        shiftIcons.forEach { bounce(it) }
    }

    private fun refreshLetters() = painters.forEach { it() }

    private fun updateAutoShift() {
        if (!p.autoCap || caps) return
        val ei = currentInputEditorInfo ?: return
        if ((ei.inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return
        val want = (currentInputConnection?.getCursorCapsMode(ei.inputType) ?: 0) != 0
        if (want != shift) { shift = want; refreshLetters() }
    }

    private fun enterLabel(): String {
        val ei = currentInputEditorInfo ?: return "return"
        if (ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "return"
        return when (ei.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> "go"
            EditorInfo.IME_ACTION_SEARCH -> "search"
            EditorInfo.IME_ACTION_SEND -> "send"
            EditorInfo.IME_ACTION_NEXT -> "next"
            EditorInfo.IME_ACTION_DONE -> "done"
            else -> "return"
        }
    }

    private fun enter() {
        val ei = currentInputEditorInfo
        val newline = ei == null || (ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (newline || !sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        updateAutoShift()
    }

    private fun startVoice() {
        try {
            for (imi in imm().enabledInputMethodList) {
                for (i in 0 until imi.subtypeCount) {
                    val st = imi.getSubtypeAt(i)
                    if (st.mode.equals("voice", ignoreCase = true)) {
                        switchInputMethod(imi.id, st)
                        return
                    }
                }
            }
        } catch (_: Throwable) { }
        toast("No voice input method is enabled")
    }

    // ------------------------------------------------------------------ feedback + helpers
    private fun haptic(v: View) {
        if (p.haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun click() {
        if (p.sound) getSystemService(AudioManager::class.java).playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
    }

    private fun imm() = getSystemService(InputMethodManager::class.java)

    private fun dark(): Boolean = when (p.theme) {
        1 -> false
        2 -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private fun fg(): Int = if (dark()) Color.WHITE else Color.BLACK

    private fun keyH(): Int {
        val screenPx = resources.configuration.screenHeightDp * resources.displayMetrics.density
        val base = minOf(dp(52), (screenPx * 0.085f).toInt()).coerceAtLeast(dp(34))
        return (base * p.heightScale / 100f).toInt().coerceAtLeast(dp(26))
    }

    private fun hGap() = dp(4)
    private fun vGap() = if (resources.configuration.screenHeightDp < 480) dp(2) else dp(4)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
