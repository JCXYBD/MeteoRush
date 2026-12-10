package com.example.meteorush.engine.rules

import com.example.meteorush.engine.model.BlockState
import com.example.meteorush.engine.model.BoardState
import com.example.meteorush.engine.model.FloatingStack
import com.example.meteorush.engine.model.MeteoBlock
import com.example.meteorush.engine.model.MeteoType
import kotlin.math.abs

data class MatchGroup(
    val blocks: Set<MeteoBlock>,
    val type: MeteoType,
    val isHorizontal: Boolean,
    val isVertical: Boolean,
    val stackId: Long? = null
)

class MatchDetector {

    private data class RawRun(
        val blocks: List<MeteoBlock>,
        val type: MeteoType,
        val isHorizontal: Boolean
    )

    fun detectAllMatches(state: BoardState): List<MatchGroup> {
        val all = mutableListOf<MatchGroup>()
        all.addAll(detectGroundedMatches(state))
        all.addAll(detectStackMatches(state))
        return all
    }

    fun detectGroundedMatches(state: BoardState): List<MatchGroup> {
        val width = state.planet.gridWidth
        val maxRow = state.groundedColumns.maxOfOrNull { it.size } ?: 0
        if (maxRow == 0) return emptyList()

        val runs = mutableListOf<RawRun>()

        // Horizontal runs (>= 3)
        for (row in 0 until maxRow) {
            var col = 0
            while (col < width) {
                val startBlock = getGroundedElementAt(state, col, row)
                if (startBlock == null) {
                    col++
                    continue
                }
                val runBlocks = mutableListOf(startBlock)
                var nextCol = col + 1
                while (nextCol < width) {
                    val candidate = getGroundedElementAt(state, nextCol, row)
                    if (candidate != null && candidate.type == startBlock.type) {
                        runBlocks.add(candidate)
                        nextCol++
                    } else {
                        break
                    }
                }
                if (runBlocks.size >= 3) {
                    runs.add(RawRun(runBlocks, startBlock.type, isHorizontal = true))
                }
                col = nextCol
            }
        }

        // Vertical runs (>= 3)
        for (col in 0 until width) {
            val column = state.groundedColumns[col]
            var row = 0
            while (row < column.size) {
                val startBlock = column[row]
                if (startBlock.state != BlockState.GROUNDED || !startBlock.type.isElement) {
                    row++
                    continue
                }
                val runBlocks = mutableListOf(startBlock)
                var nextRow = row + 1
                while (nextRow < column.size) {
                    val candidate = column[nextRow]
                    if (candidate.state == BlockState.GROUNDED && candidate.type == startBlock.type) {
                        runBlocks.add(candidate)
                        nextRow++
                    } else {
                        break
                    }
                }
                if (runBlocks.size >= 3) {
                    runs.add(RawRun(runBlocks, startBlock.type, isHorizontal = false))
                }
                row = nextRow
            }
        }

        return mergeOverlappingRuns(runs, stackId = null)
    }

    fun detectStackMatches(state: BoardState): List<MatchGroup> {
        if (state.activeStacks.isEmpty()) return emptyList()
        val results = mutableListOf<MatchGroup>()
        for (stack in state.activeStacks) {
            results.addAll(detectMatchesInStack(stack))
        }
        return results
    }

