package cz.mintos.launcher

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.View
import android.widget.Toast
import java.text.Collator

/** Android apps that get a MintOS icon from the design sheet, by package. */
private val MINTOS_ICONS = mapOf(
    "com.android.settings" to R.drawable.mi_settings_icon,
    "org.lineageos.aperture" to R.drawable.mi_camera_icon,
    "com.android.deskclock" to R.drawable.mi_clock_icon,
    "org.lineageos.glimpse" to R.drawable.mi_photos_icon,
    "com.android.gallery3d" to R.drawable.mi_photos_icon,
)

/** One launchable activity of an app, for one user profile (the personal one or a work profile). */
class AppEntry(val info: LauncherActivityInfo, serial: Long) {
    val component: ComponentName get() = info.componentName
    val user: UserHandle get() = info.user
    val pkg: String get() = component.packageName
    val label: String = info.label.toString()
    /** Stable across restarts: the component and the profile's serial number. Saved for the Dock. */
    val key: String = component.flattenToShortString() + "#" + serial
}

/**
 * The apps, from Android's LauncherApps service: every profile, kept current by its callbacks, with the
 * system's own icons and shortcuts. Launches go through LauncherApps too, so Android animates them from the icon.
 */
class AppRepository(private val ctx: Context, private val onChanged: () -> Unit) {
    private val la = ctx.getSystemService(LauncherApps::class.java)
    private val um = ctx.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val icons = HashMap<String, Drawable>()
    var apps: List<AppEntry> = emptyList()
        private set

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(p: String, u: UserHandle) = changed(p)
        override fun onPackageAdded(p: String, u: UserHandle) = changed(p)
        override fun onPackageChanged(p: String, u: UserHandle) = changed(p)
        override fun onPackagesAvailable(ps: Array<out String>, u: UserHandle, replacing: Boolean) = ps.forEach { changed(it) }
        override fun onPackagesUnavailable(ps: Array<out String>, u: UserHandle, replacing: Boolean) = ps.forEach { changed(it) }
    }

    private fun changed(pkg: String) {
        icons.keys.removeAll { it.startsWith("$pkg/") }
        reload(); onChanged()
    }

    fun start() { la.registerCallback(callback, main); reload() }
    fun stop() { la.unregisterCallback(callback) }

    fun reload() {
        val collator = Collator.getInstance()
        apps = um.userProfiles.flatMap { u -> la.getActivityList(null, u).map { AppEntry(it, um.getSerialNumberForUser(u)) } }
            .filter { it.component.className != MainActivity::class.java.name }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    fun find(key: String): AppEntry? = apps.firstOrNull { it.key == key }
    fun inPackage(pkg: String): AppEntry? = apps.firstOrNull { it.pkg == pkg && it.user == Process.myUserHandle() }

    /**
     * The app's icon as Android draws it: adaptive icons take the system icon shape (the mintUI squircle in MintOS);
     * older icons are placed on a white tile of the same shape. Work apps get the work badge.
     */
    fun icon(e: AppEntry): Drawable = icons.getOrPut(e.key) {
        // MintOS icons from the design sheet for Android's own apps (light and dark sets follow the Dark theme).
        val raw = MINTOS_ICONS[e.pkg]?.let { ctx.getDrawable(it) } ?: e.info.getIcon(ctx.resources.displayMetrics.densityDpi)
        val shaped = if (raw is AdaptiveIconDrawable) raw else AdaptiveIconDrawable(ColorDrawable(Color.WHITE), InsetDrawable(raw, 0.2f))
        if (e.user == Process.myUserHandle()) shaped else ctx.packageManager.getUserBadgedIcon(shaped, e.user)
    }

    fun isSystem(e: AppEntry) = (e.info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

    private fun from(v: View?): Pair<Rect?, Bundle?> {
        if (v == null || v.width == 0) return null to null
        val l = IntArray(2); v.getLocationOnScreen(l)
        return Rect(l[0], l[1], l[0] + v.width, l[1] + v.height) to ActivityOptions.makeScaleUpAnimation(v, 0, 0, v.width, v.height).toBundle()
    }

    fun launch(e: AppEntry, v: View?) {
        val (bounds, opts) = from(v)
        try { la.startMainActivity(e.component, e.user, bounds, opts) }
        catch (ex: Exception) { Toast.makeText(ctx, "Can't open ${e.label}", Toast.LENGTH_SHORT).show() }
    }

    fun appInfo(e: AppEntry, v: View?) {
        val (bounds, opts) = from(v)
        try { la.startAppDetailsActivity(e.component, e.user, bounds, opts) } catch (ex: Exception) { }
    }

    fun uninstall(e: AppEntry) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", e.pkg, null))
                .putExtra(Intent.EXTRA_USER, e.user).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ex: Exception) { Toast.makeText(ctx, "Can't uninstall ${e.label}", Toast.LENGTH_SHORT).show() }
    }

    /** The app's shortcuts (Android allows this to the default home app only). */
    fun shortcuts(e: AppEntry): List<ShortcutInfo> {
        if (!la.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery().setPackage(e.pkg).setActivity(e.component).setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        return try { la.getShortcuts(q, e.user)?.sortedBy { it.rank }?.take(5) ?: emptyList() } catch (ex: Exception) { emptyList() }
    }

    fun startShortcut(s: ShortcutInfo, v: View?) {
        val (bounds, opts) = from(v)
        try { la.startShortcut(s, bounds, opts) } catch (ex: Exception) { Toast.makeText(ctx, "Can't open that shortcut", Toast.LENGTH_SHORT).show() }
    }
}
