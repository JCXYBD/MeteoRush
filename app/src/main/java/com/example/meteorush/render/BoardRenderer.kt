package com.example.meteorush.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.example.meteorush.engine.model.BlockRenderItem
import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.GamePhase
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.RenderSnapshot
import com.example.meteorush.engine.model.StackRenderInfo
import kotlin.math.cos
import kotlin.math.sin

/**
 * Zero-allocation 60FPS 2D Canvas renderer for the MeteoRush board.
 * Supports adaptive 7..11 column widths, planet-themed backgrounds, colorblind-friendly
 * geometric element symbols, thruster trails, atmosphere redline, and column danger alerts.
 */
class BoardRenderer(
    private val particleSystem: ParticleSystem
) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val boardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(185, 8, 13, 28)
    }
    private val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = Color.argb(48, 160, 210, 255)
    }
    private val boardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.argb(160, 120, 200, 255)
    }
    private val redlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.parseColor("#FF5252")
        pathEffect = DashPathEffect(floatArrayOf(16f, 10f), 0f)
    }
    private val guideRailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(45, 72, 201, 176)
    }
    private val dangerColPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(90, 255, 23, 68)
    }
    private val dangerBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FF1744")
    }
    private val garbageWarnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(120, 255, 171, 64)
    }
    private val blockFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val blockBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val blockHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(55, 255, 255, 255)
    }
    private val symbolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(225, 255, 255, 255)
    }
    private val symbolFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(215, 255, 255, 255)
    }
    private val burntCrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        color = Color.parseColor("#FF7043")
    }
    private val dragGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.parseColor("#FFF59D")
    }
    private val thrusterGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(185, 255, 87, 34)
    }
    private val thrusterMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(225, 255, 193, 7)
    }
    private val thrusterCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(245, 255, 249, 196)
    }
    private val meteorGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(115, 255, 112, 67)
    }
    private val meteorTailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(190, 255, 152, 0)
    }
    private val meteorCoreTailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(230, 255, 245, 157)
    }
    private val overlayBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(150, 6, 10, 20)
    }
    private val overlayTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        color = Color.WHITE
        textSize = 60f
    }

    // Pre-allocated geometry scratch objects (zero per-frame GC)
    private val rect = RectF()
    private val highlightRect = RectF()
    private val symbolPath = Path()
    private val thrusterPath = Path()
    private val meteorTailPath = Path()

    // Cached planet gradient
    private var cachedPlanetId: String? = null
    private var cachedSurfaceH: Int = -1
    private var cachedAccentColor: Int = Color.parseColor("#48C9B0")

    // Deterministic starfield coordinates (normalized 0..1)
    private val starX = FloatArray(STAR_COUNT) { i -> ((i * 73 + 19) % 100) / 100f }
    private val starY = FloatArray(STAR_COUNT) { i -> ((i * 41 + 7) % 100) / 100f }
    private val starR = FloatArray(STAR_COUNT) { i -> 1.5f + (i % 3) * 1.1f }

    fun render(canvas: Canvas, snapshot: RenderSnapshot, viewport: BoardViewport) {
        ensurePlanetTheme(snapshot.planet.id, snapshot.planet.themePrimaryHex, snapshot.planet.themeAccentHex, viewport.surfaceHeight)

        // 1. Background gradient + scrolling starfield
        canvas.drawRect(0f, 0f, viewport.surfaceWidth.toFloat(), viewport.surfaceHeight.toFloat(), bgPaint)
        drawStarfield(canvas, viewport, snapshot.elapsedSec, snapshot.isTimeAccelPressed)

        // 2. Board container & grid
        rect.set(viewport.boardLeftPx, viewport.boardTopPx, viewport.boardRightPx, viewport.boardBottomPx)
        canvas.drawRoundRect(rect, 10f, 10f, boardBgPaint)
        drawGridLines(canvas, viewport)

        // 3. Dragged column guide rail
        val draggedCol = snapshot.draggedCol
        if (draggedCol != null && draggedCol in 0 until viewport.gridWidth) {
            val colLeft = viewport.colToLeftPx(draggedCol)
            guideRailPaint.color = Color.argb(46, Color.red(cachedAccentColor), Color.green(cachedAccentColor), Color.blue(cachedAccentColor))
            canvas.drawRect(colLeft, viewport.boardTopPx, colLeft + viewport.cellSizePx, viewport.boardBottomPx, guideRailPaint)
        }

        // 4. Column danger pulsing highlights & incoming garbage column indicators
        drawColumnDangers(canvas, snapshot, viewport)
        drawGarbageWarnings(canvas, snapshot, viewport)

        // 5. Rising & descending stack rocket thruster glow & exhaust particles
        drawStackThrusters(canvas, snapshot.stacks, viewport, snapshot.elapsedSec)

        // 6. Blocks (draw non-dragged blocks first, then dragged block on top)
        var draggedItem: BlockRenderItem? = null
        val draggedUid = snapshot.draggedBlockUid
        for (block in snapshot.blocks) {
            if (draggedUid != null && block.uid == draggedUid) {
                draggedItem = block
                continue
            }
            drawBlock(canvas, block, viewport, isDragged = false, elapsedSec = snapshot.elapsedSec)
        }
        if (draggedItem != null) {
            drawBlock(canvas, draggedItem, viewport, isDragged = true, elapsedSec = snapshot.elapsedSec)
        }

        // 7. Board border & glowing atmosphere redline
        rect.set(viewport.boardLeftPx, viewport.boardTopPx, viewport.boardRightPx, viewport.boardBottomPx)
        canvas.drawRoundRect(rect, 10f, 10f, boardBorderPaint)
        canvas.drawLine(viewport.boardLeftPx, viewport.boardTopPx, viewport.boardRightPx, viewport.boardTopPx, redlinePaint)

        // 8. Particles & floating score popups
        particleSystem.draw(canvas)

        // 9. Phase overlay (PAUSED / NOVA_OVER / STAGE_CLEAR)
        if (snapshot.phase != GamePhase.PLAYING) {
            drawPhaseOverlay(canvas, snapshot.phase, viewport)
        }
    }

    private fun ensurePlanetTheme(planetId: String, primaryHex: String, accentHex: String, surfaceH: Int) {
        if (cachedPlanetId == planetId && cachedSurfaceH == surfaceH) return
        cachedPlanetId = planetId
        cachedSurfaceH = surfaceH
        val primary = parseColorSafe(primaryHex, Color.parseColor("#1B4F72"))
        cachedAccentColor = parseColorSafe(accentHex, Color.parseColor("#48C9B0"))
        val deepSpace = Color.rgb(
            (Color.red(primary) * 0.28f).toInt(),
            (Color.green(primary) * 0.28f).toInt(),
            (Color.blue(primary) * 0.35f).toInt()
        )
        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, surfaceH.toFloat().coerceAtLeast(1f),
            deepSpace, primary, Shader.TileMode.CLAMP
        )
        boardBorderPaint.color = Color.argb(180, Color.red(cachedAccentColor), Color.green(cachedAccentColor), Color.blue(cachedAccentColor))
    }

    private fun drawStarfield(canvas: Canvas, vp: BoardViewport, elapsedSec: Float, accel: Boolean) {
        val speed = if (accel) 0.14f else 0.03f
        val w = vp.surfaceWidth.toFloat()
        val h = vp.surfaceHeight.toFloat()
        for (i in 0 until STAR_COUNT) {
            val x = starX[i] * w
            val yNorm = (starY[i] + elapsedSec * speed * (0.5f + (i % 3) * 0.35f)) % 1.0f
            val y = yNorm * h
            starPaint.alpha = 80 + ((i * 37) % 140)
            canvas.drawCircle(x, y, starR[i], starPaint)
        }
    }

    private fun drawGridLines(canvas: Canvas, vp: BoardViewport) {
        for (c in 1 until vp.gridWidth) {
            val x = vp.colToLeftPx(c)
            canvas.drawLine(x, vp.boardTopPx, x, vp.boardBottomPx, gridLinePaint)
        }
        for (r in 1 until vp.gridHeight) {
            val y = vp.logicalYToPx(r.toFloat())
            canvas.drawLine(vp.boardLeftPx, y, vp.boardRightPx, y, gridLinePaint)
        }
    }

    private fun drawColumnDangers(canvas: Canvas, snapshot: RenderSnapshot, vp: BoardViewport) {
        val pulse = 0.5f + 0.5f * sin(snapshot.elapsedSec * 12f)
        for (danger in snapshot.columnDanger) {
            if (!danger.inDanger) continue
            val left = vp.colToLeftPx(danger.col)
            val right = left + vp.cellSizePx
            dangerColPaint.alpha = (55 + (110 * pulse)).toInt()
            canvas.drawRect(left, vp.boardTopPx, right, vp.boardBottomPx, dangerColPaint)

            // Countdown bar right under atmosphere line
            val barWidth = vp.cellSizePx * danger.graceRatio.coerceIn(0f, 1f)
            canvas.drawRect(left, vp.boardTopPx + 3f, left + barWidth, vp.boardTopPx + 11f, dangerBarPaint)
        }
    }

    private fun drawGarbageWarnings(canvas: Canvas, snapshot: RenderSnapshot, vp: BoardViewport) {
        val ratio = snapshot.garbageWarningRatio ?: return
        val pulse = 0.5f + 0.5f * sin(snapshot.elapsedSec * 16f)
        garbageWarnPaint.alpha = (90 + (120 * pulse)).toInt()
        for (col in snapshot.incomingGarbageCols) {
            if (col !in 0 until vp.gridWidth) continue
            val left = vp.colToLeftPx(col)
            val h = 12f + 12f * ratio
            canvas.drawRect(left + 4f, vp.boardTopPx - h, left + vp.cellSizePx - 4f, vp.boardTopPx - 2f, garbageWarnPaint)
        }
    }

    private fun drawStackThrusters(canvas: Canvas, stacks: List<StackRenderInfo>, vp: BoardViewport, elapsedSec: Float) {
        for (stack in stacks) {
            if (stack.ignitionCount < 1) continue
            val left = vp.colToLeftPx(stack.minCol)
            val right = vp.colToLeftPx(stack.maxCol) + vp.cellSizePx
            val width = (right - left).coerceAtLeast(vp.cellSizePx)
            val centerX = (left + right) * 0.5f
            val bottomY = vp.logicalYToPx(stack.baseY)
            val isRising = stack.isRising && stack.vy > 0f
            val flicker = 0.88f + 0.12f * sin(elapsedSec * 42f + stack.stackId)
            val baseFlameH = if (isRising) {
                (vp.cellSizePx * (0.78f + stack.ignitionCount * 0.22f)).coerceAtMost(vp.cellSizePx * 1.9f)
            } else {
                (vp.cellSizePx * (0.50f + stack.ignitionCount * 0.14f)).coerceAtMost(vp.cellSizePx * 1.25f)
            }
            val flameH = baseFlameH * flicker
            val inset = (width * 0.08f).coerceAtMost(8f)

            // Outer rocket exhaust cone
            thrusterPath.reset()
            thrusterPath.moveTo(left + inset, bottomY)
            thrusterPath.lineTo(right - inset, bottomY)
            thrusterPath.lineTo(centerX + width * 0.14f, bottomY + flameH * 0.62f)
            thrusterPath.lineTo(centerX, bottomY + flameH)
            thrusterPath.lineTo(centerX - width * 0.14f, bottomY + flameH * 0.62f)
            thrusterPath.close()
            canvas.drawPath(thrusterPath, thrusterGlowPaint)

            // Mid golden-amber jet
            thrusterPath.reset()
            thrusterPath.moveTo(left + width * 0.20f, bottomY)
            thrusterPath.lineTo(right - width * 0.20f, bottomY)
            thrusterPath.lineTo(centerX, bottomY + flameH * 0.78f)
            thrusterPath.close()
            canvas.drawPath(thrusterPath, thrusterMidPaint)

            // White-hot inner rocket core
            thrusterPath.reset()
            thrusterPath.moveTo(centerX - width * 0.18f, bottomY)
            thrusterPath.lineTo(centerX + width * 0.18f, bottomY)
            thrusterPath.lineTo(centerX, bottomY + flameH * 0.46f)
            thrusterPath.close()
            canvas.drawPath(thrusterPath, thrusterCorePaint)

            particleSystem.spawnThrusterExhaust(
                xPx = centerX,
                yPx = bottomY + 4f,
                intensity = stack.ignitionCount.toFloat(),
                spreadPx = width * 0.65f,
                isRising = isRising
            )
        }
    }

    private fun drawBlock(
        canvas: Canvas,
        block: BlockRenderItem,
        vp: BoardViewport,
        isDragged: Boolean,
        elapsedSec: Float
    ) {
        val baseLeft = vp.colToLeftPx(block.col)
        val baseTop = vp.cellBottomYToTopPx(block.y)
        val size = vp.cellSizePx
        val inset = if (isDragged) -size * 0.04f else size * 0.055f
        val corner = size * 0.16f

        rect.set(baseLeft + inset, baseTop + inset, baseLeft + size - inset, baseTop + size - inset)

        if (block.state == BlockState.FALLING) {
            drawFallingMeteorEffect(canvas, rect, size, corner, block.vy, elapsedSec)
        }

        val fillColor = colorForType(block.type)
        blockFillPaint.color = fillColor
        blockFillPaint.alpha = 255
        canvas.drawRoundRect(rect, corner, corner, blockFillPaint)

        // Top bevel highlight
        highlightRect.set(rect.left + 3f, rect.top + 3f, rect.right - 3f, rect.top + rect.height() * 0.32f)
        canvas.drawRoundRect(highlightRect, corner * 0.6f, corner * 0.6f, blockHighlightPaint)

        // Border
        blockBorderPaint.color = if (block.type == MeteoType.BURNT) {
            Color.parseColor("#5D4037")
        } else {
            Color.argb(140, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, corner, corner, blockBorderPaint)

        // Geometric symbol or burnt crack texture
        val cx = rect.centerX()
        val cy = rect.centerY()
        val r = rect.width() * 0.26f
        if (block.type == MeteoType.BURNT) {
            drawBurntPattern(canvas, cx, cy, r, block.revertProgress, elapsedSec)
        } else {
            drawElementSymbol(canvas, block.type, cx, cy, r)
        }

        if (isDragged) {
            canvas.drawRoundRect(rect, corner, corner, dragGlowPaint)
        }
    }

    private fun drawFallingMeteorEffect(
        canvas: Canvas,
        blockRect: RectF,
        cellSize: Float,
        corner: Float,
        vy: Float,
        elapsedSec: Float
    ) {
        val speedNorm = (kotlin.math.abs(vy) / 5.5f).coerceIn(0.65f, 2.0f)
        val sway = sin(elapsedSec * 28f + blockRect.left * 0.1f) * cellSize * 0.08f
        val tailHeight = cellSize * (0.65f + 0.35f * speedNorm)
        val cx = blockRect.centerX()

        // Outer atmospheric entry halo
        highlightRect.set(
            blockRect.left - cellSize * 0.08f,
            blockRect.top - cellSize * 0.08f,
            blockRect.right + cellSize * 0.08f,
            blockRect.bottom + cellSize * 0.08f
        )
        canvas.drawRoundRect(highlightRect, corner * 1.25f, corner * 1.25f, meteorGlowPaint)

        // Upward meteor flame tail
        meteorTailPath.reset()
        meteorTailPath.moveTo(blockRect.left + cellSize * 0.10f, blockRect.top + corner)
        meteorTailPath.lineTo(cx + sway, blockRect.top - tailHeight)
        meteorTailPath.lineTo(blockRect.right - cellSize * 0.10f, blockRect.top + corner)
        meteorTailPath.close()
        canvas.drawPath(meteorTailPath, meteorTailPaint)

        // Bright inner streak
        meteorTailPath.reset()
        meteorTailPath.moveTo(cx - cellSize * 0.18f, blockRect.top + corner * 0.6f)
        meteorTailPath.lineTo(cx + sway * 0.5f, blockRect.top - tailHeight * 0.58f)
        meteorTailPath.lineTo(cx + cellSize * 0.18f, blockRect.top + corner * 0.6f)
        meteorTailPath.close()
        canvas.drawPath(meteorTailPath, meteorCoreTailPaint)

        particleSystem.spawnMeteorTrail(cx, blockRect.top + cellSize * 0.12f, cellSize, speedNorm)
    }

    private fun drawBurntPattern(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        revertProgress: Float,
        elapsedSec: Float
    ) {
        val pulse = if (revertProgress > 0.65f) 0.5f + 0.5f * sin(elapsedSec * 22f) else 0f
        burntCrackPaint.color = if (revertProgress > 0.65f) {
            Color.argb((140 + 115 * pulse).toInt(), 255, 213, 79)
        } else {
            Color.argb(170, 255, 112, 67)
        }
        canvas.drawLine(cx - r, cy - r * 0.4f, cx, cy + r * 0.1f, burntCrackPaint)
        canvas.drawLine(cx, cy + r * 0.1f, cx + r, cy - r * 0.6f, burntCrackPaint)
        canvas.drawLine(cx - r * 0.3f, cy + r * 0.9f, cx + r * 0.4f, cy + r * 0.1f, burntCrackPaint)
    }

    private fun drawElementSymbol(canvas: Canvas, type: MeteoType, cx: Float, cy: Float, r: Float) {
        symbolPath.reset()
        when (type) {
            MeteoType.AIR -> {
                // Double cloud/wind wave
                canvas.drawLine(cx - r, cy - r * 0.35f, cx + r * 0.8f, cy - r * 0.35f, symbolPaint)
                canvas.drawLine(cx - r * 0.6f, cy + r * 0.35f, cx + r, cy + r * 0.35f, symbolPaint)
            }
            MeteoType.FIRE -> {
                // Upward flame triangle
                symbolPath.moveTo(cx, cy - r)
                symbolPath.lineTo(cx + r * 0.85f, cy + r * 0.8f)
                symbolPath.lineTo(cx - r * 0.85f, cy + r * 0.8f)
                symbolPath.close()
                canvas.drawPath(symbolPath, symbolFillPaint)
            }
            MeteoType.WATER -> {
                // Droplet
                symbolPath.moveTo(cx, cy - r)
                symbolPath.lineTo(cx + r * 0.75f, cy + r * 0.25f)
                symbolPath.lineTo(cx, cy + r)
                symbolPath.lineTo(cx - r * 0.75f, cy + r * 0.25f)
                symbolPath.close()
                canvas.drawPath(symbolPath, symbolPaint)
            }
            MeteoType.SOIL -> {
                // Layered rock square
                canvas.drawRect(cx - r * 0.75f, cy - r * 0.75f, cx + r * 0.75f, cy + r * 0.75f, symbolPaint)
                canvas.drawLine(cx - r * 0.75f, cy, cx + r * 0.75f, cy, symbolPaint)
            }
            MeteoType.IRON -> {
                // Hexagon bolt
                for (i in 0 until 6) {
                    val ang = (Math.PI / 3.0 * i).toFloat()
                    val px = cx + cos(ang) * r
                    val py = cy + sin(ang) * r
                    if (i == 0) symbolPath.moveTo(px, py) else symbolPath.lineTo(px, py)
                }
                symbolPath.close()
                canvas.drawPath(symbolPath, symbolPaint)
            }
            MeteoType.ZAP -> {
                // Lightning bolt
                symbolPath.moveTo(cx + r * 0.2f, cy - r)
                symbolPath.lineTo(cx - r * 0.55f, cy + r * 0.05f)
                symbolPath.lineTo(cx + r * 0.1f, cy + r * 0.05f)
                symbolPath.lineTo(cx - r * 0.25f, cy + r)
                canvas.drawPath(symbolPath, symbolPaint)
            }
            MeteoType.HERB -> {
                // Leaf diamond + stem
                symbolPath.moveTo(cx, cy - r)
                symbolPath.lineTo(cx + r * 0.75f, cy)
                symbolPath.lineTo(cx, cy + r)
                symbolPath.lineTo(cx - r * 0.75f, cy)
                symbolPath.close()
                canvas.drawPath(symbolPath, symbolFillPaint)
            }
            MeteoType.ZOO -> {
                // Ring + core dot
                canvas.drawCircle(cx, cy, r * 0.85f, symbolPaint)
                canvas.drawCircle(cx, cy, r * 0.3f, symbolFillPaint)
            }
            MeteoType.GLOW -> {
                // 4-point star
                canvas.drawLine(cx, cy - r, cx, cy + r, symbolPaint)
                canvas.drawLine(cx - r, cy, cx + r, cy, symbolPaint)
                canvas.drawCircle(cx, cy, r * 0.28f, symbolFillPaint)
            }
            MeteoType.DARK -> {
                // Crossed X vortex
                canvas.drawLine(cx - r * 0.8f, cy - r * 0.8f, cx + r * 0.8f, cy + r * 0.8f, symbolPaint)
                canvas.drawLine(cx + r * 0.8f, cy - r * 0.8f, cx - r * 0.8f, cy + r * 0.8f, symbolPaint)
            }
            MeteoType.BURNT -> Unit
        }
    }

    private fun drawPhaseOverlay(canvas: Canvas, phase: GamePhase, vp: BoardViewport) {
        canvas.drawRect(0f, 0f, vp.surfaceWidth.toFloat(), vp.surfaceHeight.toFloat(), overlayBgPaint)
        val label = when (phase) {
            GamePhase.PAUSED -> "PAUSED"
            GamePhase.NOVA_OVER -> "PLANET NOVA"
            GamePhase.STAGE_CLEAR -> "STAGE CLEAR!"
            GamePhase.STAGE_INTRO -> "READY..."
            GamePhase.PLAYING -> ""
        }
        canvas.drawText(label, vp.surfaceWidth * 0.5f, vp.surfaceHeight * 0.5f, overlayTextPaint)
    }

    private fun colorForType(type: MeteoType): Int = when (type) {
        MeteoType.AIR -> COLOR_AIR
        MeteoType.FIRE -> COLOR_FIRE
        MeteoType.WATER -> COLOR_WATER
        MeteoType.SOIL -> COLOR_SOIL
        MeteoType.IRON -> COLOR_IRON
        MeteoType.ZAP -> COLOR_ZAP
        MeteoType.HERB -> COLOR_HERB
        MeteoType.ZOO -> COLOR_ZOO
        MeteoType.GLOW -> COLOR_GLOW
        MeteoType.DARK -> COLOR_DARK
        MeteoType.BURNT -> COLOR_BURNT
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int = try {
        Color.parseColor(hex)
    } catch (_: IllegalArgumentException) {
        fallback
    }

    companion object {
        private const val STAR_COUNT = 42
        private val COLOR_AIR = Color.parseColor("#4FC3F7")
        private val COLOR_FIRE = Color.parseColor("#EF5350")
        private val COLOR_WATER = Color.parseColor("#1E88E5")
        private val COLOR_SOIL = Color.parseColor("#A1887F")
        private val COLOR_IRON = Color.parseColor("#78909C")
        private val COLOR_ZAP = Color.parseColor("#FBC02D")
        private val COLOR_HERB = Color.parseColor("#43A047")
        private val COLOR_ZOO = Color.parseColor("#EC407A")
        private val COLOR_GLOW = Color.parseColor("#FFE082")
        private val COLOR_DARK = Color.parseColor("#5E35B1")
        private val COLOR_BURNT = Color.parseColor("#37474F")
    }
}
