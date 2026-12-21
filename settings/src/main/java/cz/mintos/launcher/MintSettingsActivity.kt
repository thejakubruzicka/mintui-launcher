package cz.mintos.launcher

import android.app.NotificationManager
import android.app.UiModeManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.graphics.Color
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast

/**
 * MintOS Settings: replaces Android's Settings app. The common settings are MintOS pages of their own; rarely used,
 * deep ones (security, accounts, language, developer options and the like) open Android's own screens for now.
 * mintUI's home screen settings stay in mintUI and open from here.
 */
class MintSettingsActivity : MintActivity() {
    private lateinit var nav: MintNav
    /** Redraws the page in front: values change while Android's screens or other apps are open. */
    private var refresh: () -> Unit = {}

    override fun onCreate(st: Bundle?) {
        super.onCreate(st)
        nav = MintNav(root)
        nav.root(home())
        onBack = { nav.pop { refresh = homeRefresh } }
    }

    override fun onResume() { super.onResume(); refresh() }

    // ------------------------------------------------------------------ helpers

    private fun open(action: String, data: Uri? = null) {
        try { startActivity(Intent(action).apply { if (data != null) setData(data) }) }
        catch (e: Exception) { Toast.makeText(this, "Not available on this phone", Toast.LENGTH_SHORT).show() }
    }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    private fun tile(res: Int, color: Int) = glyphTile(res, color, 30)
    private fun switch(on: Boolean, f: (Boolean) -> Unit) = GSwitch(this, on, f)

