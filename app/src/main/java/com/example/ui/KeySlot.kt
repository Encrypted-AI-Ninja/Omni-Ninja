package com.example.ui

import android.content.Context
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.BrainReply
import com.example.data.Brains
import com.example.data.SavedSlotFour
import com.example.data.SlotFour
import com.example.ime.Clips
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The place for the user's key to one of the AIs. */
class KeySlot(private val context: Context, val brain: Brain, private val brains: Brains, private val scope: CoroutineScope) {
    private val key = BrainKey(context, brain)
    private val savedSlotFour = SavedSlotFour(context)

    /** What stands in slot 4. Null if it is empty, and for all other brains. */
    val slotFour: StateFlow<SlotFour?> = savedSlotFour.changes.stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    /** Null until the phone has looked. */
    val hasKey: StateFlow<Boolean?> = (if (brain == Brain.Custom) savedSlotFour.changes.map { it != null } else key.isSaved)
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    /** What the last save or check of the key found out. */
    private val _report = MutableStateFlow<BrainReply?>(null)
    val report: StateFlow<BrainReply?> = _report.asStateFlow()

    fun save(text: String) = change(text) { key.save(text) }

    /** Fills slot 4. */
    fun save(address: String, model: String, token: String) = change(token) { savedSlotFour.save(address, model, token) }

    /** Puts the phone's own AI into slot 4. */
    fun usePhone() = change("") { savedSlotFour.savePhone() }

    private fun change(secret: String, save: suspend () -> String?) {
        scope.launch {
            val problem = save()
            if (problem == null) {
                Clips(context).forget(secret)
                check()
            } else {
                _report.value = BrainReply.Problem(problem)
            }
        }
    }

    /** Puts a new key in the place of the old one. If its maker says that the new one does not work, the old one comes back. */
    fun rotate(text: String) {
        if (_isChecking.value) return
        _report.value = null
        scope.launch {
            val old = key.get()
            val problem = if (text.filterNot { it.isWhitespace() } == old) SAME_KEY else key.save(text)
            if (problem != null) {
                _report.value = BrainReply.Problem(problem)
                return@launch
            }
            Clips(context).forget(text)
            _isChecking.value = true
            val reply = brains.checkKey(brain)
            _isChecking.value = false
            _report.value = when {
                reply is BrainReply.Answer -> BrainReply.Answer("The new key works and has taken over.")
                old != null && (reply as BrainReply.Problem).isBadKey && key.save(old) == null -> BrainReply.Problem("The new key doesn't work, so the old one stays. Copy the new one again.")
                else -> reply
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
        scope.launch { if (brain == Brain.Custom) savedSlotFour.remove() else key.remove() }
    }

    fun forgetReport() {
        _report.value = null
    }

    private companion object {
        const val SAME_KEY = "That is the key that is saved already. Copy the new one first."
    }
}
