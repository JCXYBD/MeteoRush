package com.example.meteorush.engine.rules

import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.ScoreState
import kotlin.math.max

data class LaunchScoreResult(
    val pointsAwarded: Int,
    val waveCount: Int,
    val awarded360Bonus: Boolean
)

class ScoreEngine {

    fun awardIgnition(scoreState: ScoreState, matchedCount: Int, chainCount: Int): Int {
        val effectiveChain = chainCount.coerceAtLeast(1)
        val multiplier = effectiveChain.coerceAtMost(ScoreState.CHAIN_MULTIPLIER_CAP)
        val points = matchedCount * IGNITION_BASE_PER_BLOCK * multiplier
        scoreState.currentChain = max(scoreState.currentChain, effectiveChain)
        scoreState.maxChain = max(scoreState.maxChain, effectiveChain)
        addPoints(scoreState, points)
        return points
    }

    fun awardAirDock(scoreState: ScoreState): Int {
        scoreState.airDocks += 1
        addPoints(scoreState, AIR_DOCK_POINTS)
        return AIR_DOCK_POINTS
    }

    fun awardBlockLaunch(scoreState: ScoreState, type: MeteoType): LaunchScoreResult {
        scoreState.totalLaunched += 1
        scoreState.waveLaunched += 1

        val base = if (type == MeteoType.BURNT) BURNT_LAUNCH_POINTS else NORMAL_LAUNCH_POINTS
        val tierBonus = when {
            scoreState.waveLaunched <= 50 -> WAVE_BONUS_1_TO_50
            scoreState.waveLaunched <= 120 -> WAVE_BONUS_51_TO_120
            else -> WAVE_BONUS_121_PLUS
        }
        var totalPoints = base + tierBonus
        var bonus360 = false
        if (scoreState.waveLaunched > WAVE_360_THRESHOLD && !scoreState.awarded360BonusInWave) {
            scoreState.awarded360BonusInWave = true
            totalPoints += WAVE_360_BONUS_POINTS
            bonus360 = true
        }
        addPoints(scoreState, totalPoints)
        return LaunchScoreResult(
            pointsAwarded = totalPoints,
            waveCount = scoreState.waveLaunched,
            awarded360Bonus = bonus360
        )
    }

    fun awardScreenClear(scoreState: ScoreState, gridWidth: Int): Int {
        val points = gridWidth * SCREEN_CLEAR_PER_COLUMN
        scoreState.screenClears += 1
        addPoints(scoreState, points)
        return points
    }

    fun awardFlickDestruction(scoreState: ScoreState): Int {
        addPoints(scoreState, FLICK_DESTRUCTION_POINTS)
        return FLICK_DESTRUCTION_POINTS
    }

    fun awardStoryStageClear(scoreState: ScoreState): Int {
        scoreState.consecutiveStagesCleared += 1
        val points = scoreState.consecutiveStagesCleared * STORY_CONSECUTIVE_STAGE_BONUS
        addPoints(scoreState, points)
        return points
    }

    fun awardStoryBossClear(scoreState: ScoreState, difficulty: Int): Int {
        val points = when (difficulty.coerceIn(1, 5)) {
            1 -> 50_000
            2 -> 100_000
            3 -> 150_000
            4 -> 300_000
            else -> 500_000
        }
        addPoints(scoreState, points)
        return points
    }

    fun applyContinuePenalty(scoreState: ScoreState) {
        scoreState.score = (scoreState.score / 2L) + 1L
        scoreState.consecutiveStagesCleared = 0
        scoreState.usedContinue = true
    }

    fun resetWaveIfIdle(scoreState: ScoreState, hasActiveStacks: Boolean) {
        if (!hasActiveStacks) {
            scoreState.waveLaunched = 0
            scoreState.awarded360BonusInWave = false
            scoreState.currentChain = 0
        }
    }

    private fun addPoints(scoreState: ScoreState, delta: Int) {
        if (delta <= 0) return
        scoreState.score = (scoreState.score + delta.toLong()).coerceAtMost(ScoreState.IN_GAME_SCORE_CAP)
    }

    companion object {
        const val IGNITION_BASE_PER_BLOCK = 100
        const val AIR_DOCK_POINTS = 400
        const val NORMAL_LAUNCH_POINTS = 20
        const val BURNT_LAUNCH_POINTS = 10
        const val WAVE_BONUS_1_TO_50 = 10
        const val WAVE_BONUS_51_TO_120 = 20
        const val WAVE_BONUS_121_PLUS = 30
        const val WAVE_360_THRESHOLD = 360
        const val WAVE_360_BONUS_POINTS = 5_000
        const val SCREEN_CLEAR_PER_COLUMN = 1_000
        const val FLICK_DESTRUCTION_POINTS = 400
        const val STORY_CONSECUTIVE_STAGE_BONUS = 10_000
    }
}
