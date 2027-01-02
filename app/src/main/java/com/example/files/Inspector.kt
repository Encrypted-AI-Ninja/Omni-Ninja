package com.example.files

import android.content.Context
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.media.ExifInterface
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Looks at files one by one and finds out what they are, from when they are and where they belong. Changes nothing. */
class Inspector(
    context: Context,
    private val storage: Storage,
    private val words: Words = Words(context, storage),
    private val secrets: Secrets = Secrets(context),
    private val screens: Set<Pair<Int, Int>> = screensOf(context),
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What was found in a file. The excerpt is for a brain, if the user wants one to help, and is kept nowhere. */
    class Found(val item: Item, val excerpt: String?)

    /** @return null if the file is gone or can't be opened */
    suspend fun look(address: String, rules: Rules): Found? = withContext(Dispatchers.IO) {
        val about = storage.about(address)?.takeIf { !it.isFolder } ?: return@withContext null
        val isReadable = try {
            storage.read(address).use { it.read() }
            true
        } catch (_: IOException) {
            false
        }
        if (!isReadable) return@withContext null
        val signature = Signatures.look(about.name) { storage.read(address) }
        val notes = if (signature.format?.kind == FileKind.Photos && signature.format != Format.Svg) notesOf(address) else Notes()
        val kind = if (signature.kind == FileKind.Photos && isScreenshot(about, signature.format, notes)) FileKind.Screenshots else signature.kind
        val text = words.read(address, signature.format)
        currentCoroutineContext().ensureActive()
        val verdict = rules.judge(about.name, text)
        val day = notes.day ?: signature.made?.takeIf { Dates.isReal(it) }?.let(Dates::of) ?: Dates.inName(about.name, now()) ?: about.changed?.takeIf { Dates.isReal(it) }?.let(Dates::of)
        val item = Item(
            from = address,
            name = about.name,
            size = about.size,
            kind = kind,
            date = day ?: Dates.of(now()),
            newName = tidyName(signature.nameFor(about.name)),
            project = verdict.project?.name,
            isPrivate = verdict.isPrivate,
            secret = secrets.find(about.name) ?: text?.let(secrets::find),
            why = verdict.why,
            notes = listOfNotNull(
                signature.trouble(about.name),
                "I don't know its day, so I took today.".takeIf { day == null },
                "I could not read what is in it.".takeIf { text == null && signature.format != null && signature.kind in setOf(FileKind.Photos, FileKind.Documents) },
            ),
            mayMove = storage.mayDelete(address),
        )
        Found(item, text?.replace(Regex("\\s+"), " ")?.trim()?.take(EXCERPT))
    }

    /** What a camera has written into a picture. */
    private class Notes(val day: String? = null, val isFromCamera: Boolean = false)

    private fun notesOf(address: String): Notes = try {
        storage.read(address).use { stream ->
            val exif = ExifInterface(stream)
            fun has(tag: String) = !exif.getAttribute(tag).isNullOrBlank()
            Notes(
                Dates.inNotes(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME)),
                has(ExifInterface.TAG_MAKE) || has(ExifInterface.TAG_MODEL) || has(ExifInterface.TAG_F_NUMBER) || has(ExifInterface.TAG_EXPOSURE_TIME),
            )
        }
    } catch (_: IOException) {
        Notes()
    } catch (_: RuntimeException) {
        Notes() // Damaged notes bring Android's reader down.
    }

    /** A camera leaves its name in a picture, and a screenshot has none. */
    private fun isScreenshot(about: About, format: Format?, notes: Notes): Boolean {
        if (notes.isFromCamera) return false
        // The address of a file on this phone ends with its folders.
        val place = android.net.Uri.decode(about.address).substringBeforeLast('/')
        if (SCREENSHOT.containsMatchIn(about.name) || SCREENSHOT.containsMatchIn(place)) return true
        if (format !in setOf(Format.Png, Format.Jpeg, Format.WebP)) return false
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            storage.read(about.address).use { BitmapFactory.decodeStream(it, null, size) }
        } catch (_: IOException) {
            return false
        }
        return size.outWidth to size.outHeight in screens || size.outHeight to size.outWidth in screens
    }

    companion object {
        /** In letters. */
        private const val EXCERPT = 300
        private val SCREENSHOT = Regex("screen[ _-]?shots?|screen[ _-]?capture|captura de pantalla", RegexOption.IGNORE_CASE)

        /** The sizes of all screens of this phone, folded and unfolded. */
        fun screensOf(context: Context): Set<Pair<Int, Int>> =
            context.getSystemService(DisplayManager::class.java).displays.flatMapTo(HashSet()) { display -> display.supportedModes.map { it.physicalWidth to it.physicalHeight } }
    }
}
