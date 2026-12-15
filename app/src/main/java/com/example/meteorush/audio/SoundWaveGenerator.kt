package com.example.meteorush.audio

import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates lightweight 16-bit mono PCM WAV files procedurally for SoundPool,
 * avoiding missing binary audio asset issues while preserving crisp sci-fi synth cues.
 */
object SoundWaveGenerator {
    private const val SAMPLE_RATE = 22050

    fun writeToneWav(
        target: File,
        startFreqHz: Double,
        endFreqHz: Double,
        durationSec: Double,
        volume: Double = 0.65,
        addHarmonic: Boolean = true,
        addNoise: Boolean = false
    ) {
        val sampleCount = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val pcm = ShortArray(sampleCount)
        var phase = 0.0
        var noiseSeed = 1234567

        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleCount.toDouble()
            val freq = startFreqHz + (endFreqHz - startFreqHz) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE

            val attack = (i / (SAMPLE_RATE * 0.008)).coerceAtMost(1.0)
            val decay = exp(-3.6 * t)
            val env = attack * decay

            var sample = sin(phase)
            if (addHarmonic) {
                sample = sample * 0.72 + sin(phase * 2.0) * 0.28
            }
            if (addNoise) {
                noiseSeed = noiseSeed * 1664525 + 1013904223
                val n = ((noiseSeed ushr 16) and 0x7FFF) / 16384.0 - 1.0
                sample = sample * 0.55 + n * 0.45
            }

            val scaled = (sample * env * volume * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i] = scaled.toShort()
        }

        target.writeBytes(encodeWav(pcm))
    }

    fun writeExplosionWav(
        target: File,
        durationSec: Double = 0.28,
        volume: Double = 0.78
    ) {
        val sampleCount = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val pcm = ShortArray(sampleCount)
        var lowPhase = 0.0
        var midPhase = 0.0
        var sparkPhase = 0.0
        var noiseSeed = 9876543

        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleCount.toDouble()
            val lowFreq = 220.0 * exp(-4.8 * t) + 48.0
            val midFreq = 520.0 * exp(-3.5 * t) + 110.0
            val sparkFreq = 1320.0 - 440.0 * t

            lowPhase += 2.0 * PI * lowFreq / SAMPLE_RATE
            midPhase += 2.0 * PI * midFreq / SAMPLE_RATE
            sparkPhase += 2.0 * PI * sparkFreq / SAMPLE_RATE

            noiseSeed = noiseSeed * 1664525 + 1013904223
            val noise = ((noiseSeed ushr 16) and 0x7FFF) / 16384.0 - 1.0

            val attack = (i / (SAMPLE_RATE * 0.004)).coerceAtMost(1.0)
            val boomEnv = attack * exp(-4.2 * t)
            val crackleEnv = attack * exp(-7.5 * t)
            val sparkEnv = if (t < 0.35) attack * exp(-9.0 * t) else 0.0

            val sample = (sin(lowPhase) * 0.50 + sin(midPhase) * 0.22) * boomEnv +
                noise * 0.45 * crackleEnv +
                sin(sparkPhase) * 0.18 * sparkEnv

            val scaled = (sample * volume * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i] = scaled.toShort()
        }

        target.writeBytes(encodeWav(pcm))
    }

    private fun encodeWav(samples: ShortArray): ByteArray {
        val dataSize = samples.size * 2
        val out = ByteArrayOutputStream(44 + dataSize)

        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(36 + dataSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16) // PCM chunk size
        writeShortLE(1) // PCM format
        writeShortLE(1) // Mono
        writeIntLE(SAMPLE_RATE)
        writeIntLE(SAMPLE_RATE * 2)
        writeShortLE(2) // Block align
        writeShortLE(16) // Bits per sample
        writeAscii("data")
        writeIntLE(dataSize)

        for (s in samples) {
            writeShortLE(s.toInt())
        }
        return out.toByteArray()
    }
}
