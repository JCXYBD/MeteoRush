package com.example.meteorush

import com.example.meteorush.data.PlanetJsonParser
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PlanetConfig
import com.example.meteorush.engine.physics.PhysicsEngine
import com.example.meteorush.engine.rules.BlockSpawner
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

class PhysicsSimulationTest {

    private fun loadRepository(): PlanetRepository {
        val candidates = listOf(
            File("src/main/assets/planets.json"),
            File("app/src/main/assets/planets.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
            ?: error("planets.json not found from cwd=${File(".").absolutePath}")
        return PlanetRepository(PlanetJsonParser.parse(jsonFile.readText(Charsets.UTF_8)))
    }

    private data class SimResult(
        val v0: Float,
        val peakBaseY: Float,
        val peakTopY: Float,
        val airTimeSec: Float,
        val escapedCount: Int,
        val totalBlocks: Int
    )

    private fun simulateIgnition(
        planet: PlanetConfig,
        isHorizontal: Boolean,
        payloadRows: Int,
        chain: Int
    ): SimResult {
        val engine = GameEngine(
            planet = planet,
            config = GameConfig(GameMode.ENDLESS, planet.id, difficulty = 2, cpuLevel = 1),
            random = Random(42),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        val totalBlocks: Int
        val burntBlocks: Int
        val matchedCount = 3

        if (isHorizontal) {
            // 3 cols x (1 matched + payloadRows)
            totalBlocks = 3 * (1 + payloadRows)
            burntBlocks = 3
        } else {
            // 1 col x (3 matched + payloadRows)
            totalBlocks = 3 + payloadRows
            burntBlocks = 3
        }

        val effectiveMode = engine.ignitionResolver.resolveEffectivePhysicsMode(planet, 0f)
        val effectiveMass = (totalBlocks - burntBlocks) * 1.0f + burntBlocks * planet.burntWeightRatio
        val v0 = engine.ignitionResolver.computeThrustVelocity(
            planet = planet,
            effectiveMode = effectiveMode,
            ignitionCount = chain,
            matchedCount = matchedCount,
            isHorizontal = isHorizontal,
            isVertical = !isHorizontal,
            minRow = if (chain == 1) 0 else 1,
            totalStackBlockCount = totalBlocks,
            effectiveMass = effectiveMass
        )

        if (v0 <= 0.0001f) {
            return SimResult(0f, 0f, if (isHorizontal) (1 + payloadRows).toFloat() else (3 + payloadRows).toFloat(), 0f, 0, totalBlocks)
        }

        val stackId = engine.ignitionResolver.nextStackId()
        val cols = mutableMapOf<Int, MutableList<MeteoBlock>>()
        val payloadPalette = listOf(MeteoType.AIR, MeteoType.WATER, MeteoType.SOIL, MeteoType.FIRE)
        if (isHorizontal) {
            for (c in 0..2) {
                val list = mutableListOf<MeteoBlock>()
                for (r in 0..payloadRows) {
                    list.add(
                        MeteoBlock(
                            uid = engine.spawner.nextBlockUid(),
                            type = if (r == 0) MeteoType.BURNT else payloadPalette[(c + r * 2) % payloadPalette.size],
                            col = c,
                            y = r.toFloat(),
                            state = BlockState.IN_STACK,
                            stackId = stackId
                        )
                    )
                }
                cols[c] = list
            }
        } else {
            val list = mutableListOf<MeteoBlock>()
            for (r in 0 until (3 + payloadRows)) {
                list.add(
                    MeteoBlock(
                        uid = engine.spawner.nextBlockUid(),
                        type = if (r < 3) MeteoType.BURNT else payloadPalette[r % payloadPalette.size],
                        col = 0,
                        y = r.toFloat(),
                        state = BlockState.IN_STACK,
                        stackId = stackId
                    )
                )
            }
            cols[0] = list
        }

        val stack = com.example.meteorush.engine.model.FloatingStack(
            stackId = stackId,
            baseY = 0f,
            vy = v0,
            ignitionCount = chain,
            thrustTimer = if (effectiveMode == com.example.meteorush.engine.model.PhysicsMode.FIXED_DURATION_RISE) planet.fixedRiseSeconds else 0f,
            risenDistance = 0f,
            isRising = true,
            columns = cols
        )
        engine.state.activeStacks.add(stack)

        var peakBaseY = 0f
        var peakTopY = 0f
        var ticks = 0
        val maxTicks = 600

        while (ticks < maxTicks && engine.state.activeStacks.isNotEmpty()) {
            engine.tick(PhysicsEngine.FIXED_DT)
            ticks++
            val st = engine.state.activeStacks.firstOrNull()
            if (st != null) {
                if (st.baseY > peakBaseY) peakBaseY = st.baseY
                val topY = st.allBlocks().maxOfOrNull { it.y + 1f } ?: 0f
                if (topY > peakTopY) peakTopY = topY
            } else if (engine.scoreState.totalLaunched == totalBlocks) {
                peakBaseY = maxOf(peakBaseY, 12.0f)
                peakTopY = maxOf(peakTopY, 12.0f)
            }
        }

        return SimResult(
            v0 = v0,
            peakBaseY = peakBaseY,
            peakTopY = peakTopY,
            airTimeSec = ticks * PhysicsEngine.FIXED_DT,
            escapedCount = engine.scoreState.totalLaunched,
            totalBlocks = totalBlocks
        )
    }

    @Test
    fun printPhysicsSimulationReport() {
        val repo = loadRepository()
        val enabled = repo.getEnabledPlanets()
        val normalFallLv2 = BlockSpawner.curveFor(2).initialFallSpeed
        println("=== PHYSICS SIMULATION REPORT (15 ENABLED PLANETS, NormalFall Lv2=${normalFallLv2} cells/s) ===")
        println(String.format("%-11s %-19s %5s %5s | %-18s | %-18s | %-18s | %-18s", "ID", "Mode", "g", "fSpd", "H1(6b) v0/pk/air", "H1(12b) v0/pk/esc", "V1(4b) v0/pk/esc", "H2(6b) v0/pk/esc"))
        println("-".repeat(134))
        for (p in enabled) {
            val probeEngine = GameEngine(p, GameConfig(GameMode.ENDLESS, p.id), Random(42), autoSpawnEnabled = false)
            val fallSpd = probeEngine.physicsEngine.resolveMaxFallSpeed(p, isTimeAccelPressed = false)
            val h1_6 = simulateIgnition(p, isHorizontal = true, payloadRows = 1, chain = 1)
            val h1_12 = simulateIgnition(p, isHorizontal = true, payloadRows = 3, chain = 1)
            val v1_4 = simulateIgnition(p, isHorizontal = false, payloadRows = 1, chain = 1)
            val h2_6 = simulateIgnition(p, isHorizontal = true, payloadRows = 1, chain = 2)
            fun fmtAir(r: SimResult) = String.format("%4.1f/%4.1f(%3.1fs)", r.v0, r.peakBaseY, r.airTimeSec)
            fun fmt(r: SimResult) = String.format("%4.1f/%4.1f(%d/%d)", r.v0, r.peakBaseY, r.escapedCount, r.totalBlocks)
            println(String.format(
                "%-11s %-19s %5.1f %5.2f | %-18s | %-18s | %-18s | %-18s",
                p.id, p.physicsMode.name, p.gravity, fallSpd,
                fmtAir(h1_6), fmt(h1_12), fmt(v1_4), fmt(h2_6)
            ))

            // 验证浮空下降速度显著慢于 Lv2 正常下落方块（3.6 格/秒）
            assertTrue("${p.id} stack fall speed $fallSpd must be much slower than normal fall $normalFallLv2", fallSpd < normalFallLv2 * 0.55f)
        }

        // 验证标准重力星在升力<重力但处于保底范围内时，保底上升 6 格；超重堆叠则不触发保底
        val geolyte = repo.getById("geolyte")
        val geoH1 = simulateIgnition(geolyte, isHorizontal = true, payloadRows = 1, chain = 1)
        val geoH1Heavy = simulateIgnition(geolyte, isHorizontal = true, payloadRows = 3, chain = 1)
        val geoV1 = simulateIgnition(geolyte, isHorizontal = false, payloadRows = 1, chain = 1)
        assertTrue("Geolyte H1 peak ${geoH1.peakBaseY} must reach guaranteed 6.0 cells", geoH1.peakBaseY >= 5.95f)
        assertTrue("Geolyte V1 peak ${geoV1.peakBaseY} must reach guaranteed 6.0 cells", geoV1.peakBaseY >= 5.95f)
        assertTrue("Geolyte H1 peak ${geoH1.peakBaseY} must stay within first-ignition cap", geoH1.peakBaseY <= 6.5f)
        assertTrue("Geolyte heavy H1(12b) peak ${geoH1Heavy.peakBaseY} should stay below guaranteed floor", geoH1Heavy.peakBaseY < 3.0f)

        // 验证特殊星球体验差异仍保留
        val layazeroV1 = simulateIgnition(repo.getById("layazero"), isHorizontal = false, payloadRows = 1, chain = 1)
        val forteV1 = simulateIgnition(repo.getById("forte"), isHorizontal = false, payloadRows = 1, chain = 1)
        val bavoomH1 = simulateIgnition(repo.getById("bavoom"), isHorizontal = true, payloadRows = 1, chain = 1)
        assertTrue("Layazero V1 must escape", layazeroV1.escapedCount == layazeroV1.totalBlocks)
        assertTrue("Forte V1 must escape", forteV1.escapedCount == forteV1.totalBlocks)
        assertTrue("Bavoom high-gravity H1 should stay low (< 2.0)", bavoomH1.peakBaseY < 2.0f)
    }

    @Test
    fun stackGravityCurveIsSmoothAcrossApexAndDescent() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id, difficulty = 2, cpuLevel = 1),
            random = Random(42),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        val stackId = engine.ignitionResolver.nextStackId()
        val payloadTypes = listOf(MeteoType.AIR, MeteoType.WATER, MeteoType.SOIL)
        val cols = mutableMapOf<Int, MutableList<MeteoBlock>>()
        for (c in 0..2) {
            cols[c] = mutableListOf(
                MeteoBlock(
                    uid = engine.spawner.nextBlockUid(),
                    type = MeteoType.BURNT,
                    col = c,
                    y = 0f,
                    state = BlockState.IN_STACK,
                    stackId = stackId
                ),
                MeteoBlock(
                    uid = engine.spawner.nextBlockUid(),
                    type = payloadTypes[c],
                    col = c,
                    y = 1f,
                    state = BlockState.IN_STACK,
                    stackId = stackId
                )
            )
        }
        val stack = com.example.meteorush.engine.model.FloatingStack(
            stackId = stackId,
            baseY = 0f,
            vy = 6.0f,
            ignitionCount = 1,
            thrustTimer = 0f,
            risenDistance = 0f,
            isRising = true,
            columns = cols
        )
        engine.state.activeStacks.add(stack)

        val velocities = mutableListOf<Float>()
        val maxFall = engine.physicsEngine.resolveMaxFallSpeed(geolyte, isTimeAccelPressed = false)
        var maxStepDeltaV = 0f
        var prevVy = stack.vy

        repeat(180) {
            if (engine.state.activeStacks.isEmpty()) return@repeat
            engine.tick(PhysicsEngine.FIXED_DT)
            val st = engine.state.activeStacks.firstOrNull() ?: return@repeat
            velocities.add(st.vy)
            val dv = abs(st.vy - prevVy)
            if (dv > maxStepDeltaV) maxStepDeltaV = dv
            prevVy = st.vy
            assertTrue("vy ${st.vy} must not exceed terminal fall speed -$maxFall", st.vy >= -maxFall - 0.001f)
        }

        // 每帧速度变化应受重力连续约束，无突变折角
        val maxAllowedDv = geolyte.gravity * PhysicsEngine.FIXED_DT * 1.05f
        assertTrue("max |dv|=$maxStepDeltaV exceeded smooth gravity bound $maxAllowedDv", maxStepDeltaV <= maxAllowedDv)

        // 验证过顶点后下落平滑加速且不瞬间打满终端速度
        val firstDescentIdx = velocities.indexOfFirst { it < 0f }
        assertTrue("stack should transition from rising to descending", firstDescentIdx > 5)
        val firstDescentSpeed = -velocities[firstDescentIdx]
        val laterDescentSpeed = -velocities[(firstDescentIdx + 25).coerceAtMost(velocities.lastIndex)]
        assertTrue("initial descent speed $firstDescentSpeed should start gently (< 30% maxFall)", firstDescentSpeed < maxFall * 0.30f)
        assertTrue("later descent speed $laterDescentSpeed should smoothly accelerate beyond $firstDescentSpeed", laterDescentSpeed > firstDescentSpeed * 2.0f)
    }

    @Test
    fun fallingBlockAcceleratesSmoothlyUnderGravity() {
        val repo = loadRepository()
        val geolyte = repo.getById("geolyte")
        val engine = GameEngine(
            planet = geolyte,
            config = GameConfig(GameMode.ENDLESS, geolyte.id, difficulty = 2, cpuLevel = 1),
            random = Random(42),
            autoSpawnEnabled = false
        )
        engine.start(populateInitialBoard = false)

        val targetSpeed = BlockSpawner.curveFor(2).initialFallSpeed
        val block = MeteoBlock(
            uid = engine.spawner.nextBlockUid(),
            type = MeteoType.FIRE,
            col = 0,
            y = 11.0f,
            vy = -targetSpeed * BlockSpawner.INITIAL_FALL_SPEED_RATIO,
            state = BlockState.FALLING
        )
        engine.state.fallingBlocks.add(block)

        val initialSpeed = -block.vy
        val speeds = mutableListOf(initialSpeed)
        repeat(45) {
            if (engine.state.fallingBlocks.isEmpty()) return@repeat
            engine.tick(PhysicsEngine.FIXED_DT)
            val b = engine.state.fallingBlocks.firstOrNull() ?: return@repeat
            val spd = -b.vy
            val currentTarget = engine.spawner.currentFallSpeed(2, engine.state.elapsedSec)
            speeds.add(spd)
            assertTrue("falling speed $spd should not exceed target $currentTarget", spd <= currentTarget + 0.001f)
        }

        assertTrue("falling block should start slower than terminal speed", initialSpeed < targetSpeed * 0.5f)
        assertTrue("falling block should accelerate smoothly towards terminal speed", speeds.last() > initialSpeed * 2.0f)
        // 验证速度单调非递减（在匀速/无减速按键下）
        for (i in 1 until speeds.size) {
            assertTrue("speed should monotonically increase: ${speeds[i - 1]} -> ${speeds[i]}", speeds[i] >= speeds[i - 1] - 0.0001f)
        }
    }
}
