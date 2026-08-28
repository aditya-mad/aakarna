package com.aakarna.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aakarna.app.audio.buffer.AudioProfile
import com.aakarna.app.audio.buffer.CallInterruptionMode
import com.aakarna.app.data.preferences.UserPreferences
import com.aakarna.app.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = UserPreferencesRepository(application)

    val userPreferences: StateFlow<UserPreferences> = repository.userPreferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserPreferences()
    )

    fun updateRollingWindowMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.updateRollingWindowMinutes(minutes)
        }
    }

    fun updateAudioProfile(profile: AudioProfile) {
        viewModelScope.launch {
            repository.updateAudioProfile(profile)
        }
    }

    fun updateVadGating(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVadGating(enabled)
        }
    }

    fun updateVadThreshold(thresholdDb: Float) {
        viewModelScope.launch {
            repository.updateVadThreshold(thresholdDb)
        }
    }

    fun updateCallInterruptionMode(mode: CallInterruptionMode) {
        viewModelScope.launch {
            repository.updateCallInterruptionMode(mode)
        }
    }

    fun updateAutoPurgeDays(days: Int) {
        viewModelScope.launch {
            repository.updateAutoPurgeDays(days)
        }
    }

    fun updateAutoPurgeMaxMb(mb: Int) {
        viewModelScope.launch {
            repository.updateAutoPurgeMaxMb(mb)
        }
    }

    fun updateDarkTheme(isDark: Boolean?) {
        viewModelScope.launch {
            repository.updateDarkTheme(isDark)
        }
    }

    fun updateOledPureBlack(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateOledPureBlack(enabled)
        }
    }

    fun updateHapticFeedback(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateHapticFeedback(enabled)
        }
    }

    fun updateDefaultFormat(format: String) {
        viewModelScope.launch {
            repository.updateDefaultFormat(format)
        }
    }
}
