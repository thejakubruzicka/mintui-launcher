package cz.mintos.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.TextUtils
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar

private const val MUSIC_REQUEST = 42

/** A song from the device's music library. */
data class Track(val id: Long, val uri: Uri, val title: String, val artist: String, val durationMs: Long)

/** Playback for the whole launcher, so the music keeps playing when the Music window is closed. */
object MusicPlayer {
    var tracks: List<Track> = emptyList()
    var index = -1
    private var player: MediaPlayer? = null
    private val listeners = ArrayList<() -> Unit>()
    /** Calls [l] whenever playback starts, pauses, stops or changes song. */
    fun listen(l: () -> Unit) { listeners.add(l) }
    private fun changed() { listeners.forEach { it() } }

    val current: Track? get() = tracks.getOrNull(index)
    val playing: Boolean get() = try { player?.isPlaying == true } catch (e: Exception) { false }
    val positionMs: Int get() = try { player?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    fun duration(): Int = try { player?.duration ?: 0 } catch (e: Exception) { 0 }

    fun play(c: Context, list: List<Track>, at: Int) {
        tracks = list
        index = at
        val track = current ?: return
        release()
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(c.applicationContext, track.uri)
                prepare()
                start()
                setOnCompletionListener { next(c) }
            }
        } catch (e: Exception) {
            release()
        }
        changed()
    }

    fun toggle(c: Context) {
        val p = player
        if (p == null) play(c, tracks, index.coerceAtLeast(0))
        else if (p.isPlaying) p.pause()
        else p.start()
        changed()
    }

    fun next(c: Context) { if (tracks.isNotEmpty()) play(c, tracks, (index + 1) % tracks.size) }

    /** Goes back to the start of the song when it is more than a few seconds in, otherwise to the song before. */
    fun previous(c: Context) {
        if (tracks.isEmpty()) return
        if (positionMs > 3000) seekTo(0) else play(c, tracks, (index - 1 + tracks.size) % tracks.size)
    }

    fun seekTo(ms: Int) { try { player?.seekTo(ms) } catch (e: Exception) { } }

    fun release() {
        try { player?.release() } catch (e: Exception) { }
        player = null
        changed()
    }
}

private fun musicPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

private fun musicClock(ms: Long): String = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

/** Songs from the device's library. Empty until music access is allowed. */
fun Context.loadTracks(): List<Track> {
    if (!AppAccess.has(this, musicPermission())) return emptyList()
    val out = ArrayList<Track>()
    val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION)
    try {
        contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                out.add(Track(id, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                    c.getString(1) ?: "Unknown", c.getString(2) ?: "Unknown artist", c.getLong(3)))
            }
        }
    } catch (e: Exception) {
        // The media provider is unavailable, so show no songs.
    }
    return out
}

/** Album art from the media library. Only available on Android 10 and later. */
private fun Context.musicArt(t: Track): Bitmap? {
    if (Build.VERSION.SDK_INT < 29) return null
    return try { contentResolver.loadThumbnail(t.uri, Size(160, 160), null) } catch (e: Exception) { null }
}

