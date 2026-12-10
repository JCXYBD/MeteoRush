package com.example.meteorush.analytics

import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.MeteoType
import com.google.gson.Gson
import java.io.File

data class AnalyticsRecord(
    val timestampMs: Long,
    val event: String,
    val mode: String? = null,
    val planetId: String? = null,
    val difficulty: Int? = null,
    val cpuLevel: Int? = null,
    val chainCount: Int? = null,
    val isHorizontal: Boolean? = null,
    val isAirDock: Boolean? = null,
    val isStepJump: Boolean? = null,
    val count: Int? = null,
    val burntCount: Int? = null,
    val isScreenClear: Boolean? = null,
    val col: Int? = null,
    val rowsMoved: Int? = null,
    val ledToMatch: Boolean? = null,
    val minGraceLeftMs: Long? = null,
    val result: String? = null,
    val durationSec: Float? = null,
    val score: Long? = null,
    val maxChain: Int? = null,
    val totalLaunched: Int? = null
)

data class AnalyticsSummary(
    val totalSessions: Int,
    val completedSessions: Int,
    val winCount: Int,
    val novaCount: Int,
    val totalIgnitions: Int,
    val secondaryIgnitions: Int,
    val secondaryIgnitionRate: Float,
    val averageChainDepth: Float,
    val maxChainObserved: Int,
    val airDockCount: Int,
    val stepJumpCount: Int,
    val screenClearCount: Int,
    val totalDrags: Int,
    val effectiveDrags: Int,
    val effectiveDragRate: Float,
    val dangerRecoveries: Int,
    val averageDurationSec: Float,
    val totalBlocksLaunched: Int
) {
    fun formatReport(logFilePath: String? = null): String = buildString {
        appendLine("═══ MeteoRush 体验量化统计 ═══")
        appendLine("总对局数：$totalSessions（已结束 $completedSessions | 通关 $winCount | Nova $novaCount）")
        appendLine("平均单局时长：${"%.1f".format(averageDurationSec)} 秒")
        appendLine("累计发射方块：$totalBlocksLaunched 块（全屏清零 $screenClearCount 次）")
        appendLine()
        appendLine("【核心爽点指标】")
        appendLine("• 总点火次数：$totalIgnitions 次")
        appendLine("• 二次点火转化率：${"%.1f".format(secondaryIgnitionRate * 100f)}%（$secondaryIgnitions / $totalIgnitions）")
        appendLine("• 平均连击深度：${"%.2f".format(averageChainDepth)}（最高 x$maxChainObserved）")
        appendLine("• 空中对接 Air Dock：$airDockCount 次 | 阶梯跳 Step Jump：$stepJumpCount 次")
        appendLine()
        appendLine("【手感与心流指标】")
        appendLine("• 有效拖拽转化率：${"%.1f".format(effectiveDragRate * 100f)}%（$effectiveDrags / $totalDrags）")
        appendLine("• 红线绝境翻盘：$dangerRecoveries 次")
        if (!logFilePath.isNullOrBlank()) {
            appendLine()
            appendLine("JSONL 日志路径：")
            append(logFilePath)
        }
    }
}

/**
 * Pure-Kotlin JSONL analytics logger backed by an optional File.
 * Captures the 6 UX telemetry events defined in game_design.md Section 11.3.
 */
