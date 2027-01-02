package com.example.dictionary

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

/**
 * The dictionary's file in a folder that the user has picked. The folder belongs to another app, and each has its own way to fail: every
 * function here throws an [IOException] or some RuntimeException if it does not answer.
 */
internal class SharedFile(context: Context, private val tree: Uri) {
    private class Found(val uri: Uri, val flags: Int)

    private val phone = context.contentResolver
    private val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    /** Null if there is none yet. If the phone went out in the middle of a change, the new version may still have its working name. */
    fun read(): String? {
        find(NAME)?.let { return read(it.uri) }
        return find(NEW)?.let { read(it.uri) }?.takeIf { BookFormat.read(it) is BookFormat.Reading.Good }
    }

    /**
     * Puts [text] in the place of the file. The new version is written next to the old one and only takes its name when it is complete.
     * In folders that can't rename, it is written over the old one.
     */
    fun write(text: String) {
        val old = find(NAME)
        if (old != null && old.flags and CAN_SWAP == CAN_SWAP) {
            find(NEW)?.let { DocumentsContract.deleteDocument(phone, it.uri) }
            val new = create(NEW, "application/octet-stream")
            fill(new, text)
            if (works { DocumentsContract.deleteDocument(phone, old.uri) } && works { DocumentsContract.renameDocument(phone, new, NAME) } && find(NAME) != null) return
        }
        fill(find(NAME)?.uri ?: create(NAME, TYPE), text)
        find(NEW)?.let { works { DocumentsContract.deleteDocument(phone, it.uri) } }
    }

    /** Keeps a copy of something that can't be read, for the user to look at. */
    fun keepDamaged(text: String) = fill(find(DAMAGED)?.uri ?: create(DAMAGED, TYPE), text)

    private fun read(file: Uri): String {
        val input = phone.openInputStream(file) ?: throw IOException("no way into the file")
        return input.bufferedReader().use { reader ->
            val out = StringBuilder()
            val piece = CharArray(8_192)
            while (out.length <= BookFormat.BIGGEST) out.appendRange(piece, 0, reader.read(piece).takeIf { it > 0 } ?: break)
            out.toString()
        }
    }

    private fun fill(file: Uri, text: String) {
        val output = phone.openOutputStream(file, "wt") ?: throw IOException("no way into the file")
        output.use { it.write(text.toByteArray()) }
        if (read(file) != text) throw IOException("the file did not take everything")
    }

    private fun create(name: String, type: String): Uri = DocumentsContract.createDocument(phone, folder, type, name) ?: throw IOException("no way to make $name")

    private fun find(name: String): Found? {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder))
        val rows = phone.query(children, columns, null, null, null) ?: throw IOException("the folder does not answer")
        return rows.use {
            val (id, title, flags) = columns.map(rows::getColumnIndex)
            while (rows.moveToNext()) {
                if (rows.getString(title) == name) return Found(DocumentsContract.buildDocumentUriUsingTree(folder, rows.getString(id)), if (flags < 0) 0 else rows.getInt(flags))
            }
            null
        }
    }

    private fun works(act: () -> Any?) = try {
        act()
        true
    } catch (_: Exception) {
        false
    }

    private companion object {
        const val NAME = BookFormat.FILE
        const val NEW = "${BookFormat.FILE}.new"
        const val DAMAGED = "${BookFormat.NAME}_damaged.json"
        const val TYPE = "application/json"
        const val CAN_SWAP = Document.FLAG_SUPPORTS_RENAME or Document.FLAG_SUPPORTS_DELETE
    }
}