    /** A sub-page: Back to Settings, then [build] fills it; [build] runs again when the page comes back to the front. */
    private fun page(title: String, sub: String? = null, build: (LinearLayout) -> Unit) {
        val p = MintPage(this, title, sub, "Settings") { nav.pop { refresh = homeRefresh } }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        p.scrolling(col)
        val redraw = { col.removeAllViews(); build(col) }
        redraw(); refresh = redraw
        nav.push(p)
    }
    private fun LinearLayout.group(header: String? = null, vararg rows: View) = addView(MintGroup(this@MintSettingsActivity, header).also { g -> rows.forEach { g.add(it) } })
    private fun slider(title: String, max: Int, value: Int, f: (Int) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dpi(14), dpi(10), dpi(14), dpi(6))
        addView(tv(title, 16f)); addView(GSlider(this@MintSettingsActivity, max, value, f), LinearLayout.LayoutParams(-1, -2))
    }

    // ------------------------------------------------------------------ the first page

    private var homeRefresh: () -> Unit = {}

    private fun home(): View {
        val p = MintPage(this, "Settings")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        p.scrolling(col)
        homeRefresh = {
            col.removeAllViews()
            // The phone: name, model, MintOS
            col.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(14), dpi(14), dpi(14), dpi(14)); background = round(Theme.card, 18); foreground = ripple()
                addView(ImageView(this@MintSettingsActivity).apply { setImageResource(R.drawable.g_mintos_logo); imageTintList = android.content.res.ColorStateList.valueOf(Theme.accent) },
                    LinearLayout.LayoutParams(dpi(48), dpi(48)).apply { marginEnd = dpi(14) })
                addView(LinearLayout(this@MintSettingsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(tv(deviceName(), 18f).apply { typeface = Theme.bold })
                    addView(tv("MintOS ${mintosVersion()}  ·  Android ${Build.VERSION.RELEASE}", 13f, dimText))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(glyph(R.drawable.k_chevron, dimText, 18))
                setOnClickListener { about() }
            })
            col.group(null,
                mintRow("Wi-Fi", wifiSummary(), tile(R.drawable.g_wifi, 0xFF0A84FF.toInt()), chevron = true) { wifi() },
                mintRow("Bluetooth", btSummary(), tile(R.drawable.g_bluetooth, 0xFF0A84FF.toInt()), chevron = true) { bluetooth() },
                mintRow("Mobile network", null, tile(R.drawable.g_cellular, 0xFF30B85C.toInt()), chevron = true) { open(Settings.ACTION_NETWORK_OPERATOR_SETTINGS) },
                mintRow("More connections", "Airplane mode, hotspot, VPN", tile(R.drawable.g_network, 0xFF7C8A87.toInt()), chevron = true) { open(Settings.ACTION_WIRELESS_SETTINGS) })
            col.group(null,
                mintRow("Notifications", if (dndOn()) "Do Not Disturb is on" else null, tile(R.drawable.g_bell, 0xFFFF453A.toInt()), chevron = true) { notifications() },
                mintRow("Sound & vibration", ringerSummary(), tile(R.drawable.g_sound, 0xFFFF375F.toInt()), chevron = true) { sound() },
                mintRow("Display", if (dark()) "Dark theme" else "Light theme", tile(R.drawable.g_display, 0xFF5E5CE6.toInt()), chevron = true) { display() },
                mintRow("Wallpaper & style", null, tile(R.drawable.g_appearance, 0xFFAF52DE.toInt()), chevron = true) { style() },
                mintRow("Home screen & Dock", "mintUI", tile(R.drawable.g_home, 0xFFFF9F0A.toInt()), chevron = true) {
                    try { startActivity(Intent().setComponent(ComponentName("cz.mintos.launcher", "cz.mintos.launcher.SettingsActivity"))) } catch (e: Exception) { toast("mintUI isn't installed") }
                })
            col.group(null,
                mintRow("Battery", batterySummary(), tile(R.drawable.g_power, 0xFF30D158.toInt()), chevron = true) { battery() },
                mintRow("Storage", storageSummary(), tile(R.drawable.k_phone_storage, 0xFF1F9E8F.toInt()), chevron = true) { storage() },
                mintRow("Apps", "Installed apps, defaults, permissions", tile(R.drawable.g_apps, 0xFF0A84FF.toInt()), chevron = true) { apps() },
                mintRow("Location", if (locationOn()) "On" else "Off", tile(R.drawable.g_maps, 0xFF30B85C.toInt()), chevron = true) { open(Settings.ACTION_LOCATION_SOURCE_SETTINGS) })
            col.group(null,
                mintRow("Security & privacy", "Screen lock, fingerprint, permissions", tile(R.drawable.g_system, 0xFF636B69.toInt()), chevron = true) { open(Settings.ACTION_SECURITY_SETTINGS) },
                mintRow("Accounts", null, tile(R.drawable.g_contacts, 0xFFFF9F0A.toInt()), chevron = true) { open(Settings.ACTION_SYNC_SETTINGS) },
                mintRow("Accessibility", null, tile(R.drawable.g_about, 0xFF0A84FF.toInt()), chevron = true) { open(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                mintRow("Keyboard & languages", keyboardSummary(), tile(R.drawable.g_keyboard, 0xFF636B69.toInt()), chevron = true) { keyboard() },
                mintRow("Software update", "MintOS apps and the Mint layer", tile(R.drawable.g_update, 0xFF0A84FF.toInt()), chevron = true) {
                    try { startActivity(Intent("cz.mintos.action.SOFTWARE_UPDATE")) } catch (e: Exception) { toast("The Updater isn't installed") }
                },
                mintRow("System", "Date & time, backup, reset, developer options", tile(R.drawable.g_settings, 0xFF7C8A87.toInt()), chevron = true) { system() })
        }
        homeRefresh(); refresh = homeRefresh
        return p
    }

    // ------------------------------------------------------------------ summaries (what the first page says under each row)

    private fun deviceName() = Settings.Global.getString(contentResolver, "device_name")?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
    private fun mintosVersion() = SysProp.get("ro.mintos.version", "27 Mobile")
    private val wifiMgr get() = applicationContext.getSystemService(WifiManager::class.java)
    private fun wifiSummary(): String {
        if (!wifiMgr.isWifiEnabled) return "Off"
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return "On, not connected"
        @Suppress("DEPRECATION") val ssid = wifiMgr.connectionInfo?.ssid?.trim('"')
        return if (ssid.isNullOrBlank() || ssid == "<unknown ssid>") "Connected" else ssid
    }
    private val btAdapter get() = getSystemService(BluetoothManager::class.java)?.adapter
    private fun btSummary(): String = try { if (btAdapter?.isEnabled == true) "On" + bonded().size.let { if (it > 0) ", $it paired" else "" } else "Off" } catch (e: SecurityException) { "Off" }
    @Suppress("MissingPermission") private fun bonded() = try { btAdapter?.bondedDevices?.toList() ?: emptyList() } catch (e: SecurityException) { emptyList() }
    private val notifMgr get() = getSystemService(NotificationManager::class.java)
    private fun dndOn() = notifMgr.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
    private val audio get() = getSystemService(AudioManager::class.java)
    private fun ringerSummary() = when (audio.ringerMode) { AudioManager.RINGER_MODE_SILENT -> "Silent"; AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"; else -> "Sound on" }
    private fun dark() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    private fun batteryLevel(): Pair<Int, Boolean> {
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val l = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val sc = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = b?.getIntExtra(BatteryManager.EXTRA_STATUS, 0) ?: 0
        return (if (l < 0) -1 else l * 100 / maxOf(1, sc)) to (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
    }
    private fun batterySummary() = batteryLevel().let { (p, c) -> "$p%" + if (c) ", charging" else "" } + if (getSystemService(PowerManager::class.java).isPowerSaveMode) ", saver on" else ""
    private fun storageSummary(): String { val s = StatFs(Environment.getDataDirectory().path); return readableSize(s.totalBytes - s.availableBytes) + " used of " + readableSize(s.totalBytes) }
    private fun locationOn() = getSystemService(LocationManager::class.java).isLocationEnabled
    private fun keyboardSummary(): String {
        val id = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: return ""
        val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        return imm.inputMethodList.firstOrNull { it.id == id }?.loadLabel(packageManager)?.toString() ?: ""
    }

    // ------------------------------------------------------------------ pages

    private fun wifi() = page("Wi-Fi") { col ->
        val on = wifiMgr.isWifiEnabled
        col.group(null,
            mintRow("Wi-Fi", if (on) wifiSummary() else "Off", trailing = switch(on) { v ->
                @Suppress("DEPRECATION") val ok = try { wifiMgr.setWifiEnabled(v) } catch (e: Exception) { false }
                if (!ok) open(Settings.Panel.ACTION_WIFI); col.postDelayed({ refresh() }, 1200)
            }))
        col.group("Networks",
            mintRow("Choose a network", "Nearby networks and passwords", chevron = true) { open(Settings.Panel.ACTION_WIFI) },
            mintRow("Saved networks and more", "Android's Wi-Fi settings", chevron = true) { open(Settings.ACTION_WIFI_SETTINGS) })
    }

    @Suppress("MissingPermission")
    private fun bluetooth() = page("Bluetooth") { col ->
        val bt = btAdapter
        val on = try { bt?.isEnabled == true } catch (e: SecurityException) { false }
        col.group(null, mintRow("Bluetooth", if (on) "On" else "Off", trailing = switch(on) { v ->
            @Suppress("DEPRECATION") val ok = try { if (v) bt?.enable() == true else bt?.disable() == true } catch (e: Exception) { false }
            if (!ok) open(Settings.ACTION_BLUETOOTH_SETTINGS); col.postDelayed({ refresh() }, 1500)
        }))
        val devs = bonded()
        if (devs.isNotEmpty()) col.group("Paired devices", *devs.map { d ->
            mintRow(d.name ?: d.address, null, tile(R.drawable.g_bluetooth, 0xFF636B69.toInt()), chevron = true) { open(Settings.ACTION_BLUETOOTH_SETTINGS) }
        }.toTypedArray())
        col.group(null, mintRow("Pair a new device", null, chevron = true) { open(Settings.ACTION_BLUETOOTH_SETTINGS) })
    }

    private fun notifications() = page("Notifications") { col ->
        col.group(null, mintRow("Do Not Disturb", "Silences calls and notifications", trailing = switch(dndOn()) { v ->
            if (notifMgr.isNotificationPolicyAccessGranted) notifMgr.setInterruptionFilter(if (v) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
            else open(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        }))
        col.group(null,
            mintRow("App notifications", "Choose what each app may show", chevron = true) { open("android.settings.ALL_APPS_NOTIFICATION_SETTINGS") },
            mintRow("Notification history", null, chevron = true) { open("android.settings.NOTIFICATION_HISTORY") },
            mintRow("More notification settings", "Android's notification settings", chevron = true) { open("android.settings.NOTIFICATION_SETTINGS") })
    }

    private fun sound() = page("Sound & vibration") { col ->
        val a = audio
        fun vol(title: String, stream: Int) = slider(title, a.getStreamMaxVolume(stream), a.getStreamVolume(stream)) { v ->
            try { a.setStreamVolume(stream, v, 0) } catch (e: SecurityException) { toast("Turn off Do Not Disturb first") }
        }
        col.group("Volume", vol("Media", AudioManager.STREAM_MUSIC), vol("Ringtone", AudioManager.STREAM_RING), vol("Notifications", AudioManager.STREAM_NOTIFICATION), vol("Alarms", AudioManager.STREAM_ALARM))
        val modes = listOf(AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT)
        col.group("When the phone rings", LinearLayout(this).apply {
            setPadding(dpi(14), dpi(12), dpi(14), dpi(12))
            addView(segmented(listOf("Sound", "Vibrate", "Silent"), modes.indexOf(a.ringerMode).coerceAtLeast(0)) { i ->
                try { a.ringerMode = modes[i] } catch (e: SecurityException) { open(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }; refresh()
            })
        })
        col.group(null, mintRow("Ringtone, sounds and vibration", "Android's sound settings", chevron = true) { open(Settings.ACTION_SOUND_SETTINGS) })
    }

    private fun display() = page("Display") { col ->
        val cr = contentResolver
        val canWrite = Settings.System.canWrite(this)
        val bright = try { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { 128 }
        val auto = try { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == 1 } catch (e: Exception) { false }
        col.group("Brightness",
            slider("Brightness", 255, bright) { v -> if (canWrite) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, maxOf(1, v)) },
            mintRow("Adaptive brightness", "Adjusts to the light around you", trailing = switch(auto) { v -> if (canWrite) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, if (v) 1 else 0) }))
        col.group("Appearance", mintRow("Dark theme", null, trailing = switch(dark()) { v ->
            try { getSystemService(UiModeManager::class.java).nightMode = if (v) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO }
            catch (e: SecurityException) { open("android.settings.DARK_THEME_SETTINGS") }
        }))
        val timeout = try { Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT) } catch (e: Exception) { 30000 }
        val choices = listOf(15_000 to "15 seconds", 30_000 to "30 seconds", 60_000 to "1 minute", 120_000 to "2 minutes", 300_000 to "5 minutes", 600_000 to "10 minutes")
        col.group(null,
            mintRow("Screen timeout", choices.firstOrNull { it.first == timeout }?.second ?: "${timeout / 1000} seconds", chevron = true) {
                popMenu(null, "Screen timeout", choices.map { (ms, label) -> label to { if (canWrite) Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, ms); refresh() } })
            },
            mintRow("Font size and display size", "Android's text and display settings", chevron = true) { open("android.settings.TEXT_READING_SETTINGS") },
            mintRow("More display settings", null, chevron = true) { open(Settings.ACTION_DISPLAY_SETTINGS) })
        if (!canWrite) col.addView(tv("MintOS Settings may not change system settings yet (the Mint layer grants this at setup).", 13f, dimText).apply { setPadding(dpi(16), dpi(12), dpi(16), 0) })
    }

    /** Accent colours: the seed for Android's system palette, as MintOS sets it (theme_customization_overlay_packages). */
    private fun style() = page("Wallpaper & style") { col ->
        col.group(null, mintRow("Wallpaper", "Choose a picture for the home and lock screen", tile(R.drawable.g_photos, 0xFFFF9F0A.toInt()), chevron = true) {
            try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")) } catch (e: Exception) { }
        })
        val accents = listOf("Mint" to 0xFF14B88F.toInt(), "Ocean" to 0xFF0A84FF.toInt(), "Violet" to 0xFFAF52DE.toInt(), "Sunset" to 0xFFFF9F0A.toInt(),
            "Rose" to 0xFFFF375F.toInt(), "Leaf" to 0xFF30B85C.toInt(), "Slate" to 0xFF64748B.toInt())
        val cur = Settings.Secure.getString(contentResolver, "theme_customization_overlay_packages") ?: ""
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(12), dpi(14), dpi(12), dpi(14)) }
        for ((name, c) in accents) {
            val hex = String.format("%06X", c and 0xFFFFFF)
            val on = cur.contains(hex, true)
            row.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(c); if (on) setStroke(dpi(3), Theme.fg) }
                contentDescription = name; foreground = ripple(true)
                setOnClickListener {
                    val json = "{\"android.theme.customization.system_palette\":\"FF$hex\",\"android.theme.customization.accent_color\":\"FF$hex\",\"android.theme.customization.color_source\":\"preset\",\"android.theme.customization.theme_style\":\"TONAL_SPOT\"}"
                    try { Settings.Secure.putString(contentResolver, "theme_customization_overlay_packages", json); toast("$name accent") } catch (e: SecurityException) { toast("Not allowed yet") }
                    col.postDelayed({ refresh() }, 600)
                }
            }, LinearLayout.LayoutParams(0, dpi(36), 1f).apply { setMargins(dpi(4), 0, dpi(4), 0) })
        }
        col.group("Accent colour", row)
        col.group(null, mintRow("Dark theme", null, trailing = switch(dark()) { v ->
            try { getSystemService(UiModeManager::class.java).nightMode = if (v) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO } catch (e: SecurityException) { }
        }))
    }

    private fun battery() = page("Battery") { col ->
        val (p, charging) = batteryLevel()
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(18), dpi(18), dpi(18))
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(if (p < 20 && !charging) 0xFFE5534B.toInt() else 0xFF1F9E7A.toInt(), if (p < 20 && !charging) 0xFFB53A33.toInt() else 0xFF13705A.toInt())).apply { cornerRadius = dpi(22).toFloat() }
            addView(tv("$p%", 48f, Color.WHITE).apply { typeface = Theme.bold })
            addView(tv(if (charging) "Charging" else "On battery", 15f, Color.WHITE).apply { alpha = 0.9f })
        })
        val pm = getSystemService(PowerManager::class.java)
        col.group(null,
            mintRow("Battery saver", "Limits background activity to last longer", trailing = switch(pm.isPowerSaveMode) { v ->
                val ok = try { PowerManager::class.java.getMethod("setPowerSaveModeEnabled", Boolean::class.javaPrimitiveType).invoke(pm, v) as Boolean } catch (e: Throwable) { false }
                if (!ok) open(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            }),
            mintRow("Percentage in the status bar", null, trailing = switch(Settings.System.getInt(contentResolver, "status_bar_show_battery_percent", 0) == 1) { v ->
                try { Settings.System.putInt(contentResolver, "status_bar_show_battery_percent", if (v) 1 else 0) } catch (e: Exception) { }
            }))
        col.group("Health",
            mintRow("Temperature", null, value = "${(b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0} °C"),
            mintRow("Voltage", null, value = "${b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0} mV"),
            mintRow("Condition", null, value = when (b?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) { 2 -> "Good"; 3 -> "Overheating"; 4 -> "Worn out"; 7 -> "Cold"; else -> "Unknown" }))
        col.group(null, mintRow("Battery usage", "Which apps used the battery", chevron = true) { open(Intent.ACTION_POWER_USAGE_SUMMARY) })
    }

    private fun storage() = page("Storage") { col ->
        val s = StatFs(Environment.getDataDirectory().path); val used = s.totalBytes - s.availableBytes
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(16), dpi(16), dpi(16)); background = round(Theme.card, 18)
            addView(tv(readableSize(used) + " used", 24f).apply { typeface = Theme.bold })
            addView(tv("of " + readableSize(s.totalBytes) + "  ·  " + readableSize(s.availableBytes) + " free", 14f, dimText).apply { setPadding(0, dpi(2), 0, dpi(12)) })
            addView(LinearLayout(this@MintSettingsActivity).apply {
                background = round(0x33888888, 6)
                addView(View(this@MintSettingsActivity).apply { background = round(Theme.accent, 6) }, LinearLayout.LayoutParams(0, dpi(12), used.toFloat()))
                addView(View(this@MintSettingsActivity), LinearLayout.LayoutParams(0, dpi(12), s.availableBytes.toFloat()))
            }, LinearLayout.LayoutParams(-1, -2))
        })
        col.group(null,
            mintRow("Free up space", null, chevron = true) { open("android.os.storage.action.MANAGE_STORAGE") },
            mintRow("What uses the space", "Apps, photos, music and files", chevron = true) { open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) },
            mintRow("Files", "Browse the phone's storage", chevron = true) {
                try { startActivity(Intent().setComponent(ComponentName("cz.mintos.launcher", "cz.mintos.launcher.FilesActivity"))) } catch (e: Exception) { open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }
            })
    }

    private fun apps() = page("Apps") { col ->
        val la = getSystemService(LauncherApps::class.java)
        val list = la.getActivityList(null, Process.myUserHandle()).distinctBy { it.componentName.packageName }.sortedBy { it.label.toString().lowercase() }
        col.group(null,
            mintRow("Default apps", "Browser, phone, home and more", chevron = true) { open(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS) },
            mintRow("Special app access", "Battery optimisation, all files, overlays", chevron = true) { open("android.settings.SPECIAL_APP_ACCESS_SETTINGS") })
        col.group("${list.size} apps", *list.map { a ->
            val icon = ImageView(this).apply { setImageDrawable(a.getIcon(resources.displayMetrics.densityDpi)); layoutParams = LinearLayout.LayoutParams(dpi(34), dpi(34)) }
            val ver = try { packageManager.getPackageInfo(a.componentName.packageName, 0).versionName } catch (e: Exception) { null }
            mintRow(a.label.toString(), ver, icon, chevron = true) { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.componentName.packageName)) }
        }.toTypedArray())
    }

    private fun keyboard() = page("Keyboard & languages") { col ->
        val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        col.group("Keyboard",
            mintRow("Current keyboard", keyboardSummary(), chevron = true) { imm.showInputMethodPicker() },
            mintRow("Manage keyboards", null, chevron = true) { open(Settings.ACTION_INPUT_METHOD_SETTINGS) })
        col.group("Languages",
            mintRow("Languages", java.util.Locale.getDefault().displayName, chevron = true) { open(Settings.ACTION_LOCALE_SETTINGS) })
    }

    private fun system() = page("System") { col ->
        col.group(null,
            mintRow("Date & time", null, chevron = true) { open(Settings.ACTION_DATE_SETTINGS) },
            mintRow("Gestures and navigation", null, chevron = true) { open("android.settings.GESTURE_SETTINGS") },
            mintRow("Backup", null, chevron = true) { open("android.settings.BACKUP_AND_RESTORE_SETTINGS") },
            mintRow("Reset options", null, chevron = true) {
                try { startActivity(Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$ResetDashboardActivity"))) } catch (e: Exception) { open(Settings.ACTION_SETTINGS) }
            },
            mintRow("Developer options", null, chevron = true) { open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) })
    }

    private fun about() = page("About phone") { col ->
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dpi(8), 0, dpi(8))
            addView(tv("MintOS", 34f, Theme.fg).apply { typeface = Theme.bold })
            addView(tv("27 MOBILE", 13f, Theme.accent).apply { letterSpacing = 0.4f; typeface = Theme.bold })
        })
        col.group("This phone",
            mintRow("Name", null, value = deviceName()),
            mintRow("Model", null, value = "${Build.MANUFACTURER} ${Build.MODEL}"),
            mintRow("MintOS", null, value = mintosVersion()),
            mintRow("Android", null, value = Build.VERSION.RELEASE),
            mintRow("Security update", null, value = Build.VERSION.SECURITY_PATCH),
            mintRow("Kernel", null, value = (System.getProperty("os.version") ?: "").substringBefore("-")),
            mintRow("Build", Build.DISPLAY))
        col.group(null,
            mintRow("Phone status and legal information", "Android's device information", chevron = true) { open(Settings.ACTION_DEVICE_INFO_SETTINGS) })
    }
}
