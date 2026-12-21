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
import android.widget.FrameLayout
import android.widget.TextView
import android.graphics.Color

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
/**
 * Music. The song list with a mini player at the bottom; the mini player opens Now Playing (large artwork, the
 * progress bar and the controls). Playback runs in [MusicService], so it goes on when Music is closed.
 * [setBack] receives the handler that takes Back from Now Playing to the list.
 */
fun Context.musicWindow(setBack: (() -> Boolean) -> Unit): View {
    val art = HashMap<Long, Bitmap?>()
    fun artFor(t: Track): Bitmap? = art.getOrPut(t.id) { musicArt(t) }
    var songs: List<Track> = emptyList()
    var query = ""
    var dragging = false
    val host = FrameLayout(this); val nav = MintNav(host)
    val list = MintPage(this, "Music")
    val search = mintSearch("Search songs")
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    // Mini player
    val miniArt = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = round(Theme.side, 10) }
    val miniTitle = tv("", 15f).apply { typeface = Theme.bold; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    val miniArtist = tv("", 13f, dimText).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    val miniPlay = mintIconButton(R.drawable.g_play, "Play or pause", bg = 0) { MusicPlayer.toggle(this) }
    val miniNext = mintIconButton(R.drawable.g_next, "Next", bg = 0) { MusicPlayer.next(this) }
    val mini = mintBar().apply {
        addView(miniArt, LinearLayout.LayoutParams(dpi(44), dpi(44)).apply { marginEnd = dpi(10) })
        addView(LinearLayout(this@musicWindow).apply { orientation = LinearLayout.VERTICAL; addView(miniTitle); addView(miniArtist) }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(miniPlay, LinearLayout.LayoutParams(dpi(44), dpi(44))); addView(miniNext, LinearLayout.LayoutParams(dpi(44), dpi(44)))
        foreground = ripple(); visibility = View.GONE
    }
    list.bottom.addView(mini, FrameLayout.LayoutParams(-1, -2).apply { setMargins(dpi(10), dpi(6), dpi(10), dpi(8)) })

    var lastId = -2L; var lastPlaying: Boolean? = null   // what the screen last showed
    /** The song's artwork, or the music glyph on the card colour when it has none. */
    fun showArt(v: ImageView, t: Track?, pad: Int) {
        val bm = t?.let { artFor(it) }
        if (bm != null) { v.imageTintList = null; v.scaleType = ImageView.ScaleType.CENTER_CROP; v.setPadding(0, 0, 0, 0); v.setImageBitmap(bm) }
        else { v.setImageResource(R.drawable.g_music); v.imageTintList = android.content.res.ColorStateList.valueOf(dimText); v.scaleType = ImageView.ScaleType.FIT_CENTER; v.setPadding(dpi(pad), dpi(pad), dpi(pad), dpi(pad)) }
    }
    // Now Playing
    var nowArt: ImageView? = null; var nowTitle: TextView? = null; var nowArtist: TextView? = null
    var nowSeek: SeekBar? = null; var nowPos: TextView? = null; var nowDur: TextView? = null; var nowPlay: ImageView? = null
    fun openNow() {
        val page = MintPage(this, "", null, "Music") { nav.pop() }
        page.titleView.visibility = View.GONE
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dpi(10), dpi(8), dpi(10), 0) }
        val side = minOf(resources.displayMetrics.widthPixels - dpi(48), dpi(340))
        nowArt = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = round(Theme.card, 24)
            elevation = dpi(6).toFloat() }
        col.addView(nowArt, LinearLayout.LayoutParams(side, side).apply { bottomMargin = dpi(22) })
        nowTitle = tv("", 24f).apply { typeface = Theme.bold; gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        nowArtist = tv("", 16f, dimText).apply { gravity = Gravity.CENTER; maxLines = 1 }
        col.addView(nowTitle, LinearLayout.LayoutParams(-1, -2)); col.addView(nowArtist, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dpi(14) })
        nowSeek = SeekBar(this).apply {
            max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Theme.accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x44888888); thumbTintList = android.content.res.ColorStateList.valueOf(Theme.fg)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(bar: SeekBar?) { dragging = true }
                override fun onStopTrackingTouch(bar: SeekBar?) { dragging = false; MusicPlayer.seekTo((progress.toLong() * MusicPlayer.duration() / 1000).toInt()) }
            })
        }
        col.addView(nowSeek, LinearLayout.LayoutParams(-1, -2))
        nowPos = tv("0:00", 12f, dimText); nowDur = tv("0:00", 12f, dimText)
        col.addView(LinearLayout(this).apply { setPadding(dpi(16), 0, dpi(16), dpi(18)); addView(nowPos, LinearLayout.LayoutParams(0, -2, 1f)); addView(nowDur) }, LinearLayout.LayoutParams(-1, -2))
        val transport = LinearLayout(this).apply { gravity = Gravity.CENTER }
        transport.addView(mintIconButton(R.drawable.g_previous, "Previous", bg = 0) { MusicPlayer.previous(this) }, LinearLayout.LayoutParams(dpi(60), dpi(60)))
        nowPlay = mintIconButton(R.drawable.g_play, "Play or pause", Color.WHITE, Theme.accent) { MusicPlayer.toggle(this) }.apply { val p = dpi(20); setPadding(p, p, p, p) }
        transport.addView(nowPlay, LinearLayout.LayoutParams(dpi(76), dpi(76)).apply { setMargins(dpi(28), 0, dpi(28), 0) })
        transport.addView(mintIconButton(R.drawable.g_next, "Next", bg = 0) { MusicPlayer.next(this) }, LinearLayout.LayoutParams(dpi(60), dpi(60)))
        col.addView(transport, LinearLayout.LayoutParams(-1, -2))
        page.scrolling(col)
        nav.push(page)
        lastId = -2L; lastPlaying = null   // fill the new page in on the next tick
    }
    mini.setOnClickListener { openNow() }

    fun render() {
        holder.removeAllViews()
        val allowed = AppAccess.has(this, musicPermission())
        if (!allowed) {
            list.setSub("Access needed")
            holder.addView(mintEmpty(R.drawable.g_music, "Your music", "Allow access to play the songs stored on this phone."))
            holder.addView(mintButton("Allow music access", true) { AppAccess.ask(this, musicPermission(), MUSIC_REQUEST) }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            return
        }
        val shown = songs.filter { query.isEmpty() || it.title.contains(query, true) || it.artist.contains(query, true) }
        list.setSub(if (songs.size == 1) "1 song" else "${songs.size} songs")
        if (shown.isEmpty()) { holder.addView(mintEmpty(R.drawable.g_music, if (songs.isEmpty()) "No music yet" else "No matches", if (songs.isEmpty()) "Songs in the Music folder show up here." else null)); return }
        val g = MintGroup(this)
        for (t in shown) {
            val thumb = artFor(t)
            val icon: View = if (thumb != null) ImageView(this).apply { setImageBitmap(thumb); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = round(Theme.side, 8)
                layoutParams = LinearLayout.LayoutParams(dpi(40), dpi(40)) } else glyphTile(R.drawable.g_music, 0xFFFF375F.toInt(), 40)
            val playingThis = MusicPlayer.current?.id == t.id
            g.add(mintRow(t.title, t.artist + "  ·  " + musicClock(t.durationMs), icon,
                trailing = if (playingThis) MusicBars(this, Theme.accent).apply { set(MusicPlayer.playing); layoutParams = LinearLayout.LayoutParams(dpi(20), dpi(16)) } else null) {
                MusicPlayer.play(this, songs, songs.indexOf(t))
            })
        }
        holder.addView(g)
    }
    fun reload() { songs = if (AppAccess.has(this, musicPermission())) loadTracks() else emptyList(); render() }

    val tick = object : Runnable {
        override fun run() {
            val t = MusicPlayer.current; val playing = MusicPlayer.playing
            if ((t?.id ?: -1L) != lastId || playing != lastPlaying) {
                lastId = t?.id ?: -1L; lastPlaying = playing
                mini.visibility = if (t == null) View.GONE else View.VISIBLE
                miniTitle.text = t?.title ?: ""; miniArtist.text = t?.artist ?: ""; showArt(miniArt, t, 10)
                miniPlay.setImageResource(if (playing) R.drawable.g_pause else R.drawable.g_play)
                nowTitle?.text = t?.title ?: "Nothing playing"; nowArtist?.text = t?.artist ?: ""
                nowArt?.let { showArt(it, t, 90) }
                nowPlay?.setImageResource(if (playing) R.drawable.g_pause else R.drawable.g_play)
                render()
            }
            val d = MusicPlayer.duration()
            if (!dragging) nowSeek?.progress = if (d > 0) (MusicPlayer.positionMs.toLong() * 1000 / d).toInt() else 0
            nowPos?.text = musicClock(MusicPlayer.positionMs.toLong()); nowDur?.text = musicClock(d.toLong())
            if (host.isAttachedToWindow) host.postDelayed(this, 500)
        }
    }
    search.addTextChangedListener(object : android.text.TextWatcher {
        override fun afterTextChanged(e: android.text.Editable?) { query = e.toString().trim(); render() }
        override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
    })
    list.scrolling(search, holder)
    nav.root(list)
    setBack { nav.pop() }
    AppAccess.onResult = { reload() }
    reload()
    host.post(tick)
    return host
}
