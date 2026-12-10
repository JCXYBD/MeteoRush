package com.example.meteorush.engine.model

data class ScoreState(
    var score: Long = 0L,
    var currentChain: Int = 0,
    var maxChain: Int = 0,
    var totalLaunched: Int = 0,
    var waveLaunched: Int = 0,
    var awarded360BonusInWave: Boolean = false,
    var screenClears: Int = 0,
    var airDocks: Int = 0,
    var stepJumps: Int = 0,
    var consecutiveStagesCleared: Int = 0,
    var usedContinue: Boolean = false
) {
    val displayScore: Long
        get() = score.coerceAtMost(IN_GAME_SCORE_CAP)

    val resultDisplayScore: Long
        get() = if (score >= IN_GAME_SCORE_CAP) RESULT_SCORE_CAP else score

    val displayChain: Int
        get() = currentChain.coerceAtMost(DISPLAY_CHAIN_CAP)

    val displayLaunched: Int
        get() = totalLaunched.coerceAtMost(DISPLAY_LAUNCHED_CAP)

    companion object {
        const val IN_GAME_SCORE_CAP = 9_999_995L
        const val RESULT_SCORE_CAP = 9_999_999L
        const val CHAIN_MULTIPLIER_CAP = 10
        const val DISPLAY_CHAIN_CAP = 99
        const val DISPLAY_LAUNCHED_CAP = 9_999
    }
}

sealed interface ScoreEvent {
    val points: Int

    data class Ignition(val count: Int, val chain: Int, override val points: Int) : ScoreEvent
    data class AirDock(override val points: Int = 400) : ScoreEvent
    data class Launch(val type: MeteoType, val waveIndex: Int, override val points: Int) : ScoreEvent
    data class Wave360Bonus(override val points: Int = 5_000) : ScoreEvent
    data class ScreenClear(val gridWidth: Int, override val points: Int) : ScoreEvent
    data class FlickDestruction(override val points: Int = 400) : ScoreEvent
    data class StoryConsecutiveClear(val stagesCleared: Int, override val points: Int) : ScoreEvent
    data class StoryBossClear(val difficulty: Int, override val points: Int) : ScoreEvent
}
