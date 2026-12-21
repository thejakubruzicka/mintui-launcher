package cz.mintos.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * One MintOS app the Updater looks after. Each app has its own GitHub releases, found by the tag prefix
 * (settings-v27.0-alpha.2 is a Settings release). [repo] null: no releases of its own yet; it comes with the Mint layer.
 */
data class MintApp(val id: String, val name: String, val pkg: String, val repo: String?, val tagPrefix: String, val about: String)

/** A release as its update.json describes it, plus the release's tag. */
data class AppRelease(val code: Long, val name: String, val date: String, val notes: List<String>,
                      val apkUrl: String, val sha256: String, val tag: String, val repo: String)

enum class AppPhase { UNKNOWN, CHECKING, UP_TO_DATE, AVAILABLE, NO_RELEASE, NOT_ON_GITHUB, NOT_INSTALLED, QUEUED, DOWNLOADING, INSTALLING, UPDATED, FAILED }

class AppState(val app: MintApp) {
    @Volatile var phase = AppPhase.UNKNOWN
    @Volatile var message = ""
    @Volatile var latest: AppRelease? = null
    @Volatile var progress = -1
}

object Catalog {
    const val REPO = "thejakubruzicka/mintui-launcher"
    val apps = listOf(
        MintApp("launcher", "mintUI", "cz.mintos.launcher", REPO, "launcher-v", "Home screen, Dock and the built-in apps"),
        MintApp("settings", "Settings", "cz.mintos.settings", REPO, "settings-v", "MintOS Settings"),
        MintApp("shell", "MintOS Shell", "cz.mintos.shell", REPO, "shell-v", "Notification shade, pop-ups and lock screen"),
        MintApp("keyboard", "mintUI Keyboard", "com.mintui.keyboard", null, "", "Comes with the Mint layer until it has releases of its own"),
        MintApp("updater", "Updater", "cz.mintos.updater", REPO, "updater-v", "Finds and installs updates for MintOS")
    )
}

/**
 * Checks GitHub for each app's newest release and installs it. A release is a GitHub release whose tag starts with
 * the app's prefix and that carries update.json ({versionCode, versionName, date, notes, apkUrl, sha256, package}).
 * A download installs only when its SHA-256, package name, version and signing key all match. As a privileged
 * system app the Updater installs without asking; otherwise Android asks for each one.
 */
object MintUpdates {
    private const val GITHUB_API = "https://api.github.com"
    const val CHANNEL_STABLE = 0
    const val CHANNEL_PREVIEW = 1
    const val ACTION_STATUS = "cz.mintos.updater.INSTALL_STATUS"
    const val EXTRA_PKG = "cz.mintos.updater.PKG"
    private const val PREFS = "updater"

    val states: List<AppState> = Catalog.apps.map { AppState(it) }
    fun state(pkg: String) = states.firstOrNull { it.app.pkg == pkg }
    val available get() = states.filter { it.phase == AppPhase.AVAILABLE }
    @Volatile var checking = false; private set
    @Volatile var installing = false; private set
    /** Why the last check could not reach GitHub, if it could not. */
    @Volatile var problem = ""; private set

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    fun listen(f: () -> Unit) { listeners.add(f) }
    fun unlisten(f: () -> Unit) { listeners.remove(f) }
    private fun changed() { main.post { listeners.forEach { it() } } }

    // ------------------------------------------------------------------ preferences

    fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** MintOS 27 Mobile is in testing, so the Updater starts on Preview (alpha and beta builds). */
    fun channel(c: Context) = prefs(c).getInt("channel", CHANNEL_PREVIEW)
    fun setChannel(c: Context, ch: Int) {
        prefs(c).edit().putInt("channel", ch).apply()
        states.forEach { it.latest = null; it.phase = AppPhase.UNKNOWN; it.message = "" }
        changed()
    }
    fun lastCheck(c: Context) = prefs(c).getLong("last_check", 0L)
    fun autoCheck(c: Context) = prefs(c).getBoolean("auto_check", true)
    fun setAutoCheck(c: Context, on: Boolean) { prefs(c).edit().putBoolean("auto_check", on).apply(); UpdateCheckJob.schedule(c) }

