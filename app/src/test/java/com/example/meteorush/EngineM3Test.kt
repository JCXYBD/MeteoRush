package com.example.meteorush

import com.example.meteorush.data.PlanetJsonParser
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.FloatingStack
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.GamePhase
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.ScoreState
import com.example.meteorush.engine.rules.ScoreEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class EngineM3Test {

    private fun loadRepository(): PlanetRepository {
        val candidates = listOf(
            File("src/main/assets/planets.json"),
            File("app/src/main/assets/planets.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
            ?: error("planets.json not found from cwd=${File(".").absolutePath}")
        return PlanetRepository(PlanetJsonParser.parse(jsonFile.readText(Charsets.UTF_8)))
    }

    private fun addGrounded(
        engine: GameEngine,
        col: Int,
        vararg types: MeteoType,
        landedAtSec: Float = -1f
    ) {
        val column = engine.state.groundedColumns[col]
        for (type in types) {
            column.add(
                MeteoBlock(
                    uid = engine.spawner.nextBlockUid(),
                    type = type,
                    col = col,
                    y = column.size.toFloat(),
                    state = BlockState.GROUNDED,
                    landedAtSec = landedAtSec
                )
            )
        }
    }

    private fun createStack(
        engine: GameEngine,
        baseY: Float,
        vy: Float,
        ignitionCount: Int,
        columnsSpec: Map<Int, List<MeteoType>>
    ): FloatingStack {
        val stackId = engine.ignitionResolver.nextStackId()
        val cols = mutableMapOf<Int, MutableList<MeteoBlock>>()
        for ((col, types) in columnsSpec) {
            val list = mutableListOf<MeteoBlock>()
            types.forEachIndexed { idx, type ->
                list.add(
                    MeteoBlock(
                        uid = engine.spawner.nextBlockUid(),
                        type = type,
                        col = col,
                        y = baseY + idx.toFloat(),
                        state = BlockState.IN_STACK,
                        stackId = stackId
                    )
                )
            }
            cols[col] = list
        }
        val stack = FloatingStack(
            stackId = stackId,
            baseY = baseY,
            vy = vy,
            ignitionCount = ignitionCount,
            isRising = vy > 0f,
            columns = cols
        )
        engine.state.activeStacks.add(stack)
        return stack
    }

    @Test
    fun secondaryIgnitionNearBurntBaseBoostsWholeStackAndIncrementsChain() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id),
            random = Random(1),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        // Stack at y=3.0 falling slowly: row 0 = BURNT, row 1 = FIRE (3-match), row 2 = WATER
        val stack = createStack(
            engine = engine,
            baseY = 3.0f,
            vy = -1.0f,
            ignitionCount = 1,
            columnsSpec = mapOf(
                1 to listOf(MeteoType.BURNT, MeteoType.FIRE, MeteoType.WATER),
                2 to listOf(MeteoType.BURNT, MeteoType.FIRE, MeteoType.SOIL),
                3 to listOf(MeteoType.BURNT, MeteoType.FIRE, MeteoType.AIR)
            )
        )

        engine.tick()
        val ignited = engine.drainEvents().filterIsInstance<GameEvent.Ignited>()
        assertEquals(1, ignited.size)
        assertFalse("Match adjacent to BURNT base should boost whole stack, not split", ignited[0].isSplit)
        assertEquals(2, ignited[0].chain)
        assertEquals(600, ignited[0].points) // 3 * 100 * 2
        assertEquals(1, engine.state.activeStacks.size)
        assertEquals(2, stack.ignitionCount)
        assertTrue(stack.vy > 0f)
        assertTrue(stack.isRising)
    }

    @Test
    fun secondaryIgnitionHighAboveBurntBaseSplitsStackIntoTwo() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id),
            random = Random(2),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        // Row 0 = BURNT, Row 1 = SOIL, Row 2 = WATER, Row 3 = FIRE (distance 3 >= 2 from BURNT -> split)
        createStack(
            engine = engine,
            baseY = 2.0f,
            vy = -0.5f,
            ignitionCount = 1,
            columnsSpec = mapOf(
                1 to listOf(MeteoType.BURNT, MeteoType.SOIL, MeteoType.WATER, MeteoType.FIRE, MeteoType.AIR),
                2 to listOf(MeteoType.BURNT, MeteoType.AIR, MeteoType.SOIL, MeteoType.FIRE, MeteoType.WATER),
                3 to listOf(MeteoType.BURNT, MeteoType.WATER, MeteoType.AIR, MeteoType.FIRE, MeteoType.SOIL)
            )
        )

        engine.tick()
        val ignited = engine.drainEvents().filterIsInstance<GameEvent.Ignited>()
        assertEquals(1, ignited.size)
        assertTrue("Match >= 2 cells above BURNT base must split stack", ignited[0].isSplit)
        assertEquals(2, engine.state.activeStacks.size)

        val lower = engine.state.activeStacks[0]
        val upper = engine.state.activeStacks[1]
        assertEquals(9, lower.allBlocks().size) // 3 cols * 3 remaining lower rows
        assertEquals(6, upper.allBlocks().size) // 3 cols * 2 upper rows (FIRE->BURNT + payload)
        assertEquals(2, upper.ignitionCount)
        assertTrue(upper.vy > 0f)
    }

    @Test
    fun gravitasLandingBufferSecondaryIgnitionLaunchesWholeStack() {
        val repo = loadRepository()
        val gravitas = repo.getById("gravitas")
        val engine = GameEngine(
            planet = gravitas,
            config = GameConfig(GameMode.ENDLESS, gravitas.id),
            random = Random(3),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        // First ignition on row 1 (above SOIL/AIR/ZAP on row 0) -> carbonizes in place
        addGrounded(engine, 0, MeteoType.IRON, MeteoType.SOIL, MeteoType.AIR)
        addGrounded(engine, 1, MeteoType.IRON, MeteoType.SOIL, MeteoType.ZAP)
        addGrounded(engine, 2, MeteoType.ZOO, MeteoType.SOIL, MeteoType.AIR)

        engine.tick()
        assertTrue(engine.state.activeStacks.isEmpty())
        assertEquals(MeteoType.BURNT, engine.state.groundedColumns[0][1].type)

        // Now complete horizontal 3-match of IRON on row 0 directly beneath the BURNT row
        engine.state.groundedColumns[2][0].type = MeteoType.IRON
        engine.drainEvents()
        engine.tick()

        assertEquals(1, engine.state.activeStacks.size)
        val stack = engine.state.activeStacks.first()
        assertEquals(2, stack.ignitionCount)
        assertTrue("Gravitas secondary ignition must launch rapidly", stack.vy >= 7.0f)
        assertEquals(9, stack.allBlocks().size)
    }

    @Test
    fun airDockMergesCollidingStacksAndAwards400Points() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id),
            random = Random(4),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        // Upper stack hovering at y = 4.0 across cols 2, 3, 4
        createStack(
            engine = engine,
            baseY = 4.0f,
            vy = -0.5f,
            ignitionCount = 2,
            columnsSpec = mapOf(
                2 to listOf(MeteoType.BURNT, MeteoType.AIR),
                3 to listOf(MeteoType.BURNT, MeteoType.WATER),
                4 to listOf(MeteoType.BURNT, MeteoType.SOIL)
            )
        )
        // Lower rising stack at y = 2.95 across cols 0, 1, 2 (top of col 2 is 3.95 -> hits 4.0)
        createStack(
            engine = engine,
            baseY = 2.95f,
            vy = 6.0f,
            ignitionCount = 1,
            columnsSpec = mapOf(
                0 to listOf(MeteoType.BURNT),
                1 to listOf(MeteoType.BURNT),
                2 to listOf(MeteoType.BURNT)
            )
        )

        engine.tick()
        val airDocks = engine.drainEvents().filterIsInstance<GameEvent.AirDocked>()
        assertEquals(1, airDocks.size)
        assertEquals(400, airDocks[0].points)
        assertEquals(1, engine.state.activeStacks.size)
        val merged = engine.state.activeStacks.first()
        assertEquals(setOf(0, 1, 2, 3, 4), merged.columns.keys)
        assertEquals(9, merged.allBlocks().size)
        assertEquals(2, merged.ignitionCount)
        assertEquals(400L, engine.scoreState.score)
    }

    @Test
    fun stepJumpTriggersWhenLandedColumnMatchesAdjacentGroundedColumns() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id),
            random = Random(5),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)
        engine.state.elapsedSec = 10.0f

        // Cols 1 & 2 have been resting on ground (landedAtSec = -1f); col 0 just landed at elapsedSec = 10.0f
        addGrounded(engine, 0, MeteoType.FIRE, landedAtSec = 10.0f)
        addGrounded(engine, 1, MeteoType.FIRE, landedAtSec = -1f)
        addGrounded(engine, 2, MeteoType.FIRE, landedAtSec = -1f)

        engine.tick()
        val ignited = engine.drainEvents().filterIsInstance<GameEvent.Ignited>()
        assertEquals(1, ignited.size)
        assertTrue("Should flag Step Jump", ignited[0].isStepJump)
        assertEquals(2, ignited[0].chain)
        assertEquals(1, engine.scoreState.stepJumps)
    }

    @Test
    fun burntReversionOnlyTicksWhenGroundedAndNeverInAir() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id),
            random = Random(6),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        // One grounded BURNT block with 0.5s timer
        val groundedBurnt = MeteoBlock(
            uid = engine.spawner.nextBlockUid(),
            type = MeteoType.BURNT,
            col = 0,
            y = 0f,
            state = BlockState.GROUNDED,
            revertTimer = 0.5f,
            revertDuration = 0.5f
        )
        engine.state.groundedColumns[0].add(groundedBurnt)

        // One airborne BURNT block in a slow-rising stack with 0.2s timer
        val stack = createStack(
            engine = engine,
            baseY = 4.0f,
            vy = 2.0f,
            ignitionCount = 1,
            columnsSpec = mapOf(5 to listOf(MeteoType.BURNT))
        )
        val airborneBurnt = stack.columns[5]!![0]
        airborneBurnt.revertTimer = 0.2f
        airborneBurnt.revertDuration = 0.2f

        // Advance 0.6s (36 ticks)
        repeat(36) { engine.tick() }

        assertTrue("Grounded BURNT block must revert to an element", groundedBurnt.type.isElement)
        assertEquals("Airborne BURNT block must stay BURNT while in stack", MeteoType.BURNT, airborneBurnt.type)
    }

    @Test
    fun scoreEngineEnforcesChainCapTierBonuses360BonusAndScoreCap() {
        val engine = ScoreEngine()
        val state = ScoreState()

        // Chain 12 caps multiplier at 10x -> 4 * 100 * 10 = 4000
        val pts = engine.awardIgnition(state, matchedCount = 4, chainCount = 12)
        assertEquals(4_000, pts)
        assertEquals(12, state.currentChain)

        // Launch 361 normal blocks in one wave:
        // 1..50: 50 * (20 + 10) = 1500
        // 51..120: 70 * (20 + 20) = 2800
        // 121..361: 241 * (20 + 30) = 12050
        // 361st block triggers +5000 bonus
        var bonusCount = 0
        repeat(361) {
            val res = engine.awardBlockLaunch(state, MeteoType.FIRE)
            if (res.awarded360Bonus) bonusCount++
        }
        assertEquals(1, bonusCount)
        assertEquals(4_000L + 1_500L + 2_800L + 12_050L + 5_000L, state.score)

        // Screen clear on 9-col planet = 9,000
        assertEquals(9_000, engine.awardScreenClear(state, gridWidth = 9))

        // Cap test: push past 9,999,995
        repeat(25) { engine.awardStoryBossClear(state, difficulty = 5) }
        assertEquals(ScoreState.IN_GAME_SCORE_CAP, state.displayScore)
        assertEquals(ScoreState.RESULT_SCORE_CAP, state.resultDisplayScore)
    }

    @Test
    fun novaJudgeRecoversOnClearAndTriggersNovaWhenGraceExpires() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id, difficulty = 5, cpuLevel = 1),
            random = Random(7),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        // Fill column 0 to 12 alternating blocks (no 3-match)
        val pattern = listOf(MeteoType.AIR, MeteoType.FIRE, MeteoType.WATER, MeteoType.SOIL)
        repeat(12) { idx ->
            addGrounded(engine, 0, pattern[idx % pattern.size])
        }

        // Advance 0.5s (30 ticks) -> in danger, not yet Nova (Lv5 grace = 1.5s)
        repeat(30) { engine.tick() }
        assertTrue(engine.state.columnDangers[0].inDanger)
        assertEquals(GamePhase.PLAYING, engine.state.phase)

        // Remove top block -> should emit DangerRecovered
        engine.state.groundedColumns[0].removeAt(11)
        engine.drainEvents()
        engine.tick()
        assertFalse(engine.state.columnDangers[0].inDanger)
        assertTrue(engine.drainEvents().any { it is GameEvent.DangerRecovered })

        // Refill to 12 and let grace expire (> 1.6s = 100 ticks)
        addGrounded(engine, 0, MeteoType.ZOO)
        val novaEvents = mutableListOf<GameEvent.PlanetNova>()
        repeat(100) {
            engine.tick()
            novaEvents.addAll(engine.drainEvents().filterIsInstance<GameEvent.PlanetNova>())
        }
        assertEquals(GamePhase.NOVA_OVER, engine.state.phase)
        assertEquals(1, novaEvents.size)
        assertEquals(0, novaEvents[0].col)
    }
}
