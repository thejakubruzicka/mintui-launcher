package cz.mintos.launcher

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Keeps Music playing when its window is closed: a foreground service of type mediaPlayback, carrying the
 * media notification from [MediaNotify]. It stays in the foreground while a song is loaded, playing or paused,
 * and stops when the player is released.
 */
class MusicService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val n = MediaNotify.build(this)
        if (n == null) {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(MediaNotify.ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(MediaNotify.ID, n)
        } catch (e: Exception) {
            // Android may refuse a foreground start from the background: show the notification at least.
            try { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(MediaNotify.ID, n) } catch (_: SecurityException) { }
        }
        return START_NOT_STICKY
    }

    companion object {
        /** Called on every player change: starts, updates or stops the service to match. */
        fun sync(c: Context) {
            val app = c.applicationContext
            val i = Intent(app, MusicService::class.java)
            try {
                if (MusicPlayer.current == null) app.startService(i)          // the service sees nothing loaded and stops
                else if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i) else app.startService(i)
            } catch (e: Exception) {
                MediaNotify.update(app)
            }
        }
    }
}