    // ------------------------------------------------------------------ packages

    fun installed(c: Context, pkg: String): PackageInfo? =
        try { c.packageManager.getPackageInfo(pkg, 0) } catch (e: PackageManager.NameNotFoundException) { null }
    @Suppress("DEPRECATION")
    fun code(p: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
    fun canInstallSilently(c: Context) = c.checkSelfPermission("android.permission.INSTALL_PACKAGES") == PackageManager.PERMISSION_GRANTED
    fun needsInstallPermission(c: Context) = !canInstallSilently(c) && !c.packageManager.canRequestPackageInstalls()
    fun allowInstalls(c: Context) {
        c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ------------------------------------------------------------------ network

    /** Debug builds can point at a local copy of the release API: adb shell setprop debug.mintos.updater.api http://127.0.0.1:8765 */
    private fun apiBase(): String {
        if (BuildConfig.DEBUG) SysProp.get("debug.mintos.updater.api").takeIf { it.isNotBlank() }?.let { return it.trimEnd('/') }
        return GITHUB_API
    }

    private fun open(url: String, api: Boolean): HttpURLConnection {
        val local = url.startsWith("http://127.0.0.1:") || url.startsWith("http://localhost:")
        require(url.startsWith("https://") || (BuildConfig.DEBUG && local)) { "only https addresses are allowed" }
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "MintOS-Updater")
        if (api) { c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28") }
        val rc = c.responseCode
        if (rc == 403 || rc == 429) throw IOException("GitHub is limiting requests for now. Try again in an hour")
        if (rc == 404) throw FileNotFoundException("not found on GitHub")
        if (rc !in 200..299) throw IOException("the server answered $rc")
        return c
    }
    private fun text(url: String, api: Boolean = false) = open(url, api).inputStream.bufferedReader().use { it.readText() }

    private fun why(e: Exception) = when (e) {
        is UnknownHostException, is ConnectException, is SocketTimeoutException -> "No internet connection"
        else -> e.message ?: e.javaClass.simpleName
    }

    // ------------------------------------------------------------------ checking

    /** Checks every app on its own thread; [done] (on the main thread) gets how many updates are ready. */
    fun check(ctx: Context, done: ((Int) -> Unit)? = null) {
        if (checking || installing) { done?.invoke(available.size); return }
        checking = true; problem = ""
        val app = ctx.applicationContext
        states.forEach { it.phase = AppPhase.CHECKING; it.message = "" }
        changed()
        Thread {
            val ch = channel(app)
            var reached = false
            states.groupBy { it.app.repo }.forEach { (repo, group) ->
                if (repo == null) {
                    group.forEach { s ->
                        s.latest = null
                        s.phase = if (installed(app, s.app.pkg) == null) AppPhase.NOT_INSTALLED else AppPhase.NOT_ON_GITHUB
                        s.message = if (s.phase == AppPhase.NOT_INSTALLED) "Not installed" else "Comes with the Mint layer"
                    }
                    return@forEach
                }
                try {
                    // One request per repository: its newest releases, all apps together
                    val releases = JSONArray(text("${apiBase()}/repos/$repo/releases?per_page=50", api = true))
                    reached = true
                    group.forEach { resolve(app, it, releases, ch) }
                } catch (e: Exception) {
                    problem = why(e)
                    group.forEach { it.phase = AppPhase.FAILED; it.message = "Couldn't check: ${why(e)}" }
                }
            }
            if (reached) prefs(app).edit().putLong("last_check", System.currentTimeMillis()).apply()
            checking = false
            changed()
            val n = available.size
            main.post { done?.invoke(n) }
        }.start()
    }

    /** Finds [s]'s newest release in [releases] (newest first, as GitHub lists them) and compares it with what is installed. */
    private fun resolve(c: Context, s: AppState, releases: JSONArray, ch: Int) {
        val have = installed(c, s.app.pkg)
        if (have == null) { s.latest = null; s.phase = AppPhase.NOT_INSTALLED; s.message = "Not installed"; return }
        try {
            for (i in 0 until releases.length()) {
                val r = releases.getJSONObject(i)
                val tag = r.optString("tag_name")
                if (r.optBoolean("draft") || !tag.startsWith(s.app.tagPrefix)) continue
                if (r.optBoolean("prerelease") && ch == CHANNEL_STABLE) continue
                val assets = r.optJSONArray("assets") ?: continue
                val manifestUrl = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name") == "update.json" }?.optString("browser_download_url") ?: continue
                val m = JSONObject(text(manifestUrl))
                val pkg = m.optString("package")
                require(pkg.isEmpty() || pkg == s.app.pkg) { "release $tag is for $pkg" }
                val notes = m.optJSONArray("notes") ?: JSONArray()
                val rel = AppRelease(m.getLong("versionCode"), m.getString("versionName"), m.optString("date"),
                    (0 until notes.length()).map { notes.getString(it) }, m.getString("apkUrl"),
                    m.optString("sha256").lowercase(Locale.ROOT), tag, s.app.repo ?: "")
                require(rel.sha256.matches(Regex("[0-9a-f]{64}"))) { "release $tag has no valid checksum" }
                s.latest = rel
                if (rel.code > code(have)) { s.phase = AppPhase.AVAILABLE; s.message = "${rel.name} is ready" }
                else { s.phase = AppPhase.UP_TO_DATE; s.message = "Up to date" }
                return
            }
            s.latest = null; s.phase = AppPhase.NO_RELEASE
            s.message = if (ch == CHANNEL_STABLE) "No stable release yet" else "No release yet"
        } catch (e: Exception) {
            s.phase = AppPhase.FAILED; s.message = "Couldn't read its release: ${why(e)}"
        }
    }

    // ------------------------------------------------------------------ installing

    private val waiting = ConcurrentHashMap<String, CountDownLatch>()
    private val failures = ConcurrentHashMap<String, String>()

    /** Installs the ready updates in [targets] one after another. The Updater goes last: installing it restarts it. */
    fun install(ctx: Context, targets: List<AppState>) {
        if (installing || checking) return
        val list = targets.filter { it.phase == AppPhase.AVAILABLE && it.latest != null }.sortedBy { it.app.pkg == ctx.packageName }
        if (list.isEmpty()) return
        installing = true
        list.forEach { it.phase = AppPhase.QUEUED; it.message = "Waiting" }
        changed()
        val app = ctx.applicationContext
        Thread {
            list.forEach { installOne(app, it) }
            installing = false
            changed()
        }.start()
    }

    private fun installOne(c: Context, s: AppState) {
        val rel = s.latest ?: return
        val dir = File(c.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "${s.app.pkg}-${rel.code}.apk")
        try {
            s.phase = AppPhase.DOWNLOADING; s.progress = 0; s.message = "Downloading ${rel.name}"; changed()
            download(rel.apkUrl, file, rel.sha256) { p -> s.progress = p; changed() }
            verify(c, s.app, rel, file)
            s.phase = AppPhase.INSTALLING; s.progress = -1; s.message = "Installing ${rel.name}"; changed()
            val latch = CountDownLatch(1)
            waiting[s.app.pkg] = latch; failures.remove(s.app.pkg)
            commit(c, s.app.pkg, file)
            if (!latch.await(5, TimeUnit.MINUTES)) throw IOException("the installer didn't answer")
            failures.remove(s.app.pkg)?.let { throw IOException(it) }
            s.phase = AppPhase.UPDATED; s.message = "Updated to ${rel.name}"
        } catch (e: Exception) {
            s.phase = AppPhase.FAILED; s.message = "Update failed: ${why(e)}"
        } finally {
            waiting.remove(s.app.pkg); file.delete(); s.progress = -1; changed()
        }
    }

    private fun download(url: String, file: File, sha256: String, progress: (Int) -> Unit) {
        val md = MessageDigest.getInstance("SHA-256")
        val conn = open(url, api = false)
        val total = conn.contentLengthLong
        var done = 0L; var step = -1
        conn.inputStream.use { inp ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n); md.update(buf, 0, n); done += n
                    if (total > 0) { val p = (done * 100 / total).toInt(); if (p / 5 != step) { step = p / 5; progress(p) } }
                }
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        if (hex != sha256) { file.delete(); throw IOException("the download didn't match its checksum") }
    }

    /** The download must be the same app, the version its release names, newer than what is installed, and signed with the same key. */
    @Suppress("DEPRECATION")
    private fun verify(c: Context, app: MintApp, rel: AppRelease, file: File) {
        val pm = c.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val arc = pm.getPackageArchiveInfo(file.path, flags) ?: throw IOException("the download isn't an app")
        if (arc.packageName != app.pkg) throw IOException("the download is ${arc.packageName}, not ${app.pkg}")
        if (code(arc) != rel.code) throw IOException("the download is build ${code(arc)}, but its release says ${rel.code}")
        val cur = pm.getPackageInfo(app.pkg, flags)
        if (code(arc) <= code(cur)) throw IOException("it isn't newer than the installed version")
        val a = signers(arc); val b = signers(cur)
        if (a.isEmpty() || a != b) throw IOException("it's signed with a different key than the installed app")
    }

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.orEmpty().map { s -> md.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    private fun commit(c: Context, pkg: String, apk: File) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(pkg)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            session.openWrite("base.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            val status = Intent(c, UpdaterInstallReceiver::class.java).setAction(ACTION_STATUS).putExtra(EXTRA_PKG, pkg)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(c, id, status, flags).intentSender)
        } catch (e: Exception) {
            session.abandon(); throw e
        } finally {
            session.close()
        }
    }

    /** The installer's answer for [pkg]. Without the privileged permission Android first asks the user to confirm. */
    internal fun onResult(c: Context, pkg: String, status: Int, msg: String?, confirm: Intent?) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirm != null) c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                state(pkg)?.let { it.message = "Confirm the update on the screen"; changed() }
                return
            }
            PackageInstaller.STATUS_SUCCESS -> failures.remove(pkg)
            else -> failures[pkg] = msg ?: "the installer said no ($status)"
        }
        waiting[pkg]?.countDown()
    }
}

