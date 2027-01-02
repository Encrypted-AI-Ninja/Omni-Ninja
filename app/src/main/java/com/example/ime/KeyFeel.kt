package com.example.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.R
import com.example.data.Quiet

/** Something that can be heard and felt. */
enum class Touch { Letter, Erase, Space, Enter, Star, Fuse, Boom }

/** What the keys sound and feel like. The sounds are uncompressed and stay in memory, so that they come with the finger. */
class KeyFeel(private val context: Context) {
    private val quiet = Quiet(context)
    private val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }
    internal var pool: SoundPool? = null
        private set
    private var sounds = emptyMap<Int, Int>()
    private var ticks = 0

    /** Loads the sounds. The first key would stay silent otherwise. */
    fun getReady(settings: KeyboardSettings) {
        if (pool != null || !(settings.keySounds || settings.steelSounds || settings.cueSounds)) return
        // Android's volume for its own little noises. They are silent while the phone is.
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attributes).build().also { new -> sounds = ALL.associateWith { new.load(context, it, 1) } }
    }

    /** Silent and still while the ninja is muted, sits in his cage, or a microphone is open. */
    fun feel(touch: Touch, settings: KeyboardSettings) {
        if (quiet.isOn) return
        vibrate(touch, settings.haptics)
        val isOn = when (touch) {
            Touch.Letter, Touch.Erase -> settings.keySounds
            Touch.Space, Touch.Enter -> settings.steelSounds
            Touch.Star, Touch.Fuse, Touch.Boom -> settings.cueSounds
        }
        if (isOn) play(touch, settings)
    }

    private fun play(touch: Touch, settings: KeyboardSettings) {
        getReady(settings)
        val volume = settings.volume / 100f
        pool?.play(sounds[soundOf(touch)] ?: return, volume, volume, 1, 0, 1f)
    }

    private fun soundOf(touch: Touch) = when (touch) {
        // No two switches of a real keyboard sound the same.
        Touch.Letter -> TICKS[ticks++ % TICKS.size]
        Touch.Erase -> R.raw.key_erase
        Touch.Space -> R.raw.key_space
        Touch.Enter -> R.raw.key_enter
        Touch.Star -> R.raw.cue_star
        Touch.Fuse -> R.raw.cue_fuse
        Touch.Boom -> R.raw.cue_boom
    }

    private fun vibrate(touch: Touch, profile: Haptics) {
        if (profile == Haptics.SilentStealth || vibrator?.hasVibrator() != true) return
        val isHeavy = profile == Haptics.HeavyForgeThud
        val isBig = touch in BIG
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isHeavy && vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD) ->
                send(VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, if (isBig) 1f else 0.5f).compose())
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> send(
                VibrationEffect.createPredefined(
                    when {
                        isHeavy && isBig -> VibrationEffect.EFFECT_DOUBLE_CLICK
                        isHeavy -> VibrationEffect.EFFECT_HEAVY_CLICK
                        isBig -> VibrationEffect.EFFECT_CLICK
                        else -> VibrationEffect.EFFECT_TICK
                    },
                ),
            )
            else -> {
                val length = (if (isHeavy) 26L else 10L) + (if (isBig) 10L else 0L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) send(VibrationEffect.createOneShot(length, if (isHeavy) 220 else 110)) else @Suppress("DEPRECATION") vibrator.vibrate(length)
            }
        }
    }

    /** As a touch, so that Android's own switch for vibrations counts as well. */
    private fun send(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
        }
    }

    fun close() {
        pool?.release()
        pool = null
        sounds = emptyMap()
    }

    private companion object {
        val TICKS = listOf(R.raw.key_tick_1, R.raw.key_tick_2, R.raw.key_tick_3)
        val ALL = TICKS + listOf(R.raw.key_erase, R.raw.key_space, R.raw.key_enter, R.raw.cue_star, R.raw.cue_fuse, R.raw.cue_boom)
        val BIG = setOf(Touch.Space, Touch.Enter, Touch.Star, Touch.Boom)
    }
}
