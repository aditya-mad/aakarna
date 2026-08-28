package com.aakarna.app.audio.vad

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Lightweight Voice Activity Detection (VAD) and RMS decibel calculator.
 * Operates on 16-bit Mono Linear PCM byte arrays with zero heap allocations.
 */
class EnergyThresholdVAD(
    @Volatile var thresholdDb: Float = -45.0f,
    @Volatile var isGatingEnabled: Boolean = false
) {
    /**
     * Calculates the Root Mean Square (RMS) decibel level (dBFS) for 16-bit PCM bytes.
     * Returned range is typically -100 dBFS (silence) to 0 dBFS (peak clipping).
     */
    fun calculateRmsDb(pcmBytes: ByteArray, offset: Int = 0, length: Int = pcmBytes.size): Float {
        val sampleCount = length / 2
        if (sampleCount <= 0) return -100.0f

        var sumSquares = 0.0
        var i = offset
        val end = offset + length - 1

        while (i < end) {
            // Little-endian 16-bit signed integer decoding
            val byteLow = pcmBytes[i].toInt() and 0xFF
            val byteHigh = pcmBytes[i + 1].toInt()
            val sample = (byteHigh shl 8) or byteLow
            sumSquares += (sample * sample).toDouble()
            i += 2
        }

        val rms = sqrt(sumSquares / sampleCount)
        if (rms <= 1.0) return -100.0f

        // Normalize relative to 16-bit max amplitude (32767)
        val normalizedRms = rms / 32767.0
        val db = 20.0 * log10(max(normalizedRms, 1e-5))
        return db.toFloat().coerceIn(-100.0f, 0.0f)
    }

    /**
     * Determines whether the given PCM frame contains detectable speech or energy above threshold.
     */
    fun isSpeech(pcmBytes: ByteArray, offset: Int = 0, length: Int = pcmBytes.size): Boolean {
        val db = calculateRmsDb(pcmBytes, offset, length)
        return db >= thresholdDb
    }
}
