package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import com.example.avatar.MaskLight
import com.example.data.Brain
import com.example.data.Pathways
import com.example.data.Saved
import com.example.data.SavedSwitch
import com.example.data.Scrubber
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where voices come from. */
enum class VoiceSource(val label: String) { Phone("PHONE"), Gemini("GOOGLE'S NEURAL") }

/** Somebody who speaks out of the ninja's mouth. The mask lights up in a color of their own. */
enum class Talker(val title: String, val voice: String, val tone: Tone, val style: String, val brain: Brain?, val light: MaskLight = MaskLight.Green) {
    Ninja("The ninja", "Fenrir", Tone(0.82f, 1.05f), "playful and cheeky, like a stand-up comic", null),
    Cypher("Cypher", "Charon", Tone(0.78f, 0.98f), "calm, deep and sure of himself", Brain.Gemini, MaskLight.Cyan),
    Sugartaint("Sugartaint", "Laomedeia", Tone(1.18f, 1.06f), "warm, quick-witted and a little sassy", Brain.Claude, MaskLight.Gold),
    Vector("Vector", "Iapetus", Tone(0.95f, 1.10f), "crisp and energetic", Brain.OpenAi),
    Reader("Read aloud", "Achird", Tone(), "friendly and clear, at an easy pace", null),
    ;

    companion object {
        fun of(brain: Brain?) = entries.find { it.brain != null && it.brain == brain } ?: Ninja
    }
}

/** Says things out loud, with the voice that the user has chosen for each [Talker], and moves the ninja's mouth along. */
class Voices(
    private val context: Context,
    private val speaker: Speaker = Speaker.of(context),
    private val phone: Voice = PhoneVoice(context),
    private val cloud: GeminiVoice = GeminiVoice(context),
) {
    private val pathways = Pathways(context)
    private val privacy = SavedSwitch.privacy(context)
    val source = source(context)

    private val _line = MutableStateFlow<String?>(null)

    /** What is being said right now, for people who would rather read it. */
    val line: StateFlow<String?> = _line.asStateFlow()

    /** Returns when everything is said, or when somebody else has taken the word. False if there was no voice. */
    suspend fun say(words: String, by: Talker = Talker.Ninja): Boolean = coroutineScope {
        val parts = split(words)
        if (parts.isEmpty()) return@coroutineScope false
        val mine = Any().also { turn = it }
        var hasSpoken = false
        // The next part is made while this one plays, so that there is no gap.
        var next = async { sound(parts[0], by) }
        try {
            for ((i, part) in parts.withIndex()) {
                val sound = next.await()
                if (i < parts.lastIndex) next = async { sound(parts[i + 1], by) }
                if (sound == null) break
                if (turn !== mine) break
                _line.value = part
                hasSpoken = true
                speaker.play(sound)
                if (turn !== mine) break
            }
        } finally {
            next.cancel()
            if (turn === mine) _line.value = null
        }
        hasSpoken
    }

    /** A ready-made line of the ninja. */
    suspend fun say(quip: com.example.avatar.Quip) {
        val mine = Any().also { turn = it }
        val (sound, lips) = speaker.load(quip) ?: return
        // He may have been told to be quiet in the meantime.
        if (turn !== mine) return
        _line.value = quip.words
        speaker.play(sound, lips)
        if (turn === mine) _line.value = null
    }

    fun stop() {
        turn = null
        _line.value = null
        speaker.stop()
    }

    private var turn: Any? = null

    private suspend fun sound(words: String, by: Talker): Sound? {
        // Private details are hidden from Google by not asking it at all. A voice can't read a placeholder.
        val isTooPrivate = privacy.isOn && Scrubber.isSensitive(words)
        if (source.value == VoiceSource.Gemini && !isTooPrivate) {
            pathways.whileCloudIsOpen { cloud.read(words, profile(context, by).value, by.style) ?: NOTHING }?.takeIf { it !== NOTHING }?.let { return it }
        }
        return phone.read(words, by.tone)
    }

    companion object {
        private val NOTHING = Sound(ShortArray(0), 1)

        @SuppressLint("StaticFieldLeak") // It only holds the application.
        private var instance: Voices? = null

        fun of(context: Context): Voices = instance ?: Voices(context.applicationContext).also { instance = it }

        /** For tests, in which nobody can hear anything. */
        internal fun use(voices: Voices?) {
            instance = voices
        }

        /** The phone's own voice at first: it is free, and nothing leaves the phone. */
        fun source(context: Context) = Saved.choice(context, "voice_source", VoiceSource.Phone)

        /** Which of Google's voices a talker has. Also takes the number of a voice that the user has made. */
        fun profile(context: Context, talker: Talker) = Saved.text(context, "voice_of_${talker.name}", talker.voice)

        /** Whole sentences, up to a length that is quick to make. Emojis and Markdown are not read out. */
        fun split(text: String): List<String> {
            val clean = text.replace(NOISE, " ").replace(Regex("[ \\t]+"), " ").trim()
            val parts = mutableListOf<String>()
            for (sentence in clean.split(Regex("(?<=[.!?…:;])\\s+|\\n+")).map { it.trim() }.filter { part -> part.any { it.isLetterOrDigit() } }) {
                for (piece in cut(sentence)) {
                    val last = parts.lastOrNull()
                    // The first one is short, so that he starts at once.
                    if (last != null && last.length + piece.length < (if (parts.size == 1) 60 else LONGEST)) parts[parts.lastIndex] = "$last $piece" else parts += piece
                }
            }
            return parts
        }

        private fun cut(sentence: String): List<String> {
            if (sentence.length <= LONGEST) return listOf(sentence)
            val at = sentence.lastIndexOf(' ', LONGEST).takeIf { it > 0 } ?: LONGEST
            return listOf(sentence.take(at)) + cut(sentence.drop(at).trim())
        }

        /** In letters. */
        private const val LONGEST = 280
        private val NOISE = Regex("[*_#`>|~]+|https?://\\S+|[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}]")
    }
}
