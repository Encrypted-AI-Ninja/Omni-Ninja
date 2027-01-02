package com.example.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.EditorInfo.IME_ACTION_NONE
import android.view.inputmethod.EditorInfo.IME_ACTION_UNSPECIFIED
import android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
import android.view.inputmethod.EditorInfo.IME_MASK_ACTION

/** What the keyboard has to know about the text field it types into. */
class Field(info: EditorInfo) {
    private val type = info.inputType
    private val id = info.fieldId
    private val kind = type and InputType.TYPE_MASK_CLASS
    private val isText = kind == InputType.TYPE_CLASS_TEXT
    private val variation = if (isText) type and InputType.TYPE_MASK_VARIATION else -1

    /** The app the field belongs to. */
    val app: String = info.packageName.orEmpty()

    fun isSameAs(other: Field) = app == other.app && id == other.id && type == other.type

    /** A terminal or a game. It has no text and only understands key presses. */
    val isBareKeys = kind == InputType.TYPE_NULL

    val isPassword = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
        variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
        variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
        (kind == InputType.TYPE_CLASS_NUMBER &&
            type and InputType.TYPE_MASK_VARIATION == InputType.TYPE_NUMBER_VARIATION_PASSWORD)

    /** A password, or a field in a browser's private tab. Nothing from it is remembered or sent. */
    val isPrivate = isPassword || info.imeOptions and NO_LEARNING != 0

    val isEmail = variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
        variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS

    val isWebAddress = variation == InputType.TYPE_TEXT_VARIATION_URI

    val wantsNumbers = kind == InputType.TYPE_CLASS_NUMBER ||
        kind == InputType.TYPE_CLASS_PHONE ||
        kind == InputType.TYPE_CLASS_DATETIME

    /** Ordinary words, which can be checked for typos. */
    val hasWords = isText && !isPassword && !isEmail && !isWebAddress &&
        type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

    val isMultiLine = isText &&
        type and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0

    /** What the enter key does here: one of Android's actions such as search or send, or null. */
    val enterAction: Int? = when {
        isBareKeys || info.imeOptions and IME_FLAG_NO_ENTER_ACTION != 0 -> null
        info.actionLabel != null -> info.actionId
        else -> (info.imeOptions and IME_MASK_ACTION).takeUnless { it == IME_ACTION_NONE || it == IME_ACTION_UNSPECIFIED }
    }

    /** The field's own name for its enter key. */
    val enterLabel: String? = info.actionLabel?.toString()

    /** When the field wants capitals: in every word, every sentence, everywhere or never. */
    val capitals = if (isText && !isPassword && !isEmail && !isWebAddress) type and ALL_CAPITALS else 0

    private companion object {
        /** EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, which Android 7 does not name yet. */
        const val NO_LEARNING = 0x1000000

        const val ALL_CAPITALS = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
            InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }
}
