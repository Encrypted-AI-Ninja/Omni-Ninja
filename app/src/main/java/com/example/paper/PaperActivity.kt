package com.example.paper

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.IntentCompat
import com.example.data.Pathways
import com.example.data.PickedFile
import com.example.data.SavedSwitch
import com.example.grab.Catch
import com.example.grab.Catches
import com.example.setDarkContent
import com.example.ui.Body
import com.example.ui.GreenGlassForge
import com.example.ui.RedGlassForge
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.Gap
import com.example.ui.GreenPlateForge
import com.example.ui.Heading
import com.example.ui.Look
import com.example.ui.Note
import com.example.ui.Wear
import com.example.ui.theme.Night
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Save as PDF" in the share menu of every app: for a web page, an email, a text or pictures. From here it goes into Downloads, or to
 * Android's printer.
 */
class PaperActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Other apps can only come through the entry in the share menu, which has a name of its own.
        val isOurs = intent.component?.className == PaperActivity::class.java.name
        val sheet = Sheet.of(intent, without = if (isOurs) null else packageName) ?: return finish()
        setDarkContent { PaperPage(sheet, ::finish) }
    }

    companion object {
        /** For a text from the keyboard. */
        fun intent(context: Context, words: String): Intent = Intent(context, PaperActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words)
    }
}

/** What is to be put on paper. */
sealed interface Sheet {
    val title: String

    data class Words(override val title: String, val words: String) : Sheet

    data class Page(override val title: String, val address: String) : Sheet

    data class Pictures(override val title: String, val pictures: List<Uri>) : Sheet

    companion object {
        /**
         * From what an app shares. Null if there is nothing in it.
         *
         * @param without the app whose own files must not be in it
         */
        fun of(intent: Intent, without: String? = null): Sheet? {
            val title = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE)
            val pictures = when (intent.action) {
                Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            }.filter { it.scheme == ContentResolver.SCHEME_CONTENT && (without == null || it.authority?.startsWith(without) != true) }
            if (pictures.isNotEmpty()) return Pictures(title ?: "Pictures", pictures)
            val words = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            if (words.isEmpty()) return null
            val address = Regex("https?://\\S+").find(words)?.value
            // Browsers share the address of a page, sometimes with its name in front.
            return if (address != null && words.length - address.length < 200 && '\n' !in words.removeSuffix(address).trim()) {
                Page(title ?: words.removeSuffix(address).trim().ifEmpty { Uri.parse(address).host.orEmpty() }, address)
            } else {
                Words(title ?: words.lineSequence().first().take(60), words)
            }
        }
    }
}

@Composable
internal fun PaperPage(sheet: Sheet, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(sheet.title) }
    var news by remember { mutableStateOf<String?>(null) }
    var isBad by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<WebView?>(null) }
    var isPageThere by remember { mutableStateOf(false) }
    val stop = remember { if (sheet is Sheet.Page && (SavedSwitch.offlineMode(context).isOn || Pathways(context).cloudStop == com.example.data.CloudStop.Incognito)) "Offline mode or the incognito shield is on, so I can't open the page." else null }

    fun work(then: suspend (File) -> Unit) {
        isBusy = true
        scope.launch {
            val file = make(context, sheet, title)
            if (file == null) {
                isBad = true
                news = if (sheet is Sheet.Pictures && sheet.pictures.size > 20) "That was too much at once, or I could not read it. Try fewer pictures." else "I could not read that."
            } else {
                then(file)
            }
            isBusy = false
        }
    }

    Wear(Look.Star) {
        Column(Modifier.fillMaxSize().background(Night).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(14.dp)) {
            ForgedCard {
                Heading("SAVE AS PDF")
                Gap(10.dp)
                ForgedTextField(title, { title = it }, "Name", Modifier.fillMaxWidth().testTag("paper_name"))
                Gap(8.dp)
                Note("The date and the time go in front of it.")
                news?.let {
                    Gap(10.dp)
                    Note(it, Modifier.testTag("paper_news"), color = if (isBad) WarningOrange else SuccessGreen)
                }
                stop?.let {
                    Gap(10.dp)
                    Note(it, color = WarningOrange)
                }
                Gap(14.dp)
                if (sheet is Sheet.Page) {
                    // Only Android itself can turn a whole web page into a PDF. Its print window has "Save as PDF" in it.
                    ForgedButton(if (isPageThere) "PRINT OR SAVE THE PAGE" else "LOADING THE PAGE...", GreenPlateForge, { page?.let { print(context, it.createPrintDocumentAdapter(PdfMaker.nameOf(title)), title) } }, Modifier.fillMaxWidth().testTag("paper_print"), enabled = isPageThere && stop == null)
                } else {
                    ForgedButton(
                        "SAVE INTO DOWNLOADS", GreenPlateForge,
                        {
                            work { file ->
                                val place = PdfMaker.keep(context, file)
                                if (place != null) withContext(Dispatchers.IO) { file.parentFile?.deleteRecursively() }
                                isBad = place == null
                                news = if (place == null) "This phone did not let me save it." else "Saved as ${file.name} in $place."
                            }
                        },
                        Modifier.fillMaxWidth().testTag("paper_save"), enabled = !isBusy,
                    )
                    Gap(9.dp)
                    ForgedButton("PRINT", GreenGlassForge, { work { print(context, FilePrinter(it), title) } }, Modifier.fillMaxWidth().testTag("paper_print"), enabled = !isBusy)
                    Gap(9.dp)
                    ForgedButton("SEND IT TO AN APP", GreenGlassForge, { work { Catches.share(context, listOf(Catch(it, Catches(context).uriOf(it), "application/pdf"))) } }, Modifier.fillMaxWidth().testTag("paper_share"), enabled = !isBusy)
                }
                Gap(9.dp)
                ForgedButton("CLOSE", RedGlassForge, onClose, Modifier.fillMaxWidth())
            }
            when (sheet) {
                is Sheet.Words -> ForgedCard(Modifier.weight(1f)) { Body(sheet.words.take(1_500)) }
                is Sheet.Pictures -> Note("${sheet.pictures.size} ${if (sheet.pictures.size == 1) "picture" else "pictures"}, one on each page.")
                is Sheet.Page -> if (stop == null) Box(Modifier.weight(1f).fillMaxWidth()) { Browser(sheet.address, { page = it }, { isPageThere = true }) }
            }
        }
    }
}

