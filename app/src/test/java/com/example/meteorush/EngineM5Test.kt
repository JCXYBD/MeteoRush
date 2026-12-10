package com.example.meteorush

import com.example.meteorush.data.KeyValueStore
import com.example.meteorush.data.PlanetJsonParser
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.data.SaveRepository
import com.example.meteorush.engine.mode.EndlessController
import com.example.meteorush.engine.mode.StoryModeController
import com.example.meteorush.engine.mode.StoryRouteGenerator
import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.GamePhase
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.physics.PhysicsEngine
import com.example.meteorush.engine.rules.BlockSpawner
import com.example.meteorush.engine.rules.GarbageSpawner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class EngineM5Test {

    private class InMemoryStore : KeyValueStore {
        private val sets = mutableMapOf<String, Set<String>>()
        private val longs = mutableMapOf<String, Long>()
        private val bools = mutableMapOf<String, Boolean>()

        override fun getStringSet(key: String): Set<String>? = sets[key]
        override fun putStringSet(key: String, value: Set<String>) { sets[key] = value.toSet() }
        override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue
        override fun putLong(key: String, value: Long) { longs[key] = value }
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean = bools[key] ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) { bools[key] = value }
    }

    private fun loadRepository(): PlanetRepository {
        val candidates = listOf(
            File("src/main/assets/planets.json"),
            File("app/src/main/assets/planets.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
            ?: error("planets.json not found from cwd=${File(".").absolutePath}")
        return PlanetRepository(PlanetJsonParser.parse(jsonFile.readText(Charsets.UTF_8)))
    }

    @Test
    fun garbageSpawnerIsCompletelyDisabledAtCpuLevel1() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val state = BoardState(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id, difficulty = 3, cpuLevel = 1)
        )
        val spawner = BlockSpawner(Random(10))
        val garbageSpawner = GarbageSpawner(Random(10))

        var totalSpawned = 0
        repeat(60 * 120) {
            val dropped = garbageSpawner.update(state, PhysicsEngine.FIXED_DT, spawner)
            totalSpawned += dropped.size
            assertNull(garbageSpawner.warningRatio)
            assertTrue(garbageSpawner.incomingGarbageCols.isEmpty())
        }
        assertEquals(0, totalSpawned)
        assertTrue(state.fallingBlocks.isEmpty())
    }

    @Test
    fun garbageSpawnerWarnsThenDropsBurntBlocksAndScalesWithCpuLevelAndDefense() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val freaze = repo.getById("freaze")

        fun simulateTotalGarbage(planetId: String, cpuLevel: Int, seconds: Int): Pair<Boolean, Int> {
            val planet = repo.getById(planetId)
            val state = BoardState(
                planet = planet,
                config = GameConfig(GameMode.ENDLESS, planet.id, difficulty = 2, cpuLevel = cpuLevel)
            )
            val spawner = BlockSpawner(Random(42))
            val garbageSpawner = GarbageSpawner(Random(42))
            var sawWarning = false
            var total = 0
            repeat(seconds * 60) {
                val dropped = garbageSpawner.update(state, PhysicsEngine.FIXED_DT, spawner)
                if (garbageSpawner.warningRatio != null) {
                    sawWarning = true
                    assertTrue(garbageSpawner.incomingGarbageCols.isNotEmpty())
                }
                for (b in dropped) {
                    assertEquals(MeteoType.BURNT, b.type)
                    assertTrue(b.isGarbageOrigin)
                    assertEquals(BlockState.FALLING, b.state)
                }
                total += dropped.size
            }
            return sawWarning to total
        }

        val (warn2, countLv2) = simulateTotalGarbage(geolyte.id, cpuLevel = 2, seconds = 60)
        val (warn5, countLv5) = simulateTotalGarbage(geolyte.id, cpuLevel = 5, seconds = 60)
        val (_, countFreazeLv5) = simulateTotalGarbage(freaze.id, cpuLevel = 5, seconds = 60)

        assertTrue(warn2)
        assertTrue(warn5)
        assertTrue("Lv2 should drop garbage within 60s", countLv2 > 0)
        assertTrue("Lv5 ($countLv5) must drop significantly more garbage than Lv2 ($countLv2)", countLv5 > countLv2 * 3)
        assertTrue("Freaze defense ($countFreazeLv5) should reduce garbage vs Geolyte ($countLv5)", countFreazeLv5 < countLv5)
    }

    @Test
    fun storyRouteGeneratorEnforcesAllConstraintsAcross1000Runs() {
        val repo = loadRepository()
        val enabled = repo.getEnabledPlanets()
        val starterIds = repo.getStarterPlanets().map { it.id }.toSet()
        val featureIds = repo.getUnlockableFeaturePlanets().map { it.id }.toSet()
        val generator = StoryRouteGenerator(Random(2026))

        // Case 1: Fresh save (only 5 starters unlocked) — 1000 randomized runs
        repeat(1000) { i ->
            val home = starterIds.elementAt(i % starterIds.size)
            val route = generator.generate(
                enabledPlanets = enabled,
                homePlanetId = home,
                unlockedPlanetIds = starterIds,
                difficulty = (i % 5) + 1,
                cpuLevel = (i % 5) + 1
            )
            assertEquals(5, route.stages.size)
            val ids = route.stages.map { it.planet.id }
            assertEquals("Route must have 5 unique planets", 5, ids.toSet().size)
            assertFalse("Home planet $home must not appear in route", home in ids)
            assertTrue("Stage 1 must be a starter planet", ids[0] in starterIds)
            assertEquals("Stage 5 must be Boss Meteo", "meteo", ids[4])

            val middleIds = ids.subList(1, 4)
            val lockedFeatureCount = middleIds.count { it in featureIds && it !in starterIds }
            assertTrue("Stages 2..4 must include >= 2 locked feature planets, got $lockedFeatureCount", lockedFeatureCount >= 2)
        }

        // Case 2: Only 1 locked feature planet remains — gracefully includes it and fills remaining slots
        val allExceptOne = starterIds + featureIds.drop(1)
        val lastLocked = featureIds.first()
        repeat(50) {
            val route = generator.generate(
                enabledPlanets = enabled,
                homePlanetId = "geolyte",
                unlockedPlanetIds = allExceptOne,
                difficulty = 3,
                cpuLevel = 2
            )
            val middleIds = route.stages.subList(1, 4).map { it.planet.id }
            assertTrue("Last remaining locked planet $lastLocked must be included", lastLocked in middleIds)
            assertEquals("meteo", route.stages[4].planet.id)
        }

        // Case 3: All planets already unlocked — still produces valid 5 unique stages avoiding home planet
        val allUnlocked = enabled.map { it.id }.toSet()
        val route = generator.generate(
            enabledPlanets = enabled,
            homePlanetId = "hevendor",
            unlockedPlanetIds = allUnlocked,
            difficulty = 4,
            cpuLevel = 3
        )
        val ids = route.stages.map { it.planet.id }
        assertEquals(5, ids.toSet().size)
        assertFalse("hevendor" in ids)
        assertEquals("meteo", ids[4])
    }

    @Test
    fun storyModeControllerSwitchesPlanetsCarriesScoreAndUnlocksPlanetsOnClear() {
        val repo = loadRepository()
        val saveRepo = SaveRepository(InMemoryStore())
        val generator = StoryRouteGenerator(Random(99))
        val route = generator.generate(
            enabledPlanets = repo.getEnabledPlanets(),
            homePlanetId = "geolyte",
            unlockedPlanetIds = saveRepo.getUnlockedPlanetIds(),
            difficulty = 2,
            cpuLevel = 1
        )
        val controller = StoryModeController(route, Random(99))

        // Walk through all 5 stages and verify dynamic planet switching + stage clear trigger
        for (stageIdx in 0 until 5) {
            val engine = if (stageIdx == 0) {
                controller.createEngineForCurrentStage(autoSpawnEnabled = false)
            } else {
                controller.advanceToNextStage(autoSpawnEnabled = false)
            }
            engine.start(populateInitialBoard = false)
            assertEquals(route.stages[stageIdx].planet.id, engine.state.planet.id)
            assertNotNull(engine.snapshot().stageTargetLaunched)

            // Simulate launching enough blocks to hit stage objective using direct high-velocity stack
            val target = route.stages[stageIdx].objective.targetLaunched
            // Place blocks in a single instant-escape stack by invoking score + tick via Hevendor-style lift
            val stackId = engine.ignitionResolver.nextStackId()
            val cols = mutableMapOf<Int, MutableList<MeteoBlock>>()
            val list = mutableListOf<MeteoBlock>()
            repeat(target) { k ->
                list.add(
                    MeteoBlock(
                        uid = engine.spawner.nextBlockUid(),
                        type = MeteoType.FIRE,
                        col = 0,
                        y = 12.1f + k,
                        state = BlockState.IN_STACK,
                        stackId = stackId
                    )
                )
            }
            cols[0] = list
            engine.state.activeStacks.add(
                com.example.meteorush.engine.model.FloatingStack(
                    stackId = stackId,
                    baseY = 12.1f,
                    vy = 10f,
                    ignitionCount = 1,
                    columns = cols
                )
            )

            engine.tick()
            assertEquals(GamePhase.STAGE_CLEAR, engine.state.phase)
            assertTrue(engine.drainEvents().any { it is GameEvent.StageCleared })

            val outcome = controller.onCurrentStageCleared(saveRepo.getUnlockedPlanetIds())
            if (stageIdx < 4) {
                assertFalse(outcome.isStoryCompleted)
                assertTrue(outcome.planetIdsToUnlock.isEmpty())
            } else {
                assertTrue(outcome.isStoryCompleted)
                assertEquals(100_000, outcome.bossClearBonus) // Difficulty 2 boss bonus
                assertTrue("First Story clear must unlock Boss Meteo", "meteo" in outcome.planetIdsToUnlock)
                assertTrue("Should unlock >= 2 feature planets + Meteo", outcome.planetIdsToUnlock.size >= 3)
                saveRepo.unlockPlanets(outcome.planetIdsToUnlock)
                saveRepo.markStoryClearedOnce()
            }
        }

        assertTrue(saveRepo.isStoryClearedOnce())
        assertTrue(saveRepo.isPlanetUnlocked("meteo"))
        for (stage in route.stages) {
            assertTrue("Encountered planet ${stage.planet.id} must be unlocked", saveRepo.isPlanetUnlocked(stage.planet.id))
        }
    }

    @Test
    fun endlessControllerUsesSelectedPlanetAndPersistsHighScore() {
        val repo = loadRepository()
        val saveRepo = SaveRepository(InMemoryStore())
        val forte = repo.getById("forte")
        val controller = EndlessController(planet = forte, difficulty = 3, cpuLevel = 2, random = Random(7))
        val engine = controller.createEngine(autoSpawnEnabled = false)
        engine.start(populateInitialBoard = true)

        assertEquals("forte", engine.state.planet.id)
        assertNull(engine.snapshot().stageTargetLaunched)

        engine.scoreState.score = 48_200L
        val summary = controller.summarize(engine)
        assertEquals(48_200L, summary.score)
        assertTrue(saveRepo.recordHighScore(GameMode.ENDLESS, summary.planetId, summary.difficulty, summary.score))
        assertEquals(48_200L, saveRepo.getHighScore(GameMode.ENDLESS, "forte", 3))
        assertEquals(0L, saveRepo.getHighScore(GameMode.ENDLESS, "forte", 2))
    }
}
