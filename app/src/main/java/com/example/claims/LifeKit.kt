package com.example.claims

import android.Manifest
import android.app.DatePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.Body
import com.example.ui.CarbonRedForge
import com.example.ui.Choice
import com.example.ui.ChromeForge
import com.example.ui.Forge
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.Gap
import com.example.ui.Heading
import com.example.ui.IconTile
import com.example.ui.Label
import com.example.ui.Look
import com.example.ui.Note
import com.example.ui.SmallChromeForge
import com.example.ui.SunkenBox
import com.example.ui.Wear
import com.example.ui.ignoresCoveredTaps
import com.example.ui.theme.Coral
import com.example.ui.theme.Gold
import com.example.ui.theme.Night
import com.example.ui.theme.Snow
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.SteelPit
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import kotlinx.coroutines.delay

/** A page with its name and the way back. The cards lie in a list, so that thousands of lines are no burden. */
@Composable
internal fun LifeFrame(title: String, news: LifeModel.News?, onBack: () -> Unit, cards: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    // What has just happened stands on top.
    LaunchedEffect(news) { if (news != null) list.animateScrollToItem(0) }
    FrameBox(title, onBack) {
        LazyColumn(Modifier.fillMaxSize().testTag("life_list"), list, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (news != null) item(key = "news") { NewsLine(news) }
            cards()
            item(key = "end") { Gap(24.dp) }
        }
    }
}

/** The same for a form, in which nothing that was typed may get lost while it scrolls. */
@Composable
internal fun LifeForm(title: String, news: LifeModel.News?, onBack: () -> Unit, cards: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    LaunchedEffect(news) { if (news != null) scroll.animateScrollTo(0) }
    FrameBox(title, onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll), Arrangement.spacedBy(14.dp)) {
            news?.let { NewsLine(it) }
            cards()
            Gap(24.dp)
        }
    }
}

@Composable
private fun FrameBox(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Wear(Look.Star) {
        Column(Modifier.fillMaxSize().background(Night).ignoresCoveredTaps().safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                IconTile(rememberVectorPainter(Icons.AutoMirrored.Filled.ArrowBack), "Back", onBack, Modifier.testTag("life_back"), tint = Coral)
                Heading(title, Modifier.semantics { heading() }.testTag("life_title"))
            }
            content()
        }
    }
}

/** Screen readers say it by themselves. */
@Composable
internal fun NewsLine(news: LifeModel.News) = SunkenBox(edge = if (news.isBad) WarningOrange else SuccessGreen) {
    Body(news.text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("life_news"), color = if (news.isBad) WarningOrange else SuccessGreen)
}

/** A button over the whole width, whose words may take several lines. */
@Composable
internal fun WideButton(label: String, tag: String, forge: Forge = ChromeForge, enabled: Boolean = true, onClick: () -> Unit) =
    ForgedButton(label, forge, onClick, Modifier.fillMaxWidth().testTag(tag), enabled = enabled, wraps = true)

/** What can't be undone is asked about first. */
@Composable
internal fun DeleteButton(label: String, question: String, tag: String, onDelete: () -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    if (!isAsking) {
        WideButton(label, tag, CarbonRedForge) { isAsking = true }
        return
    }
    SunkenBox(edge = Coral) {
        Body(question)
        Gap(12.dp)
        WideButton("YES, DELETE", "${tag}_yes", CarbonRedForge) {
            isAsking = false
            onDelete()
        }
        Gap(10.dp)
        WideButton("NO, KEEP IT", "${tag}_no") { isAsking = false }
    }
}

