package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import androidx.annotation.RawRes
import com.example.R
import com.example.data.Quiet
import com.example.ime.SavedKeyboardSettings

/** The user's own recordings for the keyboard and for the ninja. @property length in milliseconds */
enum class CypherLine(@param:RawRes val sound: Int, val words: String, val length: Long) {
    Online(R.raw.cypher_online, "Cypher online.", 1_080),
    Active(R.raw.cypher_standard_activation, "Standard activation.", 1_260),
    Recording(R.raw.cypher_recording_active, "Recording active, Josh.", 2_100),
}

/**
 * Plays [CypherLine]s for the keyboard. They come at once, and music goes on under them. The ninja himself speaks them with
 * [Voices.say], because his mouth has to move.
 */
class CypherLines(private val context: Context) {
    private val settings = SavedKeyboardSettings(context)
    private val quiet = Quiet(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var pool: SoundPool? = null
    private var sounds = emptyMap<CypherLine, Int>()
    private val loaded = mutableSetOf<Int>()

    /** What was asked for before it was loaded, and how loud. */
    private var waiting: Pair<Int, Float>? = null

    /** Nobody else should have to hear it: not on a call, not with a silent phone, and not in a recording. */
    private val mayBeHeard get() = settings.now.voiceLines && !quiet.isOn && audio.mode == AudioManager.MODE_NORMAL && audio.ringerMode == AudioManager.RINGER_MODE_NORMAL

    /** Loads them, so that the first one comes at once, too. */
    fun getReady() {
        if (pool != null || !settings.now.voiceLines) return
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
            sounds = CypherLine.entries.associateWith { new.load(context, it.sound, 1) }
        }
    }

    /** Returns how long it takes, in milliseconds. Zero if nothing is said. */
    fun say(line: CypherLine): Long {
        if (!mayBeHeard) return 0
        getReady()
        val sound = sounds[line] ?: return 0
        // The voice has to stand out from the clicks of the keys.
        val volume = (settings.now.volume / 100f * 1.4f).coerceAtMost(1f)
        if (sound in loaded) pool?.play(sound, volume, volume, 2, 0, 1f) else waiting = sound to volume
        return line.length
    }

    fun close() {
        pool?.release()
        pool = null
        sounds = emptyMap()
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
            instance = null
        }
    }
}
