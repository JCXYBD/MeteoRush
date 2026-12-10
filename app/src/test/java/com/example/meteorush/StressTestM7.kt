package com.example.meteorush

import com.example.meteorush.data.PlanetJsonParser
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.GamePhase
import com.example.meteorush.engine.model.InputCommand
import com.example.meteorush.engine.model.ScoreState
import com.example.meteorush.engine.physics.PhysicsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

class StressTestM7 {

    private fun loadRepository(): PlanetRepository {
        val candidates = listOf(
            File("src/main/assets/planets.json"),
            File("app/src/main/assets/planets.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
            ?: error("planets.json not found from cwd=${File(".").absolutePath}")
        return PlanetRepository(PlanetJsonParser.parse(jsonFile.readText(Charsets.UTF_8)))
    }

    /**
     * Simulates 300 seconds (18,000 ticks @ 60Hz) of high-frequency randomized gameplay
     * under DIFFICULTY 5 + CPU LEVEL 5 garbage bombardment for every one of the 15 enabled planets.
     */
    @Test
    fun all15EnabledPlanetsSurvive300SecondsHighFrequencyStressWithoutCorruption() {
        val repo = loadRepository()
        val enabled = repo.getEnabledPlanets()
        assertEquals(15, enabled.size)

        val totalTicksPerPlanet = 300 * 60 // 300 seconds at 60Hz

        for (planet in enabled) {
            val rng = Random(7000 + planet.index)
            var engine = GameEngine(
                planet = planet,
                config = GameConfig(
                    mode = GameMode.ENDLESS,
                    homePlanetId = planet.id,
                    difficulty = 5,
                    cpuLevel = 5
                ),
                random = Random(8000 + planet.index),
                autoSpawnEnabled = true
            )
            engine.start(populateInitialBoard = true)

            var totalIgnitions = 0
            var totalLaunches = 0
            var novaRestarts = 0
            var dragging = false

            for (tick in 0 until totalTicksPerPlanet) {
                if (engine.state.phase == GamePhase.NOVA_OVER) {
                    novaRestarts++
                    dragging = false
                    engine = GameEngine(
                        planet = planet,
                        config = GameConfig(
                            mode = GameMode.ENDLESS,
                            homePlanetId = planet.id,
                            difficulty = 5,
                            cpuLevel = 5
                        ),
                        random = Random(9000 + planet.index * 100 + novaRestarts),
                        autoSpawnEnabled = true
                    )
                    engine.start(populateInitialBoard = true)
                }

                // High-frequency simulated player drags & time accelerator toggles
                if (tick % 6 == 0) {
                    if (!dragging) {
                        val col = rng.nextInt(planet.gridWidth)
                        val yCell = rng.nextFloat() * 10f
                        engine.enqueueCommand(InputCommand.BeginDrag(col = col, touchYCell = yCell))
                        dragging = true
                    } else {
                        val targetY = rng.nextFloat() * 11f
                        engine.enqueueCommand(InputCommand.MoveDrag(targetYCell = targetY))
                        if (rng.nextInt(3) == 0) {
                            engine.enqueueCommand(InputCommand.EndDrag(upwardVelocityCellsPerSec = rng.nextFloat() * 15f))
                            dragging = false
                        }
                    }
                }
                if (tick % 45 == 0) {
                    engine.enqueueCommand(InputCommand.SetTimeAccel(rng.nextBoolean()))
                }

                engine.tick(PhysicsEngine.FIXED_DT)
                val events = engine.drainEvents()
                for (e in events) {
                    when (e) {
                        is com.example.meteorush.engine.model.GameEvent.Ignited -> totalIgnitions++
                        is com.example.meteorush.engine.model.GameEvent.BlockLaunched -> totalLaunches++
                        else -> Unit
                    }
                }

                // Validate structural & physics invariants every 30 ticks (0.5s)
                if (tick % 30 == 0) {
                    assertBoardInvariants(planet.id, engine)
                    val snap = engine.snapshot()
                    assertEquals(planet.id, snap.planet.id)
                    assertTrue(snap.score in 0L..ScoreState.IN_GAME_SCORE_CAP)
                }
            }

            assertBoardInvariants(planet.id, engine)
            assertTrue(
                "Planet ${planet.id} should remain active across 300s stress (ignitions=$totalIgnitions, launches=$totalLaunches, restarts=$novaRestarts)",
                totalIgnitions > 0 || novaRestarts > 0
            )
        }
    }

    @Test
    fun concurrentUiInputAndEngineLoopProduceZeroConcurrentModificationExceptions() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id, difficulty = 4, cpuLevel = 4),
            random = Random(1234),
            autoSpawnEnabled = true
        )
        engine.start(populateInitialBoard = true)

