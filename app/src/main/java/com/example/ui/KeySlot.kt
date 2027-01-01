package com.example.ui

import android.content.Context
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.ime.Clips
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The place for the user's key to one of the AIs. */
class KeySlot(private val context: Context, val brain: Brain, private val brains: Brains, private val scope: CoroutineScope) {
    private val key = BrainKey(context, brain)

    /** Null until the phone has looked. */
    val hasKey: StateFlow<Boolean?> = key.isSaved.stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    /** What the last save or check of the key found out. */
    private val _report = MutableStateFlow<BrainReply?>(null)
    val report: StateFlow<BrainReply?> = _report.asStateFlow()

    fun save(text: String) {
        scope.launch {
            val problem = key.save(text)
            if (problem == null) {
                Clips(context).forget(text)
                check()
            } else {
                _report.value = BrainReply.Problem(problem)
            }
        }
    }

    fun check() {
        if (_isChecking.value) return
        _isChecking.value = true
        _report.value = null
        scope.launch {
            _report.value = brains.checkKey(brain)
            _isChecking.value = false
        }
    }

    fun remove() {
        forgetReport()
        scope.launch { key.remove() }
    }

    fun forgetReport() {
        _report.value = null
    }
}
