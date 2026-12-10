package com.example.meteorush.engine.physics

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.FloatingStack
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.ScoreState
import com.example.meteorush.engine.rules.ReversionSystem
import com.example.meteorush.engine.rules.ScoreEngine
import kotlin.math.max

class StackMerger {

    /**
     * Resolves Air Dock collisions: when a lower rising stack hits the underside of an upper
     * floating stack in any overlapping column, merges them into one unified FloatingStack
     * and awards +400 Air Dock points.
     */
    fun resolveAirDockCollisions(
        state: BoardState,
        scoreState: ScoreState,
        scoreEngine: ScoreEngine,
        events: MutableList<GameEvent>
    ): Int {
        var mergeCount = 0
        var safetyCounter = 0

        while (safetyCounter < MAX_MERGE_PASSES_PER_TICK) {
            safetyCounter++
            val pair = findFirstAirDockPair(state.activeStacks) ?: break
            val (lower, upper, contactY) = pair

            val sharedCols = lower.columns.keys.intersect(upper.columns.keys)
            val colCenter = if (sharedCols.isNotEmpty()) {
                sharedCols.average().toFloat()
            } else {
                lower.columns.keys.average().toFloat()
            }

            // Merge upper's columns into lower without overlapping blocks
            for ((col, upperColBlocks) in upper.columns) {
                upperColBlocks.sortBy { it.y }
                val existingLowerCol = lower.columns[col]
                if (existingLowerCol != null && existingLowerCol.isNotEmpty()) {
                    existingLowerCol.sortBy { it.y }
                    var nextY = existingLowerCol.maxOf { it.y + 1f }
                    for (block in upperColBlocks) {
                        block.y = nextY
                        block.vy = 0f
                        block.state = BlockState.IN_STACK
                        block.stackId = lower.stackId
                        existingLowerCol.add(block)
                        nextY += 1f
                    }
                } else {
                    val copied = upperColBlocks.toMutableList()
                    for (block in copied) {
                        block.vy = 0f
                        block.state = BlockState.IN_STACK
                        block.stackId = lower.stackId
                    }
                    lower.columns[col] = copied
                }
            }

            lower.ignitionCount = max(lower.ignitionCount, upper.ignitionCount)
            lower.vy = max(lower.vy, upper.vy.coerceAtLeast(0f))
            lower.isRising = lower.vy > 0f
            lower.thrustTimer = max(lower.thrustTimer, upper.thrustTimer)
            lower.baseY = lower.allBlocks().minOf { it.y }

            state.activeStacks.remove(upper)

            val points = scoreEngine.awardAirDock(scoreState)
            events.add(
                GameEvent.AirDocked(
                    colCenter = colCenter,
                    y = contactY,
                    mergedChain = lower.ignitionCount,
                    points = points
                )
            )
            mergeCount++
        }
        return mergeCount
    }

    /**
     * Lands any non-rising stack whose bottom touches the ground column top.
     * Snaps blocks cleanly to integer ground rows and preserves ignitionCount on BURNT blocks
     * for landing-buffer secondary ignition and Step Jump.
     */
    fun resolveStackLandings(state: BoardState, ignitionResolver: IgnitionResolver) {
        val planet = state.planet
        val revertDuration = ignitionResolver.computeRevertDuration(planet, state.elapsedSec)

        val stackIterator = state.activeStacks.iterator()
        while (stackIterator.hasNext()) {
            val stack = stackIterator.next()
            if (stack.isRising && stack.vy > 0f) continue

            val touchesGround = stack.columns.any { (col, colBlocks) ->
                val lowestY = colBlocks.minOfOrNull { it.y } ?: Float.MAX_VALUE
                val groundTopY = state.groundedColumns[col].size.toFloat()
                lowestY <= groundTopY + PhysicsEngine.LANDING_EPSILON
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
                        block.landedAtSec = state.elapsedSec
                        if (block.type == MeteoType.BURNT) {
                            block.lastIgnitionCount = max(block.lastIgnitionCount, stack.ignitionCount)
                            if (block.revertDuration <= 0f) {
                                val dur = if (block.isGarbageOrigin && planet.instantGarbageRevert) {
                                    ReversionSystem.INSTANT_GARBAGE_REVERT_SEC
                                } else {
                                    revertDuration
                                }
                                block.revertDuration = dur
                                block.revertTimer = dur
                            }
                        }
                        groundCol.add(block)
                    }
                }
                stackIterator.remove()
            }
        }
    }

    private data class AirDockPair(
        val lower: FloatingStack,
        val upper: FloatingStack,
        val contactY: Float
    )

    private fun findFirstAirDockPair(stacks: List<FloatingStack>): AirDockPair? {
        if (stacks.size < 2) return null
        for (i in stacks.indices) {
            for (j in stacks.indices) {
                if (i == j) continue
                val lower = stacks[i]
                val upper = stacks[j]
                // Lower must be moving faster upward than upper (or rising into upper)
                if (lower.vy <= upper.vy && !lower.isRising) continue
                if (lower.vy <= 0f) continue

                for ((col, lowerCol) in lower.columns) {
                    val upperCol = upper.columns[col] ?: continue
                    if (lowerCol.isEmpty() || upperCol.isEmpty()) continue
                    val lowerBottom = lowerCol.minOf { it.y }
                    val lowerTop = lowerCol.maxOf { it.y + 1f }
                    val upperBottom = upperCol.minOf { it.y }

                    if (lowerBottom < upperBottom && lowerTop >= upperBottom - AIR_DOCK_EPSILON) {
                        return AirDockPair(lower, upper, upperBottom)
                    }
                }
            }
        }
        return null
    }

    companion object {
        const val AIR_DOCK_EPSILON = 0.08f
        private const val MAX_MERGE_PASSES_PER_TICK = 16
    }
}
