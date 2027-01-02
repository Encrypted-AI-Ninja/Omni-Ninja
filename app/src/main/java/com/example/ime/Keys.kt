package com.example.ime

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** What a key does. */
sealed interface Key {
    /** Types a letter, a digit, a sign or an emoji. */
    data class Sign(val text: String) : Key

    /** Types one of the user's macros, counted from 0. */
    data class Macro(val number: Int) : Key

    data class Turn(val page: Page) : Key

    data object Shift : Key

    data object Backspace : Key

    data object Space : Key

    data object Enter : Key
}

enum class Page { Letters, Symbols, MoreSymbols, Emoji, Numbers }

/** A key and its width. The keyboard is ten units wide. */
data class KeyCap(val key: Key, val width: Float = 1f)

data class KeyRow(val keys: List<KeyCap>, val indent: Float = 0f)

fun openingPage(field: Field) = if (field.wantsNumbers) Page.Numbers else Page.Letters

fun rowsOf(page: Page, field: Field): List<KeyRow> = when (page) {
    Page.Letters -> listOf(
        DIGITS,
        signs("q w e r t y u i o p"),
        signs("a s d f g h j k l", indent = 0.5f),
        KeyRow(listOf(KeyCap(Key.Shift, 1.5f)) + signs("z x c v b n m").keys + KeyCap(Key.Backspace, 1.5f)),
        bottomRow(
            turn = if (field.wantsNumbers) Page.Numbers else Page.Symbols,
            comma = if (field.isEmail) "@" else if (field.isWebAddress) "/" else ",",
        ),
    )
    Page.Symbols -> listOf(
        DIGITS,
        signs("@ # $ % & - + ( ) /"),
        signs("""* " ' : ; ! ? \ _ ="""),
        KeyRow(
            listOf(KeyCap(Key.Turn(Page.MoreSymbols), 1.5f)) +
                List(MACROS) { KeyCap(Key.Macro(it), 7f / MACROS) } +
                KeyCap(Key.Backspace, 1.5f),
        ),
        bottomRow(turn = Page.Letters),
    )
    Page.MoreSymbols -> listOf(
        DIGITS,
        signs("[ ] { } < > ^ ~ | `"),
        signs("€ £ ¥ ¢ ° • © ® ™ §"),
        KeyRow(
            listOf(KeyCap(Key.Turn(Page.Symbols), 1.5f)) + signs("“ ” … – — × ÷").keys + KeyCap(Key.Backspace, 1.5f),
        ),
        bottomRow(turn = Page.Letters),
    )
    Page.Emoji -> listOf(
        DIGITS,
        signs("😂 ❤️ 🤣 👍 😭 🙏 😘 🥰 😍 😊"),
        signs("🔥 🎉 ✨ 🚀 💀 👻 👀 🤷 🙌 😅"),
        signs("😎 🥳 🤔 👏 💩 🤮 🤡 🍿 🍔 🍺"),
        KeyRow(
            listOf(
                KeyCap(Key.Turn(Page.Symbols), 1.5f),
                KeyCap(Key.Turn(Page.Letters), 1.5f),
                KeyCap(Key.Space, 4f),
                KeyCap(Key.Backspace, 1.5f),
                KeyCap(Key.Enter, 1.5f),
            ),
        ),
    )
    Page.Numbers -> listOf(
        numberRow("1 2 3", Key.Sign("-")),
        numberRow("4 5 6", Key.Sign("/")),
        numberRow("7 8 9", Key.Backspace),
        numberRow("* 0 #", Key.Enter),
        KeyRow(
            listOf(KeyCap(Key.Turn(Page.Letters), 1.5f)) +
                signs("+ ,", width = 1.25f).keys +
                KeyCap(Key.Space, 3.5f) +
                signs(". :", width = 1.25f).keys,
        ),
    )
}

const val MACROS = 3

private val DIGITS = signs("1 2 3 4 5 6 7 8 9 0")

private fun signs(signs: String, indent: Float = 0f, width: Float = 1f) =
    KeyRow(signs.split(" ").map { KeyCap(Key.Sign(it), width) }, indent)

private fun numberRow(digits: String, last: Key) = KeyRow(signs(digits, width = 2.6f).keys + KeyCap(last, 2.2f))

private fun bottomRow(turn: Page, comma: String = ",") = KeyRow(
    listOf(
        KeyCap(Key.Turn(turn), 1.5f),
        KeyCap(Key.Turn(Page.Emoji)),
        KeyCap(Key.Sign(comma)),
        KeyCap(Key.Space, 4f),
        KeyCap(Key.Sign(".")),
        KeyCap(Key.Enter, 1.5f),
    ),
)

/** A key in its place on the screen. */
class PlacedKey(val key: Key, val bounds: Rect) {
    var isPressed by mutableStateOf(false)
}

/** Where the keys are, when they fill this area. */
class KeyMap(rows: List<KeyRow>, private val area: Rect) {
    private val rowHeight = area.height / rows.size

    private val rows = rows.mapIndexed { i, row ->
        val unit = area.width / 10
        var left = row.indent
        row.keys.map { cap ->
            val right = left + cap.width
            val bounds = Rect(left * unit, i * rowHeight, right * unit, (i + 1) * rowHeight).translate(area.topLeft)
            PlacedKey(cap.key, bounds).also { left = right }
        }
    }

    val keys = this.rows.flatten()

    /** The key under a finger, or the nearest one. Null if the finger is off the keys. */
    fun at(point: Offset): PlacedKey? {
        if (point.y < area.top - rowHeight / 2 || point.y > area.bottom + rowHeight / 2) return null
        val row = rows[((point.y - area.top) / rowHeight).toInt().coerceIn(rows.indices)]
        return row.minBy { maxOf(it.bounds.left - point.x, point.x - it.bounds.right) }
    }
}
