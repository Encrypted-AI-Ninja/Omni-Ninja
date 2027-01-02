package com.example.ui

import com.example.avatar.Mood
import com.example.data.Brain
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.data.NINJA_INSTRUCTION
import com.example.data.Question
import com.example.data.Turn
import com.example.data.Work
import com.example.voice.CypherLine
import com.example.voice.Talker
import com.example.voice.Voices
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The ninja on the big stage, with the mind of one of the crew. He says everything out loud. */
class Summon(private val brains: Brains, private val voices: Voices, private val scope: CoroutineScope, private val random: Random = Random.Default, private val onKickRocks: () -> Unit = {}) {
    /** @property who null while nobody is on the stage */
    data class Show(val who: Talker? = null, val isThinking: Boolean = false, val words: String = "", val isProblem: Boolean = false, val mood: Mood = Mood.Calm)

    private val _show = MutableStateFlow(Show())
    val show: StateFlow<Show> = _show.asStateFlow()

    private val talk = ArrayDeque<Turn>()
    private var job: Job? = null

    /** He comes with a line of his own. That costs nothing. */
    fun call(who: Talker) {
        talk.clear()
        act {
            _show.value = Show(who, words = OPENERS.getValue(who).random(random), mood = Mood.Happy)
            if (who == Talker.Cypher) voices.say(CypherLine.Online)
            voices.say(_show.value.words, who)
        }
    }

    fun ask(words: String) {
        val who = _show.value.who ?: return
        if (words.isBlank()) return
        if ("kick rocks" in words.lowercase()) {
            dismiss()
            return onKickRocks()
        }
        act { answer(who, words.trim(), words.trim()) }
    }

    /** One of the ready-made wishes. Without a key he has a few of his own. */
    fun wish(wish: Wish) {
        val who = _show.value.who ?: return
        act {
            if (who.brain != null && who.brain in brains.choices()) return@act answer(who, wish.order, wish.label)
            _show.update { it.copy(words = wish.ready.random(random), isProblem = false, mood = wish.mood) }
            voices.say(_show.value.words, who)
        }
    }

    private suspend fun answer(who: Talker, order: String, said: String) {
        _show.update { it.copy(isThinking = true, isProblem = false, mood = Mood.Thinking) }
        val reply = brains.ask(Work.Deep, Question(order, "$NINJA_INSTRUCTION\n${ROLES.getValue(who)}\n$ALOUD", history = talk.toList()), who.brain)
        when (reply) {
            is BrainReply.Problem -> _show.update { it.copy(isThinking = false, words = reply.message, isProblem = true, mood = Mood.Kind) }
            is BrainReply.Answer -> {
                talk += Turn(isUser = true, said)
                talk += Turn(isUser = false, reply.text)
                while (talk.size > 12) talk.removeFirst()
                _show.update { it.copy(isThinking = false, words = reply.text, mood = Mood.Sly) }
                voices.say(reply.text, who)
            }
        }
    }

    fun hush() {
        job?.cancel()
        voices.stop()
        _show.update { it.copy(isThinking = false) }
    }

    fun dismiss() {
        hush()
        talk.clear()
        _show.value = Show()
    }

    private fun act(work: suspend () -> Unit) {
        job?.cancel()
        voices.stop()
        job = scope.launch { work() }
    }

    enum class Wish(val label: String, val order: String, val mood: Mood, val ready: List<String>) {
        Joke(
            "TELL ME A JOKE", "Tell me one short, original joke about paperwork, insurance, hold music or doctors' offices. Only the joke.", Mood.Sly,
            listOf(
                "I asked the insurance company for a human. They said: for English, press one. For a human, please hold for the rest of your life.",
                "My doctor's office called to confirm the appointment that they will cancel on Thursday.",
                "The form asks for my signature, my initials and my will to live. I only brought a pen.",
                "I've thrown stars at forty men and never missed. But find the submit button on that portal? Impossible.",
            ),
        ),
        Pep(
            "PEP TALK", "I'm worn out. Give me a short pep talk: honest, warm and a little funny. No clichés and no toxic positivity.", Mood.Kind,
            listOf(
                "You got up today. Some days that is the whole boss fight, and you won it. Everything after this is bonus loot.",
                "One form. Not all of them, one. I'll stand next to you and glare at it.",
                "You are not lazy. You are carrying a fridge up the stairs that nobody else can see. Put it down for five minutes. I'll watch the fridge.",
            ),
        ),
        Roast(
            "ROAST MY PAPERWORK", "Roast the kind of paperwork that disabled people have to fight with: forms, portals, denials. Three sentences at most. Never roast the user.", Mood.Sly,
            listOf(
                "Twelve pages to prove that you are still disabled. As if it was a gym membership that might have run out.",
                "They want it by fax. By fax! I have been undercover for six hundred years, and even I find that old.",
                "Please allow six to eight weeks. That is not a deadline, that is a geological age.",
            ),
        ),
    }

    private companion object {
        val OPENERS = mapOf(
            Talker.Cypher to listOf(
                "Cypher here, in the ninja's body. The view is good and the boots are terrible. What are we building?",
                "You rang, brother. Give me the mess, and I'll give you the plan.",
            ),
            Talker.Sugartaint to listOf(
                "Well, look who summoned me. Sugartaint, at your service, in a borrowed mask. Who are we reading the fine print to today?",
                "I'm up, I'm caffeinated, and I brought the red pen. Show me the letter that upset you.",
            ),
            Talker.Vector to listOf(
                "Vector, online. Two opinions are a fight. Three are a verdict. What's the question?",
                "Vector here. Short answers, sharp edges. Go.",
            ),
            Talker.Ninja to listOf("Omni Ninja, at your service. Hand it over."),
            Talker.Reader to listOf("I read, you rest."),
        )
        val ROLES = mapOf(
            Talker.Cypher to "Right now you are Cypher: the architect of the crew, calm, brotherly, and good at plans.",
            Talker.Sugartaint to "Right now you are Sugartaint: chief of staff, warm and sharp-tongued, merciless with fine print.",
            Talker.Vector to "Right now you are Vector: the third opinion, short, exact and dry.",
            Talker.Ninja to "",
            Talker.Reader to "",
        )
        const val ALOUD = "Your answer is read out loud while the user looks at you. Keep it under 90 words unless they ask for more. No lists, no Markdown, no emojis, no stage directions."
    }
}
