package com.example.ime

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.example.ears.Unread
import kotlinx.coroutines.delay

/** Switches the loudspeaker of a call on and off without leaving the text. */
class SpeakerPhone(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    enum class Answer { Done, Opened, NoCall, Refused }

    /**
     * The phone app is in charge of its call, so its own button comes first. Only where it shows none, Android is asked, and that
     * answer is checked: many phones say yes and do nothing.
     */
    suspend fun toggle(): Answer {
        val call = Unread.call.value?.takeIf { !it.isRinging }
        if (call == null && audio.mode != AudioManager.MODE_IN_CALL && audio.mode != AudioManager.MODE_IN_COMMUNICATION) return Answer.NoCall
        if (call?.speaker() == true) return Answer.Done
        val wish = !isOn
        ask(wish)
        delay(PAUSE)
        if (isOn == wish) return Answer.Done
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audio.clearCommunicationDevice()
        return if (call?.open() == true) Answer.Opened else Answer.Refused
    }

    @Suppress("DEPRECATION")
    private val isOn get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audio.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else audio.isSpeakerphoneOn

    @Suppress("DEPRECATION")
    private fun ask(wish: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            audio.isSpeakerphoneOn = wish
            return
        }
        val speaker = audio.availableCommunicationDevices.find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        if (wish && speaker != null) audio.setCommunicationDevice(speaker) else audio.clearCommunicationDevice()
    }

    private companion object {
        /** In milliseconds: how long Android takes to change over. */
        const val PAUSE = 400L
    }
}
