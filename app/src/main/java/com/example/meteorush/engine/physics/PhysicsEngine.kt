package com.example.meteorush.engine.physics

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.FloatingStack
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PhysicsMode
import com.example.meteorush.engine.model.PlanetConfig
import com.example.meteorush.engine.model.TimeAccelBehavior
import com.example.meteorush.engine.rules.BlockSpawner
import kotlin.math.abs
import kotlin.math.exp

class PhysicsEngine(
    private val spawner: BlockSpawner,
    private val ignitionResolver: IgnitionResolver
) {
    /**
     * 计算浮空块体的基准下降速度（基准量 + 随星球特性与重力数据上下浮动），
     * 显著慢于正常下落方块（Lv2 正常下落 3.6 格/秒），为玩家留出空中二次点火窗口。
     */
    fun resolveBaseStackFallSpeed(planet: PlanetConfig): Float {
        val ratingDelta = (planet.maxFallSpeed - BASE_FALL_RATING) / BASE_FALL_RATING
        val gravityDelta = if (planet.gravity > 0f) {
            (planet.gravity - BASE_GRAVITY) / BASE_GRAVITY
        } else {
            // 等速直线星（gravity == 0）按自身下落特性评分浮动
            ratingDelta
        }
        val fluctuation = 0.5f * ratingDelta + 0.5f * gravityDelta
        return (BASE_STACK_FALL_SPEED + fluctuation * STACK_FALL_FLUCTUATION_RANGE)
            .coerceIn(MIN_STACK_FALL_SPEED, MAX_STACK_FALL_SPEED)
    }

    fun resolveMaxFallSpeed(planet: PlanetConfig, isTimeAccelPressed: Boolean, difficulty: Int = 2): Float {
        val difficultyScale = if (difficulty <= 1) LV1_STACK_FALL_MULT else 1.0f
        val baseFallSpeed = resolveBaseStackFallSpeed(planet) * difficultyScale
        return when (planet.timeAccelBehavior) {
            TimeAccelBehavior.NORMAL -> baseFallSpeed
            TimeAccelBehavior.SLOW_STACK_FALL -> {
                if (isTimeAccelPressed) baseFallSpeed * SLOW_STACK_ACCEL_MULTIPLIER else baseFallSpeed
            }
            TimeAccelBehavior.FAST_STACK_FALL -> {
                if (isTimeAccelPressed) baseFallSpeed * FAST_STACK_ACCEL_MULTIPLIER else baseFallSpeed
            }
        }
    }

    fun updateFallingBlocks(state: BoardState, dt: Float, isTimeAccelPressed: Boolean) {
        if (state.fallingBlocks.isEmpty()) return
        val baseSpeed = spawner.currentFallSpeed(state.config.difficulty, state.elapsedSec)
        val accelMult = if (isTimeAccelPressed) TIME_ACCEL_SPAWN_MULTIPLIER else 1.0f
        val effectiveMode = ignitionResolver.resolveEffectivePhysicsMode(state.planet, state.elapsedSec)
        val effectiveGravity = if (state.planet.gravity > 0f) state.planet.gravity else BASE_GRAVITY

        val iterator = state.fallingBlocks.iterator()
        while (iterator.hasNext()) {
            val block = iterator.next()
            val garbageMult = if (block.isGarbageOrigin) GARBAGE_FALL_SPEED_MULT else 1.0f
            val targetFallSpeed = baseSpeed * garbageMult * accelMult

            val prevVy = block.vy
            val nextVy = stepFallingBlockVelocity(
                prevVy = prevVy,
                gravity = effectiveGravity,
                targetFallSpeed = targetFallSpeed,
                dt = dt,
                isTimeAccelPressed = isTimeAccelPressed
            )
            block.vy = nextVy
            // 梯形积分（Velocity Verlet），保证速度曲线下的位移平滑精准
            block.y += 0.5f * (prevVy + nextVy) * dt

            // Check landing on top of a floating stack in the same column (skip INSTANT_CLEAR pass-through)
            val landingStack = findLandingStackForFallingBlock(state, block.col, block.y, effectiveMode)
            if (landingStack != null) {
                val stackCol = landingStack.columns.getOrPut(block.col) { mutableListOf() }
                val topY = stackCol.maxOfOrNull { it.y + 1f } ?: landingStack.baseY
                block.y = topY
                block.vy = 0f
                block.state = BlockState.IN_STACK
                block.stackId = landingStack.stackId
                stackCol.add(block)
                iterator.remove()
                continue
            }

            // Check landing on ground column
            val groundCol = state.groundedColumns[block.col]
            val groundTopY = groundCol.size.toFloat()
            if (block.y <= groundTopY + LANDING_EPSILON) {
                block.y = groundTopY
                block.vy = 0f
                block.state = BlockState.GROUNDED
                block.stackId = null
                groundCol.add(block)
                iterator.remove()
            }
        }
    }

    fun stepStacks(
        state: BoardState,
        dt: Float,
        isTimeAccelPressed: Boolean,
        events: MutableList<GameEvent>,
        onBlockLaunched: (MeteoType) -> Int
    ) {
        val planet = state.planet
        val effectiveMode = ignitionResolver.resolveEffectivePhysicsMode(planet, state.elapsedSec)
        val atmosphereY = planet.gridHeight.toFloat()

        val stackIterator = state.activeStacks.iterator()
        while (stackIterator.hasNext()) {
            val stack = stackIterator.next()
            val deltaY = computeStackDeltaY(stack, planet, effectiveMode, dt, isTimeAccelPressed, state.config.difficulty)
            applyDeltaYToStack(stack, deltaY)

            // Remove blocks that escaped the atmosphere (y >= 12.0f)
            val colIterator = stack.columns.entries.iterator()
            while (colIterator.hasNext()) {
                val (col, colBlocks) = colIterator.next()
                val blockIterator = colBlocks.iterator()
                while (blockIterator.hasNext()) {
                    val block = blockIterator.next()
                    if (block.y >= atmosphereY) {
                        val points = onBlockLaunched(block.type)
                        events.add(
                            GameEvent.BlockLaunched(
                                col = col,
                                type = block.type,
                                points = points,
                                comboLaunched = 1
                            )
                        )
                        blockIterator.remove()
                    }
                }
                if (colBlocks.isEmpty()) {
                    colIterator.remove()
                }
            }

            if (stack.isEmpty()) {
                stackIterator.remove()
            } else {
                stack.baseY = stack.allBlocks().minOf { it.y }
            }
        }
    }

    fun resolveStackLandings(state: BoardState) {
        val stackIterator = state.activeStacks.iterator()
        while (stackIterator.hasNext()) {
            val stack = stackIterator.next()
            if (stack.isRising && stack.vy > 0f) continue

            val touchesGround = stack.columns.any { (col, colBlocks) ->
                val lowestY = colBlocks.minOfOrNull { it.y } ?: Float.MAX_VALUE
                val groundTopY = state.groundedColumns[col].size.toFloat()
                lowestY <= groundTopY + LANDING_EPSILON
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
                        groundCol.add(block)
                    }
                }
                stackIterator.remove()
            }
        }
    }

    private fun computeStackDeltaY(
        stack: FloatingStack,
        planet: PlanetConfig,
        effectiveMode: PhysicsMode,
        dt: Float,
        isTimeAccelPressed: Boolean,
        difficulty: Int = 2
    ): Float {
        val maxFall = resolveMaxFallSpeed(planet, isTimeAccelPressed, difficulty)
        return when (effectiveMode) {
            PhysicsMode.INSTANT_CLEAR -> {
                stack.isRising = stack.vy > 0f
                if (stack.vy < INSTANT_CLEAR_VELOCITY * 0.5f) {
                    // Massive stack fallback drifts down with smooth gravity + drag curve
                    val prevVy = stack.vy
                    val nextVy = stepStackGravityCurve(prevVy, planet.gravity, maxFall, dt)
                    stack.vy = nextVy
                    stack.isRising = nextVy > 0f
                    0.5f * (prevVy + nextVy) * dt
                } else {
                    stack.vy * dt
                }
            }

            PhysicsMode.CONSTANT_VELOCITY -> {
                if (stack.isRising) {
                    val remaining = (planet.fixedRiseCells - stack.risenDistance).coerceAtLeast(0f)
                    // 保留等速直线星的精准固定高度特色，在接近顶点最后 1.2 格平滑缓出减速
                    val easeOutT = smoothstep(0f, CONSTANT_VELOCITY_EASE_OUT_CELLS, remaining)
                    val easedSpeed = stack.vy * (CONSTANT_VELOCITY_MIN_SPEED_RATIO + (1f - CONSTANT_VELOCITY_MIN_SPEED_RATIO) * easeOutT)
                    val step = (easedSpeed * dt).coerceAtMost(remaining)
                    stack.risenDistance += step
                    if (stack.risenDistance >= planet.fixedRiseCells - 0.0005f) {
                        stack.isRising = false
                        // 到达顶点时速度归零，下一帧起沿阻力曲线平滑加速下落，避免瞬间折返
                        stack.vy = 0f
                    }
                    step
                } else {
                    val prevVy = stack.vy
                    val nextVy = stepStackGravityCurve(prevVy, BASE_GRAVITY, maxFall, dt)
                    stack.vy = nextVy
                    0.5f * (prevVy + nextVy) * dt
                }
            }

            PhysicsMode.FIXED_DURATION_RISE -> {
                if (stack.thrustTimer > 0f) {
                    val totalSec = planet.fixedRiseSeconds.coerceAtLeast(dt)
                    val prevProgress = (1f - stack.thrustTimer / totalSec).coerceIn(0f, 1f)
                    stack.thrustTimer = (stack.thrustTimer - dt).coerceAtLeast(0f)
                    val nextProgress = (1f - stack.thrustTimer / totalSec).coerceIn(0f, 1f)
                    stack.isRising = true
                    val baseRiseSpeed = stack.vy.coerceAtLeast(1.2f)
                    val prevSpeed = baseRiseSpeed * fixedDurationThrustEnvelope(prevProgress)
                    val nextSpeed = baseRiseSpeed * fixedDurationThrustEnvelope(nextProgress)
                    if (stack.thrustTimer <= 0f) {
                        // 推力结束时以缓出后的余速自然衔接到重力抛物线与顶点微滞空
                        stack.vy = nextSpeed
                    }
                    0.5f * (prevSpeed + nextSpeed) * dt
                } else {
                    val prevVy = stack.vy
                    val nextVy = stepStackGravityCurve(prevVy, planet.gravity, maxFall, dt)
                    stack.vy = nextVy
                    stack.isRising = nextVy > 0f
                    0.5f * (prevVy + nextVy) * dt
                }
            }

            PhysicsMode.STANDARD,
            PhysicsMode.ZERO_FIRST_IGNITION -> {
                val prevVy = stack.vy
                val nextVy = stepStackGravityCurve(prevVy, planet.gravity, maxFall, dt)
                stack.vy = nextVy
                stack.isRising = nextVy > 0f
                0.5f * (prevVy + nextVy) * dt
            }
        }
    }

    /**
     * 模拟重力与大气阻力环境下的浮空块体垂直速度曲线：
     * 1. 上升阶段：重力匀减速，并在接近顶点（|vy| 较小）时提供平滑的顶点微滞空（Apex Hang）。
     * 2. 下降阶段：过顶点后以重力 + 二次空气阻力平滑加速至终端降速（Ease-In），消除硬截断折角。
     * 3. 超速回落（如加速键切换）：通过指数空气阻尼平滑收敛至新的终端降速。
     */
    private fun stepStackGravityCurve(
        prevVy: Float,
        gravity: Float,
        maxFall: Float,
        dt: Float
    ): Float {
        val effectiveG = gravity.coerceAtLeast(MIN_CURVE_GRAVITY)
        val apexT = smoothstep(0f, APEX_HANG_SPEED_THRESHOLD, abs(prevVy))
        val apexGravityScale = APEX_HANG_GRAVITY_SCALE + (1f - APEX_HANG_GRAVITY_SCALE) * apexT

        if (prevVy > 0f) {
            val decel = effectiveG * apexGravityScale
            val nextVy = prevVy - decel * dt
            return if (nextVy < 0f) {
                // 跨越最高点的当帧按剩余时间进入平滑下落起步，避免跨越瞬间出现速度突变
                val crossFrac = (prevVy / (decel * dt)).coerceIn(0f, 1f)
                val fallDt = dt * (1f - crossFrac)
                val initialFallAccel = effectiveG * DESCENT_GRAVITY_SCALE * APEX_HANG_GRAVITY_SCALE
                (-initialFallAccel * fallDt).coerceAtLeast(-maxFall)
            } else {
                nextVy
            }
        }

        val currentFallSpeed = -prevVy
        if (currentFallSpeed <= maxFall) {
            val ratio = if (maxFall > 0.0001f) (currentFallSpeed / maxFall).coerceIn(0f, 1f) else 1f
            // 二次阻力曲线：起步柔和，中段自然加速，接近终端降速时加速度平滑趋近于 0
            val dragFactor = (1f - ratio * ratio).coerceAtLeast(0f)
            val accel = effectiveG * DESCENT_GRAVITY_SCALE * apexGravityScale * dragFactor
            val nextFallSpeed = (currentFallSpeed + accel * dt).coerceAtMost(maxFall)
            return -nextFallSpeed
        } else {
            // 当前降速高于目标上限（例如按下减缓加速键）时，用指数阻尼平滑减速
            val blend = 1f - exp(-VELOCITY_BRAKE_RATE * dt)
            return prevVy + (-maxFall - prevVy) * blend
        }
    }

    /**
     * 模拟重力环境下的正常下落方块速度曲线：
     * 从顶部柔和初速切入，受星球重力与空气阻力平滑加速至当前难度的终端下落速度。
     */
    private fun stepFallingBlockVelocity(
        prevVy: Float,
        gravity: Float,
        targetFallSpeed: Float,
        dt: Float,
        isTimeAccelPressed: Boolean
    ): Float {
        val currentSpeed = (-prevVy).coerceAtLeast(0f)
        return if (currentSpeed <= targetFallSpeed) {
            val ratio = if (targetFallSpeed > 0.0001f) (currentSpeed / targetFallSpeed).coerceIn(0f, 1f) else 1f
            val dragFactor = (1f - ratio * ratio).coerceAtLeast(FALLING_MIN_DRAG_FACTOR)
            val accelBoost = if (isTimeAccelPressed) TIME_ACCEL_GRAVITY_BOOST else 1.0f
            val accel = gravity * FALLING_GRAVITY_SCALE * accelBoost * dragFactor
            val nextSpeed = (currentSpeed + accel * dt).coerceAtMost(targetFallSpeed)
            -nextSpeed
        } else {
            val blend = 1f - exp(-FALLING_BRAKE_RATE * dt)
            prevVy + (-targetFallSpeed - prevVy) * blend
        }
    }

    /**
     * 固定时长上升星（如 Luna-Luna）的推力包络曲线：
     * 点火初段平滑缓入、中段稳定推进、熄火前平滑缓出；面积归一化为 1.0 以保持原设计上升高度。
     */
    private fun fixedDurationThrustEnvelope(progress: Float): Float {
        val raw = when {
            progress < FIXED_RISE_EASE_IN_END -> {
                val t = smoothstep(0f, FIXED_RISE_EASE_IN_END, progress)
                0.35f + 0.65f * t
            }
            progress > FIXED_RISE_EASE_OUT_START -> {
                val t = smoothstep(1f, FIXED_RISE_EASE_OUT_START, progress)
                0.15f + 0.85f * t
            }
            else -> 1.0f
        }
        return raw * FIXED_RISE_ENVELOPE_NORM
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge0 == edge1) return if (x < edge0) 0f else 1f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun applyDeltaYToStack(stack: FloatingStack, deltaY: Float) {
        stack.baseY += deltaY
        for (colBlocks in stack.columns.values) {
            for (block in colBlocks) {
                block.y += deltaY
            }
        }
    }

    private fun findLandingStackForFallingBlock(
        state: BoardState,
        col: Int,
        fallingY: Float,
        effectiveMode: PhysicsMode
    ): FloatingStack? {
        if (effectiveMode == PhysicsMode.INSTANT_CLEAR) return null
        var bestStack: FloatingStack? = null
        var bestTopY = -1f
        for (stack in state.activeStacks) {
            val colBlocks = stack.columns[col] ?: continue
            if (colBlocks.isEmpty()) continue
            val stackTopY = colBlocks.maxOf { it.y + 1f }
            if (fallingY <= stackTopY + LANDING_EPSILON && fallingY >= stackTopY - 0.6f) {
                if (stackTopY > bestTopY) {
                    bestTopY = stackTopY
                    bestStack = stack
                }
            }
        }
        return bestStack
    }

    companion object {
        const val FIXED_DT = 1f / 60f
        const val LANDING_EPSILON = 0.05f
        const val INSTANT_CLEAR_VELOCITY = 45.0f
        const val TIME_ACCEL_SPAWN_MULTIPLIER = 3.5f
        const val SLOW_STACK_ACCEL_MULTIPLIER = 0.35f
        const val FAST_STACK_ACCEL_MULTIPLIER = 3.0f

        // 浮空块体下降速度：基准量 + 上下浮动（显著慢于正常下落方块）
        const val BASE_GRAVITY = 9.5f
        const val BASE_FALL_RATING = 6.0f
        const val BASE_STACK_FALL_SPEED = 0.95f
        const val STACK_FALL_FLUCTUATION_RANGE = 0.55f
        const val MIN_STACK_FALL_SPEED = 0.45f
        const val MAX_STACK_FALL_SPEED = 1.95f
        const val LV1_STACK_FALL_MULT = 0.72f

        // 重力环境速度曲线参数（平滑顶点滞空、阻力渐近下落、自然加减速）
        const val MIN_CURVE_GRAVITY = 1.5f
        const val APEX_HANG_SPEED_THRESHOLD = 1.4f
        const val APEX_HANG_GRAVITY_SCALE = 0.65f
        const val DESCENT_GRAVITY_SCALE = 0.42f
        const val VELOCITY_BRAKE_RATE = 10.0f

        // 正常下落方块重力加速曲线参数
        const val FALLING_GRAVITY_SCALE = 1.45f
        const val FALLING_MIN_DRAG_FACTOR = 0.12f
        const val FALLING_BRAKE_RATE = 14.0f
        const val TIME_ACCEL_GRAVITY_BOOST = 2.5f
        const val GARBAGE_FALL_SPEED_MULT = 1.15f

        // 特殊机制星球速度曲线参数
        const val CONSTANT_VELOCITY_EASE_OUT_CELLS = 1.2f
        const val CONSTANT_VELOCITY_MIN_SPEED_RATIO = 0.25f
        const val FIXED_RISE_EASE_IN_END = 0.12f
        const val FIXED_RISE_EASE_OUT_START = 0.78f
        const val FIXED_RISE_ENVELOPE_NORM = 1.1527f
    }
}
