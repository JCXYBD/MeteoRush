package com.example.meteorush.engine.mode

import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.PlanetConfig
import kotlin.random.Random

data class EndlessRunSummary(
    val planetId: String,
    val difficulty: Int,
    val cpuLevel: Int,
    val score: Long,
    val maxChain: Int,
    val totalLaunched: Int,
    val durationSec: Float
)

/**
 * Pure-Kotlin coordinator for Custom Endless Mode.
 * Uses the selected home planet's physics throughout the entire run with independent
 * DIFFICULTY (1..5) and CPU LEVEL (1..5) controls.
 */
class EndlessController(
    val planet: PlanetConfig,
    val difficulty: Int = 2,
    val cpuLevel: Int = 1,
    private val random: Random = Random.Default
) {
    init {
        require(difficulty in 1..5) { "difficulty must be in 1..5, got $difficulty" }
        require(cpuLevel in 1..5) { "cpuLevel must be in 1..5, got $cpuLevel" }
    }

    fun createEngine(autoSpawnEnabled: Boolean = true): GameEngine {
        val config = GameConfig(
            mode = GameMode.ENDLESS,
            homePlanetId = planet.id,
            difficulty = difficulty,
            cpuLevel = cpuLevel
        )
        return GameEngine(
            planet = planet,
            config = config,
            random = random,
            autoSpawnEnabled = autoSpawnEnabled,
            stageObjective = null
        )
    }

    fun summarize(engine: GameEngine): EndlessRunSummary {
        return EndlessRunSummary(
            planetId = planet.id,
            difficulty = difficulty,
            cpuLevel = cpuLevel,
            score = engine.scoreState.resultDisplayScore,
            maxChain = engine.scoreState.maxChain,
            totalLaunched = engine.scoreState.totalLaunched,
            durationSec = engine.state.elapsedSec
        )
    }
}
