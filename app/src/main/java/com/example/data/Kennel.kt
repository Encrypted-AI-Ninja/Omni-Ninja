package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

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

    val isOn get() = mute.isOn || kennel.isCaged || isListening.value

    /** Starts with what is true now. */
    val changes: Flow<Boolean> = combine(mute.changes, kennel.changes, isListening) { muted, caged, listening -> muted || caged || listening }.distinctUntilChanged()

    companion object {
        /** True while a microphone of the app is open. It would hear the ninja's jokes too. */
        val isListening = MutableStateFlow(false)
    }
}

/** True while he wears his mask over mouth and nose. */
fun ninjaMask(context: Context) = SavedSwitch(context, "ninja_mask", isOnAtFirst = true)

/** True while the floating ninja may walk around by himself. */
fun ninjaRoams(context: Context) = SavedSwitch(context, "ninja_roams", isOnAtFirst = true)
