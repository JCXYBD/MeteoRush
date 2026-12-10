package com.example.meteorush

import com.example.meteorush.data.PlanetJsonParser
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.engine.model.MeteoType
import com.example.meteorush.engine.model.PhysicsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlanetCatalogTest {

    private fun loadRepository(): PlanetRepository {
        val candidates = listOf(
            File("src/main/assets/planets.json"),
            File("app/src/main/assets/planets.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
            ?: error("planets.json not found from cwd=${File(".").absolutePath}")
        val planets = PlanetJsonParser.parse(jsonFile.readText(Charsets.UTF_8))
        return PlanetRepository(planets)
    }

    @Test
    fun catalogContainsAll32PlanetsAndExactly15EnabledInMeteoRush() {
        val repo = loadRepository()
        val all = repo.getAllPlanets()
        assertEquals(32, all.size)

        val enabled = repo.getEnabledPlanets()
        assertEquals(15, enabled.size)

        val starters = repo.getStarterPlanets()
        assertEquals(5, starters.size)
        assertEquals(
            setOf("geolyte", "firim", "oleana", "anasaze", "grannest"),
            starters.map { it.id }.toSet()
        )

        val unlockables = repo.getUnlockableFeaturePlanets()
        assertEquals(9, unlockables.size)
        assertEquals(
            setOf(
                "freaze", "hevendor", "mekks", "gigagush",
                "layazero", "bavoom", "forte", "gravitas", "luna_luna"
            ),
            unlockables.map { it.id }.toSet()
        )

        val boss = repo.getBossPlanet()
        assertEquals("meteo", boss.id)
        assertTrue(boss.isBoss)
        assertFalse(boss.isStarter)
    }

    @Test
    fun allPlanetsHaveValidWeightsWidthsAndSpecialPhysicsModes() {
        val repo = loadRepository()
        val all = repo.getAllPlanets()

        all.forEach { planet ->
            planet.validate()
            assertTrue(planet.gridWidth in 7..11)
            assertEquals(12, planet.gridHeight)
            assertTrue(planet.spawnWeights.isNotEmpty())
            assertFalse(MeteoType.BURNT in planet.spawnWeights)
            assertTrue(planet.totalSpawnWeight > 0)
        }

        assertEquals(PhysicsMode.INSTANT_CLEAR, repo.getById("hevendor").physicsMode)
        assertEquals(PhysicsMode.ZERO_FIRST_IGNITION, repo.getById("gravitas").physicsMode)
        assertEquals(PhysicsMode.CONSTANT_VELOCITY, repo.getById("mekks").physicsMode)
        assertEquals(7.0f, repo.getById("mekks").fixedRiseCells, 0.001f)
        assertEquals(PhysicsMode.CONSTANT_VELOCITY, repo.getById("gigagush").physicsMode)
        assertEquals(9.0f, repo.getById("gigagush").fixedRiseCells, 0.001f)
        assertEquals(PhysicsMode.FIXED_DURATION_RISE, repo.getById("luna_luna").physicsMode)
        assertEquals(3.0f, repo.getById("luna_luna").fixedRiseSeconds, 0.001f)
    }
}
