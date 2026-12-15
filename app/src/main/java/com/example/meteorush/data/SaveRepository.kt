package com.example.meteorush.data

import android.content.Context
import android.content.SharedPreferences
import com.example.meteorush.engine.model.GameMode

interface KeyValueStore {
    fun getStringSet(key: String): Set<String>?
    fun putStringSet(key: String, value: Set<String>)
    fun getLong(key: String, defaultValue: Long): Long
    fun putLong(key: String, value: Long)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

class SharedPrefsKeyValueStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getStringSet(key: String): Set<String>? = prefs.getStringSet(key, null)?.toSet()

    override fun putStringSet(key: String, value: Set<String>) {
        prefs.edit().putStringSet(key, value.toSet()).apply()
    }

    override fun getLong(key: String, defaultValue: Long): Long = prefs.getLong(key, defaultValue)

    override fun putLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }
}

class SaveRepository(
    private val store: KeyValueStore,
    private val defaultStarterIds: Set<String> = DEFAULT_STARTER_IDS
) {
    fun getUnlockedPlanetIds(): Set<String> {
        val saved = store.getStringSet(KEY_UNLOCKED_PLANETS).orEmpty()
        return defaultStarterIds + saved
    }

    fun isPlanetUnlocked(planetId: String): Boolean = planetId in getUnlockedPlanetIds()

    fun unlockPlanets(planetIds: Collection<String>): Set<String> {
        val current = getUnlockedPlanetIds()
        val newlyUnlocked = planetIds.filter { it !in current }.toSet()
        if (newlyUnlocked.isNotEmpty()) {
            store.putStringSet(KEY_UNLOCKED_PLANETS, current + newlyUnlocked)
        }
        return newlyUnlocked
    }

    fun getHighScore(mode: GameMode, planetId: String, difficulty: Int): Long {
        return store.getLong(highScoreKey(mode, planetId, difficulty), 0L)
    }

    fun recordHighScore(mode: GameMode, planetId: String, difficulty: Int, score: Long): Boolean {
        val key = highScoreKey(mode, planetId, difficulty)
        val existing = store.getLong(key, 0L)
        if (score > existing) {
            store.putLong(key, score)
            return true
        }
        return false
    }

    fun isStoryClearedOnce(): Boolean = store.getBoolean(KEY_STORY_CLEARED_ONCE, false)

    fun markStoryClearedOnce() {
        store.putBoolean(KEY_STORY_CLEARED_ONCE, true)
    }

    fun isSoundEnabled(): Boolean = store.getBoolean(KEY_SOUND_ENABLED, true)

    fun setSoundEnabled(enabled: Boolean) {
        store.putBoolean(KEY_SOUND_ENABLED, enabled)
    }

    fun isHapticEnabled(): Boolean = store.getBoolean(KEY_HAPTIC_ENABLED, true)

    fun setHapticEnabled(enabled: Boolean) {
        store.putBoolean(KEY_HAPTIC_ENABLED, enabled)
    }

    private fun highScoreKey(mode: GameMode, planetId: String, difficulty: Int): String =
        "high_score_${mode.name.lowercase()}_${planetId}_d${difficulty}"

    companion object {
        private const val PREFS_NAME = "meteorush_save_v1"
        private const val KEY_UNLOCKED_PLANETS = "unlocked_planet_ids"
        private const val KEY_STORY_CLEARED_ONCE = "story_cleared_once"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_HAPTIC_ENABLED = "haptic_enabled"

        const val DEV_UNLOCK_ALL_PLANETS = true
        val DEFAULT_STARTER_IDS = setOf("geolyte", "firim", "oleana", "anasaze", "grannest")

        fun fromContext(
            context: Context,
            allEnabledPlanetIds: Set<String> = DEFAULT_STARTER_IDS
        ): SaveRepository {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val starters = if (DEV_UNLOCK_ALL_PLANETS) allEnabledPlanetIds else DEFAULT_STARTER_IDS
            return SaveRepository(SharedPrefsKeyValueStore(prefs), defaultStarterIds = starters)
        }
    }
}
