package com.example.meteorush.ui

import com.example.meteorush.analytics.AnalyticsLogger
import com.example.meteorush.audio.AudioManager
import com.example.meteorush.audio.HapticManager
import com.example.meteorush.data.PlanetRepository
import com.example.meteorush.data.SaveRepository
import com.example.meteorush.engine.model.GameMode

interface AppHost {
    val planetRepository: PlanetRepository
    val saveRepository: SaveRepository
    val audioManager: AudioManager
    val hapticManager: HapticManager
    val analyticsLogger: AnalyticsLogger

    fun openMenu()
    fun openSetup(mode: GameMode)
    fun openCodex()
    fun startGame(mode: GameMode, homePlanetId: String, difficulty: Int, cpuLevel: Int)
}
