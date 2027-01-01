package com.example.ime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.Brain
import com.example.ui.TickBox

/**
 * In the place of the keys: the whole text, paragraph by paragraph, to read, to scroll and to have it checked. What an AI has changed
 * is lit up. Nothing in the app behind changes before REPLACE.
 */
@Composable
internal fun ReviewPanel(keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val review = keyboard.review
    val busy = review.busy
    Column(modifier) {
        if (review.choices.size > 1) Chips(review.choices, review.chosen, review::choose, look, Modifier.padding(horizontal = 3.dp, vertical = 2.dp))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("review"),
            contentPadding = PaddingValues(horizontal = 3.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            review.problem?.let { item { PanelText(it, look, Modifier.fillMaxWidth().then(look.pane()).padding(10.dp).testTag("review_problem")) } }
            itemsIndexed(review.paragraphs) { i, one -> ParagraphCard(i, one, review, look) }
        }
        if (busy != null) {
            PanelKeys {
                Row(Modifier.weight(2f).fillMaxHeight().padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    SpinningStar(R.drawable.star_six, null, Modifier.size(26.dp))
                    PanelText("$busy is reading", look, maxLines = 1)
                }
                PanelKey("STOP", look, review::stop, Modifier.weight(1f).fillMaxHeight())
            }
            return@Column
        }
        if (!review.isShut && review.paragraphs.isNotEmpty()) {
            PanelKeys { for (check in Check.entries) PanelKey(check.label, look, { review.run(check) }, Modifier.weight(1f).fillMaxHeight(), isMain = !review.isChanged && check == Check.Proofread) }
        }
        PanelKeys {
            PanelKey("ABC", look, { keyboard.show(Panel.None) }, Modifier.weight(1f).fillMaxHeight())
            if (!review.isShut) {
                PanelKey("ASK AI", look, { keyboard.show(Panel.AiCore) }, Modifier.weight(1f).fillMaxHeight())
                PanelKey("REPLACE", look, keyboard::replaceWithReview, Modifier.weight(1.4f).fillMaxHeight(), isMain = true, isEnabled = review.isChanged)
            }
        }
    }
}

@Composable
private fun ParagraphCard(number: Int, one: Paragraph, review: Review, look: KeyLook) {
    Column(Modifier.fillMaxWidth().then(look.pane(isButton = true))) {
        Row(
            Modifier.fillMaxWidth().toggleable(one.isChosen, role = Role.Checkbox) { review.toggle(one) }.padding(10.dp).testTag("paragraph_$number"),
            Arrangement.spacedBy(10.dp),
        ) {
            TickBox(one.isChosen)
            val text = one.text
            val lit = remember(text, one.own) { if (text == one.own) emptyList() else changes(one.own, text) }
            Text(
                buildAnnotatedString {
                    append(text)
                    for (range in lit) addStyle(SpanStyle(color = look.accent, background = look.accent.copy(alpha = 0.14f), fontWeight = FontWeight.Bold), range.first, range.last + 1)
                },
                Modifier.weight(1f),
                color = look.words,
                fontFamily = look.readingFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp * look.panelScale,
                lineHeight = 20.sp * look.panelScale,
            )
        }
        if (one.isChanged) {
            Box(Modifier.align(Alignment.End).clickable(role = Role.Button) { review.toggleOwn(one) }.padding(horizontal = 14.dp, vertical = 9.dp)) {
                KeyText(if (one.keepsOwn) "TAKE THE NEW ONE" else "KEEP MINE", 13.dp, look.crosses, look)
            }
        }
    }
}

/** Who should do it. "Auto" leaves it to the team. */
@Composable
internal fun Chips(choices: List<Brain>, chosen: Brain?, onChoose: (Brain?) -> Unit, look: KeyLook, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(36.dp).horizontalScroll(rememberScrollState()).selectableGroup(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        for (brain in listOf(null) + choices) {
            val isChosen = brain == chosen
            val ink: Color = if (isChosen) look.accent else look.words
            Box(
                Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(50))
                    .drawBehind {
                        val round = CornerRadius(size.height / 2)
                        drawRoundRect(ink, cornerRadius = round, alpha = if (isChosen) 0.18f else 0.05f)
                        drawRoundRect(ink, cornerRadius = round, alpha = if (isChosen) 0.9f else 0.3f, style = Stroke(1.dp.toPx()))
                    }
                    .selectable(isChosen, role = Role.RadioButton) { onChoose(brain) }
                    .testTag("brain_${brain?.name ?: "Auto"}")
                    .padding(horizontal = 14.dp),
                Alignment.Center,
            ) { KeyText(brain?.agent ?: "Auto", 14.dp, ink, look) }
        }
    }
}
