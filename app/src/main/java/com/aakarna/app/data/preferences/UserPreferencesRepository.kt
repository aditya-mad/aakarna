package com.aakarna.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aakarna.app.audio.buffer.AudioProfile
import com.aakarna.app.audio.buffer.CallInterruptionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aakarna_preferences")

data class UserPreferences(
    val rollingWindowMinutes: Int = 10,
    val audioProfile: AudioProfile = AudioProfile.WHISPER,
    val isVadGatingEnabled: Boolean = false,
    val vadThresholdDb: Float = -45f,
    val callInterruptionMode: CallInterruptionMode = CallInterruptionMode.FREEZE_BUFFER,
    val autoPurgeDays: Int = 0, // 0 = disabled, 7, 30
    val autoPurgeMaxMb: Int = 0, // 0 = disabled, 1024 = 1 GB
    val isDarkTheme: Boolean? = null, // null = system default
    val useOledPureBlack: Boolean = true,
    val isHapticFeedbackEnabled: Boolean = true,
    val defaultRecordingFormat: String = "M4A" // "M4A", "WAV"
)

class UserPreferencesRepository(private val context: Context) {

    private object PreferencesKeys {
        val ROLLING_WINDOW_MINUTES = intPreferencesKey("rolling_window_minutes")
        val AUDIO_PROFILE_SAMPLE_RATE = intPreferencesKey("audio_profile_sample_rate")
        val VAD_GATING_ENABLED = booleanPreferencesKey("vad_gating_enabled")
        val VAD_THRESHOLD_DB = floatPreferencesKey("vad_threshold_db")
        val CALL_INTERRUPTION_MODE = stringPreferencesKey("call_interruption_mode")
        val AUTO_PURGE_DAYS = intPreferencesKey("auto_purge_days")
        val AUTO_PURGE_MAX_MB = intPreferencesKey("auto_purge_max_mb")
        val IS_DARK_THEME = stringPreferencesKey("is_dark_theme") // "SYSTEM", "LIGHT", "DARK"
        val OLED_PURE_BLACK = booleanPreferencesKey("oled_pure_black")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val DEFAULT_FORMAT = stringPreferencesKey("default_format")
    }

    val userPreferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { preferences ->
        val windowMinutes = preferences[PreferencesKeys.ROLLING_WINDOW_MINUTES] ?: 10
        val sampleRate = preferences[PreferencesKeys.AUDIO_PROFILE_SAMPLE_RATE] ?: 16000
        val profile = AudioProfile.fromSampleRate(sampleRate)
        val vadGating = preferences[PreferencesKeys.VAD_GATING_ENABLED] ?: false
        val vadThreshold = preferences[PreferencesKeys.VAD_THRESHOLD_DB] ?: -45f
        val callModeStr = preferences[PreferencesKeys.CALL_INTERRUPTION_MODE] ?: CallInterruptionMode.FREEZE_BUFFER.name
        val callMode = try {
            CallInterruptionMode.valueOf(callModeStr)
        } catch (e: Exception) {
            CallInterruptionMode.FREEZE_BUFFER
        }
        val purgeDays = preferences[PreferencesKeys.AUTO_PURGE_DAYS] ?: 0
        val purgeMaxMb = preferences[PreferencesKeys.AUTO_PURGE_MAX_MB] ?: 0
        val themeStr = preferences[PreferencesKeys.IS_DARK_THEME] ?: "SYSTEM"
        val isDark = when (themeStr) {
            "DARK" -> true
            "LIGHT" -> false
            else -> null
        }
        val oled = preferences[PreferencesKeys.OLED_PURE_BLACK] ?: true
        val haptics = preferences[PreferencesKeys.HAPTIC_FEEDBACK] ?: true
        val format = preferences[PreferencesKeys.DEFAULT_FORMAT] ?: "M4A"

        UserPreferences(
            rollingWindowMinutes = windowMinutes,
            audioProfile = profile,
            isVadGatingEnabled = vadGating,
            vadThresholdDb = vadThreshold,
            callInterruptionMode = callMode,
            autoPurgeDays = purgeDays,
            autoPurgeMaxMb = purgeMaxMb,
            isDarkTheme = isDark,
            useOledPureBlack = oled,
            isHapticFeedbackEnabled = haptics,
            defaultRecordingFormat = format
        )
    }

    suspend fun updateRollingWindowMinutes(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.ROLLING_WINDOW_MINUTES] = minutes
        }
    }

    suspend fun updateAudioProfile(profile: AudioProfile) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUDIO_PROFILE_SAMPLE_RATE] = profile.sampleRate
        }
    }

    suspend fun updateVadGating(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.VAD_GATING_ENABLED] = enabled
        }
    }

    suspend fun updateVadThreshold(thresholdDb: Float) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.VAD_THRESHOLD_DB] = thresholdDb
        }
    }

    suspend fun updateCallInterruptionMode(mode: CallInterruptionMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.CALL_INTERRUPTION_MODE] = mode.name
        }
    }

    suspend fun updateAutoPurgeDays(days: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_PURGE_DAYS] = days
        }
    }

    suspend fun updateAutoPurgeMaxMb(mb: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_PURGE_MAX_MB] = mb
        }
    }

    suspend fun updateDarkTheme(isDark: Boolean?) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_DARK_THEME] = when (isDark) {
                true -> "DARK"
                false -> "LIGHT"
                null -> "SYSTEM"
            }
        }
    }

    suspend fun updateOledPureBlack(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.OLED_PURE_BLACK] = enabled
        }
    }

    suspend fun updateHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.HAPTIC_FEEDBACK] = enabled
        }
    }

    suspend fun updateDefaultFormat(format: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_FORMAT] = format
        }
    }
}
