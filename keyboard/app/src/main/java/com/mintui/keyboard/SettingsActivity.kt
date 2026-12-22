package com.mintui.keyboard

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/** Widest the settings column gets. On a tablet it stops here and sits in the middle of the screen. */
private const val MAX_COLUMN_DP = 640

/** Keyboard settings in the MintOS 27 style: pill buttons and switches, rounded cards with a thin border. */
class SettingsActivity : Activity() {

    private lateinit var p: Prefs
    private lateinit var col: LinearLayout
    private var preview: KeyboardPreview? = null
    private var enabledMark: TextView? = null
    private var selectedMark: TextView? = null
    private var modelStatus: TextView? = null

    private val night get() =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val pageBg get() = MintTheme.bg(night)
    private val cardBg get() = MintTheme.card(night)
    private val fg get() = MintTheme.fg(night)
    private val muted get() = MintTheme.secondary(night)
    private val sep get() = MintTheme.separator(night)
    private val trackColor get() = MintTheme.control(night)
    private val accent = MintTheme.ACCENT
    private val danger = MintTheme.DANGER

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        MintTheme.load(this)
        p = Prefs(this)
        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(40))
        }
        val column = FrameLayout(this).apply {
            addView(col, FrameLayout.LayoutParams(
                minOf(resources.displayMetrics.widthPixels, dp(MAX_COLUMN_DP)), -2, Gravity.CENTER_HORIZONTAL))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(pageBg)
            addView(column, FrameLayout.LayoutParams(-1, -2))
            setOnApplyWindowInsetsListener { v, ins ->
                val s = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(s.left, s.top, s.right, s.bottom)
                ins
            }
        }
        setContentView(scroll)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun touched() { preview?.invalidate() }

    // ---------------------------------------------------------------- screen
    private fun buildUi() {
        col.removeAllViews()
        val imm = getSystemService(InputMethodManager::class.java)

        col.addView(tv(MintUI.NAME, 30f, fg, bold = true).apply { setPadding(dp(4), dp(12), 0, 0) })
        col.addView(tv("iPadOS-style keyboard · MintOS 27", 15f, muted).apply { setPadding(dp(4), 0, 0, dp(14)) })

        preview = KeyboardPreview(this, p)
        col.addView(preview, LinearLayout.LayoutParams(-1, -2))

        // ----- Setup
        col.addView(section("Set up"))
        enabledMark = tv("", 20f, accent, bold = true)
        selectedMark = tv("", 20f, accent, bold = true)
        col.addView(group(
            row("⌨️", 0xFF3FB3C8.toInt(), "Enable keyboard", "Turn on mintUI Keyboard in system settings", enabledMark) {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            },
            row("🔀", 0xFF5E5CE6.toInt(), "Switch keyboard", "Make mintUI Keyboard the active one", selectedMark) {
                imm.showInputMethodPicker()
            },
            testRow()
        ))

        // ----- Appearance
        col.addView(section("Appearance"))
        col.addView(group(
            segmentedRow("🌓", 0xFF636366.toInt(), "Theme", "theme", 0, "System", "Light", "Dark"),
            sliderRow("💧", 0xFF32ADE6.toInt(), "Background opacity", "bgOpacity", 0, 100, 72, "%"),
            sliderRow("🔲", 0xFF5E5CE6.toInt(), "Key opacity", "keyOpacity", 20, 100, 92, "%"),
            sliderRow("🌫️", 0xFF64D2FF.toInt(), "Background blur", "blur", 0, 100, 60, ""),
            sliderRow("⬜", 0xFFFF9F0A.toInt(), "Key corner radius", "corner", 2, 18, 9, " dp"),
            sliderRow("↕️", 0xFF30B0C7.toInt(), "Keyboard height", "height", 60, 130, 100, "%")
        ))
        col.addView(footer("Blur needs a device with window blur (Android 12+, off in some battery-saver modes)."))

        // ----- Layout
        col.addView(section("Layout"))
        col.addView(group(
            segmentedRow("🌍", 0xFF0A84FF.toInt(), "Language", "layout", 0, "English", "Čeština (QWERTZ)"),
            switchRow("🔢", 0xFF8E8E93.toInt(), "Hints on keys", "Small symbol on each key, flick down to type it", "hints", true),
            switchRow("🧰", 0xFF30D158.toInt(), "Shortcut bar", "Undo, redo, paste, handwriting, arrows", "shortcutBar", true),
            switchRow("⬆️", 0xFFFF9F0A.toInt(), "Push app up", "Keeps the text field visible. Off = true see-through", "resizeApp", true)
        ))

        // ----- Flick
        col.addView(section("Quick swipe"))
        col.addView(group(
            sliderRow("👇", 0xFFBF5AF2.toInt(), "Flick distance", "flickDp", 10, 34, 18, " dp"),
            switchRow("🫧", 0xFF3FB3C8.toInt(), "Key bubble", "While you flick, the hint grows in the bubble and it turns teal", "preview", true)
        ))
        col.addView(footer("Swipe down on a key to type the small symbol. The bubble shows what will be typed before you let go."))

        // ----- Pencil
        col.addView(section("Apple Pencil & handwriting"))
        modelStatus = tv("", 13f, muted)
        col.addView(group(
            switchRow("✍️", 0xFFFF9F0A.toInt(), "Scribble", "Write with a stylus straight into text fields", "scribble", true),
            sliderRow("⏱️", 0xFF8E8E93.toInt(), "Pause before converting", "scribbleDelay", 400, 1500, 800, " ms"),
            switchRow("␣", 0xFF30B0C7.toInt(), "Add space after word", null, "scribbleSpace", true),
            row("⬇️", 0xFF34C759.toInt(), "Handwriting model", "~20 MB per language, downloaded once", modelStatus) { downloadModel() }
        ))
        col.addView(footer("Hold the mic key or tap ✍️ in the shortcut bar for the handwriting pad. Uses Google ML Kit, so it needs Google Play services."))

        // ----- Typing
        col.addView(section("Typing"))
        col.addView(group(
            switchRow("🔠", 0xFF0A84FF.toInt(), "Auto-capitalise", null, "autoCap", true),
            switchRow("•", 0xFF5E5CE6.toInt(), "Double space = period", null, "doubleSpace", true),
            sliderRow("👆", 0xFF8E8E93.toInt(), "Long-press delay", "longPress", 200, 700, 350, " ms")
        ))
        col.addView(footer("Hold a letter for accents (á č ě ř ž…). Hold the space bar and slide to move the cursor."))

        // ----- Feel
        col.addView(section("Feel"))
        col.addView(group(
            switchRow("✨", 0xFFBF5AF2.toInt(), "Animations", null, "animations", true),
            switchRow("📳", 0xFF30D158.toInt(), "Vibration", null, "haptic", true),
            switchRow("🔊", 0xFFFF453A.toInt(), "Key sound", null, "sound", false)
        ))

        col.addView(pillButton("Reset all settings", danger, trackColor) { p.sp.edit().clear().apply(); buildUi(); updateStatus() },
            LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(22) })

        // ----- About, as on every MintOS app
        col.addView(section("About"))
        col.addView(aboutCard())

        updateStatus()
        refreshModelStatus()
        animateIn()
    }

    private fun updateStatus() {
        val imm = getSystemService(InputMethodManager::class.java)
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val cur = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        val selected = cur.startsWith(packageName)
        enabledMark?.apply { text = if (enabled) "✓" else "○"; setTextColor(if (enabled) accent else muted) }
        selectedMark?.apply { text = if (selected) "✓" else "○"; setTextColor(if (selected) accent else muted) }
    }

    private fun tag() = if (p.layout == 1) "cs-CZ" else "en-US"

    private fun refreshModelStatus() {
        val r = InkRecognizer.get(tag())
        modelStatus?.text = when (r.state) {
            InkRecognizer.State.READY -> "Ready"
            InkRecognizer.State.WORKING -> r.message
            InkRecognizer.State.FAILED -> r.message
            else -> "Tap to download"
        }
    }

    private fun downloadModel() {
        InkRecognizer.get(tag()).prepare { _, msg -> modelStatus?.text = msg }
    }

    private fun animateIn() {
        val anim = p.animations
        for (i in 0 until col.childCount) {
            val v = col.getChildAt(i)
            if (!anim) continue
            v.alpha = 0f
            v.translationY = dp(18).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(i * 28L).setDuration(340)
                .setInterpolator(DecelerateInterpolator(1.6f)).start()
        }
    }

    // ---------------------------------------------------------------- building blocks
    private fun tv(s: String, sp: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        typeface = if (bold) MintTheme.bold else MintTheme.reg
    }

    private fun section(s: String): TextView = tv(s.uppercase(), 12.5f, muted).apply {
        letterSpacing = 0.06f
        setPadding(dp(16), dp(26), 0, dp(7))
    }

    private fun footer(s: String): TextView = tv(s, 12.5f, muted).apply {
        setPadding(dp(16), dp(7), dp(16), 0)
    }

    /** An icon on a tinted tile, the way the MintOS Settings sidebar draws its sections. */
    private fun tile(sym: String, tint: Int): TextView = TextView(this).apply {
        text = sym
        gravity = Gravity.CENTER
        textSize = 15f
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor((0x33 shl 24) or (tint and 0xFFFFFF))
        }
    }

    /** A rounded card with a thin border (AppTheme: 18 px radius). */
    private fun card(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(18).toFloat()
        setColor(cardBg)
        setStroke(dp(1).coerceAtLeast(1), MintTheme.border(night))
    }

    private fun group(vararg rows: View): LinearLayout {
        val g = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = card()
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        rows.forEachIndexed { i, v ->
            if (i > 0) g.addView(View(this).apply { setBackgroundColor(sep) },
                LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(60) })
            g.addView(v, LinearLayout.LayoutParams(-1, -2))
        }
        return g
    }

    private fun row(icon: String, iconColor: Int, title: String, sub: String? = null,
                    trailing: View? = null, onClick: (() -> Unit)? = null): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            minimumHeight = dp(52)
        }
        r.addView(tile(icon, iconColor), LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(14) })
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.addView(tv(title, 16f, fg))
        if (sub != null) t.addView(tv(sub, 12.5f, muted))
        r.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        if (trailing != null) r.addView(trailing, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        if (onClick != null) {
            r.setOnClickListener { onClick() }
            r.background = RippleDrawable(ColorStateList.valueOf(sep), null, ColorDrawable(Color.WHITE))
        }
        return r
    }

    /** A MintOS pill button: filled with [fill], text in [color] (the accent pill uses the dark accent text). */
    private fun pillButton(label: String, color: Int, fill: Int, onClick: () -> Unit): TextView =
        tv(label, 14f, color, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(9), dp(20), dp(9))
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(fill) }
            setOnClickListener { onClick() }
        }

    private fun aboutCard(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = card()
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val logos = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        logos.addView(ImageView(this).apply {
            setImageResource(if (night) R.drawable.mintos_wordmark_white else R.drawable.mintos_wordmark_ink)
            adjustViewBounds = true
        }, LinearLayout.LayoutParams(dp(132), dp(30)))
        logos.addView(ImageView(this).apply { setImageResource(R.drawable.mintos_icon) },
            LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(12) })
        box.addView(logos)
        box.addView(tv("${MintUI.NAME} 2.1.0", 14f, fg, bold = true).apply { setPadding(0, dp(12), 0, 0) })
        box.addView(tv("The keyboard for MintOS 27 phones and tablets.", 12.5f, muted))
        return box
    }

    private fun testRow(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }
        box.addView(tile("🧪", 0xFFFF9F0A.toInt()), LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(14) })
        box.addView(EditText(this).apply {
            hint = "Try the keyboard here"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setTextColor(fg); setHintTextColor(muted)
            typeface = MintTheme.reg
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(MintTheme.field(night))
            }
            setPadding(dp(12), 0, dp(12), 0)
            textSize = 16f
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        return box
    }

    private fun switchRow(icon: String, color: Int, title: String, sub: String?, key: String, def: Boolean): View {
        val sw = IosSwitch(this, p.sp.getBoolean(key, def), night) { on ->
            p.sp.edit().putBoolean(key, on).apply()
            touched()
        }
        val r = row(icon, color, title, sub, sw)
        r.setOnClickListener { sw.toggle() }
        return r
    }

    private fun segmentedRow(icon: String, color: Int, title: String, key: String, def: Int, vararg options: String): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(row(icon, color, title))
        val seg = IosSegmented(this, options.toList(), p.sp.getInt(key, def), night, fg) { i ->
            p.sp.edit().putInt(key, i).apply()
            touched()
            if (key == "layout") refreshModelStatus()
        }
        box.addView(seg, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(16), 0, dp(16), dp(12))
        })
        return box
    }

    private fun sliderRow(icon: String, color: Int, title: String, key: String,
                          min: Int, max: Int, def: Int, unit: String): View {
        val cur = p.sp.getInt(key, def)
        val value = tv("$cur$unit", 15f, muted)
        val top = row(icon, color, title, null, value)
        top.minimumHeight = dp(46)
        val sb = SeekBar(this).apply {
            styleSlider(this, resources.displayMetrics.density, accent, trackColor)
            this.max = max - min
            progress = cur - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) {
                    value.text = "${pr + min}$unit"
                    if (fromUser) { p.sp.edit().putInt(key, pr + min).apply(); touched() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top)
            addView(sb, LinearLayout.LayoutParams(-1, dp(32)).apply {
                marginStart = dp(46); marginEnd = dp(2); bottomMargin = dp(8)
            })
        }
    }
}
