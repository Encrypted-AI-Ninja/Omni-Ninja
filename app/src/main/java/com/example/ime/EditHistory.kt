package com.example.ime

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * One step that can be undone: [removed] went away and [added] came in its place.
 *
 * @property at where it happened, counted from the start of the text, or -1 if the app does not say
 * @property context what stood right before it
 */
data class Edit(val at: Int, val removed: String, val added: String, val context: String = "")

/** What was typed into one field since the keyboard opened. */
class EditHistory {
    private val done = ArrayDeque<Edit>()
    private val undone = ArrayDeque<Edit>()

    /** False after ready-made text, which the letters behind it are not a part of. */
    private var isOpen = false

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    val next: Edit?
        get() = done.lastOrNull()

    val nextRedo: Edit?
        get() = undone.lastOrNull()

    /** Letters of one word, and signs deleted one after another, become a single step. */
    fun add(edit: Edit, isSmall: Boolean) {
        val last = done.lastOrNull()
        val joined = if (isSmall && isOpen && last != null && undone.isEmpty()) join(last, edit) else null
        if (joined != null) done.removeLast()
        done += joined ?: edit
        if (done.size > LIMIT) done.removeFirst()
        undone.clear()
        isOpen = isSmall
        update()
    }

    fun undid() {
        undone += done.removeLast()
        isOpen = false
        update()
    }

    fun redid() {
        done += undone.removeLast()
        isOpen = false
        update()
    }

    fun clear() {
        done.clear()
        undone.clear()
        update()
    }

    private fun join(last: Edit, edit: Edit): Edit? {
        val isNextLetter = edit.removed.isEmpty() &&
            last.added.isNotEmpty() &&
            edit.at == last.at + last.added.length &&
            !(last.added.last().isWhitespace() && !edit.added.first().isWhitespace())
        val isNextDeletion = edit.added.isEmpty() && last.added.isEmpty() && edit.at + edit.removed.length == last.at
        return when {
            edit.at < 0 || last.at < 0 -> null
            isNextLetter -> last.copy(added = last.added + edit.added)
            isNextDeletion -> edit.copy(removed = edit.removed + last.removed)
            else -> null
        }
    }

    private fun update() {
        canUndo = done.isNotEmpty()
        canRedo = undone.isNotEmpty()
    }

    private companion object {
        const val LIMIT = 50
    }
}
