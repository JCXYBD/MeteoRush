package com.example.meteorush.engine.model

data class PlanetConfig(
    val id: String,
    val index: Int,
    val nameEn: String,
    val nameJp: String,
    val nameEu: String,
    val nameZh: String,
    val isStarter: Boolean,
    val isBoss: Boolean,
    val enabledInMeteoRush: Boolean,
    val gridWidth: Int,
    val gridHeight: Int = 12,
    val physicsMode: PhysicsMode,
    val timeAccelBehavior: TimeAccelBehavior = TimeAccelBehavior.NORMAL,
    val gravity: Float,
    val maxFallSpeed: Float,
    val verticalPower: Float,
    val horizontalPower: Float,
    val chainCurve: List<Float>,
    val massSensitivity: Float,
    val burntWeightRatio: Float = 0.33f,
    val bottomRowBonus: Float = 1.0f,
    val fixedRiseCells: Float = 0f,
    val fixedRiseSeconds: Float = 0f,
    val baseRevertSec: Float,
    val minRevertSec: Float,
    val revertDecayRate: Float,
    val garbageDefenseFactor: Float = 1.0f,
    val instantGarbageRevert: Boolean = false,
    val baseGraceSec: Float = 3.0f,
    val enableSageModeAtSec: Float? = null,
    val antiPreMatchFiller: List<MeteoType> = emptyList(),
    val spawnWeights: Map<MeteoType, Int>,
    val themePrimaryHex: String,
    val themeAccentHex: String,
    val quirkSummary: String
) {
    fun validate() {
        require(id.isNotBlank()) { "Planet id must not be blank" }
        require(index in 1..32) { "Planet $id index must be in 1..32, got $index" }
        require(nameEn.isNotBlank() && nameJp.isNotBlank() && nameZh.isNotBlank()) {
            "Planet $id names must not be blank"
        }
        require(!(isStarter && isBoss)) { "Planet $id cannot be both starter and boss" }
        require(gridWidth in 7..11) { "Planet $id gridWidth must be in 7..11, got $gridWidth" }
        require(gridHeight == 12) { "Planet $id gridHeight must be 12, got $gridHeight" }
        require(gravity >= 0f) { "Planet $id gravity must be >= 0" }
        require(maxFallSpeed >= 0f) { "Planet $id maxFallSpeed must be >= 0" }
        require(verticalPower >= 0f && horizontalPower >= 0f) {
            "Planet $id thrust powers must be >= 0"
        }
        require(chainCurve.isNotEmpty()) { "Planet $id chainCurve must not be empty" }
        require(massSensitivity >= 0f) { "Planet $id massSensitivity must be >= 0" }
        require(burntWeightRatio in 0f..1f) { "Planet $id burntWeightRatio must be in 0..1" }
        require(bottomRowBonus > 0f) { "Planet $id bottomRowBonus must be > 0" }
        if (physicsMode == PhysicsMode.CONSTANT_VELOCITY) {
            require(fixedRiseCells > 0f) {
                "Planet $id uses CONSTANT_VELOCITY and requires fixedRiseCells > 0"
            }
        }
        if (physicsMode == PhysicsMode.FIXED_DURATION_RISE) {
            require(fixedRiseSeconds > 0f) {
                "Planet $id uses FIXED_DURATION_RISE and requires fixedRiseSeconds > 0"
            }
        }
        require(baseRevertSec > 0f && minRevertSec > 0f && minRevertSec <= baseRevertSec) {
            "Planet $id invalid revert timings: base=$baseRevertSec, min=$minRevertSec"
        }
        require(revertDecayRate >= 0f) { "Planet $id revertDecayRate must be >= 0" }
        require(garbageDefenseFactor in 0.1f..2.0f) {
            "Planet $id garbageDefenseFactor out of range"
        }
        require(baseGraceSec > 0f) { "Planet $id baseGraceSec must be > 0" }
        require(spawnWeights.isNotEmpty()) { "Planet $id spawnWeights must not be empty" }
        spawnWeights.forEach { (type, weight) ->
            require(type.isElement) { "Planet $id spawnWeights cannot contain BURNT" }
            require(weight > 0) { "Planet $id spawnWeight for $type must be > 0" }
        }
        antiPreMatchFiller.forEach { type ->
            require(type.isElement) { "Planet $id antiPreMatchFiller cannot contain BURNT" }
        }
        require(HEX_COLOR_REGEX.matches(themePrimaryHex)) {
            "Planet $id invalid themePrimaryHex: $themePrimaryHex"
        }
        require(HEX_COLOR_REGEX.matches(themeAccentHex)) {
            "Planet $id invalid themeAccentHex: $themeAccentHex"
        }
    }

    val totalSpawnWeight: Int
        get() = spawnWeights.values.sum()

    companion object {
        private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
    }
}
