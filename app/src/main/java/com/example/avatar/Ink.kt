package com.example.avatar

import android.content.Context
import android.graphics.Bitmap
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

/** Makes a drawing of him: two tones, lines of ink, and the two pictures that [FacePainter] paints. */
internal class Ink(private val context: Context, private val engine: Engine, asset: FilamentAsset) {
    private val materials = listOf("toon", "face", "led", "ink").associateWith(::load)
    private val looks: Map<String, MaterialInstance> = materials.mapValues { it.value.createInstance() }
    private val painter = FacePainter()
    private val face = Painting(engine, FacePainter.SIZE, FacePainter.SIZE, Texture.InternalFormat.SRGB8_A8)
    private val lights = Painting(engine, FacePainter.LIGHTS_X, FacePainter.LIGHTS_Y, Texture.InternalFormat.RGBA8)
    private var clock = 0f
    private var eyes: EyeLook? = null
    private var mouth: MouthLook? = null
    private var color = 0

    init {
        val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE).apply { anisotropy = 4f }
        looks.getValue("face").setParameter("picture", face.texture, sampler)
        looks.getValue("led").setParameter("picture", lights.texture, sampler)
        for (name in SHADED) looks.getValue(name).run {
            setParameter("sun", -0.45f, 0.62f, 0.64f)
            setParameter("right", 1f, 0.16f, 0.14f)
        }
        val skins = engine.renderableManager
        for (entity in asset.renderableEntities) {
            val part = skins.getInstance(entity)
            for (i in 0 until skins.getPrimitiveCount(part)) looks[skins.getMaterialInstanceAt(part, i).name]?.let { skins.setMaterialInstanceAt(part, i, it) }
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
            for (name in SHADED) looks.getValue(name).setParameter("left", linear(Color.red(newColor)) * 0.8f, linear(Color.green(newColor)) * 0.8f, linear(Color.blue(newColor)) * 0.8f)
        }
        if (eyes?.isAbout(newEyes) != true && face.paint { painter.paint(it, newEyes) }) eyes = newEyes
        // The wave never stands still while he speaks.
        val isSame = newColor == color && newMouth.loud < 0.02f && mouth?.isAbout(newMouth) == true
        if (!isSame && lights.paint { painter.paintLights(it, newMouth, newColor, clock, isFar) }) {
            mouth = newMouth
            color = newColor
        }
    }

    private fun linear(part: Int) = (part / 255f).pow(2.2f)

    fun destroy() {
        for (look in looks.values) engine.destroyMaterialInstance(look)
        for (material in materials.values) engine.destroyMaterial(material)
        engine.destroyTexture(face.texture)
        engine.destroyTexture(lights.texture)
    }

    /** A picture on him that can be painted again. The engine reads one while the next one is painted. */
    private class Painting(private val engine: Engine, width: Int, height: Int, format: Texture.InternalFormat) {
        val texture: Texture = Texture.Builder().width(width).height(height).levels(6).sampler(Texture.Sampler.SAMPLER_2D).format(format)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE).build(engine)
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
        val SHADED = listOf("toon", "face")
    }
}
