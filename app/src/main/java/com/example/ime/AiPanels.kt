package com.example.ime

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R

/** Above the keys: what the AI should do with the text. The keys type into the prompt. */
@Composable
internal fun PromptPanel(keyboard: Keyboard, look: KeyLook) {
    val ai = keyboard.ai
    // A phone that is held sideways has no height to spare.
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    Column(
        Modifier.fillMaxWidth().padding(start = look.side + 3.dp, end = look.side + 3.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (ai.choices.size > 1) Chips(ai.choices, ai.chosen, ai::choose, look)
        if (ai.source.isNotEmpty()) {
            val preview = ai.source.trim().replace(SPACES, " ")
            PanelText("“$preview”", look, Modifier.padding(horizontal = 4.dp).testTag("ai_source"), maxLines = 1)
            if (!isWide) TaskKeys(ai, look, Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isWide && ai.source.isNotEmpty()) TaskKeys(ai, look, Modifier.weight(1f).padding(end = 3.dp))
            Prompt(ai, look, Modifier.weight(1f))
            PanelKey(
                "GO",
                look,
                ai::askOwn,
                Modifier.padding(start = 3.dp).width(64.dp).height(44.dp),
                isMain = true,
                isEnabled = ai.prompt.isNotBlank(),
            )
        }
    }
}

/** By how many opinions there are already. */
private val ORDINALS = listOf("FIRST", "SECOND", "THIRD", "FOURTH")

private val SPACES = Regex("\\s+")

@Composable
private fun TaskKeys(ai: AiCore, look: KeyLook, modifier: Modifier) =
    Row(modifier.height(42.dp)) {
        for (task in AiTask.entries) PanelKey(task.label, look, { ai.ask(task) }, Modifier.weight(1f).fillMaxHeight())
    }

@Composable
private fun Prompt(ai: AiCore, look: KeyLook, modifier: Modifier) =
    PromptLineView(ai.prompt, if (ai.source.isEmpty()) AiCore.ASK_WITHOUT_TEXT else AiCore.ASK_WITH_TEXT, look, modifier, "ai_prompt")

/** Shows the end of a line that is typed inside the keyboard, with a cursor behind it. */
@Composable
internal fun PromptLineView(words: String, hint: String, look: KeyLook, modifier: Modifier, tag: String) {
    Box(modifier.heightIn(min = 44.dp, max = 72.dp).then(look.pane()).padding(horizontal = 10.dp), Alignment.CenterStart) {
        var cursor by remember { mutableStateOf(Rect.Zero) }
        val isEmpty = words.isEmpty()
        Box(Modifier.verticalScroll(rememberScrollState(), reverseScrolling = true).padding(vertical = 6.dp)) {
            PanelText(
                words.ifEmpty { hint },
                look,
                Modifier.fillMaxWidth().testTag(tag).drawBehind {
                    drawRect(look.accent, cursor.topLeft, Size(2.dp.toPx(), cursor.height))
                }.padding(start = if (isEmpty) 6.dp else 0.dp).alpha(if (isEmpty) 0.6f else 1f),
                onTextLayout = { cursor = it.getCursorRect(if (isEmpty) 0 else it.layoutInput.text.length) },
            )
        }
    }
}

/** In the place of the keys: the AI's answer, or why there is none. */
@Composable
internal fun AnswerPanel(keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val ai = keyboard.ai
    Column(modifier) {
        val room = Modifier.weight(1f).fillMaxWidth().padding(3.dp)
        when (val state = ai.state) {
            AiCore.State.Asking -> Unit
            is AiCore.State.Thinking -> {
                Box(room, Alignment.Center) { PanelStar("${state.who ?: "The AI"} is thinking", look) }
                PanelKeys { PanelKey("CANCEL", look, ai::stop, Modifier.weight(1f).fillMaxHeight()) }
            }
            is AiCore.State.Answer -> {
                Reading(state.text, look, room)
                state.checker?.let { PanelKeys { PanelKey("${ORDINALS[state.opinions.coerceAtMost(3)]} OPINION FROM ${it.agent.uppercase()}", look, ai::askForSecondOpinion, Modifier.weight(1f).fillMaxHeight()) } }
                if (ai.hasTextChanged) PanelText(AiCore.HAS_CHANGED, look, Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                PanelKeys {
                    val canReplace = ai.source.isNotEmpty() && !ai.hasTextChanged
                    PanelKey("AGAIN", look, ai::askAgain, Modifier.weight(1f).fillMaxHeight())
                    PanelKey("INSERT", look, keyboard::insertAnswer, Modifier.weight(1f).fillMaxHeight(), isMain = !canReplace)
                    if (canReplace) PanelKey("REPLACE", look, keyboard::replaceWithAnswer, Modifier.weight(1f).fillMaxHeight(), isMain = true)
                }
            }
            is AiCore.State.Problem -> {
                Reading(state.message, look, room)
                PanelKeys {
                    PanelKey("ABC", look, { keyboard.show(Panel.None) }, Modifier.weight(1f).fillMaxHeight())
                    if (state.canRetry) {
                        PanelKey("OPEN THE APP", look, keyboard::openAiSettings, Modifier.weight(1.5f).fillMaxHeight())
                        PanelKey("AGAIN", look, ai::askAgain, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun Reading(text: String, look: KeyLook, modifier: Modifier) =
    Box(modifier.then(look.pane())) {
        PanelText(text, look, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp))
    }

@Composable
private fun PanelStar(description: String, look: KeyLook) {
    if (look.isNinja) {
        // The big one fills the room that it has.
        SpinningStar(R.drawable.star_neon, description, Modifier.sizeIn(maxWidth = 210.dp, maxHeight = 210.dp).fillMaxSize(), turn = 5_000)
    } else {
        SpinningStar(R.drawable.star_six, description, Modifier.size(72.dp))
    }
}

/** Spins while an AI is thinking. One [turn] takes so many milliseconds. */
@Composable
internal fun SpinningStar(@DrawableRes star: Int, description: String?, modifier: Modifier, turn: Int = 1_400) {
    val angle by rememberInfiniteTransition(label = "star").animateFloat(
        0f,
        360f,
        infiniteRepeatable(tween(turn, easing = LinearEasing)),
        label = "angle",
    )
    Image(painterResource(star), description, modifier.rotate(angle))
}
