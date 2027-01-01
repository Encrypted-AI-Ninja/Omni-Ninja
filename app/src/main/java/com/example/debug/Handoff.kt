package com.example.debug

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Pathway B: other apps on this phone, which get files and questions without any key.
 *
 * @property inbox the name of the folder in which an agent waits for the files, if it has one
 */
enum class Handoff(val label: String, val app: String, val inbox: String? = null) {
    Claude("CLAUDE", "com.anthropic.claude"),
    ProtonDrive("PROTON DRIVE", "me.proton.android.drive", "08_OmniNinja_Proton_Bridge"),
    GoogleDrive("GOOGLE DRIVE", "com.google.android.apps.docs", "OmniNinja_Debug_Inbox"),
    ;

    /** Opens the app with the files. Where it is missing, Android shows all apps that take them. */
    fun share(context: Context, drop: DebugDrop.Drop): Intent {
        // Claude reads the pieces. The zip is for a drive.
        val files = if (this == Claude) drop.files else drop.files + drop.zip
        val uris = files.map { uriOf(context, it) }
        return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (this@Handoff == Claude) "text/plain" else "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            putExtra(Intent.EXTRA_SUBJECT, "Omni Ninja debug drop")
            if (this@Handoff == Claude) putExtra(Intent.EXTRA_TEXT, QUESTION)
            // Android hands out the right to read what stands in here.
            clipData = ClipData.newRawUri(null, uris[0]).apply { for (uri in uris.drop(1)) addItem(ClipData.Item(uri)) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.forThisApp(context)
    }

    /** Opens the app with a question. */
    fun ask(context: Context, question: String): Intent =
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, question).forThisApp(context)

    private fun Intent.forThisApp(context: Context): Intent {
        setPackage(app)
        if (resolveActivity(context.packageManager) != null) return this
        setPackage(null)
        return Intent.createChooser(this, null)
    }

    fun isInstalled(context: Context) = context.packageManager.getLaunchIntentForPackage(app) != null

    private companion object {
        const val QUESTION =
            "These five files come from my app Omni Ninja. Read them in their order and tell me what went wrong, why, and how to fix it. " +
                "Names in square brackets such as [KEY-1] stand for secrets that were taken out."

        fun uriOf(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.debugdrop", file)
    }
}
