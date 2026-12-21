package cz.mintos.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Software Update: every MintOS app in one place. Each app is released on its own on GitHub; this screen
 * gathers them, says what is new and installs them one by one or all together.
 */
class UpdaterActivity : MintActivity() {
    private lateinit var nav: MintNav
    private var refresh: () -> Unit = {}
    private var homeRefresh: () -> Unit = {}
    private val onChange: () -> Unit = { refresh() }

    override fun onCreate(st: Bundle?) {
        super.onCreate(st)
        nav = MintNav(root)
        nav.root(home())
        onBack = { nav.pop { refresh = homeRefresh; refresh() } }
        MintUpdates.listen(onChange)
        UpdateCheckJob.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        // A fresh start knows nothing yet: look now
        if (MintUpdates.states.all { it.phase == AppPhase.UNKNOWN }) MintUpdates.check(this)
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onDestroy() { MintUpdates.unlisten(onChange); super.onDestroy() }

    // ------------------------------------------------------------------ helpers

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    private fun LinearLayout.group(header: String? = null, vararg rows: View) =
        addView(MintGroup(this@UpdaterActivity, header).also { g -> rows.forEach { g.add(it) } })
    private fun smallButton(label: String, click: () -> Unit) = mintButton(label, true, click).apply {
        textSize = 13f; setPadding(dpi(14), dpi(6), dpi(14), dpi(6))
    }
    private fun mintLayer() = Regex("Mint layer (v[0-9.]+)").find(SysProp.get("ro.mintos.version"))?.groupValues?.get(1) ?: "not installed"
    private fun lastChecked(): String {
        val t = MintUpdates.lastCheck(this)
        if (t == 0L) return "Not checked yet"
        val now = System.currentTimeMillis()
        if (now - t < 60_000L) return "Last checked just now"
        return "Last checked " + DateUtils.getRelativeTimeSpanString(t, now, DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar { it.lowercase() }
    }
    private fun appIcon(s: AppState, size: Int = 36) = ImageView(this).apply {
        val d = try { packageManager.getApplicationIcon(s.app.pkg) } catch (e: PackageManager.NameNotFoundException) { null }
        if (d != null) setImageDrawable(d) else { setImageResource(R.drawable.g_apps); imageTintList = ColorStateList.valueOf(dimText) }
        layoutParams = LinearLayout.LayoutParams(dpi(size), dpi(size))
    }

    private fun startInstall(list: List<AppState>) {
        if (MintUpdates.needsInstallPermission(this)) {
            toast("Allow Updater to install apps, then try again")
            MintUpdates.allowInstalls(this); return
        }
        MintUpdates.install(this, list)
    }

    // ------------------------------------------------------------------ the first page

    private fun home(): View {
        val p = MintPage(this, "Software Update")
        p.action(R.drawable.k_reload, "Check for updates") { MintUpdates.check(this) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        p.scrolling(col)
        homeRefresh = {
            col.removeAllViews()
            col.addView(hero())
            col.group("MintOS apps", *MintUpdates.states.map { appRow(it) }.toTypedArray())
            col.group("System",
                mintRow("Mint layer", "Fonts, icons, overlays and the boot animation. Updated with Magisk", glyphTile(R.drawable.g_mintos_logo, Theme.accent), value = mintLayer()),
                mintRow("Android", "${SysProp.get("ro.mintos.base", "LineageOS")}  ·  security patch ${Build.VERSION.SECURITY_PATCH}",
                    glyphTile(R.drawable.g_android, 0xFF30B85C.toInt()), value = Build.VERSION.RELEASE))
            col.group("Options", channelRow(),
                mintRow("Check automatically", "Twice a day, with a notification when something is ready",
                    trailing = GSwitch(this, MintUpdates.autoCheck(this)) { MintUpdates.setAutoCheck(this, it) }))
            col.addView(tv("Every MintOS app has its own releases on GitHub, so each one updates on its own. A download installs " +
                "only if its checksum and the MintOS signing key match.", 12f, dimText).apply { setPadding(dpi(16), dpi(14), dpi(16), 0) })
        }
        homeRefresh(); refresh = homeRefresh
        return p
    }

    /** The MintOS card at the top: what is installed, the state of things and the main button. */
    private fun hero(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dpi(18), dpi(22), dpi(18), dpi(18)); background = round(Theme.card, 22)
        addView(ImageView(this@UpdaterActivity).apply { setImageResource(R.drawable.g_mintos_logo); imageTintList = ColorStateList.valueOf(Theme.accent) },
            LinearLayout.LayoutParams(dpi(64), dpi(64)))
        addView(tv("MintOS 27 Mobile", 22f).apply { typeface = Theme.bold; gravity = Gravity.CENTER; setPadding(0, dpi(10), 0, 0) })
        addView(tv("Mint layer ${mintLayer()}  ·  Android ${Build.VERSION.RELEASE}", 13f, dimText).apply { gravity = Gravity.CENTER })
        val ready = MintUpdates.available
        val failed = MintUpdates.states.filter { it.phase == AppPhase.FAILED }
        val busy = MintUpdates.states.firstOrNull { it.phase == AppPhase.DOWNLOADING || it.phase == AppPhase.INSTALLING }
        val (title, sub) = when {
            MintUpdates.installing -> "Installing updates" to (busy?.let { "${it.app.name}: ${it.message}" + if (it.progress >= 0) " (${it.progress}%)" else "" } ?: "Getting ready")
            MintUpdates.checking -> "Checking for updates" to "Looking at each app's releases on GitHub"
            ready.isNotEmpty() -> (if (ready.size == 1) "1 update is ready" else "${ready.size} updates are ready") to ready.joinToString(", ") { it.app.name }
            MintUpdates.problem.isNotEmpty() -> "Couldn't check for updates" to MintUpdates.problem
            failed.isNotEmpty() -> "Something went wrong" to "${failed[0].app.name}: ${failed[0].message}"
            MintUpdates.lastCheck(this@UpdaterActivity) == 0L -> "Not checked yet" to "Check to see what's new"
            else -> "MintOS is up to date" to lastChecked()
        }
        addView(tv(title, 17f).apply { typeface = Theme.bold; gravity = Gravity.CENTER; setPadding(0, dpi(16), 0, dpi(2)) })
        addView(tv(sub, 13f, dimText).apply { gravity = Gravity.CENTER })
        val button = when {
            MintUpdates.installing || MintUpdates.checking -> null
            ready.isNotEmpty() -> mintButton(if (ready.size == 1) "Update ${ready[0].app.name}" else "Update all", true) { startInstall(ready) }
            else -> mintButton("Check for updates", true) { MintUpdates.check(this@UpdaterActivity) }
        }
        if (button != null) addView(button, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(16) })
    }

    private fun appRow(s: AppState): View {
        val have = MintUpdates.installed(this, s.app.pkg)
        val version = have?.versionName ?: "not installed"
        val rel = s.latest
        val sub = when (s.phase) {
            AppPhase.UNKNOWN -> "Version $version"
            AppPhase.CHECKING -> "Version $version  ·  Checking"
            AppPhase.AVAILABLE -> "Version $version  ·  ${rel?.name} is ready"
            AppPhase.QUEUED -> "${rel?.name}  ·  Waiting"
            AppPhase.DOWNLOADING -> "Downloading ${rel?.name}"
            AppPhase.INSTALLING -> "Installing ${rel?.name}"
            AppPhase.FAILED -> s.message
            else -> "Version $version  ·  ${s.message}"
        }
        val trailing: View? = when (s.phase) {
            AppPhase.AVAILABLE -> if (MintUpdates.installing) null else smallButton("Update") { startInstall(listOf(s)) }
            AppPhase.DOWNLOADING -> tv(if (s.progress >= 0) "${s.progress}%" else "", 14f, Theme.accent).apply { typeface = Theme.bold; setPadding(dpi(8), 0, dpi(4), 0) }
            AppPhase.UPDATED, AppPhase.UP_TO_DATE -> glyph(R.drawable.k_check, Theme.accent, 20)
            else -> null
        }
        return mintRow(s.app.name, sub, appIcon(s), trailing = trailing, chevron = trailing == null) { details(s) }
    }

    private fun channelRow(): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(52); setPadding(dpi(14), dpi(10), dpi(12), dpi(10))
        addView(LinearLayout(this@UpdaterActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv("Update channel", 16f))
            addView(tv(if (MintUpdates.channel(this@UpdaterActivity) == MintUpdates.CHANNEL_PREVIEW) "Alpha and beta builds as soon as they're out"
                else "Only finished releases", 13f, dimText))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(segmented(listOf("Stable", "Preview"), MintUpdates.channel(this@UpdaterActivity)) { ch ->
            if (ch != MintUpdates.channel(this@UpdaterActivity) && !MintUpdates.installing) {
                MintUpdates.setChannel(this@UpdaterActivity, ch); MintUpdates.check(this@UpdaterActivity)
            }
        })
    }

    // ------------------------------------------------------------------ one app

    private fun details(s: AppState) {
        val p = MintPage(this, s.app.name, s.app.about, "Software Update") { nav.pop { refresh = homeRefresh; refresh() } }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        p.scrolling(col)
        val redraw = {
            col.removeAllViews()
            val have = MintUpdates.installed(this, s.app.pkg)
            val rel = s.latest
            col.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(16), dpi(16), dpi(16), dpi(16)); background = round(Theme.card, 18)
                addView(appIcon(s, 56), LinearLayout.LayoutParams(dpi(56), dpi(56)).apply { marginEnd = dpi(14) })
                addView(LinearLayout(this@UpdaterActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(tv(s.app.name, 18f).apply { typeface = Theme.bold })
                    addView(tv(if (have != null) "Version ${have.versionName} (build ${MintUpdates.code(have)})" else "Not installed", 13f, dimText))
                    addView(tv(s.message.ifEmpty { "Not checked yet" } + if (s.phase == AppPhase.DOWNLOADING && s.progress >= 0) " (${s.progress}%)" else "",
                        13f, if (s.phase == AppPhase.FAILED) 0xFFFF453A.toInt() else Theme.accent).apply { setPadding(0, dpi(2), 0, 0) })
                }, LinearLayout.LayoutParams(0, -2, 1f))
            })
            if (s.phase == AppPhase.AVAILABLE && rel != null && !MintUpdates.installing)
                col.addView(mintButton("Update to ${rel.name}", true) { startInstall(listOf(s)) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
            if (rel != null) {
                val g = MintGroup(this, "What's new in ${rel.name}")
                if (rel.notes.isEmpty()) g.add(mintRow("No notes for this release"))
                rel.notes.forEach { n -> g.add(tv("•  $n", 15f).apply { setPadding(dpi(14), dpi(11), dpi(14), dpi(11)) }) }
                col.addView(g)
                col.group("Release",
                    mintRow("Version", if (rel.date.isNotEmpty()) "Released ${rel.date}" else null, value = rel.name),
                    mintRow("On GitHub", "${rel.repo}  ·  ${rel.tag}", glyphTile(R.drawable.k_share, 0xFF636B69.toInt(), 30), chevron = true) {
                        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${rel.repo}/releases/tag/${rel.tag}"))) }
                        catch (e: Exception) { toast("No browser to open it in") }
                    })
            } else if (s.app.repo == null) {
                col.group("Updates", mintRow("Comes with the Mint layer", "It gets its own releases later; until then a new Mint layer brings new versions"))
            }
        }
        redraw(); refresh = redraw
        nav.push(p)
    }
}
