package com.aakarna.app.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aakarna.app.audio.AudioCaptureService
import com.aakarna.app.audio.buffer.AudioEngineMode
import com.aakarna.app.audio.buffer.RollingBufferState
import com.aakarna.app.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AudioViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepo = UserPreferencesRepository(application)
    val preferencesFlow = preferencesRepo.userPreferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = com.aakarna.app.data.preferences.UserPreferences()
    )

    val bufferState: StateFlow<RollingBufferState> = AudioCaptureService.bufferStateFlow

    fun toggleSentry() {
        val context = getApplication<Application>()
        if (bufferState.value.isCapturing) {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_STOP_SERVICE
            }
            context.startService(intent)
        } else {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_START_RETROSPECTIVE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    fun startContinuousMode() {
        val context = getApplication<Application>()
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START_CONTINUOUS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun saveBuffer() {
        val context = getApplication<Application>()
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_SAVE_BUFFER
        }
        context.startService(intent)
    }

    fun switchMode() {
        val context = getApplication<Application>()
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_SWITCH_MODE
        }
        context.startService(intent)
    }

    fun setRollingWindowMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesRepo.updateRollingWindowMinutes(minutes)
        }
    }
}
