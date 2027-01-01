package com.example.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.delay

/**
 * Plays one clip of the app on a [TextureView]. It plays as long as the user [wants it][isWanted], the picture is there
 * and the app [is on the screen][isOnScreen].
 *
 * [savedPosition] and [savedWish] outlive the player, so that the clip goes on in the same place after the phone is turned.
 */
class ClipPlayer(
    context: Context,
    clip: Uri,
    savedPosition: MutableIntState,
    savedWish: MutableState<Boolean>,
    hasSound: Boolean,
    private val onEnd: () -> Unit = {},
) : TextureView.SurfaceTextureListener {
    /** In milliseconds. */
    var position by savedPosition
        private set

    var isWanted by savedWish
        private set

    var isBroken by mutableStateOf(false)
        private set

    var length by mutableFloatStateOf(1f)
        private set

    var hasSound by mutableStateOf(hasSound)
        private set

    var speed by mutableFloatStateOf(1f)
        private set

    var isOnScreen = false
        set(value) {
            field = value
            update()
        }

    private val player = MediaPlayer()
    private var playerSpeed = 1f
    private var isReady = false
    private var isReleased = false
    private var surface: Surface? = null

    private val audio = context.getSystemService(AudioManager::class.java)
    private val otherSound = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
    }

    init {
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
        )
        player.setOnPreparedListener {
            isReady = true
            length = player.duration.coerceAtLeast(1).toFloat()
            applySound()
            if (position > 0) seek(position)
            update()
        }
        player.setOnCompletionListener {
            position = 0
            pause()
            onEnd()
        }
        player.setOnErrorListener { _, _, _ ->
            breakOff()
            true
        }
        try {
            player.setDataSource(context, clip)
            player.prepareAsync()
        } catch (_: IOException) {
            breakOff()
        } catch (_: RuntimeException) {
            breakOff()
        }
    }

    fun toggle() = if (isWanted) pause() else play()

    fun play() {
        isWanted = true
        update()
    }

    fun pause() {
        isWanted = false
        update()
    }

    fun jumpTo(millis: Int) {
        position = millis
        if (isReady) seek(millis)
        play()
    }

    fun toggleSound() {
        hasSound = !hasSound
        if (isReady) applySound()
    }

    fun changeSpeed(to: Float) {
        speed = to
        if (isReady && player.isPlaying) applySpeed()
    }

    /** Keeps [position] up to date for as long as it runs. */
    suspend fun follow() {
        while (true) {
            if (isReady && player.isPlaying) position = player.currentPosition
            delay(50)
        }
    }

    fun release() {
        isReady = false
        isReleased = true
        player.release()
        surface?.release()
        surface = null
        quiet()
    }

    private fun update() {
        if (!isReady) return
        val plays = isWanted && isOnScreen && surface != null
        if (plays == player.isPlaying) return
        if (plays) {
            @Suppress("DEPRECATION") // The newer way needs Android 8.
            audio.requestAudioFocus(otherSound, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            player.start()
            if (playerSpeed != speed) applySpeed()
        } else {
            player.pause()
            quiet()
        }
    }

    private fun seek(millis: Int) {
        if (Build.VERSION.SDK_INT >= 26) player.seekTo(millis.toLong(), MediaPlayer.SEEK_CLOSEST) else player.seekTo(millis)
    }

    /** Only while it plays, because a new speed also starts a paused player. */
    private fun applySpeed() {
        player.playbackParams = PlaybackParams().setSpeed(speed)
        playerSpeed = speed
    }

    private fun applySound() {
        val volume = if (hasSound) 1f else 0f
        player.setVolume(volume, volume)
    }

    /** Lets other apps play their sound again. */
    private fun quiet() {
        @Suppress("DEPRECATION")
        audio.abandonAudioFocus(otherSound)
    }

    private fun breakOff() {
        isReady = false
        isBroken = true
        quiet()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        if (isReleased) return
        surface = Surface(texture).also(player::setSurface)
        update()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        if (!isReleased) player.setSurface(null)
        surface?.release()
        surface = null
        update()
        return true
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
