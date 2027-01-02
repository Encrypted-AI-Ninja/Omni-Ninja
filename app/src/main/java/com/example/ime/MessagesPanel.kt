package com.example.ime

import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ears.Spotter
import com.example.ears.Unread
import com.example.ears.Waiting
import kotlin.math.abs
import kotlinx.coroutines.launch

/** In the place of the keys: the messages that wait. Only what Android's notifications say, and only if the user has allowed it. */
@Composable
internal fun MessagesPanel(keyboard: Keyboard, look: KeyLook, modifier: Modifier) {
    val context = LocalContext.current
    val isAllowed = Unread.isAllowed(context)
    val comm = keyboard.comm
    val waiting = keyboard.live.waiting.filter { comm == null || it.kind in comm.kinds }
    val message = when {
        keyboard.isLocked -> "Unlock the phone to see your messages."
        !isAllowed -> "Ninja Seek can count your unread texts and mails, and you can answer texts right here. For that, Android has to let it see your notifications. " +
            "They stay in the phone's memory and go nowhere."
        waiting.isEmpty() -> if (comm == Comm.Phone) "No missed calls. Enjoy the quiet." else "Nothing unread. Enjoy the quiet."
        else -> null
    }
    Column(modifier) {
        keyboard.replies.news?.let { PanelText(it, look, Modifier.padding(horizontal = 10.dp, vertical = 6.dp).testTag("reply_news")) }
        if (message != null) {
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), Alignment.Center) { PanelText(message, look, isCentered = true) }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("messages"), contentPadding = PaddingValues(horizontal = 3.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(waiting, key = { it.key }) { MessageRow(it, keyboard, look) }
            }
        }
        PanelKeys {
            PanelKey("ABC", look, { keyboard.show(Panel.None) }, Modifier.weight(1f).fillMaxHeight())
            if (!isAllowed && !keyboard.isLocked) PanelKey("ALLOW IT", look, { keyboard.openScreen(Unread.permissionPage(context)) }, Modifier.weight(2f).fillMaxHeight(), isMain = true)
            if (comm != null) PanelKey("OPEN ${comm.label.uppercase()}", look, { keyboard.openScreen(comm.app) }, Modifier.weight(1.5f).fillMaxHeight())
            if (message == null) {
                if (Unread.canSnooze) PanelKey("SNOOZE 1 H", look, { keyboard.snooze(waiting) }, Modifier.weight(1.5f).fillMaxHeight())
                ClearAll(look, { keyboard.clear(waiting) }, Modifier.weight(1.5f).fillMaxHeight(), again = "TAP AGAIN")
            }
        }
    }
}

@Composable
private fun MessageRow(message: Waiting, keyboard: Keyboard, look: KeyLook) {
    val context = LocalContext.current
    val isSpotting = remember { Spotter.switch(context).isOn }
    Row(Modifier.fillMaxWidth().swipeAway(message) { keyboard.clear(listOf(message)) }.then(look.pane(isButton = true)).height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClickLabel = "Open") { message.open() }.padding(horizontal = 12.dp, vertical = 8.dp)) {
            val age = DateUtils.getRelativeTimeSpanString(message.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_ALL)
            PanelText("${message.from}  ·  ${message.kind.label.lowercase().replaceFirstChar(Char::uppercase)}, $age", look, Modifier.alpha(0.75f), maxLines = 1)
            if (isSpotting) {
                val mark = if (message.looksLikeSpam) "LOOKS LIKE SPAM" to Bad else if (message.isStranger) "NOT IN YOUR CONTACTS" to Warm else null
                mark?.let { (words, color) -> KeyText(words, 12.5.dp, color, look) }
            }
            PanelText(message.text, look, maxLines = 3)
        }
        PanelKey("READ", look, { keyboard.read("${message.from} says: ${message.text}", staysHere = true) }, Modifier.width(68.dp).fillMaxHeight().heightIn(min = 46.dp))
        if (message.canAnswer) PanelKey("REPLY", look, { keyboard.replies.answer(message) }, Modifier.width(74.dp).fillMaxHeight().heightIn(min = 46.dp), isMain = true)
    }
}

/** One swipe to either side, and [onAway] takes it away. It comes back if that returns false. */
@Composable
private fun Modifier.swipeAway(message: Waiting, onAway: () -> Boolean): Modifier {
    val scope = rememberCoroutineScope()
    // A new message from the same person is a new row, even if the last one was just swiped away.
    val shift = remember(message.key, message.time) { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    return onSizeChanged { width = it.width.coerceAtLeast(1) }
        .graphicsLayer {
            translationX = shift.value
            alpha = 1 - (abs(shift.value) / width).coerceAtMost(1f)
        }
        .draggable(
            rememberDraggableState { by -> scope.launch { shift.snapTo(shift.value + by) } },
            Orientation.Horizontal,
            onDragStopped = { speed ->
                val isAway = abs(shift.value) > width * 0.35f || abs(speed) > FLICK && speed * shift.value > 0
                if (isAway) shift.animateTo(if (shift.value > 0) width.toFloat() else -width.toFloat())
                if (!isAway || !onAway()) shift.animateTo(0f)
            },
        )
        .semantics { customActions = listOf(CustomAccessibilityAction("Clear", onAway)) }
}

/** In pixels per second. */
private const val FLICK = 1_800f

/** Above the keys: whom the user is answering, and what they are typing. */
@Composable
internal fun ReplyPanel(keyboard: Keyboard, look: KeyLook) {
    val replies = keyboard.replies
    val message = replies.to ?: return
    Column(Modifier.fillMaxWidth().padding(start = look.side + 3.dp, end = look.side + 3.dp, bottom = 6.dp), Arrangement.spacedBy(6.dp)) {
        PanelText("${message.from}: ${message.text}", look, Modifier.padding(horizontal = 4.dp).alpha(0.8f).testTag("reply_to"), maxLines = 2)
        val answers = keyboard.quickAnswers.filter { it.isNotBlank() }
        if (replies.words.isBlank() && answers.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().height(42.dp), Arrangement.spacedBy(4.dp)) {
                for (answer in answers) PanelKey(answer, look, { replies.say(answer) }, Modifier.weight(1f).fillMaxHeight())
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PanelKey("BACK", look, replies::clear, Modifier.width(66.dp).height(44.dp))
            PromptLineView(replies.words, "Your answer", look, Modifier.weight(1f).padding(horizontal = 3.dp), "reply_words")
            PanelKey("SEND", look, replies::send, Modifier.width(70.dp).height(44.dp), isMain = true, isEnabled = replies.words.isNotBlank())
        }
    }
}
