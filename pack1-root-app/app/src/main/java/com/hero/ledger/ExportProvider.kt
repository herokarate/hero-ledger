package com.hero.ledger

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * مزوّد ملفات بسيط خاص بالتطبيق لمشاركة ملفات التصدير (Word/PDF/نسخة احتياطية)
 * من مجلد الكاش، بدون أي مكتبة خارجية. الملفات لا تخرج إلا بمشاركة المستخدم.
 */
class ExportProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun fileFor(uri: Uri): File {
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: throw FileNotFoundException()
        val safe = name.replace(Regex("[^\\p{L}\\p{N}._\\-]"), "_")
        val dir = File(context!!.cacheDir, "exports").apply { mkdirs() }
        return File(dir, safe)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = fileFor(uri)
        if (!file.exists()) throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = when {
        uri.toString().endsWith(".docx") ->
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        uri.toString().endsWith(".pdf") -> "application/pdf"
        uri.toString().endsWith(".json") -> "application/json"
        else -> "application/octet-stream"
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor {
        val file = fileFor(uri)
        val cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        if (file.exists()) cursor.addRow(arrayOf(file.name, file.length()))
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.hero.ledger.exports"

        /** يكتب الملف في كاش التصدير ويرجع Uri جاهزاً للمشاركة. */
        fun writeExport(context: android.content.Context, fileName: String, bytes: ByteArray): Uri {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safe = fileName.replace(Regex("[^\\p{L}\\p{N}._\\-]"), "_")
            File(dir, safe).writeBytes(bytes)
            // نسخة تلقائية في مجلد التنزيلات (مصاريف المصنع)
            try {
                DownloadsSync.saveCopy(context, safe, bytes)
            } catch (_: Exception) {
            }
            return Uri.parse("content://$AUTHORITY/${Uri.encode(safe)}")
        }
    }
}
