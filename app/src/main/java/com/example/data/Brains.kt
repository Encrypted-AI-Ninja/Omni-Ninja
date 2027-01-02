package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.first

/**
 * Kinds of work for an AI.
 *
 * @property isQuick the user waits for it with a finger over the keyboard
 * @property needsSoul the AI should know who it works for
 */
enum class Work(val isQuick: Boolean, val needsSoul: Boolean) {
    /** Repairs a text that is already there. */
    Cleanup(isQuick = true, needsSoul = false),

    /** Writes what the user asks for in the keyboard. */
    Writing(isQuick = true, needsSoul = true),

    /** Chat, documents and calls. */
    Deep(isQuick = false, needsSoul = true),

    /** Checks what another brain said. */
    SecondOpinion(isQuick = false, needsSoul = true),

    /** Checks a repaired text. */
    CleanupCheck(isQuick = false, needsSoul = false),
}

/** The AIs as a team. Everything that leaves for the cloud goes through here. */
class Brains(
    context: Context,
    private val gemini: CloudBrain = Gemini(context),
    private val claude: CloudBrain = Claude(context),
    private val openAi: CloudBrain = Vector(context),
    private val custom: SlotFourBrain = SlotFourBrain(context),
) {
    private val pathways = Pathways(context)
    private val privacy = SavedSwitch.privacy(context)
    private val soul = Soul(context)
    private val keys = Brain.entries.associateWith { BrainKey(context, it) }
    private val slotFour = SavedSlotFour(context)

    /** How slot 4 reaches the AI on the phone itself. The keyboard has to step aside for it. */
    var askPhone: suspend (Question) -> BrainReply by custom::askPhone

    /** Who does this work. In the tag-team, a brain without a key leaves its work to the next one. */
    suspend fun pick(work: Work): Brain =
        pathways.team.only ?: (if (work.isQuick) QUICK else DEEP).firstOrNull { isReady(it) } ?: Brain.Gemini

    /** Everybody the user may pick by hand right now. */
    suspend fun choices(): List<Brain> = pathways.team.only?.let(::listOf) ?: Brain.entries.filter { isReady(it) }

    /** Who can check what these brains have said. Null if there is nobody else. */
    suspend fun nextChecker(after: Collection<Brain>): Brain? =
        if (pathways.team != Team.TagTeam) null else CHECKERS.firstOrNull { it !in after && isReady(it) }

    private suspend fun isReady(brain: Brain) =
        if (brain == Brain.Custom) slotFour.get() != null else keys.getValue(brain).isSaved.first()

    /** @param by who should answer, if it matters */
    suspend fun ask(work: Work, question: Question, by: Brain? = null): BrainReply {
        val brain = by ?: pick(work)
        if (brain == Brain.Custom && slotFour.get()?.isPhone == true) {
            // Nothing leaves the phone, so there is nobody to hide anything from and no switch to ask.
            val memory = if (work.needsSoul) soul.get()?.let { "\n\n$ABOUT_THE_USER\n$it" }.orEmpty() else ""
            return custom.ask(question.copy(instruction = question.instruction + memory))
        }
        return inCloud { askCloud(brain, work, question) }
    }

    private suspend fun askCloud(brain: Brain, work: Work, question: Question): BrainReply {
        val scrubber = if (privacy.isOn) Scrubber() else null
        fun hide(text: String) = scrubber?.hide(text) ?: text
        // The memory comes first, so that its details have the same names in every question.
        val memory = if (work.needsSoul) soul.get()?.let { "\n\n$ABOUT_THE_USER\n${hide(it)}" }.orEmpty() else ""
        val safe = question.copy(
            text = hide(question.text),
            instruction = question.instruction + memory,
            context = hide(question.context),
            history = question.history.map { it.copy(text = hide(it.text)) },
            isQuick = work.isQuick,
        )
        val reply = brain(brain).ask(
            if (scrubber?.hasHidden == true) safe.copy(context = "${safe.context}\n\n${Scrubber.RULE}".trim()) else safe,
        )
        return if (scrubber != null && reply is BrainReply.Answer) BrainReply.Answer(scrubber.restore(reply.text)) else reply
    }

    /** Finds out whether the key works. Sends no text and costs nothing. */
    suspend fun checkKey(brain: Brain): BrainReply =
        if (brain == Brain.Custom && slotFour.get()?.isPhone == true) custom.checkKey() else inCloud { brain(brain).checkKey() }

    private fun brain(brain: Brain) = when (brain) {
        Brain.Gemini -> gemini
        Brain.Claude -> claude
        Brain.OpenAi -> openAi
        Brain.Custom -> custom
    }

    private suspend fun inCloud(send: suspend () -> BrainReply): BrainReply {
        val stop = pathways.cloudStop
        if (stop != null) return BrainReply.Problem("${stop.reason}, so nothing was sent. You can change that in the Tactical tab.")
        return pathways.whileCloudIsOpen(send)
            ?: BrainReply.Problem("${(pathways.cloudStop ?: CloudStop.SwitchedOff).reason}, so I stopped waiting. Your words may already have reached the AI.")
    }

    private companion object {
        const val ABOUT_THE_USER = "What the user wants you to know and remember about them:"

        /** Google's free plan first. */
        val QUICK = listOf(Brain.Gemini, Brain.OpenAi, Brain.Claude, Brain.Custom)
        val DEEP = listOf(Brain.Claude, Brain.Gemini, Brain.OpenAi, Brain.Custom)
        val CHECKERS = listOf(Brain.Claude, Brain.OpenAi, Brain.Gemini, Brain.Custom)
    }
}
