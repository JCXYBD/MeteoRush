package com.example.meteorush.data

import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PhysicsMode
import com.example.meteorush.engine.model.PlanetConfig
import com.example.meteorush.engine.model.TimeAccelBehavior
import com.google.gson.Gson
import java.io.Reader

object PlanetJsonParser {
    private val gson = Gson()

    private data class PlanetCatalogDto(
        val schemaVersion: Int = 1,
        val planets: List<PlanetDto> = emptyList()
    )

    private data class PlanetDto(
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
        val physicsMode: String,
        val timeAccelBehavior: String = "NORMAL",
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
        val antiPreMatchFiller: List<String> = emptyList(),
        val spawnWeights: Map<String, Int>,
        val themePrimaryHex: String,
        val themeAccentHex: String,
        val quirkSummary: String
    )

    fun parse(jsonText: String): List<PlanetConfig> {
        val dto = gson.fromJson(jsonText, PlanetCatalogDto::class.java)
            ?: error("Failed to parse planets.json: root object is null")
        return mapAndValidate(dto)
    }

    fun parse(reader: Reader): List<PlanetConfig> {
        val dto = gson.fromJson(reader, PlanetCatalogDto::class.java)
            ?: error("Failed to parse planets.json: root object is null")
        return mapAndValidate(dto)
    }

    private fun mapAndValidate(catalog: PlanetCatalogDto): List<PlanetConfig> {
        require(catalog.schemaVersion == 1) {
            "Unsupported planets.json schemaVersion: ${catalog.schemaVersion}"
        }
        val configs = catalog.planets.map { dto ->
            PlanetConfig(
                id = dto.id,
                index = dto.index,
                nameEn = dto.nameEn,
                nameJp = dto.nameJp,
                nameEu = dto.nameEu,
                nameZh = dto.nameZh,
                isStarter = dto.isStarter,
                isBoss = dto.isBoss,
                enabledInMeteoRush = dto.enabledInMeteoRush,
                gridWidth = dto.gridWidth,
                gridHeight = dto.gridHeight,
                physicsMode = PhysicsMode.valueOf(dto.physicsMode),
                timeAccelBehavior = TimeAccelBehavior.valueOf(dto.timeAccelBehavior),
                gravity = dto.gravity,
                maxFallSpeed = dto.maxFallSpeed,
                verticalPower = dto.verticalPower,
                horizontalPower = dto.horizontalPower,
                chainCurve = dto.chainCurve,
                massSensitivity = dto.massSensitivity,
                burntWeightRatio = dto.burntWeightRatio,
                bottomRowBonus = dto.bottomRowBonus,
                fixedRiseCells = dto.fixedRiseCells,
                fixedRiseSeconds = dto.fixedRiseSeconds,
                baseRevertSec = dto.baseRevertSec,
                minRevertSec = dto.minRevertSec,
                revertDecayRate = dto.revertDecayRate,
                garbageDefenseFactor = dto.garbageDefenseFactor,
                instantGarbageRevert = dto.instantGarbageRevert,
                baseGraceSec = dto.baseGraceSec,
                enableSageModeAtSec = dto.enableSageModeAtSec,
                antiPreMatchFiller = dto.antiPreMatchFiller.map { MeteoType.valueOf(it) },
                spawnWeights = dto.spawnWeights.entries.associate { (k, v) ->
                    MeteoType.valueOf(k) to v
                },
                themePrimaryHex = dto.themePrimaryHex,
                themeAccentHex = dto.themeAccentHex,
                quirkSummary = dto.quirkSummary
            ).also { it.validate() }
        }
        val uniqueIds = configs.map { it.id }.toSet()
        require(uniqueIds.size == configs.size) { "Duplicate planet ids detected in planets.json" }
        return configs
    }
}
