package com.example.meteorush.render

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.InputCommand
import com.example.meteorush.engine.model.RenderSnapshot
import com.example.meteorush.engine.physics.PhysicsEngine

/**
 * Dedicated-thread 60Hz Fixed Timestep SurfaceView hosting the pure-Kotlin GameEngine.
 * Properly manages SurfaceHolder lifecycle and Activity pause/resume without leaking threads.
 */
class GameSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SurfaceView(context, attrs, defStyleAttr), SurfaceHolder.Callback {

    interface Listener {
        fun onHudUpdate(snapshot: RenderSnapshot)
        fun onGameEvents(events: List<GameEvent>)
    }

    private val particleSystem = ParticleSystem()
    private val renderer = BoardRenderer(particleSystem)
    private val touchController = TouchController { cmd -> engine?.enqueueCommand(cmd) }

    @Volatile
    private var engine: GameEngine? = null

    @Volatile
    private var viewport: BoardViewport? = null

    @Volatile
    private var listener: Listener? = null

    @Volatile
    private var surfaceReady: Boolean = false

    @Volatile
    private var resumed: Boolean = false

    @Volatile
    private var loopRunning: Boolean = false

    private var renderThread: Thread? = null
    private var surfaceW: Int = 0
    private var surfaceH: Int = 0

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    fun bindEngine(gameEngine: GameEngine, gameListener: Listener? = null) {
        engine = gameEngine
        listener = gameListener
        particleSystem.clear()
        touchController.reset()
        rebuildViewportIfPossible()
    }

    fun sendCommand(command: InputCommand) {
        engine?.enqueueCommand(command)
    }

    fun onHostResume() {
        resumed = true
        startLoopIfReady()
    }

    fun onHostPause() {
        resumed = false
        engine?.enqueueCommand(InputCommand.SetPaused(true))
        stopLoop()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        surfaceW = width
        surfaceH = height
        rebuildViewportIfPossible()
        startLoopIfReady()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceW = width
        surfaceH = height
        rebuildViewportIfPossible()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        stopLoop()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = touchController.onTouchEvent(event, viewport)
        if (handled && event.actionMasked == MotionEvent.ACTION_UP) {
            performClick()
        }
        return handled || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun rebuildViewportIfPossible() {
        val eng = engine ?: return
        if (surfaceW > 0 && surfaceH > 0) {
            viewport = BoardViewport(
                surfaceWidth = surfaceW,
                surfaceHeight = surfaceH,
                gridWidth = eng.state.planet.gridWidth,
                gridHeight = eng.state.planet.gridHeight
            )
        }
    }

    @Synchronized
    private fun startLoopIfReady() {
        if (!surfaceReady || !resumed || loopRunning) return
        loopRunning = true
        renderThread = Thread(::runGameLoop, "MeteoRush-RenderLoop").apply {
            start()
        }
    }

    @Synchronized
    private fun stopLoop() {
        loopRunning = false
        val thread = renderThread
        renderThread = null
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(1000L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    private fun runGameLoop() {
        var lastTimeNs = System.nanoTime()
        var accumulatorSec = 0f
        var hudTimerSec = 0f

        while (loopRunning) {
            val nowNs = System.nanoTime()
            val frameDt = ((nowNs - lastTimeNs) / 1_000_000_000f).coerceIn(0f, MAX_FRAME_DT_SEC)
            lastTimeNs = nowNs
            accumulatorSec += frameDt
            hudTimerSec += frameDt

            val currentEngine = engine
            var currentViewport = viewport
            if (currentEngine != null && currentViewport != null) {
                // Rebuild viewport if planet gridWidth changed dynamically (e.g. Story stage switch)
                if (currentViewport.gridWidth != currentEngine.state.planet.gridWidth) {
                    rebuildViewportIfPossible()
                    currentViewport = viewport
                }

                var steps = 0
                while (accumulatorSec >= PhysicsEngine.FIXED_DT && steps < MAX_STEPS_PER_FRAME) {
                    currentEngine.tick(PhysicsEngine.FIXED_DT)
                    particleSystem.update(PhysicsEngine.FIXED_DT)
                    accumulatorSec -= PhysicsEngine.FIXED_DT
                    steps++
                }

                val events = currentEngine.drainEvents()
                if (events.isNotEmpty() && currentViewport != null) {
                    for (event in events) {
                        particleSystem.onGameEvent(event, currentViewport)
                    }
                    listener?.onGameEvents(events)
                }

                val snap = currentEngine.snapshot()
                if (currentViewport != null) {
                    drawFrame(snap, currentViewport)
                }

                if (hudTimerSec >= HUD_UPDATE_INTERVAL_SEC) {
                    hudTimerSec = 0f
                    listener?.onHudUpdate(snap)
                }
            }

            // Pace loop to ~60FPS to avoid burning CPU
            val frameElapsedMs = (System.nanoTime() - nowNs) / 1_000_000L
            val sleepMs = TARGET_FRAME_MS - frameElapsedMs
            if (sleepMs > 1L) {
                try {
                    Thread.sleep(sleepMs)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun drawFrame(snapshot: RenderSnapshot, vp: BoardViewport) {
        val surfaceHolder = holder
        if (!surfaceHolder.surface.isValid) return
        var canvas = try {
            surfaceHolder.lockCanvas()
        } catch (_: Exception) {
            null
        } ?: return

        try {
            renderer.render(canvas, snapshot, vp)
        } finally {
            try {
                surfaceHolder.unlockCanvasAndPost(canvas)
            } catch (_: Exception) {
                // Surface was destroyed concurrently
            }
        }
    }

    companion object {
        private const val TARGET_FRAME_MS = 16L
        private const val MAX_FRAME_DT_SEC = 0.1f
        private const val MAX_STEPS_PER_FRAME = 5
        private const val HUD_UPDATE_INTERVAL_SEC = 0.08f
    }
}
