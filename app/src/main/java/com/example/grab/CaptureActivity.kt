package com.example.grab

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Goes to the camera or to one of Android's own pickers for the keyboard, which can't do that itself, and comes right back. What was
 * picked then waits above the keys. The app needs no permission for it: it only ever sees what the user picks.
 */
class CaptureActivity : ComponentActivity() {
    private val catches by lazy { Catches(this) }
    private var photo: File? = null

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { isTaken ->
        photo?.let { if (isTaken && it.length() > 0) catches.add(it, "image/jpeg") else it.parentFile?.deleteRecursively() }
        finish()
    }
    private val files = registerForActivityResult(DownloadsFirst()) { take(it) }
    private val photos = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { take(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The camera may have thrown us out of memory in the meantime.
        photo = savedInstanceState?.getString(PHOTO)?.let(::File)
        if (savedInstanceState != null) return
        try {
            when (Source.valueOf(intent.getStringExtra(SOURCE) ?: Source.Files.name)) {
                Source.Camera -> catches.place("Photo_${SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date())}.jpg").let {
                    photo = it
                    camera.launch(catches.uriOf(it))
                }
                Source.Files -> files.launch(arrayOf("*/*"))
                Source.Photos -> photos.launch(PickVisualMediaRequest(ImageAndVideo))
            }
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "This phone has no app for that.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PHOTO, photo?.path)
    }

    private fun take(picked: Uri?) {
        if (picked == null) return finish()
        lifecycleScope.launch {
            catches.add(picked)?.let { Toast.makeText(this@CaptureActivity, it, Toast.LENGTH_LONG).show() }
            finish()
        }
    }

    enum class Source { Camera, Files, Photos }

    companion object {
        private const val SOURCE = "source"
        private const val PHOTO = "photo"

        fun intent(context: Context, source: Source): Intent = Intent(context, CaptureActivity::class.java).putExtra(SOURCE, source.name)
    }
}

/** Android's file picker, opened in the Downloads. The user can go everywhere else from there. */
open class DownloadsFirst : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent = super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, DOWNLOADS)

    companion object {
        val DOWNLOADS: Uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload")
    }
}

/** The same for many files at once. */
class ManyDownloadsFirst : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent = super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, DownloadsFirst.DOWNLOADS)
}
