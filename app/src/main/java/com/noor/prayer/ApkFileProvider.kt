package com.noor.prayer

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
 * Minimal zero-dependency ContentProvider serving only the single downloaded update APK
 * to the Android package installer.
 */
class ApkFileProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun resolveUpdateApk(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException("No context")
        if (uri.lastPathSegment != APK_FILE_NAME) {
            throw FileNotFoundException("Disallowed path")
        }
        val file = File(File(ctx.cacheDir, UPDATE_DIR), APK_FILE_NAME)
        if (!file.exists() || !file.isFile) {
            throw FileNotFoundException("Update APK not found")
        }
        return file
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = resolveUpdateApk(uri)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val file = resolveUpdateApk(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val row = cols.map { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> APK_FILE_NAME
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.noor.prayer.updateprovider"
        const val UPDATE_DIR = "updates"
        const val APK_FILE_NAME = "update.apk"

        fun apkUri(): Uri = Uri.parse("content://$AUTHORITY/$APK_FILE_NAME")
    }
}
