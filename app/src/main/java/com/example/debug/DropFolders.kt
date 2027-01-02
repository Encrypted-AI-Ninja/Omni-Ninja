package com.example.debug

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import com.example.data.SETTINGS
import java.io.File
import java.io.IOException

/**
 * Folders that the user has picked and that somebody watches: an app that syncs them, or an agent. Each debug drop is copied
 * into them by itself.
 */
class DropFolders(private val context: Context) {
    private val saved = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
    private val phone = context.contentResolver

    /** @param folder what Android's folder picker gave back */
    fun pick(handoff: Handoff, folder: Uri) {
        phone.takePersistableUriPermission(folder, RIGHTS)
        saved.edit { putString(key(handoff), folder.toString()) }
    }

    fun forget(handoff: Handoff) {
        val folder = folderOf(handoff) ?: return
        saved.edit { remove(key(handoff)) }
        // Two of them may share a folder.
        if (Handoff.entries.none { folderOf(it) == folder }) {
            try {
                phone.releasePersistableUriPermission(folder, RIGHTS)
            } catch (_: SecurityException) {
                // It was gone already.
            }
        }
    }

    fun isPicked(handoff: Handoff) = folderOf(handoff) != null

    /** Copies the files into all picked folders. Returns those whose folder did not take them. */
    fun fill(files: List<File>): List<Handoff> = Handoff.entries.filter { handoff ->
        val folder = folderOf(handoff) ?: return@filter false
        try {
            val inbox = inboxIn(folder, handoff.inbox)
            for (file in files) write(file, inbox)
            false
        } catch (e: IOException) {
            Log.w(TAG, "$handoff did not get the files", e)
            true
        } catch (e: RuntimeException) {
            // The folder belongs to another app, and each has its own way to say no.
            Log.w(TAG, "$handoff did not get the files", e)
            true
        }
    }

    /** The folder with this name in the picked one, or the picked one itself if that is its name. */
    private fun inboxIn(tree: Uri, name: String?): Uri {
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        if (name == null || list(root).any { it.name == name }) return root
        return find(root, name) ?: create(root, Document.MIME_TYPE_DIR, name)
    }

    private fun write(file: File, folder: Uri) {
        val target = find(folder, file.name) ?: create(folder, DebugDrop.typeOf(file), file.name)
        val out = phone.openOutputStream(target, "wt") ?: throw IOException("no way into ${file.name}")
        out.use { file.inputStream().use { from -> from.copyTo(it) } }
    }

    private fun find(folder: Uri, name: String): Uri? =
        list(DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder)))
            .find { it.name == name }?.let { DocumentsContract.buildDocumentUriUsingTree(folder, it.id) }

    private fun create(folder: Uri, type: String, name: String): Uri =
        DocumentsContract.createDocument(phone, folder, type, name) ?: throw IOException("no way to make $name")

    private class Entry(val id: String, val name: String)

    private fun list(uri: Uri): List<Entry> =
        phone.query(uri, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { rows ->
            buildList { while (rows.moveToNext()) add(Entry(rows.getString(0), rows.getString(1))) }
        } ?: throw IOException("the folder does not answer")

    private fun folderOf(handoff: Handoff) = saved.getString(key(handoff), null)?.toUri()

    private fun key(handoff: Handoff) = "drop_folder_${handoff.name}"

    private companion object {
        const val TAG = "DropFolders"
        const val RIGHTS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
