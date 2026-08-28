package com.aakarna.app.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aakarna.app.data.db.AakarnaDatabase
import com.aakarna.app.data.entity.RecordingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = AakarnaDatabase.getDatabase(application).recordingDao()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedTag = MutableStateFlow("#All")
    val selectedTag: StateFlow<String> = _selectedTag.asStateFlow()

    private val _activeRecording = MutableStateFlow<RecordingEntity?>(null)
    val activeRecording: StateFlow<RecordingEntity?> = _activeRecording.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var progressTrackerJob: Job? = null

    val allRecordings: StateFlow<List<RecordingEntity>> = combine(
        _searchQuery,
        _selectedTag
    ) { query, tag -> Pair(query, tag) }
        .flatMapLatest { (query, tag) ->
            when {
                query.isNotBlank() -> dao.searchRecordings(query)
                tag != "#All" -> dao.getRecordingsByTag(tag)
                else -> dao.getAllRecordings()
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onTagSelected(tag: String) {
        _selectedTag.value = tag
    }

    fun openRecording(recording: RecordingEntity) {
        _activeRecording.value = recording
        startPlayback(recording)
    }

    fun closeSheet() {
        stopPlayback()
        _activeRecording.value = null
    }

    fun togglePlayPause() {
        mediaPlayer?.let { player ->
            if (player.isPlaying) {
                player.pause()
                _isPlaying.value = false
            } else {
                player.start()
                _isPlaying.value = true
                startProgressTracker()
            }
        } ?: run {
            _activeRecording.value?.let { startPlayback(it) }
        }
    }

    fun seekTo(positionMs: Long) {
        mediaPlayer?.let { player ->
            player.seekTo(positionMs.toInt())
            _currentPositionMs.value = positionMs
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        mediaPlayer?.let { player ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    player.playbackParams = PlaybackParams().setSpeed(speed)
                } catch (e: Exception) {
                    Log.e("LibraryVM", "Failed to set playback speed: ${e.message}")
                }
            }
        }
    }

    private fun startPlayback(recording: RecordingEntity) {
        stopPlayback()
        val file = File(recording.filePath)
        if (!file.exists()) {
            return
        }

        try {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = PlaybackParams().setSpeed(_playbackSpeed.value)
                }
                setOnCompletionListener {
                    _isPlaying.value = false
                    _currentPositionMs.value = 0L
                }
                start()
            }
            mediaPlayer = player
            _isPlaying.value = true
            startProgressTracker()
        } catch (e: Exception) {
            Log.e("LibraryVM", "Error playing recording: ${e.message}", e)
        }
    }

    private fun startProgressTracker() {
        progressTrackerJob?.cancel()
        progressTrackerJob = viewModelScope.launch {
            while (isActive && _isPlaying.value) {
                mediaPlayer?.let { player ->
                    if (player.isPlaying) {
                        _currentPositionMs.value = player.currentPosition.toLong()
                    }
                }
                delay(100)
            }
        }
    }

    private fun stopPlayback() {
        progressTrackerJob?.cancel()
        try {
            mediaPlayer?.stop()
        } catch (ignored: Exception) {}
        try {
            mediaPlayer?.release()
        } catch (ignored: Exception) {}
        mediaPlayer = null
        _isPlaying.value = false
        _currentPositionMs.value = 0L
    }

    fun saveMetadata(updated: RecordingEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.update(updated)
            _activeRecording.value = updated
        }
    }

    fun deleteRecording(recording: RecordingEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            stopPlayback()
            val file = File(recording.filePath)
            if (file.exists()) file.delete()
            dao.delete(recording)
            _activeRecording.value = null
        }
    }

    fun shareRecording(recording: RecordingEntity) {
        val context = getApplication<Application>()
        val file = File(recording.filePath)
        if (!file.exists()) return

        try {
            val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            } else {
                Uri.fromFile(file)
            }

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, recording.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            val chooser = Intent.createChooser(shareIntent, "Share Audio Capture").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.e("LibraryVM", "Error sharing recording: ${e.message}")
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopPlayback()
    }
}
