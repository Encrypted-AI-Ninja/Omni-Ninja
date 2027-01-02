package com.example.data

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine

/** Pathway D: what the app does when the network is gone. */
class Blackout(context: Context) {
    private val pathway = Pathways(context).blackout
    private val internet = Internet(context)
    private val log = SurvivalLog(context)

    /** True while the phone has to help itself. */
    val isNow: Boolean
        get() = pathway.isOn && !internet.isReachable

    /** Writes down when the network goes and comes back. Goes on until it is cancelled. */
    suspend fun keepLog() =
        combine(pathway.changes, internet.changes) { isOn, isReachable -> if (isOn) isReachable else null }.collectLatest { isReachable ->
            if (isReachable == false) delay(HICCUP)
            if (isReachable != null) log.networkIs(isReachable)
        }

    private companion object {
        /** In milliseconds. Changing from Wi-Fi to the mobile network takes a moment too, and is no blackout. */
        const val HICCUP = 10_000L
    }
}
