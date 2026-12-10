package com.example.meteorush.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.meteorush.data.SaveRepository
import com.example.meteorush.engine.model.GameEvent

/**
 * Tiered haptic feedback controller (minSdk 29+):
 * - Primary ignition: 15ms light tap
 * - Secondary+ chain ignition / Air Dock: 30ms medium impact
 * - Screen clear / Stage clear / Planet Nova: double-pulse alert
 */
class HapticManager(
    context: Context,
    private val saveRepository: SaveRepository
) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun handleGameEvent(event: GameEvent) {
        if (!saveRepository.isHapticEnabled()) return
        when (event) {
            is GameEvent.Ignited -> {
                if (event.chain >= 2) vibrateOneShot(30L, 175) else vibrateOneShot(15L, 110)
            }
            is GameEvent.AirDocked -> vibrateOneShot(30L, 185)
            is GameEvent.ScreenCleared, is GameEvent.StageCleared -> vibratePattern(longArrayOf(0L, 25L, 45L, 45L))
            is GameEvent.PlanetNova -> vibratePattern(longArrayOf(0L, 60L, 50L, 90L))
            is GameEvent.DangerRecovered -> vibrateOneShot(20L, 140)
            is GameEvent.BlockLaunched, is GameEvent.DragCompleted -> Unit
        }
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
        } catch (_: SecurityException) {
            // Ignore if vibration permission denied
        }
    }

    private fun vibratePattern(timings: LongArray) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            vib.vibrate(VibrationEffect.createWaveform(timings, -1))
        } catch (_: SecurityException) {
            // Ignore if vibration permission denied
        }
    }
}
