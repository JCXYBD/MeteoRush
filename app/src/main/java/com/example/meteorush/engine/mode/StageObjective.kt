package com.example.meteorush.engine.mode

/**
 * Defines the clear condition for a single stage.
 * In Story Mode, clearing [targetLaunched] blocks finishes the stage.
 * In Endless Mode, no StageObjective is attached (targetLaunched is null).
 */
data class StageObjective(
    val stageIndex: Int,
    val totalStages: Int,
    val targetLaunched: Int,
    val isBossStage: Boolean
) {
    init {
        require(stageIndex in 1..totalStages) { "Invalid stageIndex=$stageIndex/$totalStages" }
        require(targetLaunched > 0) { "targetLaunched must be > 0, got $targetLaunched" }
    }

    fun isCleared(stageLaunchedCount: Int): Boolean = stageLaunchedCount >= targetLaunched
}