    private fun detectMatchesInStack(stack: FloatingStack): List<MatchGroup> {
        if (stack.columns.isEmpty()) return emptyList()
        val runs = mutableListOf<RawRun>()
        val sortedCols = stack.columns.keys.sorted()

        // Vertical runs inside each column of the stack
        for (col in sortedCols) {
            val colBlocks = stack.columns[col] ?: continue
            var i = 0
            while (i < colBlocks.size) {
                val start = colBlocks[i]
                if (start.state != BlockState.IN_STACK || !start.type.isElement) {
                    i++
                    continue
                }
                val runBlocks = mutableListOf(start)
                var j = i + 1
                while (j < colBlocks.size) {
                    val candidate = colBlocks[j]
                    val contiguous = abs((candidate.y - runBlocks.last().y) - 1.0f) <= ROW_ALIGN_EPSILON
                    if (candidate.state == BlockState.IN_STACK && candidate.type == start.type && contiguous) {
                        runBlocks.add(candidate)
                        j++
                    } else {
                        break
                    }
                }
                if (runBlocks.size >= 3) {
                    runs.add(RawRun(runBlocks, start.type, isHorizontal = false))
                }
                i = j
            }
        }

        // Horizontal runs across adjacent columns at aligned y inside the stack
        val visitedHorizontalStarts = HashSet<Long>()
        for (col in sortedCols) {
            val colBlocks = stack.columns[col] ?: continue
            for (start in colBlocks) {
                if (start.state != BlockState.IN_STACK || !start.type.isElement) continue
                if (start.uid in visitedHorizontalStarts) continue

                // Only start a run if there is no same-type aligned block immediately to the left
                val leftMatch = findAlignedBlock(stack.columns[col - 1], start.y, start.type)
                if (leftMatch != null) continue

                val runBlocks = mutableListOf(start)
                var nextCol = col + 1
                while (true) {
                    val rightMatch = findAlignedBlock(stack.columns[nextCol], start.y, start.type)
                    if (rightMatch != null) {
                        runBlocks.add(rightMatch)
                        nextCol++
                    } else {
                        break
                    }
                }
                if (runBlocks.size >= 3) {
                    runBlocks.forEach { visitedHorizontalStarts.add(it.uid) }
                    runs.add(RawRun(runBlocks, start.type, isHorizontal = true))
                }
            }
        }

        return mergeOverlappingRuns(runs, stackId = stack.stackId)
    }

    private fun findAlignedBlock(
        colBlocks: List<MeteoBlock>?,
        targetY: Float,
        targetType: MeteoType
    ): MeteoBlock? {
        if (colBlocks == null) return null
        return colBlocks.firstOrNull { candidate ->
            candidate.state == BlockState.IN_STACK &&
                candidate.type == targetType &&
                abs(candidate.y - targetY) <= ROW_ALIGN_EPSILON
        }
    }

    private fun getGroundedElementAt(state: BoardState, col: Int, row: Int): MeteoBlock? {
        val column = state.groundedColumns[col]
        if (row !in column.indices) return null
        val block = column[row]
        return if (block.state == BlockState.GROUNDED && block.type.isElement) block else null
    }

    private fun mergeOverlappingRuns(runs: List<RawRun>, stackId: Long?): List<MatchGroup> {
        if (runs.isEmpty()) return emptyList()
        val visited = BooleanArray(runs.size)
        val groups = mutableListOf<MatchGroup>()

        for (i in runs.indices) {
            if (visited[i]) continue
            visited[i] = true
            val type = runs[i].type
            val mergedBlocks = LinkedHashSet<MeteoBlock>(runs[i].blocks)
            var hasHorizontal = runs[i].isHorizontal
            var hasVertical = !runs[i].isHorizontal

            var changed = true
            while (changed) {
                changed = false
                for (j in runs.indices) {
                    if (visited[j] || runs[j].type != type) continue
                    val overlaps = runs[j].blocks.any { it in mergedBlocks }
                    if (overlaps) {
                        visited[j] = true
                        mergedBlocks.addAll(runs[j].blocks)
                        if (runs[j].isHorizontal) hasHorizontal = true else hasVertical = true
                        changed = true
                    }
                }
            }

            groups.add(
                MatchGroup(
                    blocks = mergedBlocks,
                    type = type,
                    isHorizontal = hasHorizontal,
                    isVertical = hasVertical,
                    stackId = stackId
                )
            )
        }
        return groups
    }

    companion object {
        const val ROW_ALIGN_EPSILON = 0.35f
    }
}
