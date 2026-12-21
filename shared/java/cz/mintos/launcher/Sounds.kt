package cz.mintos.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

// ------------------------------------------------------------------ UI sounds (UI 5.0)

/** Short system-style sounds, synthesised at start-up. Off by default; Settings > Sound turns them on. */
object UISounds {
    @Volatile var enabled = false
    private const val RATE = 22050
    private val tracks = HashMap<String, android.media.AudioTrack>()
    private var app: Context? = null

    /** A sine tone whose pitch glides from [f0] to [f1], with a quick attack and an exponential decay. */
    private fun tone(ms: Int, f0: Double, f1: Double, decay: Double): ShortArray {
        val n = RATE * ms / 1000
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val f = f0 + (f1 - f0) * i / n
            phase += 2 * Math.PI * f / RATE
            val env = Math.exp(-decay * i / RATE) * minOf(1.0, i / 90.0)
            out[i] = (Math.sin(phase) * env * 0.3 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun make(samples: ShortArray): android.media.AudioTrack {
        val t = android.media.AudioTrack(android.media.AudioManager.STREAM_SYSTEM, RATE, android.media.AudioFormat.CHANNEL_OUT_MONO,
            android.media.AudioFormat.ENCODING_PCM_16BIT, samples.size * 2, android.media.AudioTrack.MODE_STATIC)
        t.write(samples, 0, samples.size)
        return t
    }

    fun init(ctx: Context) {
        app = ctx.applicationContext
        if (tracks.isNotEmpty()) return
        try {
            tracks["tap"] = make(tone(22, 1500.0, 1500.0, 180.0))
            tracks["open"] = make(tone(140, 620.0, 980.0, 22.0))
            tracks["toggle"] = make(tone(30, 1100.0, 1100.0, 120.0))
        } catch (e: Exception) { tracks.clear() }
    }

    fun play(name: String) {
        if (!enabled) return
        val c = app ?: return
        val am = c.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        if (am.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL) return
        val t = tracks[name] ?: return
        try { t.stop(); t.setPlaybackHeadPosition(0); t.play() } catch (e: Exception) { }
    }
}
