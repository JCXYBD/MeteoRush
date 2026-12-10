package com.example.meteorush

import com.example.meteorush.data.PlanetJsonParser
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.InputCommand
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.physics.PhysicsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class EngineM2Test {

    private fun loadRepository(): PlanetRepository {
        val candidates = listOf(
            File("src/main/assets/planets.json"),
            File("app/src/main/assets/planets.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
            ?: error("planets.json not found from cwd=${File(".").absolutePath}")
        return PlanetRepository(PlanetJsonParser.parse(jsonFile.readText(Charsets.UTF_8)))
    }

    private fun addGrounded(engine: GameEngine, col: Int, vararg types: MeteoType) {
        val column = engine.state.groundedColumns[col]
        for (type in types) {
            column.add(
                MeteoBlock(
                    uid = engine.spawner.nextBlockUid(),
                    type = type,
                    col = col,
                    y = column.size.toFloat(),
                    state = BlockState.GROUNDED
                )
            )
        }
    }

    @Test
    fun initialBoardHasZeroPreMatchesAcrossAllEnabledPlanets() {
        val repo = loadRepository()
        for (planet in repo.getEnabledPlanets()) {
            val engine = GameEngine(
                planet = planet,
                config = GameConfig(GameMode.ENDLESS, planet.id, difficulty = 2, cpuLevel = 1),
                random = Random(42 + planet.index),
                autoSpawnEnabled = false
            )
            engine.start(populateInitialBoard = true)
            val matches = engine.matchDetector.detectGroundedMatches(engine.state)
            assertTrue("Planet ${planet.id} had pre-match on start", matches.isEmpty())
            for (col in 0 until planet.gridWidth) {
                val h = engine.state.groundedColumns[col].size
                assertTrue("Column height $h out of 3..4 for ${planet.id}", h in 3..4)
            }
        }
    }

    @Test
    fun dragAllowsIntraColumnSwapAndRejectsFallingOrEmptySpace() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)
        addGrounded(engine, 2, MeteoType.AIR, MeteoType.FIRE, MeteoType.WATER)

        // Add a FALLING block in column 2 at y = 8.0
        val falling = MeteoBlock(
            uid = engine.spawner.nextBlockUid(),
            type = MeteoType.SOIL,
            col = 2,
            y = 8.0f,
            vy = -3.6f,
            state = BlockState.FALLING
        )
        engine.state.fallingBlocks.add(falling)

        // Attempt to drag FALLING block -> rejected
        engine.enqueueCommand(InputCommand.BeginDrag(col = 2, touchYCell = 8.2f))
        engine.tick()
        assertNull(engine.snapshot().draggedBlockUid)

        // Attempt to drag empty space -> rejected
        engine.enqueueCommand(InputCommand.BeginDrag(col = 2, touchYCell = 5.2f))
        engine.tick()
        assertNull(engine.snapshot().draggedBlockUid)

        // Valid drag: swap row 0 (AIR) up to row 2 (clamped even if targetYCell = 9.5)
        val bottomUid = engine.state.groundedColumns[2][0].uid
        engine.enqueueCommand(InputCommand.BeginDrag(col = 2, touchYCell = 0.4f))
        engine.enqueueCommand(InputCommand.MoveDrag(targetYCell = 9.5f))
        engine.enqueueCommand(InputCommand.EndDrag())
        engine.tick()

        val colBlocks = engine.state.groundedColumns[2]
        assertEquals(3, colBlocks.size)
        assertEquals(bottomUid, colBlocks[2].uid)
        assertEquals(MeteoType.FIRE, colBlocks[0].type)
        assertEquals(MeteoType.WATER, colBlocks[1].type)
        assertEquals(MeteoType.AIR, colBlocks[2].type)
        assertEquals(2.0f, colBlocks[2].y, 0.001f)
        assertTrue(colBlocks.all { it.col == 2 })
    }

    @Test
    fun horizontalAndVerticalMatchesPackageUpperBlocksAndCarbonizeMatchedBlocks() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        // Horizontal 3-match at row 1 across cols 1, 2, 3 with payload blocks on row 2
        addGrounded(engine, 1, MeteoType.SOIL, MeteoType.FIRE, MeteoType.WATER)
        addGrounded(engine, 2, MeteoType.AIR, MeteoType.FIRE, MeteoType.ZOO)
        addGrounded(engine, 3, MeteoType.WATER, MeteoType.FIRE, MeteoType.AIR)

        engine.tick()
        assertEquals(1, engine.state.activeStacks.size)
        val stack = engine.state.activeStacks.first()
        // Row 0 remains grounded in cols 1..3
        assertEquals(1, engine.state.groundedColumns[1].size)
        assertEquals(1, engine.state.groundedColumns[2].size)
        assertEquals(1, engine.state.groundedColumns[3].size)
        // 3 matched (now BURNT) + 3 upper payload blocks = 6 blocks lifted
        assertEquals(6, stack.allBlocks().size)
        assertEquals(3, stack.allBlocks().count { it.type == MeteoType.BURNT })
        assertTrue(stack.vy > 0f)

        // Vertical 3-match in col 6 with 1 payload block on top
        addGrounded(engine, 6, MeteoType.AIR, MeteoType.WATER, MeteoType.WATER, MeteoType.WATER, MeteoType.SOIL)
        engine.tick()
        assertEquals(2, engine.state.activeStacks.size)
        val verticalStack = engine.state.activeStacks.last()
        assertEquals(1, engine.state.groundedColumns[6].size)
        assertEquals(4, verticalStack.allBlocks().size)
        assertEquals(3, verticalStack.allBlocks().count { it.type == MeteoType.BURNT })
    }

    @Test
    fun hevendorInstantClearsBlocksOutOfAtmosphereAndEmitsLaunchEvents() {
        val repo = loadRepository()
        val hevendor = repo.getById("hevendor")
        val engine = GameEngine(
            planet = hevendor,
            config = GameConfig(GameMode.ENDLESS, hevendor.id),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)
        addGrounded(engine, 0, MeteoType.FIRE, MeteoType.AIR)
        addGrounded(engine, 1, MeteoType.FIRE, MeteoType.WATER)
        addGrounded(engine, 2, MeteoType.FIRE, MeteoType.SOIL)

        val launchedEvents = mutableListOf<GameEvent.BlockLaunched>()
        // Within 0.5 seconds (30 ticks), all 6 blocks should escape y >= 12.0
        repeat(30) {
            engine.tick()
            launchedEvents.addAll(engine.drainEvents().filterIsInstance<GameEvent.BlockLaunched>())
        }

        assertEquals(6, launchedEvents.size)
        assertEquals(6, engine.scoreState.totalLaunched)
        assertTrue(engine.state.activeStacks.isEmpty())
    }

    @Test
    fun gravitasFirstIgnitionCarbonizesInPlaceWithoutLiftoff() {
        val repo = loadRepository()
        val gravitas = repo.getById("gravitas")
        val engine = GameEngine(
            planet = gravitas,
            config = GameConfig(GameMode.ENDLESS, gravitas.id),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)
        addGrounded(engine, 0, MeteoType.SOIL, MeteoType.AIR)
        addGrounded(engine, 1, MeteoType.SOIL, MeteoType.IRON)
        addGrounded(engine, 2, MeteoType.SOIL, MeteoType.ZAP)

        engine.tick()
        assertTrue("Gravitas 3-block first ignition must not lift off", engine.state.activeStacks.isEmpty())
        assertEquals(MeteoType.BURNT, engine.state.groundedColumns[0][0].type)
        assertEquals(MeteoType.BURNT, engine.state.groundedColumns[1][0].type)
        assertEquals(MeteoType.BURNT, engine.state.groundedColumns[2][0].type)
        assertTrue(engine.drainEvents().any { it is GameEvent.Ignited })
    }

    @Test
    fun mekksRisesExactlySevenCellsAtConstantVelocityThenFalls() {
        val repo = loadRepository()
        val mekks = repo.getById("mekks")
        val engine = GameEngine(
            planet = mekks,
            config = GameConfig(GameMode.ENDLESS, mekks.id),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)
        addGrounded(engine, 0, MeteoType.IRON)
        addGrounded(engine, 1, MeteoType.IRON)
        addGrounded(engine, 2, MeteoType.IRON)

        engine.tick()
        assertEquals(1, engine.state.activeStacks.size)
        val stack = engine.state.activeStacks.first()
        var peakBaseY = stack.baseY
        var switchedToFalling = false

        repeat(120) {
            engine.tick()
            val current = engine.state.activeStacks.firstOrNull() ?: return@repeat
            if (current.baseY > peakBaseY) peakBaseY = current.baseY
            if (!current.isRising) switchedToFalling = true
        }

        assertTrue("Mekks stack should switch to falling after rising 7 cells", switchedToFalling)
        assertEquals(7.0f, peakBaseY, 0.15f)
    }

    @Test
    fun bavoomTimeAccelSlowsStackFallSpeed() {
        val repo = loadRepository()
        val bavoom = repo.getById("bavoom")
        val engine = GameEngine(
            planet = bavoom,
            config = GameConfig(GameMode.ENDLESS, bavoom.id),
            autoSpawnEnabled = false
        )
        val normalFall = engine.physicsEngine.resolveMaxFallSpeed(bavoom, isTimeAccelPressed = false)
        val accelFall = engine.physicsEngine.resolveMaxFallSpeed(bavoom, isTimeAccelPressed = true)
        assertTrue(accelFall < normalFall * 0.5f)
        assertFalse(bavoom.maxFallSpeed <= 0f)
    }
}
