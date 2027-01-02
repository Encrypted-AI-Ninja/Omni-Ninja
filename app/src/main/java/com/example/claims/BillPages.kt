package com.example.claims

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.Body
import com.example.ui.ForgedCard
import com.example.ui.ForgedTextField
import com.example.ui.Gap
import com.example.ui.GreenChromeForge
import com.example.ui.Label
import com.example.ui.Note
import com.example.ui.SmallChromeForge
import com.example.ui.theme.SteelEdge
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** The bills that come again and again. @param id the one that a reminder was about. It stands on top. */
@Composable
internal fun BillsPage(model: LifeModel, id: String?, go: (Place) -> Unit, onBack: () -> Unit) {
    val bills by model.bills.collectAsState()
    val offers by model.billOffers.collectAsState()
    val today = rememberToday()
    val all = bills?.sortedWith(compareBy({ it.missed(today) ?: it.next(today) ?: Day(Int.MAX_VALUE) }, { it.name }))

    LifeFrame("MY BILLS", model.news, onBack) {
        // Whoever comes from a reminder should not have to look for it.
        all?.find { it.id == id }?.let { bill -> item(key = bill.id) { BillCard(model, bill, today) { go(Place(LifePage.Bill, bill.id)) } } }
        item(key = "tools") {
            ForgedCard {
                Body("I remind you some days before a bill is due, on the day before, and once more on the day itself. I don't pay anything.")
                Gap(14.dp)
                WideButton("ADD A BILL", "bill_add", GreenChromeForge) { go(Place(LifePage.Bill)) }
            }
        }
        if (!all.isNullOrEmpty()) item(key = "permission") { ReminderPermission() }
        if (all == null) item(key = "wait") { Note("One moment...") }
        if (all?.isEmpty() == true) item(key = "empty") { Note("No bills yet.", Modifier.testTag("bills_empty")) }
        items(all.orEmpty().filter { it.id != id }, key = { it.id }) { bill -> BillCard(model, bill, today) { go(Place(LifePage.Bill, bill.id)) } }
        val found = offers.orEmpty()
        if (found.isNotEmpty()) {
            item(key = "offers") { Part("ARE THESE BILLS, TOO?") }
            items(found, key = { "offer-${it.name}" }) { offer ->
                ForgedCard {
                    Label(offer.name)
                    Gap(4.dp)
                    Body("About ${Money.show(offer.cents)} ${offer.rhythm.label.lowercase()}. I found it in your money list.")
                    Gap(12.dp)
                    WideButton("YES, REMIND ME", "offer_yes", GreenChromeForge) { go(Place(LifePage.Bill, OFFER + offer.name)) }
                    Gap(8.dp)
                    WideButton("NO, LEAVE IT", "offer_no", SmallChromeForge) { model.ignoreOffer(offer) }
                }
            }
        }
    }
}

@Composable
private fun BillCard(model: LifeModel, bill: Bill, today: Day, onChange: () -> Unit) {
    val missed = bill.missed(today)
    val next = bill.next(today)
    ForgedCard(Modifier.testTag("bill"), edge = if (missed != null) WarningOrange else SteelEdge) {
        Label(bill.name)
        Gap(4.dp)
        Body("${Money.show(bill.cents)}, ${bill.rhythm.label.lowercase()}")
        Gap(6.dp)
        if (missed != null) {
            Body("${Reminders.dueText(missed, today)} Did you pay it?", color = WarningOrange)
            Gap(10.dp)
            WideButton("YES, IT IS PAID", "bill_paid", GreenChromeForge) { model.pay(bill, missed) }
        } else if (next != null) {
            Body(Reminders.dueText(next, today), color = if (next - today <= bill.daysBefore) WarningOrange else SuccessGreen)
            if (next - today <= maxOf(bill.daysBefore, 7)) {
                Gap(10.dp)
                WideButton("IT IS PAID", "bill_paid", GreenChromeForge) { model.pay(bill, next) }
            }
        } else {
            Body("Paid. It does not come again.", color = SuccessGreen)
        }
        Gap(10.dp)
        WideButton("CHANGE OR DELETE", "bill_change", SmallChromeForge, onClick = onChange)
    }
}

