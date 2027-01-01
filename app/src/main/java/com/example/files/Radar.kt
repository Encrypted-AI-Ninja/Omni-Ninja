package com.example.files

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import com.example.data.Saved
import com.example.data.SavedSwitch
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

    /** Off until the user wants to be told. The organizer can look into Downloads without it. */
    val watches = SavedSwitch(context, "downloads_radar")

    val maySee: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) maySeeAllFiles() else context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** The files that lie around, newest first. Those in folders are sorted already, and those that are still on their way don't count. Null if the radar is blind. */
    suspend fun look(): List<File>? = if (!maySee) null else withContext(Dispatchers.IO) {
        folder.listFiles { file -> file.isFile && !file.name.startsWith(".") && extensionOf(file.name).lowercase() !in ON_THEIR_WAY }?.sortedByDescending { it.lastModified() }
    }

    /** How many there are, if there are too many and the user wants to know. */
    suspend fun pile(): Int? = if (!watches.isOn) null else look()?.size?.takeIf { it >= limit.value }

    /** Android's page for it. Null on old phones, which ask with an ordinary window. */
    fun permissionPage(): Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")) else null

    companion object {
        val LIMITS = 10..100
        private val ON_THEIR_WAY = setOf("crdownload", "part", "partial", "tmp", "download")
    }
}
