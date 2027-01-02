package com.example.ime

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.Vault
import com.example.ears.Kind
import com.example.ime.Comm.Mail
import com.example.ime.Comm.Phone
import com.example.ime.Comm.Texts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException

/**
 * The three buttons for everything that comes in. They come from the first Ninja Seek: each has a color of its own, and a red number
 * when something waits.
 *
 * @property kinds what is counted on the button
 * @property category how Android calls the apps that the button opens, or null for the telephone
 */
enum class Comm(val label: String, val about: String, val kinds: Set<Kind>, private val category: String?) {
    Texts("Texts", "Unread texts and Messenger. Hold it to answer the newest one with your first quick answer.", setOf(Kind.Texts, Kind.Messenger), Intent.CATEGORY_APP_MESSAGING),
    Phone("Calls", "Missed calls. Hold it during a call to switch the loudspeaker.", setOf(Kind.Missed), null),
    Mail("Mail", "Unread mail in Gmail and Proton Mail.", setOf(Kind.Gmail, Kind.Proton), Intent.CATEGORY_APP_EMAIL),
    ;

    val icon: ImageVector
        get() = when (this) {
            Texts -> Icons.Filled.Sms
            Phone -> Icons.Filled.Phone
            Mail -> Icons.Filled.Email
        }

    /** The user's own app for it. */
    val app: Intent get() = if (category == null) Intent(Intent.ACTION_DIAL) else Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)
}

/** Two short answers that are always ready. In the vault, like the macros: they can hold a number or an address. */
class QuickAnswers(context: Context) {
    private val vault = Vault(context)

    /** Starts with the saved answers. Null as long as nothing was saved, and after Code Red has erased them. */
    val saved: Flow<List<String>?> = vault.values(NAME).map { it?.let(::read) }

    val all: Flow<List<String>> = saved.map { it ?: FIRST }

    /** Returns false if the phone could not save them. */
    suspend fun save(answers: List<String>): Boolean = vault.write(NAME, JSONArray(answers).toString())

    private fun read(saved: String): List<String>? = try {
        val rows = JSONArray(saved)
        List(FIRST.size) { rows.getString(it) }
    } catch (_: JSONException) {
        null
    }

    companion object {
        val FIRST = listOf("I'll call you right back.", "Can't talk right now. I'll text you later.")
        private const val NAME = "quick_answers"
    }
}

/** Bright red with white numbers in it, whatever colors the user has chosen. */
private val Alarm = Color(0xFFE5102A)

internal fun number(count: Int) = if (count > 99) "99+" else "$count"

@Composable
internal fun CommButtons(keyboard: Keyboard, look: KeyLook, modifier: Modifier = Modifier) {
    val settings = keyboard.settings
    Row(modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        for (comm in Comm.entries) if (comm in settings.comms) CommButton(comm, keyboard, look)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommButton(comm: Comm, keyboard: Keyboard, look: KeyLook) {
    val color = keyboard.settings.colorOf(comm)
    val solidity = keyboard.settings.commSolidity / 100f
    // Somebody else may be holding the phone.
    val counts = if (keyboard.isLocked) emptyList() else keyboard.live.counts().filter { it.first in comm.kinds }
    val isOpen = keyboard.panel == Panel.Messages && keyboard.comm == comm
    Box(
        Modifier
            .width(58.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .drawBehind {
                // A pane of colored glass: lit from below, with the light of the sky on its upper half.
                val round = CornerRadius(10.dp.toPx())
                val half = 0.8.dp.toPx()
                val depth = if (isOpen) 1.7f else 1f
                drawRoundRect(Color(0xFF0B1113), cornerRadius = round, alpha = 0.55f * solidity)
                drawRoundRect(Brush.verticalGradient(listOf(color.copy(alpha = 0.20f * depth), color.copy(alpha = 0.10f * depth), color.copy(alpha = 0.38f * depth))), cornerRadius = round, alpha = solidity)
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.03f)), endY = size.height * 0.48f), Offset(3.dp.toPx(), 2.5.dp.toPx()), Size(size.width - 6.dp.toPx(), size.height * 0.45f), CornerRadius(7.dp.toPx()), alpha = solidity)
                drawRoundRect(color, Offset(half, half), Size(size.width - half * 2, size.height - half * 2), round, alpha = 0.95f * solidity, style = Stroke(half * 2))
            }
            .combinedClickable(
                role = Role.Button,
                onLongClickLabel = when (comm) {
                    Texts -> "Quick answer"
                    Phone -> "Loudspeaker"
                    Mail -> null
                },
                onLongClick = when (comm) {
                    Texts -> keyboard::quickAnswer
                    Phone -> keyboard::switchSpeaker
                    Mail -> null
                },
            ) { keyboard.open(comm) }
            .semantics(mergeDescendants = true) {
                contentDescription = "${comm.label}: " + counts.joinToString { (kind, count) -> "$count ${nameOf(kind, count)}" }.ifEmpty { "nothing new" }
                selected = isOpen
            }
            .testTag("comm_${comm.name}"),
        Alignment.Center,
    ) {
        val count = counts.sumOf { it.second }
        // The number stands beside the picture, not on it.
        Icon(comm.icon, null, Modifier.offset(if (count > 0) (-11).dp else 0.dp).size(20.dp), tint = color.copy(alpha = color.alpha * solidity))
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset((-3).dp, 3.dp)
                    .defaultMinSize(17.dp, 17.dp)
                    .drawBehind { drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF2303F), Alarm, Color(0xFFC20A20))), cornerRadius = CornerRadius(size.height / 2)) }
                    .padding(horizontal = 4.dp)
                    .clearAndSetSemantics {},
                Alignment.Center,
            ) { KeyText(number(count), 11.5.dp, Color.White, look) }
        }
    }
}

internal fun nameOf(kind: Kind, count: Int) = when (kind) {
    Kind.Texts -> if (count == 1) "unread text" else "unread texts"
    Kind.Messenger -> "unread in Messenger"
    Kind.Gmail -> "unread in Gmail"
    Kind.Proton -> "unread in Proton"
    Kind.Missed -> if (count == 1) "missed call" else "missed calls"
}
