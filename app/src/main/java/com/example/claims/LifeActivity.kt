package com.example.claims

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.setDarkContent

/** The pages behind the cards for money, bills, claims and call notes. */
enum class LifePage { Money, Import, Entry, Listening, Bills, Bill, Claims, NewClaim, Claim, Calls, Call }

/** Where somebody wants to go. @property id of the bill, the claim or the call, or null */
data class Place(val page: LifePage, val id: String? = null) {
    override fun toString() = page.name + id?.let { "|$it" }.orEmpty()

    companion object {
        fun of(text: String): Place? = LifePage.entries.find { it.name == text.substringBefore('|') }?.let { page -> Place(page, text.substringAfter('|', "").ifEmpty { null }) }
    }
}

/** The user's money, bills, claims and call notes. The cards in the app and the reminders lead here. */
class LifeActivity : ComponentActivity() {
    /** Where a reminder leads while the page is open already. */
    private val visit = mutableStateOf<Place?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val first = placeIn(intent)
        setDarkContent { LifePages(viewModel { LifeModel(application) }, first, visit, onClose = ::finish) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        visit.value = placeIn(intent)
    }

    companion object {
        private const val PAGE = "page"
        private const val ID = "id"

        fun intent(context: Context, page: LifePage, id: String? = null): Intent = Intent(context, LifeActivity::class.java).putExtra(PAGE, page.name).putExtra(ID, id)

        internal fun placeIn(intent: Intent): Place {
            val page = LifePage.entries.find { it.name == intent.getStringExtra(PAGE) } ?: LifePage.Money
            return Place(page, intent.getStringExtra(ID))
        }
    }
}
