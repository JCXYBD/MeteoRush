package com.example.meteorush.data

import android.content.Context
import com.example.meteorush.engine.model.PlanetConfig

class PlanetRepository(private val allPlanets: List<PlanetConfig>) {
    private val byId: Map<String, PlanetConfig> = allPlanets.associateBy { it.id }

    fun getAllPlanets(): List<PlanetConfig> = allPlanets

    fun getEnabledPlanets(): List<PlanetConfig> = allPlanets.filter { it.enabledInMeteoRush }

    fun getStarterPlanets(): List<PlanetConfig> = allPlanets.filter { it.enabledInMeteoRush && it.isStarter }

    fun getUnlockableFeaturePlanets(): List<PlanetConfig> =
        allPlanets.filter { it.enabledInMeteoRush && !it.isStarter && !it.isBoss }

    fun getBossPlanet(): PlanetConfig =
        allPlanets.first { it.enabledInMeteoRush && it.isBoss }

    fun getById(id: String): PlanetConfig =
        byId[id] ?: error("Unknown planet id: $id")

    companion object {
        const val ASSET_PATH = "planets.json"

        fun fromAssets(context: Context): PlanetRepository {
            val planets = context.assets.open(ASSET_PATH).bufferedReader().use { reader ->
                PlanetJsonParser.parse(reader)
            }
            return PlanetRepository(planets)
        }
    }
}
