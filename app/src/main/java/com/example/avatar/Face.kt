package com.example.avatar

import android.content.Context
import com.example.data.Saved

/** The color of his eyes and of his voice. */
enum class MaskLight(val label: String, val color: Int?) {
    /** Everybody who speaks out of him has a color. */
    Auto("AUTO", null),
    Green("GREEN", 0xFF40F096.toInt()),
    Cyan("CYAN", 0xFF5AE6FF.toInt()),
    Gold("GOLD", 0xFFFFC450.toInt()),
    ;

    val next get() = entries[(ordinal + 1) % entries.size]

    /** @param own the color of who speaks */
    fun or(own: MaskLight) = color ?: own.color ?: Green.color!!

    companion object {
        fun saved(context: Context) = Saved.choice(context, "mask_light", Auto)
    }
}

/** His eyes and brows. Everything but the gaze goes from 0 to 1. The gaze is in radians to his left and up. */
data class EyeLook(
    val blinkLeft: Float = 0f,
    val blinkRight: Float = 0f,
    val wide: Float = 0f,
    val squint: Float = 0f,
    val browUp: Float = 0f,
    val browDown: Float = 0f,
    /** The inner ends of the brows go up, as when he is worried. */
    val browInner: Float = 0f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
)
