package com.example.avatar

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin

/** How much of the ninja is in the picture. In metres: where the camera looks, and how high the picture is. */
enum class Shot(val middle: Float, val high: Float, val isClose: Boolean = false) {
    /** From the boots to the handle of his sword, with room to jump. */
    Full(1.06f, 2.42f),

    /** From the belt up. */
    Half(1.45f, 1.02f, isClose = true),

    /** Head and shoulders. */
    Face(1.66f, 0.56f, isClose = true),
}

/** What the stage has to know for every picture. May be read from another thread. */
interface Direction {
    val shot: Shot

    /** The color of the lights on his mask. */
    val light: Int get() = MaskLight.Green.color!!

    /** Around his own axis, in degrees. */
    val turn: Float

    /** What the air does to his scarf, in metres per second squared. */
    val wind: Vec get() = Vec.Zero

    /** Pictures in a second. */
    val rate: Int get() = 60

    /** The mouth right now, in the order of [Viseme]. Null while he says nothing. */
    fun mouth(): FloatArray?
}

/**
 * Shows the ninja in 3D on a [TextureView] that lets through what is behind it. All the work happens in a thread of its own, so the
 * app never waits for it. He lives in the app's own files: nothing comes from the internet.
 */
class Stage(context: Context, private val direction: Direction, private val onState: (State) -> Unit) : TextureView.SurfaceTextureListener {
    enum class State { Loading, Ready, Broken }

