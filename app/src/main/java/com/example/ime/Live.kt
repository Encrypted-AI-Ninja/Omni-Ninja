package com.example.ime

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.Vpn
import com.example.ears.Call
import com.example.ears.Kind
import com.example.ears.Unread
import com.example.ears.Waiting
import com.example.files.Radar
import com.example.voice.MemoRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is going on while the user types: for the row of pills above the strip. */
class Live(private val context: Context, private val scope: CoroutineScope, recorder: MemoRecorder) {
    private val vpn = Vpn(context)
    private val radar = Radar(context)

    var isVpnOn by mutableStateOf(vpn.isOn)
        private set

    /** Only people with Proton's app see the red light: the others may not want a VPN at all. */
    var hasProtonVpn by mutableStateOf(false)
        private set

    var waiting by mutableStateOf(emptyList<Waiting>())
        private set

    /** Null while nobody calls and nobody is on the phone. */
    var call by mutableStateOf<Call?>(null)
        private set

    /** How many files lie in Downloads, if there are too many. */
    var pile by mutableStateOf<Int?>(null)
        private set

    /** In milliseconds. Null while nothing is recorded. */
    var recording by mutableStateOf<Long?>(null)
        private set

    /** True while something is read out loud for the user. The ninja's jokes do not count. */
    var isReading by mutableStateOf(false)

    private var lookedAt = -QUARTER

    init {
        scope.launch { vpn.changes.collect { isVpnOn = it } }
        scope.launch { Unread.all.collect { waiting = it } }
        scope.launch { Unread.call.collect { call = it } }
        scope.launch { recorder.length.collect { length -> recording = length?.let { it / 1_000 * 1_000 } } }
    }

    /** How many messages wait, for each kind that has any. */
    fun counts(): List<Pair<Kind, Int>> = Kind.entries.map { kind -> kind to waiting.filter { it.kind == kind }.sumOf { it.count } }.filter { it.second > 0 }

    /** When the keyboard opens. Counting the files costs a moment, so it happens four times an hour at most. */
    fun look(now: Long = android.os.SystemClock.elapsedRealtime()) {
        scope.launch {
            hasProtonVpn = withContext(Dispatchers.Default) { vpn.hasProton }
            if (now - lookedAt < QUARTER) return@launch
            lookedAt = now
            pile = radar.pile()
        }
    }

    fun openVpn() = vpn.open()

    private companion object {
        /** Of an hour. */
        const val QUARTER = 900_000L
    }
}
