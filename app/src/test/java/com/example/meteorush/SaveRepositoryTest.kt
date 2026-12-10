package com.example.meteorush

import com.example.meteorush.data.KeyValueStore
import com.example.meteorush.data.SaveRepository
import com.example.meteorush.engine.model.GameMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveRepositoryTest {

    private class InMemoryStore : KeyValueStore {
        private val sets = mutableMapOf<String, Set<String>>()
        private val longs = mutableMapOf<String, Long>()
        private val bools = mutableMapOf<String, Boolean>()

        override fun getStringSet(key: String): Set<String>? = sets[key]
        override fun putStringSet(key: String, value: Set<String>) {
            sets[key] = value.toSet()
        }

        override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue
        override fun putLong(key: String, value: Long) {
            longs[key] = value
        }

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean = bools[key] ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) {
            bools[key] = value
        }
    }

    @Test
    fun startersAreUnlockedByDefaultAndNewUnlocksPersist() {
        val repo = SaveRepository(InMemoryStore())

        assertEquals(SaveRepository.DEFAULT_STARTER_IDS, repo.getUnlockedPlanetIds())
        assertTrue(repo.isPlanetUnlocked("geolyte"))
        assertFalse(repo.isPlanetUnlocked("meteo"))

        val newlyUnlocked = repo.unlockPlanets(listOf("geolyte", "gravitas", "meteo"))
        assertEquals(setOf("gravitas", "meteo"), newlyUnlocked)
        assertTrue(repo.isPlanetUnlocked("gravitas"))
        assertTrue(repo.isPlanetUnlocked("meteo"))

        val repeatUnlock = repo.unlockPlanets(listOf("meteo"))
        assertTrue(repeatUnlock.isEmpty())
    }

    @Test
    fun highScoresKeepMaximumPerModePlanetAndDifficulty() {
        val repo = SaveRepository(InMemoryStore())

        assertEquals(0L, repo.getHighScore(GameMode.ENDLESS, "geolyte", 2))
        assertTrue(repo.recordHighScore(GameMode.ENDLESS, "geolyte", 2, 12_500L))
        assertFalse(repo.recordHighScore(GameMode.ENDLESS, "geolyte", 2, 10_000L))
        assertEquals(12_500L, repo.getHighScore(GameMode.ENDLESS, "geolyte", 2))
        assertEquals(0L, repo.getHighScore(GameMode.STORY, "geolyte", 2))

        assertTrue(repo.isSoundEnabled())
        repo.setSoundEnabled(false)
        assertFalse(repo.isSoundEnabled())
    }
}
