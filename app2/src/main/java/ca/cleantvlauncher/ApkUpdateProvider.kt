package ca.cleantvlauncher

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
 * Dependency-free read-only ContentProvider for serving the downloaded update APK
 * to Android's package installer on API 24+.
 */
class ApkUpdateProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? =
        if (uri.path == UPDATE_PATH) APK_MIME else null

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.path != UPDATE_PATH) {
            throw FileNotFoundException("Unknown update path: ${uri.path}")
        }
        if (mode != "r") {
            throw SecurityException("Read-only provider")
        }
        val ctx = context ?: throw FileNotFoundException("Missing context")
        val apkFile = AppUpdateManager.downloadedApkFile(ctx)
        if (!apkFile.exists() || !apkFile.isFile) {
            throw FileNotFoundException("Update APK not downloaded")
        }
        return ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        if (uri.path != UPDATE_PATH) return null
        val ctx = context ?: return null
        val apkFile = AppUpdateManager.downloadedApkFile(ctx)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val row = cols.map { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> apkFile.name
                OpenableColumns.SIZE -> if (apkFile.exists()) apkFile.length() else 0L
                else -> null
            }
        }.toTypedArray()
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val UPDATE_PATH = "/update.apk"
        const val APK_MIME = "application/vnd.android.package-archive"

        fun contentUri(packageName: String): Uri =
            Uri.parse("content://$packageName.updateprovider$UPDATE_PATH")
    }
}
