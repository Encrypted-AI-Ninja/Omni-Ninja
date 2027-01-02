package com.example.files

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.grab.Catch
import com.example.grab.Catches
import java.io.File
import java.io.IOException
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * A finished folder, such as 2027-01-31_Medical_Documents.
 *
 * @property title as it is read aloud
 * @property isPrivate true if it belongs to a sensitive project
 */
class Sister(val address: String, val folder: String, val title: String, val isPrivate: Boolean)

/** The finished folders, and the way from them to a drive in the cloud: one folder at a time, so that no loose file ever lands there. */
class Sisters(private val context: Context, private val storage: Storage) {
    /** Newest first. */
    suspend fun all(target: String, projects: List<Project>): List<Sister> = withContext(Dispatchers.IO) {
        try {
            storage.list(target).filter { it.isFolder }.mapNotNull { folder ->
                val (day, name, kind) = FORM.matchEntire(folder.name)?.destructured ?: return@mapNotNull null
                val project = projects.find { it.folder.equals(name, ignoreCase = true) }
                val isInbox = name.startsWith(Projects.INBOX)
                val title = listOfNotNull(project?.name ?: if (isInbox) "Inbox to check" else name.replace('-', ' '), "private".takeIf { isInbox && name.endsWith("-Private") }, kind, day.removeSuffix("_").ifEmpty { null }?.let(Dates::say))
                // A project that the user has deleted since then may have been a private one.
                Sister(folder.address, folder.name, title.joinToString(", "), isPrivate = project?.isSensitive ?: (!isInbox || name.endsWith("-Private")))
            }.sortedByDescending { it.folder }
        } catch (_: IOException) {
            emptyList()
        }
    }

    /** All files in it, as they are handed over to another app. */
    suspend fun files(sister: Sister): List<Catch> = withContext(Dispatchers.IO) {
        try {
            storage.list(sister.address).filterNot { it.isFolder }.map { Catch(File(it.name), uriOf(it.address), Catches.typeOf(it.name)) }
        } catch (_: IOException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList() // It lies where this app hands nothing over.
        }
    }

    private fun uriOf(address: String): Uri = if (address.startsWith("/")) FileProvider.getUriForFile(context, "${context.packageName}.debugdrop", File(address)) else Uri.parse(address)

    /** Puts the whole folder into one file with the name of the folder. Returns it, or why it did not work. */
    suspend fun zip(sister: Sister, tell: (Progress) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val catches = Catches(context)
        val zip = catches.place("${sister.folder}.zip")
        try {
            val files = storage.list(sister.address).filterNot { it.isFolder }
            val all = files.sumOf { it.size.coerceAtLeast(0) }
            val room = storage.room(context.cacheDir.path)
            if (files.isEmpty()) return@withContext Result(null, "That folder is empty.")
            if (room != null && all + Sorter.RESERVE > room) return@withContext Result(null, "There is not enough room for a zip of ${sizeOf(all)}. Send the files one by one.")
            var done = 0L
            ZipOutputStream(zip.outputStream().buffered()).use { out ->
                // Pictures, videos and zips are packed already. Packing them again only takes time.
                out.setLevel(if (files.any { Signatures.isPacked(it.name) }) Deflater.NO_COMPRESSION else Deflater.DEFAULT_COMPRESSION)
                val buffer = ByteArray(256 * 1024)
                files.forEachIndexed { i, file ->
                    out.putNextEntry(ZipEntry("${sister.folder}/${file.name}").apply { file.changed?.let { time = it } })
                    storage.read(file.address).use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            done += count
                            tell(Progress(i, files.size, if (all > 0) (done.toFloat() / all).coerceAtMost(1f) else 0f))
                        }
                    }
                    out.closeEntry()
                }
            }
            Result(Catch(zip, catches.uriOf(zip), "application/zip"), null)
        } catch (e: CancellationException) {
            zip.parentFile?.deleteRecursively()
            throw e
        } catch (_: IOException) {
            zip.parentFile?.deleteRecursively()
            Result(null, "I could not pack that folder.")
        }
    }

    class Result(val zip: Catch?, val problem: String?)

    private companion object {
        val FORM = Regex("(\\d{4}-\\d{2}-\\d{2}_|)(.+)_(${FileKind.entries.joinToString("|")})")
    }
}
