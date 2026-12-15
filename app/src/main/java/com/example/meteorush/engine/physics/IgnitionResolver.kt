package com.example.meteorush.engine.physics

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.FloatingStack
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PhysicsMode
import com.example.meteorush.engine.model.PlanetConfig
import com.example.meteorush.engine.model.ScoreState
import com.example.meteorush.engine.rules.MatchGroup
import com.example.meteorush.engine.rules.ScoreEngine
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class IgnitionResolver {
    private var nextStackId: Long = 1L

    fun nextStackId(): Long = nextStackId++

    fun computeRevertDuration(planet: PlanetConfig, elapsedSec: Float, difficulty: Int = 2): Float {
        val decayed = planet.baseRevertSec * (1f - planet.revertDecayRate * (elapsedSec / 300f))
        val base = decayed.coerceAtLeast(planet.minRevertSec)
        return if (difficulty <= 1) base * 1.25f else base
    }

    fun computeEffectiveMass(blocks: Collection<MeteoBlock>, burntWeightRatio: Float): Float {
        var normal = 0
        var burnt = 0
        for (block in blocks) {
            if (block.type == MeteoType.BURNT) burnt++ else normal++
        }
        return normal * 1.0f + burnt * burntWeightRatio
    }

    fun computeMassFactor(planet: PlanetConfig, effectiveMass: Float): Float {
        val excess = (effectiveMass - 3.0f).coerceAtLeast(0f)
        return 1.0f / (1.0f + planet.massSensitivity * excess)
    }

    fun computeThrustVelocity(
        planet: PlanetConfig,
        effectiveMode: PhysicsMode,
        ignitionCount: Int,
        matchedCount: Int,
        isHorizontal: Boolean,
        isVertical: Boolean,
        minRow: Int,
        totalStackBlockCount: Int,
        effectiveMass: Float
    ): Float {
        val massFactor = computeMassFactor(planet, effectiveMass)
        val bottomBonus = if (minRow == 0) planet.bottomRowBonus else 1.0f
        val sizeBonus = 1.0f + 0.15f * (matchedCount - 3).coerceAtLeast(0)
        val chainIndex = (ignitionCount - 1).coerceIn(0, planet.chainCurve.lastIndex)
        val chainMult = planet.chainCurve[chainIndex]

        return when (effectiveMode) {
            PhysicsMode.INSTANT_CLEAR -> {
                if (totalStackBlockCount >= MASSIVE_STACK_THRESHOLD) {
                    6.0f * massFactor
                } else {
                    PhysicsEngine.INSTANT_CLEAR_VELOCITY
                }
            }

            PhysicsMode.ZERO_FIRST_IGNITION -> {
                if (ignitionCount <= 1 && matchedCount < 5) {
                    0f
                } else {
                    val basePower = if (ignitionCount <= 1) 1.5f else 1.0f
                    basePower * chainMult * bottomBonus * sizeBonus * massFactor * ZERO_FIRST_IGNITION_THRUST_SCALE
                }
            }

            PhysicsMode.CONSTANT_VELOCITY -> {
                max(planet.horizontalPower, planet.verticalPower).coerceAtLeast(6.0f)
            }

            PhysicsMode.FIXED_DURATION_RISE -> {
                val rawPower = selectDirectionPower(planet, isHorizontal, isVertical)
                if (rawPower <= 0.0001f) {
                    0f
                } else {
                    // 基准量 + 上下浮动：保证 3 秒持续上升时首燃不过半，连消可破空
                    val baseSpeed = (FIXED_DURATION_BASE_SPEED +
                        (rawPower - FIXED_DURATION_BASE_POWER_RATING) * FIXED_DURATION_FLUCTUATION_STEP)
                        .coerceAtLeast(FIXED_DURATION_MIN_SPEED)
                    val speed = baseSpeed * chainMult * bottomBonus * sizeBonus * massFactor
                    if (ignitionCount <= 1 && planet.fixedRiseSeconds > 0f) {
                        val maxRiseCells = planet.gridHeight * MAX_FIRST_IGNITION_RISE_RATIO * sizeBonus
                        speed.coerceAtMost(maxRiseCells / planet.fixedRiseSeconds)
                    } else {
                        speed
                    }
                }
            }

            PhysicsMode.STANDARD -> {
                val rawPower = selectDirectionPower(planet, isHorizontal, isVertical)
                if (rawPower <= 0.0001f) {
                    0f
                } else if (rawPower >= INFINITE_POWER_THRESHOLD) {
                    // 保留零层星 / 裂谷星等“纵向无限推力（∞）”的星球核心特色
                    rawPower * chainMult * bottomBonus * sizeBonus * massFactor * INFINITE_POWER_SCALE
                } else {
                    // 基准量 + 上下浮动：以标准星为基准，随星球方向推力与特性上下浮动
                    val directionalBase = (BASE_THRUST_VELOCITY +
                        (rawPower - BASE_POWER_RATING) * POWER_FLUCTUATION_STEP)
                        .coerceAtLeast(MIN_POSITIVE_THRUST_VELOCITY)
                    val rawVelocity = directionalBase * chainMult * bottomBonus * sizeBonus * massFactor
                    // 保底上升：当升力在重力的一定比例范围以上时，保底上升 6 格（避免升力略小于重力时几乎抬不动）
                    val flooredVelocity = if (planet.gravity > 0f &&
                        rawVelocity >= planet.gravity * MIN_GUARANTEED_RISE_LIFT_RATIO
                    ) {
                        val guaranteedVelocity = sqrt(2f * planet.gravity * GUARANTEED_MIN_RISE_CELLS)
                        max(rawVelocity, guaranteedVelocity)
                    } else {
                        rawVelocity
                    }
                    // 首燃高度上限约束：常规三格点火不越过屏幕一半（4/5 消按 sizeBonus 适度放宽）
                    if (ignitionCount <= 1 && planet.gravity > 0f) {
                        val maxFirstRiseCells = max(
                            planet.gridHeight * MAX_FIRST_IGNITION_RISE_RATIO * sizeBonus,
                            GUARANTEED_MIN_RISE_CELLS
                        )
                        val capVelocity = sqrt(2f * planet.gravity * maxFirstRiseCells)
                        min(flooredVelocity, capVelocity)
                    } else {
                        flooredVelocity
                    }
                }
            }
        }
    }

    /**
     * Resolves a match on the grounded board, including:
     * - Primary ignition
     * - Landing-buffer Secondary Ignition (adjacent to un-reverted BURNT blocks)
     * - Step Jump (horizontal match bridging recently landed column(s) with grounded neighbor column(s))
     */
    fun resolveGroundedIgnition(
        state: BoardState,
        match: MatchGroup,
        scoreState: ScoreState,
        scoreEngine: ScoreEngine,
        events: MutableList<GameEvent>
    ): FloatingStack? {
        val planet = state.planet
        val effectiveMode = resolveEffectivePhysicsMode(planet, state.elapsedSec)
        val revertDuration = computeRevertDuration(planet, state.elapsedSec, state.config.difficulty)

        val minRowByCol = mutableMapOf<Int, Int>()
        val maxRowByCol = mutableMapOf<Int, Int>()
        for (block in match.blocks) {
            val colList = state.groundedColumns[block.col]
            val rowIdx = colList.indexOfFirst { it.uid == block.uid }
            if (rowIdx < 0) continue
            minRowByCol[block.col] = min(minRowByCol[block.col] ?: rowIdx, rowIdx)
            maxRowByCol[block.col] = max(maxRowByCol[block.col] ?: rowIdx, rowIdx)
        }
        if (minRowByCol.isEmpty()) return null

        // Detect landing-buffer Secondary Ignition (touching un-reverted BURNT blocks above or below)
        var inheritedIgnitionCount = 0
        val liftStartRowByCol = minRowByCol.toMutableMap()
        for ((col, minRow) in minRowByCol) {
            val colList = state.groundedColumns[col]
            val maxRow = maxRowByCol.getValue(col)
            if (minRow > 0) {
                val below = colList[minRow - 1]
                if (below.type == MeteoType.BURNT) {
                    inheritedIgnitionCount = max(inheritedIgnitionCount, max(below.lastIgnitionCount, 1))
                    // Include the BURNT base directly beneath the match so the whole landed stack lifts
                    liftStartRowByCol[col] = minRow - 1
                }
            }
            if (maxRow + 1 < colList.size) {
                val above = colList[maxRow + 1]
                if (above.type == MeteoType.BURNT) {
                    inheritedIgnitionCount = max(inheritedIgnitionCount, max(above.lastIgnitionCount, 1))
                }
            }
        }

        // Detect Step Jump: horizontal match combining recently landed block(s) with already-grounded neighbor(s)
        var isStepJump = false
        if (match.isHorizontal) {
            val hasRecentlyLanded = match.blocks.any { block ->
                block.landedAtSec >= 0f && (state.elapsedSec - block.landedAtSec) <= STEP_JUMP_WINDOW_SEC
            }
            val hasNonRecentNeighbor = match.blocks.any { block ->
                block.landedAtSec < 0f || (state.elapsedSec - block.landedAtSec) > STEP_JUMP_WINDOW_SEC
            }
            if (hasRecentlyLanded && hasNonRecentNeighbor) {
                isStepJump = true
                scoreState.stepJumps += 1
            }
        }

        val newIgnitionCount = when {
            inheritedIgnitionCount > 0 -> inheritedIgnitionCount + 1
            isStepJump -> 2
            else -> 1
        }

        val globalMinRow = liftStartRowByCol.values.min()
        val colCenter = minRowByCol.keys.average().toFloat()

        // Carbonize matched blocks
        for (block in match.blocks) {
            block.type = MeteoType.BURNT
            block.revertDuration = revertDuration
            block.revertTimer = revertDuration
            block.lastIgnitionCount = newIgnitionCount
        }

        val ignitionPoints = scoreEngine.awardIgnition(scoreState, match.blocks.size, newIgnitionCount)

        // Gravitas: first ignition with < 5 blocks carbonizes in place without lifting off
        if (effectiveMode == PhysicsMode.ZERO_FIRST_IGNITION && newIgnitionCount <= 1 && match.blocks.size < 5) {
            events.add(
                GameEvent.Ignited(
                    colCenter = colCenter,
                    y = globalMinRow.toFloat(),
                    count = match.blocks.size,
                    chain = newIgnitionCount,
                    isHorizontal = match.isHorizontal,
                    isSplit = false,
                    isStepJump = isStepJump,
                    points = ignitionPoints
                )
            )
            return null
        }

        val stackId = nextStackId()
        val stackColumns = mutableMapOf<Int, MutableList<MeteoBlock>>()
        val packagedBlocks = mutableListOf<MeteoBlock>()

        for ((col, startRow) in liftStartRowByCol) {
            val groundCol = state.groundedColumns[col]
            if (startRow !in groundCol.indices) continue
            val lifted = groundCol.subList(startRow, groundCol.size).toMutableList()
            groundCol.subList(startRow, groundCol.size).clear()
            for (block in lifted) {
                block.state = BlockState.IN_STACK
                block.stackId = stackId
                block.vy = 0f
            }
            stackColumns[col] = lifted
            packagedBlocks.addAll(lifted)
        }

        if (packagedBlocks.isEmpty()) return null

        val effectiveMass = computeEffectiveMass(packagedBlocks, planet.burntWeightRatio)
        val initialVy = computeThrustVelocity(
            planet = planet,
            effectiveMode = effectiveMode,
            ignitionCount = newIgnitionCount,
            matchedCount = match.blocks.size,
            isHorizontal = match.isHorizontal,
            isVertical = match.isVertical,
            minRow = globalMinRow,
            totalStackBlockCount = packagedBlocks.size,
            effectiveMass = effectiveMass
        )

        // If thrust is strictly zero (e.g. Vubble vertical-only ignition), leave carbonized on ground
        if (initialVy <= 0.0001f) {
            for ((col, lifted) in stackColumns) {
                val groundCol = state.groundedColumns[col]
                for (block in lifted) {
                    block.state = BlockState.GROUNDED
                    block.stackId = null
                    block.y = groundCol.size.toFloat()
                    groundCol.add(block)
                }
            }
            events.add(
                GameEvent.Ignited(
                    colCenter = colCenter,
                    y = globalMinRow.toFloat(),
                    count = match.blocks.size,
                    chain = newIgnitionCount,
                    isHorizontal = match.isHorizontal,
                    isSplit = false,
                    isStepJump = isStepJump,
                    points = ignitionPoints
                )
            )
            return null
        }

        val stack = FloatingStack(
            stackId = stackId,
            baseY = packagedBlocks.minOf { it.y },
            vy = initialVy,
            ignitionCount = newIgnitionCount,
            thrustTimer = if (effectiveMode == PhysicsMode.FIXED_DURATION_RISE) planet.fixedRiseSeconds else 0f,
            risenDistance = 0f,
            isRising = true,
            columns = stackColumns
        )
        state.activeStacks.add(stack)

        events.add(
            GameEvent.Ignited(
                colCenter = colCenter,
                y = stack.baseY,
                count = match.blocks.size,
                chain = newIgnitionCount,
                isHorizontal = match.isHorizontal,
                isSplit = false,
                isStepJump = isStepJump,
                points = ignitionPoints
            )
        )
        return stack
    }

    /**
     * Resolves Secondary Ignition inside an airborne FloatingStack:
     * - Case A (distance to underlying BURNT base <= 1 cell): Whole-stack boost, chain + 1
     * - Case B (distance >= 2 cells): Splits upper portion into a new independent FloatingStack
     */
    fun resolveStackIgnition(
        state: BoardState,
        match: MatchGroup,
        scoreState: ScoreState,
        scoreEngine: ScoreEngine,
        events: MutableList<GameEvent>
    ): FloatingStack? {
        val stackId = match.stackId ?: return null
        val stack = state.activeStacks.firstOrNull { it.stackId == stackId } ?: return null
        val planet = state.planet
        val effectiveMode = resolveEffectivePhysicsMode(planet, state.elapsedSec)
        val revertDuration = computeRevertDuration(planet, state.elapsedSec, state.config.difficulty)

        val minRelRowByCol = mutableMapOf<Int, Int>()
        for (block in match.blocks) {
            val colList = stack.columns[block.col] ?: continue
            val relRow = colList.indexOfFirst { it.uid == block.uid }
            if (relRow < 0) continue
            minRelRowByCol[block.col] = min(minRelRowByCol[block.col] ?: relRow, relRow)
        }
        if (minRelRowByCol.isEmpty()) return null

        // Determine whether the ignition is within <= 1 cell of a BURNT floor in the stack
        var touchesBurntBase = false
        for ((col, minRelRow) in minRelRowByCol) {
            val colList = stack.columns[col] ?: continue
            var highestBurntRow = -1
            for (r in 0..minRelRow) {
                if (colList[r].type == MeteoType.BURNT) {
                    highestBurntRow = r
                }
            }
            if (highestBurntRow >= 0 && (minRelRow - highestBurntRow) <= 1) {
                touchesBurntBase = true
                break
            }
        }

        val newChain = stack.ignitionCount + 1
        val colCenter = minRelRowByCol.keys.average().toFloat()
        val ignitionY = match.blocks.minOf { it.y }

        // Carbonize matched blocks
        for (block in match.blocks) {
            block.type = MeteoType.BURNT
            block.revertDuration = revertDuration
            block.revertTimer = revertDuration
            block.lastIgnitionCount = newChain
        }

        val points = scoreEngine.awardIgnition(scoreState, match.blocks.size, newChain)

        if (touchesBurntBase) {
            // Case A: Whole-stack secondary boost
            stack.ignitionCount = newChain
            val allBlocks = stack.allBlocks()
            val effectiveMass = computeEffectiveMass(allBlocks, planet.burntWeightRatio)
            val boost = computeThrustVelocity(
                planet = planet,
                effectiveMode = effectiveMode,
                ignitionCount = newChain,
                matchedCount = match.blocks.size,
                isHorizontal = match.isHorizontal,
                isVertical = match.isVertical,
                minRow = 1,
                totalStackBlockCount = allBlocks.size,
                effectiveMass = effectiveMass
            )
            stack.vy = max(stack.vy, 0f) + boost
            stack.isRising = stack.vy > 0f
            if (effectiveMode == PhysicsMode.FIXED_DURATION_RISE) {
                stack.thrustTimer = planet.fixedRiseSeconds
            }
            if (effectiveMode == PhysicsMode.CONSTANT_VELOCITY) {
                stack.risenDistance = 0f
            }
            events.add(
                GameEvent.Ignited(
                    colCenter = colCenter,
                    y = ignitionY,
                    count = match.blocks.size,
                    chain = newChain,
                    isHorizontal = match.isHorizontal,
                    isSplit = false,
                    isStepJump = false,
                    points = points
                )
            )
            return stack
        } else {
            // Case B: Stack Split — upper portion detaches into a new rising FloatingStack
            val newStackId = nextStackId()
            val upperColumns = mutableMapOf<Int, MutableList<MeteoBlock>>()
            val upperBlocks = mutableListOf<MeteoBlock>()

            for ((col, splitIdx) in minRelRowByCol) {
                val colList = stack.columns[col] ?: continue
                if (splitIdx !in colList.indices) continue
                val detached = colList.subList(splitIdx, colList.size).toMutableList()
                colList.subList(splitIdx, colList.size).clear()
                for (block in detached) {
                    block.state = BlockState.IN_STACK
                    block.stackId = newStackId
                    block.vy = 0f
                }
                upperColumns[col] = detached
                upperBlocks.addAll(detached)
                if (colList.isEmpty()) {
                    stack.columns.remove(col)
                }
            }

            if (stack.isEmpty()) {
                state.activeStacks.remove(stack)
            } else {
                stack.baseY = stack.allBlocks().minOf { it.y }
            }

            if (upperBlocks.isEmpty()) return null

            val effectiveMass = computeEffectiveMass(upperBlocks, planet.burntWeightRatio)
            val boost = computeThrustVelocity(
                planet = planet,
                effectiveMode = effectiveMode,
                ignitionCount = newChain,
                matchedCount = match.blocks.size,
                isHorizontal = match.isHorizontal,
                isVertical = match.isVertical,
                minRow = 1,
                totalStackBlockCount = upperBlocks.size,
                effectiveMass = effectiveMass
            )
            val upperStack = FloatingStack(
                stackId = newStackId,
                baseY = upperBlocks.minOf { it.y },
                vy = boost,
                ignitionCount = newChain,
                thrustTimer = if (effectiveMode == PhysicsMode.FIXED_DURATION_RISE) planet.fixedRiseSeconds else 0f,
                risenDistance = 0f,
                isRising = boost > 0f,
                columns = upperColumns
            )
            state.activeStacks.add(upperStack)

            events.add(
                GameEvent.Ignited(
                    colCenter = colCenter,
                    y = upperStack.baseY,
                    count = match.blocks.size,
                    chain = newChain,
                    isHorizontal = match.isHorizontal,
                    isSplit = true,
                    isStepJump = false,
                    points = points
                )
            )
            return upperStack
        }
    }

    fun resolveEffectivePhysicsMode(planet: PlanetConfig, elapsedSec: Float): PhysicsMode {
        val sageAt = planet.enableSageModeAtSec
        return if (sageAt != null && elapsedSec >= sageAt) {
            PhysicsMode.INSTANT_CLEAR
        } else {
            planet.physicsMode
        }
    }

    private fun selectDirectionPower(
        planet: PlanetConfig,
        isHorizontal: Boolean,
        isVertical: Boolean
    ): Float {
        return when {
            isHorizontal && isVertical -> max(planet.horizontalPower, planet.verticalPower)
            isHorizontal -> planet.horizontalPower
            else -> planet.verticalPower
        }
    }

    companion object {
        const val MASSIVE_STACK_THRESHOLD = 40
        const val STEP_JUMP_WINDOW_SEC = 0.5f

        // 升力基准量 + 上下浮动参数（以标准重力星为基准）
        const val BASE_POWER_RATING = 6.0f
        const val BASE_THRUST_VELOCITY = 7.2f
        const val POWER_FLUCTUATION_STEP = 0.80f
        const val MIN_POSITIVE_THRUST_VELOCITY = 1.5f
        const val MAX_FIRST_IGNITION_RISE_RATIO = 0.50f
        // 升力 < 重力 但在 [MIN_GUARANTEED_RISE_LIFT_RATIO * gravity, gravity) 范围内时，保底上升 6 格
        const val MIN_GUARANTEED_RISE_LIFT_RATIO = 0.50f
        const val GUARANTEED_MIN_RISE_CELLS = 6.0f

        // 特殊机制星球参数
        const val INFINITE_POWER_THRESHOLD = 20.0f
        const val INFINITE_POWER_SCALE = 2.0f
        const val ZERO_FIRST_IGNITION_THRUST_SCALE = 2.4f
        const val FIXED_DURATION_BASE_POWER_RATING = 4.5f
        const val FIXED_DURATION_BASE_SPEED = 1.45f
        const val FIXED_DURATION_FLUCTUATION_STEP = 0.25f
        const val FIXED_DURATION_MIN_SPEED = 0.8f
    }
}
