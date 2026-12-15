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

    private class Shockwave {
        var active = false
        var x = 0f
        var y = 0f
        var radius = 6f
        var maxRadius = 64f
        var life = 0f
        var maxLife = 0.32f
        var color = Color.WHITE
        var strokeWidth = 5f
    }

    private val particles = Array(MAX_PARTICLES) { Particle() }
    private val shockwaves = Array(MAX_SHOCKWAVES) { Shockwave() }
    private val texts = Array(MAX_TEXTS) { FloatingText() }
    private var particleCursor = 0
    private var shockwaveCursor = 0
    private var textCursor = 0

    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val shockwavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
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
        for (s in shockwaves) s.active = false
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
                val py = viewport.boardTopPx + viewport.cellSizePx * 0.18f
                val comboBoost = event.comboLaunched.coerceAtMost(8)
                spawnShockwave(
                    x = px,
                    y = py,
                    maxRadius = viewport.cellSizePx * (1.25f + comboBoost * 0.08f),
                    color = COLOR_EXPLOSION_GOLD,
                    maxLife = 0.34f,
                    strokeWidth = 6f
                )
                spawnShockwave(
                    x = px,
                    y = py,
                    maxRadius = viewport.cellSizePx * 0.72f,
                    color = Color.WHITE,
                    maxLife = 0.19f,
                    strokeWidth = 4f
                )
                spawnLaunchExplosion(px, py, count = 16 + comboBoost * 2)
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

    fun spawnThrusterExhaust(
        xPx: Float,
        yPx: Float,
        intensity: Float,
        spreadPx: Float = 18f,
        isRising: Boolean = true
    ) {
        val count = when {
            isRising && intensity >= 2f -> 4
            isRising -> 3
            else -> 2
        }
        for (i in 0 until count) {
            val p = acquireParticle()
            p.active = true
            p.x = xPx + (random.nextFloat() - 0.5f) * spreadPx
            p.y = yPx + random.nextFloat() * 6f
            p.vx = (random.nextFloat() - 0.5f) * (if (isRising) 58f else 42f)
            p.vy = if (isRising) {
                175f + random.nextFloat() * 190f
            } else {
                115f + random.nextFloat() * 135f
            }
            p.size = if (isRising) 4.5f + random.nextFloat() * 6.5f else 3.8f + random.nextFloat() * 4.8f
            p.maxLife = if (isRising) 0.24f + random.nextFloat() * 0.18f else 0.18f + random.nextFloat() * 0.14f
            p.life = p.maxLife
            p.gravity = 140f
            val roll = random.nextFloat()
            p.color = when {
                roll < 0.28f -> COLOR_FLAME_CORE
                roll < 0.68f -> COLOR_CHAIN_GOLD
                else -> COLOR_EXPLOSION_RED
            }
        }
    }

    fun spawnMeteorTrail(xPx: Float, yPx: Float, cellSizePx: Float, speedNorm: Float) {
        val count = if (speedNorm >= 1.1f) 2 else 1
        for (i in 0 until count) {
            val p = acquireParticle()
            p.active = true
            p.x = xPx + (random.nextFloat() - 0.5f) * cellSizePx * 0.58f
            p.y = yPx - random.nextFloat() * cellSizePx * 0.25f
            p.vx = (random.nextFloat() - 0.5f) * 46f
            p.vy = -(75f + random.nextFloat() * 110f * speedNorm)
            p.size = 2.8f + random.nextFloat() * 4.2f
            p.maxLife = 0.16f + random.nextFloat() * 0.16f
            p.life = p.maxLife
            p.gravity = -40f
            val roll = random.nextFloat()
            p.color = when {
                roll < 0.25f -> COLOR_FLAME_CORE
                roll < 0.65f -> COLOR_IGNITION_ORANGE
                else -> COLOR_EXPLOSION_RED
            }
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

        for (s in shockwaves) {
            if (!s.active) continue
            s.life -= dt
            if (s.life <= 0f) {
                s.active = false
                continue
            }
            val progress = 1f - (s.life / s.maxLife).coerceIn(0f, 1f)
            s.radius = 6f + (s.maxRadius - 6f) * (1f - (1f - progress) * (1f - progress))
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
        for (s in shockwaves) {
            if (!s.active) continue
            val ratio = (s.life / s.maxLife).coerceIn(0f, 1f)
            shockwavePaint.color = s.color
            shockwavePaint.alpha = (ratio * 220f).toInt().coerceIn(0, 255)
            shockwavePaint.strokeWidth = s.strokeWidth * (0.35f + 0.65f * ratio)
            canvas.drawCircle(s.x, s.y, s.radius, shockwavePaint)
        }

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

    private fun spawnLaunchExplosion(x: Float, y: Float, count: Int) {
        for (i in 0 until count) {
            val p = acquireParticle()
            // Fan explosion sparks broadly with a slight downward bias so the burst is vivid below the redline
            val angle = (random.nextFloat() * Math.PI * 1.4 - Math.PI * 0.2).toFloat()
            val spd = 140f + random.nextFloat() * 290f
            p.active = true
            p.x = x + (random.nextFloat() - 0.5f) * 14f
            p.y = y + random.nextFloat() * 8f
            p.vx = cos(angle) * spd
            p.vy = sin(angle) * spd + 35f
            p.size = 4.5f + random.nextFloat() * 6.5f
            p.maxLife = 0.30f + random.nextFloat() * 0.32f
            p.life = p.maxLife
            p.gravity = 260f
            val roll = random.nextFloat()
            p.color = when {
                roll < 0.22f -> COLOR_FLAME_CORE
                roll < 0.55f -> COLOR_EXPLOSION_GOLD
                roll < 0.85f -> COLOR_EXPLOSION_RED
                else -> COLOR_LAUNCH_SPARK
            }
        }
    }

    private fun spawnShockwave(
        x: Float,
        y: Float,
        maxRadius: Float,
        color: Int,
        maxLife: Float,
        strokeWidth: Float
    ) {
        val s = shockwaves[shockwaveCursor]
        shockwaveCursor = (shockwaveCursor + 1) % shockwaves.size
        s.active = true
        s.x = x
        s.y = y
        s.radius = 6f
        s.maxRadius = maxRadius
        s.maxLife = maxLife
        s.life = maxLife
        s.color = color
        s.strokeWidth = strokeWidth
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
        private const val MAX_PARTICLES = 512
        private const val MAX_SHOCKWAVES = 24
        private const val MAX_TEXTS = 24
        private val COLOR_IGNITION_ORANGE = Color.parseColor("#FF9800")
        private val COLOR_CHAIN_GOLD = Color.parseColor("#FFD54F")
        private val COLOR_FLAME_CORE = Color.parseColor("#FFF9C4")
        private val COLOR_EXPLOSION_GOLD = Color.parseColor("#FFCA28")
        private val COLOR_EXPLOSION_RED = Color.parseColor("#FF5722")
        private val COLOR_AIR_DOCK_CYAN = Color.parseColor("#00E5FF")
        private val COLOR_LAUNCH_SPARK = Color.parseColor("#B3E5FC")
        private val COLOR_NOVA_RED = Color.parseColor("#FF1744")
        private val COLOR_SAVED_GREEN = Color.parseColor("#69F0AE")
    }
}