    private val context = context.applicationContext
    private val thread = HandlerThread("ninja", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val ui = Handler(context.mainLooper)
    private var show: Show? = null
    private var isReleased = false

    /** Use it only in [play]. */
    private var actor: Actor? = null

    @Volatile
    private var isRunning = true

    fun attachTo(view: TextureView) {
        view.isOpaque = false
        view.surfaceTextureListener = this
        view.surfaceTexture?.let { onSurfaceTextureAvailable(it, view.width, view.height) }
    }

    fun play(move: Move, next: Move = Move.Idle) = work { actor?.play(move, next) }

    fun feel(mood: Mood) = work { actor?.mood = mood }

    /** Stops the clock while nobody is looking. */
    fun setRunning(runs: Boolean) {
        isRunning = runs
        work { show?.wake() }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        handler.post {
            show?.destroy()
            show = null
            thread.quitSafely()
        }
    }

    private fun work(task: () -> Unit) {
        if (!isReleased) handler.post(task)
    }

    private fun report(state: State) = ui.post { if (!isReleased) onState(state) }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) = work {
        try {
            val show = show ?: Show().also { show = it }
            show.open(Surface(texture), width, height)
        } catch (e: Throwable) { // Also a missing native library.
            Log.w(TAG, "No 3D on this phone", e)
            StageGuard(this.context).isFine()
            report(State.Broken)
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = work { show?.resize(width, height) }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        // The engine must let go of the picture before Android takes it away.
        val isGone = CountDownLatch(1)
        if (handler.post { show?.close(); isGone.countDown() }) isGone.await(2, TimeUnit.SECONDS)
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    /** Everything that belongs to the engine. Lives in the thread of the stage. */
    private inner class Show : Choreographer.FrameCallback {
        private val engine: Engine
        private val renderer: Renderer
        private val scene: Scene
        private val view: View
        private val camera: Camera
        private val cameraEntity: Int
        private val materials: UbershaderProvider
        private val loader: AssetLoader
        private val resources: ResourceLoader
        private var asset: FilamentAsset? = null
        private var swapChain: SwapChain? = null
        private var surface: Surface? = null
        private val clock = Choreographer.getInstance()
        private var isAsleep = true
        private var isReady = false
        private var lastFrame = 0L
        private var width = 1
        private var height = 1
        private var shot = direction.shot
        private var middle = shot.middle
        private var high = shot.high
        private var figure: Figure? = null
        private val guard = StageGuard(context)
        private var pictures = 0

        init {
            guard.starts()
            Gltfio.init()
            Filament.init()
            engine = Engine.create()
            renderer = engine.createRenderer()
            renderer.clearOptions = Renderer.ClearOptions().apply {
                clear = true
                clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
            }
            scene = engine.createScene()
            view = engine.createView()
            cameraEntity = EntityManager.get().create()
            camera = engine.createCamera(cameraEntity)
            camera.setExposure(1f)
            view.scene = scene
            view.camera = camera
            view.blendMode = View.BlendMode.TRANSLUCENT
            view.antiAliasing = View.AntiAliasing.FXAA
            view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 4 }
            view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply { enabled = true; minScale = 0.5f; quality = View.QualityLevel.MEDIUM }
            view.setShadowingEnabled(false)
            // His colors are those of a drawing, and nothing may change them.
            view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(engine)
            materials = UbershaderProvider(engine)
            loader = AssetLoader(engine, materials, EntityManager.get())
            resources = ResourceLoader(engine, true)
            val file = context.assets.open("ninja/ninja.glb").use { it.readBytes() }
            val loaded = loader.createAsset(ByteBuffer.allocateDirect(file.size).put(file).apply { rewind() }) ?: error("the model does not load")
            asset = loaded
            resources.asyncBeginLoad(loaded)
        }

        fun open(new: Surface, width: Int, height: Int) {
            close()
            surface = new
            swapChain = engine.createSwapChain(new, SwapChainFlags.CONFIG_TRANSPARENT)
            resize(width, height)
            wake()
        }

        fun resize(width: Int, height: Int) {
            this.width = width.coerceAtLeast(1)
            this.height = height.coerceAtLeast(1)
            view.viewport = Viewport(0, 0, this.width, this.height)
        }

        fun close() {
            val old = swapChain ?: return
            swapChain = null
            engine.destroySwapChain(old)
            engine.flushAndWait()
            surface?.release()
            surface = null
        }

        fun wake() {
            if (!isAsleep || swapChain == null || !isRunning) return
            isAsleep = false
            lastFrame = 0
            clock.postFrameCallback(this)
        }

        override fun doFrame(now: Long) {
            val target = swapChain
            if (target == null || !isRunning || isReleased) {
                isAsleep = true
                return
            }
            clock.postFrameCallback(this)
            // A little less than the whole step, so that no picture is skipped for a hair's breadth.
            if (lastFrame != 0L && now - lastFrame < 1_000_000_000L / direction.rate - 4_000_000L) return
            val seconds = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.1f)
            lastFrame = now
            if (!isReady) return load()
            figure?.update(seconds)
            aim(seconds)
            if (renderer.beginFrame(target, now)) {
                renderer.render(view)
                renderer.endFrame()
                // The driver works a few pictures behind.
                if (++pictures == 20) guard.isFine()
            }
        }

        private fun load() {
            resources.asyncUpdateLoad()
            if (resources.asyncGetLoadProgress() < 1f) return
            val asset = asset ?: return
            asset.releaseSourceData()
            figure = Figure(context, engine, scene, asset, direction).also { actor = it.actor }
            isReady = true
            report(State.Ready)
        }

        /** The camera glides from one shot to the next. */
        private fun aim(seconds: Float) {
            val goal = direction.shot
            val f = (seconds * 5).coerceAtMost(1f)
            if (goal != shot && seconds == 0f) { middle = goal.middle; high = goal.high }
            shot = goal
            middle += (goal.middle - middle) * f
            high += (goal.high - high) * f
            val aspect = width.toDouble() / height
            val wide = if (goal.isClose) high * 1.0 else high * 0.62
            // On a narrow picture his arms decide how far the camera has to go.
            val tall = maxOf(high.toDouble(), wide / aspect)
            val angle = 24.0
            val away = tall / 2 / kotlin.math.tan(Math.toRadians(angle / 2))
            camera.setProjection(angle, aspect, 0.1, 30.0, Camera.Fov.VERTICAL)
            camera.lookAt(0.0, middle + away * 0.05, away, 0.0, middle.toDouble(), 0.0, 0.0, 1.0, 0.0)
        }

        fun destroy() {
            clock.removeFrameCallback(this)
            guard.isFine()
            close()
            if (!isReady) resources.asyncCancelLoad()
            actor = null
            asset?.let { scene.removeEntities(it.entities); loader.destroyAsset(it) }
            resources.destroy()
            materials.destroyMaterials()
            materials.destroy()
            loader.destroy()
            figure?.destroy()
            view.colorGrading?.let(engine::destroyColorGrading)
            engine.destroyView(view)
            engine.destroyScene(scene)
            engine.destroyRenderer(renderer)
            engine.destroyCameraComponent(cameraEntity)
            EntityManager.get().destroy(cameraEntity)
            engine.destroy()
        }
    }

    companion object {
        private const val TAG = "NinjaStage"

        /** Old phones, and the test machine, can't do it. They keep the painted ninja. */
        fun isPossible(context: Context) = StageGuard(context).isOpen
    }
}

/** The ninja himself: bones, skin and cloth. */
private class Figure(context: Context, private val engine: Engine, private val scene: Scene, private val asset: FilamentAsset, private val direction: Direction) {
    private val animator = asset.instance.animator
    private val moves = (0 until animator.animationCount).associateBy { animator.getAnimationName(it) }
    val actor = Actor { move -> animator.getAnimationDuration(indexOf(move)) }
    private val bodies = engine.transformManager
    private val skins = engine.renderableManager
    private val parts = asset.renderableEntities.groupBy { asset.getName(it).orEmpty() }
    private val jaws = asset.renderableEntities.associateWith { asset.getMorphTargetNames(it) }.filterValues { it.isNotEmpty() }
    private val ink = Ink(context, engine, asset)
    private val chains = listOf(
        Chain("scarf_l", 7, "spine_03", 0.030f, 0f, Vec(0f, -0.10f, 0f)), Chain("scarf_r", 7, "spine_03", 0.030f, 1.9f, Vec(0f, -0.088f, 0f)),
        Chain("band_l", 4, "head", 0.10f, 3f, Vec(0.09f, -0.02f, 0f), BREEZE), Chain("band_r", 4, "head", 0.10f, 4.2f, Vec(0.085f, -0.06f, 0f), BREEZE),
    )
    private val neck = listOf("spine_03" to 0.12f, "neck_01" to 0.33f, "head" to 0.55f).map { (name, share) -> bodies.getInstance(bone(name)) to share }
    private val place = FloatArray(16)
    private var showsStar: Boolean? = null

