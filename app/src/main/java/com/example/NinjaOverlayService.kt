package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.data.SavedSwitch
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random
import android.speech.tts.TextToSpeech
import java.util.Locale

class NinjaOverlayService : Service(), TextToSpeech.OnInitListener {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var tts: TextToSpeech
    private var hasVoice = false
    private val mute by lazy { SavedSwitch.ninjaMuted(this) }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    // Configuration
    companion object {
        var bodilyNoisesEnabled = true
        var gibberishEnabled = true
        var bodilyNoiseFrequency = 0.5f
        var gibberishFrequency = 0.5f
        var beatboxFrequency = 0.5f
        var musicalInterludeFrequency = 0.5f
        var nostalgiaEnabled = false
        var nostalgiaFrequency = 0.5f
        var naughtyModeEnabled = false

        private val _isOnScreen = MutableStateFlow(false)
        val isOnScreen: StateFlow<Boolean> = _isOnScreen.asStateFlow()

        fun startService(context: Context) {
            val intent = Intent(context, NinjaOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
        
        fun stopService(context: Context) {
            val intent = Intent(context, NinjaOverlayService::class.java)
            context.stopService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(1, createNotification())

        // Android restarts this service by itself, and drawing without the permission crashes.
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        tts = TextToSpeech(this, this)
        
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        
        val layoutInflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        // Using a basic ImageView for the character since we don't have the 3D GLB assets in this context yet
        overlayView = ImageView(this).apply {
            setImageResource(R.drawable.ninja_floating)
            layoutParams = WindowManager.LayoutParams(
                200, 200,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) 
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY 
                else 
                    WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 100
                y = 100
            }
        }

        setupDrag(overlayView)
        windowManager.addView(overlayView, overlayView.layoutParams)
        _isOnScreen.value = true

        serviceScope.launch { mute.changes.collect { isMuted -> if (isMuted && hasVoice) tts.stop() } }
        startAudioLoops()
    }
    
    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        serviceScope.launch {
            // For this, Android lists all voices of the phone, which can be hundreds. Until it is done, every call waits.
            withContext(Dispatchers.IO) { tts.language = Locale.US }
            hasVoice = true
        }
    }

    private fun setupDrag(view: View) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        view.setOnTouchListener { v, event ->
            val params = view.layoutParams as WindowManager.LayoutParams
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(view, params)
                    true
                }
                else -> false
            }
        }
    }

    private fun startAudioLoops() {        // Bodily Noises Loop
        serviceScope.launch {
            while (isActive) {
                var delayMs = (10000L..30000L).random() - (bodilyNoiseFrequency * 10000L).toLong()
                if (naughtyModeEnabled) delayMs /= 2
                delay(delayMs.coerceAtLeast(2000L))
                if (bodilyNoisesEnabled) {
                    playBodilyNoise()
                }
            }
        }        // Gibberish Loop
        serviceScope.launch {
            while (isActive) {
                var delayMs = (12000L..35000L).random() - (gibberishFrequency * 10000L).toLong()
                if (naughtyModeEnabled) delayMs /= 2
                delay(delayMs.coerceAtLeast(3000L))
                if (gibberishEnabled) {
                    playGibberish()
                }
            }
        }
        
        // Beatbox Loop
        serviceScope.launch {
            while (isActive) {
                val delayMs = (20000L..45000L).random() - (beatboxFrequency * 15000L).toLong()
                delay(delayMs.coerceAtLeast(10000L))
                playBeatbox()
            }
        }        // Musical Interlude Loop
        serviceScope.launch {
            while (isActive) {
                val delayMs = (30000L..60000L).random() - (musicalInterludeFrequency * 20000L).toLong()
                delay(delayMs.coerceAtLeast(15000L))
                playMusicalInterlude()
            }
        }

        // Nostalgia Loop
        serviceScope.launch {
            while (isActive) {
                val delayMs = (35000L..65000L).random() - (nostalgiaFrequency * 20000L).toLong()
                delay(delayMs.coerceAtLeast(10000L))
                if (nostalgiaEnabled) {
                    playNostalgiaInterlude()
                }
            }
        }
    }

    private fun playBodilyNoise() {
        val normalNoises = listOf("*Burp*", "*Poot*", "*Loud Flatulence*", "*Excuse me*")
        val naughtyNoises = listOf("*Massive Belch*", "*Wet Fart*", "*Rip-roaring Flatulence*", "Oops, I sharted", "Smell that?", "I blame the dog")
        
        val noise = if (naughtyModeEnabled) (normalNoises + naughtyNoises).random() else normalNoises.random()
        say(noise, "Ninja: $noise")
    }

    private fun playGibberish() {
        val normalGibberish = listOf("Blah blee bloo", "Yabba dabba dooo", "Shing shing ninja", "Waka waka eh eh")
        val naughtyGibberish = listOf("Kick Rocks", "Twat Smellers", "Flipping the bean", "Up yours, buddy", "Bite me", "Eat my shorts")
        
        val phrase = if (naughtyModeEnabled) (normalGibberish + naughtyGibberish).random() else normalGibberish.random()
        say(phrase)
    }

    private fun playBeatbox() {
        val beatbox = listOf("Boots and cats and boots and cats", "Pshh kkk pshh kkk", "Bm-tsch bm-tsch", "Wubba lubba dub dub beat")
        val phrase = beatbox.random()
        say(phrase, "Ninja is beatboxing!")
    }
    
    private fun playMusicalInterlude() {
        val generalSongs = listOf("Oops I did it again...", "Genie in a bottle...", "I will always love you...", "My heart will go on...")
        val song = generalSongs.random()
        say(song, "Ninja singing: $song")
    }

    private fun playNostalgiaInterlude() {
        val nostalgiaSongs = listOf("I want it that way...", "Bye bye bye...", "Quit playing games with my heart", "Tearin up my heart", "Everybody, rock your body")
        val song = nostalgiaSongs.random()
        say(song, "Ninja singing (Nostalgia): $song")
    }

    /** Every noise goes through here, so that the mute switch silences all of them. */
    private fun say(words: String, message: String? = null) {
        if (mute.isOn) return
        message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
        if (hasVoice) tts.speak(words, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        _isOnScreen.value = false
        serviceJob.cancel()
        if (::overlayView.isInitialized) {
            windowManager.removeView(overlayView)
        }
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "ninja_overlay",
                "Ninja Overlay Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, "ninja_overlay")
            .setContentTitle("Ninja Chronos Overlay")
            .setContentText("Ninja companion is active")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
    }
}
