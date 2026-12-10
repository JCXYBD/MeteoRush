package com.example.meteorush.engine.physics

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.FloatingStack
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PhysicsMode
import com.example.meteorush.engine.model.PlanetConfig
import com.example.meteorush.engine.model.TimeAccelBehavior
import com.example.meteorush.engine.rules.BlockSpawner

class PhysicsEngine(
    private val spawner: BlockSpawner,
    private val ignitionResolver: IgnitionResolver
) {
    fun resolveMaxFallSpeed(planet: PlanetConfig, isTimeAccelPressed: Boolean): Float {
        return when (planet.timeAccelBehavior) {
            TimeAccelBehavior.NORMAL -> planet.maxFallSpeed
            TimeAccelBehavior.SLOW_STACK_FALL -> {
                if (isTimeAccelPressed) planet.maxFallSpeed * SLOW_STACK_ACCEL_MULTIPLIER else planet.maxFallSpeed
            }
            TimeAccelBehavior.FAST_STACK_FALL -> {
                if (isTimeAccelPressed) planet.maxFallSpeed * FAST_STACK_ACCEL_MULTIPLIER else planet.maxFallSpeed
            }
        }
    }

    fun updateFallingBlocks(state: BoardState, dt: Float, isTimeAccelPressed: Boolean) {
        if (state.fallingBlocks.isEmpty()) return
        val baseSpeed = spawner.currentFallSpeed(state.config.difficulty, state.elapsedSec)
        val effectiveFallSpeed = baseSpeed * if (isTimeAccelPressed) TIME_ACCEL_SPAWN_MULTIPLIER else 1.0f
        val effectiveMode = ignitionResolver.resolveEffectivePhysicsMode(state.planet, state.elapsedSec)

        val iterator = state.fallingBlocks.iterator()
        while (iterator.hasNext()) {
            val block = iterator.next()
            block.vy = -effectiveFallSpeed
            block.y -= effectiveFallSpeed * dt

            // Check landing on top of a floating stack in the same column (skip INSTANT_CLEAR pass-through)
            val landingStack = findLandingStackForFallingBlock(state, block.col, block.y, effectiveMode)
            if (landingStack != null) {
                val stackCol = landingStack.columns.getOrPut(block.col) { mutableListOf() }
                val topY = stackCol.maxOfOrNull { it.y + 1f } ?: landingStack.baseY
                block.y = topY
                block.vy = 0f
                block.state = BlockState.IN_STACK
                block.stackId = landingStack.stackId
                stackCol.add(block)
                iterator.remove()
                continue
            }

            // Check landing on ground column
            val groundCol = state.groundedColumns[block.col]
            val groundTopY = groundCol.size.toFloat()
            if (block.y <= groundTopY + LANDING_EPSILON) {
                block.y = groundTopY
                block.vy = 0f
                block.state = BlockState.GROUNDED
                block.stackId = null
                groundCol.add(block)
                iterator.remove()
            }
        }
    }

    fun stepStacks(
        state: BoardState,
        dt: Float,
        isTimeAccelPressed: Boolean,
        events: MutableList<GameEvent>,
        onBlockLaunched: (MeteoType) -> Int
    ) {
        val planet = state.planet
        val effectiveMode = ignitionResolver.resolveEffectivePhysicsMode(planet, state.elapsedSec)
        val atmosphereY = planet.gridHeight.toFloat()

        val stackIterator = state.activeStacks.iterator()
        while (stackIterator.hasNext()) {
            val stack = stackIterator.next()
            val deltaY = computeStackDeltaY(stack, planet, effectiveMode, dt, isTimeAccelPressed)
            applyDeltaYToStack(stack, deltaY)

            // Remove blocks that escaped the atmosphere (y >= 12.0f)
            val colIterator = stack.columns.entries.iterator()
            while (colIterator.hasNext()) {
                val (col, colBlocks) = colIterator.next()
                val blockIterator = colBlocks.iterator()
                while (blockIterator.hasNext()) {
                    val block = blockIterator.next()
                    if (block.y >= atmosphereY) {
                        val points = onBlockLaunched(block.type)
                        events.add(
                            GameEvent.BlockLaunched(
                                col = col,
                                type = block.type,
                                points = points,
                                comboLaunched = 1
                            )
                        )
                        blockIterator.remove()
                    }
                }
                if (colBlocks.isEmpty()) {
                    colIterator.remove()
                }
            }

            if (stack.isEmpty()) {
                stackIterator.remove()
            } else {
                stack.baseY = stack.allBlocks().minOf { it.y }
            }
        }
    }

    fun resolveStackLandings(state: BoardState) {
        val stackIterator = state.activeStacks.iterator()
        while (stackIterator.hasNext()) {
            val stack = stackIterator.next()
            if (stack.isRising && stack.vy > 0f) continue

            val touchesGround = stack.columns.any { (col, colBlocks) ->
                val lowestY = colBlocks.minOfOrNull { it.y } ?: Float.MAX_VALUE
                val groundTopY = state.groundedColumns[col].size.toFloat()
                lowestY <= groundTopY + LANDING_EPSILON
            }

            if (touchesGround) {
                for ((col, colBlocks) in stack.columns) {
                    val groundCol = state.groundedColumns[col]
                    colBlocks.sortBy { it.y }
                    for (block in colBlocks) {
                        block.state = BlockState.GROUNDED
                        block.stackId = null
                        block.vy = 0f
                        block.y = groundCol.size.toFloat()
                        groundCol.add(block)
                    }
                }
                stackIterator.remove()
            }
        }
    }

    private fun computeStackDeltaY(
        stack: FloatingStack,
        planet: PlanetConfig,
        effectiveMode: PhysicsMode,
        dt: Float,
        isTimeAccelPressed: Boolean
    ): Float {
        val maxFall = resolveMaxFallSpeed(planet, isTimeAccelPressed)
        return when (effectiveMode) {
            PhysicsMode.INSTANT_CLEAR -> {
                stack.isRising = stack.vy > 0f
                if (stack.vy < INSTANT_CLEAR_VELOCITY * 0.5f) {
                    // Massive stack fallback drifts down slowly
                    stack.vy -= planet.gravity * dt
                    if (stack.vy < -maxFall) stack.vy = -maxFall
                    stack.isRising = stack.vy > 0f
                }
                stack.vy * dt
            }

            PhysicsMode.CONSTANT_VELOCITY -> {
                if (stack.isRising) {
                    val remaining = (planet.fixedRiseCells - stack.risenDistance).coerceAtLeast(0f)
                    val step = (stack.vy * dt).coerceAtMost(remaining)
                    stack.risenDistance += step
                    if (stack.risenDistance >= planet.fixedRiseCells - 0.0005f) {
                        stack.isRising = false
                        stack.vy = -maxFall
                    }
                    step
                } else {
                    stack.vy = -maxFall
                    stack.vy * dt
                }
            }

            PhysicsMode.FIXED_DURATION_RISE -> {
                if (stack.thrustTimer > 0f) {
                    stack.thrustTimer = (stack.thrustTimer - dt).coerceAtLeast(0f)
                    stack.isRising = true
                    val riseSpeed = stack.vy.coerceAtLeast(1.2f)
                    riseSpeed * dt
                } else {
                    stack.vy -= planet.gravity * dt
                    if (stack.vy < -maxFall) stack.vy = -maxFall
                    stack.isRising = stack.vy > 0f
                    stack.vy * dt
                }
            }

            PhysicsMode.STANDARD,
            PhysicsMode.ZERO_FIRST_IGNITION -> {
                stack.vy -= planet.gravity * dt
                if (stack.vy < -maxFall) stack.vy = -maxFall
                stack.isRising = stack.vy > 0f
                stack.vy * dt
            }
        }
    }

    private fun applyDeltaYToStack(stack: FloatingStack, deltaY: Float) {
        stack.baseY += deltaY
        for (colBlocks in stack.columns.values) {
            for (block in colBlocks) {
                block.y += deltaY
            }
        }
    }

    private fun findLandingStackForFallingBlock(
        state: BoardState,
        col: Int,
        fallingY: Float,
        effectiveMode: PhysicsMode
    ): FloatingStack? {
        if (effectiveMode == PhysicsMode.INSTANT_CLEAR) return null
        var bestStack: FloatingStack? = null
        var bestTopY = -1f
        for (stack in state.activeStacks) {
            val colBlocks = stack.columns[col] ?: continue
            if (colBlocks.isEmpty()) continue
            val stackTopY = colBlocks.maxOf { it.y + 1f }
            if (fallingY <= stackTopY + LANDING_EPSILON && fallingY >= stackTopY - 0.6f) {
                if (stackTopY > bestTopY) {
                    bestTopY = stackTopY
                    bestStack = stack
                }
            }
        }
        return bestStack
    }

    companion object {
        const val FIXED_DT = 1f / 60f
        const val LANDING_EPSILON = 0.05f
        const val INSTANT_CLEAR_VELOCITY = 45.0f
        const val TIME_ACCEL_SPAWN_MULTIPLIER = 3.5f
        const val SLOW_STACK_ACCEL_MULTIPLIER = 0.35f
        const val FAST_STACK_ACCEL_MULTIPLIER = 3.0f
    }
}
