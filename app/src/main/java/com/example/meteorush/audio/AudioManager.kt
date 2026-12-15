package com.example.meteorush.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.meteorush.data.SaveRepository
import com.example.meteorush.engine.model.GameEvent
import java.io.File

/**
 * Low-latency SoundPool manager with pitch-ascending chain ignition feedback
 * (rate climbs 1.00 -> 1.06 -> 1.12 -> 1.20 -> 1.33 -> 1.50 across consecutive chains).
 */
class AudioManager(
    context: Context,
    private val saveRepository: SaveRepository
) {
    private val soundPool: SoundPool
    private val soundIds = mutableMapOf<Cue, Int>()
    private var lastLaunchPlayMs: Long = 0L

    enum class Cue {
        CLICK,
        IGNITION,
        AIR_DOCK,
        LAUNCH,
        SCREEN_CLEAR,
        DANGER_SAVED,
        STAGE_CLEAR,
        NOVA
    }

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(attrs)
            .build()

        val dir = File(context.cacheDir, "meteorush_sfx").apply { mkdirs() }
        loadCue(dir, Cue.CLICK, 660.0, 880.0, 0.06, 0.45, addHarmonic = false, addNoise = false)
        loadCue(dir, Cue.IGNITION, 330.0, 620.0, 0.19, 0.72, addHarmonic = true, addNoise = true)
        loadCue(dir, Cue.AIR_DOCK, 523.25, 1046.5, 0.24, 0.75, addHarmonic = true, addNoise = false)
        loadExplosionCue(dir, Cue.LAUNCH, "launch_boom_v2.wav", 0.28, 0.78)
        loadCue(dir, Cue.SCREEN_CLEAR, 523.25, 1567.98, 0.45, 0.80, addHarmonic = true, addNoise = false)
        loadCue(dir, Cue.DANGER_SAVED, 587.33, 880.0, 0.18, 0.65, addHarmonic = true, addNoise = false)
        loadCue(dir, Cue.STAGE_CLEAR, 440.0, 1318.5, 0.42, 0.80, addHarmonic = true, addNoise = false)
        loadCue(dir, Cue.NOVA, 210.0, 65.0, 0.55, 0.85, addHarmonic = true, addNoise = true)
    }

    private fun loadCue(
        dir: File,
        cue: Cue,
        startHz: Double,
        endHz: Double,
        durationSec: Double,
        volume: Double,
        addHarmonic: Boolean,
        addNoise: Boolean
    ) {
        val file = File(dir, "${cue.name.lowercase()}.wav")
        if (!file.exists()) {
            SoundWaveGenerator.writeToneWav(
                target = file,
                startFreqHz = startHz,
                endFreqHz = endHz,
                durationSec = durationSec,
                volume = volume,
                addHarmonic = addHarmonic,
                addNoise = addNoise
            )
        }
        soundIds[cue] = soundPool.load(file.absolutePath, 1)
    }

    private fun loadExplosionCue(
        dir: File,
        cue: Cue,
        filename: String,
        durationSec: Double,
        volume: Double
    ) {
        val file = File(dir, filename)
        if (!file.exists()) {
            SoundWaveGenerator.writeExplosionWav(file, durationSec = durationSec, volume = volume)
        }
        soundIds[cue] = soundPool.load(file.absolutePath, 1)
    }

    fun playClick() = play(Cue.CLICK, volume = 0.55f, rate = 1.0f)

    fun handleGameEvent(event: GameEvent) {
        when (event) {
            is GameEvent.Ignited -> {
                val rate = rateForChain(event.chain)
                play(Cue.IGNITION, volume = 0.85f, rate = rate)
            }

            is GameEvent.AirDocked -> {
                val rate = rateForChain(event.mergedChain)
                play(Cue.AIR_DOCK, volume = 0.90f, rate = rate)
            }

            is GameEvent.BlockLaunched -> {
                val now = System.currentTimeMillis()
                if (now - lastLaunchPlayMs >= 55L) {
                    lastLaunchPlayMs = now
                    val rate = (0.95f + (event.comboLaunched.coerceAtMost(12) * 0.025f)).coerceAtMost(1.35f)
                    play(Cue.LAUNCH, volume = 0.78f, rate = rate)
                }
            }

            is GameEvent.ScreenCleared -> play(Cue.SCREEN_CLEAR, volume = 0.95f, rate = 1.0f)
            is GameEvent.DangerRecovered -> play(Cue.DANGER_SAVED, volume = 0.80f, rate = 1.0f)
            is GameEvent.StageCleared -> play(Cue.STAGE_CLEAR, volume = 0.95f, rate = 1.0f)
            is GameEvent.PlanetNova -> play(Cue.NOVA, volume = 0.95f, rate = 1.0f)
            is GameEvent.DragCompleted -> Unit
        }
    }

    private fun play(cue: Cue, volume: Float, rate: Float) {
        if (!saveRepository.isSoundEnabled()) return
        val id = soundIds[cue] ?: return
        soundPool.play(id, volume, volume, 1, 0, rate.coerceIn(0.5f, 2.0f))
    }

    fun release() {
        soundPool.release()
    }

    companion object {
        private val CHAIN_RATES = floatArrayOf(1.00f, 1.06f, 1.12f, 1.20f, 1.33f, 1.50f, 1.68f)

        fun rateForChain(chain: Int): Float {
            val idx = (chain - 1).coerceIn(0, CHAIN_RATES.lastIndex)
            return CHAIN_RATES[idx]
        }
    }
}
