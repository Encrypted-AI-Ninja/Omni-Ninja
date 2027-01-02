package com.example

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.avatar.ActionClip
import com.example.avatar.ActionClips
import com.example.avatar.CageView
import com.example.avatar.ClipPlayer
import com.example.avatar.Ground
import com.example.avatar.MaskLight
import com.example.avatar.Move
import com.example.avatar.NinjaArt
import com.example.avatar.NinjaFigure
import com.example.avatar.NinjaFrame
import com.example.avatar.NinjaStyle
import com.example.avatar.Quip
import com.example.avatar.Roamer
import com.example.avatar.Shot
import com.example.avatar.SmokeView
import com.example.avatar.isCalm
import com.example.data.Bounds
import com.example.data.Kennel
import com.example.data.KennelPlace
import com.example.data.Quiet
import com.example.data.Saved
import com.example.data.ninjaRoams
import com.example.ime.KeyboardRim
import com.example.voice.CypherLine
import com.example.voice.Speaker
import com.example.voice.Talker
import com.example.voice.Voices
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The ninja who floats over all other apps: he roams along the edge of the screen and on the rim of the keyboard, until he sits in his cage. */
class NinjaOverlayService : Service() {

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

        private const val CHANNEL = "ninja_overlay"
        private const val CAGE = "com.example.CAGE"
        private const val FREE = "com.example.FREE"
        private const val HOME = "com.example.HOME"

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