/** Shows the page the way the printer will see it. Without the user's logins: those stay in their browser. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Browser(address: String, onMade: (WebView) -> Unit, onLoaded: () -> Unit) {
    AndroidView(
        { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true // Many pages are empty without it.
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                // What a page says to itself does not belong into the app's log.
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage?) = true
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) = onLoaded()

                    // Other apps are none of a page's business.
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = request?.url?.scheme !in setOf("http", "https")
                }
                loadUrl(address)
                onMade(this)
            }
        },
        Modifier.fillMaxSize(),
        onRelease = {
            it.clearCache(true)
            forgetPages(it.context)
            it.destroy()
        },
    )
}

/** Cookies and whatever else the pages have left behind. */
internal fun forgetPages(context: Context) {
    try {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
    } catch (_: RuntimeException) {
        // A phone without Android's browser view. Then no page was ever here.
    }
    File(context.cacheDir, "WebView").deleteRecursively()
}

/** Makes the file in the cache. Null if it can't be read. */
internal suspend fun make(context: Context, sheet: Sheet, title: String): File? = withContext(Dispatchers.IO) {
    val file = Catches(context).place(PdfMaker.nameOf(title))
    try {
        val pages = file.outputStream().use { out ->
            when (sheet) {
                is Sheet.Words -> PdfMaker.write(sheet.words, title, out).let { 1 }
                is Sheet.Pictures -> PdfMaker.write(sheet.pictures.asSequence().mapNotNull { picture(context, it) }, out)
                is Sheet.Page -> 0
            }
        }
        file.takeIf { pages > 0 }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

private fun picture(context: Context, uri: Uri) = kotlinx.coroutines.runBlocking { PickedFile.read(context, uri) }.let { (it as? PickedFile.Reading.Done)?.file?.picture() }

private fun print(context: Context, adapter: PrintDocumentAdapter, title: String) {
    context.getSystemService(PrintManager::class.java)?.print(title.ifBlank { "Omni Ninja" }, adapter, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER).build())
}

/** Hands a finished file over to Android's printer. */
private class FilePrinter(private val file: File) : PrintDocumentAdapter() {
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
        if (cancel?.isCanceled == true) return callback.onLayoutCancelled()
        callback.onLayoutFinished(PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
    }

    override fun onWrite(pages: Array<out PageRange>?, target: ParcelFileDescriptor, cancel: CancellationSignal?, callback: WriteResultCallback) = try {
        file.inputStream().use { input -> FileOutputStream(target.fileDescriptor).use { input.copyTo(it) } }
        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
    } catch (e: IOException) {
        callback.onWriteFailed(e.message)
    }
}
