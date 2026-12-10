package com.example.meteorush

import com.example.meteorush.render.BoardViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderViewportTest {

    @Test
    fun viewportCentersAndFitsAllPlanetGridWidthsWithoutOverflow() {
        val widths = listOf(7, 8, 9, 10, 11)
        val screenSizes = listOf(1080 to 1600, 720 to 1080, 1440 to 2200)

        for ((sw, sh) in screenSizes) {
            for (cols in widths) {
                val vp = BoardViewport(surfaceWidth = sw, surfaceHeight = sh, gridWidth = cols)
                assertTrue(vp.cellSizePx > 0f)
                assertTrue(vp.boardLeftPx >= 0f)
                assertTrue(vp.boardRightPx <= sw.toFloat() + 0.01f)
                assertTrue(vp.boardTopPx >= 0f)
                assertTrue(vp.boardBottomPx <= sh.toFloat() + 0.01f)

                // Horizontally centered
                val leftGap = vp.boardLeftPx
                val rightGap = sw.toFloat() - vp.boardRightPx
                assertEquals(leftGap, rightGap, 0.5f)
            }
        }
    }

    @Test
    fun pixelToCellAndBackMappingIsAccurateAndRejectsOutOfBoundsColumns() {
        val vp = BoardViewport(surfaceWidth = 1080, surfaceHeight = 1600, gridWidth = 9)

        // Out-of-bounds X returns null
        assertNull(vp.pxToCol(vp.boardLeftPx - 1f))
        assertNull(vp.pxToCol(vp.boardRightPx + 1f))

        // Every column center maps back to its exact index
        for (col in 0 until 9) {
            val cx = vp.colToLeftPx(col) + vp.cellSizePx * 0.5f
            assertEquals(col, vp.pxToCol(cx))
        }

        // Row Y round-trip: logical y = 0f is ground floor, y = 12f is atmosphere top
        assertEquals(0f, vp.pxToYCell(vp.boardBottomPx), 0.001f)
        assertEquals(12f, vp.pxToYCell(vp.boardTopPx), 0.001f)
        val row5MidPx = vp.cellBottomYToTopPx(5f) + vp.cellSizePx * 0.5f
        assertEquals(5.5f, vp.pxToYCell(row5MidPx), 0.001f)
    }
}
