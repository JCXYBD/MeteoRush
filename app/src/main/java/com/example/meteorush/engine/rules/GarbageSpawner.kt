package com.example.meteorush.engine.rules

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import kotlin.math.ceil
import kotlin.random.Random

data class GarbageProfile(
    val minPeriodSec: Float,
    val maxPeriodSec: Float,
    val minCount: Int,
    val maxCount: Int,
    val warningDurationSec: Float
)

/**
 * Spawns periodic incoming garbage (BURNT) waves according to CPU LEVEL (1..5).
 * CPU LEVEL 1 completely disables garbage interference.
 */
class GarbageSpawner(
    private val random: Random = Random.Default
) {
    private var cooldownSec: Float = -1f
    private var warningRemainingSec: Float = 0f
    private var warningTotalSec: Float = 0f
    private var pendingCount: Int = 0
    private var pendingCols: Set<Int> = emptySet()
    private var isWarningActive: Boolean = false

    val warningRatio: Float?
        get() = if (isWarningActive && warningTotalSec > 0f) {
            (1f - warningRemainingSec / warningTotalSec).coerceIn(0f, 1f)
        } else {
            null
        }

    val incomingGarbageCols: Set<Int>
        get() = if (isWarningActive) pendingCols else emptySet()

    fun reset() {
        cooldownSec = -1f
        warningRemainingSec = 0f
        warningTotalSec = 0f
        pendingCount = 0
        pendingCols = emptySet()
        isWarningActive = false
    }

    /**
     * Advances garbage timer/warning and drops BURNT falling blocks when a wave triggers.
     * Returns the list of newly spawned garbage blocks (empty most ticks).
     */
    fun update(state: BoardState, dt: Float, spawner: BlockSpawner): List<MeteoBlock> {
        val cpuLevel = state.config.cpuLevel
        if (cpuLevel <= 1) {
            if (isWarningActive) reset()
            return emptyList()
        }

        val profile = profileFor(cpuLevel)
        if (cooldownSec < 0f && !isWarningActive) {
            cooldownSec = randomPeriod(profile)
        }

        if (!isWarningActive) {
            cooldownSec -= dt
            if (cooldownSec <= 0f) {
                val rawCount = randomCount(profile)
                val adjustedCount = ceil(rawCount * state.planet.garbageDefenseFactor)
                    .toInt()
                    .coerceAtLeast(1)
                pendingCount = adjustedCount
                pendingCols = pickTargetColumns(state.planet.gridWidth, adjustedCount)
                warningTotalSec = profile.warningDurationSec
                warningRemainingSec = profile.warningDurationSec
                isWarningActive = true
            }
            return emptyList()
        }

        warningRemainingSec -= dt
        if (warningRemainingSec > 0f) {
            return emptyList()
        }

        val dropped = dropPendingWave(state, spawner)
        isWarningActive = false
        pendingCols = emptySet()
        pendingCount = 0
        warningRemainingSec = 0f
        warningTotalSec = 0f
        cooldownSec = randomPeriod(profile)
        return dropped
    }

    private fun dropPendingWave(state: BoardState, spawner: BlockSpawner): List<MeteoBlock> {
        val spawned = mutableListOf<MeteoBlock>()
        val cols = pendingCols.toList().ifEmpty { (0 until state.planet.gridWidth).toList() }
        val colDropCounts = IntArray(state.planet.gridWidth)
        val fallSpeed = spawner.currentFallSpeed(state.config.difficulty, state.elapsedSec) * GARBAGE_FALL_SPEED_MULT
        val baseSpawnY = state.planet.gridHeight.toFloat()

        for (i in 0 until pendingCount) {
            val col = cols[i % cols.size]
            val staggerIndex = colDropCounts[col]++
            val block = MeteoBlock(
                uid = spawner.nextBlockUid(),
                type = MeteoType.BURNT,
                col = col,
                y = baseSpawnY + staggerIndex * 1.15f,
                vy = -fallSpeed * INITIAL_GARBAGE_SPEED_RATIO,
                state = BlockState.FALLING,
                isGarbageOrigin = true
            )
            state.fallingBlocks.add(block)
            spawned.add(block)
        }
        return spawned
    }

    private fun pickTargetColumns(gridWidth: Int, count: Int): Set<Int> {
        val targetColCount = count.coerceAtMost(gridWidth)
        val shuffled = (0 until gridWidth).shuffled(random)
        return shuffled.take(targetColCount).toSet()
    }

    private fun randomPeriod(profile: GarbageProfile): Float {
        val span = (profile.maxPeriodSec - profile.minPeriodSec).coerceAtLeast(0f)
        return profile.minPeriodSec + random.nextFloat() * span
    }

    private fun randomCount(profile: GarbageProfile): Int {
        return if (profile.minCount >= profile.maxCount) {
            profile.minCount
        } else {
            random.nextInt(profile.minCount, profile.maxCount + 1)
        }
    }

    companion object {
        private const val GARBAGE_FALL_SPEED_MULT = 1.15f
        private const val INITIAL_GARBAGE_SPEED_RATIO = 0.35f

        private val PROFILES = mapOf(
            2 to GarbageProfile(18f, 24f, 3, 5, 2.5f),
            3 to GarbageProfile(12f, 17f, 6, 10, 2.0f),
            4 to GarbageProfile(8f, 12f, 10, 16, 1.5f),
            5 to GarbageProfile(5f, 9f, 15, 24, 1.2f)
        )

        fun profileFor(cpuLevel: Int): GarbageProfile =
            PROFILES[cpuLevel.coerceIn(2, 5)] ?: PROFILES.getValue(2)
    }
}
