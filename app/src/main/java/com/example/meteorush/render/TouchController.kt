package com.example.meteorush.render

import android.view.MotionEvent
import com.example.meteorush.engine.model.InputCommand

/**
 * Translates touch gestures on the game surface into strict intra-column InputCommands.
 * Horizontal finger drift after ACTION_DOWN is completely ignored.
 */
class TouchController(
    private val onCommand: (InputCommand) -> Unit
) {
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var lockedCol: Int? = null
    private var lastYCell: Float = 0f
    private var lastEventTimeNs: Long = 0L
    private var recentUpwardVelocityCellsPerSec: Float = 0f

    fun onTouchEvent(event: MotionEvent, viewport: BoardViewport?): Boolean {
        val vp = viewport ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pointerId = event.getPointerId(0)
                val col = vp.pxToCol(event.x) ?: return false
                val yCell = vp.pxToYCell(event.y)
                activePointerId = pointerId
                lockedCol = col
                lastYCell = yCell
                lastEventTimeNs = System.nanoTime()
                recentUpwardVelocityCellsPerSec = 0f
                onCommand(InputCommand.BeginDrag(col = col, touchYCell = yCell))
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0 || lockedCol == null) return false
                val yCell = vp.pxToYCell(event.getY(idx))
                val nowNs = System.nanoTime()
                val dtSec = ((nowNs - lastEventTimeNs) / 1_000_000_000f).coerceAtLeast(0.001f)
                val velocity = (yCell - lastYCell) / dtSec
                // Smooth velocity estimate for optional flick detection
                recentUpwardVelocityCellsPerSec = recentUpwardVelocityCellsPerSec * 0.4f + velocity * 0.6f
                lastYCell = yCell
                lastEventTimeNs = nowNs
                onCommand(InputCommand.MoveDrag(targetYCell = yCell))
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (lockedCol != null) {
                    val upwardVel = recentUpwardVelocityCellsPerSec.coerceAtLeast(0f)
                    onCommand(InputCommand.EndDrag(upwardVelocityCellsPerSec = upwardVel))
                }
                reset()
                return true
            }
        }
        return false
    }

    fun reset() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        lockedCol = null
        recentUpwardVelocityCellsPerSec = 0f
    }
}
