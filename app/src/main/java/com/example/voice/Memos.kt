package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import com.example.data.Quiet
import com.example.data.SecretList
import com.example.data.VaultFiles
import java.io.IOException
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * Something the user has recorded.
 *
 * @property time when it began
 * @property length in milliseconds
 */
data class Memo(val id: String, val name: String, val time: Long, val length: Long, private val key: String) {
    internal val secret: ByteArray get() = Base64.decode(key, Base64.NO_WRAP)

    fun toJson(): String = JSONObject().put("id", id).put("name", name).put("time", time).put("length", length).put("key", key).toString()

    companion object {
        fun of(json: String): Memo? = try {
            JSONObject(json).run { Memo(getString("id"), getString("name"), getLong("time"), getLong("length"), getString("key")) }
        } catch (_: JSONException) {
            null
        }
    }
}

/** The user's voice memos: uncompressed sound, 24,000 values a second, encrypted. Their keys and their names lie in the vault. */
class Memos(private val context: Context) {
    private val saved = SecretList(context, "memos")
    private val files = VaultFiles(context)

    /** Newest first. */
    val all: Flow<List<Memo>> = saved.all.map { list -> list.mapNotNull(Memo::of) }

    suspend fun add(memo: Memo) = saved.change { listOf(memo.toJson()) + it }

    suspend fun rename(memo: Memo, name: String) = saved.change { list -> list.map { if (Memo.of(it)?.id == memo.id) memo.copy(name = name).toJson() else it } }

    suspend fun delete(memo: Memo) {
        saved.change { list -> list.filterNot { Memo.of(it)?.id == memo.id } }
        withContext(Dispatchers.IO) { files.delete(memo.id) }
    }

    /** As an ordinary WAV file, for which the user has to ask. */
    suspend fun export(memo: Memo, out: OutputStream) = withContext(Dispatchers.IO) {
        var size = 0
        files.read(memo.id, memo.secret) { size += it.size }
        out.write(Sound.wavHeader(size, RATE))
        files.read(memo.id, memo.secret) { out.write(it) }
    }

    /** Plays a memo piece by piece, so that an hour of it needs no more memory than a minute. Returns at its end. */
    suspend fun play(memo: Memo) = withContext(Dispatchers.IO) {
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE / 2))
            .build()
        val job = currentCoroutineContext()
        try {
            track.play()
            files.read(memo.id, memo.secret) { piece ->
                for (at in piece.indices step STEP) {
                    job.ensureActive()
                    track.write(piece, at, minOf(STEP, piece.size - at))
                }
            }
            track.stop()
        } finally {
            track.release()
        }
    }

    companion object {
        const val RATE = 24_000
        private const val STEP = 4_096
    }
}

/**
 * The red button. It records as long as the keyboard is open and shows that it does, with a red light and the time. Closing the
 * keyboard ends the memo: nothing is ever recorded behind the user's back.
 */
class MemoRecorder(private val context: Context, private val scope: CoroutineScope, private val now: () -> Long = System::currentTimeMillis) {
    private val memos = Memos(context)
    private val files = VaultFiles(context)
    private var job: Job? = null
    private val _length = MutableStateFlow<Long?>(null)

    /** In milliseconds. Null while nothing is recorded. */
    val length: StateFlow<Long?> = _length.asStateFlow()

    val isOn get() = job?.isActive == true

    fun mayListen() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Call it only after the user has allowed the microphone. Returns false if somebody else uses it. */
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (isOn || !mayListen()) return false
        val size = maxOf(AudioRecord.getMinBufferSize(Memos.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), Memos.RATE / 2)
        val microphone = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, Memos.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (microphone.state != AudioRecord.STATE_INITIALIZED) {
            microphone.release()
            return false
        }
        _length.value = 0
        Quiet.isListening.value = true
        job = scope.launch(Dispatchers.IO) { record(microphone) }
        return true
    }

    private suspend fun record(microphone: AudioRecord) {
        val begin = now()
        val id = "memo-$begin"
        val key = files.newKey()
        var count = 0L
        try {
            files.Writer(id, key).use { file ->
                microphone.startRecording()
                val piece = ByteArray(4_096)
                while (currentCoroutineContext().isActive && count < MOST) {
                    val got = microphone.read(piece, 0, piece.size)
                    if (got < 0) break
                    file.write(piece, got)
                    count += got
                    _length.value = count / 2 * 1_000 / Memos.RATE
                }
            }
        } catch (_: IOException) {
            // No room left. What was written before stays.
        } finally {
            microphone.release()
            Quiet.isListening.value = false
            _length.value = null
            withContext(NonCancellable) {
                if (count > 0) memos.add(Memo(id, name(begin), begin, count / 2 * 1_000 / Memos.RATE, Base64.encodeToString(key, Base64.NO_WRAP))) else files.delete(id)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private companion object {
        /** In bytes: two hours. */
        const val MOST = 2L * Memos.RATE * 7_200

        fun name(time: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))
    }
}
