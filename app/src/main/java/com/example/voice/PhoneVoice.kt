package com.example.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How a voice of the phone sounds. 1 is normal for both. */
data class Tone(val pitch: Float = 1f, val speed: Float = 1f)

/** Turns words into sound. Null if it can't. */
interface Voice {
    suspend fun read(words: String, tone: Tone): Sound?
}

/** The voice that came with the phone. Costs nothing, needs no network, and the words stay here. */
class PhoneVoice(private val context: Context) : Voice {
    private val one = Mutex()
    private var engine: TextToSpeech? = null
    private val waiting = mutableMapOf<String, (Boolean) -> Unit>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var rest: Job? = null

    override suspend fun read(words: String, tone: Tone): Sound? = one.withLock {
        rest?.cancel()
        try {
            tryToRead(words, tone) ?: if (engine == null) tryToRead(words, tone) else null
        } finally {
            // The speech service is large. It may go when nobody needs it.
            rest = scope.launch {
                delay(REST)
                one.withLock { letGo() }
            }
        }
    }

    private fun letGo() {
        engine?.shutdown()
        engine = null
    }

    /** If the speech service is gone, for example after an update, the next try gets a new one. */
    private suspend fun tryToRead(words: String, tone: Tone): Sound? {
        val engine = engine ?: start()?.also { engine = it } ?: return null
        val file = File(context.cacheDir, "voice-${UUID.randomUUID()}.wav")
        return try {
            val isReady = engine.setPitch(tone.pitch) == TextToSpeech.SUCCESS && engine.setSpeechRate(tone.speed) == TextToSpeech.SUCCESS
            val isDone = if (isReady) withTimeoutOrNull(PATIENCE) { write(engine, words, file) } else null
            if (isDone == null) letGo()
            if (isDone != true) return null
            withContext(Dispatchers.IO) { Sound.ofWav(file.readBytes()) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    private suspend fun write(engine: TextToSpeech, words: String, file: File): Boolean = suspendCancellableCoroutine { done ->
        val id = file.name
        synchronized(waiting) { waiting[id] = { if (done.isActive) done.resume(it) } }
        done.invokeOnCancellation { synchronized(waiting) { waiting -= id } }
        if (engine.synthesizeToFile(words.take(TextToSpeech.getMaxSpeechInputLength() - 1), Bundle(), file, id) != TextToSpeech.SUCCESS) {
            letGo()
            finish(id, false)
        }
    }

    private fun finish(id: String?, isGood: Boolean) {
        synchronized(waiting) { waiting.remove(id) }?.invoke(isGood)
    }

    private suspend fun start(): TextToSpeech? {
        val status = CompletableDeferred<Int>()
        val new = withContext(Dispatchers.Main.immediate) { TextToSpeech(context) { status.complete(it) } }
        new.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit

            override fun onDone(id: String?) = finish(id, true)

            @Deprecated("Android still calls it")
            override fun onError(id: String?) = finish(id, false)

            override fun onError(id: String?, code: Int) = finish(id, false)
        })
        if (withTimeoutOrNull(PATIENCE) { status.await() } != TextToSpeech.SUCCESS) {
            Log.w("PhoneVoice", "This phone has no voice")
            new.shutdown()
            return null
        }
        // For this, Android lists all voices of the phone, which can be hundreds. Until it is done, every call waits.
        withContext(Dispatchers.IO) { new.language = Locale.US }
        return new
    }

    private companion object {
        /** In milliseconds. */
        const val PATIENCE = 20_000L
        const val REST = 180_000L
    }
}
