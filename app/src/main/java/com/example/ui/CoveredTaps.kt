package com.example.ui

import android.view.MotionEvent
import android.widget.Toast
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext

/**
 * Against tapjacking: another app lays a window over this one, so that the user taps something they don't see. Taps that
 * come through such a window do nothing in here. It is what Android's filterTouchesWhenObscured does for its own views.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.ignoresCoveredTaps() = composed {
    val context = LocalContext.current
    val finger = remember { object { var isCovered = false } }
    motionEventSpy { touch ->
        finger.isCovered = touch.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0
        if (finger.isCovered && touch.actionMasked == MotionEvent.ACTION_DOWN) {
            Toast.makeText(context, COVERED, Toast.LENGTH_LONG).show()
        }
    }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                // Goes before the buttons in here.
                val touch = awaitPointerEvent(PointerEventPass.Initial)
                if (finger.isCovered) touch.changes.forEach { it.consume() }
            }
        }
    }
}

private const val COVERED = "Another app covers this screen. Close it, then tap again."
