package com.aakarna.app.audio

import android.content.Context
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log

/**
 * Manages telephony call lifecycle sentry.
 * Intelligently yields the microphone during active cellular phone calls,
 * and auto-resumes once the call is disconnected.
 *
 * NOTE: Normal media playback (YouTube, Spotify, games) does NOT yield
 * the microphone, allowing continuous retrospective dashcam capture
 * while browsing or watching videos.
 */
class AudioFocusHandler(
    private val context: Context,
    private val listener: AudioFocusListener
) {
    interface AudioFocusListener {
        fun onYieldMicrophone(reason: String)
        fun onResumeMicrophone()
    }

    companion object {
        private const val TAG = "AudioFocusHandler"
    }

    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private var isCallActive = false

    // Telephony call listener for Android 12+ (API 31+)
    private var telephonyCallback: Any? = null

    // PhoneStateListener for older Android versions
    @Suppress("DEPRECATION")
    private var legacyPhoneStateListener: PhoneStateListener? = null

    fun register() {
        registerTelephonyListener()
    }

    fun unregister() {
        unregisterTelephonyListener()
    }

    private fun registerTelephonyListener() {
        if (telephonyManager == null) return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        handleCallState(state)
                    }
                }
                telephonyCallback = callback
                context.mainExecutor.let { executor ->
                    telephonyManager.registerTelephonyCallback(executor, callback)
                }
            } else {
                @Suppress("DEPRECATION")
                val legacyListener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        handleCallState(state)
                    }
                }
                legacyPhoneStateListener = legacyListener
                @Suppress("DEPRECATION")
                telephonyManager.listen(legacyListener, PhoneStateListener.LISTEN_CALL_STATE)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "READ_PHONE_STATE permission not granted: ${e.message}")
        }
    }

    private fun handleCallState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK,
            TelephonyManager.CALL_STATE_RINGING -> {
                Log.d(TAG, "Phone call active/ringing, yielding microphone")
                isCallActive = true
                listener.onYieldMicrophone("Phone call active")
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                Log.d(TAG, "Phone call idle")
                val wasActive = isCallActive
                isCallActive = false
                if (wasActive) {
                    listener.onResumeMicrophone()
                }
            }
        }
    }

    private fun unregisterTelephonyListener() {
        if (telephonyManager == null) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (telephonyCallback as? TelephonyCallback)?.let {
                    telephonyManager.unregisterTelephonyCallback(it)
                }
                telephonyCallback = null
            } else {
                @Suppress("DEPRECATION")
                legacyPhoneStateListener?.let {
                    telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE)
                }
                legacyPhoneStateListener = null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering telephony listener: ${e.message}")
        }
    }
}
