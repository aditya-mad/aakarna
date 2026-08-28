package com.aakarna.app.audio.buffer

/**
 * Operating mode of the Aakarna Audio Engine.
 */
enum class AudioEngineMode {
    /**
     * Retrospective Buffer Mode: Audio is held strictly in RAM circular buffer.
     * Zero flash storage I/O until the user explicitly saves.
     */
    RETROSPECTIVE,

    /**
     * Continuous Linear Mode: Audio streams directly to file until stopped.
     */
    CONTINUOUS
}

/**
 * Audio Quality profile presets.
 */
enum class AudioProfile(
    val title: String,
    val sampleRate: Int,
    val bitRate: Int,
    val channelCount: Int = 1,
    val description: String
) {
    WHISPER(
        title = "Whisper / Speech Optimized",
        sampleRate = 16000,
        bitRate = 24000,
        description = "16 kHz Mono, 24 kbps AAC. Ideal for AI transcription and maximum battery efficiency."
    ),
    STUDIO(
        title = "Studio Voice",
        sampleRate = 24000,
        bitRate = 32000,
        description = "24 kHz Mono, 32 kbps AAC. Richer tone with compact size."
    ),
    HIFI(
        title = "High Fidelity",
        sampleRate = 44100,
        bitRate = 64000,
        description = "44.1 kHz Mono, 64 kbps AAC. Full spectrum audio capture."
    );

    /**
     * Bytes per second for 16-bit Mono PCM.
     */
    val bytesPerSecond: Int
        get() = sampleRate * 2 * channelCount

    companion object {
        fun fromSampleRate(rate: Int): AudioProfile {
            return entries.find { it.sampleRate == rate } ?: WHISPER
        }
    }
}

/**
 * Call Interruption handling strategy.
 */
enum class CallInterruptionMode {
    FREEZE_BUFFER,
    INSERT_GAP_MARKER
}

/**
 * Live audio buffer status exported to UI and notifications.
 */
data class RollingBufferState(
    val isCapturing: Boolean = false,
    val isPaused: Boolean = false,
    val mode: AudioEngineMode = AudioEngineMode.RETROSPECTIVE,
    val currentDurationMs: Long = 0L,
    val maxDurationMs: Long = 10 * 60 * 1000L, // 10 minutes default
    val allocatedBytes: Int = 0,
    val usedBytes: Int = 0,
    val fillFraction: Float = 0f,
    val currentDecibels: Float = -100f,
    val isSpeechDetected: Boolean = false,
    val activeProfile: AudioProfile = AudioProfile.WHISPER,
    val continuousDurationMs: Long = 0L
) {
    val usedMemoryFormatted: String
        get() {
            val mb = usedBytes / (1024.0 * 1024.0)
            return String.format("%.1f MB", mb)
        }

    val allocatedMemoryFormatted: String
        get() {
            val mb = allocatedBytes / (1024.0 * 1024.0)
            return String.format("%.1f MB", mb)
        }

    val currentDurationFormatted: String
        get() {
            val totalSecs = (if (mode == AudioEngineMode.CONTINUOUS) continuousDurationMs else currentDurationMs) / 1000
            val mins = totalSecs / 60
            val secs = totalSecs % 60
            return String.format("%02d:%02d", mins, secs)
        }

    val maxDurationFormatted: String
        get() {
            val mins = maxDurationMs / 60000
            return "${mins}m"
        }
}
