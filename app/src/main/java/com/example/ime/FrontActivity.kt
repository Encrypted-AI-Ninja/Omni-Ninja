package com.example.ime

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.setDarkContent
import com.example.ui.Body
import com.example.ui.CarbonRedForge
import com.example.ui.ForgedButton
import com.example.ui.ForgedCard
import com.example.ui.Gap
import com.example.ui.Heading
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Android lets the phone's own AI work only for the app that is in front, and a keyboard never is. This screen steps in front
 * of the user's app for as long as the AI needs. Then the text field and the keyboard come back.
 */
class FrontActivity : ComponentActivity() {
    private val visit = current

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (visit == null) return finish()
        visit.screen = this
        setDarkContent { Waiting(onCancel = ::finish) }
    }

    override fun onResume() {
        super.onResume()
        visit?.arrival?.complete(Unit)
    }

    override fun onStop() {
        super.onStop()
        visit?.departure?.complete(Unit)
        finish()
    }

    private class Visit {
        val arrival = CompletableDeferred<Unit>()
        val departure = CompletableDeferred<Unit>()
        var screen: FrontActivity? = null
    }

    companion object {
        /** In milliseconds. */
        private const val PATIENCE = 5_000L

        /** What the screen is there for. Only used on the main thread. */
        private var current: Visit? = null

        /** Returns null if the user leaves the screen before the work is done. */
        suspend fun <T : Any> inFront(context: Context, work: suspend () -> T): T? {
            val visit = Visit()
            current = visit
            context.startActivity(Intent(context, FrontActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            try {
                withTimeoutOrNull(PATIENCE) { visit.arrival.await() } ?: return null
                return coroutineScope {
                    val result = async { work() }
                    select<T?> {
                        result.onAwait { it }
                        visit.departure.onAwait { null }
                    }.also { result.cancel() }
                }
            } finally {
                if (current === visit) current = null
                visit.screen?.finish()
            }
        }
    }
}

@Composable
private fun Waiting(onCancel: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).safeDrawingPadding().padding(20.dp), Alignment.Center) {
        ForgedCard(Modifier.widthIn(max = 420.dp)) {
            SpinningStar(R.drawable.star_six, null, Modifier.align(Alignment.CenterHorizontally).size(84.dp))
            Gap(14.dp)
            Heading("THIS PHONE IS THINKING", Modifier.align(Alignment.CenterHorizontally))
            Gap(8.dp)
            Body("Your text stays on this phone. The keyboard comes right back with the answer.", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Gap(18.dp)
            ForgedButton("CANCEL", CarbonRedForge, onCancel, Modifier.fillMaxWidth())
        }
    }
}
