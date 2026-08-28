package com.aakarna.app.service

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.annotation.RequiresApi
import com.aakarna.app.audio.AudioCaptureService
import com.aakarna.app.audio.buffer.AudioEngineMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile provider for Project Aakarna.
 * Provides instant single-tap background sentry activation/deactivation
 * and reflects live buffer status.
 */
@RequiresApi(Build.VERSION_CODES.N)
class AakarnaQuickTileService : TileService() {

    companion object {
        private const val TAG = "AakarnaTileService"
    }

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var stateObserverJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        stateObserverJob?.cancel()
        stateObserverJob = serviceScope.launch {
            AudioCaptureService.bufferStateFlow.collect { state ->
                updateTileState(state.isCapturing, state.mode == AudioEngineMode.CONTINUOUS)
            }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        stateObserverJob?.cancel()
    }

    override fun onClick() {
        super.onClick()
        val isCurrentlyCapturing = AudioCaptureService.isServiceRunning

        if (isCurrentlyCapturing) {
            // Stop service
            val stopIntent = Intent(this, AudioCaptureService::class.java).apply {
                action = NotificationHelper.ACTION_STOP_SERVICE
            }
            startService(stopIntent)
            updateTileState(isCapturing = false, isContinuous = false)
        } else {
            // Start Retrospective Sentry
            val startIntent = Intent(this, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_START_RETROSPECTIVE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(startIntent)
            } else {
                startService(startIntent)
            }
            updateTileState(isCapturing = true, isContinuous = false)
        }
    }

    private fun updateTileState(isCapturing: Boolean, isContinuous: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (isCapturing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (isCapturing) {
            if (isContinuous) "Aakarna Rec" else "Aakarna Sentry"
        } else {
            "Aakarna"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (isCapturing) "Listening (Active)" else "Tap to listen"
        }
        tile.updateTile()
    }
}
