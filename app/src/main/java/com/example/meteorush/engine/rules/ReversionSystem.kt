package com.example.meteorush.engine.rules

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.physics.IgnitionResolver

class ReversionSystem {

    /**
     * Only GROUNDED BURNT blocks tick down their reversion timer.
     * Airborne (IN_STACK) BURNT blocks never revert until they land.
     */
    fun update(
        state: BoardState,
        dt: Float,
        spawner: BlockSpawner,
        ignitionResolver: IgnitionResolver
    ): Int {
        var revertedCount = 0
        val planet = state.planet

        for (colList in state.groundedColumns) {
            for (block in colList) {
                if (block.type != MeteoType.BURNT || block.state != BlockState.GROUNDED) continue

                if (block.revertDuration <= 0f) {
                    val duration = if (block.isGarbageOrigin && planet.instantGarbageRevert) {
                        INSTANT_GARBAGE_REVERT_SEC
                    } else {
                        ignitionResolver.computeRevertDuration(planet, state.elapsedSec)
                    }
                    block.revertDuration = duration
                    block.revertTimer = duration
                }

                block.revertTimer -= dt
                if (block.revertTimer <= 0f) {
                    block.type = spawner.pickRandomElement(planet)
                    block.revertTimer = 0f
                    block.revertDuration = 0f
                    block.lastIgnitionCount = 0
                    block.isGarbageOrigin = false
                    revertedCount++
                }
            }
        }
        return revertedCount
    }

    companion object {
        const val INSTANT_GARBAGE_REVERT_SEC = 0.05f
    }
}
