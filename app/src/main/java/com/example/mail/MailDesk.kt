package com.example.mail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.Brain
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.data.PickedFile
import com.example.data.SavedSwitch
import com.example.data.Work
import com.example.grab.TextReader
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The one email that lies in front of the user, and what an AI makes of it. Nothing goes to an AI before the user taps. */
class MailDesk(private val context: Context, private val scope: CoroutineScope, private val brains: Brains) {
    var letter by mutableStateOf<Letter?>(null)
        private set

    /** The picture of the email, if it came as one. */
    var picture by mutableStateOf<Uri?>(null)
        private set

    /** True while the phone looks for words in the picture. */
    var isLooking by mutableStateOf(false)
        private set

    /** Who thinks about it right now. */
    var busy by mutableStateOf<String?>(null)
        private set

    var problem by mutableStateOf<String?>(null)
        private set

    var digest by mutableStateOf<Digest?>(null)
        private set

    /** Everybody who can be asked. */
    var choices by mutableStateOf(emptyList<Brain>())
        private set

    /** Null leaves it to the team. */
    var chosen by mutableStateOf<Brain?>(null)
        private set

    val isEmpty get() = letter == null && picture == null

    /** The phone found nothing to read, so only the picture itself is left. */
    val hasNoWords get() = picture != null && letter == null && !isLooking

    private var work: Job? = null

    /** Reads the picture of an email, here on the phone. */
    fun open(picture: Uri) {
        clear()
        this.picture = picture
        isLooking = true
        work = scope.launch {
            try {
                val image = load(context, picture)
                if (image == null) {
                    this@MailDesk.picture = null
                    problem = UNREADABLE
                    return@launch
                }
                val words = TextReader.of(context).read(image)
                if (words != null && WORD.findAll(words).take(ENOUGH).count() == ENOUGH) {
                    letter = Letter(text = words, clues = cluesIn(words))
                } else {
                    problem = if (words == null) NO_EYES else NO_WORDS
                }
            } finally {
                isLooking = false
            }
        }
    }

    /** Puts an email from Gmail, or words that were read before, on the desk. */
    fun open(letter: Letter) {
        clear()
        this.letter = letter
    }

    /** Looks who can be asked. A key may have come or gone in the meantime. */
    fun lookAround() {
        scope.launch {
            choices = brains.choices()
            if (chosen !in choices) chosen = null
        }
    }

    fun choose(brain: Brain?) {
        chosen = brain
    }

    /** @param withPicture true sends the picture itself and not only its words */
    fun ask(withPicture: Boolean = false) {
        val letter = letter ?: if (withPicture) Letter() else return
        work?.cancel()
        problem = null
        digest = null
        work = scope.launch {
            val file = if (withPicture) file() ?: return@launch else null
            val brain = chosen ?: brains.pick(Work.Deep)
            busy = brain.agent
            try {
                when (val reply = brains.ask(Work.Deep, Digest.question(letter, file), brain)) {
                    is BrainReply.Problem -> problem = reply.message
                    is BrainReply.Answer -> digest = Digest.read(reply.text, brain.agent, letter.clues, isCut = letter.text.length > Letter.LONGEST)
                }
            } finally {
                busy = null
            }
        }
    }

    private suspend fun file(): PickedFile? {
        val picture = picture ?: return null
        if (SavedSwitch.privacy(context).isOn) {
            problem = PRIVACY
            return null
        }
        return when (val reading = PickedFile.read(context, picture)) {
            is PickedFile.Reading.Done -> reading.file
            is PickedFile.Reading.Problem -> null.also { problem = reading.message }
        }
    }

    fun stop() {
        work?.cancel()
        busy = null
    }

    fun toggle(todo: Todo) {
        todo.isDone = !todo.isDone
    }

    fun clear() {
        stop()
        letter = null
        picture = null
        isLooking = false
        digest = null
        problem = null
    }

    companion object {
        internal const val UNREADABLE = "I could not open that picture."
        internal const val NO_WORDS = "I can't find any words in this picture."
        internal const val NO_EYES = "Reading pictures does not work on this phone."
        internal const val PRIVACY = "The privacy switch is on, and it can't hide details inside a picture. Nothing was sent. You can switch it off in the Tactical tab."

        /** So many words make an email. Less is dirt on the picture. */
        private const val ENOUGH = 3
        private val WORD = Regex("\\p{L}{3,}")

        /** In pixels. A long screenshot of a whole email has about ten million. */
        private const val MOST_PIXELS = 16_000_000L

        /** As sharp as it is, because small letters need every pixel. Null if it is no picture. */
        internal suspend fun load(context: Context, picture: Uri): Bitmap? = withContext(Dispatchers.IO) {
            try {
                fun open() = context.contentResolver.openInputStream(picture)
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                open()?.use { BitmapFactory.decodeStream(it, null, size) }
                if (size.outWidth <= 0 || size.outHeight <= 0) return@withContext null
                var smaller = 1
                while (size.outWidth.toLong() * size.outHeight / (smaller * smaller) > MOST_PIXELS) smaller *= 2
                val image = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = smaller }) } ?: return@withContext null
                val turn = open()?.use { PickedFile.turnOf(it) } ?: 0f
                if (turn == 0f) image else Bitmap.createBitmap(image, 0, 0, image.width, image.height, Matrix().apply { postRotate(turn) }, true)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        }
    }
}
