package cz.mintos.launcher

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** UI 5.0 building blocks shared by the apps: titles, pills, list rows, search fields and file icons. */

private val UI5_DIM = 0x99888888.toInt()
private val PHOTO_EXT = setOf("png", "jpg", "jpeg", "webp", "gif", "heic")
private val MUSIC_EXT = setOf("mp3", "m4a", "wav", "flac", "ogg", "aac")

/** Midnight today, in milliseconds. */
fun ui5DayStart(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

fun ui5Date(ms: Long): String = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(ms))

/** The clock time for today, the day and month otherwise. */
fun ui5Stamp(ms: Long): String =
    SimpleDateFormat(if (ms >= ui5DayStart()) "HH:mm" else "d MMM", Locale.getDefault()).format(Date(ms))

fun readableSize(bytes: Long): String = when {
    bytes >= 1073741824L -> String.format(Locale.US, "%.1f GB", bytes / 1073741824.0)
    bytes >= 1048576L -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

fun folderCountText(f: File): String {
    val n = f.listFiles()?.count { !it.name.startsWith(".") } ?: 0
    return if (n == 1) "1 item" else "$n items"
}

/** A large title with an optional caption underneath. */
fun Context.ui5Title(title: String, sub: String? = null): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    addView(tv(title, 22f, Theme.fg).apply { typeface = Theme.bold })
    if (sub != null) addView(tv(sub, 12f, UI5_DIM).apply { setPadding(0, dpi(2), 0, 0) })
}

/** A rounded card on the card colour. */
fun Context.ui5Card(pad: Int = 14): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dpi(pad), dpi(pad), dpi(pad), dpi(pad))
    background = round(Theme.card, 18)
}

/** A pill button: the accent when primary, otherwise on the card colour. */
fun Context.ui5Pill(label: String, primary: Boolean = false, click: () -> Unit): TextView =
    tv(label, 13f, if (primary) Color.WHITE else Theme.fg).apply {
        gravity = Gravity.CENTER
        typeface = Theme.bold
        setPadding(dpi(14), dpi(7), dpi(14), dpi(7))
        background = round(if (primary) Theme.accent else Theme.card, 14)
        setOnClickListener { UISounds.play("tap"); click() }
    }

/** A search field on the card colour. Callers add their own text watcher. */
fun Context.ui5Search(hint: String): EditText = EditText(this).apply {
    this.hint = hint
    setTextColor(Theme.fg)
    setHintTextColor(0x88888888.toInt())
    isSingleLine = true
    textSize = 13f
    background = round(Theme.card, 12)
    setPadding(dpi(12), dpi(8), dpi(12), dpi(8))
}

/** A list row: an optional icon, a title with a caption, an optional trailing view. Set the click on the result. */
fun Context.ui5Row(icon: View?, title: String, sub: String?, trailing: View? = null, selected: Boolean = false): LinearLayout =
    LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(10), dpi(8), dpi(10), dpi(8))
        if (selected) background = round(Theme.card, 12)
        if (icon != null) addView(icon, LinearLayout.LayoutParams(dpi(36), dpi(36)).apply { marginEnd = dpi(12) })
        val texts = LinearLayout(this@ui5Row).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(title, 14f, Theme.fg).apply { typeface = Theme.bold; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        if (sub != null) texts.addView(tv(sub, 11f, UI5_DIM).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        if (trailing != null) addView(trailing)
    }

/** A glyph on a tinted tile: a folder, a photo, music, or a generic document. */
fun Context.iconFor(folder: Boolean, ext: String = ""): ImageView {
    val e = ext.lowercase(Locale.ROOT)
    val (res, tint) = when {
        folder -> R.drawable.ic_folder to 0xFF0A84FF.toInt()
        e in PHOTO_EXT -> R.drawable.ic_photo to 0xFFFF9F0A.toInt()
        e in MUSIC_EXT -> R.drawable.ic_music to 0xFFFF375F.toInt()
        else -> R.drawable.ic_document to 0xFF8E8E93.toInt()
    }
    return ImageView(this).apply {
        setImageDrawable(this@iconFor.getDrawable(res))
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
        background = round(tint, 10)
    }
}

/** Settings sections: an emoji for the tile and the tile's tint. */
val SETTINGS_ICONS: Map<String, Pair<String, Int>> = mapOf(
    "General" to ("⚙️" to 0xFF8E8E93.toInt()),
    "Appearance" to ("🎨" to 0xFFAF52DE.toInt()),
    "Home Screen" to ("🏠" to 0xFFFF9F0A.toInt()),
    "Wallpaper" to ("🖼️" to 0xFF32ADE6.toInt()),
    "Displays" to ("🖥️" to 0xFF5856D6.toInt()),
    "Multitasking" to ("🗂️" to 0xFFFF2D55.toInt()),
    "Weather" to ("⛅" to 0xFF64D2FF.toInt()),
    "Dock" to ("📌" to 0xFF30B0C7.toInt()),
    "Input" to ("🖱️" to 0xFF636366.toInt()),
    "Keyboard" to ("⌨️" to 0xFF636366.toInt()),
    "Sound" to ("🔊" to 0xFFFF453A.toInt()),
    "Notifications" to ("🔔" to 0xFFFF3B30.toInt()),
    "Battery" to ("🔋" to 0xFF30D158.toInt()),
    "Users & Groups" to ("👥" to 0xFF5AC8FA.toInt()),
    "Storage" to ("💾" to 0xFF34C759.toInt()),
    "Software Update" to ("🔄" to 0xFF007AFF.toInt()),
    "About" to ("ℹ️" to 0xFF8E8E93.toInt()),
)

/** The account card at the top of the Settings sidebar. */
fun Context.profileCard(name: String, account: String): LinearLayout = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dpi(10), dpi(10), dpi(10), dpi(10))
    background = round(Theme.card, 16)
    addView(ImageView(this@profileCard).apply { setImageResource(R.drawable.logo_ui5); scaleType = ImageView.ScaleType.CENTER_CROP },
        LinearLayout.LayoutParams(dpi(40), dpi(40)).apply { marginEnd = dpi(10) })
    val texts = LinearLayout(this@profileCard).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(tv(name, 14f, Theme.fg).apply { typeface = Theme.bold; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
    texts.addView(tv("Account  $account", 11f, UI5_DIM).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
    addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
}

/** One Settings section in the sidebar: a tinted emoji tile and the name. The selected one sits on a card. */
fun Context.settingsItem(name: String, icon: String, tint: Int, selected: Boolean, click: () -> Unit): LinearLayout =
    LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(8), dpi(7), dpi(10), dpi(7))
        if (selected) background = round(Theme.card, 12)
        addView(tv(icon, 15f).apply { gravity = Gravity.CENTER; background = round((0x33 shl 24) or (tint and 0xFFFFFF), 8) },
            LinearLayout.LayoutParams(dpi(30), dpi(30)).apply { marginEnd = dpi(10) })
        addView(tv(name, 14f, Theme.fg).apply { typeface = if (selected) Theme.bold else Theme.reg; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        setOnClickListener { UISounds.play("tap"); click() }
    }

/** Runtime permissions for the built-in apps. The launcher calls [onResult] after the user answers a prompt. */
object AppAccess {
    var onResult: (() -> Unit)? = null
    fun has(c: Context, permission: String): Boolean =
        Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    fun ask(c: Context, permission: String, code: Int) {
        if (Build.VERSION.SDK_INT >= 23) (c as? Activity)?.requestPermissions(arrayOf(permission), code)
    }
}
