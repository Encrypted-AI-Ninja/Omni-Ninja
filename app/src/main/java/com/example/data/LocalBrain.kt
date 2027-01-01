package com.example.data

import android.content.Context
import android.graphics.Bitmap
import com.example.data.LocalModel.Status
import com.example.data.LocalModel.Trouble
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The AI on the phone itself, pathway C. It needs no network, costs nothing, and what it is asked never leaves the phone.
 * Only some newer phones have one.
 *
 * @param inFront does the work while a screen of this app is in front of all others. Returns null if the user leaves that screen.
 */
class LocalBrain(
    private val phone: Context,
    private val model: LocalModel? = LocalModel.ofThisPhone(phone),
    private val inFront: suspend (suspend () -> BrainReply) -> BrainReply? = { it() },
) {
    sealed interface State {
        data object Looking : State

        /** This phone has none. */
        data object Missing : State

        /** @property problem why the last try failed, or null */
        data class CanDownload(val problem: String?) : State

        /** @property share how much of it has arrived, or null if nobody knows */
        data class Downloading(val share: Float?) : State

        data object Ready : State

        /** It is there, but does not answer right now. */
        data object Silent : State
    }

    private val isSwitchedOn = Pathways(phone).local
    private val now = MutableStateFlow<State>(State.Looking)
    val state: StateFlow<State> = now.asStateFlow()

    /** Asks the phone what it has. Needs no network. */
    suspend fun look() {
        now.value = when (model?.status() ?: Status.Missing) {
            Status.Missing -> State.Missing
            Status.CanDownload -> State.CanDownload(null)
            Status.Downloading -> State.Downloading(null)
            Status.Ready -> State.Ready
            Status.Silent -> State.Silent
        }
    }

    /** What the phone has for it: Android, Google's AI service, the model and the memory. */
    suspend fun facts(): String = LocalFacts(phone).line(if (now.value == State.Ready) model?.name() else null)

    /** Android fetches the AI from Google. */
    suspend fun download() {
        val model = model ?: return
        now.value = State.Downloading(null)
        try {
            model.download().collect { now.value = State.Downloading(it) }
            look()
        } catch (e: Trouble) {
            now.value = State.CanDownload(
                if (e.kind == Trouble.Kind.DiskFull) "The phone has too little free space for it." else "The download did not work. Is there a network?",
            )
        }
    }

    /**
     * True if the keyboard's texts are its work. Stays true while it can't answer, or else a text that should stay on the phone
     * would go to the cloud.
     */
    suspend fun isInCharge(): Boolean = isSwitchedOn.isOn && model != null && model.status() != Status.Missing

    suspend fun ask(question: Question): BrainReply {
        when (model?.status()) {
            null, Status.Missing -> return BrainReply.Problem("This phone has no AI of its own.")
            Status.CanDownload -> return BrainReply.Problem("The phone's own AI needs a download first. $WHERE")
            Status.Downloading -> return BrainReply.Problem("The phone's own AI is still on its way. Try again in a few minutes.")
            Status.Silent -> return problem(Trouble(Trouble.Kind.Other))
            Status.Ready -> Unit
        }
        if (question.file?.type == PickedFile.PDF) return BrainReply.Problem("The phone's own AI can look at pictures, but not at PDF files.")
        val talk = question.history.joinToString("\n") { (if (it.isUser) "User: " else "You: ") + it.text }
        val prompt = listOf(question.instruction, question.context, talk, question.text).filter { it.isNotEmpty() }.joinToString("\n\n")
        val picture = question.file?.picture()
        return try {
            answer(model, prompt, picture)
        } catch (e: Trouble) {
            if (e.kind != Trouble.Kind.NotInFront) return problem(e)
            val reply = inFront {
                try {
                    answer(model, prompt, picture)
                } catch (e: Trouble) {
                    problem(e)
                }
            }
            reply ?: BrainReply.Problem("You stopped the phone's own AI before it was done.")
        }
    }

    private suspend fun answer(model: LocalModel, prompt: String, picture: Bitmap?): BrainReply {
        val text = model.answer(prompt, picture).trim()
        return if (text.isEmpty()) problem(Trouble(Trouble.Kind.Other)) else BrainReply.Answer(text)
    }

    private fun problem(trouble: Trouble) = BrainReply.Problem(
        when (trouble.kind) {
            Trouble.Kind.NotInFront -> "Android did not let the phone's own AI answer here. Try it again."
            Trouble.Kind.Busy -> "The phone's own AI is busy. Wait a moment, then try again."
            Trouble.Kind.BatteryLimit -> "Android gives the phone's own AI a rest, to save the battery. Try again later. $INSTEAD"
            Trouble.Kind.TooLong, Trouble.Kind.CutOff -> "That text is too long for the phone's own AI. Select a part of it and try that."
            Trouble.Kind.DiskFull, Trouble.Kind.Other -> "The phone's own AI could not answer. $INSTEAD"
        } + " Your text has not left the phone.",
    )

    private companion object {
        const val WHERE = "You find it in the Tactical tab, at pathway C."
        const val INSTEAD = "To use the cloud instead, switch off pathway C in the Tactical tab."
    }
}