    private lateinit var windowManager: WindowManager
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val quiet by lazy { Quiet(this) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val kennel by lazy { Kennel(this) }
    private val roams by lazy { ninjaRoams(this) }
    private val voices by lazy { Voices.of(this) }
    private val density by lazy { resources.displayMetrics.density }
    private var figure: FloatingNinja? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(1, createNotification())

        // Android restarts this service by itself, and drawing without the permission crashes.
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        figure = FloatingNinja()
        _isOnScreen.value = true

        scope.launch {
            combine(kennel.changes, kennel.place.changes, Bounds(this@NinjaOverlayService).changes) { caged, place, isAway -> caged to (isAway || caged && place == KennelPlace.Hub) }.collect { (caged, isHidden) ->
                figure?.settle(caged, isHidden)
                getSystemService(NotificationManager::class.java).notify(1, createNotification())
            }
        }
        scope.launch { quiet.changes.collect { isQuiet -> if (isQuiet) voices.stop() } }
        say(CypherLine.Online)
        startAudioLoops()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        figure?.lookAround()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            CAGE -> kennel.isCaged = true
            FREE -> kennel.isCaged = false
            HOME -> stopSelf()
        }
        return START_STICKY
    }

    private fun startAudioLoops() {
        // Bodily Noises Loop
        scope.launch {
            while (isActive) {
                var delayMs = (10000L..30000L).random() - (bodilyNoiseFrequency * 10000L).toLong()
                if (naughtyModeEnabled) delayMs /= 2
                delay(delayMs.coerceAtLeast(2000L))
                if (bodilyNoisesEnabled) {
                    playBodilyNoise()
                }
            }
        }
        // Gibberish Loop
        scope.launch {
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
        scope.launch {
            while (isActive) {
                val delayMs = (20000L..45000L).random() - (beatboxFrequency * 15000L).toLong()
                delay(delayMs.coerceAtLeast(10000L))
                playBeatbox()
            }
        }
        // Musical Interlude Loop
        scope.launch {
            while (isActive) {
                val delayMs = (30000L..60000L).random() - (musicalInterludeFrequency * 20000L).toLong()
                delay(delayMs.coerceAtLeast(15000L))
                playMusicalInterlude()
            }
        }

        // Nostalgia Loop
        scope.launch {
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

        // Now and then he says something that makes sense.
        if ((0..2).random() == 0) return say(Quip.entries.minus(listOf(Quip.cage, Quip.rocks, Quip.scarf)).random())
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

    /** Every noise goes through here, so that the mute switch and the cage silence all of them. He does not interrupt anybody either. */
    private fun say(words: String, message: String? = null) {
        if (!mayMakeNoise()) return
        message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
        // He talks all day. With Google's voice, every joke would be a request, and maybe cost something.
        scope.launch { voices.say(words, Talker.Ninja, staysHere = true) }
    }

    private fun say(line: CypherLine) {
        if (mayMakeNoise()) scope.launch { voices.say(line) }
    }

    private fun say(quip: Quip) {
        if (mayMakeNoise()) scope.launch { voices.say(quip) }
    }

    /** He interrupts nobody: no voice, no call, no music, no recording of any app. And he does not talk to himself in a pocket. */
    private fun mayMakeNoise() = !quiet.isOn && !voices.isBusy && audio.mode == AudioManager.MODE_NORMAL && !audio.isMusicActive && audio.activeRecordingConfigurations.isEmpty() && power.isInteractive

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        _isOnScreen.value = false
        scope.coroutineContext[Job]?.cancel()
        figure?.let {
            voices.stop()
            it.remove()
        }
        figure = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "Floating ninja", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val isCaged = kennel.isCaged
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Omni Ninja")
            .setContentText(if (isCaged) "He sits in Cage 13 and keeps quiet" else "The ninja is on your screen")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, if (isCaged) "LET HIM OUT" else "CAGE HIM", order(if (isCaged) FREE else CAGE))
            .addAction(0, "SEND HIM HOME", order(HOME))
            .build()
    }

    private fun order(action: String) =
        PendingIntent.getService(this, action.hashCode(), Intent(this, NinjaOverlayService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    /** His window, and what happens in it. */
    private inner class FloatingNinja : Choreographer.FrameCallback {
        private val wide = (132 * density).toInt()
        private val tall = (200 * density).toInt()
        private val cageWide = (84 * density).toInt()
        private val cageTall = (112 * density).toInt()
        private val smoke = SmokeView(this@NinjaOverlayService)
        private val cage = CageView(this@NinjaOverlayService).apply { visibility = View.GONE }
        private val picture = NinjaFrame(this@NinjaOverlayService)
        private val clips = ActionClips(this@NinjaOverlayService)
        private var ownClips = emptyList<ActionClip>()
        private val player = ClipPlayer(this@NinjaOverlayService) { roamer.clipIsOver() }.apply { visibility = View.GONE }
        private val lock = ImageView(this@NinjaOverlayService).apply {
            setImageResource(R.drawable.ic_cage)
            contentDescription = "Put him in his cage"
            visibility = View.GONE
            setOnClickListener { kennel.isCaged = true }
        }
        private val root = object : FrameLayout(this@NinjaOverlayService) {
            override fun performClick(): Boolean {
                super.performClick()
                return tapped(1)
            }
        }
        private val window = params(wide, tall)
        private var dock: CageView? = null
        private val dockWindow = params(cageWide, cageTall)
        private val roamer = Roamer(clips = { ownClips.size }) { poof() }
        private var ground = screen()
        private val clock = Choreographer.getInstance()
        private var lastFrame = 0L
        private var isCaged = false
        private var isHidden = false
        private var isScreenOn = true
        private var isRunning = false
        private var played: Move? = null
        private var isAtRest = false
        private var rate = 30
        private val shot = MutableStateFlow(Shot.Full)
        private val side = Saved.text(this@NinjaOverlayService, "kennel_side", "right")
        private val screenWatcher = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                isScreenOn = intent?.action != Intent.ACTION_SCREEN_OFF
                wake()
            }
        }

        init {
            val context = this@NinjaOverlayService
            root.contentDescription = "Omni Ninja"
            root.addView(picture, FrameLayout.LayoutParams(-1, -1))
            root.addView(player, FrameLayout.LayoutParams(-1, -1))
            root.addView(smoke, FrameLayout.LayoutParams(-1, -1))
            root.addView(cage, FrameLayout.LayoutParams(-1, -1))
            val button = (44 * density).toInt()
            root.addView(lock, FrameLayout.LayoutParams(button, button, Gravity.TOP or Gravity.END))
            listen()
            windowManager.addView(root, window)
            scope.launch {
                MaskLight.saved(context).changes.collect {
                    picture.figure.light = it.or(MaskLight.Green)
                    picture.invalidate()
                }
            }
            scope.launch { KeyboardRim.top.collect { lookAround() } }
            scope.launch { combine(NinjaStyle.saved(context).changes, shot) { style, shot -> style to shot }.collectLatest { (style, shot) ->
                picture.figure.art = NinjaArt.load(context, style, shot)
                picture.invalidate()
            } }
            scope.launch { clips.changes.collect { ownClips = withContext(Dispatchers.IO) { clips.all() } } }
            scope.launch {
                Speaker.of(context).isSpeaking.collectLatest { talks ->
                    roamer.isTalking = talks
                    if (!talks) delay(AFTERWARDS)
                    if (!isCaged) show(if (talks) Shot.Bust else Shot.Full)
                }
            }
            ContextCompat.registerReceiver(
                context, screenWatcher, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }, ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            poof()
            wake()
        }

        private fun params(width: Int, height: Int) = LayoutParams(
            width, height,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") LayoutParams.TYPE_PHONE,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        private fun poof() {
            if (!isCalm(this@NinjaOverlayService)) smoke.poof()
        }

        // --- Where he is ---

        /** The screen or the keyboard has changed. Asking Android for it in every picture would cost battery. */
        fun lookAround() {
            ground = screen()
            if (isCaged && !isHeld) {
                putInCorner()
                place()
            }
            wake()
        }

        private fun screen(): Ground {
            val rim = KeyboardRim.top.value
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val all = windowManager.maximumWindowMetrics
                val bar = all.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
                return Ground(all.bounds.width(), rim ?: (all.bounds.height() - bar), rim != null)
            }
            val size = Point()
            @Suppress("DEPRECATION") windowManager.defaultDisplay.getSize(size) // Without the bar at the bottom.
            return Ground(size.x, rim ?: size.y, rim != null)
        }

        /** In his cage, in the Dojo, or free. */
        fun settle(caged: Boolean, isHidden: Boolean) {
            if (caged && !isCaged) voices.stop()
            if (!caged && isCaged) say(CypherLine.Active)
            isCaged = caged
            this.isHidden = isHidden
            lock.visibility = View.GONE
            hideDock()
            cage.visibility = if (caged) View.VISIBLE else View.GONE
            root.visibility = if (isHidden) View.GONE else View.VISIBLE
            window.width = if (caged) cageWide else wide
            window.height = if (caged) cageTall else tall
            shot.value = if (caged) Shot.Bust else Shot.Full
            picture.figure.floor = if (caged) 1f else NinjaFigure.FEET
            rate = if (caged) 15 else 30
            isAtRest = false
            played = null
            player.stop()
            picture.alpha = 1f
            ground = screen()
            if (caged) putInCorner() else poof()
            if (root.isAttachedToWindow || root.parent != null) windowManager.updateViewLayout(root, window)
            wake()
            if (caged) {
                // After a while he stands still. That saves the battery.
                scope.launch {
                    delay(RESTLESS)
                    if (isCaged) isAtRest = true
                }
            }
        }

        /** While he talks he is seen from the waist up, so that one can see his eyes and his voice. Another drawing only ever comes through smoke. */
        private fun show(new: Shot) {
            if (shot.value == new) return
            poof()
            shot.value = new
        }

        /** Above the keyboard, apps have the line that the user writes in, with its buttons. The cage stays clear of it. */
        private fun putInCorner() {
            window.x = if (side.value == "left") 0 else ground.width - cageWide
            window.y = ground.floor - cageTall - ((if (ground.isKeyboard) 80 else 8) * density).toInt()
        }

        fun wake() {
            if (isScreenOn && !isHidden && !isRunning) {
                isRunning = true
                lastFrame = 0
                clock.postFrameCallback(this)
            }
        }

        override fun doFrame(now: Long) {
            val isStill = isCaged && isAtRest && !isHeld && !picture.figure.bars.isVisible
            if (!isScreenOn || isHidden || isStill || figure == null && lastFrame != 0L) {
                isRunning = false
                return
            }
            // As often as he is drawn, and not as often as the screen could.
            clock.postFrameCallbackDelayed(this, 1_000L / rate - 6)
            val seconds = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1e9f).coerceAtMost(0.1f)
            lastFrame = now
            smoke.update(seconds)
            if (isCaged) {
                play(Move.Idle)
                picture.update(seconds, Speaker.of(this@NinjaOverlayService).mouth())
                return
            }
            val isCalm = isCalm(this@NinjaOverlayService)
            picture.figure.isCalm = isCalm
            roamer.update(seconds, ground, mayRoam = roams.isOn && !isCalm && lock.visibility != View.VISIBLE, staysPut = !roams.isOn)
            play(roamer.move)
            picture.figure.wind = roamer.wind
            picture.figure.isMirrored = roamer.isMirrored
            picture.alpha = if (roamer.isThere && roamer.move != Move.Clip) 1f else 0f
            val mouth = Speaker.of(this@NinjaOverlayService).mouth()
            rate = if (mouth != null || picture.figure.bars.isVisible) 60 else if (isCalm) 12 else 30
            picture.update(seconds, mouth)
            val x = (roamer.x - wide / 2f).toInt()
            val y = (roamer.feet - tall * NinjaFigure.FEET).toInt()
            if (x != window.x || y != window.y) {
                window.x = x
                window.y = y
                place()
            }
            dock?.isOpenWide = isOverDock()
            if (!roamer.isStunned && !isHeld) hideDock()
        }

        private fun place() = windowManager.updateViewLayout(root, window)

        private fun play(move: Move) {
            if (move == played) return
            played = move
            val clip = if (move == Move.Clip) ownClips.getOrNull(roamer.clip) else null
            if (clip != null) player.play(clip) else player.stop()
            if (move == Move.Clip && clip == null) roamer.clipIsOver()
            picture.figure.actor.play(move)
        }

        // --- The user's finger ---

        private var isHeld = false
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var taps = 0
        private var waitForMore: Job? = null

        @SuppressLint("ClickableViewAccessibility") // performClick is called below.
        private fun listen() {
            val slop = ViewConfiguration.get(this@NinjaOverlayService).scaledTouchSlop
            root.setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        lastX = downX
                        lastY = downY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!isHeld && abs(event.rawX - downX) + abs(event.rawY - downY) > slop) {
                            isHeld = true
                            if (!isCaged) roamer.grab()
                        }
                        if (isHeld) drag(event.rawX - lastX, event.rawY - lastY)
                        lastX = event.rawX
                        lastY = event.rawY
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (isHeld) letGo() else if (event.actionMasked == MotionEvent.ACTION_UP) countTap(view)
                        isHeld = false
                    }
                }
                true
            }
        }

        private fun drag(byX: Float, byY: Float) {
            if (isCaged) {
                window.x += byX.toInt()
                window.y += byY.toInt()
                place()
            } else {
                roamer.drag(byX, byY)
            }
        }

        private fun letGo() {
            if (isCaged) {
                side.value = if (window.x + cageWide / 2 < ground.width / 2) "left" else "right"
                putInCorner()
                place()
            } else if (isOverDock()) {
                kennel.isCaged = true
            } else {
                roamer.letGo()
                if (!roamer.isStunned && (0..3).random() == 0) say(Quip.scarf)
            }
        }

        private fun countTap(view: View) {
            taps++
            waitForMore?.cancel()
            if (taps >= 3 && !isCaged) {
                taps = 0
                tapped(3)
                return
            }
            waitForMore = scope.launch {
                delay(ViewConfiguration.getDoubleTapTimeout().toLong() + 50)
                val count = taps
                taps = 0
                if (count == 1) view.performClick() else tapped(count)
            }
        }

        /** Once: a word and the cage button. Twice: full stage. Three times: stars before his eyes, and the cage opens. */
        private fun tapped(times: Int): Boolean {
            when {
                isCaged -> kennel.isCaged = false
                times >= 3 -> {
                    roamer.stun()
                    showDock()
                }
                times == 2 -> startActivity(Intent(this@NinjaOverlayService, MainActivity::class.java).putExtra(MainActivity.SUMMON, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else -> {
                    roamer.greet()
                    say(Quip.entries.minus(listOf(Quip.cage, Quip.rocks)).random())
                    // On the side where there is room for it.
                    lock.layoutParams = (lock.layoutParams as FrameLayout.LayoutParams).apply { gravity = Gravity.TOP or if (roamer.x > ground.width / 2) Gravity.LEFT else Gravity.RIGHT }
                    lock.visibility = View.VISIBLE
                    scope.launch {
                        delay(4_500)
                        lock.visibility = View.GONE
                    }
                }
            }
            return true
        }

        private fun showDock() {
            if (dock != null) return
            dockWindow.x = if (side.value == "left") 0 else ground.width - cageWide
            dockWindow.y = ground.floor - cageTall - (8 * density).toInt()
            dock = CageView(this@NinjaOverlayService).also {
                it.setOnClickListener { kennel.isCaged = true }
                it.contentDescription = "Cage 13"
                windowManager.addView(it, dockWindow)
            }
        }

        private fun hideDock() {
            dock?.let(windowManager::removeView)
            dock = null
        }

        private fun isOverDock(): Boolean {
            if (dock == null) return false
            val middle = roamer.feet - tall * 0.45f
            return abs(roamer.x - (dockWindow.x + cageWide / 2)) < cageWide && abs(middle - (dockWindow.y + cageTall / 2)) < cageTall
        }

        fun remove() {
            clock.removeFrameCallback(this)
            unregisterReceiver(screenWatcher)
            player.stop()
            hideDock()
            windowManager.removeView(root)
        }
    }
}

/** In milliseconds: how long he rattles at the bars. */
private const val RESTLESS = 12_000L

/** In milliseconds: how long he looks at the user after his last word. */
private const val AFTERWARDS = 900L
