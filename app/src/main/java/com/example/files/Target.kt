package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import com.example.data.Saved
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow

/** Where the new folders go: the folder that the user has picked, or "Omni Ninja" in Documents if this app may see all files. */
class Target(private val context: Context, private val storage: Storage) {
    private val picked = Saved.text(context, "organizer_target")

    /** Starts with the one of now. */
    val changes: Flow<String> = picked.changes

    val isPicked get() = picked.value.isNotEmpty()

    /** Null if the user has to pick a folder first. */
    val address: String?
        get() = picked.value.ifEmpty { null } ?: if (maySeeAllFiles()) File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Omni Ninja").path else null

    /** As it is read aloud. Asks the app behind the folder, so not for the main thread. */
    fun name(): String? {
        val address = address ?: return null
        if (!isPicked) return "Omni Ninja, in Documents"
        return try {
            storage.about(storage.home(address))?.name ?: "a folder that does not answer"
        } catch (_: IOException) {
            "a folder that does not answer"
        }
    }

    /** @param folder what Android's folder picker gave back. Returns false if that app does not let us in for good */
    fun pick(folder: Uri): Boolean {
        try {
            context.contentResolver.takePersistableUriPermission(folder, RIGHTS)
        } catch (_: SecurityException) {
            return false
        }
        val old = picked.value
        picked.value = folder.toString()
        if (old.isNotEmpty() && old != picked.value) letGo(old)
        return true
    }

    fun forget() {
        val old = picked.value
        picked.value = ""
        if (old.isNotEmpty()) letGo(old)
    }

    private fun letGo(old: String) = try {
        context.contentResolver.releasePersistableUriPermission(Uri.parse(old), RIGHTS)
    } catch (_: SecurityException) {
        // It was gone already.
    }

    private companion object {
        const val RIGHTS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