class AnalyticsLogger(
    private val logFile: File? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val gson = Gson()
    private val memoryRecords = mutableListOf<AnalyticsRecord>()

    private var batchLaunchedCount = 0
    private var batchBurntCount = 0

    init {
        if (logFile != null && logFile.exists()) {
            logFile.readLines(Charsets.UTF_8).forEach { line ->
                if (line.isNotBlank()) {
                    try {
                        val rec = gson.fromJson(line, AnalyticsRecord::class.java)
                        if (rec != null) memoryRecords.add(rec)
                    } catch (_: Exception) {
                        // Skip corrupted line
                    }
                }
            }
        }
    }

    val logFilePath: String?
        get() = logFile?.absolutePath

    @Synchronized
    fun logSessionStart(mode: GameMode, planetId: String, difficulty: Int, cpuLevel: Int) {
        batchLaunchedCount = 0
        batchBurntCount = 0
        append(
            AnalyticsRecord(
                timestampMs = clockMs(),
                event = EVENT_SESSION_START,
                mode = mode.name.lowercase(),
                planetId = planetId,
                difficulty = difficulty,
                cpuLevel = cpuLevel
            )
        )
    }

    @Synchronized
    fun logGameEvent(planetId: String, event: GameEvent) {
        when (event) {
            is GameEvent.Ignited -> append(
                AnalyticsRecord(
                    timestampMs = clockMs(),
                    event = EVENT_IGNITION_TRIGGERED,
                    planetId = planetId,
                    chainCount = event.chain,
                    isHorizontal = event.isHorizontal,
                    isAirDock = false,
                    isStepJump = event.isStepJump
                )
            )

            is GameEvent.AirDocked -> append(
                AnalyticsRecord(
                    timestampMs = clockMs(),
                    event = EVENT_IGNITION_TRIGGERED,
                    planetId = planetId,
                    chainCount = event.mergedChain,
                    isHorizontal = false,
                    isAirDock = true,
                    isStepJump = false
                )
            )

            is GameEvent.BlockLaunched -> {
                batchLaunchedCount += 1
                if (event.type == MeteoType.BURNT) batchBurntCount += 1
                if (batchLaunchedCount >= LAUNCH_FLUSH_THRESHOLD) {
                    flushLaunchBatch(isScreenClear = false)
                }
            }

            is GameEvent.ScreenCleared -> {
                flushLaunchBatch(isScreenClear = true)
            }

            is GameEvent.DragCompleted -> {
                if (event.rowsMoved > 0 || event.ledToMatch) {
                    append(
                        AnalyticsRecord(
                            timestampMs = clockMs(),
                            event = EVENT_DRAG_GESTURE,
                            col = event.col,
                            rowsMoved = event.rowsMoved,
                            ledToMatch = event.ledToMatch
                        )
                    )
                }
            }

            is GameEvent.DangerRecovered -> append(
                AnalyticsRecord(
                    timestampMs = clockMs(),
                    event = EVENT_DANGER_RECOVERED,
                    planetId = planetId,
                    minGraceLeftMs = event.minGraceLeftMs
                )
            )

            is GameEvent.StageCleared, is GameEvent.PlanetNova -> {
                flushLaunchBatch(isScreenClear = false)
            }
        }
    }

    @Synchronized
    fun logSessionEnd(
        planetId: String,
        result: String,
        durationSec: Float,
        score: Long,
        maxChain: Int,
        totalLaunched: Int
    ) {
        flushLaunchBatch(isScreenClear = false)
        append(
            AnalyticsRecord(
                timestampMs = clockMs(),
                event = EVENT_SESSION_END,
                planetId = planetId,
                result = result,
                durationSec = durationSec,
                score = score,
                maxChain = maxChain,
                totalLaunched = totalLaunched
            )
        )
    }

    @Synchronized
    fun flushLaunchBatch(isScreenClear: Boolean) {
        if (batchLaunchedCount <= 0 && !isScreenClear) return
        append(
            AnalyticsRecord(
                timestampMs = clockMs(),
                event = EVENT_BATCH_LAUNCHED,
                count = batchLaunchedCount,
                burntCount = batchBurntCount,
                isScreenClear = isScreenClear
            )
        )
        batchLaunchedCount = 0
        batchBurntCount = 0
    }

    @Synchronized
    fun clearAll() {
        memoryRecords.clear()
        batchLaunchedCount = 0
        batchBurntCount = 0
        if (logFile != null && logFile.exists()) {
            logFile.writeText("", Charsets.UTF_8)
        }
    }

    @Synchronized
    fun exportJsonl(): String = memoryRecords.joinToString("\n") { gson.toJson(it) }

    @Synchronized
    fun summarize(): AnalyticsSummary = summarizeRecords(memoryRecords)

    private fun append(record: AnalyticsRecord) {
        memoryRecords.add(record)
        val file = logFile ?: return
        try {
            file.parentFile?.mkdirs()
            file.appendText(gson.toJson(record) + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
            // Non-fatal I/O safeguard
        }
    }

    companion object {
        const val EVENT_SESSION_START = "session_start"
        const val EVENT_IGNITION_TRIGGERED = "ignition_triggered"
        const val EVENT_BATCH_LAUNCHED = "batch_launched"
        const val EVENT_DRAG_GESTURE = "drag_gesture"
        const val EVENT_DANGER_RECOVERED = "danger_recovered"
        const val EVENT_SESSION_END = "session_end"
        private const val LAUNCH_FLUSH_THRESHOLD = 10

        fun summarizeRecords(records: List<AnalyticsRecord>): AnalyticsSummary {
            var totalSessions = 0
            var completedSessions = 0
            var winCount = 0
            var novaCount = 0
            var totalIgnitions = 0
            var secondaryIgnitions = 0
            var chainSum = 0
            var maxChain = 0
            var airDockCount = 0
            var stepJumpCount = 0
            var screenClearCount = 0
            var totalDrags = 0
            var effectiveDrags = 0
            var dangerRecoveries = 0
            var durationSum = 0f
            var totalLaunched = 0

            for (r in records) {
                when (r.event) {
                    EVENT_SESSION_START -> totalSessions++
                    EVENT_IGNITION_TRIGGERED -> {
                        if (r.isAirDock == true) {
                            airDockCount++
                        } else {
                            totalIgnitions++
                            val ch = r.chainCount ?: 1
                            chainSum += ch
                            if (ch >= 2) secondaryIgnitions++
                            if (ch > maxChain) maxChain = ch
                            if (r.isStepJump == true) stepJumpCount++
                        }
                    }
                    EVENT_BATCH_LAUNCHED -> {
                        totalLaunched += r.count ?: 0
                        if (r.isScreenClear == true) screenClearCount++
                    }
                    EVENT_DRAG_GESTURE -> {
                        totalDrags++
                        if (r.ledToMatch == true) effectiveDrags++
                    }
                    EVENT_DANGER_RECOVERED -> dangerRecoveries++
                    EVENT_SESSION_END -> {
                        completedSessions++
                        durationSum += r.durationSec ?: 0f
                        val mc = r.maxChain ?: 0
                        if (mc > maxChain) maxChain = mc
                        when (r.result) {
                            "win" -> winCount++
                            "nova" -> novaCount++
                        }
                    }
                }
            }

            return AnalyticsSummary(
                totalSessions = totalSessions,
                completedSessions = completedSessions,
                winCount = winCount,
                novaCount = novaCount,
                totalIgnitions = totalIgnitions,
                secondaryIgnitions = secondaryIgnitions,
                secondaryIgnitionRate = if (totalIgnitions > 0) secondaryIgnitions.toFloat() / totalIgnitions else 0f,
                averageChainDepth = if (totalIgnitions > 0) chainSum.toFloat() / totalIgnitions else 0f,
                maxChainObserved = maxChain,
                airDockCount = airDockCount,
                stepJumpCount = stepJumpCount,
                screenClearCount = screenClearCount,
                totalDrags = totalDrags,
                effectiveDrags = effectiveDrags,
                effectiveDragRate = if (totalDrags > 0) effectiveDrags.toFloat() / totalDrags else 0f,
                dangerRecoveries = dangerRecoveries,
                averageDurationSec = if (completedSessions > 0) durationSum / completedSessions else 0f,
                totalBlocksLaunched = totalLaunched
            )
        }
    }
}
