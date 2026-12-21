package cz.mintos.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build

/**
 * Lets Android show the song that is playing: a media session (lock screen and media controls) and a media
 * notification with Previous, Play or Pause, and Next. Both follow [MusicPlayer].
 */
object MediaNotify {
    const val ACTION_PREV = "cz.mintos.launcher.MUSIC_PREV"
    const val ACTION_TOGGLE = "cz.mintos.launcher.MUSIC_TOGGLE"
    const val ACTION_NEXT = "cz.mintos.launcher.MUSIC_NEXT"
    private const val CHANNEL = "music"
    const val ID = 77
    private var session: MediaSession? = null

    private fun ensure(c: Context): MediaSession {
        session?.let { return it }
        val s = MediaSession(c, "mintui-music")
        s.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { MusicPlayer.toggle(c) }
            override fun onPause() { MusicPlayer.toggle(c) }
            override fun onSkipToNext() { MusicPlayer.next(c) }
            override fun onSkipToPrevious() { MusicPlayer.previous(c) }
            override fun onSeekTo(pos: Long) { MusicPlayer.seekTo(pos.toInt()) }
        })
        s.isActive = true
        session = s
        return s
    }

    /** Posts the notification without a service, e.g. when Android refuses to start [MusicService] from the background. */
    fun update(c: Context) {
        val nm = c.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = build(c)
        if (n == null) { nm.cancel(ID); return }
        // Without the notification permission (Android 13 and later) the post is refused; the session still works.
        try { nm.notify(ID, n) } catch (e: SecurityException) { }
    }

    /** Brings the media session in line with the player and returns its notification, or null when nothing is loaded. */
    fun build(c: Context): Notification? {
        val app = c.applicationContext
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val t = MusicPlayer.current ?: return null
        val playing = MusicPlayer.playing
        val s = ensure(app)
        s.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, t.durationMs)
            .build())
        s.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, MusicPlayer.positionMs.toLong(), 1f)
            .build())
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Music", NotificationManager.IMPORTANCE_LOW))
            Notification.Builder(app, CHANNEL)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(app)
        }
        builder.setSmallIcon(R.drawable.ic_music)
            .setContentTitle(t.title)
            .setContentText(t.artist)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setStyle(Notification.MediaStyle().setMediaSession(s.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .addAction(action(app, android.R.drawable.ic_media_previous, "Previous", ACTION_PREV))
            .addAction(action(app, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (playing) "Pause" else "Play", ACTION_TOGGLE))
            .addAction(action(app, android.R.drawable.ic_media_next, "Next", ACTION_NEXT))
            .setContentIntent(PendingIntent.getActivity(app, 0, Intent(app, MusicActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        return builder.build()
    }

    @Suppress("DEPRECATION")
    private fun action(c: Context, icon: Int, title: String, act: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(c, act.hashCode(), Intent(act).setPackage(c.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(icon, title, pi).build()
    }
}

/** Runs the notification's buttons: they arrive as broadcasts to this app only. */
class MusicControlReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            MediaNotify.ACTION_PREV -> MusicPlayer.previous(c)
            MediaNotify.ACTION_TOGGLE -> MusicPlayer.toggle(c)
            MediaNotify.ACTION_NEXT -> MusicPlayer.next(c)
        }
    }
}