        val running = AtomicBoolean(true)
        val threadError = AtomicReference<Throwable?>(null)

        val uiTouchThread = Thread {
            val rng = Random(5678)
            try {
                while (running.get()) {
                    val col = rng.nextInt(geolyte.gridWidth)
                    engine.enqueueCommand(InputCommand.BeginDrag(col, rng.nextFloat() * 8f))
                    engine.enqueueCommand(InputCommand.MoveDrag(rng.nextFloat() * 10f))
                    engine.enqueueCommand(InputCommand.EndDrag(rng.nextFloat() * 12f))
                    engine.enqueueCommand(InputCommand.SetTimeAccel(rng.nextBoolean()))
                }
            } catch (t: Throwable) {
                threadError.set(t)
            }
        }

        uiTouchThread.start()
        try {
            repeat(1800) { // 30 seconds of engine ticks while touch thread spams commands
                if (engine.state.phase == GamePhase.NOVA_OVER) {
                    engine.start(populateInitialBoard = true)
                }
                engine.tick(PhysicsEngine.FIXED_DT)
                engine.drainEvents()
                engine.snapshot()
            }
        } finally {
            running.set(false)
            uiTouchThread.join(2000L)
        }

        val err = threadError.get()
        assertTrue("Unexpected thread exception: $err", err == null)
        assertBoardInvariants(geolyte.id, engine)
    }

    private fun assertBoardInvariants(planetId: String, engine: GameEngine) {
        val state = engine.state
        val width = state.planet.gridWidth
        val seenUids = HashSet<Long>()

        // 1. Grounded columns: valid col, contiguous integer y, GROUNDED state, unique uid
        for (col in 0 until width) {
            val colBlocks = state.groundedColumns[col]
            colBlocks.forEachIndexed { row, block ->
                assertTrue("[$planetId] Duplicate uid ${block.uid}", seenUids.add(block.uid))
                assertEquals("[$planetId] Grounded col mismatch", col, block.col)
                assertEquals("[$planetId] Grounded state mismatch", BlockState.GROUNDED, block.state)
                assertEquals("[$planetId] Grounded y not snapped", row.toFloat(), block.y, 0.001f)
                assertFalse("[$planetId] Grounded y is NaN/Inf", block.y.isNaN() || block.y.isInfinite())
                assertEquals("[$planetId] Grounded block must not hold stackId", null, block.stackId)
            }
        }

        // 2. Falling blocks
        for (block in state.fallingBlocks) {
            assertTrue("[$planetId] Duplicate uid ${block.uid}", seenUids.add(block.uid))
            assertTrue("[$planetId] Falling col out of bounds: ${block.col}", block.col in 0 until width)
            assertEquals("[$planetId] Falling state mismatch", BlockState.FALLING, block.state)
            assertFalse("[$planetId] Falling y is NaN/Inf", block.y.isNaN() || block.y.isInfinite())
            assertFalse("[$planetId] Falling vy is NaN/Inf", block.vy.isNaN() || block.vy.isInfinite())
        }

        // 3. Active FloatingStacks: valid coordinates, non-overlapping blocks per column
        for (stack in state.activeStacks) {
            assertFalse("[$planetId] Stack baseY is NaN/Inf", stack.baseY.isNaN() || stack.baseY.isInfinite())
            assertFalse("[$planetId] Stack vy is NaN/Inf", stack.vy.isNaN() || stack.vy.isInfinite())
            assertFalse("[$planetId] Empty stack left in activeStacks", stack.isEmpty())
            for ((col, colBlocks) in stack.columns) {
                assertTrue("[$planetId] Stack col out of bounds: $col", col in 0 until width)
                var prevY = Float.NEGATIVE_INFINITY
                for (block in colBlocks) {
                    assertTrue("[$planetId] Duplicate uid ${block.uid}", seenUids.add(block.uid))
                    assertEquals("[$planetId] Stack block col mismatch", col, block.col)
                    assertEquals("[$planetId] Stack block state mismatch", BlockState.IN_STACK, block.state)
                    assertEquals("[$planetId] StackId mismatch", stack.stackId, block.stackId)
                    assertFalse("[$planetId] Stack block y is NaN/Inf", block.y.isNaN() || block.y.isInfinite())
                    if (prevY > Float.NEGATIVE_INFINITY) {
                        assertTrue(
                            "[$planetId] Overlapping blocks in stack ${stack.stackId} col $col: prevY=$prevY, y=${block.y}",
                            block.y >= prevY + 0.9f
                        )
                    }
                    prevY = block.y
                }
            }
        }

        // 4. Score bounds
        assertTrue(
            "[$planetId] Score out of bounds: ${engine.scoreState.score}",
            engine.scoreState.score in 0L..ScoreState.IN_GAME_SCORE_CAP
        )
    }
}
