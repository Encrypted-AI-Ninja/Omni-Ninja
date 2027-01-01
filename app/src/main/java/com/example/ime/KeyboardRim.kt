package com.example.ime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the open keyboard begins, for the ninja who likes to do his push-ups there. */
object KeyboardRim {
    private val _top = MutableStateFlow<Int?>(null)

    /** In pixels from the top of the screen. Null while the keyboard is closed. */
    val top: StateFlow<Int?> = _top.asStateFlow()

    fun isAt(y: Int?) {
        _top.value = y
    }
}
