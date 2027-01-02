package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.SoundPool
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.RawRes
import com.example.R
import com.example.data.Quiet
import com.example.data.Saved
import com.example.ime.SavedKeyboardSettings
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One of the user's recordings that come with the app. @property length in milliseconds */
class ReadyTake(@param:RawRes val sound: Int, val length: Long)

/**
 * The moments at which Cypher says something.
 *
 * @property words what the ninja's mouth says, for people who would rather read it
 * @property takes the user's recordings that come with the app. Of several, chance picks one
 */
enum class CypherLine(val title: String, val moment: String, val words: String, vararg val takes: ReadyTake) {
    Online("Cypher online", "When you open the app or AI, and when the board or the ninja comes up.", "Cypher online.", ReadyTake(R.raw.cypher_online, 1_100)),
    Active("Standard activation", "When you open texts, calls or mail, when X-Ray locks and when an answer is sent.", "Standard activation.", ReadyTake(R.raw.cypher_standard_activation, 1_409)),
    Recording(
        "Recording", "Right before the red recorder starts.", "Recording.",
        ReadyTake(R.raw.cypher_recording_active, 1_420), ReadyTake(R.raw.cypher_recording_live, 890), ReadyTake(R.raw.cypher_logging_audio, 1_040),
    ),
    Speaker("Speakerphone", "When you switch the loudspeaker of a call. The other side can hear it.", "Speakerphone intercept.", ReadyTake(R.raw.cypher_speakerphone, 1_420), ReadyTake(R.raw.cypher_speaker_engaged, 1_760)),
    Spam("Spam", "When a call or a text looks like spam, and when you turn such a call down.", "Spam call. Target intercept.", ReadyTake(R.raw.cypher_spam, 2_040)),
    Stranger("Jerry Springer reject", "When somebody texts who is not in your contacts, and when you take a spam call.", "Let's see what this Jerry Springer reject has to say.", ReadyTake(R.raw.cypher_springer, 3_073)),
}

/** A recording that the user has picked for one of the moments. */
class OwnTake(val file: File) {
    val line: CypherLine? get() = CypherLine.entries.find { file.name.startsWith("${it.name}_") }

    /** In milliseconds. */
    val length: Long get() = file.name.split('_').getOrNull(2)?.toLongOrNull() ?: 0
    val name: String get() = file.nameWithoutExtension.split('_', limit = 4).getOrElse(3) { "" }
}

/** The recordings that the user has put in the place of the ready-made ones. They are copied into the app. */
class OwnTakes(private val context: Context) {
    private val folder = folder(context)
    private val count = Saved.number(context, "cypher_takes", 0)

    /** Changes whenever one comes or goes. */
    val changes get() = count.changes

    fun all(): List<OwnTake> = folder.listFiles().orEmpty().sortedBy { it.name.substringAfter('_') }.map(::OwnTake).filter { it.line != null }

    /** Takes one more recording for this moment. Returns what the user should know about it, or null. */
    suspend fun add(line: CypherLine, source: Uri, now: Long = System.currentTimeMillis()): String? = withContext(Dispatchers.IO) {
        val draft = File(folder.parentFile, "cypher_draft")
        try {
            val title = context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: source.lastPathSegment.orEmpty()
            val bytes = context.contentResolver.openInputStream(source)?.use { it.readAtMost(BIGGEST + 1) } ?: return@withContext UNREADABLE
            if (bytes.size > BIGGEST) return@withContext TOO_LONG
            // Two files with different names and the same words in them are the easiest thing to overlook.
            val twin = all().find { it.file.readBytes().contentEquals(bytes) }
            draft.writeBytes(bytes)
            val length = lengthOf(draft) ?: return@withContext UNREADABLE
            if (length > LONGEST) return@withContext TOO_LONG
            folder.mkdirs()
            val name = title.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} -]+"), " ").trim().take(40).ifEmpty { "Recording" }
            val kind = title.substringAfterLast('.', "wav").filter { it.isLetterOrDigit() }.take(5)
            if (!draft.renameTo(File(folder, "${line.name}_${now}_${length}_$name.$kind"))) return@withContext UNREADABLE
            count.value++
            twin?.let { "Taken. But it is the very same recording as \"${it.name}\" at ${it.line?.title}, only with another name." }
        } catch (_: IOException) {
            UNREADABLE
        } catch (_: SecurityException) {
            UNREADABLE
        } finally {
            draft.delete()
        }
    }

    /** The ready-made one comes back. */
    suspend fun clear(line: CypherLine) = withContext(Dispatchers.IO) {
        all().filter { it.line == line }.forEach { it.file.delete() }
        count.value++
    }

    private fun lengthOf(file: File): Long? {
        file.inputStream().use(Sound::ofWav)?.let { return it.length }
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(file.path)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)?.let { reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() }?.takeIf { it > 0 }
        } catch (_: RuntimeException) { // No sound at all.
            null
        } finally {
            reader.release()
        }
    }

    companion object {
        private const val BIGGEST = 1_500_000

        /** In milliseconds. Android keeps short sounds ready only up to about this length. */
        const val LONGEST = 5_500L
        const val UNREADABLE = "This phone can't play that file."
        const val TOO_LONG = "That is too long. A line may take five seconds."

        fun folder(context: Context) = File(context.filesDir, "cypher_takes")
    }
}

