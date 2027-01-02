package com.example.avatar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.Saved
import java.lang.ref.WeakReference
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Which of the two the user likes to see. */
enum class NinjaStyle(val label: String, @param:DrawableRes val portrait: Int, val about: String) {
    Spiky("SPIKY HAIR", R.drawable.style_spiky, "The shinobi with the steel headband, a plain black mask and the red scarf."),
    Hooded("CLASSIC HOOD", R.drawable.style_hooded, "The one from the old days: armored hood, amber eyes, no words wasted."),
    ;

    companion object {
        fun saved(context: Context) = Saved.choice(context, "ninja_style", Spiky)
    }
}

/** How much of him is seen: down to the waist, or all of him. */
enum class Shot { Bust, Full }

/** A piece of the drawing. [x] and [y] are where its corner is on the sheet, and [scale] is how many of its dots make one of the sheet. */
class Layer(val picture: Bitmap, val x: Float, val y: Float, val scale: Float) {
    val wide get() = picture.width / scale
    val high get() = picture.height / scale

    /** A piece of it, with a picture of its own. */
    fun part(room: RectF): Layer {
        val left = ((room.left - x) * scale).roundToInt().coerceIn(0, picture.width - 1)
        val top = ((room.top - y) * scale).roundToInt().coerceIn(0, picture.height - 1)
        val right = ((room.right - x) * scale).roundToInt().coerceIn(left + 1, picture.width)
        val bottom = ((room.bottom - y) * scale).roundToInt().coerceIn(top + 1, picture.height)
        return Layer(Bitmap.createBitmap(picture, left, top, right - left, bottom - top).apply { setHasMipMap(true) }, x + left / scale, y + top / scale, scale)
    }
}

/** All pieces that are needed for one style and one shot. They are cut out of the user's own drawings: see tools/ninja_art. */
class NinjaArt(val style: NinjaStyle, val shot: Shot, private val layers: Map<String, Layer>) {
    operator fun get(name: String): Layer = layers.getValue(name)

    fun find(name: String): Layer? = layers[name]

    companion object {
        private const val FOLDER = "ninja/art"
        private val shelf = mutableMapOf<String, WeakReference<Layer>>()
        private val door = Mutex()

        private fun namesFor(style: NinjaStyle, shot: Shot) = when (style) {
            NinjaStyle.Spiky -> listOf("a_head", "a_hair", "a_ribbons", "a_tail", "brow_l", "brow_r", "lash_l", "lash_r", "iris") + if (shot == Shot.Bust) listOf("a_bust", "a_sash") else listOf("a_stand", "a_low", "a_star")
            NinjaStyle.Hooded -> listOf("b_head", "b_hair", "b_eyes", "b_body", "a_sash") + if (shot == Shot.Full) listOf("a_star") else emptyList()
        }

        /** Pieces that are already on the screen somewhere are not loaded again. */
        suspend fun load(context: Context, style: NinjaStyle, shot: Shot): NinjaArt = withContext(Dispatchers.IO) {
            door.withLock {
                val places by lazy { JSONObject(context.assets.open("$FOLDER/layers.json").use { it.readBytes().decodeToString() }) }
                val layers = namesFor(style, shot).associateWith { name ->
                    shelf[name]?.get() ?: run {
                        val picture = context.assets.open("$FOLDER/$name.webp").use { BitmapFactory.decodeStream(it)!! }
                        // So that he stays smooth when he is drawn small.
                        picture.setHasMipMap(true)
                        val place = places.optJSONObject(name)
                        Layer(picture, place.number("x"), place.number("y"), place.number("scale", 1f)).also { shelf[name] = WeakReference(it) }
                    }
                }
                NinjaArt(style, shot, layers)
            }
        }

        private fun JSONObject?.number(name: String, other: Float = 0f) = this?.optDouble(name, other.toDouble())?.toFloat() ?: other
    }
}
