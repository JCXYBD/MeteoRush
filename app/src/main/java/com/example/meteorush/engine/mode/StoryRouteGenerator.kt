package com.example.meteorush.engine.mode

import com.example.meteorush.engine.model.PlanetConfig
import kotlin.math.roundToInt
import kotlin.random.Random

data class StoryStage(
    val stageIndex: Int,
    val planet: PlanetConfig,
    val objective: StageObjective
)

data class StoryRoute(
    val homePlanetId: String,
    val difficulty: Int,
    val cpuLevel: Int,
    val stages: List<StoryStage>
) {
    init {
        require(stages.size == TOTAL_STAGES) { "StoryRoute must have $TOTAL_STAGES stages" }
    }

    fun encounteredPlanetIds(): Set<String> = stages.map { it.planet.id }.toSet()

    companion object {
        const val TOTAL_STAGES = 5
    }
}

/**
 * Generates a 5-stage Straight Story Mode route:
 * - Home planet never appears in the route (for any non-boss home planet).
 * - Stage 1: randomly chosen from the remaining starter planets.
 * - Stages 2..4: 3 distinct non-boss planets including at least 2 currently locked feature planets
 *   (gracefully degrades if fewer than 2 feature planets remain locked).
 * - Stage 5: fixed Boss planet (Meteo).
 */
class StoryRouteGenerator(
    private val random: Random = Random.Default
) {
    fun generate(
        enabledPlanets: List<PlanetConfig>,
        homePlanetId: String,
        unlockedPlanetIds: Set<String>,
        difficulty: Int,
        cpuLevel: Int
    ): StoryRoute {
        val boss = enabledPlanets.firstOrNull { it.isBoss }
            ?: error("No boss planet found in enabledPlanets")

        val starters = enabledPlanets.filter { it.isStarter && it.id != homePlanetId }
        require(starters.isNotEmpty()) { "No eligible starter planet for Stage 1" }
        val stage1Planet = starters[random.nextInt(starters.size)]

        val middlePool = enabledPlanets.filter {
            !it.isBoss && it.id != homePlanetId && it.id != stage1Planet.id
        }
        val lockedFeatures = middlePool.filter { !it.isStarter && it.id !in unlockedPlanetIds }
            .shuffled(random)
        val requiredLockedCount = minOf(MIN_LOCKED_IN_MIDDLE_STAGES, lockedFeatures.size)

        val selectedMiddle = mutableListOf<PlanetConfig>()
        selectedMiddle.addAll(lockedFeatures.take(requiredLockedCount))

        val remainingMiddlePool = middlePool
            .filter { candidate -> selectedMiddle.none { it.id == candidate.id } }
            .shuffled(random)

        val needed = MIDDLE_STAGE_COUNT - selectedMiddle.size
        require(remainingMiddlePool.size >= needed) {
            "Insufficient planets to build Story stages 2..4: need $needed, have ${remainingMiddlePool.size}"
        }
        selectedMiddle.addAll(remainingMiddlePool.take(needed))
        selectedMiddle.shuffle(random)

        val orderedPlanets = listOf(stage1Planet) + selectedMiddle + listOf(boss)
        val stages = orderedPlanets.mapIndexed { idx, planet ->
            val stageNumber = idx + 1
            val target = targetLaunchedForStage(stageNumber, difficulty)
            StoryStage(
                stageIndex = stageNumber,
                planet = planet,
                objective = StageObjective(
                    stageIndex = stageNumber,
                    totalStages = StoryRoute.TOTAL_STAGES,
                    targetLaunched = target,
                    isBossStage = stageNumber == StoryRoute.TOTAL_STAGES
                )
            )
        }

        return StoryRoute(
            homePlanetId = homePlanetId,
            difficulty = difficulty,
            cpuLevel = cpuLevel,
            stages = stages
        )
    }

    fun targetLaunchedForStage(stageIndex: Int, difficulty: Int): Int {
        val base = BASE_STAGE_TARGETS[(stageIndex - 1).coerceIn(0, BASE_STAGE_TARGETS.lastIndex)]
        val scale = when (difficulty.coerceIn(1, 5)) {
            1 -> 0.8f
            2 -> 1.0f
            3 -> 1.15f
            4 -> 1.3f
            else -> 1.5f
        }
        val raw = (base * scale).roundToInt()
        return ((raw + 2) / 5) * 5
    }

    companion object {
        private const val MIDDLE_STAGE_COUNT = 3
        private const val MIN_LOCKED_IN_MIDDLE_STAGES = 2
        private val BASE_STAGE_TARGETS = intArrayOf(80, 100, 120, 140, 180)
    }
}
