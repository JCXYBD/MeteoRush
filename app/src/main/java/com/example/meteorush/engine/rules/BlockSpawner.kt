package com.example.meteorush.engine.rules

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PlanetConfig
import kotlin.math.pow
import kotlin.random.Random

data class DifficultyCurve(
    val initialSpawnIntervalSec: Float,
    val initialFallSpeed: Float,
    val intervalDecayPerMin: Float,
    val speedGainPerMin: Float,
    val baseGraceSec: Float
)

class BlockSpawner(
    private val random: Random = Random.Default
) {
    private var nextUid: Long = 1L
    private var spawnAccumulatorSec: Float = 0f

    fun nextBlockUid(): Long = nextUid++

    fun resetTimers() {
        spawnAccumulatorSec = 0f
    }

    fun currentSpawnIntervalSec(difficulty: Int, elapsedSec: Float): Float {
        val curve = curveFor(difficulty)
        val minutes = (elapsedSec / 60f).coerceAtLeast(0f)
        val decayed = curve.initialSpawnIntervalSec * (1f - curve.intervalDecayPerMin).pow(minutes)
        return decayed.coerceAtLeast(MIN_SPAWN_INTERVAL_SEC)
    }

    fun currentFallSpeed(difficulty: Int, elapsedSec: Float): Float {
        val curve = curveFor(difficulty)
        val minutes = (elapsedSec / 60f).coerceAtLeast(0f)
        val accelerated = curve.initialFallSpeed * (1f + curve.speedGainPerMin).pow(minutes)
        return accelerated.coerceAtMost(MAX_FALL_SPEED_CELLS_PER_SEC)
    }

    fun pickRandomElement(planet: PlanetConfig, excluded: Set<MeteoType> = emptySet()): MeteoType {
        val candidates = planet.spawnWeights.entries.filter { (type, weight) ->
            type.isElement && weight > 0 && type !in excluded
        }
        if (candidates.isNotEmpty()) {
            val totalWeight = candidates.sumOf { it.value }
            var roll = random.nextInt(totalWeight)
            for ((type, weight) in candidates) {
                roll -= weight
                if (roll < 0) return type
            }
            return candidates.last().key
        }

        val filler = planet.antiPreMatchFiller.firstOrNull { it.isElement && it !in excluded }
        if (filler != null) return filler

        return MeteoType.entries.first { it.isElement && it !in excluded }
    }

    /**
     * Populates 3..4 initial grounded rows per column while strictly preventing any
     * horizontal or vertical 3-in-a-row pre-match.
     */
    fun populateInitialBoard(state: BoardState, minRows: Int = 3, maxRows: Int = 4) {
        require(minRows in 1..maxRows) { "Invalid initial row range: $minRows..$maxRows" }
        val planet = state.planet
        state.groundedColumns.forEach { it.clear() }
        state.fallingBlocks.clear()
        state.flickedBlocks.clear()
        state.activeStacks.clear()

        val columnHeights = IntArray(planet.gridWidth) {
            if (minRows == maxRows) minRows else random.nextInt(minRows, maxRows + 1)
        }

        val maxRowCount = columnHeights.maxOrNull() ?: 0
        for (row in 0 until maxRowCount) {
            for (col in 0 until planet.gridWidth) {
                if (row >= columnHeights[col]) continue
                val forbidden = mutableSetOf<MeteoType>()

                // Prevent vertical 3-in-a-row
                if (row >= 2) {
                    val b1 = state.groundedColumns[col][row - 1].type
                    val b2 = state.groundedColumns[col][row - 2].type
                    if (b1 == b2) forbidden.add(b1)
                }

                // Prevent horizontal 3-in-a-row
                if (col >= 2 &&
                    row < state.groundedColumns[col - 1].size &&
                    row < state.groundedColumns[col - 2].size
                ) {
                    val left1 = state.groundedColumns[col - 1][row].type
                    val left2 = state.groundedColumns[col - 2][row].type
                    if (left1 == left2) forbidden.add(left1)
                }

                val type = pickRandomElement(planet, forbidden)
                state.groundedColumns[col].add(
                    MeteoBlock(
                        uid = nextBlockUid(),
                        type = type,
                        col = col,
                        y = row.toFloat(),
                        vy = 0f,
                        state = BlockState.GROUNDED
                    )
                )
            }
        }
    }

    fun spawnRegularMeteosIfNeeded(state: BoardState, effectiveDt: Float): List<MeteoBlock> {
        // 逐块依次下落：场上仍有常规下落方块未落地时，不生成下一个常规方块
        if (state.fallingBlocks.any { !it.isGarbageOrigin }) {
            spawnAccumulatorSec = 0f
            return emptyList()
        }

        val spawned = mutableListOf<MeteoBlock>()
        spawnAccumulatorSec += effectiveDt
        val interval = currentSpawnIntervalSec(state.config.difficulty, state.elapsedSec)
        val fallSpeed = currentFallSpeed(state.config.difficulty, state.elapsedSec)

        if (spawnAccumulatorSec >= interval) {
            spawnAccumulatorSec = 0f
            val col = pickSpawnColumn(state)
            val block = MeteoBlock(
                uid = nextBlockUid(),
                type = pickRandomElement(state.planet),
                col = col,
                y = state.planet.gridHeight.toFloat(),
                vy = -fallSpeed * INITIAL_FALL_SPEED_RATIO,
                state = BlockState.FALLING
            )
            state.fallingBlocks.add(block)
            spawned.add(block)
        }
        return spawned
    }

    private fun pickSpawnColumn(state: BoardState): Int {
        val width = state.planet.gridWidth
        val clearCols = (0 until width).filter { col ->
            state.fallingBlocks.none { it.col == col && it.y > state.planet.gridHeight - 1.1f }
        }
        return if (clearCols.isNotEmpty()) {
            clearCols[random.nextInt(clearCols.size)]
        } else {
            random.nextInt(width)
        }
    }

    companion object {
        const val MIN_SPAWN_INTERVAL_SEC = 0.02f
        const val MAX_FALL_SPEED_CELLS_PER_SEC = 16.0f
        const val INITIAL_FALL_SPEED_RATIO = 0.25f

        private val CURVES = mapOf(
            1 to DifficultyCurve(1.60f, 2.6f, 0.04f, 0.04f, 6.0f),
            2 to DifficultyCurve(0.90f, 3.6f, 0.07f, 0.06f, 4.5f),
            3 to DifficultyCurve(0.35f, 6.2f, 0.10f, 0.09f, 3.0f),
            4 to DifficultyCurve(0.14f, 8.8f, 0.14f, 0.12f, 2.2f),
            5 to DifficultyCurve(0.03f, 12.0f, 0.18f, 0.15f, 1.5f)
        )

        fun curveFor(difficulty: Int): DifficultyCurve =
            CURVES[difficulty.coerceIn(1, 5)] ?: CURVES.getValue(2)
    }
}
