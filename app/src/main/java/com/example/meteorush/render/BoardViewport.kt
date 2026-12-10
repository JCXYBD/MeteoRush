package com.example.meteorush.render

import kotlin.math.floor
import kotlin.math.min

/**
 * Pure-Kotlin coordinate mapping between logical board cells (col in 0 until gridWidth,
 * y in 0f..gridHeight where 0f is the ground floor and 12f is the atmosphere line)
 * and pixel coordinates on the SurfaceView canvas.
 */
data class BoardViewport(
    val surfaceWidth: Int,
    val surfaceHeight: Int,
    val gridWidth: Int,
    val gridHeight: Int = 12,
    val horizontalMarginPx: Float = 24f,
    val topMarginPx: Float = 28f,
    val bottomMarginPx: Float = 16f
) {
    val cellSizePx: Float
    val boardWidthPx: Float
    val boardHeightPx: Float
    val boardLeftPx: Float
    val boardTopPx: Float
    val boardRightPx: Float
    val boardBottomPx: Float

    init {
        require(gridWidth in 7..11) { "gridWidth must be in 7..11, got $gridWidth" }
        require(gridHeight > 0) { "gridHeight must be > 0, got $gridHeight" }
        val availW = (surfaceWidth - horizontalMarginPx * 2f).coerceAtLeast(1f)
        val availH = (surfaceHeight - topMarginPx - bottomMarginPx).coerceAtLeast(1f)
        cellSizePx = min(availW / gridWidth.toFloat(), availH / gridHeight.toFloat())
        boardWidthPx = cellSizePx * gridWidth
        boardHeightPx = cellSizePx * gridHeight
        boardLeftPx = (surfaceWidth - boardWidthPx) * 0.5f
        boardTopPx = topMarginPx + (availH - boardHeightPx) * 0.5f
        boardRightPx = boardLeftPx + boardWidthPx
        boardBottomPx = boardTopPx + boardHeightPx
    }

    /** Left pixel X of column [col]. */
    fun colToLeftPx(col: Int): Float = boardLeftPx + col * cellSizePx

    /** Center pixel X of fractional column [colCenter]. */
    fun colCenterToPx(colCenter: Float): Float = boardLeftPx + (colCenter + 0.5f) * cellSizePx

    /**
     * Top pixel Y of a block whose bottom edge is at logical [yCell].
     * Logical yCell = 0f sits on boardBottomPx, so its top edge is boardBottomPx - cellSizePx.
     */
    fun cellBottomYToTopPx(yCell: Float): Float = boardBottomPx - (yCell + 1f) * cellSizePx

    /** Pixel Y of a horizontal line at logical [yCell] (e.g., yCell = 12f is boardTopPx). */
    fun logicalYToPx(yCell: Float): Float = boardBottomPx - yCell * cellSizePx

    /** Converts a touch pixel X to a column index, or null if outside horizontal board bounds. */
    fun pxToCol(xPx: Float): Int? {
        if (xPx < boardLeftPx || xPx >= boardRightPx) return null
        val col = floor((xPx - boardLeftPx) / cellSizePx).toInt()
        return if (col in 0 until gridWidth) col else null
    }

    /** Converts a touch pixel Y to logical cell Y (0f = bottom floor, increases upward). */
    fun pxToYCell(yPx: Float): Float {
        return (boardBottomPx - yPx) / cellSizePx
    }
}
