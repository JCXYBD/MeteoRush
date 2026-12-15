package com.example.meteorush.engine.model

sealed interface InputCommand {
    data class BeginDrag(val col: Int, val touchYCell: Float) : InputCommand
    data class MoveDrag(val targetYCell: Float) : InputCommand
    data class EndDrag(val upwardVelocityCellsPerSec: Float = 0f) : InputCommand
    data class SetTimeAccel(val pressed: Boolean) : InputCommand
    data class SetPaused(val paused: Boolean) : InputCommand
}

data class BlockRenderItem(
    val uid: Long,
    val type: MeteoType,
    val col: Int,
    val y: Float,
    val state: BlockState,
    val revertProgress: Float,
    val vy: Float = 0f
)

data class StackRenderInfo(
    val stackId: Long,
    val minCol: Int,
    val maxCol: Int,
    val baseY: Float,
    val vy: Float,
    val ignitionCount: Int,
    val isRising: Boolean
)

data class ColumnDangerItem(
    val col: Int,
    val inDanger: Boolean,
    val graceRatio: Float
)

data class RenderSnapshot(
    val planet: PlanetConfig,
    val phase: GamePhase,
    val elapsedSec: Float,
    val score: Long,
    val currentChain: Int,
    val totalLaunched: Int,
    val stageTargetLaunched: Int?,
    val isTimeAccelPressed: Boolean,
    val blocks: List<BlockRenderItem>,
    val stacks: List<StackRenderInfo>,
    val draggedBlockUid: Long?,
    val draggedCol: Int?,
    val columnDanger: List<ColumnDangerItem>,
    val garbageWarningRatio: Float?,
    val incomingGarbageCols: Set<Int>
)

sealed interface GameEvent {
    data class Ignited(
        val colCenter: Float,
        val y: Float,
        val count: Int,
        val chain: Int,
        val isHorizontal: Boolean,
        val isSplit: Boolean,
        val isStepJump: Boolean,
        val points: Int
    ) : GameEvent

    data class AirDocked(
        val colCenter: Float,
        val y: Float,
        val mergedChain: Int,
        val points: Int
    ) : GameEvent

    data class BlockLaunched(
        val col: Int,
        val type: MeteoType,
        val points: Int,
        val comboLaunched: Int
    ) : GameEvent

    data class ScreenCleared(val points: Int) : GameEvent
    data class DangerRecovered(val col: Int, val minGraceLeftMs: Long) : GameEvent
    data class DragCompleted(val col: Int, val rowsMoved: Int, val ledToMatch: Boolean) : GameEvent
    data class StageCleared(val stageIndex: Int, val planetId: String) : GameEvent
    data class PlanetNova(val col: Int) : GameEvent
}
