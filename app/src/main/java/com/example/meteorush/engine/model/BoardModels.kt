package com.example.meteorush.engine.model

data class MeteoBlock(
    val uid: Long,
    var type: MeteoType,
    var col: Int,
    var y: Float,
    var vy: Float = 0f,
    var state: BlockState,
    var stackId: Long? = null,
    var isGarbageOrigin: Boolean = false,
    var revertTimer: Float = 0f,
    var revertDuration: Float = 0f,
    var lastIgnitionCount: Int = 0,
    var landedAtSec: Float = -1f
)

data class FloatingStack(
    val stackId: Long,
    var baseY: Float,
    var vy: Float,
    var ignitionCount: Int,
    var thrustTimer: Float = 0f,
    var risenDistance: Float = 0f,
    var isRising: Boolean = true,
    val columns: MutableMap<Int, MutableList<MeteoBlock>> = mutableMapOf()
) {
    fun allBlocks(): List<MeteoBlock> = columns.values.flatten()

    fun isEmpty(): Boolean = columns.values.all { it.isEmpty() }
}

data class ColumnDangerState(
    val col: Int,
    var inDanger: Boolean = false,
    var graceRemainingSec: Float = 0f,
    var graceMaxSec: Float = 3.0f,
    var minGraceReachedSec: Float = Float.MAX_VALUE
)

data class GameConfig(
    val mode: GameMode,
    val homePlanetId: String,
    val difficulty: Int = 2,
    val cpuLevel: Int = 1
) {
    init {
        require(homePlanetId.isNotBlank()) { "homePlanetId must not be blank" }
        require(difficulty in 1..5) { "difficulty must be in 1..5, got $difficulty" }
        require(cpuLevel in 1..5) { "cpuLevel must be in 1..5, got $cpuLevel" }
    }
}

data class BoardState(
    val planet: PlanetConfig,
    val config: GameConfig,
    var phase: GamePhase = GamePhase.STAGE_INTRO,
    var elapsedSec: Float = 0f,
    val groundedColumns: Array<MutableList<MeteoBlock>> = Array(planet.gridWidth) { mutableListOf() },
    val fallingBlocks: MutableList<MeteoBlock> = mutableListOf(),
    val flickedBlocks: MutableList<MeteoBlock> = mutableListOf(),
    val activeStacks: MutableList<FloatingStack> = mutableListOf(),
    val columnDangers: Array<ColumnDangerState> = Array(planet.gridWidth) { ColumnDangerState(col = it) }
)
