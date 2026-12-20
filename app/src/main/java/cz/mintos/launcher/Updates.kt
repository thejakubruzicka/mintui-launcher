package cz.mintos.launcher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One published version: its notes and, for updates, where the APK is and its SHA-256. */
data class ReleaseNote(
    val code: Int,
    val name: String,
    val date: String,
    val notes: List<String>,
    val apkUrl: String = "",
    val sha256: String = ""
)

enum class UpdatePhase { NOT_CONFIGURED, IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, INSTALLING, NEEDS_INSTALL_PERMISSION, FAILED }

/**
 * Over-the-air updates. The app fetches a JSON manifest from BuildConfig.UPDATE_URL, downloads the APK it names,
 * checks its SHA-256 and hands it to the system installer. The installer still asks the user to confirm.
 * Manifest format: {"versionCode": 11, "versionName": "4.4", "date": "2027-01-10", "notes": ["..."],
 *                   "apkUrl": "https://...", "sha256": "<64 hex chars>"}
 */
object Updates {
    const val ACTION_STATUS = "cz.mintos.launcher.action.INSTALL_STATUS"
    private const val PREFS = "mintde"
    private const val LAST_CHECK = "upd_last"
    private val main = Handler(Looper.getMainLooper())

    @Volatile var phase = UpdatePhase.IDLE
    @Volatile var message = ""
    @Volatile var latest: ReleaseNote? = null
    /** Set by the Software Update page so it redraws when a check or download changes state. */
    @Volatile var onChange: (() -> Unit)? = null

    val configured: Boolean get() = BuildConfig.UPDATE_URL.isNotBlank()

    internal fun publish(p: UpdatePhase, msg: String = "") {
        phase = p; message = msg
        main.post { onChange?.invoke() }
    }

