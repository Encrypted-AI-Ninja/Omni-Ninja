package com.example.ime

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.example.R

/**
 * Logins, aliases and codes from the phone's password manager, such as Proton Pass, for the strip above the keys.
 * Android draws them there by itself, and a tap goes straight to the password manager. The keyboard never learns what
 * they say, and nothing goes through the clipboard.
 */
class Logins(private val context: Context) {
    /** Empty while the password manager has nothing to offer. */
    var chips by mutableStateOf(emptyList<View>())
        private set

    private var round = 0

    /**
     * What the password manager should know before it makes an offer. Null if this phone can't draw chips.
     *
     * @param abilities the kinds of chips the phone can draw
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun request(abilities: Bundle, look: KeyLook): InlineSuggestionsRequest? {
        if (UiVersions.INLINE_UI_VERSION_1 !in UiVersions.getVersions(abilities)) return null
        val smallest = Size(dp(36), dp(HEIGHT))
        val largest = Size(dp(300), dp(HEIGHT))
        val styles = UiVersions.newStylesBuilder().addStyle(style(look)).build()
        val chip = InlinePresentationSpec.Builder(smallest, largest).setStyle(styles).build()
        return InlineSuggestionsRequest.Builder(listOf(chip)).setMaxSuggestionCount(MOST).build()
    }

    private fun style(look: KeyLook): InlineSuggestionUi.Style {
        val back = Icon.createWithResource(context, R.drawable.login_chip).setTint(look.accent.toArgb())
        val font = if (look.isNinja) "sans-serif-condensed" else "sans-serif-medium"
        return InlineSuggestionUi.newStyleBuilder()
            .setChipStyle(ViewStyle.Builder().setBackground(back).setPadding(dp(10), 0, dp(10), 0).build())
            .setSingleIconChipStyle(ViewStyle.Builder().setBackground(back).setPadding(dp(8), 0, dp(8), 0).build())
            .setTitleStyle(textStyle(look.words.toArgb(), 15f).setTypeface(font, Typeface.BOLD).build())
            .setSubtitleStyle(textStyle(look.tools.toArgb(), 12f).setTypeface(font, Typeface.NORMAL).build())
            .build()
    }

    private fun textStyle(color: Int, size: Float) =
        TextViewStyle.Builder().setTextColor(color).setTextSize(size).setLayoutMargin(dp(5), 0, dp(5), 0)

    @RequiresApi(Build.VERSION_CODES.R)
    fun show(offer: InlineSuggestionsResponse) = show(
        offer.inlineSuggestions.map { suggestion ->
            { done -> suggestion.inflate(context, Size(WRAP_CONTENT, WRAP_CONTENT), context.mainExecutor, done) }
        },
    )

    /** @param offers each of them draws one chip and hands it over, or null if it can't. No offers take the old chips away. */
    fun show(offers: List<(done: (View?) -> Unit) -> Unit>) {
        val mine = ++round
        if (offers.isEmpty()) chips = emptyList()
        val drawn = arrayOfNulls<View>(offers.size)
        offers.forEachIndexed { i, draw ->
            draw { chip ->
                drawn[i] = chip
                if (round == mine) chips = drawn.filterNotNull()
            }
        }
    }

    /** They belong to the field that was left. */
    fun clear() = show(emptyList())

    private fun dp(size: Int) = (size * context.resources.displayMetrics.density).toInt()

    companion object {
        /** In dp, like the buttons in the strip. */
        const val HEIGHT = 40

        private const val MOST = 10
    }
}

/**
 * Chips side by side, which can be scrolled. Android draws them on top of the keyboard, so each of them has to be told
 * where this row ends.
 */
internal class LoginRow(context: Context) : HorizontalScrollView(context) {
    private val row = LinearLayout(context)

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(row)
    }

    fun show(chips: List<View>) {
        if (chips == List(row.childCount, row::getChildAt)) return
        row.removeAllViews()
        scrollTo(0, 0)
        val gap = (6 * resources.displayMetrics.density).toInt()
        for (chip in chips) {
            (chip.parent as? ViewGroup)?.removeView(chip) // The strip was away in the meantime.
            // Android's chips have no size of their own. It stands in here.
            val size = chip.layoutParams ?: ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            row.addView(chip, LinearLayout.LayoutParams(size.width, size.height).apply { marginEnd = gap })
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        clip()
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        clip()
    }

    private fun clip() {
        for (i in 0 until row.childCount) {
            val chip = row.getChildAt(i)
            val start = (scrollX - chip.left).coerceIn(0, chip.width)
            val end = (scrollX + width - chip.left).coerceIn(0, chip.width)
            chip.clipBounds = Rect(start, 0, end, chip.height)
        }
    }
}