/** The Music app: the device's songs and a now-playing card with seek and transport controls. */
fun Context.musicWindow(): View {
    val grey = 0x99888888.toInt()
    val art = HashMap<Long, Bitmap?>()
    var songs: List<Track> = loadTracks()
    var dragging = false
    var lastId = -1L

    val title = tv("Music", 26f).apply { typeface = Theme.bold }
    val sub = tv("", 12f, grey)
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(14), dpi(18), dpi(14)) }
    val nowArt = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = round(Theme.side, 12) }
    val nowTitle = tv("Nothing playing", 16f).apply { typeface = Theme.bold; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    val nowArtist = tv("Choose a song below", 12f, grey).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    val clockText = tv("0:00 / 0:00", 11f, grey)
    val seek = SeekBar(this).apply {
        max = 1000
        progressTintList = android.content.res.ColorStateList.valueOf(Theme.accent)
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x33888888)
        thumbTintList = android.content.res.ColorStateList.valueOf(Theme.accent)
    }
    val previous = ui5Pill("Previous") {}
    val playPause = ui5Pill("Play", true) {}
    val next = ui5Pill("Next") {}
    val access = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(4), dpi(12), dpi(4), dpi(8)) }
    val empty = tv("", 13f, grey).apply { gravity = Gravity.CENTER; setPadding(0, dpi(24), 0, 0) }
    val list = ListView(this).apply {
        setDivider(null); dividerHeight = 0; setSelector(ColorDrawable(0))
        setPadding(dpi(4), 0, dpi(4), dpi(8)); clipToPadding = false
    }

    fun artFor(t: Track): Bitmap? = art.getOrPut(t.id) { musicArt(t) }

    val adapter = object : BaseAdapter() {
        override fun getCount() = songs.size
        override fun getItem(i: Int): Any = songs[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val t = songs[i]
            val playingThis = MusicPlayer.current?.id == t.id
            val thumb = artFor(t)
            val icon: View = if (thumb != null) ImageView(this@musicWindow).apply {
                setImageBitmap(thumb); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = round(Theme.side, 8)
            } else iconFor(false, "mp3")
            val marker = if (playingThis) MusicBars(this@musicWindow).apply { set(MusicPlayer.playing) } else null
            return ui5Row(icon, t.title, t.artist + "  ·  " + musicClock(t.durationMs), marker, playingThis)
        }
    }
    list.adapter = adapter

    fun refreshNow() {
        val t = MusicPlayer.current
        nowTitle.text = t?.title ?: "Nothing playing"
        nowArtist.text = t?.artist ?: "Choose a song below"
        nowArt.setImageBitmap(t?.let { artFor(it) })
        playPause.text = if (MusicPlayer.playing) "Pause" else "Play"
    }

    fun refreshAll() {
        refreshNow()
        adapter.notifyDataSetChanged()
    }

    fun reloadAccess() {
        songs = loadTracks()
        val allowed = AppAccess.has(this, musicPermission())
        access.visibility = if (allowed) View.GONE else View.VISIBLE
        list.visibility = if (allowed && songs.isNotEmpty()) View.VISIBLE else View.GONE
        empty.text = if (allowed && songs.isEmpty()) "No music found on this device." else ""
        sub.text = if (!allowed) "Access needed" else if (songs.isEmpty()) "No songs" else "${songs.size} songs"
        refreshAll()
    }

    seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {}
        override fun onStartTrackingTouch(bar: SeekBar?) { dragging = true }
        override fun onStopTrackingTouch(bar: SeekBar?) {
            dragging = false
            MusicPlayer.seekTo((seek.progress.toLong() * MusicPlayer.duration() / 1000).toInt())
        }
    })
    previous.setOnClickListener { UISounds.play("tap"); MusicPlayer.previous(this); refreshAll() }
    playPause.setOnClickListener { UISounds.play("tap"); MusicPlayer.toggle(this); refreshAll() }
    next.setOnClickListener { UISounds.play("tap"); MusicPlayer.next(this); refreshAll() }
    list.setOnItemClickListener { _, _, i, _ -> MusicPlayer.play(this, songs, i); refreshAll() }

    access.addView(tv("Allow music access to see the songs on this device.", 13f, grey))
    access.addView(ui5Pill("Allow music access", true) { AppAccess.ask(this, musicPermission(), MUSIC_REQUEST) },
        LinearLayout.LayoutParams(-2, -2).apply { topMargin = dpi(6) })

    val tick = object : Runnable {
        override fun run() {
            val id = MusicPlayer.current?.id ?: -1L
            if (id != lastId) {
                lastId = id
                refreshAll()
            }
            val d = MusicPlayer.duration()
            if (!dragging) seek.progress = if (d > 0) (MusicPlayer.positionMs.toLong() * 1000 / d).toInt() else 0
            clockText.text = musicClock(MusicPlayer.positionMs.toLong()) + " / " + musicClock(d.toLong())
            playPause.text = if (MusicPlayer.playing) "Pause" else "Play"
            if (root.isAttachedToWindow) root.postDelayed(this, 500)
        }
    }

    val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    titles.addView(title)
    titles.addView(sub)
    head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
    val now = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = round(Theme.card, 18)
        setPadding(dpi(12), dpi(12), dpi(12), dpi(12))
    }
    val nowRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    nowRow.addView(nowArt, LinearLayout.LayoutParams(dpi(64), dpi(64)).apply { marginEnd = dpi(12) })
    val nowText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    nowText.addView(nowTitle)
    nowText.addView(nowArtist)
    nowText.addView(clockText)
    nowRow.addView(nowText, LinearLayout.LayoutParams(0, -2, 1f))
    now.addView(nowRow)
    now.addView(seek, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(6) })
    val transport = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dpi(8), 0, 0) }
    transport.addView(previous, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dpi(10) })
    transport.addView(playPause, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dpi(10) })
    transport.addView(next, LinearLayout.LayoutParams(-2, -2))
    now.addView(transport)
    root.addView(head, LinearLayout.LayoutParams(-1, -2))
    root.addView(now, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
    root.addView(access, LinearLayout.LayoutParams(-1, -2))
    root.addView(empty, LinearLayout.LayoutParams(-1, -2))
    root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))

    AppAccess.onResult = { reloadAccess() }
    reloadAccess()
    root.post(tick)
    return root
}