    init {
        for (entity in asset.renderableEntities) {
            // The movements reach further than the box around the model at rest.
            skins.setCulling(skins.getInstance(entity), false)
        }
        scene.addEntities(asset.entities)
        dress()
    }

    private fun indexOf(move: Move) = moves.getValue(move.name)

    private fun bone(name: String) = asset.getFirstEntityByName(name)

    /** The throwing star is only there when he needs it. */
    private fun dress() {
        if (actor.move.showsStar == showsStar) return
        showsStar = actor.move.showsStar
        parts["star"].orEmpty().forEach { skins.setLayerMask(skins.getInstance(it), 0xff, if (actor.move.showsStar) 1 else 0) }
    }

    fun update(seconds: Float) {
        val mouth = direction.mouth()
        actor.isSpeaking = mouth != null
        actor.update(seconds)
        dress()

        val length = animator.getAnimationDuration(indexOf(actor.move))
        animator.applyAnimation(indexOf(actor.move), if (actor.move.isLoop) actor.time % length else actor.time.coerceAtMost(length))
        actor.last?.let { last ->
            val before = animator.getAnimationDuration(indexOf(last))
            val f = actor.blend.let { it * it * (3 - 2 * it) }
            animator.applyCrossFade(indexOf(last), if (last.isLoop) actor.lastTime % before else actor.lastTime.coerceAtMost(before), f)
        }
        turnHead(actor.head)
        turnTo(direction.turn)
        for (chain in chains) chain.swing(seconds)
        animator.updateBoneMatrices()

        val lips = actor.mouth(mouth)
        for ((entity, names) in jaws) skins.setMorphWeights(skins.getInstance(entity), FloatArray(names.size) { if (names[it] == "jawOpen") lips.open else 0f }, 0)
        ink.draw(actor.eyes(mouth), lips, direction.light, seconds, isFar = direction.shot == Shot.Full)
    }

    fun destroy() = ink.destroy()

    private fun turnTo(degrees: Float) {
        val a = Math.toRadians(degrees.toDouble())
        bodies.setTransform(bodies.getInstance(asset.root), floatArrayOf(cos(a).toFloat(), 0f, -sin(a).toFloat(), 0f, 0f, 1f, 0f, 0f, sin(a).toFloat(), 0f, cos(a).toFloat(), 0f, 0f, 0f, 0f, 1f))
    }

    /** On top of what the movement does: the shoulders follow a little, the neck more, and the head the most. */
    private fun turnHead(head: HeadTurn) {
        for ((bone, share) in neck) {
            bodies.getTransform(bone, place)
            val more = Turn.around(Vec(0f, 1f, 0f), head.aside * share) * Turn.around(Vec(1f, 0f, 0f), -head.up * share) * Turn.around(Vec(0f, 0f, 1f), head.lean * share)
            bodies.setTransform(bone, (more * Turn.of(place)).matrix(Vec(place[12], place[13], place[14]), place))
        }
    }

    /** One end of the scarf. */
    private inner class Chain(name: String, count: Int, parent: String, stiffness: Float, phase: Float, tip: Vec, private val breeze: Vec = Vec.Zero) {
        private val joints = List(count) { bodies.getInstance(bone("${name}_$it")) }
        private val parent = bodies.getInstance(bone(parent))
        private val back = bodies.getInstance(bone("spine_02"))
        private val places = joints.map { joint -> bodies.getTransform(joint, null as FloatArray?).let { Vec(it[12], it[13], it[14]) } }
        private val chain = SpringChain(places + tip, stiffness, phase)
        private val radius = if (parent == "head") 0.01f else 0.155f
        private val matrix = FloatArray(16)

        fun swing(seconds: Float) {
            bodies.getWorldTransform(parent, matrix)
            val body = Turn.of(matrix)
            val root = Vec(matrix[12], matrix[13], matrix[14]) + body * places[0]
            bodies.getWorldTransform(back, matrix)
            val middle = Vec(matrix[12], matrix[13], matrix[14]) + Turn.of(matrix) * Vec(0f, 0.06f, 0.0f)
            chain.move(seconds, root, body, direction.wind + breeze, middle, radius)
            joints.forEachIndexed { i, joint -> bodies.setTransform(joint, chain.turns[i].matrix(places[i], matrix)) }
        }
    }

    private companion object {
        /** The ends of the headband are so light that they always fly to one side, as on his model sheet. */
        val BREEZE = Vec(7f, 8f, -1f)
    }
}
