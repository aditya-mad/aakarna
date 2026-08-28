package com.aakarna.app.audio

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.widget.Toast
import com.aakarna.app.audio.buffer.AudioEngineMode
import com.aakarna.app.audio.buffer.AudioProfile
import com.aakarna.app.audio.buffer.ByteArrayRingBuffer
import com.aakarna.app.audio.buffer.RollingBufferState
import com.aakarna.app.audio.encoder.MediaCodecEncoder
import com.aakarna.app.audio.encoder.WavEncoder
import com.aakarna.app.audio.vad.EnergyThresholdVAD
import com.aakarna.app.data.db.AakarnaDatabase
import com.aakarna.app.data.entity.RecordingEntity
import com.aakarna.app.data.preferences.UserPreferences
import com.aakarna.app.data.preferences.UserPreferencesRepository
import com.aakarna.app.service.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground Audio Capture Engine for Project Aakarna.
 * Executes low-overhead PCM audio recording loops in both Retrospective (RAM Ring-Buffer)
 * and Continuous Linear modes.
 */
class AudioCaptureService : Service(), AudioFocusHandler.AudioFocusListener {

    companion object {
        private const val TAG = "AudioCaptureService"

        const val ACTION_START_RETROSPECTIVE = "com.aakarna.app.ACTION_START_RETROSPECTIVE"
        const val ACTION_START_CONTINUOUS = "com.aakarna.app.ACTION_START_CONTINUOUS"
        const val ACTION_SAVE_BUFFER = "com.aakarna.app.ACTION_SAVE_BUFFER"
        const val ACTION_SWITCH_MODE = "com.aakarna.app.ACTION_SWITCH_MODE"
        const val ACTION_STOP_SERVICE = "com.aakarna.app.ACTION_STOP_SERVICE"

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        private val _bufferStateFlow = MutableStateFlow(RollingBufferState())
        val bufferStateFlow: StateFlow<RollingBufferState> = _bufferStateFlow.asStateFlow()

        private val _toastEventFlow = MutableStateFlow<String?>(null)
        val toastEventFlow: StateFlow<String?> = _toastEventFlow.asStateFlow()
    }

    private val serviceScope = CoroutineScope(Dispatchers.Default + Job())
    private var recordJob: Job? = null
    private var uiUpdateJob: Job? = null

    private lateinit var notificationHelper: NotificationHelper
    private lateinit var audioFocusHandler: AudioFocusHandler
    private lateinit var preferencesRepo: UserPreferencesRepository
    private lateinit var database: AakarnaDatabase

    private var wakeLock: PowerManager.WakeLock? = null
    private var ringBuffer = ByteArrayRingBuffer(19200000) // ~10 min 16kHz mono default
    private val vad = EnergyThresholdVAD()

    private var currentPreferences = UserPreferences()
    private var audioRecord: AudioRecord? = null
    private var minBufferSize = 0

    @Volatile
    private var isRecordingLoopActive = false
    @Volatile
    private var isYieldedDueToFocus = false
    private var currentMode = AudioEngineMode.RETROSPECTIVE

    // Continuous mode file streaming state
    private var continuousTempFile: File? = null
    private var continuousOutputStream: FileOutputStream? = null
    private var continuousStartTimeMs = 0L
    private var continuousRecordedBytes = 0L