    /** Local changelog bundled in assets/changelog.json, newest first. */
    fun history(ctx: Context): List<ReleaseNote> {
        val text = ctx.assets.open("changelog.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        return (0 until arr.length()).map { parse(arr.getJSONObject(it)) }.sortedByDescending { it.code }
    }

    private fun parse(o: JSONObject): ReleaseNote {
        val notes = o.optJSONArray("notes") ?: JSONArray()
        return ReleaseNote(
            code = o.getInt("versionCode"),
            name = o.getString("versionName"),
            date = o.optString("date"),
            notes = (0 until notes.length()).map { notes.getString(it) },
            apkUrl = o.optString("apkUrl"),
            sha256 = o.optString("sha256").lowercase(Locale.ROOT)
        )
    }

    /** Opens a connection; only HTTPS, plus loopback HTTP for testing with `adb reverse`. */
    private fun open(url: String): HttpURLConnection {
        require(url.startsWith("https://") || url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost")) { "update address must use https" }
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        if (c.responseCode !in 200..299) throw IOException("server answered ${c.responseCode}")
        return c
    }

    fun check(ctx: Context) {
        if (!configured) { publish(UpdatePhase.NOT_CONFIGURED, "No update server is set up in this build."); return }
        publish(UpdatePhase.CHECKING, "Checking for updates…")
        val app = ctx.applicationContext
        Thread {
            try {
                val text = open(BuildConfig.UPDATE_URL).inputStream.bufferedReader().use { it.readText() }
                val m = parse(JSONObject(text))
                require(m.apkUrl.isNotBlank() && m.sha256.matches(Regex("[0-9a-f]{64}"))) { "manifest has no valid apkUrl and sha256" }
                latest = m
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(LAST_CHECK, System.currentTimeMillis()).apply()
                if (m.code > BuildConfig.VERSION_CODE) publish(UpdatePhase.AVAILABLE, "Version ${m.name} is ready to download.")
                else publish(UpdatePhase.UP_TO_DATE, "mintUI is up to date.")
            } catch (e: Exception) {
                publish(UpdatePhase.FAILED, "Couldn't check for updates: ${e.message ?: e.javaClass.simpleName}")
            }
        }.start()
    }

    fun allowInstalls(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Downloads the latest APK, verifies it and starts the system installer session. */
    fun install(ctx: Context) {
        val m = latest ?: return
        if (phase == UpdatePhase.DOWNLOADING || phase == UpdatePhase.INSTALLING) return
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            publish(UpdatePhase.NEEDS_INSTALL_PERMISSION, "Allow mintUI to install apps, then tap Download and install again.")
            return
        }
        publish(UpdatePhase.DOWNLOADING, "Downloading ${m.name}…")
        val app = ctx.applicationContext
        Thread {
            try {
                val dir = File(app.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val file = File(dir, "mintui-${m.code}.apk")
                val digest = MessageDigest.getInstance("SHA-256")
                val conn = open(m.apkUrl)
                val total = conn.contentLength.toLong()
                var done = 0L
                var lastStep = -1
                conn.inputStream.use { inp ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val step = (done * 10 / total).toInt()   // repaint every 10%, not every chunk
                                if (step != lastStep) { lastStep = step; publish(UpdatePhase.DOWNLOADING, "Downloading ${m.name}: ${step * 10}%") }
                            }
                        }
                    }
                }
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                if (hex != m.sha256) { file.delete(); throw IOException("the download did not match its checksum") }
                publish(UpdatePhase.INSTALLING, "Installing ${m.name}…")
                commit(app, file)
            } catch (e: Exception) {
                publish(UpdatePhase.FAILED, "Update failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }.start()
    }

    private fun commit(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            session.openWrite("mintui.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
            }
            val status = Intent(ctx, InstallReceiver::class.java).setAction(ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(ctx, id, status, flags).intentSender)
        } catch (e: Exception) {
            session.abandon()
            throw e
        } finally {
            session.close()
        }
    }
}

/** Receives the installer's result. Shows the system confirmation screen when the installer asks for it. */
class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(ctx: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(confirm)
                    Updates.publish(UpdatePhase.INSTALLING, "Confirm the update on the screen.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Updates.publish(UpdatePhase.UP_TO_DATE, "mintUI was updated.")
            else -> {
                val why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status"
                Updates.publish(UpdatePhase.FAILED, "Install failed: $why")
            }
        }
    }
}

/**
 * Settings > Software Update: installed version, update status, what's new and the version history.
 * [rerender] redraws the page after a background check or download changes state.
 */
fun Context.softwareUpdatePage(rerender: () -> Unit): View {
    Updates.onChange = rerender
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(14), dpi(16), dpi(14)); background = round(Theme.card, 14) }
    fun gap(v: View) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(10) })
    val dim = 0x99888888.toInt()

    val phase = Updates.phase
    val pending = Updates.latest?.takeIf { it.code > BuildConfig.VERSION_CODE }
    val headline = when (phase) {
        UpdatePhase.NOT_CONFIGURED -> "Updates are not set up"
        UpdatePhase.IDLE -> "Check for updates"
        UpdatePhase.CHECKING -> "Checking for updates…"
        UpdatePhase.UP_TO_DATE -> "Your mintUI is up to date"
        UpdatePhase.AVAILABLE -> "Version ${pending?.name ?: Updates.latest?.name} is available"
        UpdatePhase.DOWNLOADING -> "Downloading update"
        UpdatePhase.INSTALLING -> "Installing update"
        UpdatePhase.NEEDS_INSTALL_PERMISSION -> "Allow app installs first"
        UpdatePhase.FAILED -> "Something went wrong"
    }

    val status = card()
    status.addView(tv("mintUI ${Release.VERSION}  ·  build ${BuildConfig.VERSION_CODE}", 13f, dim))
    status.addView(tv(headline, 20f).apply { typeface = Theme.bold; setPadding(0, dpi(6), 0, dpi(4)) })
    if (Updates.message.isNotBlank()) status.addView(tv(Updates.message, 13f))
    val last = getSharedPreferences("mintde", Context.MODE_PRIVATE).getLong("upd_last", 0L)
    status.addView(tv(if (last > 0) "Last checked ${SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(last))}" else "Never checked", 12f, dim)
        .apply { setPadding(0, dpi(6), 0, 0) })

    val busy = phase == UpdatePhase.CHECKING || phase == UpdatePhase.DOWNLOADING || phase == UpdatePhase.INSTALLING
    val actions = LinearLayout(this).apply { setPadding(0, dpi(12), 0, 0) }
    if (phase == UpdatePhase.NOT_CONFIGURED) { /* nothing to press without a server */ }
    else actions.addView(chip("Check for updates") { if (!busy) Updates.check(this) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dpi(10) })
    if (pending != null && !busy) actions.addView(chip("Download and install") { Updates.install(this) }, LinearLayout.LayoutParams(-2, -2))
    if (phase == UpdatePhase.NEEDS_INSTALL_PERMISSION) actions.addView(chip("Allow installs") { Updates.allowInstalls(this) }, LinearLayout.LayoutParams(-2, -2))
    status.addView(actions)
    gap(status)

    // What's new: the pending update's notes, otherwise nothing extra (the history below covers the installed version).
    if (pending != null) {
        val c = card()
        c.addView(tv("What's new in ${pending.name}", 16f).apply { typeface = Theme.bold })
        for (n in pending.notes) c.addView(tv("•  $n", 13f).apply { setPadding(0, dpi(6), 0, 0) })
        gap(c)
    }

    val history = try { Updates.history(this) } catch (e: Exception) { emptyList() }
    val hist = card()
    hist.addView(tv("Version history", 16f).apply { typeface = Theme.bold })
    for (r in history) {
        val installed = if (r.code == BuildConfig.VERSION_CODE) "  ·  installed" else ""
        hist.addView(tv("${r.name}  ·  ${r.date.ifBlank { "date not recorded" }}$installed", 14f).apply { typeface = Theme.bold; setPadding(0, dpi(12), 0, 0) })
        for (n in r.notes) hist.addView(tv("•  $n", 13f).apply { setPadding(0, dpi(3), 0, 0) })
    }
    gap(hist)
    return col
}
