package com.example.ime

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What happens when keys are touched. */
interface KeyActions {
    /** A finger landed on the key. */
    fun touched(key: Key)

    fun press(key: Key)

    /** Returns false if the key does nothing special when it is held. */
    fun hold(key: Key): Boolean

    /** Returns false if the swipe is switched off. */
    fun swipeLeft(): Boolean

    /** True if a long press on the space bar lights the fuse. */
    val isArmed: Boolean

    /** How far the fuse has burned down, from 0 to 1. Null when it is out. */
    fun fuse(burned: Float?)

    fun detonate()
}

/**
 * Turns fingers into key presses. A key types when its finger leaves, or when the next finger lands.
 * So fast thumbs keep their order, and a finger can still slide to the right letter.
 */
class Touches(
    private val scope: CoroutineScope,
    private val keyAt: (Offset) -> PlacedKey?,
    private val swipeLength: Float,
    private val actions: KeyActions,
) {
    /** The finger that landed last. The ones before it have done their work. */
    private var finger: Finger? = null

    private class Finger(val id: Long, val start: Offset, val time: Long, val first: Key) {
        var key: PlacedKey? = null
        var timer: Job? = null
        var isDone = false
    }

    fun down(id: Long, at: Offset, time: Long) {
        finger?.let { up(it.id) }
        val placed = keyAt(at) ?: return
        val key = placed.key
        val new = Finger(id, at, time, key)
        finger = new
        actions.touched(key)
        move(new, placed)
        if (key == Key.Shift || key == Key.Backspace) {
            new.isDone = true
            actions.press(key)
        }
    }

    fun move(id: Long, at: Offset, time: Long) {
        val moving = finger?.takeIf { it.id == id } ?: return
        if (isSwipeLeft(moving, at, time) && actions.swipeLeft()) return lift(moving)
        if (moving.isDone || moving.key?.isNear(at) == true) return
        move(moving, keyAt(at)?.takeIf { it.key == moving.first || it.key is Key.Sign && moving.first is Key.Sign })
    }

    fun up(id: Long) {
        val leaving = finger?.takeIf { it.id == id } ?: return
        val key = leaving.key?.key
        lift(leaving)
        if (key != null && !leaving.isDone) actions.press(key)
    }

    /** Android takes the touch back, for example when the keyboard closes. */
    fun cancel() {
        finger?.let { lift(it) }
    }

    private fun lift(leaving: Finger) {
        move(leaving, null)
        finger = null
    }

    private fun move(finger: Finger, next: PlacedKey?) {
        finger.timer?.cancel()
        finger.key?.isPressed = false
        finger.key = next
        next?.isPressed = true
        finger.timer = next?.let { scope.launch { hold(finger, it.key) } }
    }

    private suspend fun hold(finger: Finger, key: Key) {
        if (key == Key.Backspace) {
            delay(REPEAT_AFTER)
            repeat(LETTERS_BEFORE_WORDS) {
                actions.press(key)
                delay(EACH_LETTER)
            }
            while (true) {
                actions.hold(key)
                delay(EACH_WORD)
            }
        }
        if (key == Key.Space && actions.isArmed) return burn(finger)
        delay(HOLD)
        if (actions.hold(key)) finger.isDone = true
    }

    /** Lifting the finger before the end puts the fuse out, and nothing has happened. */
    private suspend fun burn(finger: Finger) {
        delay(FUSE_SHOWS)
        try {
            for (step in 0 until SPARKS) {
                actions.fuse(step / SPARKS.toFloat())
                delay((DETONATION - FUSE_SHOWS) / SPARKS)
            }
            finger.isDone = true
            actions.detonate()
        } finally {
            actions.fuse(null)
        }
    }

    private fun isSwipeLeft(finger: Finger, at: Offset, time: Long): Boolean {
        val way = at - finger.start
        return way.x < -swipeLength && abs(way.y) < -way.x / 2 && time - finger.time < SWIPE_TIME
    }

    /** A thumb rolls over the glass a little. That is no slide to another key. */
    private fun PlacedKey.isNear(point: Offset) = bounds.inflate(bounds.minDimension / 4).contains(point)

    private companion object {
        const val HOLD = 450L
        const val REPEAT_AFTER = 400L
        const val EACH_LETTER = 50L
        const val EACH_WORD = 160L
        const val LETTERS_BEFORE_WORDS = 24
        const val SWIPE_TIME = 600L

        /** Long enough that nobody blows up a text by accident. */
        const val DETONATION = 2_500L
        const val FUSE_SHOWS = 700L
        const val SPARKS = 12
    }
}
