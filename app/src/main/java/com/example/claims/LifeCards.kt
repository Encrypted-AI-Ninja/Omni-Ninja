package com.example.claims

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.coroutineScope
import com.example.ui.Body
import com.example.ui.ChromeForge
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.Gap
import com.example.ui.Heading
import com.example.ui.Note
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The real cards of the Vault tab: money, bills and claims. */
@Composable
fun LifeCards() {
    val context = LocalContext.current
    // The phone may have lost the alarm, for example when the user has stopped the app in Android's settings.
    LaunchedEffect(Unit) { launch(Dispatchers.Default) { Reminders.look(context.applicationContext) } }
    MoneyCard()
    BillsCard()
    ClaimsCard()
}

@Composable
private fun OpenButton(label: String, page: LifePage, tag: String) {
    val context = LocalContext.current
    ForgedButton(label, ChromeForge, { context.startActivity(LifeActivity.intent(context, page)) }, Modifier.fillMaxWidth().testTag(tag))
}

/** This month in numbers. */
private class Sums(val month: Month?, val unchecked: Int)

@Composable
private fun MoneyCard() {
    val context = LocalContext.current
    val today = rememberToday()
    val sums by remember { Ledger(context).months.map { all -> Sums(all.find { it.first == today.firstOfMonth }, all.sumOf { month -> month.entries.count { !it.isChecked } }) }.flowOn(Dispatchers.Default) }.collectAsState(null)
    ForgedCard {
        Heading("MONEY")
        Gap(8.dp)
        val now = sums
        when {
            now == null -> Note("One moment...")
            now.month == null -> Body("Nothing for ${today.monthName} yet. Bring in a statement from your bank, or write payments down yourself.")
            else -> Body("${today.monthName}: ${Money.show(now.month.cameIn)} came in, ${Money.show(-now.month.wentOut)} went out.", Modifier.testTag("card_money_sum"))
        }
        if ((now?.unchecked ?: 0) > 0) {
            Gap(6.dp)
            Body(if (now?.unchecked == 1) "1 payment waits for you to check it." else "${now?.unchecked} payments wait for you to check them.", color = WarningOrange)
        }
        Gap(14.dp)
        OpenButton("OPEN MY MONEY", LifePage.Money, "card_money")
        Gap(8.dp)
        Note("Encrypted, and only on this phone. I don't talk to your bank.")
    }
}

@Composable
private fun BillsCard() {
    val context = LocalContext.current
    val today = rememberToday()
    val bills by remember { Bills(context).all }.collectAsState(null)
    ForgedCard {
        Heading("BILLS")
        Gap(8.dp)
        val all = bills
        val missed = all.orEmpty().mapNotNull { bill -> bill.missed(today)?.let { bill to it } }.sortedBy { it.second }
        // One question at a time: what was missed is not shown again with its next day.
        val next = (all.orEmpty() - missed.map { it.first }.toSet()).mapNotNull { bill -> bill.next(today)?.let { bill to it } }.sortedBy { it.second }
        when {
            all == null -> Note("One moment...")
            all.isEmpty() -> Body("No bills yet. Tell me about rent, power or a subscription, and I remind you before it is due.")
            missed.isEmpty() && next.isEmpty() -> Body("All of them are paid.", color = SuccessGreen)
        }
        for ((bill, day) in missed.take(SHOWN)) BillLine("${bill.name}: ${Money.show(bill.cents)}", "${Reminders.dueText(day, today)} Did you pay it?", isUrgent = true)
        for ((bill, day) in next.take(SHOWN)) BillLine("${bill.name}: ${Money.show(bill.cents)}", Reminders.dueText(day, today), isUrgent = day - today <= bill.daysBefore)
        Gap(14.dp)
        OpenButton("OPEN MY BILLS", LifePage.Bills, "card_bills")
        Gap(8.dp)
        Note(STAYS_HERE)
    }
}

@Composable
private fun BillLine(what: String, due: String, isUrgent: Boolean) {
    Gap(6.dp)
    Body(what, Modifier.testTag("card_bill"))
    Note(due, color = if (isUrgent) WarningOrange else SuccessGreen)
}

@Composable
private fun ClaimsCard() {
    val context = LocalContext.current
    val today = rememberToday()
    val claims by remember { Claims(context).all }.collectAsState(null)
    ForgedCard {
        Heading("CLAIMS")
        Gap(8.dp)
        val open = claims?.filterNot { it.status.isOver }?.sortedBy { it.open.firstOrNull()?.day ?: Day(Int.MAX_VALUE) }
        when {
            open == null -> Note("One moment...")
            open.isEmpty() -> Body("No open claims. For a claim with an insurer or with Social Security, I keep the steps, the deadlines and the numbers in one place.")
        }
        for (claim in open.orEmpty().take(SHOWN)) {
            Gap(6.dp)
            Body("${claim.name}: ${claim.status.label}", Modifier.testTag("card_claim"), color = colorOf(claim.status))
            nextIn(claim, today)?.let { Note(it) }
        }
        Gap(14.dp)
        OpenButton("OPEN MY CLAIMS", LifePage.Claims, "card_claims")
        Gap(8.dp)
        Note(STAYS_HERE)
    }
}

/** For the Ops tab: the written texts of calls. */
@Composable
fun CallNotesCard() {
    val context = LocalContext.current
    val calls by remember { Calls(context).all }.collectAsState(null)
    ForgedCard {
        Heading("CALL NOTES")
        Gap(8.dp)
        Body(
            when (val count = calls?.size) {
                null -> "One moment..."
                0 -> "Your Pixel can write down your calls. Bring such a text in here, and I find dates, promises and what you have to do."
                1 -> "You have 1 call in here."
                else -> "You have $count calls in here."
            },
            Modifier.testTag("card_calls_count"),
        )
        Gap(14.dp)
        OpenButton("OPEN MY CALLS", LifePage.Calls, "card_calls")
        Gap(8.dp)
        Note("I never record a call. The texts are encrypted here. An AI only sees one when you tap for it.")
    }
}

/** Whenever the app comes to the front, it looks into the folder for new texts of calls, if the user has picked one. */
@Composable
fun WatchCallFolder() {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        val look = lifecycle.coroutineScope.launch { CallFolder(context.applicationContext).look() }
        onPauseOrDispose { look.cancel() }
    }
}

/** The key to them can't leave the chip of this phone. */
private const val STAYS_HERE = "Only on this phone. It does not move to a new one, and it is gone if you remove this app. Write your deadlines down before you change phones."

/** How many bills or claims a card shows. */
private const val SHOWN = 3
