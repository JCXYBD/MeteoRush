package com.example.meteorush.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.meteorush.engine.model.GameEvent
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Fixed-capacity, zero-GC-allocation particle & floating score popup pool
 * for 60FPS Canvas rendering.
 */
class ParticleSystem(
    private val random: Random = Random.Default
) {
    private class Particle {
        var active = false
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var size = 4f
        var life = 0f
        var maxLife = 0.5f
        var color = Color.WHITE
        var gravity = 0f
    }

    private class FloatingText {
        var active = false
        var x = 0f
        var y = 0f
        var vy = -90f
        var life = 0f
        var maxLife = 0.9f
        var color = Color.WHITE
        var textSize = 36f
        var text = ""
    }

    private val particles = Array(MAX_PARTICLES) { Particle() }
    private val texts = Array(MAX_TEXTS) { FloatingText() }
    private var particleCursor = 0
    private var textCursor = 0

    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val textStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.argb(210, 10, 14, 24)
    }

    fun clear() {
        for (p in particles) p.active = false
        for (t in texts) t.active = false
    }

    fun onGameEvent(event: GameEvent, viewport: BoardViewport) {
        when (event) {
            is GameEvent.Ignited -> {
                val px = viewport.colCenterToPx(event.colCenter)
                val py = viewport.logicalYToPx(event.y + 0.5f)
                val color = if (event.chain >= 2) COLOR_CHAIN_GOLD else COLOR_IGNITION_ORANGE
                spawnBurst(px, py, count = 14 + event.chain * 3, baseColor = color, speedPx = 220f)
                val label = if (event.chain >= 2) "x${event.chain} +${event.points}" else "+${event.points}"
                spawnText(px, py - 12f, label, color, if (event.chain >= 2) 40f else 32f)
            }

            is GameEvent.AirDocked -> {
                val px = viewport.colCenterToPx(event.colCenter)
                val py = viewport.logicalYToPx(event.y)
                spawnBurst(px, py, count = 20, baseColor = COLOR_AIR_DOCK_CYAN, speedPx = 260f)
                spawnText(px, py - 18f, "AIR DOCK +${event.points}", COLOR_AIR_DOCK_CYAN, 38f)
            }

            is GameEvent.BlockLaunched -> {
                val px = viewport.colToLeftPx(event.col) + viewport.cellSizePx * 0.5f
                val py = viewport.boardTopPx + 4f
                spawnBurst(px, py, count = 5, baseColor = COLOR_LAUNCH_SPARK, speedPx = 160f)
            }

            is GameEvent.ScreenCleared -> {
                val px = viewport.boardLeftPx + viewport.boardWidthPx * 0.5f
                val py = viewport.boardTopPx + viewport.boardHeightPx * 0.35f
                spawnBurst(px, py, count = 36, baseColor = COLOR_CHAIN_GOLD, speedPx = 320f)
                spawnText(px, py, "SCREEN CLEAR +${event.points}", COLOR_CHAIN_GOLD, 46f)
            }

            is GameEvent.PlanetNova -> {
                val px = viewport.colToLeftPx(event.col) + viewport.cellSizePx * 0.5f
                val py = viewport.boardTopPx + viewport.boardHeightPx * 0.2f
                spawnBurst(px, py, count = 48, baseColor = COLOR_NOVA_RED, speedPx = 360f)
                spawnText(px, py + 40f, "PLANET NOVA", COLOR_NOVA_RED, 52f)
            }

            is GameEvent.DangerRecovered -> {
                val px = viewport.colToLeftPx(event.col) + viewport.cellSizePx * 0.5f
                val py = viewport.boardTopPx + 36f
                spawnText(px, py, "SAVED!", COLOR_SAVED_GREEN, 30f)
            }

            is GameEvent.DragCompleted, is GameEvent.StageCleared -> Unit
        }
    }

    fun spawnThrusterExhaust(xPx: Float, yPx: Float, intensity: Float) {
        val count = if (intensity > 1.5f) 3 else 1
        for (i in 0 until count) {
            val p = acquireParticle()
            p.active = true
            p.x = xPx + (random.nextFloat() - 0.5f) * 18f
            p.y = yPx
            p.vx = (random.nextFloat() - 0.5f) * 45f
            p.vy = 110f + random.nextFloat() * 140f
            p.size = 4f + random.nextFloat() * 5f
            p.maxLife = 0.22f + random.nextFloat() * 0.16f
            p.life = p.maxLife
            p.gravity = 120f
            p.color = if (random.nextBoolean()) COLOR_IGNITION_ORANGE else COLOR_CHAIN_GOLD
        }
    }

    fun update(dt: Float) {
        for (p in particles) {
            if (!p.active) continue
            p.life -= dt
            if (p.life <= 0f) {
                p.active = false
                continue
            }
            p.vy += p.gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
        }

        for (t in texts) {
            if (!t.active) continue
            t.life -= dt
            if (t.life <= 0f) {
                t.active = false
                continue
            }
            t.y += t.vy * dt
        }
    }

    fun draw(canvas: Canvas) {
        for (p in particles) {
            if (!p.active) continue
            val alpha = ((p.life / p.maxLife) * 255f).toInt().coerceIn(0, 255)
            particlePaint.color = p.color
            particlePaint.alpha = alpha
            val radius = p.size * (0.4f + 0.6f * (p.life / p.maxLife))
            canvas.drawCircle(p.x, p.y, radius, particlePaint)
        }

        for (t in texts) {
            if (!t.active) continue
            val alpha = ((t.life / t.maxLife) * 255f).toInt().coerceIn(0, 255)
            textStrokePaint.textSize = t.textSize
            textStrokePaint.alpha = alpha
            textPaint.textSize = t.textSize
            textPaint.color = t.color
            textPaint.alpha = alpha
            canvas.drawText(t.text, t.x, t.y, textStrokePaint)
            canvas.drawText(t.text, t.x, t.y, textPaint)
        }
    }

    private fun spawnBurst(x: Float, y: Float, count: Int, baseColor: Int, speedPx: Float) {
        for (i in 0 until count) {
            val p = acquireParticle()
            val angle = random.nextFloat() * (Math.PI * 2.0).toFloat()
            val spd = speedPx * (0.35f + random.nextFloat() * 0.85f)
            p.active = true
            p.x = x
            p.y = y
            p.vx = cos(angle) * spd
            p.vy = sin(angle) * spd
            p.size = 4f + random.nextFloat() * 5f
            p.maxLife = 0.35f + random.nextFloat() * 0.3f
            p.life = p.maxLife
            p.gravity = 240f
            p.color = baseColor
        }
    }

    private fun spawnText(x: Float, y: Float, text: String, color: Int, textSize: Float) {
        val slot = texts[textCursor]
        textCursor = (textCursor + 1) % texts.size
        slot.active = true
        slot.x = x
        slot.y = y
        slot.vy = -85f
        slot.maxLife = 0.95f
        slot.life = slot.maxLife
        slot.color = color
        slot.textSize = textSize
        slot.text = text
    }

    private fun acquireParticle(): Particle {
        val p = particles[particleCursor]
        particleCursor = (particleCursor + 1) % particles.size
        return p
    }

    companion object {
        private const val MAX_PARTICLES = 256
        private const val MAX_TEXTS = 24
        private val COLOR_IGNITION_ORANGE = Color.parseColor("#FF9800")
        private val COLOR_CHAIN_GOLD = Color.parseColor("#FFD54F")
        private val COLOR_AIR_DOCK_CYAN = Color.parseColor("#00E5FF")
        private val COLOR_LAUNCH_SPARK = Color.parseColor("#B3E5FC")
        private val COLOR_NOVA_RED = Color.parseColor("#FF1744")
        private val COLOR_SAVED_GREEN = Color.parseColor("#69F0AE")
    }
}
