package com.aakarna.app

import com.aakarna.app.audio.vad.EnergyThresholdVAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class EnergyThresholdVADTest {

    @Test
    fun testSilenceProducesMinimumDecibels() {
        val vad = EnergyThresholdVAD()
        val silence = ByteArray(1024) { 0 }

        val db = vad.calculateRmsDb(silence)
        assertEquals(-100.0f, db, 0.1f)
        assertFalse(vad.isSpeech(silence))
    }

    @Test
    fun testFullScaleSineWaveProducesNearZeroDecibels() {
        val vad = EnergyThresholdVAD(thresholdDb = -30f)
        val sampleRate = 16000
        val frequency = 440.0 // 440 Hz standard tone
        val sampleCount = 1600 // 100ms
        val pcm = ByteArray(sampleCount * 2)

        for (i in 0 until sampleCount) {
            val angle = 2.0 * Math.PI * i * frequency / sampleRate
            val sampleVal = (sin(angle) * 32000.0).toInt().toShort()

            val byteLow = (sampleVal.toInt() and 0xFF).toByte()
            val byteHigh = ((sampleVal.toInt() shr 8) and 0xFF).toByte()

            pcm[i * 2] = byteLow
            pcm[i * 2 + 1] = byteHigh
        }

        val db = vad.calculateRmsDb(pcm)
        // Full scale sine wave RMS is approx -3.01 dBFS
        assertTrue("Expected dB > -10 dBFS, got $db", db > -10.0f)
        assertTrue(vad.isSpeech(pcm))
    }

    @Test
    fun testThresholdGating() {
        val vad = EnergyThresholdVAD(thresholdDb = -20f)
        val lowEnergyPcm = ByteArray(1000)

        // Generate very faint 50 amplitude samples (~ -56 dBFS)
        for (i in 0 until 500) {
            lowEnergyPcm[i * 2] = 50
            lowEnergyPcm[i * 2 + 1] = 0
        }

        val isSpeech = vad.isSpeech(lowEnergyPcm)
        assertFalse("Low energy noise should not trigger speech", isSpeech)
    }
}