/** A few things to choose from, next to each other where there is room. */
@Composable
internal fun <T> Choices(all: List<T>, chosen: T?, label: (T) -> String, tag: String, atMost: Int = 2, onChoose: (T) -> Unit) {
    val columns = if (LocalConfiguration.current.screenWidthDp < 330 * LocalDensity.current.fontScale) 1 else atMost
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
        for (row in all.chunked(columns)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            for (one in row) Choice(label(one), one == chosen, { onChoose(one) }, Modifier.weight(1f).testTag("${tag}_${all.indexOf(one)}"))
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** One of a few things to choose from, for names that may need more than one line. */
@Composable
internal fun LongChoice(text: String, isChosen: Boolean, tag: String, onChoose: () -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    Body(
        text,
        Modifier.fillMaxWidth().clip(shape).background(if (isChosen) Gold.copy(alpha = 0.16f) else SteelPit).border(if (isChosen) 2.dp else 1.dp, if (isChosen) Gold else SteelEdge, shape)
            .selectable(isChosen, role = Role.RadioButton, onClick = onChoose).finger().padding(12.dp).testTag(tag),
        color = if (isChosen) Gold else Snow,
    )
}

/** The day of now, also when the page stays open over midnight or the app comes back after days. */
@Composable
internal fun rememberToday(): Day {
    var today by remember { mutableStateOf(Day.today()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                today = Day.today()
                delay(60_000)
            }
        }
    }
    return today
}

/** For a day: typed, spoken or picked from a calendar. Below it stands what was understood. */
@Composable
internal fun DayField(name: String, text: String, tag: String, isPast: Boolean = false, isOptional: Boolean = false, onText: (String) -> Unit) {
    val context = LocalContext.current
    val today = rememberToday()
    val day = DateReader.said(text, today, isPast)
    ForgedTextField(text, onText, name, Modifier.fillMaxWidth().testTag(tag))
    Gap(5.dp)
    when {
        day != null -> Note(day.long, color = SuccessGreen)
        text.isBlank() -> Note(if (isOptional) "You can leave this empty." else "Such as May 3, ${if (isPast) "yesterday" else "tomorrow"} or ${if (isPast) "last Friday" else "in 2 weeks"}.")
        else -> Note("I don't know that day. Try something like May 3, 2026.", color = WarningOrange)
    }
    Gap(8.dp)
    WideButton("PICK FROM A CALENDAR", "${tag}_calendar", SmallChromeForge) {
        val from = day ?: today
        DatePickerDialog(context, { _, year, month, dayOfMonth -> Day.of(year, month + 1, dayOfMonth)?.let { onText(it.short) } }, from.year, from.month - 1, from.dayOfMonth).show()
    }
}

/** For an amount of money, typed or spoken. */
@Composable
internal fun MoneyField(name: String, text: String, tag: String, onText: (String) -> Unit) {
    ForgedTextField(text, onText, name, Modifier.fillMaxWidth().testTag(tag))
    Gap(5.dp)
    val cents = Money.said(text)
    when {
        cents != null -> Note(Money.show(Math.abs(cents)), color = SuccessGreen)
        text.isBlank() -> Note("Such as 45 or 45.20.")
        else -> Note("That is no amount I know. Try something like 45.20.", color = WarningOrange)
    }
}

/** "$45.00 out", in words, because a minus is easy to miss. */
internal fun inOrOut(cents: Long) = if (cents < 0) "${Money.show(-cents)} out" else "${Money.show(cents)} in"

internal fun colorOf(cents: Long): Color = if (cents < 0) Coral else SuccessGreen

/** The words of a line with its amount behind them, or below them where there is no room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AmountLine(what: String, cents: Long, about: String) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(2.dp)) {
        Body(what, Modifier.padding(end = 12.dp))
        Label(inOrOut(cents), color = colorOf(cents))
    }
    Gap(3.dp)
    Note(about)
}

/** Without this permission a reminder stays silent. Asks for it, and says so where it is missing. */
@Composable
internal fun ReminderPermission() {
    val context = LocalContext.current
    var mayShow by remember { mutableStateOf(Reminders.mayShow(context)) }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { mayShow = Reminders.mayShow(context) }
    if (mayShow) return
    ForgedCard(edge = WarningOrange) {
        Body("Android does not let me show you reminders yet.", color = WarningOrange)
        Gap(10.dp)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            WideButton("LET ME REMIND YOU", "allow_reminders") { question.launch(Manifest.permission.POST_NOTIFICATIONS) }
            Gap(8.dp)
        }
        Note("If nothing happens, switch on the notifications of Omni Ninja in Android's settings.")
    }
}

/** For what another app has to do. */
internal fun Context.tryOut(open: () -> Unit) {
    try {
        open()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "This phone has no app for that.", Toast.LENGTH_LONG).show()
    }
}

/** A heading inside a card, which screen readers can jump to. */
@Composable
internal fun Part(text: String, color: Color = Snow) = Label(text, Modifier.semantics { heading() }, color)

@Composable
internal fun rememberText(key: Any?, first: String) = rememberSaveable(key) { mutableStateOf(first) }

/** A line that is as tall as a finger needs. */
internal fun Modifier.finger() = heightIn(min = 48.dp)
