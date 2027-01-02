package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import com.example.avatar.LipSync
import com.example.avatar.LipTrack
import com.example.avatar.Quip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The ninja's one and only voice. Whoever shows him asks it what his mouth does right now. */
class Speaker(private val context: Context, private val ear: LipSync = LipSync(context), private val open: (Sound) -> Player = ::TrackPlayer) {
    /** Lets a sound out of the phone. */
    interface Player {
        /** In milliseconds: what the user hears right now. */
        val position: Double

        fun start()

        fun stop()
    }

    private class Playing(val sound: Sound, val lips: LipTrack, val player: Player)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var job: Job? = null

    /** Somebody else needs the sound of the phone, such as a call. */
    private val others = AudioManager.OnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop() }

    @Volatile
    private var now: Playing? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    /** Null while nothing sounds. May be asked from any thread. */
    fun mouth(): FloatArray? = now?.let { it.lips.at(it.player.position) }

    /** True during a phone call. Whoever is on the other end would hear him too. */
    val isOnCall get() = audio.mode != AudioManager.MODE_NORMAL

    /** Takes the place of what he is saying right now. Returns when he is done. False if he was cut off, or if nobody could hear him. */
    suspend fun play(sound: Sound, lips: LipTrack? = null): Boolean {
        if (sound.samples.isEmpty()) return true
        var isDone = false
        val before = job
        val mine = scope.launch {
            before?.cancelAndJoin()
            val track = lips ?: ear.hear(sound)
            // Whatever gets opened has to be closed again, also if he was told to be quiet in the meantime.
            val player = withContext(NonCancellable) { opened(sound) } ?: return@launch
            if (!isActive) return@launch player.stop()
            @Suppress("DEPRECATION") // The newer way needs Android 8.
            val answer = audio.requestAudioFocus(others, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            // Android says no during a phone call.
            if (answer != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return@launch player.stop()
            now = Playing(sound, track, player)
            _isSpeaking.value = true
            try {
                player.start()
                while (isActive && player.position < sound.length - 5) delay(20)
                delay(60)
                isDone = true
            } catch (e: IllegalStateException) { // Android's sound has just broken down.
                Log.w("Speaker", "No sound", e)
            } finally {
                now = null
                _isSpeaking.value = false
                player.stop()
                @Suppress("DEPRECATION")
                audio.abandonAudioFocus(others)
            }
        }
        job = mine
        try {
            mine.join()
        } finally {
            if (!mine.isCompleted) mine.cancel()
        }
        return isDone
    }

    private suspend fun opened(sound: Sound): Player? = withContext(Dispatchers.IO) {
        try {
            open(sound)
        } catch (e: RuntimeException) { // No free audio track, or a broken one.
            Log.w("Speaker", "No sound", e)
            null
        }
    }

    /** One of the ready-made lines, with its timeline for the mouth. */
    suspend fun load(quip: Quip): Pair<Sound, LipTrack?>? = withContext(Dispatchers.IO) {
        context.resources.openRawResource(quip.sound).use(Sound::ofWav)?.let { it to LipSync.readyMade(context, quip.name) }
    }

    /** His mouth can only follow a WAV file. Of any other kind, the ready-made one is played. */
    suspend fun load(line: CypherLine): Sound? = withContext(Dispatchers.IO) {
        val own = OwnTakes(context).all().filter { it.line == line }.shuffled().firstNotNullOfOrNull { take -> take.file.inputStream().use(Sound::ofWav) }
        own ?: context.resources.openRawResource(line.takes.random().sound).use(Sound::ofWav)
    }

    fun stop() {
        job?.cancel()
    }

    companion object {
        @SuppressLint("StaticFieldLeak") // It only holds the application.
        private var instance: Speaker? = null

        fun of(context: Context): Speaker = instance ?: Speaker(context.applicationContext).also { instance = it }

        /** For tests, in which nobody can hear anything. */
        internal fun of(context: Context, open: (Sound) -> Player): Speaker = Speaker(context.applicationContext, open = open).also { instance = it }

        internal fun forget() {
            instance = null
        }
    }
}

/** Plays through Android's mixer, as speech and not as a ringtone or a notification. */
private class TrackPlayer(private val sound: Sound) : Speaker.Player {
    private val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sound.rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes((sound.samples.size * 2).coerceAtLeast(AudioTrack.getMinBufferSize(sound.rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)))
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()
        .apply { write(sound.samples, 0, sound.samples.size) }
    private var startedAt = 0L

    /** If the phone's sound hangs, the clock goes on, or else the ninja would stand there with an open mouth forever. */
    override val position: Double
        get() {
            val heard = track.playbackHeadPosition * 1000.0 / sound.rate
            val passed = (System.nanoTime() - startedAt) / 1e6
            return if (passed > sound.length + 1_500) passed else heard
        }

    override fun start() {
        startedAt = System.nanoTime()
        track.play()
    }

    override fun stop() = track.release()
}
