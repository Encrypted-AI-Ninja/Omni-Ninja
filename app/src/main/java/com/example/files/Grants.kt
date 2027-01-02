package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.data.SecretList
import kotlinx.coroutines.flow.first

/**
 * The right to read picked files for longer than the screen is open, and to take them away if the user wants to move them. Android
 * keeps only some hundreds of these for an app and silently drops the oldest, which could be the one for the user's folder. So they
 * are given back as soon as nobody needs them.
 */
class Grants(context: Context) {
    private val phone = context.contentResolver

    /** Which ones are ours: other parts of the app have their own. In the vault, because the addresses hold the names of files. */
    private val saved = SecretList(context, "organizer_grants")

    /** The rest can be read as long as the screen or the work goes on. */
    suspend fun take(files: List<String>) {
        val taken = files.filter { it.startsWith("content://") }.take(MOST).filter { file -> TRIES.any { ask(file, it) } }
        if (taken.isNotEmpty()) saved.change { (it + taken).distinct() }
    }

    private fun ask(file: String, rights: Int) = try {
        phone.takePersistableUriPermission(Uri.parse(file), rights)
        true
    } catch (_: SecurityException) {
        false // Not every app gives that much.
    }

    /** Gives back all that are not for these files. */
    suspend fun keepOnly(files: Set<String>) {
        saved.change { list ->
            for (file in list) if (file !in files) TRIES.forEach { giveBack(file, it) }
            list.filter { it in files }
        }
    }

    /** Ours, for Code Red: the list goes with the vault. */
    suspend fun all(): List<String> = saved.all.first()

    fun giveBack(files: List<String>) {
        for (file in files) TRIES.forEach { giveBack(file, it) }
    }

    private fun giveBack(file: String, rights: Int) = try {
        phone.releasePersistableUriPermission(Uri.parse(file), rights)
    } catch (_: SecurityException) {
        // It was gone already.
    }

    private companion object {
        val TRIES = listOf(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION, Intent.FLAG_GRANT_READ_URI_PERMISSION)

        /** Android 11 and newer keep 512 for each app, and older ones 128. */
        val MOST = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 400 else 100
    }
}
