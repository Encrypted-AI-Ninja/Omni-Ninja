package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import com.example.avatar.MaskLight
import com.example.data.Brain
import com.example.data.Pathways
import com.example.data.Saved
import com.example.data.SavedSwitch
import com.example.data.Scrubber
import com.example.ime.SavedKeyboardSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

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

/** What one of them says in a conversation. */
data class Line(val by: Talker, val words: String)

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

    /** True during a phone call. Nothing is said then. */
    val isOnCall get() = speaker.isOnCall

    /** True from the first word to the last, also in the short silence between two sentences. */
    val isBusy get() = turn != null

    /**
     * Returns when everything is said, or when somebody else has taken the word. False if there was no voice, or if it gave up before the end.
     *
     * @param staysHere true if the words must not leave the phone, whatever voice the user has chosen
     */
    suspend fun say(words: String, by: Talker = Talker.Ninja, staysHere: Boolean = false): Boolean = say(listOf(Line(by, words)), staysHere)

    /** A whole conversation. @param onLine is told which line begins */
    suspend fun say(lines: List<Line>, staysHere: Boolean = false, onLine: (Int) -> Unit = {}): Boolean = withWord { isMine ->
        // A long text takes a moment.
        val parts = if (lines.sumOf { it.words.length } < 2_000) partsOf(lines) else withContext(Dispatchers.Default) { partsOf(lines) }
        // One private detail keeps the whole text here. Piece by piece, a number would be torn from the word that gives it away.
        val isPrivate = privacy.isOn && withContext(Dispatchers.Default) { Scrubber.isSensitive(lines.joinToString("\n") { it.words }) }
        val call = Call(isGoogleOut = staysHere || isPrivate)
        // The next part is made while this one plays, so that there is no gap.
        var next = parts.firstOrNull()?.let { async { sound(it, call) } }
        for ((i, part) in parts.withIndex()) {
            val sound = next?.await()
            if (!isMine()) break
            if (sound == null) return@withWord false
            next = parts.getOrNull(i + 1)?.let { async { sound(it, call) } }
            if (part.line != parts.getOrNull(i - 1)?.line) onLine(part.line)
            _line.value = part.words
            if (!speaker.play(sound) || !isMine()) break
        }
        next?.cancel()
        parts.isNotEmpty()
    }

    /** A piece that is made and played in one go. @property line where it comes from */
    private class Part(val line: Int, val by: Talker, val words: String)

    private fun partsOf(lines: List<Line>) = lines.flatMapIndexed { i, line -> split(line.words).map { Part(i, line.by, it) } }

    /** A ready-made line of the ninja. */
    suspend fun say(quip: com.example.avatar.Quip): Unit = withWord { isMine ->
        val (sound, lips) = speaker.load(quip) ?: return@withWord
        // He may have been told to be quiet in the meantime.
        if (!isMine()) return@withWord
        _line.value = quip.words
        speaker.play(sound, lips)
    }

    /** A line that the user has recorded. The mouth follows the sound itself. */
    suspend fun say(line: CypherLine): Unit = withWord { isMine ->
        if (!SavedKeyboardSettings(context).now.voiceLines) return@withWord
        val sound = speaker.load(line) ?: return@withWord
        if (!isMine()) return@withWord
        _line.value = line.words
        speaker.play(sound)
    }

    /** Has the word until the work is done, or until somebody else takes it. */
    private suspend fun <T> withWord(work: suspend CoroutineScope.(isMine: () -> Boolean) -> T): T {
        val mine = Any().also { turn = it }
        try {
            return coroutineScope { work { turn === mine } }
        } finally {
            if (turn === mine) {
                turn = null
                _line.value = null
            }
        }
    }

    fun stop() {
        turn = null
        _line.value = null
        speaker.stop()
    }

    private var turn: Any? = null

    /** Once Google has said no, the phone reads the rest of the text. Or else the voice would change back and forth. */
    private class Call(@Volatile var isGoogleOut: Boolean)

    private suspend fun sound(part: Part, call: Call): Sound? {
        val (words, by) = part.words to part.by
        // Private details are hidden from Google by not asking it at all. A voice can't read a placeholder.
        if (source.value == VoiceSource.Gemini && !call.isGoogleOut) {
            pathways.whileCloudIsOpen { cloud.read(words, profile(context, by).value, by.style) ?: NOTHING }?.takeIf { it !== NOTHING }?.let { return it }
            call.isGoogleOut = true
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
