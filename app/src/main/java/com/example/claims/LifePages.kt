package com.example.claims

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** Shows one page and remembers the way back. [visit] is where a reminder wants to go while the pages are open. */
@Composable
fun LifePages(model: LifeModel, first: Place, visit: MutableState<Place?> = remember { mutableStateOf(null) }, onClose: () -> Unit) {
    // As text, so that Android can keep it while the app is away.
    var way by rememberSaveable { mutableStateOf(wayTo(first).joinToString("\n")) }
    val places = way.lines().mapNotNull(Place::of).ifEmpty { listOf(Place(LifePage.Money)) }

    fun go(to: Place) {
        model.news = null
        way = (places + to).joinToString("\n")
    }

    /** Leaves the page, maybe for another one in its place. News stay, because they tell why. */
    fun leave(to: Place? = null) {
        val rest = places.dropLast(1) + listOfNotNull(to)
        if (rest.isEmpty()) onClose() else way = rest.joinToString("\n")
    }

    fun back() {
        if (places.last().page == LifePage.Import) model.statement.cancel()
        model.news = null
        leave()
    }

    LaunchedEffect(visit.value) {
        visit.value?.let {
            way = wayTo(it).joinToString("\n")
            visit.value = null
        }
    }
    BackHandler { back() }

    val place = places.last()
    when (place.page) {
        LifePage.Money -> MoneyPage(model, ::go, ::back)
        LifePage.Import -> ImportPage(model, onDone = { leave() }, ::back)
        LifePage.Entry -> EntryPage(model, place.id, onDone = { leave() }, ::back)
        LifePage.Listening -> ListeningPage(model, ::back)
        LifePage.Bills -> BillsPage(model, place.id, ::go, ::back)
        LifePage.Bill -> BillPage(model, place.id, onDone = { leave() }, ::back)
        LifePage.Claims -> ClaimsPage(model, ::go, ::back)
        LifePage.NewClaim -> NewClaimPage(model, onDone = { id -> leave(Place(LifePage.Claim, id)) }, ::back)
        LifePage.Claim -> ClaimPage(model, place.id, onGone = { leave() }, ::back)
        LifePage.Calls -> CallsPage(model, ::go, ::back)
        LifePage.Call -> CallPage(model, place.id, ::go, onGone = { leave() }, ::back)
    }
}

/** Behind a single claim or call lies its list. */
private fun wayTo(place: Place): List<Place> = when {
    place.page == LifePage.Claims && place.id != null -> listOf(Place(LifePage.Claims), Place(LifePage.Claim, place.id))
    place.page == LifePage.Calls && place.id != null -> listOf(Place(LifePage.Calls), Place(LifePage.Call, place.id))
    else -> listOf(place)
}
