package com.example.meteorush

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.example.meteorush.analytics.AnalyticsLogger
import com.example.meteorush.audio.AudioManager
import com.example.meteorush.audio.HapticManager
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.data.SaveRepository
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.ui.AppHost
import com.example.meteorush.ui.GameFragment
import com.example.meteorush.ui.MenuFragment
import com.example.meteorush.ui.PlanetCodexFragment
import com.example.meteorush.ui.SetupFragment
import java.io.File

class MainActivity : AppCompatActivity(), AppHost {

    override lateinit var planetRepository: PlanetRepository
    override lateinit var saveRepository: SaveRepository
    override lateinit var audioManager: AudioManager
    override lateinit var hapticManager: HapticManager
    override lateinit var analyticsLogger: AnalyticsLogger

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        planetRepository = PlanetRepository.fromAssets(this)
        saveRepository = SaveRepository.fromContext(
            context = this,
            allEnabledPlanetIds = planetRepository.getEnabledPlanets().map { it.id }.toSet()
        )
        audioManager = AudioManager(this, saveRepository)
        hapticManager = HapticManager(this, saveRepository)
        val analyticsFile = File(filesDir, "analytics/meteorush_events.jsonl")
        analyticsLogger = AnalyticsLogger(logFile = analyticsFile)

        if (savedInstanceState == null) {
            openMenu()
        }
    }

    override fun openMenu() {
        navigateTo(MenuFragment())
    }

    override fun openSetup(mode: GameMode) {
        navigateTo(SetupFragment.newInstance(mode))
    }

    override fun openCodex() {
        navigateTo(PlanetCodexFragment())
    }

    override fun startGame(mode: GameMode, homePlanetId: String, difficulty: Int, cpuLevel: Int) {
        navigateTo(GameFragment.newInstance(mode, homePlanetId, difficulty, cpuLevel))
    }

    private fun navigateTo(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }

    override fun onDestroy() {
        if (::audioManager.isInitialized) {
            audioManager.release()
        }
        super.onDestroy()
    }
}
