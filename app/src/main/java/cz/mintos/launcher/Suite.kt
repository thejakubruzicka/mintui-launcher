package cz.mintos.launcher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.provider.Settings
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.webkit.URLUtil
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import java.io.File
import java.util.Calendar

class AppIcon(private val col: Int, private val g: String) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val b = bounds; p.color = col
        c.drawRoundRect(RectF(b), b.width() * 0.22f, b.width() * 0.22f, p)
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true; p.textSize = b.width() * 0.42f
        c.drawText(g, b.exactCenterX(), b.exactCenterY() - (p.descent() + p.ascent()) / 2, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

val CITIES = listOf(Triple("Prague", 50.0755f, 14.4378f), Triple("Brno", 49.1951f, 16.6068f), Triple("Plzeň", 49.7384f, 13.3736f), Triple("Liberec", 50.7663f, 15.0543f), Triple("Ostrava", 49.8209f, 18.2625f), Triple("Bratislava", 48.1486f, 17.1077f), Triple("Vienna", 48.2082f, 16.3738f), Triple("Berlin", 52.52f, 13.405f), Triple("London", 51.5072f, -0.1276f), Triple("New York", 40.7128f, -74.006f))

/**
 * The mintUI apps (Files, Web, Notes, Settings, Weather, Check, Calendar, Music, Calculator). Each runs as its own
 * Android activity in its own task (see [SuiteApps]); this class builds their content and holds what they share.
 */
private val PHOTO_TYPES = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")

class Suite(private val ctx: Context, private val prefs: SharedPreferences) {
    var acct = prefs.getString("acct", "mintos") ?: "mintos"
        private set
    var home: File = mkHome(acct)
        private set
    private fun mkHome(a: String): File {
        val h = File(ctx.filesDir, "Users/$a")
        for (d in listOf("Desktop", "Documents/Notes", "Downloads", "Projects", "Desktop/Projects")) File(h, d).mkdirs()
        File(h, "Desktop/Ideas.txt").let { if (!it.exists()) it.writeText("Ideas for mintUI\n") }
        File(h, "Documents/Welcome to mintUI.txt").let { if (!it.exists()) it.writeText("Welcome to mintUI.\nYour notes and files are saved on this device.\n") }
        return h.canonicalFile
    }
    fun setAccount(a: String) { acct = a; home = mkHome(a); prefs.edit().putString("acct", a).apply() }
    fun latestNote() = File(home, "Documents/Notes").listFiles()?.filter { it.isFile }?.maxByOrNull { it.lastModified() }?.readText()?.take(140) ?: "No notes yet."

    var filesStart: File? = null
    var webStart: String? = null
    /** Set by a page that has its own Back step (Settings on a phone); returns true when it used the Back press. */
    var onBack: (() -> Boolean)? = null

    fun trashFile(f: File) {
        val tr = File(home, ".Trash").also { it.mkdirs() }
        f.renameTo(File(tr, f.name).let { if (it.exists()) File(tr, "${System.currentTimeMillis()}-${f.name}") else it })
        Notifs.post("Files", "Moved ${f.name} to Trash")
    }

    /** A folder opens in Files, a file in its own document window. */
    fun openPath(f: File) = if (f.isDirectory) launch("Files", f.path) else launch("Doc", f.path)
    fun openWeb(q: String) = launch("Web", q)
    fun search(q: String): List<File> = home.walkTopDown().onEnter { !it.name.startsWith(".") }.filter { it != home && it.name.contains(q, true) }.take(8).toList()

    /** Opens a mintUI app as an Android activity. [arg] is a path, a web address or a Settings page. */
    fun launch(name: String, arg: String? = null) = SuiteApps.launch(ctx, name, arg)

    /** The content of the mintUI app [name], for its activity. */
    fun body(name: String, arg: String?): View? = when (name) {
        "Files" -> { filesStart = arg?.let { File(it) }?.takeIf { it.isDirectory }; files() }
        "Web" -> { webStart = arg; web() }
        "Notes" -> notes()
        "Settings" -> settings(arg)
        "Weather" -> ctx.weatherWindow(prefs)
        "Check" -> ctx.checkWindow()
        "Calendar" -> ctx.calendarWindow()
        "Music" -> ctx.musicWindow { onBack = it }
        "Calculator" -> calc()
        "Trash" -> trash()
        "Doc" -> arg?.let { doc(File(it)) }
        else -> null
    }


    private fun note(col: LinearLayout, t: String) { col.addView(ctx.tv(t, 14f).apply { setPadding(0, ctx.dpi(12), 0, 0) }) }

    private fun page(text: () -> String, extra: View? = null): View {
        val t = ctx.tv(text(), 13f).apply { typeface = Typeface.MONOSPACE; setPadding(ctx.dpi(18), ctx.dpi(14), ctx.dpi(18), ctx.dpi(14)) }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        if (extra != null) col.addView(extra)
        col.addView(ScrollView(ctx).apply { addView(t) }, LinearLayout.LayoutParams(-1, 0, 1f)); return col
    }

    // ------------------------------------------------------------------ Trash

    private fun trash(): View {
        val dir = File(home, ".Trash").also { it.mkdirs() }
        val page = MintPage(ctx, "Trash")
        val holder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun show() {
            holder.removeAllViews()
            val items = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: emptyList()
            page.setSub(folderCountText(dir))
            if (items.isEmpty()) { holder.addView(ctx.mintEmpty(R.drawable.k_trash, "Trash is empty")); return }
            val g = MintGroup(ctx)
            for (f in items) g.add(ctx.mintRow(f.name, ui5Date(f.lastModified()), fileTile(f)) {
                ctx.popMenu(null, f.name, listOf(
                    "Put Back" to { f.renameTo(File(home, "Documents/" + f.name)); show() },
                    "Delete Forever" to { f.deleteRecursively(); show() }))
            })
            holder.addView(g)
        }
        page.action(R.drawable.k_trash, "Empty Trash") {
            ctx.popMenu(null, "Empty Trash?", listOf("Empty Trash" to { dir.listFiles()?.forEach { it.deleteRecursively() }; show() }), "Everything in the Trash is deleted for good.")
        }
        page.scrolling(holder); show()
        return page
    }

    private fun calc(): View = ctx.calculatorWindow()

    private fun watch(f: (android.text.Editable?) -> Unit) = object : android.text.TextWatcher {
        override fun afterTextChanged(s: android.text.Editable?) { f(s) }
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    }

    private fun share(text: String, subject: String) {
        try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text), "Share")) }
        catch (e: Exception) { Toast.makeText(ctx, "Nothing to share with", Toast.LENGTH_SHORT).show() }
    }

    // ------------------------------------------------------------------ Notes

    /** The first line of a note is its title, larger and bold. */
    private fun styleTitle(e: android.text.Editable) {
        e.getSpans(0, e.length, android.text.style.CharacterStyle::class.java).forEach { s ->
            if (s is android.text.style.RelativeSizeSpan || s is android.text.style.StyleSpan) e.removeSpan(s)
        }
        val end = e.indexOf('\n').let { if (it < 0) e.length else it }
        if (end > 0) {
            e.setSpan(android.text.style.RelativeSizeSpan(1.5f), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            e.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /**
     * Notes: the list, and each note on its own page (Back returns to the list).
     * Notes are text files in Documents/Notes; they save as you type.
     */
    private fun notes(): View {
        val dir = File(home, "Documents/Notes").also { it.mkdirs() }
        val host = FrameLayout(ctx); val nav = MintNav(host)
        fun read(f: File) = try { f.readText() } catch (e: Exception) { "" }
        fun title(t: String) = t.substringBefore('\n').trim().ifEmpty { "New Note" }
        fun snippet(t: String) = t.substringAfter('\n', "").lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ").take(90)
        var query = ""
        var render: () -> Unit = {}

        fun editor(start: File?): MintPage {
            var file = start
            val page = MintPage(ctx, "", null, "Notes") { nav.pop { render() } }
            page.titleView.visibility = View.GONE
            page.setSub(file?.let { "Edited " + ui5Date(it.lastModified()) } ?: "New note")
            val ed = EditText(ctx).apply {
                setTextColor(Theme.fg); setHintTextColor(ctx.dimText); hint = "Title\nStart writing…"
                gravity = Gravity.TOP; background = null; textSize = 17f; typeface = Theme.reg
                setLineSpacing(ctx.dpi(4).toFloat(), 1f)
                setPadding(ctx.dpi(20), ctx.dpi(4), ctx.dpi(20), ctx.dpi(24))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setText(file?.let { read(it) }.orEmpty()); setSelection(text.length)
            }
            styleTitle(ed.text)
            ed.addTextChangedListener(watch { s ->
                if (s == null) return@watch
                styleTitle(s)
                val body = s.toString()
                val f = file ?: if (body.isBlank()) null else File(dir, "note-${System.currentTimeMillis()}.txt").also { file = it }
                if (f != null) { f.writeText(body); page.setSub("Saved") }
            })
            page.action(R.drawable.k_share, "Share") { share(ed.text.toString(), title(ed.text.toString())) }
            page.action(R.drawable.k_trash, "Delete") {
                file?.let { trashFile(it) }
                nav.pop { render() }
            }
            page.content.addView(ed, FrameLayout.LayoutParams(-1, -1))
            if (start == null) ed.post { ed.requestFocus(); (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(ed, 0) }
            return page
        }
        fun open(f: File?) = nav.push(editor(f))

        val list = MintPage(ctx, "Notes")
        list.action(R.drawable.k_add, "New note") { open(null) }
        val search = ctx.mintSearch("Search")
        val holder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        render = {
            val files = dir.listFiles { f -> f.extension == "txt" }?.toList() ?: emptyList()
            val texts = files.associateWith { read(it) }
            val items = files.filter { query.isEmpty() || texts.getValue(it).contains(query, true) }.sortedByDescending { it.lastModified() }
            list.setSub(if (files.size == 1) "1 note" else "${files.size} notes")
            holder.removeAllViews()
            if (items.isEmpty()) holder.addView(if (query.isEmpty()) ctx.mintEmpty(R.drawable.g_notes, "No notes yet", "Tap + to write one.") else ctx.mintEmpty(R.drawable.g_search, "No matches"))
            val today = ui5DayStart(); val day = 86_400_000L
            for ((section, group) in items.groupBy { f ->
                val ms = f.lastModified()
                when { ms >= today -> "Today"; ms >= today - day -> "Yesterday"; ms >= today - 7 * day -> "Previous 7 days"; else -> "Earlier" }
            }) {
                val g = MintGroup(ctx, section)
                for (f in group) {
                    val body = texts.getValue(f)
                    val row = ctx.mintRow(title(body), listOf(ui5Stamp(f.lastModified()), snippet(body)).filter { it.isNotEmpty() }.joinToString("  ·  ")) { open(f) }
                    row.setOnLongClickListener {
                        ctx.popMenu(row, title(body), listOf("Share" to { share(body, title(body)) }, "Move to Trash" to { trashFile(f); render() })); true
                    }
                    g.add(row)
                }
                holder.addView(g)
            }
        }
        search.addTextChangedListener(watch { query = it.toString().trim(); render() })
        list.scrolling(search, holder)
        render()
        onBack = { nav.pop { render() } }
        nav.root(list)
        return host
    }

    // ------------------------------------------------------------------ Documents

    /** A text file opened from Files or search: the editor, saving as you type. */
    private fun editor(f: File): View = EditText(ctx).apply {
        setTextColor(Theme.fg); gravity = Gravity.TOP; background = null; textSize = 16f; typeface = Theme.reg
        setLineSpacing(ctx.dpi(3).toFloat(), 1f)
        setPadding(ctx.dpi(20), ctx.dpi(4), ctx.dpi(20), ctx.dpi(24))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        setText(if (f.exists()) try { f.readText() } catch (e: Exception) { "" } else "")
        addTextChangedListener(watch { s -> try { f.writeText(s.toString()) } catch (e: Exception) { } })
    }

    private fun doc(f: File): View {
        val page = MintPage(ctx, f.name, ui5Date(f.lastModified()), "Close") { (ctx as? android.app.Activity)?.finish() }
        page.action(R.drawable.k_share, "Share") { FilesProvider.share(ctx, f) }
        val body: View = if (f.extension.lowercase() in PHOTO_TYPES)
            ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setImageBitmap(BitmapFactory.decodeFile(f.path)) }
        else editor(f)
        page.content.addView(body, FrameLayout.LayoutParams(-1, -1))
        return page
    }

    // ------------------------------------------------------------------ Files

    private val thumbs = HashMap<String, android.graphics.Bitmap?>()

    /** A tile for a file: the picture itself for photos, else a glyph on its kind's colour. */
    private fun fileTile(f: File): View {
        val e = f.extension.lowercase()
        if (!f.isDirectory && e in PHOTO_TYPES) {
            val bm = thumbs.getOrPut(f.path) { try { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 8 }) } catch (x: Throwable) { null } }
            if (bm != null) return ImageView(ctx).apply {
                setImageBitmap(bm); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = ctx.round(Theme.side, 9)
                layoutParams = LinearLayout.LayoutParams(ctx.dpi(32), ctx.dpi(32))
            }
        }
        return when {
            f.isDirectory -> ctx.glyphTile(R.drawable.k_folder, Theme.accent)
            e in PHOTO_TYPES -> ctx.glyphTile(R.drawable.g_photos, 0xFFFF9F0A.toInt())
            e in setOf("mp3", "m4a", "wav", "flac", "ogg", "aac", "opus") -> ctx.glyphTile(R.drawable.g_music, 0xFFFF375F.toInt())
            e in setOf("mp4", "mkv", "webm", "mov", "3gp") -> ctx.glyphTile(R.drawable.g_video, 0xFF8E5CF7.toInt())
            e == "apk" -> ctx.glyphTile(R.drawable.g_apps, 0xFF3DDC84.toInt())
            else -> ctx.glyphTile(R.drawable.k_doc, 0xFF7C8A87.toInt())
        }
    }

    private fun caption(f: File) = if (f.isDirectory) folderCountText(f) else readableSize(f.length()) + "  ·  " + ui5Date(f.lastModified())

    /** Whether Files may show the phone's shared storage (All files access; the Mint layer grants it). */
    private fun sharedAccess() = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    private fun isMine(f: File) = f.canonicalPath.startsWith(home.canonicalPath)

    /** Text files open in mintUI's editor; everything else in the app Android picks for it. */
    private fun openFile(f: File) =
        if (f.extension.lowercase() in setOf("txt", "md", "log", "csv", "json", "xml", "ini", "conf")) launch("Doc", f.path) else FilesProvider.view(ctx, f)

    /**
     * Files. The first page lists places: the phone's storage (Internal storage, Downloads, Documents, Pictures,
     * Music, Movies) and mintUI's own folders. Folders open as pages; Back goes up.
     */
    private fun files(): View {
        val host = FrameLayout(ctx); val nav = MintNav(host)
        val shared = Environment.getExternalStorageDirectory()
        var byDate = prefs.getBoolean("filesByDate", false)

        fun menu(f: File, anchor: View, refresh: () -> Unit) {
            val items = ArrayList<Pair<String, () -> Unit>>()
            if (!f.isDirectory) { items.add("Open with…" to { FilesProvider.view(ctx, f) }); items.add("Share" to { FilesProvider.share(ctx, f) }) }
            items.add("Rename" to { ctx.prompt("Rename", f.name) { n -> if (n.isNotBlank()) { f.renameTo(File(f.parentFile, n.replace("/", ""))); refresh() } } })
            if (isMine(f)) items.add("Move to Trash" to { trashFile(f); refresh() })
            else items.add("Delete" to { ctx.popMenu(null, "Delete ${f.name}?", listOf("Delete" to { f.deleteRecursively(); refresh() }), "This can't be undone.") })
            items.add("Info" to { ctx.popMenu(null, f.name, emptyList(), (if (f.isDirectory) "Folder, " + folderCountText(f) else readableSize(f.length())) + "\nModified " + ui5Date(f.lastModified()) + "\n" + f.path) })
            ctx.popMenu(anchor, f.name, items)
        }

        fun folderPage(dir: File, label: String, backLabel: String): MintPage {
            val page = MintPage(ctx, label, null, backLabel) { nav.pop() }
            val search = ctx.mintSearch("Search $label")
            val holder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            fun show() {
                val q = search.text.toString().trim()
                val order: Comparator<File> = if (byDate) compareBy({ !it.isDirectory }, { -it.lastModified() }) else compareBy({ !it.isDirectory }, { it.name.lowercase() })
                val items = (dir.listFiles() ?: emptyArray()).filter { !it.name.startsWith(".") && (q.isEmpty() || it.name.contains(q, true)) }.sortedWith(order)
                page.setSub(folderCountText(dir) + "  ·  by " + (if (byDate) "date" else "name"))
                holder.removeAllViews()
                if (items.isEmpty()) { holder.addView(if (q.isEmpty()) ctx.mintEmpty(R.drawable.k_folder, "This folder is empty") else ctx.mintEmpty(R.drawable.g_search, "No matches")); return }
                val g = MintGroup(ctx)
                for (f in items) {
                    val row = ctx.mintRow(f.name, caption(f), fileTile(f), chevron = f.isDirectory) {
                        if (f.isDirectory) nav.push(folderPage(f, f.name, label)) else openFile(f)
                    }
                    row.setOnLongClickListener { menu(f, row) { show() }; true }
                    g.add(row)
                }
                holder.addView(g)
            }
            page.action(R.drawable.k_sort, "Sort") { byDate = !byDate; prefs.edit().putBoolean("filesByDate", byDate).apply(); show() }
            page.action(R.drawable.k_add, "New folder") { ctx.prompt("New Folder", "") { n -> if (n.isNotBlank()) { File(dir, n.replace("/", "")).mkdirs(); show() } } }
            search.addTextChangedListener(watch { show() })
            page.scrolling(search, holder); show()
            return page
        }

        val rootPage = MintPage(ctx, "Files")
        fun place(title: String, sub: String?, res: Int, color: Int, dir: File) =
            ctx.mintRow(title, sub, ctx.glyphTile(res, color), chevron = true) { dir.mkdirs(); nav.push(folderPage(dir, title, "Files")) }
        fun renderRoot() {
            val phone = MintGroup(ctx, "On this phone")
            if (sharedAccess()) {
                val st = StatFs(shared.path)
                phone.add(place("Internal storage", readableSize(st.availableBytes) + " free of " + readableSize(st.totalBytes), R.drawable.k_phone_storage, Theme.accent, shared))
                for ((name, sub, res, color) in listOf(
                    listOf("Downloads", Environment.DIRECTORY_DOWNLOADS, R.drawable.k_download, 0xFF0A84FF.toInt()),
                    listOf("Documents", Environment.DIRECTORY_DOCUMENTS, R.drawable.k_doc, 0xFF7C8A87.toInt()),
                    listOf("Camera", Environment.DIRECTORY_DCIM, R.drawable.g_photos, 0xFFFF9F0A.toInt()),
                    listOf("Pictures", Environment.DIRECTORY_PICTURES, R.drawable.g_photos, 0xFFFFB340.toInt()),
                    listOf("Music", Environment.DIRECTORY_MUSIC, R.drawable.g_music, 0xFFFF375F.toInt()),
                    listOf("Movies", Environment.DIRECTORY_MOVIES, R.drawable.g_video, 0xFF8E5CF7.toInt())))
                {
                    val d = File(shared, sub as String)
                    if (d.isDirectory) phone.add(place(name as String, folderCountText(d), res as Int, color as Int, d))
                }
            } else {
                phone.add(ctx.mintRow("Allow access to files", "Files needs Android's All files access to show what is stored on this phone.",
                    ctx.glyphTile(R.drawable.k_phone_storage, Theme.accent), chevron = true) {
                    try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName))) }
                    catch (e: Exception) { openSystem(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION) }
                })
            }
            val mine = MintGroup(ctx, "mintUI")
            mine.add(place("Home", "Your mintUI files, Notes included", R.drawable.g_home, 0xFF1F6B64.toInt(), home))
            mine.add(place("Trash", folderCountText(File(home, ".Trash").also { it.mkdirs() }), R.drawable.k_trash, 0xFF7C8A87.toInt(), File(home, ".Trash")))
            rootPage.scrolling(phone, mine)
        }
        renderRoot()
        nav.root(rootPage)
        // Back from Android's access screen: show the storage if access was given.
        host.viewTreeObserver.addOnWindowFocusChangeListener { focused -> if (focused && nav.depth == 1) renderRoot() }
        filesStart?.let { start -> filesStart = null; nav.push(folderPage(start, start.name, "Files")) }
        onBack = { nav.pop() }
        return host
    }

    // ------------------------------------------------------------------ Web

    /**
     * Web: the page, a thin progress line, and a toolbar at the bottom within thumb reach (Back, Forward, the
     * address, More). Links to other apps (phone, mail, maps, intent:) go to Android; downloads go to Downloads.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun web(): View {
        val wv = WebView(ctx)
        wv.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
            loadWithOverviewMode = true; useWideViewPort = true
            if (Build.VERSION.SDK_INT >= 33 && Theme.dark) isAlgorithmicDarkeningAllowed = true
        }
        var current = ""
        val progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progressTintList = android.content.res.ColorStateList.valueOf(Theme.accent); visibility = View.GONE
        }
        val url = EditText(ctx).apply {
            setTextColor(Theme.fg); setHintTextColor(ctx.dimText); hint = "Search or type an address"; isSingleLine = true; textSize = 15f
            gravity = Gravity.CENTER; imeOptions = EditorInfo.IME_ACTION_GO; inputType = InputType.TYPE_TEXT_VARIATION_URI
            background = ctx.round(Theme.bg, 14); setPadding(ctx.dpi(12), ctx.dpi(8), ctx.dpi(12), ctx.dpi(8)); setSelectAllOnFocus(true)
        }
        fun hostOf(u: String) = Uri.parse(u).host?.removePrefix("www.") ?: u
        fun showUrl() { if (!url.hasFocus()) url.setText(hostOf(current)) }
        fun go(s: String) {
            url.clearFocus(); (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(url.windowToken, 0)
            wv.loadUrl(if (s.contains(".") && !s.contains(" ")) (if (s.startsWith("http")) s else "https://$s") else "https://lite.duckduckgo.com/lite/?q=" + Uri.encode(s))
        }
        url.setOnFocusChangeListener { _, has -> url.gravity = if (has) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER; url.setText(if (has) current else hostOf(current)); if (has) url.selectAll() }
        url.setOnEditorActionListener { _, _, _ -> go(url.text.toString().trim()); true }
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(v: WebView?, u: String?, f: android.graphics.Bitmap?) { current = u ?: current; showUrl() }
            override fun onPageFinished(v: WebView?, u: String?) { current = u ?: current; showUrl() }
            override fun shouldOverrideUrlLoading(v: WebView?, r: android.webkit.WebResourceRequest?): Boolean {
                val u = r?.url ?: return false
                if (u.scheme == "http" || u.scheme == "https") return false
                try {
                    val i = if (u.scheme == "intent") Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).apply { addCategory(Intent.CATEGORY_BROWSABLE); component = null; selector = null }
                            else Intent(Intent.ACTION_VIEW, u)
                    ctx.startActivity(i)
                } catch (e: Exception) { Toast.makeText(ctx, "No app can open this link", Toast.LENGTH_SHORT).show() }
                return true
            }
        }
        wv.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onProgressChanged(v: WebView?, p: Int) { progress.progress = p; progress.visibility = if (p in 1..99) View.VISIBLE else View.GONE }
        }
        wv.setDownloadListener { u, agent, cd, mime, _ ->
            val name = URLUtil.guessFileName(u, cd, mime)
            try {
                val r = DownloadManager.Request(Uri.parse(u)).setMimeType(mime).addRequestHeader("User-Agent", agent)
                    .addRequestHeader("Cookie", android.webkit.CookieManager.getInstance().getCookie(u) ?: "")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
                Toast.makeText(ctx, "Downloading $name", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { Toast.makeText(ctx, "Can't download this file", Toast.LENGTH_SHORT).show() }
        }
        fun favs() = (prefs.getString("favs", "") ?: "").split("\n").filter { it.isNotBlank() }
        val bar = ctx.mintBar()
        bar.addView(ctx.mintIconButton(R.drawable.k_back, "Back", bg = 0) { if (wv.canGoBack()) wv.goBack() }, LinearLayout.LayoutParams(ctx.dpi(42), ctx.dpi(42)))
        bar.addView(ctx.mintIconButton(R.drawable.k_chevron, "Forward", bg = 0) { if (wv.canGoForward()) wv.goForward() }, LinearLayout.LayoutParams(ctx.dpi(42), ctx.dpi(42)))
        bar.addView(url, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(ctx.dpi(6), 0, ctx.dpi(6), 0) })
        bar.addView(ctx.mintIconButton(R.drawable.g_more, "More", bg = 0) { anchor ->
            ctx.popMenu(anchor, hostOf(current), listOf(
                "Reload" to { wv.reload() },
                "Share" to { share(current, wv.title ?: current) },
                "Add to Favourites" to { val f = favs().toMutableList(); if (current !in f) f.add(current); prefs.edit().putString("favs", f.joinToString("\n")).apply(); Toast.makeText(ctx, "Added to Favourites", Toast.LENGTH_SHORT).show() },
                "Favourites…" to { val f = favs(); if (f.isEmpty()) Toast.makeText(ctx, "No favourites yet", Toast.LENGTH_SHORT).show() else ctx.popMenu(null, "Favourites", f.map { x -> hostOf(x) to { go(x) } }) },
                "Open in another browser" to { try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(current)), "Open with")) } catch (e: Exception) { } }))
        }, LinearLayout.LayoutParams(ctx.dpi(42), ctx.dpi(42)))
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.bg) }
        root.addView(progress, LinearLayout.LayoutParams(-1, ctx.dpi(3)))
        root.addView(wv, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { setMargins(ctx.dpi(10), ctx.dpi(8), ctx.dpi(10), ctx.dpi(8)) })
        onBack = { if (wv.canGoBack()) { wv.goBack(); true } else false }
        go(webStart ?: "lite.duckduckgo.com"); webStart = null
        return root
    }

    private fun openSystem(action: String, data: Uri? = null) {
        try { ctx.startActivity(Intent(action).apply { if (data != null) setData(data) }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Toast.makeText(ctx, "Not available on this device", Toast.LENGTH_SHORT).show() }
    }

    /**
     * mintUI Settings: a list of sections; each section is a page with its own Back step.
     * Light/Dark, accent, wallpaper, display, sound, battery, storage and notifications live in Android Settings.
     */
    private fun settings(start: String?): View {
        val names = listOf("General", "Home Screen", "Dock", "Appearance", "Weather", "Software Update", "About")
        var cur: String? = (if (start == "About mintUI") "About" else start)?.takeIf { it in names }
        var show: () -> Unit = {}
        fun link(title: String, sub: String, action: String, data: Uri? = null) = ctx.row(title, sub, ctx.chip("Open") { openSystem(action, data) })
        fun pageOf(n: String): View {
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(18), ctx.dpi(14), ctx.dpi(18), ctx.dpi(18)) }
            fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(8) })
            when (n) {
                "General" -> {
                    add(ctx.row("Name", prefs.getString("name", null)?.takeIf { it.isNotBlank() } ?: "Not set", ctx.chip("Change") {
                        ctx.prompt("Your name", prefs.getString("name", "") ?: "") { v -> prefs.edit().putString("name", v.trim()).apply(); show() } }))
                    add(ctx.row("Account", "$acct  ·  /Users/$acct"))
                    add(ctx.row("mintUI", "${Release.VERSION}  ·  ${Release.NAME} (${Release.LINE})"))
                    add(ctx.row("Setup Assistant", "Runs again the next time you go Home", ctx.chip("Run") { prefs.edit().putBoolean("setup", false).apply(); Toast.makeText(ctx, "Go Home to start it", Toast.LENGTH_SHORT).show() }))
                    add(link("Default home app", "Choose which app Android uses as Home", Settings.ACTION_HOME_SETTINGS))
                }
                "Home Screen" -> add(ctx.homeSettings(prefs, {}) { show() })
                "Dock" -> add(ctx.sliderRow("Icon size", 36, prefs.getInt("dock", 56) - 36) { p -> prefs.edit().putInt("dock", 36 + p).apply() })
                "Appearance" -> {
                    add(ctx.row("Light and Dark", "mintUI follows Android's Dark theme", ctx.chip("Display") { openSystem(Settings.ACTION_DISPLAY_SETTINGS) }))
                    add(ctx.row("Accent color", if (Build.VERSION.SDK_INT >= 31) "Follows Android's system colors" else "mintUI teal",
                        View(ctx).apply { background = ctx.round(Theme.accent, 12) }.also { it.minimumWidth = ctx.dpi(24); it.minimumHeight = ctx.dpi(24) }))
                    add(link("Wallpaper", "The home screen shows Android's wallpaper", Intent.ACTION_SET_WALLPAPER))
                    add(ctx.sliderRow("Glass intensity", 100, ((Theme.glassAmt - 0.2f) / 1.4f * 100).toInt()) { p ->
                        Theme.glassAmt = 0.2f + p / 100f * 1.4f; prefs.edit().putFloat("glass", Theme.glassAmt).apply(); GlassHost.refresh() })
                    add(ctx.row("Reduce motion", "Also on when Android's animations are off", GSwitch(ctx, prefs.getBoolean("reduce", false)) {
                        prefs.edit().putBoolean("reduce", it).apply(); Theme.load(ctx) }))
                    add(ctx.row("UI sounds", "Short sounds for taps and switches", GSwitch(ctx, prefs.getBoolean("uisounds", false)) { on ->
                        prefs.edit().putBoolean("uisounds", on).apply(); UISounds.enabled = on; if (on) UISounds.play("toggle") }))
                }
                "Weather" -> {
                    add(ctx.row("Location", prefs.getString("wcity", "Prague") ?: "Prague", ctx.chip("Change") {
                        ctx.popMenu(null, "Choose a city", CITIES.map { c -> c.first to { prefs.edit().putString("wcity", c.first).putFloat("wlat", c.second).putFloat("wlon", c.third).apply(); show() } }) }))
                    add(ctx.row("Weather app", "Tap the weather widget or open Weather from the app list."))
                }
                "Keyboard" -> {
                    val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    val mine = imm.inputMethodList.firstOrNull { it.loadLabel(ctx.packageManager).toString().contains("mint", true) }
                    val on = mine != null && imm.enabledInputMethodList.any { it.id == mine.id }
                    add(ctx.row("mintUI Keyboard", if (mine == null) "Not installed" else if (on) "Installed  ·  Enabled" else "Installed  ·  Not enabled"))
                    add(link("Keyboards", "Turn keyboards on or off in Android", Settings.ACTION_INPUT_METHOD_SETTINGS))
                    add(ctx.row("Switch keyboard", "Pick the active keyboard", ctx.chip("Choose") { imm.showInputMethodPicker() }))
                }
                "Android Settings" -> {
                    val dots = hasNotificationAccess(ctx)
                    add(link("Notification dots", if (dots) "On: apps with notifications show a dot" else "Allow mintUI to read notifications to show dots", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    add(link("Notifications", "App notifications and Do Not Disturb", "android.settings.NOTIFICATION_SETTINGS"))
                    add(link("Display", "Brightness, Dark theme, font size, screen timeout", Settings.ACTION_DISPLAY_SETTINGS))
                    add(link("Sound", "Volume, ringtone, vibration", Settings.ACTION_SOUND_SETTINGS))
                    add(link("Battery", "Usage and battery saver", Intent.ACTION_POWER_USAGE_SUMMARY))
                    add(link("Storage", "Space used on this device", Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                    add(link("Apps", "Installed apps and defaults", Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
                    add(link("All settings", "Android Settings", Settings.ACTION_SETTINGS))
                }
                "Software Update" -> {
                    // On MintOS every app updates through the Updater, so mintUI's own updater steps aside
                    val updater = Intent("cz.mintos.action.SOFTWARE_UPDATE")
                    if (ctx.packageManager.resolveActivity(updater, 0) != null) {
                        add(ctx.row("Updates come from the Updater", "On MintOS, mintUI and the other MintOS apps update together in the Updater app.",
                            ctx.chip("Open") { try { ctx.startActivity(updater) } catch (e: Exception) { } }))
                    } else add(ctx.softwareUpdatePage { show() })
                }
                else -> {
                    col.addView(ImageView(ctx).apply { setImageResource(if (Theme.dark) R.drawable.wordmark_light else R.drawable.wordmark_dark) }, LinearLayout.LayoutParams(ctx.dpi(200), ctx.dpi(52)).apply { topMargin = ctx.dpi(8) })
                    add(ctx.row("Version", "${Release.VERSION}  ·  ${Release.NAME}")); add(ctx.row("Release line", Release.LINE))
                    add(ctx.row("Typeface", "The system font (Inter in MintOS)"))
                    add(ctx.row("Device", "${Build.MANUFACTURER} ${Build.MODEL}  ·  Android ${Build.VERSION.RELEASE}"))
                }
            }
            return col
        }
        val root = FrameLayout(ctx)
        val tiles = mapOf(
            "General" to (R.drawable.g_settings to 0xFF7C8A87.toInt()), "Home Screen" to (R.drawable.g_home to 0xFFFF9F0A.toInt()),
            "Dock" to (R.drawable.g_dock to 0xFF1F9E8F.toInt()), "Appearance" to (R.drawable.g_appearance to 0xFFAF52DE.toInt()),
            "Weather" to (R.drawable.g_weather to 0xFF32ADE6.toInt()), "Keyboard" to (R.drawable.g_keyboard to 0xFF636B69.toInt()),
            "Android Settings" to (R.drawable.g_android to 0xFF3DDC84.toInt()), "Software Update" to (R.drawable.g_update to 0xFF0A84FF.toInt()),
            "About" to (R.drawable.g_about to 0xFF7C8A87.toInt()))
        fun sections(): View {
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            col.addView(ctx.profileCard(prefs.getString("name", null)?.takeIf { it.isNotBlank() } ?: "MintUI", acct), LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(4) })
            val groups = listOf(listOf("General", "Home Screen", "Dock", "Appearance"), listOf("Weather"), listOf("Software Update", "About"))
            for (names2 in groups) {
                val g = MintGroup(ctx).apply { setPadding(0, ctx.dpi(16), 0, 0) }
                for (n in names2) {
                    val (res, color) = tiles.getValue(n)
                    g.add(ctx.mintRow(n, icon = ctx.glyphTile(res, color, 30), chevron = true) { cur = n; show() })
                }
                col.addView(g)
            }
            return col
        }
        show = {
            root.removeAllViews()
            val c = cur
            if (c == null) {
                val list = MintPage(ctx, "Home screen", "mintUI: home screen, Dock, weather and updates")
                list.scrolling(sections()); root.addView(list)
            } else {
                val page = MintPage(ctx, c, null, "Home screen") { cur = null; show() }
                page.scrolling(pageOf(c)); root.addView(page)
            }
        }
        onBack = { if (cur != null) { cur = null; show(); true } else false }
        Theme.onChange = { show() }
        show(); return root
    }
}
