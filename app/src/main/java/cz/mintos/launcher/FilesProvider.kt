package cz.mintos.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import java.io.File
import java.io.FileNotFoundException

/**
 * Hands files to other apps (open with, share) as content:// links with a read grant, the way Android requires
 * since 7.0. Read-only, and only for the phone's shared storage and mintUI's own files.
 */
class FilesProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "cz.mintos.launcher.files"
        fun uri(f: File): Uri = Uri.Builder().scheme("content").authority(AUTHORITY).encodedPath(Uri.encode(f.absolutePath, "/")).build()
        fun mime(f: File): String = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"

        /** Opens [f] in the app Android picks for its type. */
        fun view(c: Context, f: File) {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri(f), mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { c.startActivity(Intent.createChooser(i, "Open ${f.name} with")) }
            catch (e: Exception) { Toast.makeText(c, "No app can open ${f.name}", Toast.LENGTH_SHORT).show() }
        }

        /** Shares [f] through Android's share sheet. */
        fun share(c: Context, f: File) {
            val i = Intent(Intent.ACTION_SEND).setType(mime(f)).putExtra(Intent.EXTRA_STREAM, uri(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { c.startActivity(Intent.createChooser(i, "Share ${f.name}")) }
            catch (e: Exception) { Toast.makeText(c, "Nothing to share with", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun file(uri: Uri): File {
        val f = File(uri.path ?: throw FileNotFoundException()).canonicalFile
        val roots = listOf(Environment.getExternalStorageDirectory(), context!!.filesDir).map { it.canonicalPath + "/" }
        if (roots.none { f.path.startsWith(it) } || !f.isFile) throw FileNotFoundException(uri.toString())
        return f
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = try { mime(file(uri)) } catch (e: Exception) { null }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun query(uri: Uri, projection: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor {
        val f = file(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols, 1).apply { addRow(cols.map { if (it == OpenableColumns.DISPLAY_NAME) f.name else if (it == OpenableColumns.SIZE) f.length() else null }) }
    }
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