private fun java.io.InputStream.readAtMost(most: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val piece = ByteArray(16 * 1024)
    while (out.size() < most) {
        val got = read(piece, 0, minOf(piece.size, most - out.size()))
        if (got < 0) break
        out.write(piece, 0, got)
    }
    return out.toByteArray()
}

/**
 * Plays [CypherLine]s for the keyboard. They come at once, and music goes on under them. The ninja himself speaks them with
 * [Voices.say], because his mouth has to move.
 */
class CypherLines(private val context: Context) {
    private val settings = SavedKeyboardSettings(context)
    private val quiet = Quiet(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val own = OwnTakes(context)
    private var pool: SoundPool? = null

    private class Take(val sound: Int, val length: Long)

    private var takes = emptyMap<CypherLine, List<Take>>()

    /** Which recordings are in the pool. */
    private var stock = ""
    private val loaded = CopyOnWriteArraySet<Int>()

    /** What was asked for before it was loaded, and how loud. */
    private var waiting: Pair<Int, Float>? = null

    /** Nobody else should have to hear it: not with a silent phone, not in a recording, and on a call only what belongs to the call. */
    private fun mayBeHeard(line: CypherLine): Boolean {
        val isRightTime = when (audio.mode) {
            AudioManager.MODE_NORMAL -> true
            AudioManager.MODE_RINGTONE -> line == CypherLine.Spam || line == CypherLine.Stranger
            else -> line == CypherLine.Speaker
        }
        return isRightTime && settings.now.voiceLines && !quiet.isOn && audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    /** Loads them, so that the first one comes at once, too. */
    fun getReady() {
        if (!settings.now.voiceLines) return
        val mine = own.all().groupBy { it.line!! }
        val now = mine.values.flatten().joinToString { it.file.name }
        if (pool != null && now == stock) return
        close()
        stock = now
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attributes).build().also { new ->
            new.setOnLoadCompleteListener { from, sound, status ->
                if (status != 0) return@setOnLoadCompleteListener
                loaded += sound
                waiting?.takeIf { it.first == sound }?.let { (_, volume) ->
                    from.play(sound, volume, volume, 2, 0, 1f)
                    waiting = null
                }
            }
            takes = CypherLine.entries.associateWith { line ->
                mine[line]?.map { Take(new.load(it.file.path, 1), it.length) } ?: line.takes.map { Take(new.load(context, it.sound, 1), it.length) }
            }
        }
    }

    /** Returns how long it takes, in milliseconds. Zero if nothing is said. Of several recordings, chance picks one. */
    fun say(line: CypherLine): Long = if (mayBeHeard(line)) play(line) else 0

    /** In the settings, where the user wants to hear it right now. */
    fun tryOut(line: CypherLine): Long = if (mayBeHeard(CypherLine.Online)) play(line) else 0

    private fun play(line: CypherLine): Long {
        getReady()
        val take = takes[line]?.randomOrNull() ?: return 0
        // The voice has to stand out from the clicks of the keys.
        val volume = (settings.now.volume / 100f * 1.4f).coerceAtMost(1f)
        if (take.sound in loaded) pool?.play(take.sound, volume, volume, 2, 0, 1f) else waiting = take.sound to volume
        return take.length
    }

    fun close() {
        pool?.release()
        pool = null
        takes = emptyMap()
        loaded.clear()
        waiting = null
    }

    companion object {
        @SuppressLint("StaticFieldLeak") // It only holds the application.
        private var instance: CypherLines? = null

        /** The same for the keyboard and for the switches in the app. */
        fun of(context: Context): CypherLines = instance ?: CypherLines(context.applicationContext).also { instance = it }

        /** For tests: each has an application of its own. */
        internal fun forget() {
            instance?.close()
            instance = null
        }
    }
}
