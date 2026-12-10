package com.example.meteorush.engine.rules

import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GamePhase
import kotlin.math.min

class NovaJudge {

    fun resolveGraceDurationSec(state: BoardState): Float {
        val difficultyGrace = BlockSpawner.curveFor(state.config.difficulty).baseGraceSec
        val planetScale = (state.planet.baseGraceSec / STANDARD_PLANET_GRACE_SEC).coerceAtLeast(0.5f)
        return difficultyGrace * planetScale
    }

    fun isColumnOverRedline(state: BoardState, col: Int): Boolean {
        val gridHeight = state.planet.gridHeight
        val groundedCount = state.groundedColumns[col].size
        if (groundedCount >= gridHeight) return true

        for (stack in state.activeStacks) {
            if (stack.isRising && stack.vy > 0f) continue
            val colBlocks = stack.columns[col] ?: continue
            if (colBlocks.isEmpty()) continue
            val topY = colBlocks.maxOf { it.y + 1f }
            if (topY >= gridHeight - REDLINE_EPSILON && (groundedCount + colBlocks.size) >= gridHeight) {
                return true
            }
        }
        return false
    }

    /**
     * Updates per-column grace timers. Returns true if Planet Nova (Game Over) triggered.
     */
    fun update(state: BoardState, dt: Float, events: MutableList<GameEvent>): Boolean {
        if (state.phase != GamePhase.PLAYING) return false
        val maxGrace = resolveGraceDurationSec(state)

        for (col in 0 until state.planet.gridWidth) {
            val danger = state.columnDangers[col]
            val overRedline = isColumnOverRedline(state, col)

            if (overRedline) {
                if (!danger.inDanger) {
                    danger.inDanger = true
                    danger.graceMaxSec = maxGrace
                    danger.graceRemainingSec = maxGrace
                    danger.minGraceReachedSec = maxGrace
                }
                danger.graceRemainingSec = (danger.graceRemainingSec - dt).coerceAtLeast(0f)
                danger.minGraceReachedSec = min(danger.minGraceReachedSec, danger.graceRemainingSec)

                if (danger.graceRemainingSec <= 0f) {
                    state.phase = GamePhase.NOVA_OVER
                    events.add(GameEvent.PlanetNova(col = col))
                    return true
                }
            } else if (danger.inDanger) {
                val minLeftMs = (danger.minGraceReachedSec * 1000f).toLong().coerceAtLeast(0L)
                events.add(GameEvent.DangerRecovered(col = col, minGraceLeftMs = minLeftMs))
                danger.inDanger = false
                danger.graceRemainingSec = danger.graceMaxSec
                danger.minGraceReachedSec = Float.MAX_VALUE
            }
        }
        return false
    }

    companion object {
        private const val STANDARD_PLANET_GRACE_SEC = 3.0f
        private const val REDLINE_EPSILON = 0.05f
    }
}
