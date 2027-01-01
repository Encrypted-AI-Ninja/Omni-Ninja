package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.annotation.RequiresApi
import com.example.data.Saved
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Notices when unsorted files pile up in Downloads. Android shows that folder only to apps with access to all files, which the user
 * has to allow in Android's settings. Without it, the radar is blind and says so.
 */
class Radar(private val context: Context, private val folder: File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)) {
    /** From how many files on it says something. */
    val limit = Saved.number(context, "downloads_limit", 25)

    val maySee: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) isManager() else context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** While the storage is not there, for example right after the phone was switched on, Android answers with a crash. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun isManager() = try {
        Environment.isExternalStorageManager()
    } catch (_: RuntimeException) {
        false
    }

    /** The files that lie around. Those in folders are sorted already. Null if the radar is blind. */
    suspend fun look(): List<File>? = if (!maySee) null else withContext(Dispatchers.IO) { folder.listFiles { file -> file.isFile && !file.name.startsWith(".") }?.sortedByDescending { it.lastModified() } }

    /** How many there are, if there are too many. */
    suspend fun pile(): Int? = look()?.size?.takeIf { it >= limit.value }

    /** Android's page for it. Null on old phones, which ask with an ordinary window. */
    fun permissionPage(): Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")) else null
}
