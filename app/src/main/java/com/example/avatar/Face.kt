package com.example.avatar

import android.content.Context
import com.example.data.Saved
import kotlin.math.abs

/** The color of the lights on his mask. */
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

/**
 * A mouth made of light. Everything goes from 0 to 1.
 *
 * @property open how far it is open
 * @property wide how far apart its corners are
 * @property round how much it looks like an O
 * @property smile how far the corners go up. Below 0 they go down.
 * @property smirk how much further the left one goes up
 * @property loud how strong the wave is that runs out to both sides
 * @property code how brightly the code rains down the rest of the mask
 */
data class MouthLook(
    val open: Float = 0f,
    val wide: Float = 0.5f,
    val round: Float = 0f,
    val teeth: Float = 0f,
    val tongue: Float = 0f,
    val smile: Float = 0f,
    val smirk: Float = 0f,
    val loud: Float = 0f,
    val code: Float = 0f,
) {
    fun isAbout(other: MouthLook) = listOf(open - other.open, wide - other.wide, round - other.round, teeth - other.teeth, tongue - other.tongue, smile - other.smile, smirk - other.smirk, loud - other.loud).all { abs(it) < 0.02f }

    companion object {
        /** What the lights show for each of the fifteen mouth shapes. */
        val OF = mapOf(
            Viseme.sil to MouthLook(),
            Viseme.PP to MouthLook(open = 0f, wide = 0.35f, round = 0.1f),
            Viseme.FF to MouthLook(open = 0.12f, wide = 0.5f, teeth = 1f),
            Viseme.TH to MouthLook(open = 0.25f, wide = 0.5f, teeth = 0.6f, tongue = 1f),
            Viseme.DD to MouthLook(open = 0.30f, wide = 0.55f, teeth = 0.8f),
            Viseme.kk to MouthLook(open = 0.38f, wide = 0.5f),
            Viseme.CH to MouthLook(open = 0.30f, wide = 0.2f, round = 0.5f, teeth = 0.7f),
            Viseme.SS to MouthLook(open = 0.14f, wide = 0.8f, teeth = 1f),
            Viseme.nn to MouthLook(open = 0.22f, wide = 0.5f, tongue = 0.8f),
            Viseme.RR to MouthLook(open = 0.30f, wide = 0.2f, round = 0.4f),
            Viseme.aa to MouthLook(open = 1f, wide = 0.55f, tongue = 0.6f),
            Viseme.E to MouthLook(open = 0.50f, wide = 0.85f, teeth = 0.5f),
            Viseme.I to MouthLook(open = 0.28f, wide = 1f, teeth = 0.7f),
            Viseme.O to MouthLook(open = 0.75f, wide = 0.1f, round = 0.45f),
            Viseme.U to MouthLook(open = 0.35f, wide = 0f, round = 0.75f),
        )

        /** The mixed shape for a mixed mouth, in the order of [Viseme]. What is missing to a whole mouth is at rest. */
        fun of(mouth: FloatArray?, smile: Float, smirk: Float): MouthLook {
            val rest = MouthLook(smile = smile, smirk = smirk, code = QUIET_CODE)
            if (mouth == null) return rest
            val sum = mouth.sum()
            val scale = 1 / maxOf(1f, sum)
            val quiet = (1 - sum).coerceAtLeast(0f)
            fun mix(of: (MouthLook) -> Float) = of(rest) * quiet + Viseme.entries.sumOf { (of(OF.getValue(it)) * mouth[it.ordinal] * scale).toDouble() }.toFloat()
            val open = mix { it.open }
            return MouthLook(open, mix { it.wide }, mix { it.round }, mix { it.teeth }, mix { it.tongue }, smile * (1 - 0.5f * open), smirk * (1 - open), loud = sum.coerceAtMost(1f) * (0.25f + 0.75f * open), code = QUIET_CODE + 0.35f * sum.coerceAtMost(1f))
        }

        /** While he says nothing. */
        private const val QUIET_CODE = 0.55f
    }
}

/** His eyes and brows. Everything but the gaze goes from 0 to 1. The gaze is in radians to his left and up. [glow] lights his eyes up in the color of the mask. */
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
    val glow: Float = 0f,
) {
    fun isAbout(other: EyeLook) = listOf(blinkLeft - other.blinkLeft, blinkRight - other.blinkRight, wide - other.wide, squint - other.squint, browUp - other.browUp, browDown - other.browDown, browInner - other.browInner, (gazeX - other.gazeX) * 4, (gazeY - other.gazeY) * 4, glow - other.glow).all { abs(it) < 0.02f }
}