    override fun onCreate() {
        super.onCreate()
        notificationHelper = NotificationHelper(this)
        audioFocusHandler = AudioFocusHandler(this, this)
        preferencesRepo = UserPreferencesRepository(this)
        database = AakarnaDatabase.getDatabase(this)

        acquireWakeLock()
        audioFocusHandler.register()

        serviceScope.launch {
            preferencesRepo.userPreferencesFlow.collect { prefs ->
                val oldPrefs = currentPreferences
                currentPreferences = prefs
                vad.thresholdDb = prefs.vadThresholdDb
                vad.isGatingEnabled = prefs.isVadGatingEnabled

                // If window or sample rate changed, recalculate buffer size
                if (oldPrefs.rollingWindowMinutes != prefs.rollingWindowMinutes ||
                    oldPrefs.audioProfile != prefs.audioProfile
                ) {
                    val bytesPerSec = prefs.audioProfile.bytesPerSecond
                    val targetCapacity = prefs.rollingWindowMinutes * 60 * bytesPerSec
                    ringBuffer.resize(targetCapacity)
                    updateState()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_RETROSPECTIVE

        when (action) {
            ACTION_START_RETROSPECTIVE -> {
                startForegroundWithNotification()
                currentMode = AudioEngineMode.RETROSPECTIVE
                startAudioCapture()
            }
            ACTION_START_CONTINUOUS -> {
                startForegroundWithNotification()
                currentMode = AudioEngineMode.CONTINUOUS
                startAudioCapture()
            }
            ACTION_SAVE_BUFFER -> {
                saveCurrentBuffer()
            }
            ACTION_SWITCH_MODE -> {
                switchEngineMode()
            }
            ACTION_STOP_SERVICE -> {
                stopSelfAndCleanUp()
            }
        }

        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        isServiceRunning = true
        val initialNotification = notificationHelper.buildNotification(_bufferStateFlow.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NotificationHelper.NOTIFICATION_ID, initialNotification)
        }
    }

    private fun startAudioCapture() {
        if (isRecordingLoopActive) return

        recordJob?.cancel()
        recordJob = serviceScope.launch {
            runAudioCaptureLoop()
        }

        startUiUpdateLoop()
    }

    private suspend fun runAudioCaptureLoop() = withContext(Dispatchers.IO) {
        val profile = currentPreferences.audioProfile
        val sampleRate = profile.sampleRate
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT

        minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        val readBufferSize = maxOf(minBufferSize, 2048)

        // Initialize RAM ring buffer capacity
        val targetCapacity = currentPreferences.rollingWindowMinutes * 60 * profile.bytesPerSecond
        ringBuffer.resize(targetCapacity)

        if (currentMode == AudioEngineMode.CONTINUOUS) {
            setupContinuousStream()
        }

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                readBufferSize * 2
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed")
                return@withContext
            }

            audioRecord?.startRecording()
            isRecordingLoopActive = true

            val pcmBuffer = ByteArray(readBufferSize)

            while (isActive && isRecordingLoopActive) {
                if (isYieldedDueToFocus) {
                    delay(100)
                    continue
                }

                val bytesRead = audioRecord?.read(pcmBuffer, 0, pcmBuffer.size) ?: -1

                if (bytesRead > 0) {
                    // Compute VAD energy
                    val db = vad.calculateRmsDb(pcmBuffer, 0, bytesRead)
                    val isSpeech = db >= currentPreferences.vadThresholdDb

                    val shouldWrite = if (currentPreferences.isVadGatingEnabled) isSpeech else true

                    if (shouldWrite) {
                        if (currentMode == AudioEngineMode.RETROSPECTIVE) {
                            ringBuffer.write(pcmBuffer, 0, bytesRead)
                        } else {
                            continuousOutputStream?.write(pcmBuffer, 0, bytesRead)
                            continuousRecordedBytes += bytesRead
                        }
                    }

                    // Update live decibels in state
                    _bufferStateFlow.value = _bufferStateFlow.value.copy(
                        currentDecibels = db,
                        isSpeechDetected = isSpeech
                    )
                } else if (bytesRead == AudioRecord.ERROR_INVALID_OPERATION || bytesRead == AudioRecord.ERROR_BAD_VALUE) {
                    Log.e(TAG, "AudioRecord read error: $bytesRead")
                    delay(50)
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "AudioRecord permission missing: ${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord loop exception: ${e.message}", e)
        } finally {
            releaseAudioRecord()
        }
    }

    private fun startUiUpdateLoop() {
        uiUpdateJob?.cancel()
        uiUpdateJob = serviceScope.launch {
            while (isActive) {
                updateState()
                notificationHelper.updateNotification(_bufferStateFlow.value)
                delay(1000)
            }
        }
    }

    private fun updateState() {
        val profile = currentPreferences.audioProfile
        val bytesPerSec = profile.bytesPerSecond
        val maxDurationMs = currentPreferences.rollingWindowMinutes * 60 * 1000L

        val usedBytes = ringBuffer.usedBytes
        val durationMs = if (bytesPerSec > 0) (usedBytes.toLong() * 1000L / bytesPerSec) else 0L

        val continuousDurationMs = if (currentMode == AudioEngineMode.CONTINUOUS && continuousStartTimeMs > 0) {
            System.currentTimeMillis() - continuousStartTimeMs
        } else 0L

        _bufferStateFlow.value = _bufferStateFlow.value.copy(
            isCapturing = isRecordingLoopActive,
            isPaused = isYieldedDueToFocus,
            mode = currentMode,
            currentDurationMs = minOf(durationMs, maxDurationMs),
            maxDurationMs = maxDurationMs,
            allocatedBytes = ringBuffer.capacity,
            usedBytes = usedBytes,
            fillFraction = ringBuffer.fillFraction,
            activeProfile = profile,
            continuousDurationMs = continuousDurationMs
        )
    }

    private fun setupContinuousStream() {
        continuousStartTimeMs = System.currentTimeMillis()
        continuousRecordedBytes = 0L
        val tempDir = File(cacheDir, "temp_recordings").apply { mkdirs() }
        val tempFile = File(tempDir, "temp_continuous_${System.currentTimeMillis()}.pcm")
        continuousTempFile = tempFile
        continuousOutputStream = FileOutputStream(tempFile)
    }

    private fun switchEngineMode() {
        serviceScope.launch {
            if (currentMode == AudioEngineMode.RETROSPECTIVE) {
                // Switch to Continuous
                currentMode = AudioEngineMode.CONTINUOUS
                setupContinuousStream()
                vibrate(50)
                emitToast("Switched to Continuous Mode")
            } else {
                // Save continuous recording first if any
                saveContinuousRecording()
                currentMode = AudioEngineMode.RETROSPECTIVE
                vibrate(50)
                emitToast("Switched to Rolling Sentry Mode")
            }
            updateState()
            notificationHelper.updateNotification(_bufferStateFlow.value)
        }
    }

    private fun saveCurrentBuffer() {
        serviceScope.launch(Dispatchers.IO) {
            if (currentMode == AudioEngineMode.RETROSPECTIVE) {
                val pcmSnapshot = ringBuffer.snapshot()
                if (pcmSnapshot.isEmpty()) {
                    emitToast("Buffer is empty, nothing to save yet")
                    return@launch
                }

                val profile = currentPreferences.audioProfile
                val durationMs = (pcmSnapshot.size.toLong() * 1000L) / profile.bytesPerSecond
                val timestamp = System.currentTimeMillis()
                val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                val dateStr = dateFormat.format(Date(timestamp))
                val title = "Capture $dateStr"

                val recordingsDir = File(filesDir, "recordings").apply { mkdirs() }
                val isM4a = currentPreferences.defaultRecordingFormat == "M4A"
                val extension = if (isM4a) "m4a" else "wav"
                val outputFile = File(recordingsDir, "Aakarna_${dateStr}.$extension")

                val success = if (isM4a) {
                    val encoder = MediaCodecEncoder(
                        sampleRate = profile.sampleRate,
                        bitRate = profile.bitRate,
                        channelCount = profile.channelCount
                    )
                    encoder.encodePcmToM4a(pcmSnapshot, outputFile)
                } else {
                    WavEncoder.encodePcmToWav(
                        pcmData = pcmSnapshot,
                        outputFile = outputFile,
                        sampleRate = profile.sampleRate,
                        channelCount = profile.channelCount
                    )
                }

                if (success && outputFile.exists()) {
                    val entity = RecordingEntity(
                        title = title,
                        filePath = outputFile.absolutePath,
                        durationMs = durationMs,
                        sizeBytes = outputFile.length(),
                        format = extension.uppercase(),
                        mode = "RETROSPECTIVE",
                        sampleRate = profile.sampleRate,
                        tags = "#Retrospective",
                        notes = "Captured from ${currentPreferences.rollingWindowMinutes} min rolling buffer",
                        createdAt = timestamp
                    )
                    database.recordingDao().insert(entity)
                    checkAutoPurge()
                    vibrate(100)
                    emitToast("Saved: $title (${entity.durationFormatted})")
                } else {
                    emitToast("Failed to encode audio capture")
                }
            } else {
                saveContinuousRecording()
            }
        }
    }

    private suspend fun saveContinuousRecording() = withContext(Dispatchers.IO) {
        continuousOutputStream?.flush()
        continuousOutputStream?.close()
        continuousOutputStream = null

        val tempFile = continuousTempFile
        if (tempFile == null || !tempFile.exists() || tempFile.length() == 0L) {
            setupContinuousStream()
            return@withContext
        }

        val profile = currentPreferences.audioProfile
        val pcmData = tempFile.readBytes()
        tempFile.delete()

        val durationMs = (pcmData.size.toLong() * 1000L) / profile.bytesPerSecond
        val timestamp = System.currentTimeMillis()
        val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val dateStr = dateFormat.format(Date(timestamp))
        val title = "Continuous $dateStr"

        val recordingsDir = File(filesDir, "recordings").apply { mkdirs() }
        val isM4a = currentPreferences.defaultRecordingFormat == "M4A"
        val extension = if (isM4a) "m4a" else "wav"
        val outputFile = File(recordingsDir, "Aakarna_Continuous_${dateStr}.$extension")

        val success = if (isM4a) {
            val encoder = MediaCodecEncoder(
                sampleRate = profile.sampleRate,
                bitRate = profile.bitRate,
                channelCount = profile.channelCount
            )
            encoder.encodePcmToM4a(pcmData, outputFile)
        } else {
            WavEncoder.encodePcmToWav(
                pcmData = pcmData,
                outputFile = outputFile,
                sampleRate = profile.sampleRate,
                channelCount = profile.channelCount
            )
        }

        if (success && outputFile.exists()) {
            val entity = RecordingEntity(
                title = title,
                filePath = outputFile.absolutePath,
                durationMs = durationMs,
                sizeBytes = outputFile.length(),
                format = extension.uppercase(),
                mode = "CONTINUOUS",
                sampleRate = profile.sampleRate,
                tags = "#Continuous",
                notes = "Continuous recording session",
                createdAt = timestamp
            )
            database.recordingDao().insert(entity)
            checkAutoPurge()
            vibrate(100)
            emitToast("Saved: $title (${entity.durationFormatted})")
        }

        setupContinuousStream()
    }

    private suspend fun checkAutoPurge() {
        val purgeDays = currentPreferences.autoPurgeDays
        val purgeMaxMb = currentPreferences.autoPurgeMaxMb

        if (purgeDays > 0) {
            val cutoff = System.currentTimeMillis() - (purgeDays * 24 * 60 * 60 * 1000L)
            database.recordingDao().deleteOlderThan(cutoff)
        }

        if (purgeMaxMb > 0) {
            val maxBytes = purgeMaxMb * 1024L * 1024L
            val allRecordings = database.recordingDao().getAllRecordingsSync()
            var currentTotal = allRecordings.sumOf { it.sizeBytes }

            for (recording in allRecordings) {
                if (currentTotal <= maxBytes) break
                val file = File(recording.filePath)
                if (file.exists()) file.delete()
                database.recordingDao().delete(recording)
                currentTotal -= recording.sizeBytes
            }
        }
    }

    private fun emitToast(message: String) {
        serviceScope.launch(Dispatchers.Main) {
            _toastEventFlow.value = message
            Toast.makeText(this@AudioCaptureService, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun vibrate(ms: Long) {
        if (!currentPreferences.isHapticFeedbackEnabled) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                @Suppress("DEPRECATION")
                vibrator?.vibrate(ms)
            }
        } catch (ignored: Exception) {}
    }

    override fun onYieldMicrophone(reason: String) {
        Log.d(TAG, "Yielding microphone: $reason")
        isYieldedDueToFocus = true
        updateState()
        notificationHelper.updateNotification(_bufferStateFlow.value)
    }

    override fun onResumeMicrophone() {
        Log.d(TAG, "Resuming microphone capture")
        isYieldedDueToFocus = false
        updateState()
        notificationHelper.updateNotification(_bufferStateFlow.value)
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Aakarna::AudioCaptureWakeLock"
        ).apply {
            acquire(24 * 60 * 60 * 1000L) // 24 hours max
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
        wakeLock = null
    }

    private fun releaseAudioRecord() {
        try {
            audioRecord?.stop()
        } catch (ignored: Exception) {}
        try {
            audioRecord?.release()
        } catch (ignored: Exception) {}
        audioRecord = null
    }

    private fun stopSelfAndCleanUp() {
        isRecordingLoopActive = false
        isServiceRunning = false
        recordJob?.cancel()
        uiUpdateJob?.cancel()

        if (currentMode == AudioEngineMode.CONTINUOUS && continuousOutputStream != null) {
            serviceScope.launch {
                saveContinuousRecording()
            }
        }

        releaseAudioRecord()
        releaseWakeLock()
        audioFocusHandler.unregister()

        _bufferStateFlow.value = _bufferStateFlow.value.copy(
            isCapturing = false,
            isPaused = false,
            currentDecibels = -100f
        )

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopSelfAndCleanUp()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
