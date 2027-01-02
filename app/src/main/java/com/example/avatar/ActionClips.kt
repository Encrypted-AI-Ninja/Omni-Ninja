package com.example.avatar

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.RequiresApi
import com.example.data.Saved
import java.io.File
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A short clip that plays in the place of the floating ninja, for example one from Google Flow. */
class ActionClip(val file: File) {
    val name: String get() = file.nameWithoutExtension.substringAfter('_')

    /** A moving picture can be see-through itself. A film is played with everything green in it taken out. */
    val isFilm get() = file.extension.lowercase() in FILMS

    companion object {
        val FILMS = setOf("mp4", "webm", "mkv", "mov", "3gp")
        val PICTURES = setOf("webp", "gif")
    }
}

/** The user's own moves for the floating ninja. They are copied into the app, so they stay when the original is gone. */
class ActionClips(private val context: Context) {
    private val folder = folder(context)
    private val count = Saved.number(context, "ninja_clips", 0)

    /** Changes whenever one comes or goes. */
    val changes get() = count.changes

    /** Those that this phone can show, oldest first. */
    fun all(): List<ActionClip> = folder.listFiles().orEmpty().sortedBy { it.name }.map(::ActionClip).filter(::canShow)

    private fun canShow(clip: ActionClip) = if (clip.isFilm) Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU else Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    /** Copies a clip that the user has picked. Returns why it did not work, or null. */
    suspend fun add(source: Uri, now: Long = System.currentTimeMillis()): String? = withContext(Dispatchers.IO) {
        try {
            val name = context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: source.lastPathSegment.orEmpty()
            val kind = name.substringAfterLast('.', "").lowercase()
            if (kind !in ActionClip.FILMS && kind !in ActionClip.PICTURES) return@withContext WRONG_KIND
            folder.mkdirs()
            val clean = name.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} -]+"), " ").trim().take(40).ifEmpty { "Clip" }
            val draft = File(folder.parentFile, "ninja_clip_draft")
            var size = 0L
            context.contentResolver.openInputStream(source)?.use { input ->
                draft.outputStream().use { out ->
                    val piece = ByteArray(64 * 1024)
                    while (true) {
                        val got = input.read(piece)
                        if (got < 0) break
                        size += got
                        if (size > BIGGEST) break
                        out.write(piece, 0, got)
                    }
                }
            } ?: return@withContext UNREADABLE
            if (size == 0L || size > BIGGEST) {
                draft.delete()
                return@withContext if (size == 0L) UNREADABLE else TOO_BIG
            }
            val clip = ActionClip(File(folder, "${now}_$clean.$kind"))
            if (!draft.renameTo(clip.file)) return@withContext UNREADABLE
            if (!canShow(clip)) {
                clip.file.delete()
                return@withContext TOO_OLD
            }
            count.value++
            null
        } catch (_: IOException) {
            UNREADABLE
        } catch (_: SecurityException) {
            UNREADABLE
        }
    }

    suspend fun remove(clip: ActionClip) = withContext(Dispatchers.IO) {
        clip.file.delete()
        count.value++
    }

    companion object {
        internal fun folder(context: Context) = File(context.filesDir, "ninja_clips")

        /** In bytes. */
        const val BIGGEST = 60L * 1024 * 1024
        const val WRONG_KIND = "That is no clip I can play. I take films such as mp4, and moving pictures such as webp or gif."
        const val TOO_BIG = "That clip is too large. A few seconds are enough."
        const val TOO_OLD = "This phone is too old for that kind of clip. A moving webp or gif may work."
        private const val UNREADABLE = "I could not open that file."
    }
}

/** Plays one of the user's clips in the floating ninja's window. */
class ClipPlayer(context: Context, private val onOver: () -> Unit) : FrameLayout(context) {
    private var player: MediaPlayer? = null

    fun play(clip: ActionClip) {
        stop()
        when {
            clip.isFilm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> addView(film(clip), LayoutParams(-1, -1))
            !clip.isFilm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> picture(clip)?.let { addView(it, LayoutParams(-1, -1)) } ?: post(onOver)
            else -> post(onOver)
        }
        visibility = VISIBLE
    }

    fun stop() {
        player?.release()
        player = null
        removeAllViews()
        visibility = GONE
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun picture(clip: ActionClip): View? = try {
        val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(clip.file)) { decoder, info, _ ->
            val shrink = min(1f, 900f / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * shrink).roundToInt().coerceAtLeast(1), (info.size.height * shrink).roundToInt().coerceAtLeast(1))
        }
        (drawable as? AnimatedImageDrawable)?.start()
        ImageView(context).apply {
            setImageDrawable(drawable)
            scaleType = ImageView.ScaleType.FIT_END
        }
    } catch (_: IOException) {
        null
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun film(clip: ActionClip): View = TextureView(context).apply {
        isOpaque = false
        // Everything that is green in the film becomes see-through.
        setRenderEffect(RenderEffect.createRuntimeShaderEffect(RuntimeShader(NO_GREEN), "film"))
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                val new = MediaPlayer()
                player = new
                try {
                    new.setDataSource(clip.file.path)
                    new.setSurface(Surface(texture))
                    // His voice is the only one. Clips play without sound.
                    new.setVolume(0f, 0f)
                    new.setOnVideoSizeChangedListener { _, w, h -> fit(w, h) }
                    new.setOnPreparedListener { it.start() }
                    new.setOnCompletionListener { onOver() }
                    new.setOnErrorListener { _, _, _ -> onOver(); true }
                    new.prepareAsync()
                } catch (_: IOException) {
                    onOver()
                }
            }

            private fun fit(w: Int, h: Int) {
                if (w == 0 || h == 0 || width == 0) return
                val scale = min(width / w.toFloat(), height / h.toFloat())
                pivotX = width / 2f
                pivotY = height.toFloat()
                scaleX = w * scale / width
                scaleY = h * scale / height
            }

            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture) = true

            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
        }
    }

    private companion object {
        const val NO_GREEN = """
            uniform shader film;
            half4 main(float2 at) {
                half4 c = film.eval(at);
                half other = max(c.r, c.b);
                half clear = smoothstep(0.10, 0.30, c.g - other);
                c.g = min(c.g, other + 0.04);
                return half4(c.rgb, 1.0) * c.a * (1.0 - clear);
            }
        """
    }
}
