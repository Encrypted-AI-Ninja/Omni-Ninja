package com.example.ime

/** How the keyboard looks and types. */
data class KeyboardSettings(
    val autoCapitals: Boolean = true,
    val autoCorrect: Boolean = false,
    val doubleSpacePeriod: Boolean = false,
)