/** Receives the installer's answer for each update. */
class UpdaterInstallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pkg = i.getStringExtra(MintUpdates.EXTRA_PKG) ?: i.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME) ?: return
        val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_INTENT)
        MintUpdates.onResult(c, pkg, status, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), confirm)
    }
}

/** Schedules the background check after boot and after the Updater itself is updated. */
class UpdaterBoot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) UpdateCheckJob.schedule(c)
    }
}

/** The background check: twice a day when online. It sends one notification per new set of updates. */
class UpdateCheckJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        MintUpdates.check(this) { notifyIfNew(this); jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters) = true

    companion object {
        private const val ID = 2701
        private const val CHANNEL = "updates"

        fun schedule(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java) ?: return
            if (!MintUpdates.autoCheck(c)) { js.cancel(ID); return }
            if (js.getPendingJob(ID) != null) return
            js.schedule(JobInfo.Builder(ID, ComponentName(c, UpdateCheckJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(12 * 60 * 60 * 1000L)
                .setPersisted(true)
                .build())
        }

        fun notifyIfNew(c: Context) {
            val ready = MintUpdates.available
            val key = ready.joinToString(",") { "${it.app.pkg}:${it.latest?.code}" }
            val prefs = MintUpdates.prefs(c)
            if (ready.isEmpty() || key == prefs.getString("notified", "")) return
            prefs.edit().putString("notified", key).apply()
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Updates", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, 0, Intent(c, UpdaterActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(1, Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.g_update)
                .setContentTitle(if (ready.size == 1) "An update is ready" else "${ready.size} updates are ready")
                .setContentText(ready.joinToString(", ") { "${it.app.name} ${it.latest?.name}" })
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
        }
    }
}
