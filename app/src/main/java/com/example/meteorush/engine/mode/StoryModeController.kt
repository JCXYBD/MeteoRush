package com.example.meteorush.engine.mode

import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.ScoreState
import com.example.meteorush.engine.rules.ScoreEngine
import kotlin.random.Random

data class StoryStageOutcome(
    val stageIndex: Int,
    val planetId: String,
    val consecutiveStageBonus: Int,
    val bossClearBonus: Int,
    val isStoryCompleted: Boolean,
    val planetIdsToUnlock: Set<String>
)

/**
 * Coordinates a 5-stage Story Mode run, dynamically switching PlanetConfig each stage,
 * carrying ScoreState across stages, and determining unlocked planets upon completion.
 */
class StoryModeController(
    val route: StoryRoute,
    private val random: Random = Random.Default
) {
    val scoreState: ScoreState = ScoreState()
    private val scoreEngine: ScoreEngine = ScoreEngine()

    var currentStageIndex: Int = 0
        private set

    val currentStage: StoryStage
        get() = route.stages[currentStageIndex]

    val hasNextStage: Boolean
        get() = currentStageIndex + 1 < route.stages.size

    fun createEngineForCurrentStage(autoSpawnEnabled: Boolean = true): GameEngine {
        val stage = currentStage
        val config = GameConfig(
            mode = GameMode.STORY,
            homePlanetId = route.homePlanetId,
            difficulty = route.difficulty,
            cpuLevel = route.cpuLevel
        )
        return GameEngine(
            planet = stage.planet,
            config = config,
            random = random,
            autoSpawnEnabled = autoSpawnEnabled,
            stageObjective = stage.objective,
            initialScoreState = scoreState
        )
    }

    fun advanceToNextStage(autoSpawnEnabled: Boolean = true): GameEngine {
        check(hasNextStage) { "Already at the final stage (${currentStageIndex + 1}/${route.stages.size})" }
        currentStageIndex += 1
        return createEngineForCurrentStage(autoSpawnEnabled)
    }

    fun continueCurrentStage(autoSpawnEnabled: Boolean = true): GameEngine {
        scoreEngine.applyContinuePenalty(scoreState)
        return createEngineForCurrentStage(autoSpawnEnabled)
    }

    fun onCurrentStageCleared(currentlyUnlockedPlanetIds: Set<String>): StoryStageOutcome {
        val stage = currentStage
        val consecutiveBonus = scoreEngine.awardStoryStageClear(scoreState)
        val isCompleted = currentStageIndex == route.stages.lastIndex
        val bossBonus = if (isCompleted) {
            scoreEngine.awardStoryBossClear(scoreState, route.difficulty)
        } else {
            0
        }
        val toUnlock = if (isCompleted) {
            route.encounteredPlanetIds()
                .filter { it !in currentlyUnlockedPlanetIds }
                .toSet()
        } else {
            emptySet()
        }
        return StoryStageOutcome(
            stageIndex = stage.stageIndex,
            planetId = stage.planet.id,
            consecutiveStageBonus = consecutiveBonus,
            bossClearBonus = bossBonus,
            isStoryCompleted = isCompleted,
            planetIdsToUnlock = toUnlock
        )
    }
}
