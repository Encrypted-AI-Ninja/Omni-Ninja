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

    /** Checks what the other brain said. */
    SecondOpinion(isQuick = false, needsSoul = true),
}

/** The AIs in the cloud as a team. Everything that leaves for the cloud goes through here. */
class Brains(
    context: Context,
    private val gemini: CloudBrain = Gemini(context),
    private val claude: CloudBrain = Claude(context),
) {
    private val pathways = Pathways(context)
    private val privacy = SavedSwitch.privacy(context)
    private val soul = Soul(context)
    private val keys = Brain.entries.associateWith { BrainKey(context, it) }

    /** Who does this work. In the tag-team, a brain without a key leaves its work to the other one. */
    suspend fun pick(work: Work): Brain = when (pathways.team) {
        Team.GeminiOnly -> Brain.Gemini
        Team.ClaudeOnly -> Brain.Claude
        Team.TagTeam -> when {
            !hasKey(Brain.Claude) -> Brain.Gemini
            work.isQuick && hasKey(Brain.Gemini) -> Brain.Gemini
            else -> Brain.Claude
        }
    }

    /** Who can check what this brain said. Null if there is nobody else. */
    suspend fun otherThan(brain: Brain): Brain? =
        Brain.entries.single { it != brain }.takeIf { pathways.team == Team.TagTeam && hasKey(it) }

    private suspend fun hasKey(brain: Brain) = keys.getValue(brain).isSaved.first()

    /** @param by who should answer, if it matters */
    suspend fun ask(work: Work, question: Question, by: Brain? = null): BrainReply = inCloud {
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
        val reply = brain(by ?: pick(work)).ask(
            if (scrubber?.hasHidden == true) safe.copy(context = "${safe.context}\n\n${Scrubber.RULE}".trim()) else safe,
        )
        if (scrubber != null && reply is BrainReply.Answer) BrainReply.Answer(scrubber.restore(reply.text)) else reply
    }

    /** Finds out whether the key works. Sends no text and costs nothing. */
    suspend fun checkKey(brain: Brain): BrainReply = inCloud { brain(brain).checkKey() }

    private fun brain(brain: Brain) = when (brain) {
        Brain.Gemini -> gemini
        Brain.Claude -> claude
    }

    private suspend fun inCloud(send: suspend () -> BrainReply): BrainReply {
        val stop = pathways.cloudStop
        if (stop != null) return BrainReply.Problem("${stop.reason}, so nothing was sent. You can change that in the Tactical tab.")
        return pathways.whileCloudIsOpen(send)
            ?: BrainReply.Problem("${(pathways.cloudStop ?: CloudStop.SwitchedOff).reason}, so I stopped waiting. Your words may already have reached the AI.")
    }

    private companion object {
        const val ABOUT_THE_USER = "What the user wants you to know and remember about them:"
    }
}
