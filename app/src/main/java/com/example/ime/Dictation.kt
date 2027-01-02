package com.example.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.Blackout
import com.example.data.Quiet
import com.example.data.SavedSwitch
import com.example.dictionary.VoiceCoach

/**
 * Writes down what the user says, with the phone's own speech service. It goes on sentence after sentence until the
 * user taps DONE or a key, leaves the text field or falls silent.
 *
 * @param coach knows which words are always heard wrong
 * @param typist where the words go
 */
class Dictation(private val context: Context, private val askForMicrophone: () -> Unit, private val coach: VoiceCoach, private val typist: () -> Typist?) {
    private val offlineMode = SavedSwitch.offlineMode(context)
    private val incognito = SavedSwitch.incognito(context)
    private val blackout = Blackout(context)
    private var isBlackout = false
    private var service: SpeechRecognizer? = null
    private var hasHeard = false

    private var hasStarted by mutableStateOf(false)

    /** True until the user has said everything. */
    var isOn: Boolean
        get() = hasStarted
        private set(value) {
            // The red recorder says the same while it runs.
            if (value != hasStarted) Quiet.isListening.value = value
            hasStarted = value
        }

    /** True while the phone really listens. Words spoken a moment too early are lost. */
    var isListening by mutableStateOf(false)
        private set

    /** How loud it was lately, from 0 to 1 and the newest last. Shows the user that the microphone works. */
    var sound by mutableStateOf(emptyList<Float>())
        private set

    /** Why there is no voice typing, or null. */
    var note by mutableStateOf<String?>(null)
        private set

    fun start() {
        stop()
        hasHeard = false
        // The speech service of most phones sends the sound to its maker.
        val isOffline = offlineMode.isOn || incognito.isOn
        val mustStayOnPhone = isOffline || !SpeechRecognizer.isRecognitionAvailable(context)
        isBlackout = blackout.isNow
        when {
            typist()?.field?.isPassword != false -> note = NO_PASSWORDS
            mustStayOnPhone && !understandsByItself(context) -> note = if (isOffline) NEEDS_INTERNET else NO_SERVICE
            !mayListen() -> askForMicrophone()
            else -> listen(staysOnPhone = mustStayOnPhone || isBlackout && understandsByItself(context))
        }
    }

    /** The user has said everything. The last words may still be on their way. */
    fun finish() {
        isOn = false
        service?.stopListening()
    }

    /** Stops at once. The words heard so far stay. */
    fun stop() {
        typist()?.stopHearing()
        service?.destroy()
        service = null
        isOn = false
        isListening = false
        sound = emptyList()
        note = null
    }

    private fun mayListen() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun listen(staysOnPhone: Boolean) {
        val next = if (staysOnPhone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        service = next
        isOn = true
        next.setRecognitionListener(Ear(next))
        next.startListening(order())
    }

    private fun order() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, isBlackout)
        .apply {
            // Commas, full stops and capitals. Older phones leave them out.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
            }
        }

    private fun write(results: Bundle?, isFinal: Boolean) {
        val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
        if (words.isNotEmpty()) {
            hasHeard = true
            typist()?.let { coach.hear(it, words, isFinal) }
        } else if (isFinal) {
            typist()?.stopHearing()
        }
    }

    /** What the speech service reports. The news of one that was stopped can still arrive, and nobody wants it. */
    private inner class Ear(private val mine: SpeechRecognizer) : RecognitionListener {
        private fun ifWanted(act: () -> Unit) {
            if (service === mine) act()
        }

        override fun onReadyForSpeech(details: Bundle?) = ifWanted { isListening = isOn }

        override fun onRmsChanged(volume: Float) = ifWanted { sound = (sound + (volume / LOUD).coerceIn(0f, 1f)).takeLast(MOMENTS) }

        override fun onPartialResults(results: Bundle?) = ifWanted { write(results, isFinal = false) }

        override fun onEndOfSpeech() = ifWanted { isListening = false }

        override fun onResults(results: Bundle?) = ifWanted {
            isListening = false
            write(results, isFinal = true)
            if (isOn) mine.startListening(order()) else stop()
        }

        override fun onError(error: Int) = ifWanted {
            val message = explain(error)
            stop()
            note = message
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEvent(type: Int, details: Bundle?) = Unit
    }

    /** Null if there is nothing to explain. */
    private fun explain(error: Int): String? = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (isOn && !hasHeard) NOTHING_HEARD else null
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> if (isBlackout) BLACKOUT else NO_INTERNET
        SpeechRecognizer.ERROR_AUDIO -> MICROPHONE_BUSY
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SERVICE_IS_DEAF
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> NO_LANGUAGE
        SpeechRecognizer.ERROR_CLIENT -> if (isOn) TROUBLE else null // Some services say this when they are stopped.
        else -> TROUBLE
    }

    companion object {
        const val LISTENING = "LISTENING"
        const val ONE_MOMENT = "ONE MOMENT"

        const val NO_PASSWORDS = "No voice typing for passwords. Somebody could hear them."
        const val NEEDS_INTERNET = "Offline mode or the incognito shield is on, and this phone needs the internet to understand speech."
        const val BLACKOUT = "There is no network, and the phone's speech service can't do without one yet. Its settings may offer your language for offline use."
        const val NO_SERVICE = "This phone has no speech service. The Google app brings one."
        const val NO_INTERNET = "The speech service can't be reached. Is your phone online?"
        const val NOTHING_HEARD = "I didn't hear anything. Tap the mic and try again."

        /** True if the phone can write down speech without any network. Older phones can't tell, and may still do it. */
        fun understandsByItself(context: Context) =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

        private const val MICROPHONE_BUSY = "The microphone is busy. Is another app using it?"
        private const val SERVICE_IS_DEAF = "The phone's speech service may not use the microphone. Android's settings can allow it."
        private const val NO_LANGUAGE = "The phone's speech service doesn't have your language yet."
        private const val TROUBLE = "The speech service has a problem. Try again in a moment."

        /** How many moments of the sound are kept. */
        const val MOMENTS = 24

        /** In decibels, as the speech services report it. */
        private const val LOUD = 10f
    }
}
