package com.example.avatar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.android.TextureHelper
import com.google.android.filament.gltfio.FilamentAsset
import java.nio.ByteBuffer
import kotlin.math.pow

/** Makes a drawing of him: the one from his model sheet, two tones and lines of ink for what flies and turns around it, and the two pictures that [FacePainter] paints. */
internal class Ink(private val context: Context, private val engine: Engine, asset: FilamentAsset) {
    private val materials = listOf("shell", "toon", "face", "led", "ink").associateWith(::load)
    private val looks: Map<String, MaterialInstance> = materials.mapValues { it.value.createInstance() }
    private val painter = FacePainter(FacePictures.from(context.assets))
    private val face = Painting(engine, FacePainter.SIZE, FacePainter.SIZE, Texture.InternalFormat.RGBA8)
    private val lights = Painting(engine, FacePainter.LIGHTS_X, FacePainter.LIGHTS_Y, Texture.InternalFormat.RGBA8)
    private val drawing = context.assets.open("ninja/drawing.webp").use { BitmapFactory.decodeStream(it)!! }.let { picture ->
        // The picture itself is not needed any more as soon as the engine has it.
        texture(engine, picture.width, picture.height, Texture.InternalFormat.SRGB8_A8, 9).also { texture ->
            TextureHelper.setBitmap(engine, texture, 0, picture, Handler(Looper.myLooper()!!)) { picture.recycle() }
            texture.generateMipmaps(engine)
        }
    }
    private var clock = 0f
    private var sinceLights = 0f
    private var eyes: EyeLook? = null
    private var mouth: MouthLook? = null
    private var color = 0

    init {
        val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE).apply { anisotropy = 4f }
        looks.getValue("face").setParameter("picture", face.texture, sampler)
        looks.getValue("led").setParameter("picture", lights.texture, sampler)
        looks.getValue("shell").setParameter("picture", drawing, sampler)
        looks.getValue("toon").run {
            setParameter("sun", -0.45f, 0.62f, 0.64f)
            setParameter("right", 1f, 0.16f, 0.14f)
        }
        val skins = engine.renderableManager
        for (entity in asset.renderableEntities) {
            val part = skins.getInstance(entity)
            for (i in 0 until skins.getPrimitiveCount(part)) {
                val name = skins.getMaterialInstanceAt(part, i).name
                looks[name]?.let { skins.setMaterialInstanceAt(part, i, it) }
                // First the face, and then the lights on it.
                skins.setBlendOrderAt(part, i, if (name == "led") 2 else 1)
            }
        }
    }

    private fun load(name: String): Material {
        val bytes = context.assets.open("ninja/$name.filamat").use { it.readBytes() }
        return Material.Builder().payload(ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { rewind() }, bytes.size).build(engine)
    }

    /** Paints again what has changed. */
    fun draw(newEyes: EyeLook, newMouth: MouthLook, newColor: Int, seconds: Float, isFar: Boolean) {
        clock += seconds
        if (newColor != color) {
            // The light from behind has the color of the mask.
            looks.getValue("toon").setParameter("left", linear(Color.red(newColor)) * 0.8f, linear(Color.green(newColor)) * 0.8f, linear(Color.blue(newColor)) * 0.8f)
        }
        if ((eyes?.isAbout(newEyes) != true || newColor != color) && face.paint { painter.paint(it, newEyes, newColor) }) eyes = newEyes
        // The code never stops falling. While he says nothing, a few pictures in a second are enough for it.
        sinceLights += seconds
        val isSame = newColor == color && newMouth.loud < 0.02f && mouth?.isAbout(newMouth) == true
        if ((!isSame || sinceLights > (if (isFar) 0.14f else 0.07f)) && lights.paint { painter.paintLights(it, newMouth, newColor, clock, isFar) }) {
            mouth = newMouth
            color = newColor
            sinceLights = 0f
        }
    }

    private fun linear(part: Int) = (part / 255f).pow(2.2f)

    fun destroy() {
        for (look in looks.values) engine.destroyMaterialInstance(look)
        for (material in materials.values) engine.destroyMaterial(material)
        engine.destroyTexture(drawing)
        engine.destroyTexture(face.texture)
        engine.destroyTexture(lights.texture)
    }

    /** A picture on him that can be painted again. The engine reads one while the next one is painted. */
    private class Painting(private val engine: Engine, width: Int, height: Int, format: Texture.InternalFormat) {
        val texture = texture(engine, width, height, format, 6)
        private val free = ArrayDeque(List(2) { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) })
        private val handler = Handler(Looper.myLooper()!!)

        /** False if the engine still needs all of them. */
        fun paint(draw: (Bitmap) -> Unit): Boolean {
            val picture = free.removeFirstOrNull() ?: return false
            draw(picture)
            TextureHelper.setBitmap(engine, texture, 0, picture, handler) { free += picture }
            texture.generateMipmaps(engine)
            return true
        }
    }

    private companion object {
        fun texture(engine: Engine, width: Int, height: Int, format: Texture.InternalFormat, levels: Int): Texture =
            Texture.Builder().width(width).height(height).levels(levels).sampler(Texture.Sampler.SAMPLER_2D).format(format).usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE).build(engine)
    }
}
