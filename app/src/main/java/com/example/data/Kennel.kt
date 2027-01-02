package com.example.data

import android.content.Context
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** Where the ninja sits while he is locked up. */
enum class KennelPlace(val label: String) {
    Corner("TINY CAGE IN A CORNER"),
    Hub("OUT OF SIGHT, IN THE DOJO"),
}

/** Cage #13. While he is in it, he is silent, shows no messages and goes nowhere. */
class Kennel(context: Context) {
    private val lock = SavedSwitch(context, "ninja_caged")
    val place = Saved.choice(context, "kennel_place", KennelPlace.Corner)

    var isCaged: Boolean
        get() = lock.isOn
        set(value) {
            lock.isOn = value
        }

    /** Starts with what is true now. */
    val changes: Flow<Boolean> = lock.changes
}

/** Tells everybody in the app whether they may make a noise on their own account. What the user taps for is always allowed. */
class Quiet(context: Context) {
    private val mute = SavedSwitch.ninjaMuted(context)
    private val kennel = Kennel(context)
    private val bounds = Bounds(context)

    val isOn get() = mute.isOn || kennel.isCaged || isListening.value || bounds.isOn

    /** Starts with what is true now. */
    val changes: Flow<Boolean> = combine(mute.changes, kennel.changes, isListening, bounds.changes) { all -> all.any { it } }.distinctUntilChanged()

    companion object {
        /** True while a microphone of the app is open. It would hear the ninja's jokes too. */
        val isListening = MutableStateFlow(false)
    }
}

/** The user has told him to kick rocks. Until the time is up he is neither seen nor heard. */
class Bounds(context: Context) {
    private val until = Saved.number(context, "bounds_until", 0)

    val isOn get() = left(until.value) > 0

    @OptIn(ExperimentalCoroutinesApi::class)
    val changes: Flow<Boolean> = until.changes.transformLatest {
        if (left(it) > 0) {
            emit(true)
            delay(left(it))
        }
        emit(false)
    }

    fun start(millis: Long) {
        until.value = ((System.currentTimeMillis() + millis) / 1_000).toInt()
    }

    fun end() {
        until.value = 0
    }

    /** In milliseconds. */
    private fun left(until: Int) = until * 1_000L - System.currentTimeMillis()
}

/** True while the floating ninja may walk around by himself. */
fun ninjaRoams(context: Context) = SavedSwitch(context, "ninja_roams", isOnAtFirst = true)
