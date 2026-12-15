package com.example.meteorush.engine

import com.example.meteorush.engine.mode.StageObjective
import com.example.meteorush.engine.model.BlockRenderItem
import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.ColumnDangerItem
import com.example.meteorush.engine.model.GameConfig
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GamePhase
import com.example.meteorush.engine.model.InputCommand
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PlanetConfig
import com.example.meteorush.engine.model.RenderSnapshot
import com.example.meteorush.engine.model.ScoreState
import com.example.meteorush.engine.model.StackRenderInfo
import com.example.meteorush.engine.physics.IgnitionResolver
import com.example.meteorush.engine.physics.PhysicsEngine
import com.example.meteorush.engine.physics.StackMerger
import com.example.meteorush.engine.rules.BlockSpawner
import com.example.meteorush.engine.rules.GarbageSpawner
import com.example.meteorush.engine.rules.MatchDetector
import com.example.meteorush.engine.rules.NovaJudge
import com.example.meteorush.engine.rules.ReversionSystem
import com.example.meteorush.engine.rules.ScoreEngine
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.floor
import kotlin.random.Random

class GameEngine(
    planet: PlanetConfig,
    config: GameConfig,
    random: Random = Random.Default,
    val autoSpawnEnabled: Boolean = true,
    val stageObjective: StageObjective? = null,
    initialScoreState: ScoreState? = null
) {
    val state: BoardState = BoardState(planet = planet, config = config)
    val scoreState: ScoreState = initialScoreState ?: ScoreState()
    val spawner: BlockSpawner = BlockSpawner(random)
    val garbageSpawner: GarbageSpawner = GarbageSpawner(random)
    val matchDetector: MatchDetector = MatchDetector()
    val ignitionResolver: IgnitionResolver = IgnitionResolver()
    val physicsEngine: PhysicsEngine = PhysicsEngine(spawner, ignitionResolver)
    val stackMerger: StackMerger = StackMerger()
    val reversionSystem: ReversionSystem = ReversionSystem()
    val scoreEngine: ScoreEngine = ScoreEngine()
    val novaJudge: NovaJudge = NovaJudge()

    private val inputQueue = ConcurrentLinkedQueue<InputCommand>()
    private val pendingEvents = mutableListOf<GameEvent>()

    private var isTimeAccelPressed: Boolean = false
    private var draggedBlockUid: Long? = null
    private var draggedCol: Int? = null
    private var dragRowsMoved: Int = 0
    private var dragLedToMatch: Boolean = false
    private var hadBlocksOnBoard: Boolean = false

    var stageLaunchedCount: Int = 0
        private set

    fun start(populateInitialBoard: Boolean = true) {
        spawner.resetTimers()
        garbageSpawner.reset()
        stageLaunchedCount = 0
        if (populateInitialBoard) {
            if (state.config.difficulty <= 1) {
                spawner.populateInitialBoard(state, minRows = 2, maxRows = 3)
            } else {
                spawner.populateInitialBoard(state)
            }
            hadBlocksOnBoard = true
        }
        state.phase = GamePhase.PLAYING
    }

    fun enqueueCommand(command: InputCommand) {
        inputQueue.add(command)
    }

    fun drainEvents(): List<GameEvent> {
        if (pendingEvents.isEmpty()) return emptyList()
        val copy = pendingEvents.toList()
        pendingEvents.clear()
        return copy
    }

    fun tick(dt: Float = PhysicsEngine.FIXED_DT) {
        drainInputCommands()
        if (state.phase != GamePhase.PLAYING) return

        state.elapsedSec += dt
        if (hasAnyBoardBlocks()) {
            hadBlocksOnBoard = true
        }

        if (autoSpawnEnabled) {
            val spawnMult = if (isTimeAccelPressed) PhysicsEngine.TIME_ACCEL_SPAWN_MULTIPLIER else 1.0f
            spawner.spawnRegularMeteosIfNeeded(state, dt * spawnMult)
            garbageSpawner.update(state, dt, spawner)
        }

        physicsEngine.updateFallingBlocks(state, dt, isTimeAccelPressed)

        // Step airborne stacks and score escaped blocks via ScoreEngine
        physicsEngine.stepStacks(state, dt, isTimeAccelPressed, pendingEvents) { launchedType ->
            stageLaunchedCount += 1
            val result = scoreEngine.awardBlockLaunch(scoreState, launchedType)
            result.pointsAwarded
        }

        // Resolve Air Dock merges and stack landings
        stackMerger.resolveAirDockCollisions(state, scoreState, scoreEngine, pendingEvents)
        stackMerger.resolveStackLandings(state, ignitionResolver)

        // Tick down reversion timers on GROUNDED BURNT blocks only
        reversionSystem.update(state, dt, spawner, ignitionResolver)

        // Detect matches on grounded board and inside active FloatingStacks
        val matches = matchDetector.detectAllMatches(state)
        if (matches.isNotEmpty()) {
            if (draggedBlockUid != null) {
                dragLedToMatch = true
            }
            for (match in matches) {
                if (match.stackId == null) {
                    ignitionResolver.resolveGroundedIgnition(
                        state = state,
                        match = match,
                        scoreState = scoreState,
                        scoreEngine = scoreEngine,
                        events = pendingEvents
                    )
                } else {
                    ignitionResolver.resolveStackIgnition(
                        state = state,
                        match = match,
                        scoreState = scoreState,
                        scoreEngine = scoreEngine,
                        events = pendingEvents
                    )
                }
            }
        }

        // Check Screen Clear bonus (all grounded & airborne blocks launched off)
        if (hadBlocksOnBoard && !hasAnyBoardBlocks() && scoreState.totalLaunched > 0) {
            val clearPoints = scoreEngine.awardScreenClear(scoreState, state.planet.gridWidth)
            pendingEvents.add(GameEvent.ScreenCleared(points = clearPoints))
            hadBlocksOnBoard = false
        }

        // Reset launch wave counters once no stacks remain airborne
        scoreEngine.resetWaveIfIdle(scoreState, state.activeStacks.isNotEmpty())

        // Check Story stage clear objective before Nova judgment
        if (stageObjective != null && stageObjective.isCleared(stageLaunchedCount)) {
            state.phase = GamePhase.STAGE_CLEAR
            pendingEvents.add(
                GameEvent.StageCleared(
                    stageIndex = stageObjective.stageIndex,
                    planetId = state.planet.id
                )
            )
            return
        }

        // Update redline grace timers & Nova judgment
        novaJudge.update(state, dt, pendingEvents)
    }

    fun snapshot(): RenderSnapshot {
        val blockItems = mutableListOf<BlockRenderItem>()
        for (colList in state.groundedColumns) {
            for (block in colList) {
                blockItems.add(toRenderItem(block))
            }
        }
        for (block in state.fallingBlocks) {
            blockItems.add(toRenderItem(block))
        }
        for (block in state.flickedBlocks) {
            blockItems.add(toRenderItem(block))
        }
        val stackInfos = mutableListOf<StackRenderInfo>()
        for (stack in state.activeStacks) {
            val cols = stack.columns.keys
            if (cols.isNotEmpty()) {
                stackInfos.add(
                    StackRenderInfo(
                        stackId = stack.stackId,
                        minCol = cols.min(),
                        maxCol = cols.max(),
                        baseY = stack.baseY,
                        vy = stack.vy,
                        ignitionCount = stack.ignitionCount,
                        isRising = stack.isRising
                    )
                )
            }
            for (colList in stack.columns.values) {
                for (block in colList) {
                    blockItems.add(toRenderItem(block))
                }
            }
        }

        val dangerItems = state.columnDangers.map { danger ->
            val ratio = if (danger.inDanger && danger.graceMaxSec > 0f) {
                (danger.graceRemainingSec / danger.graceMaxSec).coerceIn(0f, 1f)
            } else {
                1f
            }
            ColumnDangerItem(col = danger.col, inDanger = danger.inDanger, graceRatio = ratio)
        }

        return RenderSnapshot(
            planet = state.planet,
            phase = state.phase,
            elapsedSec = state.elapsedSec,
            score = scoreState.displayScore,
            currentChain = scoreState.displayChain,
            totalLaunched = if (stageObjective != null) stageLaunchedCount else scoreState.displayLaunched,
            stageTargetLaunched = stageObjective?.targetLaunched,
            isTimeAccelPressed = isTimeAccelPressed,
            blocks = blockItems,
            stacks = stackInfos,
            draggedBlockUid = draggedBlockUid,
            draggedCol = draggedCol,
            columnDanger = dangerItems,
            garbageWarningRatio = garbageSpawner.warningRatio,
            incomingGarbageCols = garbageSpawner.incomingGarbageCols
        )
    }

    private fun hasAnyBoardBlocks(): Boolean {
        return state.groundedColumns.any { it.isNotEmpty() } || state.activeStacks.isNotEmpty()
    }

    private fun drainInputCommands() {
        while (true) {
            val cmd = inputQueue.poll() ?: break
            when (cmd) {
                is InputCommand.BeginDrag -> handleBeginDrag(cmd.col, cmd.touchYCell)
                is InputCommand.MoveDrag -> handleMoveDrag(cmd.targetYCell)
                is InputCommand.EndDrag -> handleEndDrag()
                is InputCommand.SetTimeAccel -> isTimeAccelPressed = cmd.pressed
                is InputCommand.SetPaused -> {
                    if (cmd.paused && state.phase == GamePhase.PLAYING) {
                        state.phase = GamePhase.PAUSED
                    } else if (!cmd.paused && state.phase == GamePhase.PAUSED) {
                        state.phase = GamePhase.PLAYING
                    }
                }
            }
        }
    }

    private fun handleBeginDrag(col: Int, touchYCell: Float) {
        draggedBlockUid = null
        draggedCol = null
        dragRowsMoved = 0
        dragLedToMatch = false

        if (state.phase != GamePhase.PLAYING) return
        if (col !in 0 until state.planet.gridWidth) return
        if (touchYCell < 0f) return

        val groundCol = state.groundedColumns[col]
        val rowIdx = floor(touchYCell).toInt()
        if (rowIdx in groundCol.indices) {
            val candidate = groundCol[rowIdx]
            if (candidate.state == BlockState.GROUNDED) {
                draggedBlockUid = candidate.uid
                draggedCol = col
                return
            }
        }

        for (stack in state.activeStacks) {
            val colBlocks = stack.columns[col] ?: continue
            val candidate = colBlocks.firstOrNull { block ->
                block.state == BlockState.IN_STACK && touchYCell >= block.y && touchYCell < block.y + 1f
            }
            if (candidate != null) {
                draggedBlockUid = candidate.uid
                draggedCol = col
                return
            }
        }
    }

    private fun handleMoveDrag(targetYCell: Float) {
        if (state.phase != GamePhase.PLAYING) return
        val uid = draggedBlockUid ?: return
        val col = draggedCol ?: return

        val groundCol = state.groundedColumns[col]
        var currentIdx = groundCol.indexOfFirst { it.uid == uid }
        if (currentIdx >= 0) {
            if (groundCol.size <= 1) return
            val desiredIdx = floor(targetYCell).toInt().coerceIn(0, groundCol.lastIndex)
            while (currentIdx < desiredIdx) {
                swapInColumnList(groundCol, currentIdx, currentIdx + 1)
                currentIdx++
                dragRowsMoved++
            }
            while (currentIdx > desiredIdx) {
                swapInColumnList(groundCol, currentIdx, currentIdx - 1)
                currentIdx--
                dragRowsMoved++
            }
            return
        }

        for (stack in state.activeStacks) {
            val colBlocks = stack.columns[col] ?: continue
            var stackIdx = colBlocks.indexOfFirst { it.uid == uid }
            if (stackIdx >= 0) {
                if (colBlocks.size <= 1) return
                val baseOfCol = colBlocks.first().y
                val desiredIdx = floor(targetYCell - baseOfCol).toInt().coerceIn(0, colBlocks.lastIndex)
                while (stackIdx < desiredIdx) {
                    swapInColumnList(colBlocks, stackIdx, stackIdx + 1)
                    stackIdx++
                    dragRowsMoved++
                }
                while (stackIdx > desiredIdx) {
                    swapInColumnList(colBlocks, stackIdx, stackIdx - 1)
                    stackIdx--
                    dragRowsMoved++
                }
                return
            }
        }
    }

    private fun handleEndDrag() {
        val col = draggedCol
        if (draggedBlockUid != null && col != null) {
            pendingEvents.add(
                GameEvent.DragCompleted(
                    col = col,
                    rowsMoved = dragRowsMoved,
                    ledToMatch = dragLedToMatch
                )
            )
        }
        draggedBlockUid = null
        draggedCol = null
        dragRowsMoved = 0
        dragLedToMatch = false
    }

    private fun swapInColumnList(list: MutableList<MeteoBlock>, indexA: Int, indexB: Int) {
        val a = list[indexA]
        val b = list[indexB]
        val tmpY = a.y
        a.y = b.y
        b.y = tmpY
        list[indexA] = b
        list[indexB] = a
    }

    private fun toRenderItem(block: MeteoBlock): BlockRenderItem {
        val progress = if (block.type == MeteoType.BURNT && block.state == BlockState.GROUNDED && block.revertDuration > 0f) {
            (1f - block.revertTimer / block.revertDuration).coerceIn(0f, 1f)
        } else {
            0f
        }
        return BlockRenderItem(
            uid = block.uid,
            type = block.type,
            col = block.col,
            y = block.y,
            state = block.state,
            revertProgress = progress,
            vy = block.vy
        )
    }
}