/** Writes a bill down, or changes one. */
@Composable
internal fun BillPage(model: LifeModel, id: String?, onDone: () -> Unit, onBack: () -> Unit) {
    val bills by model.bills.collectAsState()
    val offers by model.billOffers.collectAsState()
    // It is no offer any more once it is saved, but the page still needs it until it closes.
    var offer by remember { mutableStateOf<Bill?>(null) }
    if (offer == null && id?.startsWith(OFFER) == true) offer = offers?.find { OFFER + it.name == id }
    val old = id?.let { bills?.find { it.id == id } }
    if (id != null && old == null && offer == null) {
        LifeForm("BILL", model.news, onBack) { Note(if (bills == null || id.startsWith(OFFER) && offers == null) "One moment..." else "This bill is gone.") }
        return
    }
    val today = rememberToday()
    var name by rememberText(old?.id, (old ?: offer)?.name.orEmpty())
    var amount by rememberText(old?.id, (old ?: offer)?.let { Money.plain(it.cents) }.orEmpty())
    var day by rememberText(old?.id, old?.let { (it.next(today) ?: it.first).short }.orEmpty())
    var rhythm by rememberSaveable(old?.id) { mutableStateOf((old ?: offer)?.rhythm ?: Rhythm.Month) }
    var before by rememberSaveable(old?.id) { mutableStateOf(old?.daysBefore ?: 3) }
    val cents = Money.said(amount)?.let { Math.abs(it) }
    val due = DateReader.said(day)

    LifeForm(if (old == null) "NEW BILL" else "BILL", model.news, onBack) {
        ForgedCard {
            ForgedTextField(name, { name = it.take(Bill.LONGEST) }, "Name, such as Power", Modifier.fillMaxWidth().testTag("bill_name"))
            Gap(14.dp)
            MoneyField("How much", amount, "bill_amount") { amount = it }
            Gap(14.dp)
            offer?.paid?.let { last ->
                Note("Your bank took it on ${last.short} the last time. That can be some days after the day it was due, so please look at the bill.", Modifier.testTag("offer_day"), color = WarningOrange)
                Gap(8.dp)
            }
            DayField("When is it due next", day, "bill_day") { day = it }
            Gap(16.dp)
            Label("How often")
            Gap(8.dp)
            Choices(Rhythm.entries, rhythm, { it.label }, "bill_rhythm") { rhythm = it }
            if (due != null && due.dayOfMonth > 28 && rhythm.months > 0) {
                Gap(6.dp)
                Note("In shorter months it is the last day.")
            }
            Gap(16.dp)
            Label("Remind me")
            Gap(8.dp)
            Choices(Bill.REMINDERS, before, ::beforeText, "bill_before") { before = it }
            Gap(18.dp)
            WideButton("SAVE", "bill_save", GreenChromeForge, enabled = name.isNotBlank() && cents != null && cents > 0 && due != null) {
                if (cents != null && due != null) {
                    // The 31st stays the 31st, even if the next one shown is the 30th.
                    val first = if (old != null && old.rhythm == rhythm && due == old.next(today)) old.first else due
                    model.saveBill(Bill(old?.id ?: Bill.newId(), name, cents, rhythm, first, before, (old ?: offer)?.paid?.takeIf { it < due }), onDone)
                }
            }
            if (old != null) {
                Gap(14.dp)
                DeleteButton("DELETE IT", "Delete ${old.name}? I won't remind you any more.", "bill_delete") { model.deleteBill(old, onDone) }
            }
        }
    }
}

/** In front of the name of an offer, where the id of a bill would stand. */
private const val OFFER = "offer:"

internal fun beforeText(days: Int) = when (days) {
    0 -> "ON THE DAY"
    1 -> "1 DAY BEFORE"
    7 -> "1 WEEK BEFORE"
    14 -> "2 WEEKS BEFORE"
    else -> "$days DAYS BEFORE"
}
