package com.example.meteorush

import com.example.meteorush.analytics.AnalyticsLogger
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.MeteoType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AnalyticsM6Test {

    @Test
    fun analyticsLoggerSerializesJsonlAndAggregatesUxMetricsAccurately() {
        val tempFile = File.createTempFile("meteorush_analytics_test", ".jsonl")
        tempFile.deleteOnExit()
        tempFile.writeText("", Charsets.UTF_8)

        var fakeNow = 1000L
        val logger = AnalyticsLogger(logFile = tempFile, clockMs = { fakeNow.also { fakeNow += 100L } })

        logger.logSessionStart(GameMode.STORY, "geolyte", difficulty = 2, cpuLevel = 2)
        // 3 ignitions: chain 1, chain 2 (step jump), chain 3 -> secondary rate = 2/3, avg chain = 2.0
        logger.logGameEvent("geolyte", GameEvent.Ignited(2f, 1f, 3, 1, true, false, false, 300))
        logger.logGameEvent("geolyte", GameEvent.Ignited(3f, 2f, 3, 2, true, false, true, 600))
        logger.logGameEvent("geolyte", GameEvent.Ignited(3f, 5f, 4, 3, false, false, false, 1200))
        logger.logGameEvent("geolyte", GameEvent.AirDocked(3f, 4f, 3, 400))

        // 4 drags: 3 led to match -> effective drag rate = 0.75
        logger.logGameEvent("geolyte", GameEvent.DragCompleted(1, 2, ledToMatch = true))
        logger.logGameEvent("geolyte", GameEvent.DragCompleted(2, 1, ledToMatch = true))
        logger.logGameEvent("geolyte", GameEvent.DragCompleted(4, 3, ledToMatch = false))
        logger.logGameEvent("geolyte", GameEvent.DragCompleted(5, 1, ledToMatch = true))

        // 6 blocks launched + 1 screen clear
        repeat(4) { logger.logGameEvent("geolyte", GameEvent.BlockLaunched(1, MeteoType.FIRE, 30, 1)) }
        repeat(2) { logger.logGameEvent("geolyte", GameEvent.BlockLaunched(1, MeteoType.BURNT, 20, 1)) }
        logger.logGameEvent("geolyte", GameEvent.ScreenCleared(9000))

        // 2 danger recoveries
        logger.logGameEvent("geolyte", GameEvent.DangerRecovered(0, 420L))
        logger.logGameEvent("geolyte", GameEvent.DangerRecovered(2, 850L))

        logger.logSessionEnd("geolyte", result = "win", durationSec = 95.0f, score = 24_500L, maxChain = 3, totalLaunched = 6)

        // Reload from disk to verify JSONL persistence
        val reloaded = AnalyticsLogger(logFile = tempFile)
        val summary = reloaded.summarize()

        assertEquals(1, summary.totalSessions)
        assertEquals(1, summary.completedSessions)
        assertEquals(1, summary.winCount)
        assertEquals(0, summary.novaCount)
        assertEquals(3, summary.totalIgnitions)
        assertEquals(2, summary.secondaryIgnitions)
        assertEquals(2f / 3f, summary.secondaryIgnitionRate, 0.001f)
        assertEquals(2.0f, summary.averageChainDepth, 0.001f)
        assertEquals(3, summary.maxChainObserved)
        assertEquals(1, summary.airDockCount)
        assertEquals(1, summary.stepJumpCount)
        assertEquals(1, summary.screenClearCount)
        assertEquals(4, summary.totalDrags)
        assertEquals(3, summary.effectiveDrags)
        assertEquals(0.75f, summary.effectiveDragRate, 0.001f)
        assertEquals(2, summary.dangerRecoveries)
        assertEquals(95.0f, summary.averageDurationSec, 0.001f)
        assertEquals(6, summary.totalBlocksLaunched)

        val report = summary.formatReport(reloaded.logFilePath)
        assertTrue(report.contains("二次点火转化率"))
        assertTrue(report.contains("有效拖拽转化率"))
        assertTrue(report.contains("红线绝境翻盘"))
    }
}
